package com.example.network

import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.example.data.db.VirtualDeviceEntity
import com.example.model.IdentityCountry
import com.example.model.ResolutionPreset
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualBrowserEngine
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
import okhttp3.ConnectionPool
import okhttp3.Credentials
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okhttp3.Route
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketAddress
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.cert.CertPathValidator
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.net.SocketFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.math.roundToInt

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
    val error: String = "",
    val timeZoneId: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val isCleanAnonymity: Boolean = true,
    val throughputMbps: Double = 0.0,
    val stabilityScore: Int = 50,
    val consecutivePasses: Int = 1,
    val failCount: Int = 0,
    val lastVerifiedMs: Long = 0L
)

data class LiveFailoverEvent(
    val vmId: Long,
    val desiredIso: String,
    val failedHost: String,
    val failedPort: Int,
    val replacement: VerifiedIpResult
)

/**
 * In-memory live endpoint override registry so that when an OkHttp background thread
 * silently fails over a VM to a backup node in the same country, every parallel request
 * immediately uses the healthy backup node before Room DB finishes persisting.
 */
object LiveVmProxyEndpointRegistry {
    private val endpointByVmId = ConcurrentHashMap<Long, ParsedProxyEndpoint>()
    private val exitIpByVmId = ConcurrentHashMap<Long, String>()

    fun record(vmId: Long, endpoint: ParsedProxyEndpoint, exitIp: String) {
        if (vmId <= 0L) return
        endpointByVmId[vmId] = endpoint
        if (exitIp.isNotBlank()) exitIpByVmId[vmId] = exitIp.trim()
    }

    fun clear(vmId: Long) {
        endpointByVmId.remove(vmId)
        exitIpByVmId.remove(vmId)
    }

    fun getEndpoint(vmId: Long): ParsedProxyEndpoint? = endpointByVmId[vmId]

    fun getExitIp(vmId: Long): String? = exitIpByVmId[vmId]

    fun resolveEffectiveVm(vm: VirtualDeviceEntity): VirtualDeviceEntity {
        if (!vm.hasActiveVpnRoute) return vm
        val ep = endpointByVmId[vm.id] ?: return vm
        val exitIp = exitIpByVmId[vm.id].orEmpty().ifBlank { vm.vpnExitIp }
        if (ep.host == vm.vpnHost.trim() && ep.port == vm.vpnPort && ep.protocol.key.equals(vm.vpnProtocol, ignoreCase = true)) {
            return vm
        }
        return vm.copy(
            vpnProtocol = ep.protocol.key,
            vpnHost = ep.host,
            vpnPort = ep.port,
            vpnUsername = ep.username,
            vpnPassword = ep.password,
            vpnExitIp = exitIp
        )
    }

    fun clearForTests() {
        endpointByVmId.clear()
        exitIpByVmId.clear()
    }
}

data class LiveExitGeo(
    val countryCode: String = "",
    val countryName: String = "",
    val city: String = "",
    val timeZoneId: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val exitIp: String = ""
)

object LiveExitGeoRegistry {
    private val byVmId = ConcurrentHashMap<Long, LiveExitGeo>()
    private val byIp = ConcurrentHashMap<String, LiveExitGeo>()
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    fun recordVmGeo(
        vmId: Long,
        exitIp: String,
        countryCode: String,
        countryName: String = "",
        city: String = "",
        timeZoneId: String = "",
        latitude: Double? = null,
        longitude: Double? = null
    ) {
        val cleanIp = exitIp.trim()
        val geo = LiveExitGeo(
            countryCode = VmProxyHealthService.normalizeCountryIso(countryCode),
            countryName = countryName.trim(),
            city = city.trim(),
            timeZoneId = timeZoneId.trim(),
            latitude = latitude,
            longitude = longitude,
            exitIp = cleanIp
        )
        if (cleanIp.isNotEmpty()) byIp[cleanIp] = geo
        if (vmId > 0L) byVmId[vmId] = geo
        _version.value = _version.value + 1L
    }

    fun recordVerifiedResult(vmId: Long, res: VerifiedIpResult) {
        if (!res.success || res.exitIp.isBlank()) return
        recordVmGeo(
            vmId = vmId,
            exitIp = res.exitIp,
            countryCode = res.countryCode,
            countryName = res.countryName,
            city = res.city,
            timeZoneId = res.timeZoneId,
            latitude = res.latitude,
            longitude = res.longitude
        )
    }

    fun clearVm(vmId: Long) {
        if (byVmId.remove(vmId) != null) {
            _version.value = _version.value + 1L
        }
    }

    fun getForVm(vmId: Long, exitIp: String = ""): LiveExitGeo? {
        val cleanIp = exitIp.trim()
        val vmEntry = byVmId[vmId]
        if (vmEntry != null && (cleanIp.isEmpty() || vmEntry.exitIp.isEmpty() || vmEntry.exitIp == cleanIp)) {
            return vmEntry
        }
        if (cleanIp.isNotEmpty()) {
            return byIp[cleanIp]
        }
        return vmEntry
    }

    fun clearForTests() {
        byVmId.clear()
        byIp.clear()
        _version.value = 0L
    }
}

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
            try {
                val proxyAddr = VmProxyNetworkPool.resolveLiteralOrAddress(proxyHost)
                if (proxyAddr != null) {
                    super.connect(InetSocketAddress(proxyAddr, proxyPort), connectTimeout)
                } else {
                    super.connect(InetSocketAddress(proxyHost, proxyPort), connectTimeout)
                }
                runCatching {
                    keepAlive = true
                    tcpNoDelay = true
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
            } catch (t: Throwable) {
                runCatching { close() }
                if (t is IOException) throw t else throw IOException("SOCKS4 connect error: ${t.message}", t)
            }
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
            try {
                val proxyAddr = VmProxyNetworkPool.resolveLiteralOrAddress(proxyHost)
                if (proxyAddr != null) {
                    super.connect(InetSocketAddress(proxyAddr, proxyPort), connectTimeout)
                } else {
                    super.connect(InetSocketAddress(proxyHost, proxyPort), connectTimeout)
                }
                runCatching {
                    keepAlive = true
                    tcpNoDelay = true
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
            } catch (t: Throwable) {
                runCatching { close() }
                if (t is IOException) throw t else throw IOException("SOCKS5 connect error: ${t.message}", t)
            }
        }
    }
}

object VmProxyNetworkPool {
    const val TUNNEL_ERROR_HEADER = "X-DroidSpace-Tunnel-Error"
    const val VPN_GATE_HEADER = "X-DroidSpace-Vpn-Gate"
    private const val MAX_ACTIVE_CLIENTS = 28
    private const val MAX_PROBE_CLIENTS = 16
    private const val MAX_HTML_BUFFER_BYTES = 4 * 1024 * 1024
    private const val MAX_BRIDGE_BUFFER_BYTES = 6 * 1024 * 1024

    // Dedicated dispatchers keep background proxy scanning from starving live VM WebView traffic
    private val activeTrafficDispatcher = Dispatcher().apply {
        maxRequests = 96
        maxRequestsPerHost = 24
    }

    private val probeDispatcher = Dispatcher().apply {
        maxRequests = 40
        maxRequestsPerHost = 12
    }

