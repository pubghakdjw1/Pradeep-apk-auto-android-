package com.example.network

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SystemVpnPhase {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

data class SystemVpnState(
    val phase: SystemVpnPhase = SystemVpnPhase.DISCONNECTED,
    val provider: OpenSourceVpnProvider = OpenSourceVpnProvider.AUTO_ALL,
    val requestedCountryCode: String = "AUTO",
    val strictCountryLock: Boolean = true,
    val serverLabel: String = "",
    val countryCode: String = "",
    val countryName: String = "",
    val city: String = "",
    val timeZoneId: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val exitIp: String = "",
    val latencyMs: Int = 0,
    val warpActive: Boolean = false,
    val statusDetail: String = "Disconnected (Direct Host IP)",
    val vpnBookPasswordInput: String = "",
    val vpnBookPasswordHint: String = "",
    val vpnGateDirectoryCount: Int = 0,
    val availableCountries: List<String> = listOf(
        "AUTO", "IN", "US", "GB", "JP", "SG", "DE", "CA", "FR", "KR", "NL", "ID", "AE", "PK", "BD"
    )
) {
    val isConnected: Boolean get() = phase == SystemVpnPhase.CONNECTED
    val isConnecting: Boolean get() = phase == SystemVpnPhase.CONNECTING
}

object SystemVpnStateHolder {
    private val _state = MutableStateFlow(SystemVpnState())
    val state: StateFlow<SystemVpnState> = _state.asStateFlow()

    @Volatile
    var cachedVpnGateServers: List<VpnGateServer> = emptyList()

    @Volatile
    var cachedVpnBookCatalog: VpnBookCatalog? = null

    fun update(transform: (SystemVpnState) -> SystemVpnState) {
        _state.update(transform)
    }

    fun setVpnBookPassword(password: String) {
        _state.update { it.copy(vpnBookPasswordInput = password.trim()) }
    }

    fun setStrictCountryLock(strict: Boolean) {
        _state.update { it.copy(strictCountryLock = strict) }
    }
}

class DroidSpaceVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeConnectJob: Job? = null
    private var wgSession: WireGuardTunnelSession? = null
    private var ovpnSession: OpenVpnTunnelSession? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                stopActiveTunnels(status = "VPN Disconnected · Direct Host IP")
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val providerKey = intent.getStringExtra(EXTRA_PROVIDER) ?: OpenSourceVpnProvider.AUTO_ALL.key
                val countryCode = intent.getStringExtra(EXTRA_COUNTRY_CODE) ?: "AUTO"
                val vpnBookPass = intent.getStringExtra(EXTRA_VPNBOOK_PASS).orEmpty()
                val strictCountry = intent.getBooleanExtra(EXTRA_STRICT_COUNTRY, SystemVpnStateHolder.state.value.strictCountryLock)
                val provider = OpenSourceVpnProvider.fromKey(providerKey)
                startForegroundSafe("Connecting ${provider.shortLabel}...")
                launchConnectSequence(provider, countryCode, vpnBookPass, strictCountry)
                return START_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun launchConnectSequence(
        provider: OpenSourceVpnProvider,
        requestedCountry: String,
        vpnBookPasswordArg: String,
        strictCountryLock: Boolean
    ) {
        activeConnectJob?.cancel()
        stopTunnelsOnly()
        val normCountry = VmProxyHealthService.normalizeCountryIso(requestedCountry).ifBlank { "AUTO" }
        val enforceStrict = strictCountryLock && normCountry != "AUTO" && normCountry.length == 2
        if (vpnBookPasswordArg.isNotBlank()) {
            SystemVpnStateHolder.update { it.copy(vpnBookPasswordInput = vpnBookPasswordArg.trim()) }
        }

        activeConnectJob = serviceScope.launch {
            SystemVpnStateHolder.update {
                it.copy(
                    phase = SystemVpnPhase.CONNECTING,
                    provider = provider,
                    requestedCountryCode = normCountry,
                    strictCountryLock = strictCountryLock,
                    statusDetail = "Initializing ${provider.title} (${if (normCountry == "AUTO") "Any Available Country" else "$normCountry${if (enforceStrict) " Strict Lock" else ""}"})..."
                )
            }

            try {
                val connected = when (provider) {
                    OpenSourceVpnProvider.CLOUDFLARE_WARP -> {
                        if (enforceStrict) {
                            connectCloudflareWarp(strictCountryCode = normCountry)
                        } else {
                            connectCloudflareWarp(strictCountryCode = null)
                        }
                    }
                    OpenSourceVpnProvider.VPN_GATE -> connectVpnGateOrMirror(
                        provider = OpenSourceVpnProvider.VPN_GATE,
                        preferredCountry = normCountry,
                        onlyPreferredCountry = enforceStrict,
                        useMirror = false
                    )
                    OpenSourceVpnProvider.VPNGATE_MIRROR -> connectVpnGateOrMirror(
                        provider = OpenSourceVpnProvider.VPNGATE_MIRROR,
                        preferredCountry = normCountry,
                        onlyPreferredCountry = enforceStrict,
                        useMirror = true
                    )
                    OpenSourceVpnProvider.RISEUP_VPN -> connectLeapProvider(
                        provider = OpenSourceVpnProvider.RISEUP_VPN,
                        preferredCountry = normCountry,
                        onlyPreferredCountry = enforceStrict
                    )
                    OpenSourceVpnProvider.CALYX_VPN -> connectLeapProvider(
                        provider = OpenSourceVpnProvider.CALYX_VPN,
                        preferredCountry = normCountry,
                        onlyPreferredCountry = enforceStrict
                    )
                    OpenSourceVpnProvider.VPN_BOOK -> connectVpnBook(
                        preferredCountry = normCountry,
                        passwordArg = vpnBookPasswordArg,
                        onlyPreferredCountry = enforceStrict
                    )
                    OpenSourceVpnProvider.AUTO_OVPN -> connectCommunityProvider(
                        provider = OpenSourceVpnProvider.AUTO_OVPN,
                        preferredCountry = normCountry,
                        onlyPreferredCountry = enforceStrict
                    )
                    OpenSourceVpnProvider.IPSPEED_VPN -> connectCommunityProvider(
                        provider = OpenSourceVpnProvider.IPSPEED_VPN,
                        preferredCountry = normCountry,
                        onlyPreferredCountry = enforceStrict
                    )
                    OpenSourceVpnProvider.FREE_OPENVPN -> connectCommunityProvider(
                        provider = OpenSourceVpnProvider.FREE_OPENVPN,
                        preferredCountry = normCountry,
                        onlyPreferredCountry = enforceStrict
                    )
                    OpenSourceVpnProvider.VPN_JANTIT -> connectCommunityProvider(
                        provider = OpenSourceVpnProvider.VPN_JANTIT,
                        preferredCountry = normCountry,
                        onlyPreferredCountry = enforceStrict
                    )
                    OpenSourceVpnProvider.AUTO_ALL -> connectAutoWaterfall(
                        requestedCountry = normCountry,
                        vpnBookPasswordArg = vpnBookPasswordArg,
                        strictCountryLock = enforceStrict
                    )
                }

                if (!connected) {
                    val failMsg = if (enforceStrict) {
                        "No live $normCountry OpenVPN node responded on ${provider.shortLabel} — Strict Country Lock prevented wrong-country IP. Select AUTO or turn off Strict Lock."
                    } else {
                        "${provider.shortLabel} could not establish tunnel — check internet or try another provider"
                    }
                    SystemVpnStateHolder.update {
                        it.copy(
                            phase = SystemVpnPhase.ERROR,
                            exitIp = "",
                            warpActive = false,
                            statusDetail = failMsg
                        )
                    }
                    stopForegroundCompat()
                    stopSelf()
                }
            } catch (_: CancellationException) {
                // Handled by new connect or disconnect
            } catch (e: Exception) {
                SystemVpnStateHolder.update {
                    it.copy(
                        phase = SystemVpnPhase.ERROR,
                        exitIp = "",
                        warpActive = false,
                        statusDetail = "VPN Error: ${e.message?.take(70) ?: "Connection interrupted"}"
                    )
                }
                stopForegroundCompat()
                stopSelf()
            }
        }
    }

    private suspend fun connectAutoWaterfall(
        requestedCountry: String,
        vpnBookPasswordArg: String,
        strictCountryLock: Boolean
    ): Boolean {
        val hasCountryPref = requestedCountry != "AUTO" && requestedCountry.length == 2
        if (hasCountryPref) {
            val strictPassProviders = listOf(
                OpenSourceVpnProvider.VPN_GATE,
                OpenSourceVpnProvider.VPNGATE_MIRROR,
                OpenSourceVpnProvider.RISEUP_VPN,
                OpenSourceVpnProvider.CALYX_VPN,
                OpenSourceVpnProvider.VPN_BOOK,
                OpenSourceVpnProvider.AUTO_OVPN,
                OpenSourceVpnProvider.IPSPEED_VPN,
                OpenSourceVpnProvider.FREE_OPENVPN,
                OpenSourceVpnProvider.VPN_JANTIT
            )
            for (engine in strictPassProviders) {
                SystemVpnStateHolder.update {
                    it.copy(statusDetail = "Auto-10: Checking ${engine.shortLabel} for $requestedCountry...")
                }
                val ok = when (engine) {
                    OpenSourceVpnProvider.VPN_GATE -> connectVpnGateOrMirror(engine, requestedCountry, onlyPreferredCountry = true, useMirror = false)
                    OpenSourceVpnProvider.VPNGATE_MIRROR -> connectVpnGateOrMirror(engine, requestedCountry, onlyPreferredCountry = true, useMirror = true)
                    OpenSourceVpnProvider.RISEUP_VPN,
                    OpenSourceVpnProvider.CALYX_VPN -> connectLeapProvider(engine, requestedCountry, onlyPreferredCountry = true)
                    OpenSourceVpnProvider.VPN_BOOK -> connectVpnBook(requestedCountry, vpnBookPasswordArg, onlyPreferredCountry = true)
                    OpenSourceVpnProvider.AUTO_OVPN,
                    OpenSourceVpnProvider.IPSPEED_VPN,
                    OpenSourceVpnProvider.FREE_OPENVPN,
                    OpenSourceVpnProvider.VPN_JANTIT -> connectCommunityProvider(engine, requestedCountry, onlyPreferredCountry = true)
                    else -> false
                }
                if (ok) return true
            }
            // Strict Country Lock forbids connecting Cloudflare WARP or another country!
            if (strictCountryLock) {
                return false
            }
        }

        // Non-strict or AUTO country: try WARP + all OpenVPN engines globally
        SystemVpnStateHolder.update {
            it.copy(statusDetail = "Auto-10: Connecting Cloudflare WARP WireGuard...")
        }
        if (connectCloudflareWarp(strictCountryCode = null)) {
            return true
        }

        val fallbackEngines = listOf(
            OpenSourceVpnProvider.VPN_GATE,
            OpenSourceVpnProvider.VPNGATE_MIRROR,
            OpenSourceVpnProvider.RISEUP_VPN,
            OpenSourceVpnProvider.CALYX_VPN,
            OpenSourceVpnProvider.VPN_BOOK,
            OpenSourceVpnProvider.AUTO_OVPN,
            OpenSourceVpnProvider.IPSPEED_VPN,
            OpenSourceVpnProvider.FREE_OPENVPN,
            OpenSourceVpnProvider.VPN_JANTIT
        )
        for (engine in fallbackEngines) {
            SystemVpnStateHolder.update {
                it.copy(statusDetail = "Auto-10: Trying live relay on ${engine.shortLabel}...")
            }
            val pref = if (hasCountryPref) requestedCountry else null
            val ok = when (engine) {
                OpenSourceVpnProvider.VPN_GATE -> connectVpnGateOrMirror(engine, pref, onlyPreferredCountry = false, useMirror = false)
                OpenSourceVpnProvider.VPNGATE_MIRROR -> connectVpnGateOrMirror(engine, pref, onlyPreferredCountry = false, useMirror = true)
                OpenSourceVpnProvider.RISEUP_VPN,
                OpenSourceVpnProvider.CALYX_VPN -> connectLeapProvider(engine, pref, onlyPreferredCountry = false)
                OpenSourceVpnProvider.VPN_BOOK -> connectVpnBook(pref, vpnBookPasswordArg, onlyPreferredCountry = false)
                OpenSourceVpnProvider.AUTO_OVPN,
                OpenSourceVpnProvider.IPSPEED_VPN,
                OpenSourceVpnProvider.FREE_OPENVPN,
                OpenSourceVpnProvider.VPN_JANTIT -> connectCommunityProvider(engine, pref, onlyPreferredCountry = false)
                else -> false
            }
            if (ok) return true
        }
        return false
    }

    private suspend fun connectCloudflareWarp(strictCountryCode: String?): Boolean {
        SystemVpnStateHolder.update {
            it.copy(statusDetail = "Registering Cloudflare WARP WireGuard keys...")
        }
        val warpConfigs = OpenSourceVpnProviders.registerCloudflareWarp()
        if (warpConfigs.isEmpty()) {
            SystemVpnStateHolder.update {
                it.copy(statusDetail = "Cloudflare WARP API unavailable on this network")
            }
            return false
        }

        for (cfg in warpConfigs.take(5)) {
            val startMs = System.currentTimeMillis()
            SystemVpnStateHolder.update {
                it.copy(statusDetail = "WARP WireGuard handshake -> ${cfg.endpointHost}:${cfg.endpointPort}...")
            }
            val session = WireGuardTunnelSession(
                service = this@DroidSpaceVpnService,
                config = cfg,
                onStatusUpdate = { msg ->
                    SystemVpnStateHolder.update { it.copy(statusDetail = msg) }
                },
                onUnexpectedDisconnect = { reason ->
                    if (SystemVpnStateHolder.state.value.isConnected) {
                        stopActiveTunnels(status = reason)
                        stopSelf()
                    }
                }
            )
            wgSession = session

            var established = false
            val ok = session.connectAndRun(
                builderFactory = { localV4 ->
                    Builder()
                        .setSession("DroidSpace WARP")
                        .setMtu(1280)
                        .addAddress(localV4, 32)
                        .addRoute("0.0.0.0", 0)
                        .apply {
                            runCatching {
                                addAddress("fd00:10:66::2", 128)
                                addRoute("::", 0)
                            }
                        }
                        .addDnsServer("1.1.1.1")
                        .addDnsServer("1.0.0.1")
                },
                onEstablished = { established = true }
            )
            if (!ok || !established) {
                session.stop()
                wgSession = null
                continue
            }

            delay(450)
            val probe = OpenSourceVpnProviders.probeSystemExitIp()
            val verifiedCc = VmProxyHealthService.normalizeCountryIso(probe.countryCode)
            if (strictCountryCode != null && verifiedCc.isNotBlank() &&
                !verifiedCc.equals(strictCountryCode, ignoreCase = true)
            ) {
                SystemVpnStateHolder.update {
                    it.copy(statusDetail = "WARP routed to $verifiedCc instead of $strictCountryCode — skipping (Strict Lock)")
                }
                session.stop()
                wgSession = null
                continue
            }

            val latency = (System.currentTimeMillis() - startMs).toInt().coerceAtLeast(1)
            val verifiedIp = probe.exitIp.ifBlank { cfg.clientAddressV4 }
            val cc = verifiedCc.ifBlank { "CF" }
            val cname = probe.countryName.ifBlank { "Cloudflare Edge" }

            SystemVpnStateHolder.update {
                it.copy(
                    phase = SystemVpnPhase.CONNECTED,
                    provider = OpenSourceVpnProvider.CLOUDFLARE_WARP,
                    serverLabel = "WARP ${cfg.endpointHost}:${cfg.endpointPort}",
                    countryCode = cc,
                    countryName = cname,
                    city = probe.city,
                    timeZoneId = probe.timeZoneId,
                    latitude = probe.latitude,
                    longitude = probe.longitude,
                    exitIp = verifiedIp,
                    latencyMs = latency,
                    warpActive = probe.warpActive || probe.success,
                    statusDetail = "Connected · Cloudflare WARP ($cc) · $verifiedIp · ${latency}ms"
                )
            }
            VmProxyNetworkPool.evictAllConnectionPools()
            updateNotification("WARP Active ($cc) · $verifiedIp")
            return true
        }
        return false
    }

    private suspend fun connectVpnGateOrMirror(
        provider: OpenSourceVpnProvider,
        preferredCountry: String?,
        onlyPreferredCountry: Boolean,
        useMirror: Boolean
    ): Boolean {
        val normPref = preferredCountry?.let { VmProxyHealthService.normalizeCountryIso(it) }
            ?.takeIf { it != "AUTO" && it.length == 2 }
        SystemVpnStateHolder.update {
            it.copy(statusDetail = "Fetching ${provider.title} relays...")
        }
        val allServers = if (useMirror) {
            OpenSourceVpnProviders.fetchVpnGateMirrorServers(normPref)
        } else {
            OpenSourceVpnProviders.fetchVpnGateServers(normPref)
        }
        if (allServers.isEmpty()) return false

        SystemVpnStateHolder.cachedVpnGateServers = allServers
        val baseCountries = listOf("AUTO", "IN", "US", "GB", "JP", "SG", "DE", "CA", "FR", "KR", "NL", "ID", "AE", "PK", "BD")
        val dynamicCodes = allServers.map { it.countryShort }.filter { it.length == 2 }.distinct()
        SystemVpnStateHolder.update {
            it.copy(
                vpnGateDirectoryCount = allServers.size,
                availableCountries = (baseCountries + dynamicCodes).distinct()
            )
        }

        val filtered = if (onlyPreferredCountry && normPref != null) {
            allServers.filter { it.countryShort.equals(normPref, ignoreCase = true) }
        } else {
            allServers
        }
        if (filtered.isEmpty()) return false

        SystemVpnStateHolder.update {
            it.copy(statusDetail = "Probing fastest reachable ${provider.shortLabel} nodes (${filtered.size} found)...")
        }
        val reachable = OpenSourceVpnProviders.filterReachableVpnGate(filtered, maxCheck = 20)
        if (reachable.isEmpty()) return false

        for (relay in reachable.take(8)) {
            val ovpnCfg = relay.parsedConfig ?: continue
            val ok = establishOpenVpnSession(
                provider = provider,
                ovpnCfg = ovpnCfg,
                username = "vpn",
                password = "vpn",
                serverLabel = "${provider.shortLabel} ${relay.hostName}",
                expectedCountryCode = relay.countryShort,
                expectedCountryName = relay.countryLong,
                fallbackIp = relay.ip,
                strictExpectedCountry = if (onlyPreferredCountry) normPref else null
            )
            if (ok) return true
        }
        return false
    }

    private suspend fun connectLeapProvider(
        provider: OpenSourceVpnProvider,
        preferredCountry: String?,
        onlyPreferredCountry: Boolean
    ): Boolean {
        val normPref = preferredCountry?.let { VmProxyHealthService.normalizeCountryIso(it) }
            ?.takeIf { it != "AUTO" && it.length == 2 }
        SystemVpnStateHolder.update {
            it.copy(statusDetail = "Fetching ${provider.title} gateways & cert...")
        }
        val gateways = if (provider == OpenSourceVpnProvider.RISEUP_VPN) {
            OpenSourceVpnProviders.fetchRiseupGateways(normPref)
        } else {
            OpenSourceVpnProviders.fetchCalyxGateways(normPref)
        }
        val candidates = if (onlyPreferredCountry && normPref != null) {
            gateways.filter { it.countryCode.equals(normPref, ignoreCase = true) }
        } else {
            gateways
        }
        if (candidates.isEmpty()) return false

        for (gw in candidates.take(8)) {
            val cfg = gw.toParsedOvpnConfig()
            if (cfg.useTcp && !OpenSourceVpnProviders.isTcpReachable(cfg.remoteHost, cfg.remotePort, 2100)) {
                continue
            }
            val ok = establishOpenVpnSession(
                provider = provider,
                ovpnCfg = cfg,
                username = "",
                password = "",
                serverLabel = "${provider.shortLabel} ${gw.locationName}",
                expectedCountryCode = gw.countryCode,
                expectedCountryName = gw.locationName,
                fallbackIp = gw.ip,
                strictExpectedCountry = if (onlyPreferredCountry) normPref else null
            )
            if (ok) return true
        }
        return false
    }

    private suspend fun connectVpnBook(
        preferredCountry: String?,
        passwordArg: String,
        onlyPreferredCountry: Boolean = false
    ): Boolean {
        val normPref = preferredCountry?.let { VmProxyHealthService.normalizeCountryIso(it) }
            ?.takeIf { it != "AUTO" && it.length == 2 }
        SystemVpnStateHolder.update {
            it.copy(statusDetail = "Fetching VPNBook FreeVPN servers (vpnbook.com)...")
        }
        val catalog = OpenSourceVpnProviders.fetchVpnBookCatalog(normPref)
        SystemVpnStateHolder.cachedVpnBookCatalog = catalog

        val pass = passwordArg.ifBlank { SystemVpnStateHolder.state.value.vpnBookPasswordInput }
            .ifBlank { catalog.detectedPassword }
        SystemVpnStateHolder.update {
            it.copy(
                vpnBookPasswordHint = if (catalog.detectedPassword.isNotBlank()) {
                    "Detected password: ${catalog.detectedPassword}"
                } else {
                    "Get live free password at vpnbook.com/freevpn if auth prompts"
                }
            )
        }
        if (pass.isBlank()) {
            SystemVpnStateHolder.update {
                it.copy(statusDetail = "VPNBook requires live password from vpnbook.com/freevpn (skipping to available provider)")
            }
            return false
        }

        val candidates = if (onlyPreferredCountry && normPref != null) {
            catalog.servers.filter { it.countryCode.equals(normPref, ignoreCase = true) }
        } else {
            catalog.servers
        }
        if (candidates.isEmpty()) return false

        for (srv in candidates.take(6)) {
            val ovpnCfg = OpenSourceVpnProviders.downloadVpnBookOvpn(srv, preferTcp = true) ?: continue
            if (ovpnCfg.useTcp && !OpenSourceVpnProviders.isTcpReachable(ovpnCfg.remoteHost, ovpnCfg.remotePort, 2200)) {
                continue
            }
            val ok = establishOpenVpnSession(
                provider = OpenSourceVpnProvider.VPN_BOOK,
                ovpnCfg = ovpnCfg,
                username = srv.username,
                password = pass,
                serverLabel = "VPNBook ${srv.hostName}",
                expectedCountryCode = srv.countryCode,
                expectedCountryName = srv.countryName,
                fallbackIp = ovpnCfg.remoteHost,
                strictExpectedCountry = if (onlyPreferredCountry) normPref else null
            )
            if (ok) return true
        }
        return false
    }

    private suspend fun connectCommunityProvider(
        provider: OpenSourceVpnProvider,
        preferredCountry: String?,
        onlyPreferredCountry: Boolean
    ): Boolean {
        val normPref = preferredCountry?.let { VmProxyHealthService.normalizeCountryIso(it) }
            ?.takeIf { it != "AUTO" && it.length == 2 }
        SystemVpnStateHolder.update {
            it.copy(statusDetail = "Fetching ${provider.title} OpenVPN profiles...")
        }
        val list = when (provider) {
            OpenSourceVpnProvider.AUTO_OVPN -> OpenSourceVpnProviders.fetchAutoOvpnCandidates(normPref)
            OpenSourceVpnProvider.IPSPEED_VPN -> OpenSourceVpnProviders.fetchIpSpeedCandidates(normPref)
            OpenSourceVpnProvider.FREE_OPENVPN -> OpenSourceVpnProviders.fetchFreeOpenVpnCandidates(normPref)
            OpenSourceVpnProvider.VPN_JANTIT -> OpenSourceVpnProviders.fetchVpnJantitCandidates(normPref)
            else -> emptyList()
        }
        val candidates = if (onlyPreferredCountry && normPref != null) {
            list.filter { it.countryCode.equals(normPref, ignoreCase = true) }
        } else {
            list
        }
        if (candidates.isEmpty()) return false

        for (item in candidates.take(8)) {
            val ovpnCfg = OpenSourceVpnProviders.downloadCommunityOvpnConfig(item) ?: continue
            if (ovpnCfg.useTcp && !OpenSourceVpnProviders.isTcpReachable(ovpnCfg.remoteHost, ovpnCfg.remotePort, 2100)) {
                continue
            }
            val user = item.username.ifBlank { if (ovpnCfg.requiresUserPass) "vpn" else "" }
            val pass = item.password.ifBlank { if (ovpnCfg.requiresUserPass) "vpn" else "" }
            val ok = establishOpenVpnSession(
                provider = provider,
                ovpnCfg = ovpnCfg,
                username = user,
                password = pass,
                serverLabel = "${provider.shortLabel} ${item.label}",
                expectedCountryCode = item.countryCode,
                expectedCountryName = item.countryCode,
                fallbackIp = ovpnCfg.remoteHost,
                strictExpectedCountry = if (onlyPreferredCountry) normPref else null
            )
            if (ok) return true
        }
        return false
    }

    private suspend fun establishOpenVpnSession(
        provider: OpenSourceVpnProvider,
        ovpnCfg: ParsedOvpnConfig,
        username: String,
        password: String,
        serverLabel: String,
        expectedCountryCode: String,
        expectedCountryName: String,
        fallbackIp: String,
        strictExpectedCountry: String?
    ): Boolean {
        val startMs = System.currentTimeMillis()
        SystemVpnStateHolder.update {
            it.copy(
                statusDetail = "Connecting $serverLabel (${expectedCountryCode.ifBlank { "VPN" }}) -> ${ovpnCfg.remoteHost}:${ovpnCfg.remotePort}..."
            )
        }
        val session = OpenVpnTunnelSession(
            service = this@DroidSpaceVpnService,
            config = ovpnCfg,
            username = username,
            password = password,
            onStatusUpdate = { msg ->
                SystemVpnStateHolder.update { it.copy(statusDetail = msg) }
            },
            onUnexpectedDisconnect = { reason ->
                if (SystemVpnStateHolder.state.value.isConnected) {
                    stopActiveTunnels(status = reason)
                    stopSelf()
                }
            }
        )
        ovpnSession = session

        var established = false
        val ok = session.connectAndRun(
            builderFactory = { push ->
                val b = Builder()
                    .setSession("DroidSpace ${provider.shortLabel} (${expectedCountryCode.ifBlank { "VPN" }})")
                    .setMtu(1400)
                    .addAddress(push.localIp, push.prefixLength)
                    .addRoute("0.0.0.0", 0)
                    .apply {
                        runCatching {
                            addAddress("fd00:10:66::2", 128)
                            addRoute("::", 0)
                        }
                    }
                val dnsServers = push.dnsServers.filter { it.isNotBlank() }.ifEmpty { listOf("1.1.1.1", "8.8.8.8") }
                dnsServers.take(2).forEach { dns ->
                    runCatching { b.addDnsServer(dns) }
                }
                b
            },
            onEstablished = { established = true }
        )
        if (!ok || !established) {
            session.stop()
            ovpnSession = null
            return false
        }

        delay(450)
        val probe = OpenSourceVpnProviders.probeSystemExitIp()
        val verifiedCc = VmProxyHealthService.normalizeCountryIso(probe.countryCode)
        // Strict Country Lock verification: reject mislabeled exit nodes before marking CONNECTED!
        if (!strictExpectedCountry.isNullOrBlank() && verifiedCc.isNotBlank() &&
            !verifiedCc.equals(strictExpectedCountry, ignoreCase = true)
        ) {
            SystemVpnStateHolder.update {
                it.copy(statusDetail = "Node $serverLabel exited in $verifiedCc (expected $strictExpectedCountry) — Strict Lock rejecting...")
            }
            session.stop()
            ovpnSession = null
            return false
        }

        val latency = (System.currentTimeMillis() - startMs).toInt().coerceAtLeast(1)
        val finalIp = probe.exitIp.ifBlank { fallbackIp }
        val finalCc = verifiedCc.ifBlank { VmProxyHealthService.normalizeCountryIso(expectedCountryCode) }
        val finalCountryName = probe.countryName.ifBlank { expectedCountryName.ifBlank { finalCc } }

        SystemVpnStateHolder.update {
            it.copy(
                phase = SystemVpnPhase.CONNECTED,
                provider = provider,
                serverLabel = serverLabel,
                countryCode = finalCc,
                countryName = finalCountryName,
                city = probe.city,
                timeZoneId = probe.timeZoneId,
                latitude = probe.latitude,
                longitude = probe.longitude,
                exitIp = finalIp,
                latencyMs = latency,
                warpActive = false,
                statusDetail = "Connected · ${provider.shortLabel} $finalCountryName ($finalCc) · $finalIp · ${latency}ms"
            )
        }
        VmProxyNetworkPool.evictAllConnectionPools()
        updateNotification("${provider.shortLabel} ($finalCc) · $finalIp")
        return true
    }

    private fun stopTunnelsOnly() {
        runCatching { wgSession?.stop() }
        wgSession = null
        runCatching { ovpnSession?.stop() }
        ovpnSession = null
        VmProxyNetworkPool.evictAllConnectionPools()
    }

    private fun stopActiveTunnels(status: String) {
        activeConnectJob?.cancel()
        stopTunnelsOnly()
        SystemVpnStateHolder.update {
            it.copy(
                phase = SystemVpnPhase.DISCONNECTED,
                exitIp = "",
                serverLabel = "",
                countryCode = "",
                countryName = "",
                city = "",
                timeZoneId = "",
                latitude = null,
                longitude = null,
                latencyMs = 0,
                warpActive = false,
                statusDetail = status
            )
        }
        stopForegroundCompat()
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onRevoke() {
        stopActiveTunnels(status = "VPN revoked by Android system")
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnelsOnly()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "DroidSpace Open-Source VPN",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows active Open-Source VPN tunnel status (WARP, Riseup, Calyx, VPN Gate, VPNBook)"
                    }
                )
            }
        }
    }

    private fun buildNotification(text: String): Notification {
        ensureNotificationChannel()
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DroidSpaceVpnService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("DroidSpace VPN Tunnel")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Disconnect", stopIntent)
            .build()
    }

    private fun startForegroundSafe(text: String) {
        val n = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun updateNotification(text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, buildNotification(text))
        }
    }

    companion object {
        const val ACTION_CONNECT = "com.example.vpn.CONNECT"
        const val ACTION_DISCONNECT = "com.example.vpn.DISCONNECT"
        const val EXTRA_PROVIDER = "extra_provider"
        const val EXTRA_COUNTRY_CODE = "extra_country_code"
        const val EXTRA_VPNBOOK_PASS = "extra_vpnbook_pass"
        const val EXTRA_STRICT_COUNTRY = "extra_strict_country"
        private const val CHANNEL_ID = "droidspace_vpn_channel"
        private const val NOTIF_ID = 4209

        fun startConnect(
            context: Context,
            provider: OpenSourceVpnProvider,
            countryCode: String = "AUTO",
            vpnBookPassword: String = "",
            strictCountryLock: Boolean = SystemVpnStateHolder.state.value.strictCountryLock
        ) {
            val intent = Intent(context, DroidSpaceVpnService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_PROVIDER, provider.key)
                putExtra(EXTRA_COUNTRY_CODE, countryCode)
                putExtra(EXTRA_VPNBOOK_PASS, vpnBookPassword)
                putExtra(EXTRA_STRICT_COUNTRY, strictCountryLock)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun disconnect(context: Context) {
            val intent = Intent(context, DroidSpaceVpnService::class.java).setAction(ACTION_DISCONNECT)
            context.startService(intent)
        }
    }
}
