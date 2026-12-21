package com.example.network

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

enum class OpenSourceVpnProvider(
    val key: String,
    val title: String,
    val shortLabel: String,
    val protocolBadge: String
) {
    AUTO_ALL("AUTO_ALL", "Auto (All 10 Open VPNs)", "Auto-10", "10 Open-Source Engines"),
    CLOUDFLARE_WARP("CLOUDFLARE_WARP", "Cloudflare WARP", "WARP", "WireGuard"),
    VPN_GATE("VPN_GATE", "VPN Gate (筑波大学)", "VPN Gate", "OpenVPN"),
    RISEUP_VPN("RISEUP_VPN", "RiseupVPN (LEAP)", "RiseupVPN", "OpenVPN"),
    CALYX_VPN("CALYX_VPN", "CalyxVPN (LEAP)", "CalyxVPN", "OpenVPN"),
    VPNGATE_MIRROR("VPNGATE_MIRROR", "VPN Gate Mirror (GitHub)", "VG Mirror", "OpenVPN"),
    VPN_BOOK("VPN_BOOK", "VPNBook FreeVPN", "VPNBook", "OpenVPN"),
    AUTO_OVPN("AUTO_OVPN", "Auto-OVPN (GitHub)", "Auto-OVPN", "OpenVPN"),
    IPSPEED_VPN("IPSPEED_VPN", "IPSpeed OpenVPN", "IPSpeed", "OpenVPN"),
    FREE_OPENVPN("FREE_OPENVPN", "FreeOpenVPN Org", "FreeOVPN", "OpenVPN"),
    VPN_JANTIT("VPN_JANTIT", "VPN Jantit OpenVPN", "VPN Jantit", "OpenVPN");

    companion object {
        fun fromKey(key: String?): OpenSourceVpnProvider =
            entries.find { it.key.equals(key, ignoreCase = true) } ?: AUTO_ALL
    }
}

data class VpnGateServer(
    val hostName: String,
    val ip: String,
    val score: Long,
    val pingMs: Int,
    val speedMbps: Int,
    val countryLong: String,
    val countryShort: String,
    val sessions: Int,
    val ovpnBase64: String,
    val parsedConfig: ParsedOvpnConfig?
)

data class VpnBookServer(
    val id: String,
    val hostName: String,
    val countryCode: String,
    val countryName: String,
    val zipUrl: String,
    val tcpPort: Int = 443,
    val username: String = "vpnbook"
)

data class VpnBookCatalog(
    val servers: List<VpnBookServer>,
    val detectedPassword: String = "",
    val passwordImageUrl: String = ""
)

data class LeapGatewayCandidate(
    val host: String,
    val ip: String,
    val port: Int,
    val useTcp: Boolean,
    val countryCode: String,
    val locationName: String,
    val cipherName: String,
    val authDigest: String,
    val caPem: String,
    val certPem: String,
    val keyPem: String
) {
    fun toParsedOvpnConfig(): ParsedOvpnConfig = ParsedOvpnConfig(
        remoteHost = ip.ifBlank { host },
        remotePort = port,
        useTcp = useTcp,
        cipherName = cipherName.ifBlank { "AES-256-GCM" },
        authDigest = authDigest.ifBlank { "SHA512" },
        caPem = caPem,
        certPem = certPem,
        keyPem = keyPem,
        requiresUserPass = false
    )
}

data class CommunityOvpnCandidate(
    val sourceName: String,
    val label: String,
    val countryCode: String,
    val configUrl: String,
    val username: String = "",
    val password: String = ""
)

data class LiveExitProbeResult(
    val success: Boolean,
    val exitIp: String = "",
    val countryCode: String = "",
    val countryName: String = "",
    val city: String = "",
    val timeZoneId: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val warpActive: Boolean = false,
    val error: String = ""
)