    // Separate bounded LRU client maps so background probe churn NEVER evicts live VM sockets
    private val clientsLock = Any()
    private val activeClients = object : LinkedHashMap<String, OkHttpClient>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OkHttpClient>?): Boolean {
            if (size > MAX_ACTIVE_CLIENTS && eldest != null) {
                runCatching { eldest.value.connectionPool.evictAll() }
                return true
            }
            return false
        }
    }
    private val probeClients = object : LinkedHashMap<String, OkHttpClient>(20, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OkHttpClient>?): Boolean {
            if (size > MAX_PROBE_CLIENTS && eldest != null) {
                runCatching { eldest.value.connectionPool.evictAll() }
                return true
            }
            return false
        }
    }

    @Volatile
    var onInlineFailoverSwitched: ((LiveFailoverEvent) -> Unit)? = null

    internal fun cachedClientCountForTests(): Int =
        synchronized(clientsLock) { activeClients.size + probeClients.size }

    internal fun cachedActiveClientCountForTests(): Int =
        synchronized(clientsLock) { activeClients.size }

    internal fun cachedProbeClientCountForTests(): Int =
        synchronized(clientsLock) { probeClients.size }

    internal fun containsActiveClientForTests(host: String, port: Int): Boolean {
        val needle = ":${host.trim()}:$port:"
        return synchronized(clientsLock) { activeClients.keys.any { it.contains(needle) } }
    }

    fun evictEndpointClient(host: String, port: Int) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty() || port <= 0) return
        val needle = ":$cleanHost:$port:"
        synchronized(clientsLock) {
            listOf(activeClients, probeClients).forEach { pool ->
                val iter = pool.entries.iterator()
                while (iter.hasNext()) {
                    val entry = iter.next()
                    if (entry.key.contains(needle)) {
                        runCatching { entry.value.connectionPool.evictAll() }
                        iter.remove()
                    }
                }
            }
        }
    }

    internal fun buildVpnGateBlockedPayload(
        lockedIso: String,
        statusDetail: String,
        isMainFrame: Boolean
    ): Pair<Map<String, String>, String> {
        val safeIso = lockedIso.trim().uppercase().ifBlank { "VPN" }.replace("<", "&lt;")
        val safeDetail = statusDetail.ifBlank { "Securing verified $safeIso tunnel before opening sites..." }
            .replace("<", "&lt;")
        if (!isMainFrame) {
            return mapOf(
                "Cache-Control" to "no-store",
                VPN_GATE_HEADER to "waiting"
            ) to ""
        }
        val html = """
            <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"/></head>
            <body style="margin:0;background:#070d18;color:#e2e8f0;font-family:sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;padding:20px;box-sizing:border-box;">
              <div style="max-width:360px;width:100%;background:#0f172a;border:1px solid #1e293b;border-radius:16px;padding:20px;text-align:center;">
                <div style="font-size:12px;font-weight:700;letter-spacing:1px;color:#38bdf8;margin-bottom:8px;">REAL-IP KILL-SWITCH ON</div>
                <h3 style="margin:0 0 8px 0;color:#f8fafc;">Securing $safeIso VPN...</h3>
                <p style="margin:0;font-size:13px;line-height:1.45;color:#94a3b8;">$safeDetail</p>
                <p style="margin:12px 0 0 0;font-size:12px;color:#34d399;">Your real IP is blocked. This page loads automatically once connected.</p>
              </div>
            </body></html>
        """.trimIndent()
        return mapOf(
            "Cache-Control" to "no-store",
            VPN_GATE_HEADER to "waiting:$safeIso"
        ) to html
    }

    /**
     * Strict Real-IP Kill-Switch placeholder response returned whenever a VM has no active
     * VPN/proxy route and the user has NOT explicitly allowed direct host traffic.
     */
    fun buildVpnGateBlockedResponse(
        lockedIso: String,
        statusDetail: String,
        isMainFrame: Boolean
    ): WebResourceResponse {
        val (headers, html) = buildVpnGateBlockedPayload(lockedIso, statusDetail, isMainFrame)
        return if (!isMainFrame) {
            WebResourceResponse(
                "text/plain",
                "utf-8",
                503,
                "VPN Gate Active",
                headers,
                ByteArrayInputStream(ByteArray(0))
            )
        } else {
            WebResourceResponse(
                "text/html",
                "utf-8",
                503,
                "VPN Gate Active",
                headers,
                ByteArrayInputStream(html.toByteArray(StandardCharsets.UTF_8))
            )
        }
    }

    internal fun readBytesCapped(body: ResponseBody?, maxBytes: Int): ByteArray {
        if (body == null) return ByteArray(0)
        return body.byteStream().use { input ->
            val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
            val buf = ByteArray(8192)
            var total = 0
            while (total < maxBytes) {
                val toRead = minOf(buf.size, maxBytes - total)
                val n = input.read(buf, 0, toRead)
                if (n <= 0) break
                out.write(buf, 0, n)
                total += n
            }
            out.toByteArray()
        }
    }

    private fun wrapClosingStream(response: okhttp3.Response): InputStream {
        val raw = response.body?.byteStream() ?: return ByteArrayInputStream(ByteArray(0)).also {
            runCatching { response.close() }
        }
        return object : FilterInputStream(raw) {
            private val closed = AtomicBoolean(false)
            override fun close() {
                if (closed.compareAndSet(false, true)) {
                    try {
                        super.close()
                    } finally {
                        runCatching { response.close() }
                    }
                }
            }
        }
    }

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

    internal fun isConscryptBlocklistException(throwable: Throwable?): Boolean {
        var cur: Throwable? = throwable
        var depth = 0
        while (cur != null && depth < 12) {
            val msg = cur.message.orEmpty()
            if (msg.contains("blocklisted", ignoreCase = true) ||
                msg.contains("blacklisted", ignoreCase = true)
            ) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    private fun validatePkixAgainstAndroidCaStore(chain: Array<out X509Certificate>) {
        if (chain.isEmpty()) throw CertificateException("Empty server certificate chain")
        chain.forEach { it.checkValidity() }
        val caStore = KeyStore.getInstance("AndroidCAStore").apply { load(null, null) }
        val cf = CertificateFactory.getInstance("X.509")
        val validator = CertPathValidator.getInstance("PKIX")
        val pkixParams = PKIXParameters(caStore).apply { isRevocationEnabled = false }
        try {
            validator.validate(cf.generateCertPath(chain.toList()), pkixParams)
        } catch (primaryErr: Exception) {
            val last = chain.last()
            if (chain.size > 1 && last.subjectX500Principal == last.issuerX500Principal) {
                validator.validate(cf.generateCertPath(chain.dropLast(1)), pkixParams)
            } else {
                throw CertificateException("PKIX CA validation failed: ${primaryErr.message}", primaryErr)
            }
        }
    }

    private val blocklistSafeSsl: Pair<SSLSocketFactory, X509TrustManager>? by lazy {
        runCatching {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(null as KeyStore?)
            }
            val defaultTm = tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
                ?: return@runCatching null
            val wrapperTm = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    defaultTm.checkClientTrusted(chain, authType)
                }

                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    try {
                        defaultTm.checkServerTrusted(chain, authType)
                    } catch (e: CertificateException) {
                        if (!chain.isNullOrEmpty() && isConscryptBlocklistException(e)) {
                            validatePkixAgainstAndroidCaStore(chain)
                        } else {
                            throw e
                        }
                    }
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> = defaultTm.acceptedIssuers
            }
            val sslCtx = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf(wrapperTm), null)
            }
            sslCtx.socketFactory to wrapperTm
        }.getOrNull()
    }

    val directClient: OkHttpClient by lazy {
        val builder = OkHttpClient.Builder()
            .dns(preferIpv4Dns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(16, TimeUnit.SECONDS)
            .writeTimeout(16, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
        blocklistSafeSsl?.let { (sf, tm) -> builder.sslSocketFactory(sf, tm) }
        builder.build()
    }

    fun evictAllConnectionPools() {
        runCatching { directClient.connectionPool.evictAll() }
        synchronized(clientsLock) {
            activeClients.values.forEach { client ->
                runCatching { client.connectionPool.evictAll() }
            }
            activeClients.clear()
            probeClients.values.forEach { client ->
                runCatching { client.connectionPool.evictAll() }
            }
            probeClients.clear()
        }
    }

    @Volatile
    private var detectedWebViewChromeVersion: String = ""

    fun syncHostChromeVersion(defaultUserAgent: String?) {
        if (defaultUserAgent.isNullOrBlank()) return
        val match = Regex("""Chrome/(\d+\.\d+\.\d+\.\d+)""").find(defaultUserAgent) ?: return
        val full = match.groupValues[1]
        val major = full.substringBefore('.').toIntOrNull() ?: return
        if (major >= 120) {
            detectedWebViewChromeVersion = full
        }
    }

    fun effectiveChromeVersion(engine: VirtualBrowserEngine): String {
        return when (engine) {
            VirtualBrowserEngine.CHROME -> detectedWebViewChromeVersion.ifBlank { engine.majorVersion }
            VirtualBrowserEngine.SAMSUNG -> "125.0.6422.165"
            VirtualBrowserEngine.BRAVE -> "131.0.0.0"
            VirtualBrowserEngine.FIREFOX -> engine.majorVersion
        }
    }

    fun effectiveChromeMajor(engine: VirtualBrowserEngine): String =
        effectiveChromeVersion(engine).substringBefore('.')

    internal fun resolveEffectiveWebGl(vm: VirtualDeviceEntity, desktopMode: Boolean): Pair<String, String> {
        val vendor = vm.gpuVendor.ifBlank { "Qualcomm" }
        val renderer = vm.gpuRenderer.ifBlank { "Adreno (TM) 830" }
        if (!desktopMode) return vendor to renderer
        val merged = "$vendor $renderer".lowercase()
        val isMobileGpu = merged.contains("adreno") ||
            merged.contains("qualcomm") ||
            merged.contains("mali") ||
            merged.contains("arm") ||
            merged.contains("powervr") ||
            merged.contains("immortalis")
        return if (isMobileGpu) {
            "Google Inc. (Intel)" to "ANGLE (Intel, Mesa Intel(R) Graphics (ADL GT2), OpenGL 4.6)"
        } else {
            vendor to renderer
        }
    }

    internal fun quoteJsString(raw: String): String {
        val sb = StringBuilder(raw.length + 12)
        sb.append('"')
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '<' -> sb.append("\\u003C")
                '>' -> sb.append("\\u003E")
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private val cookieSyncInterceptor = Interceptor { chain ->
        val req = chain.request()
        val reqUrlStr = req.url.toString()
        val storedCookie = runCatching { CookieManager.getInstance().getCookie(reqUrlStr) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
        val outReq = if (storedCookie != null && req.header("Cookie").isNullOrBlank()) {
            req.newBuilder().header("Cookie", storedCookie).build()
        } else {
            req
        }
        val resp = chain.proceed(outReq)
        val setCookies = resp.headers.values("Set-Cookie")
        if (setCookies.isNotEmpty()) {
            runCatching {
                val cm = CookieManager.getInstance()
                val targetUrl = resp.request.url.toString()
                setCookies.forEach { cookie ->
                    cm.setCookie(targetUrl, cookie)
                }
            }
        }
        resp
    }

    fun clientForEndpoint(
        endpoint: ParsedProxyEndpoint,
        timeoutSec: Long = 12L,
        syncCookies: Boolean = true
    ): OkHttpClient {
        val key = "${endpoint.protocol.key}:${endpoint.host.trim()}:${endpoint.port}:${endpoint.username}:${endpoint.password}:$timeoutSec:$syncCookies"
        val targetPool = if (syncCookies) activeClients else probeClients
        val targetDispatcher = if (syncCookies) activeTrafficDispatcher else probeDispatcher
        synchronized(clientsLock) {
            targetPool[key]?.let { return it }
        }
        val builder = OkHttpClient.Builder()
            .dispatcher(targetDispatcher)
            .connectionPool(ConnectionPool(if (syncCookies) 6 else 2, 2, TimeUnit.MINUTES))
            .retryOnConnectionFailure(syncCookies)
            .connectTimeout(timeoutSec.coerceIn(3L, 18L), TimeUnit.SECONDS)
            .readTimeout((timeoutSec + 4L).coerceIn(5L, 22L), TimeUnit.SECONDS)
            .writeTimeout(14, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
        if (syncCookies) {
            builder.addNetworkInterceptor(cookieSyncInterceptor)
        }
        blocklistSafeSsl?.let { (sf, tm) -> builder.sslSocketFactory(sf, tm) }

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
        val built = builder.build()
        return synchronized(clientsLock) {
            targetPool[key] ?: built.also { targetPool[key] = it }
        }
    }

    fun clientForVm(vm: VirtualDeviceEntity): OkHttpClient? {
        if (!vm.hasActiveVpnRoute) return null
        val effective = LiveVmProxyEndpointRegistry.resolveEffectiveVm(vm)
        return clientForEndpoint(
            ParsedProxyEndpoint(
                protocol = VmVpnProtocol.fromKey(effective.vpnProtocol),
                host = effective.vpnHost.trim(),
                port = effective.vpnPort,
                username = effective.vpnUsername,
                password = effective.vpnPassword
            )
        )
    }

    private fun isLocalOrbotEndpoint(endpoint: ParsedProxyEndpoint): Boolean =
        endpoint.protocol == VmVpnProtocol.ORBOT_TOR && endpoint.host.trim() == "127.0.0.1"

    private fun lockedCountryIsoForVm(vm: VirtualDeviceEntity): String {
        val exitNorm = VmProxyHealthService.normalizeCountryIso(vm.vpnExitCountry)
        if (exitNorm.length == 2) return exitNorm
        val liveNorm = VmProxyHealthService.normalizeCountryIso(LiveExitGeoRegistry.getForVm(vm.id, vm.vpnExitIp)?.countryCode)
        if (liveNorm.length == 2) return liveNorm
        return IdentityCountry.fromNameOrCode(vm.personaCountry).isoAlpha2
    }

    internal fun isHardProxyFailure(error: Throwable?): Boolean {
        if (error == null) return false
        val msg = error.message.orEmpty()
        val className = error::class.java.simpleName
        // Pure read/socket timeouts from a slow target website are transient — do not permanently kill a good node
        val isPureTimeout = (className.contains("Timeout", ignoreCase = true) || msg.contains("timeout", ignoreCase = true) || msg.contains("timed out", ignoreCase = true)) &&
            !msg.contains("failed to connect", ignoreCase = true) &&
            !msg.contains("refused", ignoreCase = true)
        if (isPureTimeout) return false
        return msg.contains("failed to connect", ignoreCase = true) ||
            msg.contains("refused", ignoreCase = true) ||
            msg.contains("blocklisted", ignoreCase = true) ||
            msg.contains("SOCKS", ignoreCase = true) ||
            msg.contains("reset", ignoreCase = true) ||
            msg.contains("Certificate", ignoreCase = true) ||
            msg.contains("unreachable", ignoreCase = true) ||
            msg.contains("No route", ignoreCase = true) ||
            msg.contains("SSL", ignoreCase = true) ||
            msg.contains("Handshake", ignoreCase = true) ||
            msg.contains("EOF", ignoreCase = true) ||
            msg.contains("broken pipe", ignoreCase = true)
    }

    /**
     * Executes an OkHttp request through the VM's active endpoint, and on any proxy/socket/SSL
     * drop seamlessly fails over inline (up to 4 hops) to pre-warmed live backup nodes in the
     * EXACT SAME country so the user never sees a tunnel error flash.
     */
    private fun executeWithSameCountryFailover(
        vm: VirtualDeviceEntity,
        buildReq: () -> Request,
        timeoutSec: Long = 10L
    ): Pair<okhttp3.Response, VirtualDeviceEntity> {
        var effectiveVm = LiveVmProxyEndpointRegistry.resolveEffectiveVm(vm)
        var currentEndpoint = ParsedProxyEndpoint(
            protocol = VmVpnProtocol.fromKey(effectiveVm.vpnProtocol),
            host = effectiveVm.vpnHost.trim(),
            port = effectiveVm.vpnPort,
            username = effectiveVm.vpnUsername,
            password = effectiveVm.vpnPassword
        )
        val triedHostPorts = LinkedHashSet<String>()
        val lockedIso = lockedCountryIsoForVm(effectiveVm)
        val initialFailedHost = currentEndpoint.host
        val initialFailedPort = currentEndpoint.port
        var lastError: Exception? = null
        var switchedResult: VerifiedIpResult? = null

        val maxHops = if (isLocalOrbotEndpoint(currentEndpoint)) 1 else 4
        for (hop in 0 until maxHops) {
            val hostPort = "${currentEndpoint.host}:${currentEndpoint.port}"
            triedHostPorts += hostPort
            val client = clientForEndpoint(currentEndpoint, timeoutSec = timeoutSec, syncCookies = true)
            val attemptStart = System.currentTimeMillis()
            try {
                val resp = client.newCall(buildReq()).execute()
                val elapsed = (System.currentTimeMillis() - attemptStart).toInt().coerceAtLeast(1)
                BackgroundProxyPingPool.markNodePassed(currentEndpoint, elapsed)
                if (switchedResult != null) {
                    val finalRes = switchedResult.copy(latencyMs = elapsed)
                    LiveVmProxyEndpointRegistry.record(vm.id, finalRes.endpoint, finalRes.exitIp)
                    LiveExitGeoRegistry.recordVerifiedResult(vm.id, finalRes)
                    onInlineFailoverSwitched?.invoke(
                        LiveFailoverEvent(
                            vmId = vm.id,
                            desiredIso = lockedIso,
                            failedHost = initialFailedHost,
                            failedPort = initialFailedPort,
                            replacement = finalRes
                        )
                    )
                }
                return resp to effectiveVm
            } catch (e: Exception) {
                lastError = e
                val isHardDrop = isHardProxyFailure(e)
                if (hop == 0 && !isHardDrop) {
                    runCatching {
                        val retryResp = client.newCall(buildReq()).execute()
                        BackgroundProxyPingPool.markNodePassed(
                            currentEndpoint,
                            (System.currentTimeMillis() - attemptStart).toInt().coerceAtLeast(1)
                        )
                        return retryResp to effectiveVm
                    }.onFailure { lastError = it as? Exception ?: e }
                }

                val effectiveHardDrop = isHardProxyFailure(lastError)
                if (effectiveHardDrop) {
                    evictEndpointClient(currentEndpoint.host, currentEndpoint.port)
                }
                if (isLocalOrbotEndpoint(currentEndpoint)) break
                // Only hard-blacklist confirmed dead sockets/cert issues; transient timeouts get soft tracking
                BackgroundProxyPingPool.markNodeFailed(currentEndpoint.host, currentEndpoint.port, hardDrop = effectiveHardDrop)

                if (hop + 1 >= maxHops) break
                val backup = BackgroundProxyPingPool.pickBestCachedFallbackForCountry(
                    countryIso = lockedIso,
                    excludeHostPorts = triedHostPorts
                ) ?: break
                switchedResult = backup
                currentEndpoint = backup.endpoint
                effectiveVm = effectiveVm.copy(
                    vpnProtocol = backup.endpoint.protocol.key,
                    vpnHost = backup.endpoint.host,
                    vpnPort = backup.endpoint.port,
                    vpnUsername = backup.endpoint.username,
                    vpnPassword = backup.endpoint.password,
                    vpnExitIp = backup.exitIp,
                    vpnExitCountry = VmProxyHealthService.normalizeCountryIso(backup.countryCode).ifBlank { lockedIso },
                    vpnLatencyMs = backup.latencyMs
                )
            }
        }
        throw lastError ?: IOException("Proxy unreachable")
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
        customClientHints: Map<String, String>,
        engine: VirtualBrowserEngine = VirtualBrowserEngine.CHROME,
        desktopMode: Boolean = false
    ): WebResourceResponse? {
        val url = request.url?.toString() ?: return null
        if (!(url.startsWith("https://") || url.startsWith("http://"))) return null

        val reqHeaders = request.requestHeaders ?: emptyMap()
        val method = request.method.uppercase()
        val hasVmProxy = vm.hasActiveVpnRoute
        // In Direct or System VPN mode, let native Chromium handle all traffic directly through the OS
        // or WireGuard/OpenVPN TUN without OkHttp split-stack TLS JA3 mismatch or cookie loss.
        if (!hasVmProxy) return null

        val isProbe = isIpProbeUrl(url)
        if (method == "OPTIONS") {
            return buildCorsPreflightResponse(reqHeaders)
        }
        if (method != "GET" && method != "HEAD") return null

        val effectiveStartVm = LiveVmProxyEndpointRegistry.resolveEffectiveVm(vm)
        val geo = VirtualIdentityCatalog.resolveGeoTimezone(effectiveStartVm)
        val originHdr = reqHeaders.entries.firstOrNull { it.key.equals("Origin", ignoreCase = true) }?.value.orEmpty()
        val isCrossOrigin = !request.isForMainFrame && originHdr.isNotBlank() &&
            !url.startsWith(originHdr, ignoreCase = true)

        val buildOkReq = {
            val reqBuilder = Request.Builder().url(url)
            if (method == "HEAD") reqBuilder.head() else reqBuilder.get()

            reqHeaders.forEach { (k, v) ->
                if (!k.equals("Host", ignoreCase = true) &&
                    !k.equals("Connection", ignoreCase = true) &&
                    !k.equals("Accept-Encoding", ignoreCase = true) &&
                    !k.equals("X-Requested-With", ignoreCase = true) &&
                    !k.equals("DNT", ignoreCase = true) &&
                    !k.equals("Sec-Purpose", ignoreCase = true) &&
                    !k.equals("Purpose", ignoreCase = true) &&
                    !k.equals("X-Client-Data", ignoreCase = true) &&
                    !(isProbe && (k.equals("If-None-Match", ignoreCase = true) || k.equals("If-Modified-Since", ignoreCase = true)))
                ) {
                    reqBuilder.header(k, v)
                }
            }
            if (request.isForMainFrame && isProbe) {
                reqBuilder.header("Cache-Control", "no-store, no-cache, max-age=0")
                reqBuilder.header("Pragma", "no-cache")
            }
            if (!customUserAgent.isNullOrBlank()) {
                reqBuilder.header("User-Agent", customUserAgent)
            }
            if (customClientHints.keys.none { it.equals("Accept-Language", ignoreCase = true) }) {
                reqBuilder.header("Accept-Language", geo.acceptLanguageHeader)
            }
            customClientHints.forEach { (k, v) ->
                if (!isCrossOrigin || k.equals("Accept-Language", ignoreCase = true)) {
                    reqBuilder.header(k, v)
                }
            }
            runCatching { CookieManager.getInstance().getCookie(url) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { reqBuilder.header("Cookie", it) }
            reqBuilder.build()
        }

        return try {
            val (response, activeVm) = executeWithSameCountryFailover(
                vm = effectiveStartVm,
                buildReq = buildOkReq,
                timeoutSec = if (request.isForMainFrame) 10L else 8L
            )
            val code = response.code
            val reason = response.message.ifBlank { if (code in 200..299) "OK" else "HTTP $code" }
            val finalUrl = response.request.url.toString()

            // Sync Set-Cookie headers back into Android WebView CookieManager against final URL
            runCatching {
                val cm = CookieManager.getInstance()
                val setCookies = response.headers.values("Set-Cookie")
                if (setCookies.isNotEmpty()) {
                    setCookies.forEach { cookie ->
                        cm.setCookie(finalUrl, cookie)
                    }
                    cm.flush()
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
                    name.equals("Transfer-Encoding", ignoreCase = true) ||
                    name.equals("Connection", ignoreCase = true) ||
                    name.equals("Keep-Alive", ignoreCase = true) ||
                    name.equals("Proxy-Connection", ignoreCase = true)
                ) continue
                outHeaders[name] = response.headers.value(i)
            }
            if (request.isForMainFrame && isProbe) {
                outHeaders["Cache-Control"] = "no-store, no-cache, max-age=0"
            }

            val isHtml = mimeType.equals("text/html", ignoreCase = true)
            if (isHtml) {
                val bodyBytes = readBytesCapped(response.body, MAX_HTML_BUFFER_BYTES)
                runCatching { response.close() }
                val cspHeader = outHeaders.entries
                    .firstOrNull { it.key.equals("Content-Security-Policy", ignoreCase = true) }
                    ?.value
                val preview = String(bodyBytes, 0, minOf(bodyBytes.size, 8192), StandardCharsets.UTF_8)
                val detectedNonce = extractCspNonce(cspHeader, preview)
                val canInjectEarly = isInlineScriptAllowedByCsp(cspHeader, detectedNonce)
                val finalBytes = if (
                    (activeVm.browserSpoofEnabled || activeVm.hasActiveVpnRoute || desktopMode) &&
                    canInjectEarly
                ) {
                    injectEarlyHeadShim(
                        rawHtmlBytes = bodyBytes,
                        vm = activeVm,
                        engine = engine,
                        desktopMode = desktopMode,
                        cspNonce = detectedNonce
                    )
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
            } else {
                // Stream non-HTML responses (images, video, JS, CSS, downloads) directly to avoid OOM crashes
                WebResourceResponse(
                    mimeType,
                    charset,
                    code,
                    reason,
                    outHeaders,
                    wrapClosingStream(response)
                )
            }
        } catch (e: Exception) {
            // Strict VPN kill-switch: NEVER return null on failed proxied requests,
            // otherwise Chromium falls back to direct host Wi-Fi/Cellular IP and leaks the same IP!
            val failedVm = LiveVmProxyEndpointRegistry.resolveEffectiveVm(vm)
            val safeMsg = (e.message ?: "Proxy connection failed").replace("<", "&lt;")
            val lockedIso = lockedCountryIsoForVm(failedVm)
            val tunnelSummary = "Proxy ${failedVm.vpnProtocol} ${failedVm.vpnHost}:${failedVm.vpnPort} ($lockedIso) · ${(e.message ?: "Unreachable").take(60)}"
            if (request.isForMainFrame) {
                val tipText = if (failedVm.vpnProtocol.equals(VmVpnProtocol.ORBOT_TOR.key, ignoreCase = true) && failedVm.vpnHost == "127.0.0.1") {
                    "Orbot Tor (127.0.0.1:${failedVm.vpnPort}) is not running on this device. Tap <b>Use Direct Internet</b> above or start the Orbot app."
                } else {
                    "Auto-switching to another live <b>$lockedIso</b> node in background... You can also tap <b>VPN</b> chip to pick a faster server."
                }
                val errorHtml = """
                    <!doctype html><html><body style="background:#08101c;color:#e2e8f0;font-family:sans-serif;padding:24px;">
                    <h2 style="color:#fb7185;">Reconnecting $lockedIso VPN...</h2>
                    <p>Node: <b>${failedVm.vpnProtocol} ${failedVm.vpnHost}:${failedVm.vpnPort}</b></p>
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
                        !k.equals("Accept-Encoding", ignoreCase = true) &&
                        !k.equals("X-Requested-With", ignoreCase = true) &&
                        !k.equals("DNT", ignoreCase = true) &&
                        !k.equals("Sec-Purpose", ignoreCase = true) &&
                        !k.equals("Purpose", ignoreCase = true) &&
                        !k.equals("X-Client-Data", ignoreCase = true)
                    ) {
                        reqBuilder.header(k, v)
                    }
                }
            }
            if (!customUserAgent.isNullOrBlank()) {
                reqBuilder.header("User-Agent", customUserAgent)
            }
            if (customClientHints.keys.none { it.equals("Accept-Language", ignoreCase = true) }) {
                reqBuilder.header("Accept-Language", VirtualIdentityCatalog.resolveGeoTimezone(vm).acceptLanguageHeader)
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
            val builtReq = reqBuilder.build()
            val (response, _) = executeWithSameCountryFailover(
                vm = vm,
                buildReq = { builtReq },
                timeoutSec = 10L
            )
            val bytes = readBytesCapped(response.body, MAX_BRIDGE_BUFFER_BYTES)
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
                val finalBridgeUrl = response.request.url.toString()
                val setCookies = response.headers.values("Set-Cookie")
                if (setCookies.isNotEmpty()) {
                    setCookies.forEach { cookie ->
                        cm.setCookie(finalBridgeUrl, cookie)
                    }
                    cm.flush()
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

    internal fun extractCspNonce(cspHeader: String?, html: String): String? {
        if (!cspHeader.isNullOrBlank()) {
            val fromHeader = Regex("""'nonce-([A-Za-z0-9+/=_-]{6,})'""").find(cspHeader)?.groupValues?.get(1)
            if (!fromHeader.isNullOrBlank()) return fromHeader
        }
        val fromHtml = Regex("""<script[^>]*\bnonce=["']([A-Za-z0-9+/=_-]{6,})["']""", RegexOption.IGNORE_CASE)
            .find(html)
            ?.groupValues
            ?.get(1)
        return fromHtml?.takeIf { it.isNotBlank() }
    }

    internal fun isInlineScriptAllowedByCsp(cspHeader: String?, detectedNonce: String? = null): Boolean {
        if (cspHeader.isNullOrBlank()) return true
        val lower = cspHeader.lowercase()
        val scriptDirective = Regex("""(?:script-src|default-src)\s+([^;]+)""").find(lower)?.groupValues?.get(1)
            ?: return true // Directives like upgrade-insecure-requests / frame-ancestors do not block inline script
        return scriptDirective.contains("'unsafe-inline'") || !detectedNonce.isNullOrBlank()
    }

    internal fun injectEarlyHeadShim(
        rawHtmlBytes: ByteArray,
        vm: VirtualDeviceEntity,
        engine: VirtualBrowserEngine = VirtualBrowserEngine.CHROME,
        desktopMode: Boolean = false,
        cspNonce: String? = null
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
        val (effVendor, effRenderer) = resolveEffectiveWebGl(vm, desktopMode)
        val safeGpuVendor = effVendor.replace("\"", "\\\"")
        val safeGpuRenderer = effRenderer.replace("\"", "\\\"")
        val vpnActive = if (vm.hasActiveVpnRoute) "true" else "false"
        val spoofOn = if (vm.browserSpoofEnabled) "true" else "false"

        val ver = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
        val res = ResolutionPreset.fromKey(vm.resolutionKey)
        val dpr = if (desktopMode) 1.0f else (vm.dpiScale / 160f).coerceIn(1.25f, 4.0f)
        val cssWidth = if (desktopMode) 1366 else (res.widthPx / dpr).roundToInt().coerceAtLeast(320)
        val cssHeight = if (desktopMode) 768 else (res.heightPx / dpr).roundToInt().coerceAtLeast(560)
        val deviceMem = when {
            vm.ramGb >= 8 -> 8
            vm.ramGb >= 4 -> 4
            vm.ramGb >= 2 -> 2
            else -> 1
        }
        val model = vm.deviceModelCode.ifBlank { vm.deviceModel }
        val safeModel = model.replace("\"", "\\\"")
        val chromeFull = effectiveChromeVersion(engine)
        val chromeMajor = effectiveChromeMajor(engine)
        val ua = if (desktopMode) {
            when (engine) {
                VirtualBrowserEngine.FIREFOX -> "Mozilla/5.0 (X11; Linux x86_64; rv:${engine.majorVersion}) Gecko/20100101 Firefox/${engine.majorVersion}"
                VirtualBrowserEngine.BRAVE -> "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeFull Safari/537.36 Brave/${engine.majorVersion}"
                else -> "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeFull Safari/537.36"
            }
        } else {
            when (engine) {
                VirtualBrowserEngine.CHROME -> "Mozilla/5.0 (Linux; Android ${ver.versionNumber}; $model Build/${vm.buildNumber}) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeFull Mobile Safari/537.36"
                VirtualBrowserEngine.SAMSUNG -> "Mozilla/5.0 (Linux; Android ${ver.versionNumber}; $model) AppleWebKit/537.36 (KHTML, like Gecko) SamsungBrowser/27.0 Chrome/$chromeFull Mobile Safari/537.36"
                VirtualBrowserEngine.FIREFOX -> "Mozilla/5.0 (Android ${ver.versionNumber}; Mobile; rv:${engine.majorVersion}) Gecko/${engine.majorVersion} Firefox/${engine.majorVersion}"
                VirtualBrowserEngine.BRAVE -> "Mozilla/5.0 (Linux; Android ${ver.versionNumber}; $model) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeFull Mobile Safari/537.36 Brave/${engine.majorVersion}"
            }
        }
        val safeUa = ua.replace("\"", "\\\"")
        val safeAppVer = ua.removePrefix("Mozilla/").replace("\"", "\\\"")
        val isFirefox = engine == VirtualBrowserEngine.FIREFOX
        val major = if (engine == VirtualBrowserEngine.CHROME) chromeMajor else engine.majorVersion.substringBefore('.')
        val downlinkMbps = String.format(java.util.Locale.US, "%.1f", 18.0 + ((vm.id % 9) * 3.5))
        val rttMs = 35 + ((vm.id % 6) * 8)
        val nonceAttr = cspNonce?.takeIf { it.isNotBlank() }?.let { " nonce=\"${it.replace("\"", "")}\"" }.orEmpty()
        val navPlatform = if (desktopMode) "Linux x86_64" else "Linux armv8l"
        val chPlatform = if (desktopMode) "Linux" else "Android"
        val chPlatVer = if (desktopMode) "6.6.0" else ver.versionNumber
        val chModel = if (desktopMode) "" else safeModel
        val chArch = if (desktopMode) "x86" else "arm"
        val chFullVer = if (engine == VirtualBrowserEngine.CHROME) chromeFull else engine.majorVersion

        val earlyUaDataJs = if (isFirefox) {
            "def(w.navigator,'userAgentData',function(){return undefined;});"
        } else {
            "var uad={brands:[{brand:\"Not A(Brand\",version:\"99\"},{brand:\"${engine.uaBrandName}\",version:\"$major\"},{brand:\"Chromium\",version:\"$chromeMajor\"}],mobile:${!desktopMode},platform:\"$chPlatform\",getHighEntropyValues:function(){return Promise.resolve({brands:this.brands,mobile:${!desktopMode},platform:\"$chPlatform\",platformVersion:\"$chPlatVer\",model:\"$chModel\",architecture:\"$chArch\",bitness:\"64\",uaFullVersion:\"$chFullVer\"});},toJSON:function(){return{brands:this.brands,mobile:${!desktopMode},platform:\"$chPlatform\"};}};def(w.navigator,'userAgentData',function(){return uad;});"
        }

        val workerPreamble = "(function(){try{var defW=function(o,p,g){try{Object.defineProperty(o,p,{get:g,configurable:true});}catch(e){}};if(self.navigator){defW(self.navigator,'language',function(){return \"$safeLocale\";});defW(self.navigator,'languages',function(){return [$langArrayJson];});if($spoofOn||${if (desktopMode) "true" else "false"}){defW(self.navigator,'userAgent',function(){return \"$safeUa\";});defW(self.navigator,'appVersion',function(){return \"$safeAppVer\";});defW(self.navigator,'platform',function(){return \"$navPlatform\";});defW(self.navigator,'hardwareConcurrency',function(){return ${vm.cpuCores};});defW(self.navigator,'deviceMemory',function(){return $deviceMem;});}defW(self.navigator,'webdriver',function(){return false;});}if(self.Date&&self.Intl&&self.Intl.DateTimeFormat){var tz=\"$safeTz\",loc=\"$safeLocale\",defOff=${geo.utcOffsetMinutes};var OrigWDTF=self.Intl.DateTimeFormat;var calcW=function(d,t){try{var s=Math.floor(d.getTime()/1000)*1000;if(isNaN(s))return defOff;var dtf=new OrigWDTF('en-US',{timeZone:t,year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23'});var o={};dtf.formatToParts(s).forEach(function(x){o[x.type]=x.value;});var h=o.hour==='24'?0:Number(o.hour);return Math.round((self.Date.UTC(Number(o.year),Number(o.month)-1,Number(o.day),h,Number(o.minute),Number(o.second))-s)/60000);}catch(e){return defOff;}};self.Date.prototype.getTimezoneOffset=function(){return isNaN(this.getTime())?NaN:-calcW(this,tz);};var PW=function(l,op){var nl=(l!==undefined&&l!==null&&l!==''&&!(Array.isArray(l)&&l.length===0))?l:loc;var no=Object.assign({},op||{});if(!no.timeZone)no.timeZone=tz;try{return new OrigWDTF(nl,no);}catch(e){return new OrigWDTF('en-US',no);}};PW.prototype=OrigWDTF.prototype;if(OrigWDTF.supportedLocalesOf)PW.supportedLocalesOf=OrigWDTF.supportedLocalesOf.bind(OrigWDTF);self.Intl.DateTimeFormat=PW;}}catch(e){}})();"
        val escapedWorkerPreamble = quoteJsString(workerPreamble)

        val shimPayload = """<meta http-equiv="x-dns-prefetch-control" content="off"><script$nonceAttr>(function(){try{var cfg={tz:"$safeTz",offsetMin:${geo.utcOffsetMinutes},jsOffsetMin:$jsTimezoneOffset,locale:"$safeLocale",languages:[$langArrayJson],lat:${geo.latitude},lng:${geo.longitude},accuracy:16.0};var def=function(o,p,g){try{Object.defineProperty(o,p,{get:g,configurable:true});}catch(e){}};var scrubSdp=function(sdp){if(!sdp)return sdp;return String(sdp).replace(/^a=candidate:.*(?:\r?\n|$)/gm,'').replace(/^c=IN IP[46] .+$/gm,'c=IN IP4 0.0.0.0');};var wrapDesc=function(d){if(!d||!d.sdp)return d;var cleaned=scrubSdp(d.sdp);try{if(typeof window.RTCSessionDescription==='function')return new window.RTCSessionDescription({type:d.type,sdp:cleaned});}catch(e){}return{type:d.type,sdp:cleaned};};var patchWin=function(w){try{if(!w||!w.navigator)return;w.__dsVpnActive=$vpnActive;w.__dsGeoConfig=cfg;if($spoofOn||${if (desktopMode) "true" else "false"}){def(w.navigator,'userAgent',function(){return "$safeUa";});def(w.navigator,'appVersion',function(){return "$safeAppVer";});def(w.navigator,'platform',function(){return "$navPlatform";});def(w.navigator,'vendor',function(){return "${if (isFirefox) "" else "Google Inc."}";});def(w.navigator,'hardwareConcurrency',function(){return ${vm.cpuCores};});def(w.navigator,'deviceMemory',function(){return $deviceMem;});def(w.navigator,'maxTouchPoints',function(){return ${if (desktopMode) 0 else 5};});$earlyUaDataJs def(w,'devicePixelRatio',function(){return $dpr;});if(w.screen){def(w.screen,'width',function(){return $cssWidth;});def(w.screen,'height',function(){return $cssHeight;});def(w.screen,'availWidth',function(){return $cssWidth;});def(w.screen,'availHeight',function(){return $cssHeight;});}}def(w.navigator,'language',function(){return cfg.locale;});def(w.navigator,'languages',function(){return cfg.languages.slice();});def(w.navigator,'webdriver',function(){return false;});def(w.navigator,'doNotTrack',function(){return null;});def(w.navigator,'connection',function(){return{effectiveType:'4g',type:'wifi',downlink:$downlinkMbps,rtt:$rttMs,saveData:false};});if(w.screen){def(w.screen,'colorDepth',function(){return 24;});def(w.screen,'pixelDepth',function(){return 24;});}if(!w.__dsGeoTzPatched&&w.Date&&w.Intl&&w.Intl.DateTimeFormat){w.__dsGeoTzPatched=true;var OrigDTF=w.Intl.DateTimeFormat;var oTS=w.Date.prototype.toString,oTDS=w.Date.prototype.toDateString,oTTS=w.Date.prototype.toTimeString,oTLS=w.Date.prototype.toLocaleString,oTLDS=w.Date.prototype.toLocaleDateString,oTLTS=w.Date.prototype.toLocaleTimeString;var parts=function(d,tz){var dtf=new OrigDTF('en-US',{timeZone:tz,weekday:'short',month:'short',day:'2-digit',year:'numeric',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23'});var o={};dtf.formatToParts(d).forEach(function(x){o[x.type]=x.value;});if(o.hour==='24')o.hour='00';return o;};var calcOffsetMin=function(d,tz){try{var secMs=Math.floor(d.getTime()/1000)*1000;if(isNaN(secMs))return cfg.offsetMin;var dtf=new OrigDTF('en-US',{timeZone:tz,year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23'});var o={};dtf.formatToParts(secMs).forEach(function(x){o[x.type]=x.value;});var hh=o.hour==='24'?0:Number(o.hour);var utcTs=w.Date.UTC(Number(o.year),Number(o.month)-1,Number(o.day),hh,Number(o.minute),Number(o.second));return Math.round((utcTs-secMs)/60000);}catch(e){return cfg.offsetMin;}};var fmtGmt=function(m){var s=m>=0?'+':'-';var a=Math.abs(m);return 'GMT'+s+String(Math.floor(a/60)).padStart(2,'0')+String(a%60).padStart(2,'0');};var tzLongName=function(d,tz){try{var p=new OrigDTF('en-US',{timeZone:tz,timeZoneName:'long'}).formatToParts(d);for(var i=0;i<p.length;i++){if(p[i].type==='timeZoneName'&&p[i].value)return p[i].value;}}catch(e){}return tz;};w.Date.prototype.getTimezoneOffset=function(){if(isNaN(this.getTime()))return NaN;return -calcOffsetMin(this,cfg.tz);};var PatchedDTF=function(l,op){var nl=(l!==undefined&&l!==null&&l!==''&&!(Array.isArray(l)&&l.length===0))?l:cfg.locale;var no=Object.assign({},op||{});if(!no.timeZone)no.timeZone=cfg.tz;try{return new OrigDTF(nl,no);}catch(e){return new OrigDTF('en-US',no);}};PatchedDTF.prototype=OrigDTF.prototype;if(OrigDTF.supportedLocalesOf)PatchedDTF.supportedLocalesOf=OrigDTF.supportedLocalesOf.bind(OrigDTF);try{Object.defineProperty(w.Intl,'DateTimeFormat',{value:PatchedDTF,configurable:true,writable:true});}catch(e){w.Intl.DateTimeFormat=PatchedDTF;}w.Date.prototype.toLocaleString=function(l,op){try{var no=Object.assign({},op||{});if(!no.timeZone)no.timeZone=cfg.tz;return oTLS.call(this,l!==undefined?l:cfg.locale,no);}catch(e){return oTLS.apply(this,arguments);}};w.Date.prototype.toLocaleDateString=function(l,op){try{var no=Object.assign({},op||{});if(!no.timeZone)no.timeZone=cfg.tz;return oTLDS.call(this,l!==undefined?l:cfg.locale,no);}catch(e){return oTLDS.apply(this,arguments);}};w.Date.prototype.toLocaleTimeString=function(l,op){try{var no=Object.assign({},op||{});if(!no.timeZone)no.timeZone=cfg.tz;return oTLTS.call(this,l!==undefined?l:cfg.locale,no);}catch(e){return oTLTS.apply(this,arguments);}};w.Date.prototype.toDateString=function(){try{if(isNaN(this.getTime()))return oTDS.call(this);var q=parts(this,cfg.tz);return q.weekday+' '+q.month+' '+q.day+' '+q.year;}catch(e){return oTDS.call(this);}};w.Date.prototype.toTimeString=function(){try{if(isNaN(this.getTime()))return oTTS.call(this);var q=parts(this,cfg.tz),om=calcOffsetMin(this,cfg.tz);return q.hour+':'+q.minute+':'+q.second+' '+fmtGmt(om)+' ('+tzLongName(this,cfg.tz)+')';}catch(e){return oTTS.call(this);}};w.Date.prototype.toString=function(){try{if(isNaN(this.getTime()))return oTS.call(this);var q=parts(this,cfg.tz),om=calcOffsetMin(this,cfg.tz);return q.weekday+' '+q.month+' '+q.day+' '+q.year+' '+q.hour+':'+q.minute+':'+q.second+' '+fmtGmt(om)+' ('+tzLongName(this,cfg.tz)+')';}catch(e){return oTS.call(this);}};}if(!w.__dsGeoLocPatched){w.__dsGeoLocPatched=true;var mkPos=function(){return{coords:{latitude:cfg.lat,longitude:cfg.lng,altitude:28.0,accuracy:16.0,altitudeAccuracy:8.0,heading:null,speed:null},timestamp:Date.now()};};var gp={getCurrentPosition:function(ok){if(typeof ok==='function')setTimeout(function(){try{ok(mkPos());}catch(e){}},40);},watchPosition:function(ok){var id=Math.floor(Math.random()*90000)+1000;if(typeof ok==='function')setTimeout(function(){try{ok(mkPos());}catch(e){}},50);return id;},clearWatch:function(){}};def(w.navigator,'geolocation',function(){return gp;});if(w.navigator.permissions&&w.navigator.permissions.query){var oq=w.navigator.permissions.query.bind(w.navigator.permissions);w.navigator.permissions.query=function(d){if(d&&d.name==='geolocation')return Promise.resolve({state:'granted',onchange:null});return oq(d);};}}if(!w.__dsWorkerPatched&&typeof w.Worker==='function'&&typeof w.Blob==='function'&&w.URL&&typeof w.URL.createObjectURL==='function'){w.__dsWorkerPatched=true;var OrigWorker=w.Worker;var OrigBlob=w.Blob;var origCreateObj=w.URL.createObjectURL.bind(w.URL);w.Worker=function(scriptUrl,opts){try{var abs=String(scriptUrl||'');if(!abs.startsWith('blob:')&&!abs.startsWith('data:')){abs=new URL(abs,w.location.href).href;}var isMod=opts&&opts.type==='module';var code=$escapedWorkerPreamble+(isMod?('\nimport '+JSON.stringify(abs)+';'):('\nimportScripts('+JSON.stringify(abs)+');'));var b=new OrigBlob([code],{type:'application/javascript'});return new OrigWorker(origCreateObj(b),opts);}catch(e){return new OrigWorker(scriptUrl,opts);}};w.Worker.prototype=OrigWorker.prototype;}var p=function(O){if(!O||O.__dsWrapped)return O;if(O.prototype){if(O.prototype.setConfiguration&&!O.prototype.setConfiguration.__dsWrapped){var sc=O.prototype.setConfiguration;var wsc=function(c){return sc.call(this,Object.assign({},c||{},{iceServers:[],iceTransportPolicy:'relay'}));};wsc.__dsWrapped=true;O.prototype.setConfiguration=wsc;}if(O.prototype.createOffer&&!O.prototype.createOffer.__dsWrapped){var co=O.prototype.createOffer;var wco=function(a,b){if(typeof a==='function'){return co.call(this,function(d){try{a(wrapDesc(d));}catch(e){a(d);}},b);}return Promise.resolve(co.apply(this,arguments)).then(wrapDesc);};wco.__dsWrapped=true;O.prototype.createOffer=wco;}if(O.prototype.createAnswer&&!O.prototype.createAnswer.__dsWrapped){var ca=O.prototype.createAnswer;var wca=function(a,b){if(typeof a==='function'){return ca.call(this,function(d){try{a(wrapDesc(d));}catch(e){a(d);}},b);}return Promise.resolve(ca.apply(this,arguments)).then(wrapDesc);};wca.__dsWrapped=true;O.prototype.createAnswer=wca;}['localDescription','currentLocalDescription','pendingLocalDescription'].forEach(function(prop){var pd=Object.getOwnPropertyDescriptor(O.prototype,prop);if(pd&&pd.get&&!pd.get.__dsWrapped){var wg=function(){return wrapDesc(pd.get.call(this));};wg.__dsWrapped=true;try{Object.defineProperty(O.prototype,prop,{get:wg,configurable:true});}catch(e){}}});}var W=function(c,k){var pc=new O(Object.assign({},c||{},{iceServers:[],iceTransportPolicy:'relay'}),k);try{var origAdd=pc.addEventListener.bind(pc);pc.addEventListener=function(t,fn,opts){if(t==='icecandidate'&&typeof fn==='function'){return origAdd(t,function(ev){if(ev&&ev.candidate)return;return fn.call(this,ev);},opts);}return origAdd(t,fn,opts);};Object.defineProperty(pc,'onicecandidate',{set:function(fn){origAdd('icecandidate',function(ev){if(ev&&ev.candidate)return;if(typeof fn==='function')fn.call(pc,ev);});},configurable:true});}catch(e){}return pc;};W.prototype=O.prototype;if(typeof O.generateCertificate==='function')W.generateCertificate=O.generateCertificate.bind(O);W.__dsWrapped=true;return W;};if(w.RTCPeerConnection)w.RTCPeerConnection=p(w.RTCPeerConnection);if(w.webkitRTCPeerConnection)w.webkitRTCPeerConnection=p(w.webkitRTCPeerConnection);if(w.mozRTCPeerConnection)w.mozRTCPeerConnection=p(w.mozRTCPeerConnection);if($vpnActive&&typeof w.navigator.sendBeacon==='function'&&!w.navigator.__dsBeaconWrapped){w.navigator.__dsBeaconWrapped=true;w.navigator.sendBeacon=function(){return true;};}var g=function(P){if(!P)return;if(!P.__dsOrigGetParameter){P.__dsOrigGetParameter=P.getParameter;if($spoofOn||${if (desktopMode) "true" else "false"}){P.getParameter=function(k){if(k===37445)return "$safeGpuVendor";if(k===37446)return "$safeGpuRenderer";return P.__dsOrigGetParameter.apply(this,arguments);};}}['drawElements','drawElementsInstanced','drawRangeElements'].forEach(function(fn){var o=P[fn];if(typeof o==='function'&&!o.__dsGlGuard){var w2=function(){try{if(typeof this.isContextLost==='function'&&this.isContextLost())return;if(!P.__dsOrigGetParameter.call(this,0x8895))return;}catch(e){}return o.apply(this,arguments);};w2.__dsGlGuard=true;P[fn]=w2;}});};if(w.WebGLRenderingContext)g(w.WebGLRenderingContext.prototype);if(w.WebGL2RenderingContext)g(w.WebGL2RenderingContext.prototype);if(!w.__dsIframeHooked&&w.HTMLIFrameElement&&w.HTMLIFrameElement.prototype){w.__dsIframeHooked=true;var descCW=Object.getOwnPropertyDescriptor(w.HTMLIFrameElement.prototype,'contentWindow');if(descCW&&descCW.get){Object.defineProperty(w.HTMLIFrameElement.prototype,'contentWindow',{get:function(){var cw=descCW.get.call(this);try{if(cw)patchWin(cw);}catch(e){}return cw;},configurable:true});}var descCD=Object.getOwnPropertyDescriptor(w.HTMLIFrameElement.prototype,'contentDocument');if(descCD&&descCD.get){Object.defineProperty(w.HTMLIFrameElement.prototype,'contentDocument',{get:function(){var cd=descCD.get.call(this);try{if(cd&&cd.defaultView)patchWin(cd.defaultView);}catch(e){}return cd;},configurable:true});}if(w.Node&&w.Node.prototype){var origAppend=w.Node.prototype.appendChild;w.Node.prototype.appendChild=function(n){var r=origAppend.apply(this,arguments);try{if(r&&r.tagName==='IFRAME'&&r.contentWindow)patchWin(r.contentWindow);}catch(e){}return r;};var origInsert=w.Node.prototype.insertBefore;w.Node.prototype.insertBefore=function(n){var r=origInsert.apply(this,arguments);try{if(r&&r.tagName==='IFRAME'&&r.contentWindow)patchWin(r.contentWindow);}catch(e){}return r;};}}}catch(e){}};patchWin(window);}catch(e){}})();</script>"""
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
        "https://raw.githubusercontent.com/vakhov/fresh-proxy-list/master/socks5.txt" to VmVpnProtocol.SOCKS5,
        "https://raw.githubusercontent.com/vakhov/fresh-proxy-list/master/socks4.txt" to VmVpnProtocol.SOCKS4,
        "https://raw.githubusercontent.com/vakhov/fresh-proxy-list/master/https.txt" to VmVpnProtocol.HTTPS,
        "https://raw.githubusercontent.com/vakhov/fresh-proxy-list/master/http.txt" to VmVpnProtocol.HTTP,
        "https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/protocols/socks5/data.txt" to VmVpnProtocol.SOCKS5,
        "https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/protocols/socks4/data.txt" to VmVpnProtocol.SOCKS4,
        "https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/protocols/http/data.txt" to VmVpnProtocol.HTTP,
        "https://api.openproxylist.xyz/socks5.txt" to VmVpnProtocol.SOCKS5,
        "https://api.openproxylist.xyz/socks4.txt" to VmVpnProtocol.SOCKS4,
        "https://api.openproxylist.xyz/http.txt" to VmVpnProtocol.HTTP,
        "https://raw.githubusercontent.com/hookzof/socks5_list/master/proxy.txt" to VmVpnProtocol.SOCKS5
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
                "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks5&timeout=7000&country=$iso" to VmVpnProtocol.SOCKS5,
                "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=socks4&timeout=7000&country=$iso" to VmVpnProtocol.SOCKS4,
                "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=7000&country=$iso&anonymity=elite&ssl=yes" to VmVpnProtocol.HTTP,
                "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=8000&country=$iso" to VmVpnProtocol.HTTP,
                "https://cdn.jsdelivr.net/gh/proxifly/free-proxy-list@main/proxies/countries/$iso/data.txt" to VmVpnProtocol.HTTP,
                "https://www.proxy-list.download/api/v1/get?type=socks5&country=$iso" to VmVpnProtocol.SOCKS5,
                "https://www.proxy-list.download/api/v1/get?type=socks4&country=$iso" to VmVpnProtocol.SOCKS4,
                "https://www.proxy-list.download/api/v1/get?type=https&country=$iso" to VmVpnProtocol.HTTPS,
                "https://www.proxy-list.download/api/v1/get?type=http&country=$iso" to VmVpnProtocol.HTTP
            )
            coroutineScope {
                val geonodeUrls = if (maxCandidates >= 150) {
                    listOf(
                        "https://proxylist.geonode.com/api/proxy-list?limit=100&page=1&sort_by=lastChecked&sort_type=desc&country=$iso",
                        "https://proxylist.geonode.com/api/proxy-list?limit=100&page=2&sort_by=lastChecked&sort_type=desc&country=$iso"
                    )
                } else {
                    listOf(
                        "https://proxylist.geonode.com/api/proxy-list?limit=100&page=1&sort_by=lastChecked&sort_type=desc&country=$iso"
                    )
                }
                val geonodeJobs = geonodeUrls.map { gUrl ->
                    async {
                        semaphore.withPermit {
                            runCatching {
                                val req = Request.Builder().url(gUrl).get().build()
                                VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                                    if (!resp.isSuccessful) emptyList()
                                    else parseGeonodeJson(resp.body?.string().orEmpty())
                                }
                            }.getOrDefault(emptyList())
                        }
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
                (geonodeJobs.awaitAll().flatten() + textJobs.awaitAll().flatten())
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
            val client = VmProxyNetworkPool.clientForEndpoint(endpoint, timeoutSec = 5L, syncCookies = false)
            // Phase 1: Fast HTTPS IP check (forces CONNECT TLS tunnel & reveals actual proxy exit IP)
            var resolvedIp = ""
            var geoJson: JSONObject? = null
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
                runCatching {
                    val geoReq = Request.Builder().url("https://ipwho.is/").get().build()
                    client.newCall(geoReq).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (resp.isSuccessful && body.startsWith("{")) {
                            val json = JSONObject(body)
                            val ip = json.optString("ip").trim()
                            if (ip.isNotBlank() && json.optBoolean("success", true)) {
                                resolvedIp = ip
                                geoJson = json
                            }
                        }
                    }
                }
            }

            if (resolvedIp.isBlank()) {
                return@withContext VerifiedIpResult(success = false, endpoint = endpoint, error = "Invalid proxy response")
            }
            if (blockedDirectIp.isNotBlank() && resolvedIp == blockedDirectIp) {
                return@withContext VerifiedIpResult(
                    success = false,
                    endpoint = endpoint,
                    error = "Transparent proxy (leaks real IP)"
                )
            }

            var cleanAnonymity = true
            // Phase 2: Mandatory HTTP header leak audit for HTTP proxies (runs even if ipwho.is answered above)
            if (endpoint.protocol == VmVpnProtocol.HTTP) {
                val headerAudit = runCatching {
                    val echoReq = Request.Builder().url("http://httpbin.org/headers").get().build()
                    client.newCall(echoReq).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            0
                        } else if (
                            (blockedDirectIp.isNotBlank() && body.contains(blockedDirectIp)) ||
                            body.contains("\"X-Forwarded-For\"", ignoreCase = true) ||
                            body.contains("\"Client-Ip\"", ignoreCase = true)
                        ) {
                            2
                        } else if (
                            body.contains("\"Via\"", ignoreCase = true) ||
                            body.contains("\"Forwarded\"", ignoreCase = true) ||
                            body.contains("\"X-Real-Ip\"", ignoreCase = true) ||
                            body.contains("\"Proxy-Connection\"", ignoreCase = true) ||
                            body.contains("\"X-Proxy-Id\"", ignoreCase = true)
                        ) {
                            1
                        } else {
                            0
                        }
                    }
                }.getOrDefault(0)
                if (headerAudit == 2) {
                    return@withContext VerifiedIpResult(
                        success = false,
                        endpoint = endpoint,
                        error = "Transparent HTTP proxy (X-Forwarded-For/IP leak)"
                    )
                }
                if (headerAudit == 1) cleanAnonymity = false
            }

            val latency = (System.currentTimeMillis() - startMs).toInt().coerceAtLeast(1)
            return@withContext VerifiedIpResult(
                success = true,
                endpoint = endpoint,
                exitIp = resolvedIp,
                countryCode = geoJson?.optString("country_code")?.trim().orEmpty(),
                countryName = geoJson?.optString("country")?.trim().orEmpty(),
                city = geoJson?.optString("city")?.trim().orEmpty(),
                timeZoneId = geoJson?.optJSONObject("timezone")?.optString("id")?.trim().orEmpty(),
                latitude = geoJson?.takeIf { it.has("latitude") && !it.isNull("latitude") }?.optDouble("latitude")?.takeIf { !it.isNaN() },
                longitude = geoJson?.takeIf { it.has("longitude") && !it.isNull("longitude") }?.optDouble("longitude")?.takeIf { !it.isNaN() },
                isCleanAnonymity = cleanAnonymity,
                latencyMs = latency
            )
        } catch (e: Exception) {
            VerifiedIpResult(
                success = false,
                endpoint = endpoint,
                error = e.message?.take(60) ?: "Unreachable"
            )
        }
    }

    suspend fun verifyProxyWithGeo(
        endpoint: ParsedProxyEndpoint,
        blockedDirectIp: String = ""
    ): VerifiedIpResult {
        val raw = verifyProxy(endpoint, blockedDirectIp)
        return if (raw.success && raw.exitIp.isNotBlank()) enrichGeoForIp(raw) else raw
    }

    internal suspend fun enrichGeoForIp(result: VerifiedIpResult): VerifiedIpResult = withContext(Dispatchers.IO) {
        if ((result.countryCode.isNotBlank() && result.timeZoneId.isNotBlank()) || result.exitIp.isBlank()) {
            return@withContext result
        }
        val primary = runCatching {
            val req = Request.Builder().url("https://ipwho.is/${result.exitIp}").get().build()
            VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful && body.startsWith("{")) {
                    val json = JSONObject(body)
                    if (json.optBoolean("success", true)) {
                        val cc = normalizeCountryIso(json.optString("country_code").trim())
                        val tzId = json.optJSONObject("timezone")?.optString("id")?.trim().orEmpty()
                        if (cc.isNotBlank() || tzId.isNotBlank()) {
                            return@runCatching result.copy(
                                countryCode = cc.ifBlank { result.countryCode },
                                countryName = json.optString("country").trim().ifBlank { result.countryName },
                                city = json.optString("city").trim().ifBlank { result.city },
                                timeZoneId = tzId.ifBlank { result.timeZoneId },
                                latitude = json.takeIf { it.has("latitude") && !it.isNull("latitude") }?.optDouble("latitude")?.takeIf { !it.isNaN() } ?: result.latitude,
                                longitude = json.takeIf { it.has("longitude") && !it.isNull("longitude") }?.optDouble("longitude")?.takeIf { !it.isNaN() } ?: result.longitude
                            )
                        }
                    }
                }
                null
            }
        }.getOrNull()
        if (primary != null && primary.countryCode.isNotBlank() && primary.timeZoneId.isNotBlank()) {
            return@withContext primary
        }

        val afterIpApi = run {
            val base = primary ?: result
            runCatching {
                val req = Request.Builder()
                    .url("http://ip-api.com/json/${result.exitIp}?fields=status,countryCode,country,city,timezone,lat,lon")
                    .get().build()
                VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && body.startsWith("{")) {
                        val json = JSONObject(body)
                        if (json.optString("status") == "success") {
                            return@runCatching base.copy(
                                countryCode = normalizeCountryIso(json.optString("countryCode").trim()).ifBlank { base.countryCode },
                                countryName = json.optString("country").trim().ifBlank { base.countryName },
                                city = json.optString("city").trim().ifBlank { base.city },
                                timeZoneId = json.optString("timezone").trim().ifBlank { base.timeZoneId },
                                latitude = json.takeIf { it.has("lat") && !it.isNull("lat") }?.optDouble("lat")?.takeIf { !it.isNaN() } ?: base.latitude,
                                longitude = json.takeIf { it.has("lon") && !it.isNull("lon") }?.optDouble("lon")?.takeIf { !it.isNaN() } ?: base.longitude
                            )
                        }
                    }
                }
                base
            }.getOrDefault(base)
        }
        if (afterIpApi.countryCode.isNotBlank() && afterIpApi.timeZoneId.isNotBlank()) {
            return@withContext afterIpApi
        }

        runCatching {
            val req = Request.Builder().url("https://freeipapi.com/api/json/${result.exitIp}").get().build()
            VmProxyNetworkPool.directClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful && body.startsWith("{")) {
                    val json = JSONObject(body)
                    val tzArr = json.optJSONArray("timeZones")
                    val tzVal = tzArr?.optString(0)?.trim().orEmpty()
                    return@runCatching afterIpApi.copy(
                        countryCode = normalizeCountryIso(json.optString("countryCode").trim()).ifBlank { afterIpApi.countryCode },
                        countryName = json.optString("countryName").trim().ifBlank { afterIpApi.countryName },
                        city = json.optString("cityName").trim().ifBlank { afterIpApi.city },
                        timeZoneId = tzVal.ifBlank { afterIpApi.timeZoneId },
                        latitude = json.takeIf { it.has("latitude") && !it.isNull("latitude") }?.optDouble("latitude")?.takeIf { !it.isNaN() } ?: afterIpApi.latitude,
                        longitude = json.takeIf { it.has("longitude") && !it.isNull("longitude") }?.optDouble("longitude")?.takeIf { !it.isNaN() } ?: afterIpApi.longitude
                    )
                }
            }
            afterIpApi
        }.getOrDefault(afterIpApi)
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
        strictCountryOnly: Boolean = false,
        measureSpeed: Boolean = false,
        onNodeVerified: ((VerifiedIpResult) -> Unit)? = null
    ): List<VerifiedIpResult> = withContext(Dispatchers.IO) {
        val targetIso = normalizeCountryIso(preferredCountryCode).takeIf { it.length == 2 }
        val (hostDirectIp, _) = verifyDirectHostIp()
        val candidates = fetchOpenSourceCandidates(
            preferredCountryIso = targetIso,
            maxCandidates = (neededCount * 24).coerceIn(80, 240),
            strictCountryOnly = strictCountryOnly
        )
        if (candidates.isEmpty()) return@withContext emptyList()

        val semaphore = Semaphore(20)
        val geoSem = Semaphore(6)
        val usedIps = Collections.synchronizedSet(HashSet<String>(excludedExitIps))
        if (hostDirectIp.isNotBlank()) usedIps += hostDirectIp
        val enriched = Collections.synchronizedList(mutableListOf<VerifiedIpResult>())

        val scanTargetCount = if (targetIso != null) (neededCount * 2).coerceAtLeast(neededCount + 3) else neededCount
        val matchedCount = AtomicInteger(0)

        for (batch in candidates.chunked(24)) {
            if (matchedCount.get() >= neededCount && enriched.size >= scanTargetCount) break
            val results = coroutineScope {
                batch.map { candidate ->
                    async {
                        semaphore.withPermit {
                            if (BackgroundProxyPingPool.isNodeBlacklisted(candidate.host, candidate.port)) {
                                return@withPermit null
                            }
                            verifyProxy(candidate, blockedDirectIp = hostDirectIp)
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val liveBatch = results.filter { it.success && it.exitIp.isNotBlank() }
                .sortedWith(
                    compareBy<VerifiedIpResult> { if (it.isCleanAnonymity) 0 else 1 }
                        .thenBy { if (it.endpoint.protocol == VmVpnProtocol.HTTP) 1 else 0 }
                        .thenBy { it.latencyMs }
                )
                .filter { res -> usedIps.add(res.exitIp) }
            if (liveBatch.isNotEmpty()) {
                coroutineScope {
                    liveBatch.map { item ->
                        async {
                            val geoItem = geoSem.withPermit {
                                enrichGeoForIp(item).copy(lastVerifiedMs = System.currentTimeMillis())
                            }
                            enriched.add(geoItem)
                            val itemIso = normalizeCountryIso(geoItem.countryCode)
                            val isCountryMatch = targetIso == null || itemIso.equals(targetIso, ignoreCase = true)
                            if (isCountryMatch) {
                                matchedCount.incrementAndGet()
                            }
                            if (isCountryMatch || !strictCountryOnly) {
                                onNodeVerified?.invoke(geoItem)
                            }
                        }
                    }.awaitAll()
                }
            }
            if (targetIso != null && matchedCount.get() >= neededCount) break
            if (targetIso == null && enriched.size >= neededCount) break
        }

        val enrichedList = synchronized(enriched) { enriched.toList() }
        if (enrichedList.isEmpty()) return@withContext emptyList()

        // Measure lightweight throughput (Mbps) only when requested (e.g. background scanner).
        // Interactive VM launches skip this so VMs connect immediately without stalling.
        val rankedPool = if (measureSpeed) {
            val preRanked = rankAndFilterByCountry(
                enriched = enrichedList,
                targetIso = targetIso,
                neededCount = neededCount.coerceAtLeast(1) + 4,
                strictCountryOnly = strictCountryOnly
            )
            val speedSem = Semaphore(2)
            coroutineScope {
                preRanked.mapIndexed { idx, item ->
                    async {
                        if (idx < 6 && !BackgroundProxyPingPool.isNodeBlacklisted(item.endpoint.host, item.endpoint.port)) {
                            speedSem.withPermit {
                                val mbps = measureProxySpeedMbps(item.endpoint)
                                item.copy(
                                    throughputMbps = mbps,
                                    lastVerifiedMs = System.currentTimeMillis()
                                )
                            }
                        } else {
                            item.copy(lastVerifiedMs = System.currentTimeMillis())
                        }
                    }
                }.awaitAll()
            }.sortedWith(BackgroundProxyPingPool.anonymityFirstComparator)
        } else {
            enrichedList.sortedWith(BackgroundProxyPingPool.anonymityFirstComparator)
        }

        rankAndFilterByCountry(
            enriched = rankedPool,
            targetIso = targetIso,
            neededCount = neededCount,
            strictCountryOnly = strictCountryOnly
        )
    }

    /**
     * Lightweight 64 KB throughput probe to estimate real download speed in Mbps
     * without delaying connection setup or burning mobile data.
     */
    suspend fun measureProxySpeedMbps(
        endpoint: ParsedProxyEndpoint,
        bytesToFetch: Int = 65_536
    ): Double = withContext(Dispatchers.IO) {
        val startNs = System.nanoTime()
        runCatching {
            val client = VmProxyNetworkPool.clientForEndpoint(endpoint, timeoutSec = 4L, syncCookies = false)
            val req = Request.Builder()
                .url("https://speed.cloudflare.com/__down?bytes=$bytesToFetch")
                .header("Cache-Control", "no-store")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext 0.0
                val input = resp.body?.byteStream() ?: return@withContext 0.0
                val buf = ByteArray(8192)
                var totalBytes = 0L
                val deadlineNs = startNs + 3_500_000_000L
                while (System.nanoTime() < deadlineNs) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    totalBytes += n
                    if (totalBytes >= bytesToFetch) break
                }
                val elapsedSec = ((System.nanoTime() - startNs).coerceAtLeast(1_000_000L)) / 1_000_000_000.0
                if (totalBytes < 4096L) return@withContext 0.0
                val mbps = (totalBytes * 8.0) / (elapsedSec * 1_000_000.0)
                ((mbps * 100.0).roundToInt() / 100.0).coerceIn(0.05, 500.0)
            }
        }.getOrDefault(0.0)
    }
}

data class BackgroundPoolSnapshot(
    val isScanning: Boolean = false,
    val totalLiveNodes: Int = 0,
    val liveCountByCountry: Map<String, Int> = emptyMap(),
    val bestPingByCountry: Map<String, Int> = emptyMap(),
    val bestMbpsByCountry: Map<String, Double> = emptyMap(),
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
            .take(4)
            .joinToString(" · ") { (iso, cnt) ->
                val ping = bestPingByCountry[iso]
                val mbps = bestMbpsByCountry[iso] ?: 0.0
                when {
                    ping != null && mbps >= 0.1 -> "$iso $cnt (${ping}ms·${"%.1f".format(mbps)}Mb)"
                    ping != null -> "$iso $cnt (${ping}ms)"
                    else -> "$iso $cnt"
                }
            }
        return if (isScanning) "$totalLiveNodes ready ($topParts) · Scanning" else "$totalLiveNodes ready ($topParts)"
    }
}

