package com.example.network

import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.example.data.db.VirtualDeviceEntity
import com.example.model.IdentityCountry
import com.example.model.VirtualIdentityCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Route
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.SocketFactory

enum class VmVpnProtocol(
    val key: String,
    val label: String,
    val defaultPort: Int
) {
    HTTP("HTTP", "HTTP Proxy", 8080),
    HTTPS("HTTPS", "HTTPS Tunnel", 443),
    SOCKS4("SOCKS4", "SOCKS4 / 4a", 1080),
    SOCKS5("SOCKS5", "SOCKS5", 1080),
    ORBOT_TOR("ORBOT_TOR", "Orbot / Tor", 9050);

    companion object {
        fun fromKey(key: String?): VmVpnProtocol =
            entries.find { it.key.equals(key, ignoreCase = true) } ?: HTTP
    }
}

data class ParsedProxyEndpoint(
    val protocol: VmVpnProtocol,
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = ""
)

data class VerifiedIpResult(
    val success: Boolean,
    val endpoint: ParsedProxyEndpoint,
    val exitIp: String = "",
    val countryCode: String = "",
    val countryName: String = "",
    val city: String = "",
    val latencyMs: Int = 0,
    val error: String = ""
)

object ProxyParser {
    private val linePattern = Regex(
        """^(?:(https?|socks4a?|socks5?|tor)://)?(?:([^:@\s]+):([^@\s]*)@)?([a-zA-Z0-9.-]+):(\d{1,5})(?::([^:\s]+):([^\s]+))?$""",
        RegexOption.IGNORE_CASE
    )

    fun parseLines(rawText: String, defaultProtocol: VmVpnProtocol = VmVpnProtocol.HTTP): List<ParsedProxyEndpoint> {
        val results = mutableListOf<ParsedProxyEndpoint>()
        val seen = HashSet<String>()
        rawText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .forEach { line ->
                val clean = line.substringBefore(' ').substringBefore('\t').trim()
                val match = linePattern.matchEntire(clean) ?: return@forEach
                val scheme = match.groupValues[1].lowercase()
                val uriUser = match.groupValues[2]
                val uriPass = match.groupValues[3]
                val host = match.groupValues[4].trim()
                val port = match.groupValues[5].toIntOrNull() ?: return@forEach
                val trailUser = match.groupValues[6]
                val trailPass = match.groupValues[7]
                if (host.isEmpty() || port !in 1..65535) return@forEach

                val protocol = when (scheme) {
                    "https" -> VmVpnProtocol.HTTPS
                    "socks4", "socks4a" -> VmVpnProtocol.SOCKS4
                    "socks", "socks5" -> VmVpnProtocol.SOCKS5
                    "tor" -> VmVpnProtocol.ORBOT_TOR
                    "http" -> VmVpnProtocol.HTTP
                    else -> defaultProtocol
                }
                val user = uriUser.ifBlank { trailUser }
                val pass = uriPass.ifBlank { trailPass }
                val key = "${protocol.key}:$host:$port:$user"
                if (seen.add(key)) {
                    results += ParsedProxyEndpoint(
                        protocol = protocol,
                        host = host,
                        port = port,
                        username = user,
                        password = pass
                    )
                }
            }
        return results
    }
}

/**
 * Per-OkHttpClient isolated SOCKS4 / SOCKS4a SocketFactory.
 * Tunnels raw TCP (TLS encrypted end-to-end) so intermediate HTTP headers
 * such as X-Forwarded-For or Via can never be injected.
 */
class Socks4SocketFactory(
    private val proxyHost: String,
    private val proxyPort: Int,
    private val userId: String = ""
) : SocketFactory() {

    override fun createSocket(): Socket = TunneledSocks4Socket()

    override fun createSocket(host: String, port: Int): Socket =
        TunneledSocks4Socket().apply {
            connect(InetSocketAddress(host, port), 10_000)
        }

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        TunneledSocks4Socket().apply {
            bind(InetSocketAddress(localHost, localPort))
            connect(InetSocketAddress(host, port), 10_000)
        }

    override fun createSocket(address: InetAddress, port: Int): Socket =
        TunneledSocks4Socket().apply {
            connect(InetSocketAddress(address, port), 10_000)
        }

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
        TunneledSocks4Socket().apply {
            bind(InetSocketAddress(localAddress, localPort))
            connect(InetSocketAddress(address, port), 10_000)
        }

    private inner class TunneledSocks4Socket : Socket() {
        override fun connect(endpoint: SocketAddress) = connect(endpoint, 10_000)

        override fun connect(endpoint: SocketAddress, timeout: Int) {
            val target = endpoint as? InetSocketAddress
                ?: throw IOException("Unsupported endpoint address: $endpoint")
            val connectTimeout = if (timeout > 0) timeout else 10_000
            val proxyAddr = VmProxyNetworkPool.resolveLiteralOrAddress(proxyHost)
            if (proxyAddr != null) {
                super.connect(InetSocketAddress(proxyAddr, proxyPort), connectTimeout)
            } else {
                super.connect(InetSocketAddress(proxyHost, proxyPort), connectTimeout)
            }
            soTimeout = connectTimeout

            val out = getOutputStream()
            val input = DataInputStream(getInputStream())
            val targetPort = target.port
            val hostStr = target.hostString ?: target.address?.hostAddress.orEmpty()
            val ipv4Match = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(hostStr)
            val userBytes = userId.toByteArray(StandardCharsets.UTF_8).take(64).toByteArray()

            if (ipv4Match != null) {
                val ipBytes = ByteArray(4) { i -> ipv4Match.groupValues[i + 1].toInt().coerceIn(0, 255).toByte() }
                val req = ByteArray(9 + userBytes.size)
                req[0] = 0x04 // VN
                req[1] = 0x01 // CD = CONNECT
                req[2] = ((targetPort shr 8) and 0xFF).toByte()
                req[3] = (targetPort and 0xFF).toByte()
                System.arraycopy(ipBytes, 0, req, 4, 4)
                System.arraycopy(userBytes, 0, req, 8, userBytes.size)
                req[8 + userBytes.size] = 0x00
                out.write(req)
            } else {
                // SOCKS4a: 0.0.0.1 sentinel IP + domain string
                val domainBytes = hostStr.toByteArray(StandardCharsets.UTF_8)
                val req = ByteArray(10 + userBytes.size + domainBytes.size)
                req[0] = 0x04
                req[1] = 0x01
                req[2] = ((targetPort shr 8) and 0xFF).toByte()
                req[3] = (targetPort and 0xFF).toByte()
                req[4] = 0x00
                req[5] = 0x00
                req[6] = 0x00
                req[7] = 0x01
                System.arraycopy(userBytes, 0, req, 8, userBytes.size)
                req[8 + userBytes.size] = 0x00
                System.arraycopy(domainBytes, 0, req, 9 + userBytes.size, domainBytes.size)
                req[9 + userBytes.size + domainBytes.size] = 0x00
                out.write(req)
            }
            out.flush()

            val reply = ByteArray(8)
            input.readFully(reply)
            if (reply[1] != 0x5A.toByte()) {
                throw IOException("SOCKS4 connect rejected code=${reply[1].toInt() and 0xFF}")
            }
            soTimeout = 0
        }
    }
}

/**
 * Per-OkHttpClient isolated RFC 1928 + RFC 1929 SOCKS5 SocketFactory.
 * Avoids process-wide java.net.Authenticator races so 24 VMs can maintain
 * distinct Tor/Orbot circuits (IsolateSOCKSAuth) and SOCKS5 credentials concurrently.
 */