object OpenSourceVpnProviders {
    // Dedicated unproxied OkHttp client for fetching open-source VPN directories
    private val directoryClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(VmProxyNetworkPool.preferIpv4Dns)
            .connectTimeout(9, TimeUnit.SECONDS)
            .readTimeout(16, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val defaultWarpEndpoints = listOf(
        "162.159.192.1" to 2408,
        "162.159.193.1" to 2408,
        "162.159.195.1" to 2408,
        "188.114.96.1" to 2408,
        "188.114.97.1" to 2408,
        "162.159.192.1" to 500,
        "162.159.193.1" to 1701,
        "162.159.195.1" to 4500
    )

    private val defaultVpnBookServers = listOf(
        VpnBookServer("us1", "us1.vpnbook.com", "US", "United States", "https://www.vpnbook.com/free-openvpn-account/vpnbook-openvpn-us1.zip"),
        VpnBookServer("us2", "us2.vpnbook.com", "US", "United States", "https://www.vpnbook.com/free-openvpn-account/vpnbook-openvpn-us2.zip"),
        VpnBookServer("uk1", "uk1.vpnbook.com", "GB", "United Kingdom", "https://www.vpnbook.com/free-openvpn-account/vpnbook-openvpn-uk1.zip"),
        VpnBookServer("ca196", "ca196.vpnbook.com", "CA", "Canada", "https://www.vpnbook.com/free-openvpn-account/vpnbook-openvpn-ca196.zip"),
        VpnBookServer("ca222", "ca222.vpnbook.com", "CA", "Canada", "https://www.vpnbook.com/free-openvpn-account/vpnbook-openvpn-ca222.zip"),
        VpnBookServer("fr1", "fr1.vpnbook.com", "FR", "France", "https://www.vpnbook.com/free-openvpn-account/vpnbook-openvpn-fr1.zip"),
        VpnBookServer("fr8", "fr8.vpnbook.com", "FR", "France", "https://www.vpnbook.com/free-openvpn-account/vpnbook-openvpn-fr8.zip"),
        VpnBookServer("de4", "de4.vpnbook.com", "DE", "Germany", "https://www.vpnbook.com/free-openvpn-account/vpnbook-openvpn-de4.zip"),
        VpnBookServer("de20", "de20.vpnbook.com", "DE", "Germany", "https://www.vpnbook.com/free-openvpn-account/vpnbook-openvpn-de20.zip"),
        VpnBookServer("pl226", "pl226.vpnbook.com", "PL", "Poland", "https://www.vpnbook.com/free-openvpn-account/vpnbook-openvpn-pl226.zip")
    )

    internal fun decodeBase64Flexible(b64: String): ByteArray? {
        val clean = b64.replace("\\s+".toRegex(), "")
        if (clean.isBlank()) return null
        val normalized = clean.replace('-', '+').replace('_', '/')
        val padded = when (normalized.length % 4) {
            0 -> normalized
            2 -> "$normalized=="
            3 -> "$normalized="
            else -> return null
        }
        val out = ByteArray((padded.length / 4) * 3)
        var outIdx = 0
        var i = 0
        while (i < padded.length) {
            val c0 = base64Value(padded[i])
            val c1 = base64Value(padded[i + 1])
            val ch2 = padded[i + 2]
            val ch3 = padded[i + 3]
            val c2 = if (ch2 == '=') 0 else base64Value(ch2)
            val c3 = if (ch3 == '=') 0 else base64Value(ch3)
            if (c0 < 0 || c1 < 0 || (ch2 != '=' && c2 < 0) || (ch3 != '=' && c3 < 0)) return null
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (ch2 != '=') out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            if (ch3 != '=') out[outIdx++] = (triple and 0xFF).toByte()
            i += 4
        }
        return out.copyOf(outIdx)
    }

    private fun base64Value(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch - 'A'
        in 'a'..'z' -> ch - 'a' + 26
        in '0'..'9' -> ch - '0' + 52
        '+' -> 62
        '/' -> 63
        else -> -1
    }

    private fun httpGetText(url: String): String = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Android 14) Chrome/131.0 DroidSpace/1.0")
            .get()
            .build()
        directoryClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
        }
    }.getOrDefault("")

    private fun httpGetBytes(url: String): ByteArray? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Android 14) Chrome/131.0 DroidSpace/1.0")
            .get()
            .build()
        directoryClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.bytes() else null
        }
    }.getOrNull()

    // =========================================================================
    // 1. CLOUDFLARE WARP (WireGuard)
    // =========================================================================
    suspend fun registerCloudflareWarp(): List<WireGuardWarpConfig> = withContext(Dispatchers.IO) {
        val privBytes = WireGuardCrypto.generatePrivateKey()
        val pubBytes = WireGuardCrypto.publicKey(privBytes)
        val privBase64 = Base64.encodeToString(privBytes, Base64.NO_WRAP)
        val pubBase64 = Base64.encodeToString(pubBytes, Base64.NO_WRAP)

        val isoNow = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        val payload = JSONObject().apply {
            put("key", pubBase64)
            put("install_id", "")
            put("fcm_token", "")
            put("tos", isoNow)
            put("type", "Android")
            put("locale", "en_US")
        }.toString()

        val apiEndpoints = listOf(
            "https://api.cloudflareclient.com/v0a2158/reg",
            "https://api.cloudflareclient.com/v0a2483/reg"
        )
        for (url in apiEndpoints) {
            val configs = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("CF-Client-Version", "a-6.30-3596")
                    .header("User-Agent", "okhttp/3.12.1")
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .post(payload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                    .build()
                directoryClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && body.startsWith("{")) {
                        parseWarpRegistrationResponse(body, privBase64)
                    } else {
                        emptyList()
                    }
                }
            }.getOrDefault(emptyList())
            if (configs.isNotEmpty()) return@withContext configs
        }
        emptyList()
    }

    internal fun parseWarpRegistrationResponse(jsonBody: String, clientPrivBase64: String): List<WireGuardWarpConfig> {
        if (!jsonBody.trimStart().startsWith("{")) return emptyList()
        val peerPub = Regex(""""public_key"\s*:\s*"([^"]+)"""").find(jsonBody)?.groupValues?.get(1)?.trim().orEmpty()
        if (peerPub.isBlank()) return emptyList()

        val clientIdB64 = Regex(""""client_id"\s*:\s*"([^"]+)"""").find(jsonBody)?.groupValues?.get(1)?.trim().orEmpty()
        val reserved = if (clientIdB64.isNotBlank()) {
            (decodeBase64Flexible(clientIdB64) ?: ByteArray(3)).copyOf(3)
        } else {
            ByteArray(3)
        }

        val addrsBlock = Regex(""""addresses"\s*:\s*\{([^}]*)\}""", RegexOption.DOT_MATCHES_ALL)
            .find(jsonBody)?.groupValues?.get(1).orEmpty()
        val v4 = Regex(""""v4"\s*:\s*"([^"]+)"""").find(addrsBlock)?.groupValues?.get(1)
            ?.substringBefore('/')?.trim()?.ifBlank { "172.16.0.2" } ?: "172.16.0.2"

        val epBlock = Regex(""""endpoint"\s*:\s*\{([^}]*)\}""", RegexOption.DOT_MATCHES_ALL)
            .find(jsonBody)?.groupValues?.get(1).orEmpty()
        val hostRaw = Regex(""""v4"\s*:\s*"([^"]+)"""").find(epBlock)?.groupValues?.get(1)?.trim()
            ?: Regex(""""host"\s*:\s*"([^"]+)"""").find(epBlock)?.groupValues?.get(1)?.trim()
            ?: "162.159.192.1:2408"

        val epHost = hostRaw.substringBefore(':').ifBlank { "162.159.192.1" }
        val epPort = hostRaw.substringAfter(':', "2408").toIntOrNull() ?: 2408

        val orderedEndpoints = buildList {
            add(epHost to epPort)
            defaultWarpEndpoints.forEach { pair ->
                if (pair.first != epHost || pair.second != epPort) add(pair)
            }
        }
        return orderedEndpoints.map { (h, p) ->
            WireGuardWarpConfig(
                clientPrivateKeyBase64 = clientPrivBase64,
                peerPublicKeyBase64 = peerPub,
                clientAddressV4 = v4,
                endpointHost = h,
                endpointPort = p,
                reservedBytes = reserved
            )
        }
    }

    // =========================================================================
    // 2. VPN GATE (University of Tsukuba CSV API)
    // =========================================================================
    suspend fun fetchVpnGateServers(preferredCountryIso: String? = null): List<VpnGateServer> = withContext(Dispatchers.IO) {
        val urls = listOf(
            "https://www.vpngate.net/api/iphone/",
            "http://www.vpngate.net/api/iphone/",
            "https://download.vpngate.jp/api/iphone/"
        )
        var rawCsv = ""
        for (url in urls) {
            val fetched = httpGetText(url)
            if (fetched.contains("*vpn_servers") || fetched.contains("OpenVPN_ConfigData_Base64")) {
                rawCsv = fetched
                break
            }
        }
        if (rawCsv.isBlank()) return@withContext emptyList()
        rankVpnGateServers(parseVpnGateCsv(rawCsv), preferredCountryIso)
    }

    internal fun parseVpnGateCsv(csvText: String): List<VpnGateServer> {
        val out = mutableListOf<VpnGateServer>()
        csvText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("*") || line.startsWith("#")) return@forEach
            val cols = line.split(',')
            if (cols.size < 15) return@forEach
            val hostName = cols[0].trim()
            val ip = cols[1].trim()
            val score = cols[2].trim().toLongOrNull() ?: 0L
            val pingMs = cols[3].trim().toIntOrNull() ?: 999
            val speedMbps = ((cols[4].trim().toLongOrNull() ?: 0L) / 1_000_000L).toInt().coerceAtLeast(0)
            val countryLong = cols[5].trim()
            val countryShort = VmProxyHealthService.normalizeCountryIso(cols[6].trim())
            val sessions = cols[7].trim().toIntOrNull() ?: 0
            val ovpnB64 = cols[14].trim()
            if (ip.isBlank() || ovpnB64.isBlank()) return@forEach
            val ovpnText = decodeBase64Flexible(ovpnB64)?.toString(Charsets.UTF_8).orEmpty()
            val parsedOvpn = OpenVpnProtocolUtils.parseOvpnConfig(ovpnText) ?: return@forEach
            out += VpnGateServer(
                hostName = hostName,
                ip = ip,
                score = score,
                pingMs = pingMs,
                speedMbps = speedMbps,
                countryLong = countryLong,
                countryShort = countryShort,
                sessions = sessions,
                ovpnBase64 = ovpnB64,
                parsedConfig = parsedOvpn
            )
        }
        return out
    }

    // =========================================================================
    // 3. VPN GATE MIRROR (GitHub public JSON mirrors bypassing vpngate.net blocks)
    // =========================================================================
    suspend fun fetchVpnGateMirrorServers(preferredCountryIso: String? = null): List<VpnGateServer> =
        withContext(Dispatchers.IO) {
            val mirrorUrls = listOf(
                "https://raw.githubusercontent.com/GeorgeXie2333/vpngate-list-mirror/main/pool/latest.json",
                "https://raw.githubusercontent.com/fdciabdul/Vpngate-Scraper-API/main/json/data.json",
                "https://download.vpngate.jp/api/iphone/"
            )
            for (url in mirrorUrls) {
                val body = httpGetText(url)
                if (body.isBlank()) continue
                val parsed = if (body.trimStart().startsWith("{") || body.trimStart().startsWith("[")) {
                    parseVpnGateMirrorJson(body)
                } else if (body.contains("*vpn_servers") || body.contains("OpenVPN_ConfigData_Base64")) {
                    parseVpnGateCsv(body)
                } else {
                    emptyList()
                }
                if (parsed.isNotEmpty()) {
                    return@withContext rankVpnGateServers(parsed, preferredCountryIso)
                }
            }
            emptyList()
        }

    internal fun parseVpnGateMirrorJson(jsonBody: String): List<VpnGateServer> {
        val out = mutableListOf<VpnGateServer>()
        val objRegex = Regex("""\{[^{}]*(?:\{[^{}]*\}[^{}]*)*\}""", RegexOption.DOT_MATCHES_ALL)
        val ipRegex = Regex(""""(?:ip|IP)"\s*:\s*"([^"]+)"""")
        val hostRegex = Regex(""""(?:host_name|HostName|hostname)"\s*:\s*"([^"]+)"""")
        val countryShortRegex = Regex(""""(?:country_short|CountryShort|country_code|countryCode)"\s*:\s*"([^"]+)"""")
        val countryLongRegex = Regex(""""(?:country_long|CountryLong|country)"\s*:\s*"([^"]+)"""")
        val scoreRegex = Regex(""""(?:score|Score)"\s*:\s*"?(\d+)"?""")
        val pingRegex = Regex(""""(?:ping|Ping)"\s*:\s*"?(\d+)"?""")
        val speedRegex = Regex(""""(?:speed|Speed)"\s*:\s*"?(\d+)"?""")
        val b64Regex = Regex(""""(?:openvpn_config_data_base64|OpenVPN_ConfigData_Base64|ovpn|config)"\s*:\s*"([^"]+)"""")

        objRegex.findAll(jsonBody).forEach { m ->
            val chunk = m.value
            val b64 = b64Regex.find(chunk)?.groupValues?.get(1)?.trim().orEmpty()
            val ip = ipRegex.find(chunk)?.groupValues?.get(1)?.trim().orEmpty()
            if (b64.length < 32 || ip.isBlank()) return@forEach
            val ovpnText = decodeBase64Flexible(b64)?.toString(Charsets.UTF_8).orEmpty()
            val parsedOvpn = OpenVpnProtocolUtils.parseOvpnConfig(ovpnText) ?: return@forEach
            val host = hostRegex.find(chunk)?.groupValues?.get(1)?.trim().orEmpty().ifBlank { ip }
            val cs = VmProxyHealthService.normalizeCountryIso(
                countryShortRegex.find(chunk)?.groupValues?.get(1)?.trim().orEmpty()
            )
            val cl = countryLongRegex.find(chunk)?.groupValues?.get(1)?.trim().orEmpty().ifBlank { cs }
            val score = scoreRegex.find(chunk)?.groupValues?.get(1)?.toLongOrNull() ?: 1000L
            val ping = pingRegex.find(chunk)?.groupValues?.get(1)?.toIntOrNull() ?: 80
            val speedRaw = speedRegex.find(chunk)?.groupValues?.get(1)?.toLongOrNull() ?: 25_000_000L
            val speedMbps = (speedRaw / 1_000_000L).toInt().coerceAtLeast(1)

            out += VpnGateServer(
                hostName = host,
                ip = ip,
                score = score,
                pingMs = ping,
                speedMbps = speedMbps,
                countryLong = cl,
                countryShort = cs,
                sessions = 0,
                ovpnBase64 = b64,
                parsedConfig = parsedOvpn
            )
        }
        return out
    }

    internal fun vpnGateQualityScore(server: VpnGateServer): Double {
        val speedPart = minOf(server.speedMbps.coerceAtLeast(0), 200) * 0.65
        val pingPart = when {
            server.pingMs <= 0 -> 15.0
            server.pingMs <= 40 -> 50.0
            server.pingMs <= 90 -> 40.0
            server.pingMs <= 160 -> 28.0
            server.pingMs <= 260 -> 16.0
            else -> 4.0
        }
        val reliabilityPart = if (server.score > 0L) {
            minOf(kotlin.math.log10(server.score.toDouble().coerceAtLeast(10.0)) * 12.0, 75.0)
        } else 0.0
        return speedPart + pingPart + reliabilityPart
    }

    fun rankVpnGateServers(servers: List<VpnGateServer>, preferredCountryIso: String?): List<VpnGateServer> {
        val pref = VmProxyHealthService.normalizeCountryIso(preferredCountryIso).takeIf { it.length == 2 }
        return servers.sortedWith(
            compareBy<VpnGateServer>(
                { s -> if (pref != null && s.countryShort.equals(pref, ignoreCase = true)) 0 else 1 },
                { s -> if (s.parsedConfig?.useTcp == true) 0 else 1 },
                { s -> -vpnGateQualityScore(s) },
                { s -> s.pingMs.coerceIn(1, 5000) }
            )
        )
    }

    // =========================================================================
    // 4 & 5. LEAP OPEN-SOURCE VPNs: RISEUP VPN & CALYX VPN (Zero-Login OpenVPN)
    // =========================================================================
    suspend fun fetchLeapGateways(
        eipUrl: String,
        caUrl: String,
        certUrl: String,
        preferredCountryIso: String? = null
    ): List<LeapGatewayCandidate> = withContext(Dispatchers.IO) {
        val (eipJson, caPem, certKeyBundle) = coroutineScope {
            val eipDef = async { httpGetText(eipUrl) }
            val caDef = async { httpGetText(caUrl) }
            val certDef = async { httpGetText(certUrl) }
            Triple(eipDef.await(), caDef.await(), certDef.await())
        }
        if (eipJson.isBlank() || caPem.isBlank() || certKeyBundle.isBlank()) {
            return@withContext emptyList()
        }
        val (certPem, keyPem) = splitPemCertificateAndKey(certKeyBundle)
        if (certPem.isBlank() || keyPem.isBlank()) return@withContext emptyList()
        parseLeapEipServiceJson(
            jsonBody = eipJson,
            caPem = caPem,
            certPem = certPem,
            keyPem = keyPem,
            preferredCountryIso = preferredCountryIso
        )
    }

    suspend fun fetchRiseupGateways(preferredCountryIso: String? = null): List<LeapGatewayCandidate> =
        fetchLeapGateways(
            eipUrl = "https://api.black.riseup.net/3/config/eip-service.json",
            caUrl = "https://black.riseup.net/ca.crt",
            certUrl = "https://api.black.riseup.net/3/cert",
            preferredCountryIso = preferredCountryIso
        )

    suspend fun fetchCalyxGateways(preferredCountryIso: String? = null): List<LeapGatewayCandidate> =
        fetchLeapGateways(
            eipUrl = "https://api.calyx.net/3/config/eip-service.json",
            caUrl = "https://calyx.net/ca.crt",
            certUrl = "https://api.calyx.net/3/cert",
            preferredCountryIso = preferredCountryIso
        )

    internal fun splitPemCertificateAndKey(bundlePem: String): Pair<String, String> {
        val certMatch = Regex(
            """-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----""",
            RegexOption.DOT_MATCHES_ALL
        ).find(bundlePem)?.value?.trim().orEmpty()
        val keyMatch = Regex(
            """-----BEGIN (?:RSA |EC )?PRIVATE KEY-----.*?-----END (?:RSA |EC )?PRIVATE KEY-----""",
            RegexOption.DOT_MATCHES_ALL
        ).find(bundlePem)?.value?.trim().orEmpty()
        return certMatch to keyMatch
    }

    internal fun parseLeapEipServiceJson(
        jsonBody: String,
        caPem: String,
        certPem: String,
        keyPem: String,
        preferredCountryIso: String? = null
    ): List<LeapGatewayCandidate> {
        if (!jsonBody.trimStart().startsWith("{")) return emptyList()

        // Extract location map: "locationKey" -> (country_code, name)
        val locationMap = HashMap<String, Pair<String, String>>()
        val locsSection = extractJsonBracedSection(jsonBody, "\"locations\"")
        val locEntryRegex = Regex(""""([^"]+)"\s*:\s*\{([^{}]*)\}""", RegexOption.DOT_MATCHES_ALL)
        locEntryRegex.findAll(locsSection).forEach { m ->
            val key = m.groupValues[1].trim()
            val body = m.groupValues[2]
            val cc = Regex(""""country_code"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)?.trim().orEmpty()
            val cname = Regex(""""name"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)?.trim().orEmpty()
            if (key.isNotBlank()) {
                locationMap[key] = VmProxyHealthService.normalizeCountryIso(cc) to cname
            }
        }

        // OpenVPN cipher/auth defaults from openvpn_configuration
        val ovpnCfgBlock = extractJsonBracedSection(jsonBody, "\"openvpn_configuration\"")
        val cipher = Regex(""""cipher"\s*:\s*"([^"]+)"""").find(ovpnCfgBlock)?.groupValues?.get(1)?.trim()
            ?.ifBlank { "AES-256-GCM" } ?: "AES-256-GCM"
        val auth = Regex(""""auth"\s*:\s*"([^"]+)"""").find(ovpnCfgBlock)?.groupValues?.get(1)?.trim()
            ?.ifBlank { "SHA512" } ?: "SHA512"

        val gatewaysSection = extractJsonBracketSection(jsonBody, "\"gateways\"")
        val gwEntries = splitTopLevelJsonObjects(gatewaysSection)
        val out = mutableListOf<LeapGatewayCandidate>()

        for (gw in gwEntries) {
            val host = Regex(""""host"\s*:\s*"([^"]+)"""").find(gw)?.groupValues?.get(1)?.trim().orEmpty()
            val ip = Regex(""""ip_address"\s*:\s*"([^"]+)"""").find(gw)?.groupValues?.get(1)?.trim().orEmpty()
            val locKey = Regex(""""location"\s*:\s*"([^"]+)"""").find(gw)?.groupValues?.get(1)?.trim().orEmpty()
            if (ip.isBlank() && host.isBlank()) continue

            val (locCc, locName) = locationMap[locKey] ?: ("" to locKey)
            val fallbackCc = if (locCc.length == 2) locCc else inferCountryFromLabel("$locKey $host")
            val portsAndProtos = parseLeapTransports(gw)
            val selectedTransports = if (portsAndProtos.isNotEmpty()) portsAndProtos else listOf((443 to true), (1194 to false))
            // Prefer TCP ports (1194 / 443 / 80) first for mobile cellular firewall compatibility
            selectedTransports
                .sortedBy { (port, isTcp) -> (if (isTcp) 0 else 10) + if (port == 443) 0 else 1 }
                .forEach { (port, isTcp) ->
                    out += LeapGatewayCandidate(
                        host = host.ifBlank { ip },
                        ip = ip.ifBlank { host },
                        port = port,
                        useTcp = isTcp,
                        countryCode = fallbackCc,
                        locationName = locName.ifBlank { host },
                        cipherName = cipher,
                        authDigest = auth,
                        caPem = caPem,
                        certPem = certPem,
                        keyPem = keyPem
                    )
                }
        }

        val pref = VmProxyHealthService.normalizeCountryIso(preferredCountryIso).takeIf { it.length == 2 }
        return if (pref != null) {
            out.sortedBy { if (it.countryCode.equals(pref, ignoreCase = true)) 0 else 1 }
        } else {
            out
        }
    }

    private fun parseLeapTransports(gwJson: String): List<Pair<Int, Boolean>> {
        val result = mutableListOf<Pair<Int, Boolean>>()
        val transportBlocks = Regex("""\{[^{}]*"type"\s*:\s*"openvpn"[^{}]*\}""", RegexOption.DOT_MATCHES_ALL)
            .findAll(gwJson)
        for (block in transportBlocks) {
            val chunk = block.value
            val protosRaw = Regex(""""protocols"\s*:\s*\[([^\]]*)\]""").find(chunk)?.groupValues?.get(1).orEmpty().lowercase()
            val portsRaw = Regex(""""ports"\s*:\s*\[([^\]]*)\]""").find(chunk)?.groupValues?.get(1).orEmpty()
            val ports = Regex("""\d{2,5}""").findAll(portsRaw).mapNotNull { it.value.toIntOrNull() }.toList()
            val hasTcp = protosRaw.contains("tcp")
            val hasUdp = protosRaw.contains("udp") || (!hasTcp)
            ports.forEach { port ->
                if (hasTcp) result += port to true
                if (hasUdp) result += port to false
            }
        }
        return result.distinct()
    }

    private fun extractJsonBracedSection(json: String, keyLiteral: String): String {
        val idx = json.indexOf(keyLiteral)
        if (idx < 0) return ""
        val braceStart = json.indexOf('{', idx + keyLiteral.length)
        if (braceStart < 0) return ""
        var depth = 0
        var inStr = false
        var escape = false
        for (i in braceStart until json.length) {
            val c = json[i]
            if (escape) {
                escape = false
                continue
            }
            if (c == '\\' && inStr) {
                escape = true
                continue
            }
            if (c == '"') inStr = !inStr
            if (!inStr) {
                if (c == '{') depth++
                else if (c == '}') {
                    depth--
                    if (depth == 0) return json.substring(braceStart + 1, i)
                }
            }
        }
        return ""
    }

    private fun extractJsonBracketSection(json: String, keyLiteral: String): String {
        val idx = json.indexOf(keyLiteral)
        if (idx < 0) return ""
        val arrStart = json.indexOf('[', idx + keyLiteral.length)
        if (arrStart < 0) return ""
        var depth = 0
        var inStr = false
        var escape = false
        for (i in arrStart until json.length) {
            val c = json[i]
            if (escape) {
                escape = false
                continue
            }
            if (c == '\\' && inStr) {
                escape = true
                continue
            }
            if (c == '"') inStr = !inStr
            if (!inStr) {
                if (c == '[') depth++
                else if (c == ']') {
                    depth--
                    if (depth == 0) return json.substring(arrStart + 1, i)
                }
            }
        }
        return ""
    }

    private fun splitTopLevelJsonObjects(arrayInner: String): List<String> {
        val out = mutableListOf<String>()
        var depth = 0
        var start = -1
        var inStr = false
        var escape = false
        for (i in arrayInner.indices) {
            val c = arrayInner[i]
            if (escape) {
                escape = false
                continue
            }
            if (c == '\\' && inStr) {
                escape = true
                continue
            }
            if (c == '"') inStr = !inStr
            if (!inStr) {
                if (c == '{') {
                    if (depth == 0) start = i
                    depth++
                } else if (c == '}') {
                    depth--
                    if (depth == 0 && start >= 0) {
                        out += arrayInner.substring(start, i + 1)
                        start = -1
                    }
                }
            }
        }
        return out
    }

    // =========================================================================
    // 6. VPNBOOK (vpnbook.com/freevpn)
    // =========================================================================
    suspend fun fetchVpnBookCatalog(preferredCountryIso: String? = null): VpnBookCatalog = withContext(Dispatchers.IO) {
        val html = httpGetText("https://www.vpnbook.com/freevpn")
        val baseCatalog = parseVpnBookHtml(html)
        val pref = VmProxyHealthService.normalizeCountryIso(preferredCountryIso).takeIf { it.length == 2 }
        val sortedServers = baseCatalog.servers.sortedBy {
            if (pref != null && it.countryCode.equals(pref, ignoreCase = true)) 0 else 1
        }
        baseCatalog.copy(servers = sortedServers)
    }

    internal fun parseVpnBookHtml(html: String): VpnBookCatalog {
        val zipRegex = Regex("""href=["']([^"']*free-openvpn-account/vpnbook-openvpn-([a-z0-9]+)\.zip)["']""", RegexOption.IGNORE_CASE)
        val parsedServers = mutableListOf<VpnBookServer>()
        val seenIds = HashSet<String>()

        zipRegex.findAll(html).forEach { m ->
            val rawHref = m.groupValues[1]
            val id = m.groupValues[2].lowercase()
            if (!seenIds.add(id)) return@forEach
            val zipUrl = if (rawHref.startsWith("http", ignoreCase = true)) rawHref else "https://www.vpnbook.com${if (rawHref.startsWith("/")) "" else "/"}$rawHref"
            val (cc, cname) = inferVpnBookCountry(id)
            parsedServers += VpnBookServer(
                id = id,
                hostName = "$id.vpnbook.com",
                countryCode = cc,
                countryName = cname,
                zipUrl = zipUrl
            )
        }
        defaultVpnBookServers.forEach { fallback ->
            if (seenIds.add(fallback.id)) {
                parsedServers += fallback
            }
        }

        val pwdPlain = Regex("""Password\s*:?\s*</?strong[^>]*>\s*([A-Za-z0-9!@#$%^&*_-]{4,24})""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim()
            .orEmpty()
        val pwdImgRel = Regex("""src=["']([^"']*password\.php[^"']*)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)
            ?.let { if (it.startsWith("http")) it else "https://www.vpnbook.com${if (it.startsWith("/")) "" else "/"}$it" }
            .orEmpty()

        return VpnBookCatalog(
            servers = parsedServers,
            detectedPassword = pwdPlain,
            passwordImageUrl = pwdImgRel
        )
    }

    internal fun inferVpnBookCountry(serverId: String): Pair<String, String> {
        val lower = serverId.lowercase()
        return when {
            lower.startsWith("us") -> "US" to "United States"
            lower.startsWith("uk") || lower.startsWith("gb") -> "GB" to "United Kingdom"
            lower.startsWith("ca") -> "CA" to "Canada"
            lower.startsWith("fr") -> "FR" to "France"
            lower.startsWith("de") -> "DE" to "Germany"
            lower.startsWith("pl") -> "PL" to "Poland"
            else -> "US" to "Global"
        }
    }

    suspend fun downloadVpnBookOvpn(server: VpnBookServer, preferTcp: Boolean = true): ParsedOvpnConfig? = withContext(Dispatchers.IO) {
        val bytes = httpGetBytes(server.zipUrl) ?: return@withContext null
        val ovpnText = OpenVpnProtocolUtils.extractFirstOvpnFromZip(bytes, preferTcp = preferTcp)
            ?: return@withContext null
        OpenVpnProtocolUtils.parseOvpnConfig(ovpnText)
    }

    // =========================================================================
    // 7. AUTO-OVPN (GitHub Community OpenVPN Profiles)
    // =========================================================================
    suspend fun fetchAutoOvpnCandidates(preferredCountryIso: String? = null): List<CommunityOvpnCandidate> =
        withContext(Dispatchers.IO) {
            val apiJson = httpGetText("https://api.github.com/repos/9xN/auto-ovpn/contents")
            val parsed = parseGitHubOvpnListing(apiJson, sourceName = "Auto-OVPN")
            rankCommunityOvpnCandidates(parsed, preferredCountryIso)
        }

    internal fun parseGitHubOvpnListing(jsonBody: String, sourceName: String = "Auto-OVPN"): List<CommunityOvpnCandidate> {
        if (!jsonBody.trimStart().startsWith("[")) return emptyList()
        val objRegex = Regex("""\{[^{}]*"download_url"[^{}]*\}""", RegexOption.DOT_MATCHES_ALL)
        val nameRegex = Regex(""""name"\s*:\s*"([^"]+)"""")
        val urlRegex = Regex(""""download_url"\s*:\s*"([^"]+)"""")
        val out = mutableListOf<CommunityOvpnCandidate>()
        objRegex.findAll(jsonBody).forEach { m ->
            val chunk = m.value
            val name = nameRegex.find(chunk)?.groupValues?.get(1)?.trim().orEmpty()
            val url = urlRegex.find(chunk)?.groupValues?.get(1)?.trim().orEmpty()
            if (name.endsWith(".ovpn", ignoreCase = true) && url.startsWith("http")) {
                val cc = inferCountryFromLabel(name)
                out += CommunityOvpnCandidate(
                    sourceName = sourceName,
                    label = name.removeSuffix(".ovpn"),
                    countryCode = cc,
                    configUrl = url
                )
            }
        }
        return out
    }

    // =========================================================================
    // 8. IPSPEED FREE OPENVPN (ipspeed.info/freevpn_openvpn.php)
    // =========================================================================
    suspend fun fetchIpSpeedCandidates(preferredCountryIso: String? = null): List<CommunityOvpnCandidate> =
        withContext(Dispatchers.IO) {
            val html = httpGetText("https://ipspeed.info/freevpn_openvpn.php")
            rankCommunityOvpnCandidates(parseIpSpeedHtml(html), preferredCountryIso)
        }

    internal fun parseIpSpeedHtml(html: String): List<CommunityOvpnCandidate> {
        if (html.isBlank()) return emptyList()
        val linkRegex = Regex("""href=["']([^"']+\.ovpn[^"']*)["']""", RegexOption.IGNORE_CASE)
        val seen = HashSet<String>()
        val out = mutableListOf<CommunityOvpnCandidate>()
        linkRegex.findAll(html).forEach { m ->
            val rawHref = m.groupValues[1].trim()
            val absUrl = when {
                rawHref.startsWith("http", ignoreCase = true) -> rawHref
                rawHref.startsWith("/") -> "https://ipspeed.info$rawHref"
                else -> "https://ipspeed.info/$rawHref"
            }
            if (!seen.add(absUrl)) return@forEach
            val start = (m.range.first - 140).coerceAtLeast(0)
            val contextText = html.substring(start, m.range.last.coerceAtMost(html.length))
            val label = rawHref.substringAfterLast('/').substringBefore('?').ifBlank { "ipspeed_node" }
            val cc = inferCountryFromLabel("$contextText $label")
            out += CommunityOvpnCandidate(
                sourceName = "IPSpeed",
                label = label.removeSuffix(".ovpn"),
                countryCode = cc,
                configUrl = absUrl
            )
        }
        return out
    }

    // =========================================================================
    // 9. FREEOPENVPN.ORG (Public OpenVPN Directory + Auto-Parsed Auth)
    // =========================================================================
    suspend fun fetchFreeOpenVpnCandidates(preferredCountryIso: String? = null): List<CommunityOvpnCandidate> =
        withContext(Dispatchers.IO) {
            val homeHtml = httpGetText("https://www.freeopenvpn.org/")
            val base = parseFreeOpenVpnHtml(homeHtml)
            rankCommunityOvpnCandidates(base, preferredCountryIso)
        }

    internal fun parseFreeOpenVpnHtml(html: String): List<CommunityOvpnCandidate> {
        if (html.isBlank()) return emptyList()
        val passMatch = Regex("""Password\s*:?\s*(?:<[^>]+>\s*)*([A-Za-z0-9!@#$%^&*._-]{4,24})""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val userMatch = Regex("""Username\s*:?\s*(?:<[^>]+>\s*)*([A-Za-z0-9._-]{3,24})""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim().orEmpty().ifBlank { "freeopenvpn" }
        val linkRegex = Regex("""href=["']([^"']*(?:\.ovpn|ovpn\.php\?[^"']+|premium\.php\?[^"']+|en\.php\?[^"']+))["']""", RegexOption.IGNORE_CASE)
        val out = mutableListOf<CommunityOvpnCandidate>()
        val seen = HashSet<String>()
        linkRegex.findAll(html).forEach { m ->
            val raw = m.groupValues[1].trim()
            val abs = when {
                raw.startsWith("http", ignoreCase = true) -> raw
                raw.startsWith("/") -> "https://www.freeopenvpn.org$raw"
                else -> "https://www.freeopenvpn.org/$raw"
            }
            if (!seen.add(abs)) return@forEach
            val ctx = html.substring((m.range.first - 140).coerceAtLeast(0), (m.range.last + 80).coerceAtMost(html.length))
            val cc = inferCountryFromLabel("$ctx $raw")
            out += CommunityOvpnCandidate(
                sourceName = "FreeOVPN",
                label = raw.substringAfterLast('/').substringBefore('?').ifBlank { cc.ifBlank { "freeovpn" } },
                countryCode = cc,
                configUrl = abs,
                username = userMatch,
                password = passMatch
            )
        }
        return out
    }

    // =========================================================================
    // 10. VPN JANTIT FREE OPENVPN (vpnjantit.com/free-openvpn)
    // =========================================================================
    suspend fun fetchVpnJantitCandidates(preferredCountryIso: String? = null): List<CommunityOvpnCandidate> =
        withContext(Dispatchers.IO) {
            val html = httpGetText("https://www.vpnjantit.com/free-openvpn")
            rankCommunityOvpnCandidates(parseVpnJantitHtml(html), preferredCountryIso)
        }

    internal fun parseVpnJantitHtml(html: String): List<CommunityOvpnCandidate> {
        if (html.isBlank()) return emptyList()
        val linkRegex = Regex("""href=["']([^"']*(?:\.ovpn|\.zip|download[^"']*ovpn[^"']*))["']""", RegexOption.IGNORE_CASE)
        val out = mutableListOf<CommunityOvpnCandidate>()
        val seen = HashSet<String>()
        linkRegex.findAll(html).forEach { m ->
            val raw = m.groupValues[1].trim()
            val abs = when {
                raw.startsWith("http", ignoreCase = true) -> raw
                raw.startsWith("/") -> "https://www.vpnjantit.com$raw"
                else -> "https://www.vpnjantit.com/$raw"
            }
            if (!seen.add(abs)) return@forEach
            val ctx = html.substring((m.range.first - 150).coerceAtLeast(0), (m.range.last + 80).coerceAtMost(html.length))
            val cc = inferCountryFromLabel("$ctx $raw")
            out += CommunityOvpnCandidate(
                sourceName = "VPN Jantit",
                label = raw.substringAfterLast('/').substringBefore('?').ifBlank { "jantit" },
                countryCode = cc,
                configUrl = abs
            )
        }
        return out
    }

    suspend fun downloadCommunityOvpnConfig(candidate: CommunityOvpnCandidate): ParsedOvpnConfig? =
        withContext(Dispatchers.IO) {
            val bytes = httpGetBytes(candidate.configUrl) ?: return@withContext null
            val text = if (candidate.configUrl.contains(".zip", ignoreCase = true)) {
                OpenVpnProtocolUtils.extractFirstOvpnFromZip(bytes, preferTcp = true) ?: return@withContext null
            } else {
                val asStr = String(bytes, Charsets.UTF_8)
                // Some directory links point to an intermediate HTML page containing the real .ovpn link
                if (asStr.contains("<html", ignoreCase = true) && !asStr.contains("<ca>", ignoreCase = true)) {
                    val innerLink = Regex("""href=["']([^"']+\.ovpn[^"']*)["']""", RegexOption.IGNORE_CASE)
                        .find(asStr)?.groupValues?.getOrNull(1)
                    if (innerLink != null) {
                        val absInner = if (innerLink.startsWith("http")) innerLink else {
                            val base = candidate.configUrl.substringBeforeLast('/')
                            "$base/${innerLink.trimStart('/')}"
                        }
                        httpGetText(absInner)
                    } else {
                        return@withContext null
                    }
                } else {
                    asStr
                }
            }
            OpenVpnProtocolUtils.parseOvpnConfig(text)
        }

    fun rankCommunityOvpnCandidates(
        items: List<CommunityOvpnCandidate>,
        preferredCountryIso: String?
    ): List<CommunityOvpnCandidate> {
        val pref = VmProxyHealthService.normalizeCountryIso(preferredCountryIso).takeIf { it.length == 2 }
        return if (pref != null) {
            items.sortedBy { if (it.countryCode.equals(pref, ignoreCase = true)) 0 else 1 }
        } else {
            items
        }
    }

    internal fun inferCountryFromLabel(text: String): String {
        val lower = text.lowercase()
        return when {
            Regex("""\b(in|india|mumbai|delhi|bangalore|chennai)\b""").containsMatchIn(lower) -> "IN"
            Regex("""\b(us|usa|united states|newyork|dallas|chicago|seattle|miami|ashburn)\b""").containsMatchIn(lower) -> "US"
            Regex("""\b(gb|uk|london|manchester|britain|england)\b""").containsMatchIn(lower) -> "GB"
            Regex("""\b(jp|japan|tokyo|osaka)\b""").containsMatchIn(lower) -> "JP"
            Regex("""\b(sg|singapore)\b""").containsMatchIn(lower) -> "SG"
            Regex("""\b(de|germany|frankfurt|berlin|munich)\b""").containsMatchIn(lower) -> "DE"
            Regex("""\b(ca|canada|toronto|montreal|vancouver)\b""").containsMatchIn(lower) -> "CA"
            Regex("""\b(fr|france|paris|roubaix|strasbourg)\b""").containsMatchIn(lower) -> "FR"
            Regex("""\b(nl|netherlands|amsterdam|holland)\b""").containsMatchIn(lower) -> "NL"
            Regex("""\b(kr|korea|seoul)\b""").containsMatchIn(lower) -> "KR"
            Regex("""\b(id|indonesia|jakarta)\b""").containsMatchIn(lower) -> "ID"
            Regex("""\b(ae|uae|dubai)\b""").containsMatchIn(lower) -> "AE"
            Regex("""\b(pk|pakistan|lahore|karachi)\b""").containsMatchIn(lower) -> "PK"
            Regex("""\b(bd|bangladesh|dhaka)\b""").containsMatchIn(lower) -> "BD"
            Regex("""\b(pl|poland|warsaw)\b""").containsMatchIn(lower) -> "PL"
            else -> ""
        }
    }

    /**
     * Quick TCP reachability check to skip offline relays fast before attempting full TLS/OpenVPN handshake.
     */
    suspend fun isTcpReachable(host: String, port: Int, timeoutMs: Int = 2200): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val addr = InetAddress.getAllByName(host)
                .sortedBy { if (it is Inet4Address) 0 else 1 }
                .firstOrNull() ?: return@runCatching false
            Socket().use { s ->
                s.connect(InetSocketAddress(addr, port), timeoutMs)
                true
            }
        }.getOrDefault(false)
    }

    /**
     * Verifies the currently active system exit IP + Cloudflare WARP trace + geo country after VPN tunnel connects.
     */
    suspend fun probeSystemExitIp(): LiveExitProbeResult = withContext(Dispatchers.IO) {
        var traceIp = ""
        var traceLoc = ""
        var warpOn = false

        runCatching {
            val req = Request.Builder().url("https://www.cloudflare.com/cdn-cgi/trace").get().build()
            directoryClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    body.lineSequence().forEach { line ->
                        when {
                            line.startsWith("ip=") -> traceIp = line.substringAfter('=').trim()
                            line.startsWith("loc=") -> traceLoc = line.substringAfter('=').trim()
                            line.startsWith("warp=") -> warpOn = line.substringAfter('=').trim().equals("on", true) ||
                                line.substringAfter('=').trim().equals("plus", true)
                        }
                    }
                }
            }
        }

        val geo = runCatching {
            val url = if (traceIp.isNotBlank()) "https://ipwho.is/$traceIp" else "https://ipwho.is/"
            val req = Request.Builder().url(url).get().build()
            directoryClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful && body.startsWith("{")) JSONObject(body) else null
            }
        }.getOrNull()

        var finalIp = geo?.optString("ip").orEmpty().ifBlank { traceIp }
        var cc = geo?.optString("country_code").orEmpty().ifBlank { traceLoc }
        var cname = geo?.optString("country").orEmpty()
        var city = geo?.optString("city").orEmpty()
        var tzId = geo?.optJSONObject("timezone")?.optString("id")?.trim().orEmpty()
        var lat: Double? = geo?.takeIf { it.has("latitude") && !it.isNull("latitude") }?.optDouble("latitude")?.takeIf { !it.isNaN() }
        var lon: Double? = geo?.takeIf { it.has("longitude") && !it.isNull("longitude") }?.optDouble("longitude")?.takeIf { !it.isNaN() }

        // Secondary free Geo-IP check if ipwho.is rate-limits or leaves country/timezone empty
        if (cc.isBlank() || finalIp.isBlank() || tzId.isBlank()) {
            runCatching {
                val url = if (finalIp.isNotBlank()) {
                    "http://ip-api.com/json/$finalIp?fields=status,countryCode,country,city,timezone,lat,lon,query"
                } else {
                    "http://ip-api.com/json/?fields=status,countryCode,country,city,timezone,lat,lon,query"
                }
                val req = Request.Builder().url(url).get().build()
                directoryClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && body.startsWith("{")) {
                        val j = JSONObject(body)
                        if (j.optString("status") == "success") {
                            if (finalIp.isBlank()) finalIp = j.optString("query").trim()
                            if (cc.isBlank()) cc = j.optString("countryCode").trim()
                            if (cname.isBlank()) cname = j.optString("country").trim()
                            if (city.isBlank()) city = j.optString("city").trim()
                            if (tzId.isBlank()) tzId = j.optString("timezone").trim()
                            if (lat == null && j.has("lat") && !j.isNull("lat")) {
                                lat = j.optDouble("lat").takeIf { !it.isNaN() }
                            }
                            if (lon == null && j.has("lon") && !j.isNull("lon")) {
                                lon = j.optDouble("lon").takeIf { !it.isNaN() }
                            }
                        }
                    }
                }
            }
        }

        if (cc.isBlank() || finalIp.isBlank() || tzId.isBlank()) {
            runCatching {
                val url = if (finalIp.isNotBlank()) {
                    "https://freeipapi.com/api/json/$finalIp"
                } else {
                    "https://freeipapi.com/api/json"
                }
                val req = Request.Builder().url(url).get().build()
                directoryClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && body.startsWith("{")) {
                        val j = JSONObject(body)
                        if (finalIp.isBlank()) finalIp = j.optString("ipAddress").trim()
                        if (cc.isBlank()) cc = j.optString("countryCode").trim()
                        if (cname.isBlank()) cname = j.optString("countryName").trim()
                        if (city.isBlank()) city = j.optString("cityName").trim()
                        if (tzId.isBlank()) tzId = j.optJSONArray("timeZones")?.optString(0)?.trim().orEmpty()
                        if (lat == null && j.has("latitude") && !j.isNull("latitude")) {
                            lat = j.optDouble("latitude").takeIf { !it.isNaN() }
                        }
                        if (lon == null && j.has("longitude") && !j.isNull("longitude")) {
                            lon = j.optDouble("longitude").takeIf { !it.isNaN() }
                        }
                    }
                }
            }
        }

        if (finalIp.isNotBlank()) {
            return@withContext LiveExitProbeResult(
                success = true,
                exitIp = finalIp,
                countryCode = VmProxyHealthService.normalizeCountryIso(cc),
                countryName = cname,
                city = city,
                timeZoneId = tzId,
                latitude = lat,
                longitude = lon,
                warpActive = warpOn
            )
        }

        val ipifyIp = runCatching {
            val req = Request.Builder().url("https://api.ipify.org?format=json").get().build()
            directoryClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful && body.startsWith("{")) JSONObject(body).optString("ip").trim() else ""
            }
        }.getOrDefault("")

        if (ipifyIp.isNotBlank()) {
            LiveExitProbeResult(
                success = true,
                exitIp = ipifyIp,
                countryCode = VmProxyHealthService.normalizeCountryIso(traceLoc),
                warpActive = warpOn
            )
        } else {
            LiveExitProbeResult(success = false, error = "Unable to verify live exit IP")
        }
    }

    /**
     * Filters reachable VPN Gate relays quickly in parallel so auto-connect immediately locks onto working ones.
     */
    suspend fun filterReachableVpnGate(servers: List<VpnGateServer>, maxCheck: Int = 18): List<VpnGateServer> =
        withContext(Dispatchers.IO) {
            val candidates = servers.take(maxCheck)
            val sem = Semaphore(6)
            coroutineScope {
                candidates.map { s ->
                    async {
                        val cfg = s.parsedConfig
                        val ok = if (cfg != null && cfg.useTcp) {
                            sem.withPermit { isTcpReachable(cfg.remoteHost, cfg.remotePort, timeoutMs = 1900) }
                        } else {
                            true
                        }
                        if (ok) s else null
                    }
                }.awaitAll().filterNotNull()
            }
        }
}