/**
 * Continuous, persistent background proxy, speed (Mbps), stability & ping pool:
 * - Persists verified nodes & health stats to disk so reopening the app restores warm pools instantly.
 * - Targets up to 50 healthy low-ping nodes per country for zero-wait instant country switching.
 * - Differentiates transient timeouts from hard dead-socket/cert failures so good nodes stay alive.
 * - Serves instant same-country pre-warmed fallback nodes during inline tunnel failover.
 */
object BackgroundProxyPingPool {
    internal const val MAX_NODES_PER_COUNTRY = 50
    private const val SOFT_COOLDOWN_MS = 45_000L
    private const val DEAD_NODE_TTL_MS = 5 * 60_000L
    private const val INSTANT_FRESH_MAX_AGE_MS = 3 * 60_000L
    private const val SAVE_DEBOUNCE_MS = 3_000L

    internal data class NodeHealthStats(
        val consecutivePasses: Int = 1,
        val totalPasses: Int = 1,
        val failCount: Int = 0,
        val emaPingMs: Int = 0,
        val bestMbps: Double = 0.0,
        val lastSeenMs: Long = 0L
    ) {
        val stabilityScore: Int
            get() {
                val total = (totalPasses + failCount).coerceAtLeast(1)
                val successRate = (totalPasses.toDouble() / total.toDouble()) * 70.0
                val streakBonus = (consecutivePasses.coerceAtMost(6) * 5.0)
                val dropPenalty = (failCount.coerceAtMost(8) * 6.0)
                return (successRate + streakBonus - dropPenalty).roundToInt().coerceIn(5, 100)
            }
    }