class Socks5AuthSocketFactory(
    private val proxyHost: String,
    private val proxyPort: Int,
    private val username: String,
    private val password: String
) : SocketFactory() {

    override fun createSocket(): Socket = TunneledSocks5Socket()

    override fun createSocket(host: String, port: Int): Socket =
        TunneledSocks5Socket().apply {
            connect(InetSocketAddress(host, port), 10_000)
        }

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        TunneledSocks5Socket().apply {
            bind(InetSocketAddress(localHost, localPort))
            connect(InetSocketAddress(host, port), 10_000)
        }

    override fun createSocket(address: InetAddress, port: Int): Socket =
        TunneledSocks5Socket().apply {
            connect(InetSocketAddress(address, port), 10_000)
        }

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
        TunneledSocks5Socket().apply {
            bind(InetSocketAddress(localAddress, localPort))
            connect(InetSocketAddress(address, port), 10_000)
        }

    private inner class TunneledSocks5Socket : Socket() {
        override fun connect(endpoint: SocketAddress) = connect(endpoint, 10_000)

        override fun connect(endpoint: SocketAddress, timeout: Int) {
            val target = endpoint as? InetSocketAddress
                ?: throw IOException("Unsupported endpoint address: $endpoint")
            val connectTimeout = if (timeout > 0) timeout else 10_000
            val proxyAddr = VmProxyNetworkPool.resolveLiteralOrAddress(proxyHost)
            if (proxyAddr != null) {
                super.connect(InetSocketAddress(proxyAddr, proxyPort), connectTimeout)
            } else {
                super.connect(InetSocketAddress(proxyHost, proxyPort), connectTimeout)
            }
            soTimeout = connectTimeout

            val out = getOutputStream()
            val input = DataInputStream(getInputStream())
            val hasCreds = username.isNotEmpty() || password.isNotEmpty()

            // Greeting: version 5 + supported auth methods
            if (hasCreds) {
                out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
            } else {
                out.write(byteArrayOf(0x05, 0x01, 0x00))
            }
            out.flush()

            val ver = input.readUnsignedByte()
            val method = input.readUnsignedByte()
            if (ver != 0x05 || method == 0xFF) {
                throw IOException("SOCKS5 handshake rejected by $proxyHost:$proxyPort")
            }

            // RFC 1929 Username / Password auth (required for Tor IsolateSOCKSAuth & paid SOCKS5)
            if (method == 0x02) {
                val uBytes = username.toByteArray(StandardCharsets.UTF_8).take(255).toByteArray()
                val pBytes = password.toByteArray(StandardCharsets.UTF_8).take(255).toByteArray()
                val authBuf = ByteArray(3 + uBytes.size + pBytes.size)
                authBuf[0] = 0x01
                authBuf[1] = uBytes.size.toByte()
                System.arraycopy(uBytes, 0, authBuf, 2, uBytes.size)
                authBuf[2 + uBytes.size] = pBytes.size.toByte()
                System.arraycopy(pBytes, 0, authBuf, 3 + uBytes.size, pBytes.size)
                out.write(authBuf)
                out.flush()
                val authVer = input.readUnsignedByte()
                val authStatus = input.readUnsignedByte()
                if (authVer != 0x01 || authStatus != 0x00) {
                    throw IOException("SOCKS5 authentication failed")
                }
            }

            // CONNECT command — send IPv4 ATYP=0x01 for literal IPs and Domain ATYP=0x03 for hostnames (remote proxy DNS)
            val hostStr = (target.hostString ?: target.address?.hostAddress.orEmpty()).trim()
            val targetPort = target.port
            val ipv4Match = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(hostStr)
            val addrBytes: ByteArray
            val atyp: Byte
            if (ipv4Match != null) {
                atyp = 0x01
                addrBytes = ByteArray(4) { i -> ipv4Match.groupValues[i + 1].toInt().coerceIn(0, 255).toByte() }
            } else if (hostStr.isNotEmpty()) {
                val h = hostStr.toByteArray(StandardCharsets.UTF_8).take(255).toByteArray()
                atyp = 0x03
                addrBytes = byteArrayOf(h.size.toByte()) + h
            } else {
                val raw = target.address?.address ?: throw IOException("Missing target IP")
                atyp = if (raw.size == 4) 0x01 else 0x04
                addrBytes = raw
            }

            val req = ByteArray(4 + addrBytes.size + 2)
            req[0] = 0x05
            req[1] = 0x01 // CONNECT
            req[2] = 0x00 // RSV
            req[3] = atyp
            System.arraycopy(addrBytes, 0, req, 4, addrBytes.size)
            req[4 + addrBytes.size] = ((targetPort shr 8) and 0xFF).toByte()
            req[5 + addrBytes.size] = (targetPort and 0xFF).toByte()
            out.write(req)
            out.flush()

            val repVer = input.readUnsignedByte()
            val repCode = input.readUnsignedByte()
            input.readUnsignedByte() // RSV
            val repAtyp = input.readUnsignedByte()
            if (repVer != 0x05 || repCode != 0x00) {
                throw IOException("SOCKS5 connect error code=$repCode")
            }
            when (repAtyp) {
                0x01 -> input.readFully(ByteArray(4))
                0x03 -> {
                    val len = input.readUnsignedByte()
                    input.readFully(ByteArray(len))
                }
                0x04 -> input.readFully(ByteArray(16))
                else -> throw EOFException("Invalid SOCKS5 address type: $repAtyp")
            }
            input.readFully(ByteArray(2)) // BND.PORT
            soTimeout = 0
        }
    }
}

object VmProxyNetworkPool {
    const val TUNNEL_ERROR_HEADER = "X-DroidSpace-Tunnel-Error"
    private val clients = ConcurrentHashMap<String, OkHttpClient>()

    internal fun sortAddressesIpv4First(addresses: List<InetAddress>): List<InetAddress> =
        addresses.sortedBy { if (it is Inet4Address) 0 else 1 }