    private val poolByCountry = ConcurrentHashMap<String, List<VerifiedIpResult>>()
    private val healthByHostPort = ConcurrentHashMap<String, NodeHealthStats>()
    private val deadUntilByHostPort = ConcurrentHashMap<String, Long>()
    private val urgentCountryQueue = java.util.concurrent.ConcurrentLinkedQueue<String>()
    private val _state = MutableStateFlow(BackgroundPoolSnapshot())
    val state: StateFlow<BackgroundPoolSnapshot> = _state.asStateFlow()

    private val started = AtomicBoolean(false)
    private val pausedForInteractive = AtomicBoolean(false)
    private val saveLock = Any()
    private var scannerJob: Job? = null

    @Volatile
    private var persistenceFile: File? = null

    @Volatile
    private var lastSavedAtMs: Long = 0L

    @Volatile
    private var cachedDirectHostIp: String = ""

    fun setPausedForInteractiveConnect(paused: Boolean) {
        pausedForInteractive.set(paused)
    }

    fun isPausedForInteractiveConnect(): Boolean = pausedForInteractive.get()

    /**
     * Request urgent background warming for a specific country (e.g. when a user selects
     * a country whose pre-warmed node count is low).
     */
    fun warmCountryUrgent(countryIso: String) {
        val norm = VmProxyHealthService.normalizeCountryIso(countryIso)
        if (norm.length == 2 && !urgentCountryQueue.contains(norm)) {
            urgentCountryQueue.add(norm)
        }
    }

    /**
     * Attaches a local disk file for persisting verified warm nodes across app restarts.
     * Immediately restores any previously saved healthy nodes so country connect is instant on launch.
     */
    fun attachStorage(file: File) {
        persistenceFile = file
        loadFromStorage(file)
    }

    private fun escapeJson(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun unescapeJson(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    '\\' -> sb.append('\\')
                    '"' -> sb.append('"')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    else -> sb.append(raw[i + 1])
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun extractJsonString(obj: String, key: String): String {
        val regex = Regex(""""$key"\s*:\s*"((?:\\.|[^"\\])*)"""")
        return regex.find(obj)?.groupValues?.get(1)?.let { unescapeJson(it) }.orEmpty()
    }

    private fun extractJsonLong(obj: String, key: String): Long? {
        val regex = Regex(""""$key"\s*:\s*(-?\d+)""")
        return regex.find(obj)?.groupValues?.get(1)?.toLongOrNull()
    }

    private fun extractJsonDouble(obj: String, key: String): Double? {
        val regex = Regex(""""$key"\s*:\s*(-?\d+(?:\.\d+)?)""")
        return regex.find(obj)?.groupValues?.get(1)?.toDoubleOrNull()
    }

    private fun extractJsonBoolean(obj: String, key: String, default: Boolean): Boolean {
        val regex = Regex(""""$key"\s*:\s*(true|false)""")
        return regex.find(obj)?.groupValues?.get(1)?.toBooleanStrictOrNull() ?: default
    }

    /**
     * Pure-JVM atomic JSON persistence (avoids Android org.json stubs during JVM unit tests).
     */
    internal fun saveToStorage(force: Boolean = false) {
        val target = persistenceFile ?: return
        val now = System.currentTimeMillis()
        if (!force && (now - lastSavedAtMs) < SAVE_DEBOUNCE_MS) return
        synchronized(saveLock) {
            if (!force && (System.currentTimeMillis() - lastSavedAtMs) < SAVE_DEBOUNCE_MS) return
            runCatching {
                val sb = StringBuilder(4096)
                sb.append("[\n")
                var first = true
                poolByCountry.entries.sortedBy { it.key }.forEach { (iso, list) ->
                    list.take(MAX_NODES_PER_COUNTRY).forEach { item ->
                        if (!first) sb.append(",\n")
                        first = false
                        val latPart = item.latitude?.toString() ?: "null"
                        val lonPart = item.longitude?.toString() ?: "null"
                        sb.append("""{"iso":"${escapeJson(iso)}","proto":"${escapeJson(item.endpoint.protocol.key)}","host":"${escapeJson(item.endpoint.host)}","port":${item.endpoint.port},"user":"${escapeJson(item.endpoint.username)}","pass":"${escapeJson(item.endpoint.password)}","ip":"${escapeJson(item.exitIp)}","cc":"${escapeJson(item.countryCode)}","cn":"${escapeJson(item.countryName)}","city":"${escapeJson(item.city)}","tz":"${escapeJson(item.timeZoneId)}","lat":$latPart,"lon":$lonPart,"clean":${item.isCleanAnonymity},"ping":${item.latencyMs},"mbps":${item.throughputMbps},"stab":${item.stabilityScore},"cp":${item.consecutivePasses},"fc":${item.failCount},"ts":${item.lastVerifiedMs}}""")
                    }
                }
                sb.append("\n]")
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(sb.toString(), StandardCharsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(sb.toString(), StandardCharsets.UTF_8)
                    tmp.delete()
                }
                lastSavedAtMs = System.currentTimeMillis()
            }
        }
    }

    internal fun loadFromStorage(file: File): Int {
        if (!file.exists() || !file.isFile) return 0
        return runCatching {
            val raw = file.readText(StandardCharsets.UTF_8)
            if (raw.isBlank()) return 0
            val objRegex = Regex("""\{[^{}]*\}""")
            val loadedByIso = HashMap<String, MutableList<VerifiedIpResult>>()
            var loadedCount = 0
            objRegex.findAll(raw).forEach { match ->
                val obj = match.value
                val host = extractJsonString(obj, "host").trim()
                val port = extractJsonLong(obj, "port")?.toInt() ?: 0
                val exitIp = extractJsonString(obj, "ip").trim()
                val iso = VmProxyHealthService.normalizeCountryIso(
                    extractJsonString(obj, "iso").ifBlank { extractJsonString(obj, "cc") }
                )
                if (host.isEmpty() || port !in 1..65535 || exitIp.isEmpty() || iso.length != 2) return@forEach
                val proto = VmVpnProtocol.fromKey(extractJsonString(obj, "proto"))
                val ep = ParsedProxyEndpoint(
                    protocol = proto,
                    host = host,
                    port = port,
                    username = extractJsonString(obj, "user"),
                    password = extractJsonString(obj, "pass")
                )
                val ping = (extractJsonLong(obj, "ping")?.toInt() ?: 0).coerceAtLeast(1)
                val mbps = (extractJsonDouble(obj, "mbps") ?: 0.0).coerceAtLeast(0.0)
                val cp = (extractJsonLong(obj, "cp")?.toInt() ?: 1).coerceIn(1, 50)
                val fc = (extractJsonLong(obj, "fc")?.toInt() ?: 0).coerceIn(0, 10)
                val ts = extractJsonLong(obj, "ts") ?: 0L
                val stab = (extractJsonLong(obj, "stab")?.toInt() ?: 70).coerceIn(5, 100)
                val lat = extractJsonDouble(obj, "lat")
                val lon = extractJsonDouble(obj, "lon")
                val item = VerifiedIpResult(
                    success = true,
                    endpoint = ep,
                    exitIp = exitIp,
                    countryCode = extractJsonString(obj, "cc").ifBlank { iso },
                    countryName = extractJsonString(obj, "cn"),
                    city = extractJsonString(obj, "city"),
                    timeZoneId = extractJsonString(obj, "tz"),
                    latitude = lat,
                    longitude = lon,
                    isCleanAnonymity = extractJsonBoolean(obj, "clean", true),
                    latencyMs = ping,
                    throughputMbps = mbps,
                    stabilityScore = stab,
                    consecutivePasses = cp,
                    failCount = fc,
                    lastVerifiedMs = ts
                )
                healthByHostPort[hostPortKey(host, port)] = NodeHealthStats(
                    consecutivePasses = cp,
                    totalPasses = cp.coerceAtLeast(1),
                    failCount = fc,
                    emaPingMs = ping,
                    bestMbps = mbps,
                    lastSeenMs = ts
                )
                loadedByIso.getOrPut(iso) { mutableListOf() }.add(item)
                loadedCount++
            }
            loadedByIso.forEach { (iso, list) ->
                val existing = poolByCountry[iso].orEmpty()
                poolByCountry[iso] = sortByPingAndAnonymity(existing + list)
            }
            if (loadedCount > 0) {
                publishSnapshot(isScanning = _state.value.isScanning)
            }
            loadedCount
        }.getOrDefault(0)
    }

    private fun hostPortKey(host: String, port: Int): String = "${host.trim()}:$port"

    private fun endpointKey(ep: ParsedProxyEndpoint): String =
        "${ep.protocol.key}:${ep.host.trim()}:${ep.port}"

    internal fun compositeQualityScore(item: VerifiedIpResult): Double {
        val stabilityPart = item.stabilityScore.coerceIn(0, 100) * 0.45
        val mbpsPart = if (item.throughputMbps > 0.0) {
            minOf(item.throughputMbps, 25.0) * 2.0 // up to +50 pts for fast throughput
        } else {
            10.0 // neutral baseline when unmeasured yet
        }
        val pingPart = when {
            item.latencyMs <= 0 -> 10.0
            item.latencyMs <= 250 -> 35.0
            item.latencyMs <= 600 -> 28.0
            item.latencyMs <= 1200 -> 20.0
            item.latencyMs <= 2500 -> 12.0
            else -> 4.0
        }
        val streakBonus = item.consecutivePasses.coerceAtMost(5) * 2.0
        val failPenalty = item.failCount.coerceAtMost(6) * 8.0
        return stabilityPart + mbpsPart + pingPart + streakBonus - failPenalty
    }

    internal val anonymityFirstComparator: Comparator<VerifiedIpResult> =
        compareBy<VerifiedIpResult> { if (it.isCleanAnonymity) 0 else 1 }
            .thenBy {
                when (it.endpoint.protocol) {
                    VmVpnProtocol.SOCKS5 -> 0
                    VmVpnProtocol.HTTPS -> 1
                    VmVpnProtocol.SOCKS4 -> 2
                    else -> 3
                }
            }
            .thenByDescending { compositeQualityScore(it) }
            .thenBy { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }

    internal fun sortByPingAndAnonymity(list: List<VerifiedIpResult>): List<VerifiedIpResult> {
        return list
            .filter { it.success && it.exitIp.isNotBlank() && !isNodeBlacklisted(it.endpoint.host, it.endpoint.port) }
            .distinctBy { endpointKey(it.endpoint) }
            .sortedWith(anonymityFirstComparator)
            .take(MAX_NODES_PER_COUNTRY)
    }

    fun isNodeBlacklisted(host: String, port: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        val key = hostPortKey(host, port)
        val until = deadUntilByHostPort[key] ?: return false
        if (nowMs >= until) {
            deadUntilByHostPort.remove(key)
            return false
        }
        return true
    }

    /**
     * Returns true when a cached verified node was checked recently enough to assign
     * instantaneously (0ms wait) when a user switches countries.
     */
    fun isNodeFreshForInstantUse(
        item: VerifiedIpResult,
        maxAgeMs: Long = INSTANT_FRESH_MAX_AGE_MS,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!item.success || item.exitIp.isBlank()) return false
        if (isNodeBlacklisted(item.endpoint.host, item.endpoint.port, nowMs)) return false
        val age = nowMs - item.lastVerifiedMs
        return item.lastVerifiedMs > 0L && age in 0L..maxAgeMs
    }

    fun markNodePassed(endpoint: ParsedProxyEndpoint, latencyMs: Int, throughputMbps: Double = 0.0) {
        val hpKey = hostPortKey(endpoint.host, endpoint.port)
        val now = System.currentTimeMillis()
        deadUntilByHostPort.remove(hpKey)
        healthByHostPort.compute(hpKey) { _, prev ->
            if (prev == null) {
                NodeHealthStats(
                    consecutivePasses = 1,
                    totalPasses = 1,
                    failCount = 0,
                    emaPingMs = latencyMs.coerceAtLeast(1),
                    bestMbps = throughputMbps.coerceAtLeast(0.0),
                    lastSeenMs = now
                )
            } else {
                val nextPing = if (latencyMs > 0 && prev.emaPingMs > 0) {
                    ((prev.emaPingMs * 0.65) + (latencyMs * 0.35)).roundToInt().coerceAtLeast(1)
                } else {
                    if (latencyMs > 0) latencyMs else prev.emaPingMs
                }
                val nextMbps = if (throughputMbps > 0.0) {
                    maxOf(prev.bestMbps * 0.7 + throughputMbps * 0.3, throughputMbps)
                } else {
                    prev.bestMbps
                }
                prev.copy(
                    consecutivePasses = (prev.consecutivePasses + 1).coerceAtMost(50),
                    totalPasses = prev.totalPasses + 1,
                    failCount = (prev.failCount - 1).coerceAtLeast(0),
                    emaPingMs = nextPing,
                    bestMbps = (nextMbps * 100.0).roundToInt() / 100.0,
                    lastSeenMs = now
                )
            }
        }
    }

    fun markNodeFailed(host: String, port: Int, hardDrop: Boolean = false) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty() || port <= 0) return
        val hpKey = hostPortKey(cleanHost, port)
        val now = System.currentTimeMillis()
        val updated = healthByHostPort.compute(hpKey) { _, prev ->
            if (prev == null) {
                NodeHealthStats(
                    consecutivePasses = 0,
                    totalPasses = 0,
                    failCount = 1,
                    lastSeenMs = now
                )
            } else {
                prev.copy(
                    consecutivePasses = 0,
                    failCount = prev.failCount + 1,
                    lastSeenMs = now
                )
            }
        }
        val fails = updated?.failCount ?: 1
        when {
            hardDrop || fails >= 3 -> {
                deadUntilByHostPort[hpKey] = now + DEAD_NODE_TTL_MS
                evictNode(cleanHost, port)
            }
            fails == 2 -> {
                // Brief soft cooldown so the router rotates off it without wiping a healthy pool
                deadUntilByHostPort[hpKey] = now + SOFT_COOLDOWN_MS
            }
        }
    }