    internal val preferIpv4Dns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            sortAddressesIpv4First(Dns.SYSTEM.lookup(hostname))
    }

    internal fun resolveLiteralOrAddress(host: String): InetAddress? {
        val clean = host.trim()
        val ipv4Match = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(clean)
        if (ipv4Match != null) {
            val bytes = ByteArray(4) { i -> ipv4Match.groupValues[i + 1].toInt().coerceIn(0, 255).toByte() }
            return InetAddress.getByAddress(clean, bytes)
        }
        if (clean.contains(':')) {
            return runCatching { InetAddress.getByName(clean.trim('[', ']')) }.getOrNull()
        }
        return null
    }

    internal fun buildUnresolvedDnsResult(hostname: String): List<InetAddress> {
        val clean = hostname.trim()
        val literal = resolveLiteralOrAddress(clean)
        if (literal != null) return listOf(literal)
        // Synthetic placeholder IP keeps target hostname intact inside InetSocketAddress.hostString
        // without issuing ANY local Dns.SYSTEM query from the host device (eliminates host DNS leaks).
        return listOf(InetAddress.getByAddress(clean, byteArrayOf(10, 0, 0, 1)))
    }

    internal val remoteProxyDns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> = buildUnresolvedDnsResult(hostname)
    }

    val directClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(preferIpv4Dns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(16, TimeUnit.SECONDS)
            .writeTimeout(16, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun clientForEndpoint(endpoint: ParsedProxyEndpoint, timeoutSec: Long = 14L): OkHttpClient {
        val key = "${endpoint.protocol.key}:${endpoint.host}:${endpoint.port}:${endpoint.username}:${endpoint.password}:$timeoutSec"
        return clients.getOrPut(key) {
            val builder = OkHttpClient.Builder()
                .connectTimeout(timeoutSec.coerceIn(3L, 20L), TimeUnit.SECONDS)
                .readTimeout((timeoutSec + 4L).coerceIn(5L, 24L), TimeUnit.SECONDS)
                .writeTimeout(14, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)

            when (endpoint.protocol) {
                VmVpnProtocol.SOCKS4 -> {
                    builder.dns(remoteProxyDns)
                    builder.socketFactory(
                        Socks4SocketFactory(
                            proxyHost = endpoint.host,
                            proxyPort = endpoint.port,
                            userId = endpoint.username
                        )
                    )
                }
                VmVpnProtocol.SOCKS5, VmVpnProtocol.ORBOT_TOR -> {
                    builder.dns(remoteProxyDns)
                    builder.socketFactory(
                        Socks5AuthSocketFactory(
                            proxyHost = endpoint.host,
                            proxyPort = endpoint.port,
                            username = endpoint.username,
                            password = endpoint.password
                        )
                    )
                }
                VmVpnProtocol.HTTP, VmVpnProtocol.HTTPS -> {
                    val proxyLiteral = resolveLiteralOrAddress(endpoint.host)
                    val proxySa = if (proxyLiteral != null) {
                        InetSocketAddress(proxyLiteral, endpoint.port)
                    } else {
                        InetSocketAddress(endpoint.host, endpoint.port)
                    }
                    // Resolve only the proxy hostname locally if needed; never resolve target websites locally
                    builder.dns(object : Dns {
                        override fun lookup(hostname: String): List<InetAddress> {
                            return if (hostname.equals(endpoint.host.trim(), ignoreCase = true)) {
                                resolveLiteralOrAddress(hostname)?.let { listOf(it) }
                                    ?: preferIpv4Dns.lookup(hostname)
                            } else {
                                buildUnresolvedDnsResult(hostname)
                            }
                        }
                    })
                    builder.proxy(Proxy(Proxy.Type.HTTP, proxySa))
                    if (endpoint.username.isNotEmpty() || endpoint.password.isNotEmpty()) {
                        val creds = Credentials.basic(endpoint.username, endpoint.password)
                        builder.proxyAuthenticator(object : Authenticator {
                            override fun authenticate(route: Route?, response: okhttp3.Response): Request? {
                                if (response.request.header("Proxy-Authorization") != null) return null
                                return response.request.newBuilder()
                                    .header("Proxy-Authorization", creds)
                                    .build()
                            }
                        })
                    }
                }
            }
            builder.build()
        }
    }

    fun clientForVm(vm: VirtualDeviceEntity): OkHttpClient? {
        if (!vm.hasActiveVpnRoute) return null
        return clientForEndpoint(
            ParsedProxyEndpoint(
                protocol = VmVpnProtocol.fromKey(vm.vpnProtocol),
                host = vm.vpnHost.trim(),
                port = vm.vpnPort,
                username = vm.vpnUsername,
                password = vm.vpnPassword
            )
        )
    }

    private val ipProbeHosts = listOf(
        "ipify.org", "ipwho.is", "ipinfo.io", "ident.me", "ifconfig.me",
        "icanhazip.com", "mydevice.io", "whoer", "whox", "ip-api.com",
        "whatismyipaddress", "whoiamr", "browserleaks", "ipleak"
    )

    private fun isIpProbeUrl(url: String): Boolean {
        val lower = url.lowercase()
        return ipProbeHosts.any { lower.contains(it) }
    }

    internal fun buildCorsPreflightHeaders(reqHeaders: Map<String, String>): Map<String, String> {
        val origin = reqHeaders.entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value ?: "*"
        val reqAllowHeaders = reqHeaders.entries
            .firstOrNull { it.key.equals("Access-Control-Request-Headers", ignoreCase = true) }
            ?.value
            ?.ifBlank { "*" }
            ?: "*"
        return mapOf(
            "Access-Control-Allow-Origin" to origin,
            "Access-Control-Allow-Methods" to "GET, POST, PUT, PATCH, DELETE, HEAD, OPTIONS",
            "Access-Control-Allow-Headers" to reqAllowHeaders,
            "Access-Control-Allow-Credentials" to "true",
            "Access-Control-Max-Age" to "86400",
            "Cache-Control" to "no-store"
        )
    }

    internal fun buildCorsPreflightResponse(reqHeaders: Map<String, String>): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            204,
            "No Content",
            buildCorsPreflightHeaders(reqHeaders),
            ByteArrayInputStream(ByteArray(0))
        )
    }

    fun interceptWebViewRequest(
        vm: VirtualDeviceEntity,
        request: WebResourceRequest,
        customUserAgent: String?,
        customClientHints: Map<String, String>
    ): WebResourceResponse? {
        if (!vm.hasActiveVpnRoute) return null
        val url = request.url?.toString() ?: return null
        if (!(url.startsWith("https://") || url.startsWith("http://"))) return null

        val reqHeaders = request.requestHeaders ?: emptyMap()
        val method = request.method.uppercase()
        if (method == "OPTIONS") {
            return buildCorsPreflightResponse(reqHeaders)
        }
        if (method != "GET" && method != "HEAD") return null

        val client = clientForVm(vm) ?: return null
        val isProbe = isIpProbeUrl(url)

        val buildOkReq = {
            val reqBuilder = Request.Builder().url(url)
            if (method == "HEAD") reqBuilder.head() else reqBuilder.get()

            reqHeaders.forEach { (k, v) ->
                if (!k.equals("Host", ignoreCase = true) &&
                    !k.equals("Connection", ignoreCase = true) &&
                    !k.equals("Accept-Encoding", ignoreCase = true) &&
                    !(isProbe && (k.equals("If-None-Match", ignoreCase = true) || k.equals("If-Modified-Since", ignoreCase = true)))
                ) {
                    reqBuilder.header(k, v)
                }
            }
            if (isProbe) {
                reqBuilder.header("Cache-Control", "no-store, no-cache, max-age=0")
                reqBuilder.header("Pragma", "no-cache")
            }
            if (!customUserAgent.isNullOrBlank()) {
                reqBuilder.header("User-Agent", customUserAgent)
            }
            customClientHints.forEach { (k, v) ->
                reqBuilder.header(k, v)
            }
            runCatching { CookieManager.getInstance().getCookie(url) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { reqBuilder.header("Cookie", it) }
            reqBuilder.build()
        }

        return try {
            val response = try {
                client.newCall(buildOkReq()).execute()
            } catch (_: IOException) {
                // Single transient retry before reporting tunnel error
                client.newCall(buildOkReq()).execute()
            }
            val bodyBytes = response.body?.bytes() ?: ByteArray(0)
            val code = response.code
            val reason = response.message.ifBlank { if (code in 200..299) "OK" else "HTTP $code" }

            // Sync Set-Cookie headers back into Android WebView CookieManager
            runCatching {
                val cm = CookieManager.getInstance()
                response.headers.values("Set-Cookie").forEach { cookie ->
                    cm.setCookie(url, cookie)
                }
            }

            val contentTypeHeader = response.header("Content-Type").orEmpty()
            val mimeType = contentTypeHeader.substringBefore(';').trim().ifBlank { "text/html" }
            val charset = contentTypeHeader.substringAfter("charset=", "").substringBefore(';').trim().ifBlank { "utf-8" }

            val outHeaders = LinkedHashMap<String, String>()
            for (i in 0 until response.headers.size) {
                val name = response.headers.name(i)
                if (name.equals("Content-Encoding", ignoreCase = true) ||
                    name.equals("Content-Length", ignoreCase = true) ||
                    name.equals("Transfer-Encoding", ignoreCase = true)
                ) continue
                outHeaders[name] = response.headers.value(i)
            }
            if (isProbe) {
                outHeaders["Cache-Control"] = "no-store, no-cache, max-age=0"
            }

            response.close()
            val finalBytes = if (
                request.isForMainFrame &&
                mimeType.equals("text/html", ignoreCase = true) &&
                (vm.browserSpoofEnabled || vm.hasActiveVpnRoute) &&
                outHeaders.keys.none { it.equals("Content-Security-Policy", ignoreCase = true) }
            ) {
                injectEarlyHeadShim(bodyBytes, vm)
            } else {
                bodyBytes
            }
            WebResourceResponse(
                mimeType,
                charset,
                code,
                reason,
                outHeaders,
                ByteArrayInputStream(finalBytes)
            )
        } catch (e: Exception) {
            // Strict VPN kill-switch: NEVER return null on failed proxied requests,
            // otherwise Chromium falls back to direct host Wi-Fi/Cellular IP and leaks the same IP!
            val safeMsg = (e.message ?: "Proxy connection failed").replace("<", "&lt;")
            val tunnelSummary = "${vm.vpnProtocol} ${vm.vpnHost}:${vm.vpnPort} · ${(e.message ?: "Unreachable").take(70)}"
            if (request.isForMainFrame) {
                val tipText = if (vm.vpnProtocol.equals(VmVpnProtocol.ORBOT_TOR.key, ignoreCase = true) && vm.vpnHost == "127.0.0.1") {
                    "Orbot Tor (127.0.0.1:${vm.vpnPort}) is not running on this device. Tap <b>Use Direct Internet</b> above or start the Orbot app."
                } else {
                    "Tip: Tap <b>Use Direct Internet</b> above, or open the <b>VPN</b> chip to Auto-Fetch a fresh proxy IP."
                }
                val errorHtml = """
                    <!doctype html><html><body style="background:#08101c;color:#e2e8f0;font-family:sans-serif;padding:24px;">
                    <h2 style="color:#fb7185;">DroidSpace VPN Tunnel Error</h2>
                    <p>Node: <b>${vm.vpnProtocol} ${vm.vpnHost}:${vm.vpnPort}</b></p>
                    <p style="color:#94a3b8;">$safeMsg</p>
                    <p style="font-size:13px;color:#38bdf8;">$tipText</p>
                    </body></html>
                """.trimIndent()
                WebResourceResponse(
                    "text/html",
                    "utf-8",
                    502,
                    "Proxy Unreachable",
                    mapOf(
                        "Cache-Control" to "no-store",
                        TUNNEL_ERROR_HEADER to tunnelSummary
                    ),
                    ByteArrayInputStream(errorHtml.toByteArray(StandardCharsets.UTF_8))
                )
            } else {
                WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    502,
                    "Proxy Subresource Unreachable",
                    mapOf("Cache-Control" to "no-store"),
                    ByteArrayInputStream(ByteArray(0))
                )
            }
        }
    }

    /**
     * Executes JS fetch() / XMLHttpRequest (especially POST / PUT / PATCH / DELETE
     * whose bodies are unavailable in Android WebResourceRequest) directly through
     * the VM's isolated OkHttp proxy tunnel, preventing WebView direct-IP leaks.
     */
    fun executeBridgeHttp(
        vm: VirtualDeviceEntity,
        url: String,
        method: String,
        headersJson: String?,
        bodyText: String?,
        customUserAgent: String?,
        customClientHints: Map<String, String>
    ): String {
        val resultJson = JSONObject()
        val client = clientForVm(vm)
        if (client == null) {
            resultJson.put("status", 0)
            resultJson.put("error", "No active VM VPN tunnel")
            return resultJson.toString()
        }
        if (!(url.startsWith("https://") || url.startsWith("http://"))) {
            resultJson.put("status", 0)
            resultJson.put("error", "Unsupported URL scheme")
            return resultJson.toString()
        }
        return try {
            val normMethod = method.uppercase().ifBlank { "POST" }
            val reqBuilder = Request.Builder().url(url)
            var contentType = "text/plain; charset=utf-8"

            if (!headersJson.isNullOrBlank() && headersJson.trimStart().startsWith("{")) {
                val hObj = JSONObject(headersJson)
                val keys = hObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = hObj.optString(k)
                    if (k.equals("Content-Type", ignoreCase = true) && v.isNotBlank()) {
                        contentType = v
                    }
                    if (!k.equals("Host", ignoreCase = true) &&
                        !k.equals("Connection", ignoreCase = true) &&
                        !k.equals("Content-Length", ignoreCase = true) &&
                        !k.equals("Accept-Encoding", ignoreCase = true)
                    ) {
                        reqBuilder.header(k, v)
                    }
                }
            }
            if (!customUserAgent.isNullOrBlank()) {
                reqBuilder.header("User-Agent", customUserAgent)
            }
            customClientHints.forEach { (k, v) ->
                reqBuilder.header(k, v)
            }
            runCatching { CookieManager.getInstance().getCookie(url) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { reqBuilder.header("Cookie", it) }

            val needsBody = normMethod == "POST" || normMethod == "PUT" || normMethod == "PATCH" || normMethod == "DELETE"
            val reqBody = if (needsBody) {
                bodyText.orEmpty().toRequestBody(contentType.toMediaTypeOrNull())
            } else null

            reqBuilder.method(normMethod, reqBody)
            val response = client.newCall(reqBuilder.build()).execute()
            val bytes = response.body?.bytes() ?: ByteArray(0)
            val respHeaders = JSONObject()
            for (i in 0 until response.headers.size) {
                val hName = response.headers.name(i)
                if (!hName.equals("Content-Encoding", ignoreCase = true) &&
                    !hName.equals("Transfer-Encoding", ignoreCase = true)
                ) {
                    respHeaders.put(hName.lowercase(), response.headers.value(i))
                }
            }
            runCatching {
                val cm = CookieManager.getInstance()
                response.headers.values("Set-Cookie").forEach { cookie ->
                    cm.setCookie(url, cookie)
                }
            }
            resultJson.put("status", response.code)
            resultJson.put("statusText", response.message.ifBlank { "OK" })
            resultJson.put("headers", respHeaders)
            resultJson.put("bodyBase64", encodeBase64(bytes))
            response.close()
            resultJson.toString()
        } catch (e: Exception) {
            resultJson.put("status", 502)
            resultJson.put("statusText", "Proxy Error")
            resultJson.put("error", e.message?.take(80) ?: "Proxy tunnel error")
            resultJson.put("bodyBase64", "")
            resultJson.toString()
        }
    }

    internal fun encodeBase64(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(table[(triple ushr 18) and 0x3F])
            sb.append(table[(triple ushr 12) and 0x3F])
            sb.append(if (hasB1) table[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (hasB2) table[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    internal fun injectEarlyHeadShim(
        rawHtmlBytes: ByteArray,
        vm: VirtualDeviceEntity,
        desktopMode: Boolean = false
    ): ByteArray {
        if (rawHtmlBytes.isEmpty()) return rawHtmlBytes
        val html = String(rawHtmlBytes, StandardCharsets.UTF_8)
        val headMatch = Regex("<head(?:\\s[^>]*)?>", RegexOption.IGNORE_CASE).find(html) ?: return rawHtmlBytes
        val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
        val jsTimezoneOffset = -geo.utcOffsetMinutes
        val safeTz = geo.timeZoneId.replace("\"", "\\\"")
        val safeLocale = geo.jsLocaleTag.replace("\"", "\\\"")
        val langArrayJson = geo.acceptLanguageHeader
            .split(',')
            .map { it.substringBefore(';').trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .ifEmpty { listOf(geo.jsLocaleTag, "en-US", "en") }
            .joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }
        val safeGpuVendor = vm.gpuVendor.replace("\"", "\\\"")
        val safeGpuRenderer = vm.gpuRenderer.replace("\"", "\\\"")
        val vpnActive = if (vm.hasActiveVpnRoute) "true" else "false"
        val spoofOn = if (vm.browserSpoofEnabled) "true" else "false"

        val shimPayload = """<meta http-equiv="x-dns-prefetch-control" content="off"><script>(function(){try{var def=function(o,p,g){try{Object.defineProperty(o,p,{get:g,configurable:true});}catch(e){}};window.__dsVpnActive=$vpnActive;window.__dsGeoConfig={tz:"$safeTz",offsetMin:${geo.utcOffsetMinutes},jsOffsetMin:$jsTimezoneOffset,locale:"$safeLocale",languages:[$langArrayJson],lat:${geo.latitude},lng:${geo.longitude},accuracy:16.0};def(navigator,'language',function(){return window.__dsGeoConfig.locale;});def(navigator,'languages',function(){return window.__dsGeoConfig.languages.slice();});def(navigator,'webdriver',function(){return false;});def(navigator,'doNotTrack',function(){return null;});def(screen,'colorDepth',function(){return 24;});def(screen,'pixelDepth',function(){return 24;});if(!window.__dsGeoTzPatched){window.__dsGeoTzPatched=true;var OrigDTF=window.Intl&&window.Intl.DateTimeFormat;var oTS=Date.prototype.toString,oTDS=Date.prototype.toDateString,oTTS=Date.prototype.toTimeString,oTLS=Date.prototype.toLocaleString,oTLDS=Date.prototype.toLocaleDateString,oTLTS=Date.prototype.toLocaleTimeString;var fmtGmt=function(m){var s=m>=0?'+':'-';var a=Math.abs(m);return 'GMT'+s+String(Math.floor(a/60)).padStart(2,'0')+String(a%60).padStart(2,'0');};var parts=function(d,tz){var dtf=new OrigDTF('en-US',{timeZone:tz,weekday:'short',month:'short',day:'2-digit',year:'numeric',hour:'2-digit',minute:'2-digit',second:'2-digit',hour12:false});var o={};dtf.formatToParts(d).forEach(function(x){o[x.type]=x.value;});if(o.hour==='24')o.hour='00';return o;};Date.prototype.getTimezoneOffset=function(){return window.__dsGeoConfig.jsOffsetMin;};if(OrigDTF){var PatchedDTF=function(l,op){var c=window.__dsGeoConfig;var nl=(l!==undefined&&l!=='')?l:c.locale;var no=Object.assign({},op||{});if(!no.timeZone)no.timeZone=c.tz;try{return new OrigDTF(nl,no);}catch(e){return new OrigDTF('en-US',no);}};PatchedDTF.prototype=OrigDTF.prototype;if(OrigDTF.supportedLocalesOf)PatchedDTF.supportedLocalesOf=OrigDTF.supportedLocalesOf.bind(OrigDTF);try{Object.defineProperty(window.Intl,'DateTimeFormat',{value:PatchedDTF,configurable:true,writable:true});}catch(e){window.Intl.DateTimeFormat=PatchedDTF;}Date.prototype.toLocaleString=function(l,op){try{var c=window.__dsGeoConfig,no=Object.assign({},op||{});if(!no.timeZone)no.timeZone=c.tz;return oTLS.call(this,l!==undefined?l:c.locale,no);}catch(e){return oTLS.apply(this,arguments);}};Date.prototype.toLocaleDateString=function(l,op){try{var c=window.__dsGeoConfig,no=Object.assign({},op||{});if(!no.timeZone)no.timeZone=c.tz;return oTLDS.call(this,l!==undefined?l:c.locale,no);}catch(e){return oTLDS.apply(this,arguments);}};Date.prototype.toLocaleTimeString=function(l,op){try{var c=window.__dsGeoConfig,no=Object.assign({},op||{});if(!no.timeZone)no.timeZone=c.tz;return oTLTS.call(this,l!==undefined?l:c.locale,no);}catch(e){return oTLTS.apply(this,arguments);}};Date.prototype.toDateString=function(){try{if(isNaN(this.getTime()))return oTDS.call(this);var q=parts(this,window.__dsGeoConfig.tz);return q.weekday+' '+q.month+' '+q.day+' '+q.year;}catch(e){return oTDS.call(this);}};Date.prototype.toTimeString=function(){try{if(isNaN(this.getTime()))return oTTS.call(this);var c=window.__dsGeoConfig,q=parts(this,c.tz);return q.hour+':'+q.minute+':'+q.second+' '+fmtGmt(c.offsetMin)+' ('+c.tz+')';}catch(e){return oTTS.call(this);}};Date.prototype.toString=function(){try{if(isNaN(this.getTime()))return oTS.call(this);var c=window.__dsGeoConfig,q=parts(this,c.tz);return q.weekday+' '+q.month+' '+q.day+' '+q.year+' '+q.hour+':'+q.minute+':'+q.second+' '+fmtGmt(c.offsetMin)+' ('+c.tz+')';}catch(e){return oTS.call(this);}};}}var p=function(O){if(!O||O.__dsWrapped)return O;if(O.prototype&&O.prototype.setConfiguration&&!O.prototype.setConfiguration.__dsWrapped){var sc=O.prototype.setConfiguration;var wsc=function(c){return sc.call(this,Object.assign({},c||{},{iceServers:[],iceTransportPolicy:'relay'}));};wsc.__dsWrapped=true;O.prototype.setConfiguration=wsc;}var W=function(c,k){var pc=new O(Object.assign({},c||{},{iceServers:[],iceTransportPolicy:'relay'}),k);try{var origAdd=pc.addEventListener.bind(pc);pc.addEventListener=function(t,fn,opts){if(t==='icecandidate'&&typeof fn==='function'){return origAdd(t,function(ev){if(ev&&ev.candidate)return;return fn.call(this,ev);},opts);}return origAdd(t,fn,opts);};Object.defineProperty(pc,'onicecandidate',{set:function(fn){origAdd('icecandidate',function(ev){if(ev&&ev.candidate)return;if(typeof fn==='function')fn.call(pc,ev);});},configurable:true});}catch(e){}return pc;};W.prototype=O.prototype;if(typeof O.generateCertificate==='function')W.generateCertificate=O.generateCertificate.bind(O);W.__dsWrapped=true;return W;};if(window.RTCPeerConnection)window.RTCPeerConnection=p(window.RTCPeerConnection);if(window.webkitRTCPeerConnection)window.webkitRTCPeerConnection=p(window.webkitRTCPeerConnection);if($vpnActive&&typeof navigator.sendBeacon==='function'&&!navigator.__dsBeaconWrapped){navigator.__dsBeaconWrapped=true;navigator.sendBeacon=function(){return true;};}var g=function(P){if(!P)return;if(!P.__dsOrigGetParameter){P.__dsOrigGetParameter=P.getParameter;if($spoofOn){P.getParameter=function(k){if(k===37445)return "$safeGpuVendor";if(k===37446)return "$safeGpuRenderer";return P.__dsOrigGetParameter.apply(this,arguments);};}}['drawElements','drawElementsInstanced','drawRangeElements'].forEach(function(fn){var o=P[fn];if(typeof o==='function'&&!o.__dsGlGuard){var w=function(){try{if(typeof this.isContextLost==='function'&&this.isContextLost())return;if(!P.__dsOrigGetParameter.call(this,0x8895))return;}catch(e){}return o.apply(this,arguments);};w.__dsGlGuard=true;P[fn]=w;}});};if(window.WebGLRenderingContext)g(WebGLRenderingContext.prototype);if(window.WebGL2RenderingContext)g(WebGL2RenderingContext.prototype);}catch(e){}})();</script>"""
        val insertPos = headMatch.range.last + 1
        val patched = StringBuilder(html.length + shimPayload.length)
            .append(html, 0, insertPos)
            .append(shimPayload)
            .append(html, insertPos, html.length)
            .toString()
        return patched.toByteArray(StandardCharsets.UTF_8)
    }

    internal fun injectEarlyWebRtcGuard(rawHtmlBytes: ByteArray): ByteArray {
        if (rawHtmlBytes.isEmpty()) return rawHtmlBytes
        val html = String(rawHtmlBytes, StandardCharsets.UTF_8)
        val headMatch = Regex("<head(?:\\s[^>]*)?>", RegexOption.IGNORE_CASE).find(html) ?: return rawHtmlBytes
        val scriptTag = "<script>(function(){try{var p=function(O){if(!O||O.__dsWrapped)return O;if(O.prototype&&O.prototype.setConfiguration&&!O.prototype.setConfiguration.__dsWrapped){var sc=O.prototype.setConfiguration;var wsc=function(c){return sc.call(this,Object.assign({},c||{},{iceServers:[],iceTransportPolicy:'relay'}));};wsc.__dsWrapped=true;O.prototype.setConfiguration=wsc;}var W=function(c,k){return new O(Object.assign({},c||{},{iceServers:[],iceTransportPolicy:'relay'}),k);};W.prototype=O.prototype;if(typeof O.generateCertificate==='function')W.generateCertificate=O.generateCertificate.bind(O);W.__dsWrapped=true;return W;};if(window.RTCPeerConnection)window.RTCPeerConnection=p(window.RTCPeerConnection);if(window.webkitRTCPeerConnection)window.webkitRTCPeerConnection=p(window.webkitRTCPeerConnection);var g=function(P){if(!P)return;if(!P.__dsOrigGetParameter)P.__dsOrigGetParameter=P.getParameter;['drawElements','drawElementsInstanced','drawRangeElements'].forEach(function(fn){var o=P[fn];if(typeof o==='function'&&!o.__dsGlGuard){var w=function(){try{if(typeof this.isContextLost==='function'&&this.isContextLost())return;if(!P.__dsOrigGetParameter.call(this,0x8895))return;}catch(e){}return o.apply(this,arguments);};w.__dsGlGuard=true;P[fn]=w;}});};if(window.WebGLRenderingContext)g(WebGLRenderingContext.prototype);if(window.WebGL2RenderingContext)g(WebGL2RenderingContext.prototype);}catch(e){}})();</script>"
        val insertPos = headMatch.range.last + 1
        val patched = StringBuilder(html.length + scriptTag.length)
            .append(html, 0, insertPos)
            .append(scriptTag)
            .append(html, insertPos, html.length)
            .toString()
        return patched.toByteArray(StandardCharsets.UTF_8)
    }
}

object VmProxyHealthService {
    private val primaryEliteFeeds: List<Pair<String, VmVpnProtocol>> = listOf(
        "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks5&timeout=5000&country=all" to VmVpnProtocol.SOCKS5,
        "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks4&timeout=5000&country=all" to VmVpnProtocol.SOCKS4,
        "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=5000&country=all&anonymity=elite&ssl=yes" to VmVpnProtocol.HTTP,
        "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=5000&country=all&ssl=yes" to VmVpnProtocol.HTTP
    )

    private val fallbackFeedUrls: List<Pair<String, VmVpnProtocol>> = listOf(
        "https://raw.githubusercontent.com/TheSpeedX/PROXY-List/master/socks5.txt" to VmVpnProtocol.SOCKS5,
        "https://raw.githubusercontent.com/TheSpeedX/PROXY-List/master/socks4.txt" to VmVpnProtocol.SOCKS4,
        "https://raw.githubusercontent.com/TheSpeedX/PROXY-List/master/http.txt" to VmVpnProtocol.HTTP,
        "https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/socks5.txt" to VmVpnProtocol.SOCKS5,
        "https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/socks4.txt" to VmVpnProtocol.SOCKS4,
        "https://raw.githubusercontent.com/monosans/proxy-list/main/proxies/http.txt" to VmVpnProtocol.HTTP,
        "https://api.openproxylist.xyz/socks5.txt" to VmVpnProtocol.SOCKS5,
        "https://api.openproxylist.xyz/socks4.txt" to VmVpnProtocol.SOCKS4,
        "https://api.openproxylist.xyz/http.txt" to VmVpnProtocol.HTTP,
        "https://raw.githubusercontent.com/hookzof/socks5_list/master/proxy.txt" to VmVpnProtocol.SOCKS5,
        "https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/all/data.txt" to VmVpnProtocol.HTTP
    )

    fun normalizeCountryIso(rawCode: String?): String {
        val up = rawCode?.trim()?.uppercase().orEmpty()
        return when (up) {
            "UK" -> "GB"
            else -> up
        }
    }

    internal fun parseGeonodeJson(jsonBody: String): List<ParsedProxyEndpoint> {
        if (!jsonBody.trimStart().startsWith("{")) return emptyList()
        return runCatching {
            val ipRegex = Regex(""""ip"\s*:\s*"([^"]+)"""")
            val portRegex = Regex(""""port"\s*:\s*"?(\d{1,5})"?""")
            val protoRegex = Regex(""""protocols"\s*:\s*\[([^\]]*)\]""")
            val objRegex = Regex("""\{[^{}]*"ip"[^{}]*\}""", RegexOption.DOT_MATCHES_ALL)
            val out = mutableListOf<ParsedProxyEndpoint>()
            objRegex.findAll(jsonBody).forEach { block ->
                val chunk = block.value
                val ip = ipRegex.find(chunk)?.groupValues?.get(1)?.trim().orEmpty()
                val port = portRegex.find(chunk)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                if (ip.isEmpty() || port !in 1..65535) return@forEach
                val protoRaw = protoRegex.find(chunk)?.groupValues?.get(1)?.lowercase().orEmpty()
                val proto = when {
                    "socks5" in protoRaw -> VmVpnProtocol.SOCKS5
                    "socks4" in protoRaw -> VmVpnProtocol.SOCKS4
                    "https" in protoRaw -> VmVpnProtocol.HTTPS
                    else -> VmVpnProtocol.HTTP
                }
                out += ParsedProxyEndpoint(protocol = proto, host = ip, port = port)
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun fetchOpenSourceCandidates(
        preferredCountryIso: String? = null,
        maxCandidates: Int = 180,
        strictCountryOnly: Boolean = false
    ): List<ParsedProxyEndpoint> = withContext(Dispatchers.IO) {
        val iso = normalizeCountryIso(preferredCountryIso).takeIf { it.length == 2 }
        val semaphore = Semaphore(6)

        val countrySpecific = if (iso != null) {
            val urls = listOf(
                "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks5&timeout=6000&country=$iso" to VmVpnProtocol.SOCKS5,
                "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks4&timeout=6000&country=$iso" to VmVpnProtocol.SOCKS4,
                "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=6000&country=$iso&anonymity=elite&ssl=yes" to VmVpnProtocol.HTTP,
                "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=7000&country=$iso" to VmVpnProtocol.HTTP,
                "https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/countries/$iso/data.txt" to VmVpnProtocol.HTTP,
                "https://www.proxy-list.download/api/v1/get?type=socks5&country=$iso" to VmVpnProtocol.SOCKS5,
                "https://www.proxy-list.download/api/v1/get?type=socks4&country=$iso" to VmVpnProtocol.SOCKS4,
                "https://www.proxy-list.download/api/v1/get?type=http&country=$iso" to VmVpnProtocol.HTTP
            )
            coroutineScope {
                val geonodeJob = async {
                    semaphore.withPermit {
                        runCatching {
                            val req = Request.Builder()
                                .url("https://proxylist.geonode.com/api/proxy-list?limit=100&page=1&sort_by=lastChecked&sort_type=desc&country=$iso")
                                .get().build()
                            VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) emptyList()
                                else parseGeonodeJson(resp.body?.string().orEmpty())
                            }
                        }.getOrDefault(emptyList())
                    }
                }
                val textJobs = urls.map { (feedUrl, protocol) ->
                    async {
                        semaphore.withPermit {
                            runCatching {
                                val req = Request.Builder().url(feedUrl).get().build()
                                VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                                    if (!resp.isSuccessful) emptyList()
                                    else ProxyParser.parseLines(resp.body?.string().orEmpty(), defaultProtocol = protocol)
                                }
                            }.getOrDefault(emptyList())
                        }
                    }
                }
                (geonodeJob.await() + textJobs.awaitAll().flatten())
                    .distinctBy { "${it.protocol.key}:${it.host}:${it.port}" }
            }
        } else {
            emptyList()
        }

        if (strictCountryOnly && iso != null) {
            return@withContext countrySpecific.take(maxCandidates)
        }

        val globalPriority = coroutineScope {
            val geonodeGlobal = async {
                semaphore.withPermit {
                    runCatching {
                        val req = Request.Builder()
                            .url("https://proxylist.geonode.com/api/proxy-list?limit=100&page=1&sort_by=lastChecked&sort_type=desc&anonymityLevel=elite&anonymityLevel=anonymous")
                            .get().build()
                        VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) emptyList()
                            else parseGeonodeJson(resp.body?.string().orEmpty())
                        }
                    }.getOrDefault(emptyList())
                }
            }
            val eliteJobs = primaryEliteFeeds.map { (feedUrl, protocol) ->
                async {
                    semaphore.withPermit {
                        runCatching {
                            val req = Request.Builder().url(feedUrl).get().build()
                            VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) emptyList()
                                else ProxyParser.parseLines(resp.body?.string().orEmpty(), defaultProtocol = protocol)
                            }
                        }.getOrDefault(emptyList())
                    }
                }
            }
            val secondaryJobs = fallbackFeedUrls.map { (feedUrl, protocol) ->
                async {
                    semaphore.withPermit {
                        runCatching {
                            val req = Request.Builder().url(feedUrl).get().build()
                            VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) emptyList()
                                else ProxyParser.parseLines(resp.body?.string().orEmpty(), defaultProtocol = protocol)
                                    .take(40)
                            }
                        }.getOrDefault(emptyList())
                    }
                }
            }
            val topTier = geonodeGlobal.await() + eliteJobs.awaitAll().flatten()
            val backupTier = secondaryJobs.awaitAll().flatten().shuffled()
            (topTier + backupTier).distinctBy { "${it.protocol.key}:${it.host}:${it.port}" }
        }

        (countrySpecific.take(maxCandidates / 2) + globalPriority)
            .distinctBy { "${it.protocol.key}:${it.host}:${it.port}" }
            .take(maxCandidates)
    }

    suspend fun verifyProxy(
        endpoint: ParsedProxyEndpoint,
        blockedDirectIp: String = ""
    ): VerifiedIpResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        try {
            val client = VmProxyNetworkPool.clientForEndpoint(endpoint, timeoutSec = 4L)
            // Phase 1: Fast HTTPS IP check (forces CONNECT TLS tunnel & reveals actual proxy exit IP)
            var resolvedIp = ""
            runCatching {
                val ipifyReq = Request.Builder().url("https://api.ipify.org?format=json").get().build()
                client.newCall(ipifyReq).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && body.startsWith("{")) {
                        resolvedIp = JSONObject(body).optString("ip").trim()
                    }
                }
            }
            if (resolvedIp.isBlank()) {
                runCatching {
                    val awsReq = Request.Builder().url("https://checkip.amazonaws.com/").get().build()
                    client.newCall(awsReq).execute().use { resp ->
                        val body = resp.body?.string().orEmpty().trim()
                        if (resp.isSuccessful && body.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$"""))) {
                            resolvedIp = body
                        }
                    }
                }
            }
            if (resolvedIp.isBlank()) {
                val geoReq = Request.Builder().url("https://ipwho.is/").get().build()
                client.newCall(geoReq).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && body.startsWith("{")) {
                        val json = JSONObject(body)
                        val ip = json.optString("ip").trim()
                        if (ip.isNotBlank() && json.optBoolean("success", true)) {
                            val latency = (System.currentTimeMillis() - startMs).toInt().coerceAtLeast(1)
                            if (blockedDirectIp.isNotBlank() && ip == blockedDirectIp) {
                                return@withContext VerifiedIpResult(
                                    success = false,
                                    endpoint = endpoint,
                                    error = "Transparent proxy (leaks real IP)"
                                )
                            }
                            return@withContext VerifiedIpResult(
                                success = true,
                                endpoint = endpoint,
                                exitIp = ip,
                                countryCode = json.optString("country_code").trim(),
                                countryName = json.optString("country").trim(),
                                city = json.optString("city").trim(),
                                latencyMs = latency
                            )
                        }
                    }
                }
            }

            if (resolvedIp.isNotBlank()) {
                if (blockedDirectIp.isNotBlank() && resolvedIp == blockedDirectIp) {
                    return@withContext VerifiedIpResult(
                        success = false,
                        endpoint = endpoint,
                        error = "Transparent proxy (leaks real IP)"
                    )
                }
                // For plain HTTP proxies, confirm they do not leak real IP via X-Forwarded-For on HTTP sites
                if (endpoint.protocol == VmVpnProtocol.HTTP && blockedDirectIp.isNotBlank()) {
                    val leaksRealIpHeader = runCatching {
                        val echoReq = Request.Builder().url("http://httpbin.org/headers").get().build()
                        client.newCall(echoReq).execute().use { resp ->
                            val body = resp.body?.string().orEmpty()
                            resp.isSuccessful && body.contains(blockedDirectIp)
                        }
                    }.getOrDefault(false)
                    if (leaksRealIpHeader) {
                        return@withContext VerifiedIpResult(
                            success = false,
                            endpoint = endpoint,
                            error = "Transparent HTTP proxy (X-Forwarded-For leak)"
                        )
                    }
                }
                val latency = (System.currentTimeMillis() - startMs).toInt().coerceAtLeast(1)
                return@withContext VerifiedIpResult(
                    success = true,
                    endpoint = endpoint,
                    exitIp = resolvedIp,
                    latencyMs = latency
                )
            }
            VerifiedIpResult(success = false, endpoint = endpoint, error = "Invalid proxy response")
        } catch (e: Exception) {
            VerifiedIpResult(
                success = false,
                endpoint = endpoint,
                error = e.message?.take(60) ?: "Unreachable"
            )
        }
    }

    private suspend fun enrichGeoForIp(result: VerifiedIpResult): VerifiedIpResult = withContext(Dispatchers.IO) {
        if (result.countryCode.isNotBlank() || result.exitIp.isBlank()) return@withContext result
        val primary = runCatching {
            val req = Request.Builder().url("https://ipwho.is/${result.exitIp}").get().build()
            VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful && body.startsWith("{")) {
                    val json = JSONObject(body)
                    if (json.optBoolean("success", true)) {
                        val cc = normalizeCountryIso(json.optString("country_code").trim())
                        if (cc.isNotBlank()) {
                            return@runCatching result.copy(
                                countryCode = cc,
                                countryName = json.optString("country").trim(),
                                city = json.optString("city").trim()
                            )
                        }
                    }
                }
                null
            }
        }.getOrNull()
        if (primary != null) return@withContext primary

        runCatching {
            val req = Request.Builder()
                .url("http://ip-api.com/json/${result.exitIp}?fields=status,countryCode,country,city")
                .get().build()
            VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful && body.startsWith("{")) {
                    val json = JSONObject(body)
                    if (json.optString("status") == "success") {
                        return@runCatching result.copy(
                            countryCode = normalizeCountryIso(json.optString("countryCode").trim()),
                            countryName = json.optString("country").trim(),
                            city = json.optString("city").trim()
                        )
                    }
                }
            }
            result
        }.getOrDefault(result)
    }

    suspend fun verifyDirectHostIp(): Pair<String, String> = withContext(Dispatchers.IO) {
        val fastIp = runCatching {
            val req = Request.Builder().url("https://api.ipify.org?format=json").get().build()
            VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful && body.startsWith("{")) JSONObject(body).optString("ip").trim() else ""
            }
        }.getOrDefault("")

        val geoPair = runCatching {
            val url = if (fastIp.isNotBlank()) "https://ipwho.is/$fastIp" else "https://ipwho.is/"
            val req = Request.Builder().url(url).get().build()
            VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful && body.startsWith("{")) {
                    val json = JSONObject(body)
                    val ip = json.optString("ip").trim().ifBlank { fastIp }
                    ip to normalizeCountryIso(json.optString("country_code").trim())
                } else {
                    fastIp to ""
                }
            }
        }.getOrDefault(fastIp to "")

        geoPair
    }

    internal fun rankAndFilterByCountry(
        enriched: List<VerifiedIpResult>,
        targetIso: String?,
        neededCount: Int,
        strictCountryOnly: Boolean
    ): List<VerifiedIpResult> {
        val normTarget = normalizeCountryIso(targetIso).takeIf { it.length == 2 }
        return if (normTarget != null) {
            val matching = enriched.filter {
                normalizeCountryIso(it.countryCode).equals(normTarget, ignoreCase = true)
            }
            if (strictCountryOnly) {
                matching.take(neededCount)
            } else {
                val others = enriched.filterNot {
                    normalizeCountryIso(it.countryCode).equals(normTarget, ignoreCase = true)
                }
                (matching + others).take(neededCount)
            }
        } else {
            enriched.take(neededCount)
        }
    }

    suspend fun findWorkingUniqueProxies(
        neededCount: Int,
        preferredCountryCode: String? = null,
        excludedExitIps: Set<String> = emptySet(),
        strictCountryOnly: Boolean = false
    ): List<VerifiedIpResult> = withContext(Dispatchers.IO) {
        val targetIso = normalizeCountryIso(preferredCountryCode).takeIf { it.length == 2 }
        val (hostDirectIp, _) = verifyDirectHostIp()
        val candidates = fetchOpenSourceCandidates(
            preferredCountryIso = targetIso,
            maxCandidates = (neededCount * 28).coerceIn(96, 240),
            strictCountryOnly = strictCountryOnly
        )
        if (candidates.isEmpty()) return@withContext emptyList()

        val semaphore = Semaphore(24)
        val verified = mutableListOf<VerifiedIpResult>()
        val usedIps = HashSet<String>(excludedExitIps)
        if (hostDirectIp.isNotBlank()) usedIps += hostDirectIp

        val scanTargetCount = if (targetIso != null) (neededCount * 3).coerceAtLeast(neededCount + 6) else neededCount
        candidates.chunked(28).forEach { batch ->
            if (verified.size >= scanTargetCount) return@forEach
            val results = coroutineScope {
                batch.map { candidate ->
                    async {
                        semaphore.withPermit {
                            verifyProxy(candidate, blockedDirectIp = hostDirectIp)
                        }
                    }
                }.awaitAll()
            }
            results.filter { it.success && it.exitIp.isNotBlank() }
                .sortedBy { it.latencyMs }
                .forEach { res ->
                    if (verified.size < scanTargetCount && usedIps.add(res.exitIp)) {
                        verified += res
                    }
                }
        }

        // Enrich country/city metadata via direct geo lookup for verified exit IPs
        val geoSem = Semaphore(4)
        val enriched = coroutineScope {
            verified.map { item ->
                async {
                    geoSem.withPermit { enrichGeoForIp(item) }
                }
            }.awaitAll()
        }

        rankAndFilterByCountry(
            enriched = enriched,
            targetIso = targetIso,
            neededCount = neededCount,
            strictCountryOnly = strictCountryOnly
        )
    }
}

data class BackgroundPoolSnapshot(
    val isScanning: Boolean = false,
    val totalLiveNodes: Int = 0,
    val liveCountByCountry: Map<String, Int> = emptyMap(),
    val bestPingByCountry: Map<String, Int> = emptyMap(),
    val lastScanMs: Long = 0L,
    val statusText: String = "Background ping scanner starting..."
) {
    fun summaryBadgeText(): String {
        if (totalLiveNodes == 0) {
            return if (isScanning) "Scanning countries..." else "Pool warming up..."
        }
        val topParts = liveCountByCountry.entries
            .filter { it.value > 0 }
            .sortedBy { bestPingByCountry[it.key] ?: 9999 }
            .take(5)
            .joinToString(" · ") { (iso, cnt) ->
                val ping = bestPingByCountry[iso]
                if (ping != null) "$iso $cnt (${ping}ms)" else "$iso $cnt"
            }
        return if (isScanning) "Live Pool: $topParts · Scanning..." else "Live Pool: $topParts"
    }
}

/**
 * Continuous background proxy & ping scanner:
 * - Starts automatically when the app opens.
 * - Continuously scans all supported countries, checks remote DNS + HTTPS ping,
 *   sorts lowest-latency nodes first, and re-pings cached nodes to evict dead routes.
 */
object BackgroundProxyPingPool {
    private val poolByCountry = ConcurrentHashMap<String, List<VerifiedIpResult>>()
    private val _state = MutableStateFlow(BackgroundPoolSnapshot())
    val state: StateFlow<BackgroundPoolSnapshot> = _state.asStateFlow()

    private val started = AtomicBoolean(false)
    private var scannerJob: Job? = null

    @Volatile
    private var cachedDirectHostIp: String = ""

    private fun endpointKey(ep: ParsedProxyEndpoint): String =
        "${ep.protocol.key}:${ep.host.trim()}:${ep.port}"

    internal fun sortByPingAndAnonymity(list: List<VerifiedIpResult>): List<VerifiedIpResult> {
        return list
            .filter { it.success && it.exitIp.isNotBlank() }
            .distinctBy { endpointKey(it.endpoint) }
            .sortedWith(
                compareBy<VerifiedIpResult> { it.latencyMs }
                    .thenBy {
                        when (it.endpoint.protocol) {
                            VmVpnProtocol.SOCKS5 -> 0
                            VmVpnProtocol.HTTPS -> 1
                            VmVpnProtocol.SOCKS4 -> 2
                            else -> 3
                        }
                    }
            )
            .take(24)
    }

    fun getTopNodesForCountry(
        countryIso: String,
        excludeExitIps: Set<String> = emptySet(),
        excludeHostPorts: Set<String> = emptySet()
    ): List<VerifiedIpResult> {
        val norm = VmProxyHealthService.normalizeCountryIso(countryIso)
        if (norm.length != 2) return emptyList()
        return poolByCountry[norm].orEmpty()
            .filter { item ->
                item.exitIp !in excludeExitIps &&
                    "${item.endpoint.host.trim()}:${item.endpoint.port}" !in excludeHostPorts
            }
            .sortedBy { it.latencyMs }
    }

    fun recordVerifiedNodes(nodes: List<VerifiedIpResult>) {
        if (nodes.isEmpty()) return
        nodes.filter { it.success && it.exitIp.isNotBlank() }.forEach { item ->
            val iso = VmProxyHealthService.normalizeCountryIso(item.countryCode)
            if (iso.length == 2) {
                val existing = poolByCountry[iso].orEmpty()
                    .filterNot { endpointKey(it.endpoint) == endpointKey(item.endpoint) || it.exitIp == item.exitIp }
                poolByCountry[iso] = sortByPingAndAnonymity(existing + item)
            }
        }
        publishSnapshot(isScanning = _state.value.isScanning)
    }

    fun evictNode(host: String, port: Int) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty() || port <= 0) return
        var changed = false
        poolByCountry.keys.toList().forEach { iso ->
            val cur = poolByCountry[iso].orEmpty()
            val filtered = cur.filterNot { it.endpoint.host.trim() == cleanHost && it.endpoint.port == port }
            if (filtered.size != cur.size) {
                poolByCountry[iso] = filtered
                changed = true
            }
        }
        if (changed) {
            publishSnapshot(isScanning = _state.value.isScanning)
        }
    }

    fun clearForTests() {
        poolByCountry.clear()
        cachedDirectHostIp = ""
        _state.value = BackgroundPoolSnapshot()
    }

    private fun publishSnapshot(isScanning: Boolean, statusOverride: String? = null) {
        val counts = LinkedHashMap<String, Int>()
        val bestPings = LinkedHashMap<String, Int>()
        var total = 0
        poolByCountry.entries
            .sortedBy { it.key }
            .forEach { (iso, items) ->
                if (items.isNotEmpty()) {
                    counts[iso] = items.size
                    bestPings[iso] = items.minOf { it.latencyMs }
                    total += items.size
                }
            }
        val current = _state.value
        val nextSnap = BackgroundPoolSnapshot(
            isScanning = isScanning,
            totalLiveNodes = total,
            liveCountByCountry = counts,
            bestPingByCountry = bestPings,
            lastScanMs = if (total > 0) System.currentTimeMillis() else current.lastScanMs,
            statusText = statusOverride ?: current.statusText
        )
        _state.value = nextSnap.copy(statusText = statusOverride ?: nextSnap.summaryBadgeText())
    }

    suspend fun pickBestLiveNodeForCountry(
        countryIso: String,
        excludedExitIps: Set<String> = emptySet(),
        excludeHostPorts: Set<String> = emptySet(),
        allowFreshFetch: Boolean = true
    ): VerifiedIpResult? = withContext(Dispatchers.IO) {
        val normIso = VmProxyHealthService.normalizeCountryIso(countryIso)
        if (normIso.length != 2) return@withContext null
        if (cachedDirectHostIp.isBlank()) {
            cachedDirectHostIp = VmProxyHealthService.verifyDirectHostIp().first
        }

        // 1. Live re-ping top cached lowest-latency candidates for instant response
        val cachedCandidates = getTopNodesForCountry(
            countryIso = normIso,
            excludeExitIps = excludedExitIps,
            excludeHostPorts = excludeHostPorts
        )
        for (candidate in cachedCandidates.take(6)) {
            val recheck = VmProxyHealthService.verifyProxy(
                endpoint = candidate.endpoint,
                blockedDirectIp = cachedDirectHostIp
            )
            if (recheck.success && recheck.exitIp.isNotBlank()) {
                val enriched = recheck.copy(
                    countryCode = recheck.countryCode.ifBlank { candidate.countryCode },
                    countryName = recheck.countryName.ifBlank { candidate.countryName },
                    city = recheck.city.ifBlank { candidate.city }
                )
                recordVerifiedNodes(listOf(enriched))
                return@withContext enriched
            } else {
                evictNode(candidate.endpoint.host, candidate.endpoint.port)
            }
        }

        if (!allowFreshFetch) return@withContext null

        // 2. Fresh on-demand fetch if cached pool dried up
        val freshList = VmProxyHealthService.findWorkingUniqueProxies(
            neededCount = 4,
            preferredCountryCode = normIso,
            excludedExitIps = excludedExitIps,
            strictCountryOnly = true
        ).filter {
            "${it.endpoint.host.trim()}:${it.endpoint.port}" !in excludeHostPorts
        }.sortedBy { it.latencyMs }

        if (freshList.isNotEmpty()) {
            recordVerifiedNodes(freshList)
            return@withContext freshList.first()
        }
        null
    }

    fun start(
        scope: CoroutineScope,
        priorityCountriesProvider: () -> List<String> = { emptyList() }
    ) {
        if (!started.compareAndSet(false, true)) return
        scannerJob = scope.launch(Dispatchers.IO) {
            var cycle = 0
            while (isActive) {
                runCatching {
                    val (hostIp, _) = VmProxyHealthService.verifyDirectHostIp()
                    if (hostIp.isNotBlank()) cachedDirectHostIp = hostIp

                    val allCountryIsos = IdentityCountry.entries.map { it.isoAlpha2 }.distinct()
                    val priorityIsos = priorityCountriesProvider()
                        .map { VmProxyHealthService.normalizeCountryIso(it) }
                        .filter { it.length == 2 }
                        .distinct()
                    val orderedCountries = (priorityIsos + allCountryIsos).distinct()

                    publishSnapshot(isScanning = true, statusOverride = "Auto-scanning countries for top ping...")

                    // Step A: Refresh live pings of already-cached nodes & prune dead ones
                    if (cycle > 0) {
                        repingStoredNodes(cachedDirectHostIp)
                    }

                    // Step B: Scan countries needing warm fast nodes (2 countries at a time)
                    val scanBatch = if (cycle == 0) {
                        orderedCountries
                    } else {
                        val lowPool = orderedCountries.filter { (poolByCountry[it]?.size ?: 0) < 6 }
                        val rotating = orderedCountries.drop((cycle * 4) % orderedCountries.size).take(4)
                        (priorityIsos + lowPool + rotating).distinct()
                    }

                    scanBatch.chunked(2).forEach { pair ->
                        if (!isActive) return@forEach
                        coroutineScope {
                            pair.map { iso ->
                                async {
                                    val found = VmProxyHealthService.findWorkingUniqueProxies(
                                        neededCount = 8,
                                        preferredCountryCode = iso,
                                        strictCountryOnly = true
                                    )
                                    if (found.isNotEmpty()) {
                                        recordVerifiedNodes(found)
                                    }
                                }
                            }.awaitAll()
                        }
                    }

                    publishSnapshot(isScanning = false)
                }.onFailure {
                    publishSnapshot(isScanning = false)
                }
                cycle++
                delay(45_000L)
            }
        }
    }

    private suspend fun repingStoredNodes(hostDirectIp: String) = coroutineScope {
        val sem = Semaphore(16)
        val snapshot = poolByCountry.entries.map { it.key to it.value }
        snapshot.forEach { (iso, list) ->
            if (list.isEmpty()) return@forEach
            val checked = list.map { item ->
                async {
                    sem.withPermit {
                        val probe = VmProxyHealthService.verifyProxy(item.endpoint, blockedDirectIp = hostDirectIp)
                        if (probe.success && probe.exitIp.isNotBlank()) {
                            probe.copy(
                                countryCode = probe.countryCode.ifBlank { item.countryCode },
                                countryName = probe.countryName.ifBlank { item.countryName },
                                city = probe.city.ifBlank { item.city }
                            )
                        } else {
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull()
            poolByCountry[iso] = sortByPingAndAnonymity(checked)
        }
        publishSnapshot(isScanning = true)
    }
}