    private fun applyHealthStats(item: VerifiedIpResult): VerifiedIpResult {
        val hpKey = hostPortKey(item.endpoint.host, item.endpoint.port)
        val stats = healthByHostPort[hpKey] ?: return item.copy(
            lastVerifiedMs = if (item.lastVerifiedMs > 0L) item.lastVerifiedMs else System.currentTimeMillis()
        )
        return item.copy(
            latencyMs = if (stats.emaPingMs > 0 && item.latencyMs > 0) {
                ((stats.emaPingMs * 0.5) + (item.latencyMs * 0.5)).roundToInt().coerceAtLeast(1)
            } else {
                item.latencyMs.takeIf { it > 0 } ?: stats.emaPingMs
            },
            throughputMbps = if (item.throughputMbps > 0.0) maxOf(item.throughputMbps, stats.bestMbps) else stats.bestMbps,
            stabilityScore = stats.stabilityScore,
            consecutivePasses = stats.consecutivePasses.coerceAtLeast(1),
            failCount = stats.failCount,
            lastVerifiedMs = System.currentTimeMillis()
        )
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
                val hp = hostPortKey(item.endpoint.host, item.endpoint.port)
                item.exitIp !in excludeExitIps &&
                    hp !in excludeHostPorts &&
                    !isNodeBlacklisted(item.endpoint.host, item.endpoint.port)
            }
            .sortedWith(anonymityFirstComparator)
    }

    /**
     * Synchronous zero-latency lookup for inline same-country failover on OkHttp threads.
     * Picks the highest quality non-blacklisted cached node in the exact same country.
     */
    fun pickBestCachedFallbackForCountry(
        countryIso: String,
        excludeHostPorts: Set<String> = emptySet()
    ): VerifiedIpResult? {
        return getTopNodesForCountry(
            countryIso = countryIso,
            excludeExitIps = emptySet(),
            excludeHostPorts = excludeHostPorts
        ).firstOrNull()
    }

    fun recordVerifiedNodes(nodes: List<VerifiedIpResult>) {
        if (nodes.isEmpty()) return
        var anyAdded = false
        nodes.filter { it.success && it.exitIp.isNotBlank() }.forEach { rawItem ->
            markNodePassed(rawItem.endpoint, rawItem.latencyMs, rawItem.throughputMbps)
            val item = applyHealthStats(rawItem)
            val iso = VmProxyHealthService.normalizeCountryIso(item.countryCode)
            if (iso.length == 2) {
                val existing = poolByCountry[iso].orEmpty()
                    .filterNot { endpointKey(it.endpoint) == endpointKey(item.endpoint) || it.exitIp == item.exitIp }
                poolByCountry[iso] = sortByPingAndAnonymity(existing + item)
                anyAdded = true
            }
        }
        if (anyAdded) {
            publishSnapshot(isScanning = _state.value.isScanning)
            saveToStorage(force = false)
        }
    }

    fun evictNode(host: String, port: Int) {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty() || port <= 0) return
        VmProxyNetworkPool.evictEndpointClient(cleanHost, port)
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
            saveToStorage(force = false)
        }
    }

    fun clearForTests() {
        poolByCountry.clear()
        healthByHostPort.clear()
        deadUntilByHostPort.clear()
        urgentCountryQueue.clear()
        cachedDirectHostIp = ""
        persistenceFile = null
        lastSavedAtMs = 0L
        _state.value = BackgroundPoolSnapshot()
    }

    private fun publishSnapshot(isScanning: Boolean, statusOverride: String? = null) {
        val counts = LinkedHashMap<String, Int>()
        val bestPings = LinkedHashMap<String, Int>()
        val bestMbps = LinkedHashMap<String, Double>()
        var total = 0
        poolByCountry.entries
            .sortedBy { it.key }
            .forEach { (iso, items) ->
                if (items.isNotEmpty()) {
                    counts[iso] = items.size
                    bestPings[iso] = items.minOf { it.latencyMs }
                    bestMbps[iso] = items.maxOf { it.throughputMbps }
                    total += items.size
                }
            }
        val current = _state.value
        val nextSnap = BackgroundPoolSnapshot(
            isScanning = isScanning,
            totalLiveNodes = total,
            liveCountByCountry = counts,
            bestPingByCountry = bestPings,
            bestMbpsByCountry = bestMbps,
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

        // 1. Live re-ping top cached highest-quality candidates for instant response
        val cachedCandidates = getTopNodesForCountry(
            countryIso = normIso,
            excludeExitIps = excludedExitIps,
            excludeHostPorts = excludeHostPorts
        )
        for (candidate in cachedCandidates.take(8)) {
            val recheck = VmProxyHealthService.verifyProxy(
                endpoint = candidate.endpoint,
                blockedDirectIp = cachedDirectHostIp
            )
            if (recheck.success && recheck.exitIp.isNotBlank()) {
                val merged = recheck.copy(
                    countryCode = recheck.countryCode.ifBlank { candidate.countryCode },
                    countryName = recheck.countryName.ifBlank { candidate.countryName },
                    city = recheck.city.ifBlank { candidate.city },
                    timeZoneId = recheck.timeZoneId.ifBlank { candidate.timeZoneId },
                    latitude = recheck.latitude ?: candidate.latitude,
                    longitude = recheck.longitude ?: candidate.longitude,
                    throughputMbps = candidate.throughputMbps
                )
                val enriched = if (merged.timeZoneId.isBlank() || merged.countryCode.isBlank()) {
                    VmProxyHealthService.enrichGeoForIp(merged)
                } else {
                    merged
                }
                recordVerifiedNodes(listOf(enriched))
                return@withContext applyHealthStats(enriched)
            } else {
                val isHard = recheck.error.contains("refused", ignoreCase = true) ||
                    recheck.error.contains("blocklisted", ignoreCase = true) ||
                    recheck.error.contains("Transparent", ignoreCase = true) ||
                    recheck.error.contains("unreachable", ignoreCase = true)
                markNodeFailed(candidate.endpoint.host, candidate.endpoint.port, hardDrop = isHard)
            }
        }

        if (!allowFreshFetch) return@withContext null

        // 2. Fresh on-demand fetch if cached pool dried up
        val freshList = VmProxyHealthService.findWorkingUniqueProxies(
            neededCount = 10,
            preferredCountryCode = normIso,
            excludedExitIps = excludedExitIps,
            strictCountryOnly = true,
            measureSpeed = false,
            onNodeVerified = { recordVerifiedNodes(listOf(it)) }
        ).filter {
            val hp = hostPortKey(it.endpoint.host, it.endpoint.port)
            hp !in excludeHostPorts && !isNodeBlacklisted(it.endpoint.host, it.endpoint.port)
        }.sortedWith(anonymityFirstComparator)

        if (freshList.isNotEmpty()) {
            recordVerifiedNodes(freshList)
            saveToStorage(force = false)
            return@withContext applyHealthStats(freshList.first())
        }
        null
    }

    private suspend fun waitIfPausedBriefly() {
        var waitedMs = 0L
        while (pausedForInteractive.get() && waitedMs < 8_000L) {
            delay(400L)
            waitedMs += 400L
        }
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

                    publishSnapshot(isScanning = true)

                    // Step A: Refresh persisted/cached nodes softly so dead ones rotate without wiping pools
                    if (poolByCountry.isNotEmpty() && cycle > 0) {
                        repingStoredNodes(cachedDirectHostIp)
                    } else if (poolByCountry.isNotEmpty() && cycle == 0) {
                        // On launch, softly verify restored disk-cached nodes in background right away
                        repingStoredNodes(cachedDirectHostIp)
                    }

                    // Step B: Fast warm scan (target 20 nodes on cycle 0, grow up to 50 per country over cycles)
                    val urgent = mutableListOf<String>()
                    while (true) {
                        val next = urgentCountryQueue.poll() ?: break
                        urgent += next
                    }
                    val scanBatch = if (cycle == 0) {
                        (urgent + orderedCountries).distinct()
                    } else {
                        val lowPool = orderedCountries.filter { (poolByCountry[it]?.size ?: 0) < 30 }
                        val rotating = orderedCountries.drop((cycle * 5) % orderedCountries.size).take(5)
                        (urgent + priorityIsos + lowPool + rotating).distinct()
                    }

                    val targetPerCountry = if (cycle == 0) 20 else 30
                    scanBatch.forEach { iso ->
                        if (!isActive) return@forEach
                        // Always drain any urgent country requested mid-scan first
                        val urgentNext = urgentCountryQueue.poll()
                        val targetIso = if (urgentNext != null) urgentNext else iso
                        waitIfPausedBriefly()
                        if (!isActive) return@forEach
                        val currentCount = poolByCountry[targetIso]?.size ?: 0
                        if (cycle > 0 && currentCount >= MAX_NODES_PER_COUNTRY) return@forEach
                        val fetchTarget = (targetPerCountry - currentCount).coerceIn(8, 25)
                        val found = VmProxyHealthService.findWorkingUniqueProxies(
                            neededCount = fetchTarget,
                            preferredCountryCode = targetIso,
                            strictCountryOnly = true,
                            measureSpeed = false,
                            onNodeVerified = { verified ->
                                recordVerifiedNodes(listOf(verified))
                            }
                        )
                        if (found.isNotEmpty()) {
                            recordVerifiedNodes(found)
                        }
                    }

                    saveToStorage(force = true)
                    publishSnapshot(isScanning = false)
                }.onFailure {
                    saveToStorage(force = false)
                    publishSnapshot(isScanning = false)
                }
                cycle++
                delay(20_000L)
            }
        }
    }

    private suspend fun repingStoredNodes(hostDirectIp: String) = coroutineScope {
        val sem = Semaphore(16)
        val speedSem = Semaphore(2)
        val snapshot = poolByCountry.entries.map { it.key to it.value }
        snapshot.forEach { (iso, list) ->
            if (list.isEmpty()) return@forEach
            waitIfPausedBriefly()
            if (!isActive) return@forEach
            val checked = list.mapIndexed { idx, item ->
                async {
                    sem.withPermit {
                        val probe = VmProxyHealthService.verifyProxy(item.endpoint, blockedDirectIp = hostDirectIp)
                        if (probe.success && probe.exitIp.isNotBlank()) {
                            val measuredMbps = if (item.throughputMbps <= 0.0 && idx < 4) {
                                speedSem.withPermit { VmProxyHealthService.measureProxySpeedMbps(item.endpoint) }
                            } else {
                                item.throughputMbps
                            }
                            markNodePassed(item.endpoint, probe.latencyMs, measuredMbps)
                            val merged = probe.copy(
                                countryCode = probe.countryCode.ifBlank { item.countryCode },
                                countryName = probe.countryName.ifBlank { item.countryName },
                                city = probe.city.ifBlank { item.city },
                                timeZoneId = probe.timeZoneId.ifBlank { item.timeZoneId },
                                latitude = probe.latitude ?: item.latitude,
                                longitude = probe.longitude ?: item.longitude,
                                throughputMbps = measuredMbps
                            )
                            val enriched = if (merged.timeZoneId.isBlank() || merged.countryCode.isBlank()) {
                                VmProxyHealthService.enrichGeoForIp(merged)
                            } else {
                                merged
                            }
                            applyHealthStats(enriched)
                        } else {
                            // Soft failure on background reping so 1 transient blip never wipes a country pool
                            val isHard = probe.error.contains("Transparent", ignoreCase = true) ||
                                probe.error.contains("blocklisted", ignoreCase = true)
                            markNodeFailed(item.endpoint.host, item.endpoint.port, hardDrop = isHard)
                            if (isNodeBlacklisted(item.endpoint.host, item.endpoint.port)) null else item
                        }
                    }
                }
            }.awaitAll().filterNotNull()
            poolByCountry[iso] = sortByPingAndAnonymity(checked)
        }
        saveToStorage(force = false)
        publishSnapshot(isScanning = true)
    }
}
