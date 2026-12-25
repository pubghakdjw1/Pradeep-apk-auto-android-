package com.example.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.VpnService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.HostHardwareInfo
import com.example.data.HostPreferences
import com.example.data.HostSystemProbe
import com.example.data.StorageBreakdown
import com.example.data.VirtualEnvironmentRepository
import com.example.data.db.DroidSpaceDatabase
import com.example.data.db.VirtualDeviceEntity
import com.example.data.db.VirtualFileEntity
import com.example.data.db.VirtualInstalledAppEntity
import com.example.model.CpuProfile
import com.example.model.FormFieldCategory
import com.example.model.GmsVersionPreset
import com.example.model.IdentityCountry
import com.example.model.MultiSyncCommand
import com.example.model.SmoothnessMode
import com.example.model.SyncDelayPreset
import com.example.model.SyncInputMode
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualAppCatalog
import com.example.model.VirtualAppId
import com.example.model.VirtualIdentityCatalog
import com.example.model.VmPresetTemplate
import com.example.network.BackgroundProxyPingPool
import com.example.network.DroidSpaceVpnService
import com.example.network.LiveExitGeoRegistry
import com.example.network.LiveFailoverEvent
import com.example.network.LiveVmProxyEndpointRegistry
import com.example.network.OpenSourceVpnProvider
import com.example.network.ParsedProxyEndpoint
import com.example.network.ProxyParser
import com.example.network.SystemVpnPhase
import com.example.network.SystemVpnState
import com.example.network.SystemVpnStateHolder
import com.example.network.VerifiedIpResult
import com.example.network.VmProxyHealthService
import com.example.network.VmProxyNetworkPool
import com.example.network.VmVpnProtocol
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlin.random.Random

sealed interface AppScreenRoute {
    data object HypervisorHome : AppScreenRoute
    data class VmCustomizer(val vmId: Long) : AppScreenRoute
    data class VirtualOsSession(val vmId: Long) : AppScreenRoute
    data class MultiVmSession(val vmIds: List<Long>) : AppScreenRoute
}

enum class BootPhase { OFF, BOOTING, RUNNING }

enum class WorkerStatus { WORKING, IDLE, PAUSED, ERROR }

data class TerminalLine(
    val text: String,
    val isCommand: Boolean = false,
    val isAccent: Boolean = false,
    val isError: Boolean = false
)

data class BrowserTabState(
    val tabId: String = "tab_1",
    val title: String = "MyDevice.io",
    val url: String = "https://mydevice.io"
)

data class RuntimeOsState(
    val route: AppScreenRoute = AppScreenRoute.HypervisorHome,
    val selectedVmId: Long? = null,
    val bootPhase: BootPhase = BootPhase.OFF,
    val bootProgress: Float = 0f,
    val bootStatusText: String = "",
    val openAppId: VirtualAppId? = null,
    val openCustomApp: VirtualInstalledAppEntity? = null,
    val floatingAppId: VirtualAppId? = null,
    val recentApps: List<VirtualAppId> = emptyList(),
    val showRecentsOverlay: Boolean = false,
    val showAppDrawer: Boolean = false,
    val showQuickSettings: Boolean = false,
    val isLocked: Boolean = false,
    val deviceFrameMode: Boolean = true,
    val virtualWifiOn: Boolean = true,
    val virtualMobileDataOn: Boolean = true,
    val virtualBluetoothOn: Boolean = false,
    val currentFilesPath: String = "/sdcard",
    val terminalWorkingDir: String = "/sdcard",
    val terminalLines: List<TerminalLine> = defaultTerminalBanner(),
    val isSuperuserShell: Boolean = false,
    val liveCpuLoadPercent: Int = 18,
    val liveRamUsedMb: Int = 1420,
    val liveFps: Int = 60,
    val browserUrl: String = "https://mydevice.io",
    val browserTabs: List<BrowserTabState> = listOf(BrowserTabState()),
    val activeTabId: String = "tab_1",
    val browserDesktopMode: Boolean = false,
    val virtualClipboard: String = "",
    val lastCapturedPassword: String = "",
    val workerStatus: WorkerStatus = WorkerStatus.IDLE,
    val workerActivity: String = "Ready",
    val workerError: String? = null,
    val snackbarMessage: String? = null
)

private fun defaultTerminalBanner(): List<TerminalLine> = listOf(
    TerminalLine("DroidSpace Virtual Shell (vsh 2.8.1)", isAccent = true),
    TerminalLine("Type 'help' for available commands, 'neofetch' for VM summary."),
    TerminalLine("")
)

data class MultiSessionState(
    val runningVmIds: List<Long> = emptyList(),
    val runtimes: Map<Long, RuntimeOsState> = emptyMap(),
    val syncAllEnabled: Boolean = true,
    val syncInputMode: SyncInputMode = SyncInputMode.SMART_UNIQUE,
    val syncDelayPreset: SyncDelayPreset = SyncDelayPreset.FAST_2_4,
    val activeFieldKey: String? = null,
    val activeFieldSelector: String? = null,
    val activeFieldCategory: FormFieldCategory? = null,
    val activeFieldLastValue: String = "",
    val fieldUniqueOverrides: Map<String, Boolean> = emptyMap(),
    val focusedVmId: Long? = null,
    val masterVmId: Long? = null,
    val isVpnOperationBusy: Boolean = false,
    val vpnOperationStatus: String = "",
    val allowDirectHostIp: Boolean = false,
    val pendingGateUrl: String? = null
) {
    fun isFieldUniqueEffective(category: FormFieldCategory?, fieldKey: String?): Boolean {
        if (fieldKey != null && fieldUniqueOverrides.containsKey(fieldKey)) {
            return fieldUniqueOverrides[fieldKey] == true
        }
        if (syncInputMode == SyncInputMode.EXACT_SAME) return false
        return category?.defaultUniqueInSmartMode ?: true
    }
}

data class DroidSpaceUiState(
    val devices: List<VirtualDeviceEntity> = emptyList(),
    val hostInfo: HostHardwareInfo,
    val hostPrefs: HostPreferences = HostPreferences(),
    val activeVm: VirtualDeviceEntity? = null,
    val activeVmFiles: List<VirtualFileEntity> = emptyList(),
    val activeVmCustomApps: List<VirtualInstalledAppEntity> = emptyList(),
    val storageBreakdown: StorageBreakdown? = null,
    val runtime: RuntimeOsState = RuntimeOsState(),
    val multiSession: MultiSessionState = MultiSessionState(),
    val multiVmFiles: Map<Long, List<VirtualFileEntity>> = emptyMap(),
    val multiVmCustomApps: Map<Long, List<VirtualInstalledAppEntity>> = emptyMap(),
    val isInitialized: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class DroidSpaceViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = DroidSpaceDatabase.getInstance(application).virtualDao()
    private val repository = VirtualEnvironmentRepository(application, dao)
    private val hostInfo = HostSystemProbe.readHostInfo(application)

    private val runtimeState = MutableStateFlow(RuntimeOsState())
    private val selectedVmIdFlow = MutableStateFlow<Long?>(null)
    private val multiSessionFlow = MutableStateFlow(MultiSessionState())
    private val _syncEvents = MutableSharedFlow<MultiSyncCommand>(extraBufferCapacity = 256)
    val syncEvents: SharedFlow<MultiSyncCommand> = _syncEvents.asSharedFlow()

    data class PendingVpnConnectRequest(
        val provider: OpenSourceVpnProvider,
        val countryCode: String,
        val vpnBookPassword: String,
        val strictCountryLock: Boolean = true
    )

    val systemVpnState: StateFlow<SystemVpnState> = SystemVpnStateHolder.state
    private val _pendingVpnPermissionIntent = MutableStateFlow<Pair<Intent, PendingVpnConnectRequest>?>(null)
    val pendingVpnPermissionIntent: StateFlow<Pair<Intent, PendingVpnConnectRequest>?> = _pendingVpnPermissionIntent.asStateFlow()

    private data class QueuedVmCommand(
        val command: MultiSyncCommand,
        val delayMs: Long,
        val pendingLabel: String,
        val doneLabel: String
    )

    private val vmActionQueues = mutableMapOf<Long, Channel<QueuedVmCommand>>()
    private val vmQueueJobs = mutableMapOf<Long, Job>()
    private val inputSyncDebounceJobs = mutableMapOf<String, Job>()
    private val lastFailoverAtMs = ConcurrentHashMap<Long, Long>()
    private val failoverBackoffMs = ConcurrentHashMap<Long, Long>()
    private val activeFailoverVmIds = ConcurrentHashMap.newKeySet<Long>()
    private val consecutiveProbeFailures = ConcurrentHashMap<Long, Int>()
    private val liveProxyMetrics = ConcurrentHashMap<Long, Triple<Int, Double, Int>>() // pingMs, mbps, stabilityScore

    private var bootJob: Job? = null
    private var telemetryJob: Job? = null
    private var multiTelemetryJob: Job? = null
    private var vpnAssignJob: Job? = null
    private var customizerReturnRoute: AppScreenRoute? = null
    private val sessionStartTime = System.currentTimeMillis()
    private val tabCounter = AtomicInteger(2)

    companion object {
        fun computeRandomVmDelayMs(
            preset: SyncDelayPreset,
            rank: Int,
            totalTargets: Int,
            waveSalt: Int
        ): Long {
            if (preset == SyncDelayPreset.INSTANT || preset.maxSec <= 0) return 0L
            val minMs = preset.minSec * 1000L
            val maxMs = preset.maxSec * 1000L
            val span = (maxMs - minMs).coerceAtLeast(400L)
            val buckets = totalTargets.coerceIn(1, 12)
            val slotWidth = (span / buckets).coerceAtLeast(180L)
            val bucketIdx = (rank + waveSalt) % buckets
            val jitter = Random.nextLong(40L, slotWidth.coerceAtLeast(80L))
            val baseOffset = (bucketIdx * slotWidth) + jitter
            val extraWave = if (totalTargets > 12) ((rank / 12) * 350L) else 0L
            return (minMs + (baseOffset % (span + 1)) + extraWave).coerceAtLeast(minMs)
        }

        internal data class ProxyAllocationEntry(
            val result: VerifiedIpResult,
            val sharedCountryNode: Boolean = false
        )

        internal fun allocateProxiesForDevices(
            devices: List<VirtualDeviceEntity>,
            poolByCountry: Map<String, List<VerifiedIpResult>>,
            preferredOverrideIso: String? = null,
            strictCountryOnly: Boolean = true
        ): Map<Long, ProxyAllocationEntry?> {
            val normOverride = preferredOverrideIso
                ?.let { VmProxyHealthService.normalizeCountryIso(it) }
                ?.takeIf { it.length == 2 }
            val normalizedPools = LinkedHashMap<String, MutableList<VerifiedIpResult>>()
            val baseCountryPools = HashMap<String, List<VerifiedIpResult>>()
            poolByCountry.forEach { (rawIso, items) ->
                val normKey = if (rawIso == "*") "*" else VmProxyHealthService.normalizeCountryIso(rawIso)
                val existing = normalizedPools.getOrPut(normKey) { mutableListOf() }
                items.forEach { item ->
                    if (existing.none { it.exitIp == item.exitIp }) {
                        existing += item
                    }
                }
            }
            normalizedPools.forEach { (k, v) ->
                if (k != "*") baseCountryPools[k] = v.toList()
            }

            val roundRobinCursors = HashMap<String, Int>()
            val assignedIds = HashMap<Long, ProxyAllocationEntry?>()

            devices.forEach { dev ->
                val desiredIso = normOverride ?: IdentityCountry.fromNameOrCode(dev.personaCountry).isoAlpha2
                val countryRemaining = normalizedPools[desiredIso]

                if (countryRemaining != null && countryRemaining.isNotEmpty()) {
                    val chosen = countryRemaining.removeAt(0)
                    // Also remove from any "*" fallback pool so unique IPs stay distinct
                    normalizedPools["*"]?.removeAll { it.exitIp == chosen.exitIp }
                    assignedIds[dev.id] = ProxyAllocationEntry(chosen, sharedCountryNode = false)
                } else if (strictCountryOnly) {
                    // Under strict country lock, reuse a verified node of the SAME country rather than leaking Direct or another country (e.g. ID on IN)
                    val sameCountryPool = baseCountryPools[desiredIso]
                        ?: normalizedPools.values.flatten().filter {
                            VmProxyHealthService.normalizeCountryIso(it.countryCode).equals(desiredIso, ignoreCase = true)
                        }
                    if (sameCountryPool.isNotEmpty()) {
                        val cursor = roundRobinCursors.getOrDefault(desiredIso, 0)
                        val reused = sameCountryPool[cursor % sameCountryPool.size]
                        roundRobinCursors[desiredIso] = cursor + 1
                        assignedIds[dev.id] = ProxyAllocationEntry(reused, sharedCountryNode = true)
                    } else {
                        assignedIds[dev.id] = null
                    }
                } else {
                    // Non-strict fallback: try matching country in global pool, then any remaining verified node
                    val globalPool = normalizedPools["*"] ?: normalizedPools.values.firstOrNull { it.isNotEmpty() }
                    val fallbackMatchIdx = globalPool?.indexOfFirst {
                        VmProxyHealthService.normalizeCountryIso(it.countryCode).equals(desiredIso, ignoreCase = true)
                    } ?: -1
                    val chosen = when {
                        globalPool != null && fallbackMatchIdx >= 0 -> globalPool.removeAt(fallbackMatchIdx)
                        globalPool != null && globalPool.isNotEmpty() -> globalPool.removeAt(0)
                        else -> normalizedPools.values.firstOrNull { it.isNotEmpty() }?.removeAt(0)
                    }
                    assignedIds[dev.id] = chosen?.let { ProxyAllocationEntry(it, sharedCountryNode = false) }
                }
            }
            return assignedIds
        }

        fun buildAllVaultExportText(
            vms: List<VirtualDeviceEntity>,
            runtimes: Map<Long, RuntimeOsState>
        ): String = buildString {
            appendLine("=== DROIDSPACE MULTI-DEVICE VAULT EXPORT ===")
            appendLine("Total Devices: ${vms.size}")
            appendLine()
            vms.forEachIndexed { idx, dev ->
                val geo = VirtualIdentityCatalog.resolveGeoTimezone(dev)
                val rt = runtimes[dev.id]
                appendLine("#${idx + 1} ${dev.name} | ${dev.manufacturer} ${dev.deviceModelCode} (Android ${VirtualAndroidVersion.fromApi(dev.androidVersionApi).versionNumber})")
                appendLine("  Country : ${dev.personaCountry} (${geo.country.code}) | Locale: ${geo.jsLocaleTag}")
                appendLine("  Timezone: ${geo.timeZoneId} (${geo.gmtLabel})")
                appendLine("  Maps GPS: ${geo.latitude}, ${geo.longitude} (${geo.city})")
                if (dev.hasActiveVpnRoute) {
                    val ipText = dev.vpnExitIp.ifBlank { "${dev.vpnHost}:${dev.vpnPort}" }
                    appendLine("  VPN IP  : ${dev.vpnProtocol} -> $ipText (${dev.vpnExitCountry.ifBlank { geo.country.code }})")
                }
                appendLine("  Name    : ${dev.personaFullName} (@${dev.personaUsername})")
                appendLine("  Email   : ${dev.personaEmail}")
                appendLine("  Phone   : ${dev.personaPhone}")
                appendLine("  Address : ${dev.personaAddress}, ${dev.personaCity}, ${dev.personaState} ${dev.personaPinCode}")
                appendLine("  Password: ${dev.personaPassword}")
                if (!rt?.virtualClipboard.isNullOrBlank()) {
                    appendLine("  Clip/OTP: ${rt?.virtualClipboard}")
                }
                appendLine()
            }
        }
    }

    private val activeVmFlow = selectedVmIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(null) else repository.observeDevice(id)
    }

    private val activeVmFilesFlow = selectedVmIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeAllFiles(id)
    }

    private val activeVmCustomAppsFlow = selectedVmIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeCustomApps(id)
    }

    private val multiVmFilesFlow = multiSessionFlow
        .map { it.runningVmIds }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) {
                flowOf(emptyMap())
            } else {
                combine(ids.map { id -> repository.observeAllFiles(id).map { id to it } }) { pairs ->
                    pairs.toMap()
                }
            }
        }

    private val multiVmCustomAppsFlow = multiSessionFlow
        .map { it.runningVmIds }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) {
                flowOf(emptyMap())
            } else {
                combine(ids.map { id -> repository.observeCustomApps(id).map { id to it } }) { pairs ->
                    pairs.toMap()
                }
            }
        }

    private val vmMetaFlow = combine(
        repository.allDevices,
        repository.hostPreferences
    ) { devices, prefs -> devices to prefs }

    private val baseStateFlow = combine(
        vmMetaFlow,
        activeVmFlow,
        activeVmFilesFlow,
        activeVmCustomAppsFlow,
        runtimeState
    ) { (devices, prefs), activeVm, files, customApps, runtime ->
        val breakdown = if (activeVm != null) {
            repository.calculateStorageBreakdown(activeVm, files, customApps)
        } else null

        DroidSpaceUiState(
            devices = devices,
            hostInfo = hostInfo,
            hostPrefs = prefs,
            activeVm = activeVm,
            activeVmFiles = files,
            activeVmCustomApps = customApps,
            storageBreakdown = breakdown,
            runtime = runtime,
            isInitialized = true
        )
    }

    val uiState: StateFlow<DroidSpaceUiState> = combine(
        baseStateFlow,
        multiSessionFlow,
        multiVmFilesFlow,
        multiVmCustomAppsFlow
    ) { base, multiSession, multiFiles, multiCustomApps ->
        base.copy(
            multiSession = multiSession,
            multiVmFiles = multiFiles,
            multiVmCustomApps = multiCustomApps
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DroidSpaceUiState(hostInfo = hostInfo)
    )

    private var didAutoBootOnLaunch = false
    private var networkCallbackRegistered = false
    private var hasSeenInitialNetwork = false
    private val defaultNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (!hasSeenInitialNetwork) {
                hasSeenInitialNetwork = true
                return
            }
            // Wi-Fi <-> Mobile handoff or reconnect: flush stale sockets & re-check active VMs immediately
            VmProxyNetworkPool.evictAllConnectionPools()
            val activeIds = when (val route = runtimeState.value.route) {
                is AppScreenRoute.MultiVmSession -> multiSessionFlow.value.runningVmIds
                is AppScreenRoute.VirtualOsSession -> listOf(route.vmId)
                else -> emptyList()
            }
            if (activeIds.isNotEmpty()) {
                viewModelScope.launch {
                    delay(800L)
                    checkAndKeepAliveVms(activeIds)
                }
            }
        }
    }

    init {
        VmProxyNetworkPool.onInlineFailoverSwitched = { event ->
            handleInlineFailoverSwitched(event)
        }
        runCatching {
            val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                cm.registerDefaultNetworkCallback(defaultNetworkCallback)
                networkCallbackRegistered = true
            }
        }
        viewModelScope.launch {
            repository.ensureDefaultVmSeeded()
            BackgroundProxyPingPool.attachStorage(File(getApplication<Application>().filesDir, "ds_warm_vpn_pool.json"))
            BackgroundProxyPingPool.start(viewModelScope) {
                val vmCountries = uiState.value.devices.map {
                    IdentityCountry.fromNameOrCode(it.personaCountry).isoAlpha2
                }
                (vmCountries + listOf("US", "IN", "GB", "DE", "CA", "SG", "AU", "JP", "FR", "NL", "PK", "AE")).distinct()
            }
            combine(repository.allDevices, repository.hostPreferences) { devices, prefs ->
                devices to prefs
            }.collect { (devices, prefs) ->
                if (!didAutoBootOnLaunch && prefs.autoBootLastVm && devices.isNotEmpty() && runtimeState.value.route == AppScreenRoute.HypervisorHome) {
                    didAutoBootOnLaunch = true
                    val target = devices.find { it.id == prefs.lastBootedVmId } ?: devices.first()
                    bootVmInternal(target, forceAnimation = false)
                }
            }
        }
    }

    override fun onCleared() {
        if (networkCallbackRegistered) {
            runCatching {
                val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(defaultNetworkCallback)
            }
            networkCallbackRegistered = false
        }
        super.onCleared()
    }

    fun calculateStorageForCard(device: VirtualDeviceEntity): StorageBreakdown {
        return repository.calculateStorageBreakdown(device, emptyList())
    }

    fun calculateStorageForCardWithFiles(
        device: VirtualDeviceEntity,
        files: List<VirtualFileEntity>,
        customApps: List<VirtualInstalledAppEntity> = emptyList()
    ): StorageBreakdown {
        return repository.calculateStorageBreakdown(device, files, customApps)
    }

    fun setHostDarkTheme(enabled: Boolean) {
        viewModelScope.launch { repository.setHostDarkTheme(enabled) }
    }

    fun setFastBootEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setFastBootEnabled(enabled) }
    }

    fun setAutoBootLastVm(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoBootLastVm(enabled) }
    }

    fun createNewVm(
        template: VmPresetTemplate,
        customName: String,
        storageGb: Int,
        ramGb: Int,
        androidApi: Int,
        brand: String,
        model: String,
        modelCode: String,
        osSkin: String,
        soc: String,
        gpuVendor: String,
        gpuRenderer: String,
        country: IdentityCountry = IdentityCountry.INDIA
    ) {
        viewModelScope.launch {
            val newId = repository.createVmFromTemplate(
                template = template,
                customName = customName,
                customStorageGb = storageGb,
                customRamGb = ramGb,
                customAndroidApi = androidApi,
                customBrand = brand,
                customModel = model,
                customModelCode = modelCode,
                customOsSkin = osSkin,
                customSoc = soc,
                customGpuVendor = gpuVendor,
                customGpuRenderer = gpuRenderer,
                customCountry = country
            )
            BackgroundProxyPingPool.warmCountryUrgent(country.isoAlpha2)
            launchUniqueVpnAssignment(
                targetIds = listOf(newId),
                preferredCountryOverride = country,
                syncCountryToVpn = false,
                strictCountryLock = true
            )
            showSnackbar("Created $brand $model (${country.code}) · Auto-connecting ${country.code} VPN...")
            openCustomizer(newId)
        }
    }

    fun createRandomVm(openCustomizerAfter: Boolean = false) {
        viewModelScope.launch {
            val vm = repository.createRandomVm()
            val ver = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
            val country = IdentityCountry.fromNameOrCode(vm.personaCountry)
            BackgroundProxyPingPool.warmCountryUrgent(country.isoAlpha2)
            launchUniqueVpnAssignment(
                targetIds = listOf(vm.id),
                preferredCountryOverride = country,
                syncCountryToVpn = false,
                strictCountryLock = true
            )
            showSnackbar("Random OS: ${vm.manufacturer} ${vm.deviceModel} · ${ver.label} · Auto-connecting ${country.code} VPN")
            if (openCustomizerAfter) {
                openCustomizer(vm.id)
            }
        }
    }

    fun cloneVm(device: VirtualDeviceEntity) {
        viewModelScope.launch {
            val newId = repository.cloneVm(device)
            val country = IdentityCountry.fromNameOrCode(device.personaCountry)
            BackgroundProxyPingPool.warmCountryUrgent(country.isoAlpha2)
            launchUniqueVpnAssignment(
                targetIds = listOf(newId),
                preferredCountryOverride = country,
                syncCountryToVpn = false,
                strictCountryLock = true
            )
            showSnackbar("Cloned ${device.name} · Auto-connecting unique ${country.code} VPN")
        }
    }

    fun deleteVm(device: VirtualDeviceEntity) {
        viewModelScope.launch {
            repository.deleteVm(device.id)
            if (selectedVmIdFlow.value == device.id) {
                selectedVmIdFlow.value = null
                runtimeState.update { it.copy(route = AppScreenRoute.HypervisorHome) }
            }
            showSnackbar("Removed ${device.name}")
        }
    }

    fun updateVm(device: VirtualDeviceEntity) {
        viewModelScope.launch {
            repository.updateVm(device)
        }
    }

    fun clearVmCache(vmId: Long) {
        viewModelScope.launch {
            repository.clearVmCache(vmId)
            showSnackbar("Virtual Dalvik & shader cache cleared")
        }
    }

    fun openCustomizer(vmId: Long) {
        val currentRoute = runtimeState.value.route
        customizerReturnRoute = when (currentRoute) {
            is AppScreenRoute.MultiVmSession,
            is AppScreenRoute.VirtualOsSession -> currentRoute
            else -> AppScreenRoute.HypervisorHome
        }
        selectedVmIdFlow.value = vmId
        runtimeState.update {
            it.copy(
                selectedVmId = vmId,
                route = AppScreenRoute.VmCustomizer(vmId)
            )
        }
    }

    fun backFromCustomizer() {
        val ret = customizerReturnRoute
        customizerReturnRoute = null
        when (ret) {
            is AppScreenRoute.MultiVmSession -> {
                val liveIds = multiSessionFlow.value.runningVmIds
                if (liveIds.isNotEmpty()) {
                    runtimeState.update { it.copy(route = AppScreenRoute.MultiVmSession(liveIds)) }
                } else {
                    backToHypervisor()
                }
            }
            is AppScreenRoute.VirtualOsSession -> {
                selectedVmIdFlow.value = ret.vmId
                runtimeState.update { it.copy(selectedVmId = ret.vmId, route = ret) }
            }
            else -> backToHypervisor()
        }
    }

    fun backToHypervisor() {
        customizerReturnRoute = null
        bootJob?.cancel()
        telemetryJob?.cancel()
        multiTelemetryJob?.cancel()
        clearAllVmActionQueues()
        multiSessionFlow.value = MultiSessionState()
        runtimeState.update {
            it.copy(
                route = AppScreenRoute.HypervisorHome,
                bootPhase = BootPhase.OFF,
                openAppId = null,
                openCustomApp = null,
                showRecentsOverlay = false,
                showAppDrawer = false
            )
        }
    }

    fun bootVm(vmId: Long) {
        viewModelScope.launch {
            val device = uiState.value.devices.find { it.id == vmId }
                ?: dao.getDeviceById(vmId)
                ?: return@launch
            bootVmInternal(device, forceAnimation = false)
        }
    }

    fun rebootCurrentVm() {
        val vmId = selectedVmIdFlow.value ?: return
        viewModelScope.launch {
            val device = uiState.value.activeVm
                ?: dao.getDeviceById(vmId)
                ?: return@launch
            bootVmInternal(device, forceAnimation = true)
        }
    }

    private fun bootVmInternal(device: VirtualDeviceEntity, forceAnimation: Boolean) {
        selectedVmIdFlow.value = device.id
        val fastBoot = uiState.value.hostPrefs.fastBootEnabled
        val smoothMode = effectiveSmoothness(device)
        val skipDelay = !forceAnimation && (fastBoot || smoothMode == SmoothnessMode.ECO_LITE)

        bootJob?.cancel()
        telemetryJob?.cancel()

        viewModelScope.launch {
            repository.markVmBooted(device)
        }

        runtimeState.update {
            it.copy(
                selectedVmId = device.id,
                route = AppScreenRoute.VirtualOsSession(device.id),
                bootPhase = if (skipDelay) BootPhase.RUNNING else BootPhase.BOOTING,
                bootProgress = if (skipDelay) 1f else 0.1f,
                bootStatusText = if (skipDelay) "Ready" else "Booting ${device.manufacturer} ${device.deviceModel} (${VirtualAndroidVersion.fromApi(device.androidVersionApi).label})...",
                openAppId = null,
                openCustomApp = null,
                floatingAppId = null,
                recentApps = emptyList(),
                showRecentsOverlay = false,
                showAppDrawer = false,
                showQuickSettings = false,
                isLocked = device.lockScreenEnabled,
                currentFilesPath = "/sdcard",
                terminalWorkingDir = "/sdcard",
                terminalLines = defaultTerminalBanner(),
                isSuperuserShell = false
            )
        }

        if (!skipDelay) {
            bootJob = viewModelScope.launch {
                val stages = listOf(
                    0.30f to "Mounting ${device.storageQuotaGb} GB storage & ${device.osSkinName}...",
                    0.62f to "Applying ${device.cpuCores} vCores, ${device.ramGb} GB RAM & ${device.dpiScale} DPI...",
                    0.88f to "Starting ${device.manufacturer} SystemUI & browser identity...",
                    1.00f to "Environment ready"
                )
                for ((progress, text) in stages) {
                    delay(if (forceAnimation) 220L else 300L)
                    runtimeState.update {
                        it.copy(bootProgress = progress, bootStatusText = text)
                    }
                }
                delay(150L)
                runtimeState.update { it.copy(bootPhase = BootPhase.RUNNING) }
            }
        }

        startTelemetryLoop(device)
        val desiredCountry = IdentityCountry.fromNameOrCode(device.personaCountry)
        val exitIso = VmProxyHealthService.normalizeCountryIso(device.vpnExitCountry)
        val strictLock = SystemVpnStateHolder.state.value.strictCountryLock
        val needsAutoVpn = !device.hasActiveVpnRoute ||
            device.vpnExitIp.isBlank() ||
            (strictLock && exitIso.isNotBlank() && exitIso != desiredCountry.isoAlpha2)
        if (needsAutoVpn) {
            BackgroundProxyPingPool.warmCountryUrgent(desiredCountry.isoAlpha2)
            launchUniqueVpnAssignment(
                targetIds = listOf(device.id),
                preferredCountryOverride = desiredCountry,
                syncCountryToVpn = false,
                strictCountryLock = true
            )
        } else if (LiveExitGeoRegistry.getForVm(device.id, device.vpnExitIp) == null) {
            refreshVmExitGeoQuietly(device)
        }
    }

    private fun refreshVmExitGeoQuietly(device: VirtualDeviceEntity) {
        viewModelScope.launch {
            val endpoint = ParsedProxyEndpoint(
                protocol = VmVpnProtocol.fromKey(device.vpnProtocol),
                host = device.vpnHost.trim(),
                port = device.vpnPort,
                username = device.vpnUsername,
                password = device.vpnPassword
            )
            val res = VmProxyHealthService.verifyProxyWithGeo(endpoint)
            if (res.success && res.exitIp.isNotBlank()) {
                LiveExitGeoRegistry.recordVerifiedResult(device.id, res)
                val nextIso = VmProxyHealthService.normalizeCountryIso(res.countryCode).ifBlank { device.vpnExitCountry }
                repository.updateVm(
                    device.copy(
                        vpnExitIp = res.exitIp,
                        vpnExitCountry = nextIso,
                        vpnLatencyMs = res.latencyMs,
                        vpnStatusLabel = "${endpoint.protocol.key} · ${res.exitIp}"
                    )
                )
            }
        }
    }

    private fun startTelemetryLoop(initialDevice: VirtualDeviceEntity) {
        telemetryJob?.cancel()
        telemetryJob = viewModelScope.launch {
            var tick = 0
            while (true) {
                tick++
                val currentVm = uiState.value.activeVm ?: initialDevice
                val runtime = runtimeState.value
                val openAppsRam = runtime.recentApps.sumOf { VirtualAppCatalog.specFor(it).ramMb }
                val baseOsRam = 680 + (currentVm.ramGb * 75)
                val totalRamMb = currentVm.ramGb * 1024
                val usedRam = (baseOsRam + openAppsRam + Random.nextInt(-18, 24))
                    .coerceIn(400, (totalRamMb * 0.92f).toInt())

                val cpuProfile = CpuProfile.entries.find { it.name == currentVm.cpuProfileKey }
                    ?: CpuProfile.BALANCED
                val baseCpu = when {
                    runtime.openAppId != null -> 26
                    runtime.showAppDrawer -> 18
                    else -> 9
                }
                val cpuLoad = ((baseCpu * cpuProfile.speedMultiplier) + Random.nextInt(0, 12))
                    .roundToInt().coerceIn(4, 96)

                val fpsTarget = when (effectiveSmoothness(currentVm)) {
                    SmoothnessMode.ECO_LITE -> 60
                    SmoothnessMode.BALANCED_60 -> 60
                    SmoothnessMode.TURBO_ULTRA -> 120
                    SmoothnessMode.AUTO -> 60
                }
                val liveFps = (fpsTarget - Random.nextInt(0, 2)).coerceAtLeast(58)

                runtimeState.update {
                    it.copy(
                        liveCpuLoadPercent = cpuLoad,
                        liveRamUsedMb = usedRam,
                        liveFps = liveFps
                    )
                }

                // Single-VM VPN keep-alive watchdog: check health every ~20s & auto-failover if dead
                val intervalMs = if (effectiveSmoothness(currentVm) == SmoothnessMode.ECO_LITE) 2500L else 1400L
                val watchdogTicks = if (intervalMs >= 2500L) 8 else 14
                if (tick % watchdogTicks == 0 && !multiSessionFlow.value.isVpnOperationBusy) {
                    launch { checkAndKeepAliveVms(listOf(currentVm.id)) }
                }
                delay(intervalMs)
            }
        }
    }

    fun effectiveSmoothness(device: VirtualDeviceEntity): SmoothnessMode {
        val chosen = SmoothnessMode.fromKey(device.smoothnessModeKey)
        return if (chosen == SmoothnessMode.AUTO) hostInfo.recommendedSmoothness else chosen
    }

    // Virtual OS Navigation & Controls
    fun unlockVirtualDevice() {
        runtimeState.update { it.copy(isLocked = false) }
    }

    fun lockVirtualDevice() {
        runtimeState.update { it.copy(isLocked = true, showQuickSettings = false, showRecentsOverlay = false, showAppDrawer = false) }
    }

    fun toggleQuickSettings(show: Boolean? = null) {
        runtimeState.update { state ->
            state.copy(
                showQuickSettings = show ?: !state.showQuickSettings,
                showAppDrawer = false,
                showRecentsOverlay = false
            )
        }
    }

    fun openFloatingApp(appId: VirtualAppId) {
        runtimeState.update { state ->
            val updatedRecents = (listOf(appId) + state.recentApps.filterNot { it == appId }).take(6)
            state.copy(
                floatingAppId = appId,
                recentApps = updatedRecents,
                showRecentsOverlay = false,
                showAppDrawer = false,
                openAppId = if (state.openAppId == appId) null else state.openAppId
            )
        }
    }

    fun closeFloatingApp() {
        runtimeState.update { it.copy(floatingAppId = null) }
    }

    fun expandFloatingApp() {
        runtimeState.update { state ->
            val target = state.floatingAppId ?: return@update state
            state.copy(openAppId = target, floatingAppId = null)
        }
    }

    fun launchVirtualApp(appId: VirtualAppId) {
        runtimeState.update { state ->
            val updatedRecents = (listOf(appId) + state.recentApps.filterNot { it == appId }).take(6)
            state.copy(
                openAppId = appId,
                openCustomApp = null,
                floatingAppId = if (state.floatingAppId == appId) null else state.floatingAppId,
                recentApps = updatedRecents,
                showAppDrawer = false,
                showRecentsOverlay = false,
                showQuickSettings = false
            )
        }
    }

    fun virtualHome() {
        runtimeState.update {
            it.copy(
                openAppId = null,
                openCustomApp = null,
                showAppDrawer = false,
                showRecentsOverlay = false,
                showQuickSettings = false
            )
        }
    }

    fun virtualBack(): Boolean {
        val state = runtimeState.value
        return when {
            state.showQuickSettings -> {
                runtimeState.update { it.copy(showQuickSettings = false) }
                true
            }
            state.showRecentsOverlay -> {
                runtimeState.update { it.copy(showRecentsOverlay = false) }
                true
            }
            state.showAppDrawer -> {
                runtimeState.update { it.copy(showAppDrawer = false) }
                true
            }
            state.openCustomApp != null -> {
                runtimeState.update { it.copy(openCustomApp = null) }
                true
            }
            state.openAppId == VirtualAppId.FILES && state.currentFilesPath != "/" -> {
                navigateFilesUp()
                true
            }
            state.openAppId != null -> {
                runtimeState.update { it.copy(openAppId = null) }
                true
            }
            else -> false
        }
    }

    fun toggleRecents() {
        runtimeState.update {
            it.copy(
                showRecentsOverlay = !it.showRecentsOverlay,
                showAppDrawer = false,
                showQuickSettings = false
            )
        }
    }

    fun closeRecentApp(appId: VirtualAppId) {
        runtimeState.update { state ->
            val nextOpen = if (state.openAppId == appId) null else state.openAppId
            val nextFloating = if (state.floatingAppId == appId) null else state.floatingAppId
            state.copy(
                openAppId = nextOpen,
                floatingAppId = nextFloating,
                recentApps = state.recentApps.filterNot { it == appId }
            )
        }
    }

    fun clearAllRecentApps() {
        runtimeState.update {
            it.copy(
                openAppId = null,
                openCustomApp = null,
                floatingAppId = null,
                recentApps = emptyList(),
                showRecentsOverlay = false
            )
        }
    }

    fun toggleAppDrawer(show: Boolean) {
        runtimeState.update { it.copy(showAppDrawer = show, showRecentsOverlay = false, showQuickSettings = false) }
    }

    fun toggleDeviceFrame() {
        runtimeState.update { it.copy(deviceFrameMode = !it.deviceFrameMode) }
    }

    fun toggleVirtualWifi() {
        runtimeState.update { it.copy(virtualWifiOn = !it.virtualWifiOn) }
    }

    fun toggleVirtualData() {
        runtimeState.update { it.copy(virtualMobileDataOn = !it.virtualMobileDataOn) }
    }

    fun toggleVirtualBluetooth() {
        runtimeState.update { it.copy(virtualBluetoothOn = !it.virtualBluetoothOn) }
    }

    // Virtual Filesystem
    fun navigateFilesPath(path: String) {
        runtimeState.update { it.copy(currentFilesPath = path) }
    }

    fun navigateFilesUp() {
        val current = runtimeState.value.currentFilesPath
        if (current == "/") return
        val parent = current.substringBeforeLast('/').ifEmpty { "/" }
        runtimeState.update { it.copy(currentFilesPath = parent) }
    }

    fun createVirtualFolder(folderName: String) {
        val vmId = selectedVmIdFlow.value ?: return
        val path = runtimeState.value.currentFilesPath
        viewModelScope.launch {
            val ok = repository.createFolder(vmId, path, folderName)
            if (!ok) showSnackbar("Folder already exists or invalid name")
        }
    }

    fun saveVirtualFile(fileName: String, content: String, existingId: Long? = null, targetPath: String? = null) {
        val vmId = selectedVmIdFlow.value ?: return
        val path = targetPath ?: runtimeState.value.currentFilesPath
        viewModelScope.launch {
            repository.saveTextFile(vmId, path, fileName, content, existingId)
            showSnackbar("Saved $fileName")
        }
    }

    fun deleteVirtualFile(file: VirtualFileEntity) {
        viewModelScope.launch {
            repository.deleteFileOrFolder(file)
            showSnackbar("Deleted ${file.name}")
        }
    }

    fun installAppInVm(appId: VirtualAppId) {
        val vm = uiState.value.activeVm ?: return
        viewModelScope.launch {
            repository.installVirtualApp(vm, appId)
            showSnackbar("Installed ${VirtualAppCatalog.specFor(appId).name}")
        }
    }

    fun uninstallAppInVm(appId: VirtualAppId) {
        val vm = uiState.value.activeVm ?: return
        viewModelScope.launch {
            repository.uninstallVirtualApp(vm, appId)
            closeRecentApp(appId)
            showSnackbar("Uninstalled ${VirtualAppCatalog.specFor(appId).name}")
        }
    }

    fun launchCustomApp(app: VirtualInstalledAppEntity) {
        runtimeState.update {
            it.copy(
                openAppId = null,
                openCustomApp = app,
                floatingAppId = null,
                showAppDrawer = false,
                showRecentsOverlay = false,
                showQuickSettings = false
            )
        }
    }

    fun openUrlInVmBrowser(url: String) {
        val resolved = VirtualAppCatalog.normalizeLaunchUrl(url)
        val tabId = "tab_${tabCounter.getAndIncrement()}"
        val title = resolved.removePrefix("https://").removePrefix("http://").substringBefore('/').take(18).ifBlank { "Web" }
        runtimeState.update { state ->
            val updatedRecents = (listOf(VirtualAppId.BROWSER_CHROME) + state.recentApps.filterNot { it == VirtualAppId.BROWSER_CHROME }).take(6)
            state.copy(
                openAppId = VirtualAppId.BROWSER_CHROME,
                openCustomApp = null,
                recentApps = updatedRecents,
                browserUrl = resolved,
                browserTabs = (state.browserTabs + BrowserTabState(tabId = tabId, title = title, url = resolved)).takeLast(6),
                activeTabId = tabId,
                showAppDrawer = false,
                showRecentsOverlay = false,
                showQuickSettings = false
            )
        }
    }

    fun installCustomAppInVm(
        appName: String,
        packageName: String,
        launchUrl: String,
        category: String,
        versionName: String,
        storageMb: Int,
        ramMb: Int,
        accentHex: String
    ) {
        val vm = uiState.value.activeVm ?: return
        viewModelScope.launch {
            repository.installCustomApp(
                vmId = vm.id,
                appName = appName,
                packageName = packageName,
                launchUrl = launchUrl,
                category = category,
                versionName = versionName,
                storageMb = storageMb,
                ramMb = ramMb,
                accentHex = accentHex
            )
            showSnackbar("Installed $appName inside ${vm.name}")
        }
    }

    fun uninstallCustomAppInVm(app: VirtualInstalledAppEntity) {
        viewModelScope.launch {
            repository.uninstallCustomApp(app.id)
            runtimeState.update {
                if (it.openCustomApp?.id == app.id) it.copy(openCustomApp = null) else it
            }
            showSnackbar("Uninstalled ${app.appName}")
        }
    }

    // Virtual Terminal Shell (`vsh`)
    fun executeTerminalCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return

        val vm = uiState.value.activeVm ?: return
        val files = uiState.value.activeVmFiles
        val storage = uiState.value.storageBreakdown
        val runtime = runtimeState.value
        val promptPrefix = if (runtime.isSuperuserShell) "${vm.deviceModel.lowercase().replace(" ", "")}:/#" else "${vm.deviceModel.lowercase().replace(" ", "")}:/$"

        if (cmd == "clear") {
            runtimeState.update { it.copy(terminalLines = emptyList()) }
            return
        }

        val outputLines = mutableListOf<TerminalLine>()
        outputLines += TerminalLine("$promptPrefix $cmd", isCommand = true)

        val parts = cmd.split(Regex("\\s+"))
        val verb = parts.firstOrNull()?.lowercase() ?: ""
        val arg1 = parts.getOrNull(1)
        val arg2 = parts.getOrNull(2)

        when (verb) {
            "help" -> {
                outputLines += TerminalLine("Available vsh commands:", isAccent = true)
                outputLines += TerminalLine("  neofetch         Show virtual OS & hardware summary")
                outputLines += TerminalLine("  df -h            Show virtual storage partitions")
                outputLines += TerminalLine("  free -m          Show allocated virtual RAM usage")
                outputLines += TerminalLine("  ls [path]        List virtual directory contents")
                outputLines += TerminalLine("  cd <path>        Change virtual working directory")
                outputLines += TerminalLine("  pwd              Print working directory")
                outputLines += TerminalLine("  mkdir <name>     Create folder in current path")
                outputLines += TerminalLine("  touch <file>     Create empty file in current path")
                outputLines += TerminalLine("  cat <file>       Read file content")
                outputLines += TerminalLine("  getprop          Inspect virtual Android properties")
                outputLines += TerminalLine("  setprop <k> <v>  Customize DPI, model, or root flag")
                outputLines += TerminalLine("  date             Show virtual country date & timezone")
                outputLines += TerminalLine("  location         Show virtual country GPS coordinates")
                outputLines += TerminalLine("  vpn / ip         Inspect per-VM VPN tunnel & exit IP")
                outputLines += TerminalLine("  gms              Show Google Play Services & Store info")
                outputLines += TerminalLine("  pm list          List installed virtual packages")
                outputLines += TerminalLine("  su               Toggle virtual root shell")
                outputLines += TerminalLine("  clear            Clear terminal screen")
            }
            "uname" -> {
                val ver = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
                outputLines += TerminalLine("Linux droidspace-vm 6.6.30-android${ver.apiLevel}-gki #1 SMP PREEMPT ${vm.cpuCores}x ${hostInfo.primaryAbi}")
            }
            "whoami", "id" -> {
                if (runtime.isSuperuserShell) {
                    outputLines += TerminalLine("uid=0(root) gid=0(root) groups=0(root) context=u:r:su:s0", isAccent = true)
                } else {
                    outputLines += TerminalLine("uid=10148(u0_a148) gid=10148(u0_a148) context=u:r:untrusted_app:s0")
                }
            }
            "pwd" -> {
                outputLines += TerminalLine(runtime.terminalWorkingDir)
            }
            "su" -> {
                if (!vm.virtualRootEnabled) {
                    outputLines += TerminalLine("su: permission denied (enable Virtual Root in Settings)", isError = true)
                } else {
                    val nextRoot = !runtime.isSuperuserShell
                    runtimeState.update { it.copy(isSuperuserShell = nextRoot) }
                    outputLines += TerminalLine(
                        if (nextRoot) "Switched to root shell (#)" else "Exited root shell ($)",
                        isAccent = true
                    )
                }
            }
            "df" -> {
                val usedGb = (storage?.totalUsedMb ?: 2500f) / 1024f
                val totalGb = vm.storageQuotaGb.toFloat()
                val pct = ((usedGb / totalGb) * 100f).roundToInt()
                outputLines += TerminalLine("Filesystem         Size   Used  Avail Use% Mounted on", isAccent = true)
                outputLines += TerminalLine(
                    String.format(
                        "/dev/block/vda1   %4dG  %4.1fG  %4.1fG %3d%% /data",
                        vm.storageQuotaGb, usedGb, (totalGb - usedGb).coerceAtLeast(0f), pct
                    )
                )
                outputLines += TerminalLine(
                    String.format(
                        "/dev/block/sys    %4dM  %4.0fM  %4.0fM  78%% /system",
                        vm.systemPartitionMb, storage?.systemMb ?: 2100f,
                        (vm.systemPartitionMb - (storage?.systemMb ?: 2100f)).coerceAtLeast(0f)
                    )
                )
            }
            "free" -> {
                val totalMb = vm.ramGb * 1024
                val used = runtime.liveRamUsedMb
                val free = (totalMb - used).coerceAtLeast(0)
                outputLines += TerminalLine("              total     used     free   zram", isAccent = true)
                outputLines += TerminalLine(
                    String.format("Mem:         %6d   %6d   %6d   %s", totalMb, used, free, if (vm.zramEnabled) "2048M" else "0M")
                )
            }
            "ls" -> {
                val target = resolvePath(runtime.terminalWorkingDir, arg1)
                val entries = files.filter { it.parentPath == target }
                if (entries.isEmpty()) {
                    outputLines += TerminalLine("(empty directory)")
                } else {
                    entries.forEach { entry ->
                        val tag = if (entry.isDirectory) "d" else "-"
                        val sizeStr = if (entry.isDirectory) "<DIR>" else "${entry.sizeBytes}B"
                        outputLines += TerminalLine("$tag  ${sizeStr.padEnd(10)} ${entry.name}", isAccent = entry.isDirectory)
                    }
                }
            }
            "cd" -> {
                val target = if (arg1 == null || arg1 == "~") "/sdcard" else resolvePath(runtime.terminalWorkingDir, arg1)
                val valid = target == "/" || files.any {
                    val full = if (it.parentPath == "/") "/${it.name}" else "${it.parentPath}/${it.name}"
                    it.isDirectory && full == target
                }
                if (valid) {
                    runtimeState.update { it.copy(terminalWorkingDir = target) }
                    outputLines += TerminalLine("-> $target")
                } else {
                    outputLines += TerminalLine("cd: $target: No such directory", isError = true)
                }
            }
            "mkdir" -> {
                if (arg1.isNullOrBlank()) {
                    outputLines += TerminalLine("usage: mkdir <folder_name>", isError = true)
                } else {
                    viewModelScope.launch { repository.createFolder(vm.id, runtime.terminalWorkingDir, arg1) }
                    outputLines += TerminalLine("Created directory '$arg1'")
                }
            }
            "touch" -> {
                if (arg1.isNullOrBlank()) {
                    outputLines += TerminalLine("usage: touch <filename>", isError = true)
                } else {
                    viewModelScope.launch { repository.saveTextFile(vm.id, runtime.terminalWorkingDir, arg1, "") }
                    outputLines += TerminalLine("Created file '$arg1'")
                }
            }
            "cat" -> {
                if (arg1.isNullOrBlank()) {
                    outputLines += TerminalLine("usage: cat <filename>", isError = true)
                } else {
                    val match = files.find { it.parentPath == runtime.terminalWorkingDir && it.name == arg1 && !it.isDirectory }
                    if (match == null) {
                        outputLines += TerminalLine("cat: $arg1: No such file", isError = true)
                    } else {
                        match.content.lines().forEach { line -> outputLines += TerminalLine(line) }
                    }
                }
            }
            "getprop" -> {
                val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
                outputLines += TerminalLine("[ro.product.model]: [${vm.deviceModel}]")
                outputLines += TerminalLine("[ro.product.manufacturer]: [${vm.manufacturer}]")
                outputLines += TerminalLine("[ro.build.version.sdk]: [${vm.androidVersionApi}]")
                outputLines += TerminalLine("[ro.sf.lcd_density]: [${vm.dpiScale}]")
                outputLines += TerminalLine("[persist.sys.timezone]: [${geo.timeZoneId}]")
                outputLines += TerminalLine("[persist.sys.country]: [${geo.country.code}]")
                outputLines += TerminalLine("[persist.sys.locale]: [${geo.jsLocaleTag}]")
                outputLines += TerminalLine("[persist.sys.city]: [${geo.city}]")
                outputLines += TerminalLine("[persist.droidspace.vpn_ip]: [${if (vm.hasActiveVpnRoute) vm.vpnExitIp.ifBlank { vm.vpnHost } else "direct"}]")
                outputLines += TerminalLine("[ro.com.google.gmsversion]: [${vm.gmsVersionName}]")
                outputLines += TerminalLine("[persist.gms.enabled]: [${vm.gmsEnabled}]")
                outputLines += TerminalLine("[persist.gms.gsf_id]: [${vm.gsfId}]")
                outputLines += TerminalLine("[persist.vending.version]: [${vm.playStoreVersion}]")
                outputLines += TerminalLine("[persist.droidspace.storage_gb]: [${vm.storageQuotaGb}]")
                outputLines += TerminalLine("[persist.droidspace.ram_gb]: [${vm.ramGb}]")
                outputLines += TerminalLine("[persist.droidspace.root]: [${vm.virtualRootEnabled}]")
            }
            "gms", "play" -> {
                val preset = GmsVersionPreset.fromVersionName(vm.gmsVersionName)
                outputLines += TerminalLine("Google Play Services (GMS Core): ${if (vm.gmsEnabled) "ENABLED" else "DISABLED"}", isAccent = true)
                outputLines += TerminalLine("  Version     : ${vm.gmsVersionName} (${vm.gmsVersionCode}) · ${preset.releaseYear}")
                outputLines += TerminalLine("  Play Store  : v${vm.playStoreVersion} (com.android.vending)")
                outputLines += TerminalLine("  GSF ID      : ${vm.gsfId}")
                outputLines += TerminalLine("  User Apps   : ${uiState.value.activeVmCustomApps.size} installed")
            }
            "date" -> {
                val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
                val fmt = java.text.SimpleDateFormat("EEE MMM dd HH:mm:ss zzz yyyy", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone(geo.timeZoneId)
                }
                outputLines += TerminalLine("${fmt.format(java.util.Date())} (${geo.timeZoneId} · ${geo.gmtLabel})", isAccent = true)
            }
            "location", "geo" -> {
                val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
                outputLines += TerminalLine("Country : ${geo.country.displayName} (${geo.country.code})", isAccent = true)
                outputLines += TerminalLine("City    : ${geo.city}, TZ ${geo.timeZoneId} (${geo.gmtLabel})")
                outputLines += TerminalLine("GPS Pin : ${geo.latitude}, ${geo.longitude}")
            }
            "vpn", "ip", "ifconfig" -> {
                if (vm.hasActiveVpnRoute) {
                    outputLines += TerminalLine("tun_vm${vm.id}: UP RUNNING (${vm.vpnProtocol})", isAccent = true)
                    outputLines += TerminalLine("  Gateway : ${vm.vpnHost}:${vm.vpnPort}")
                    outputLines += TerminalLine("  Exit IP : ${vm.vpnExitIp.ifBlank { "Unverified (tap Test IP)" }} (${vm.vpnExitCountry.ifBlank { vm.personaCountry }})")
                    if (vm.vpnLatencyMs > 0) outputLines += TerminalLine("  Latency : ${vm.vpnLatencyMs} ms")
                } else {
                    outputLines += TerminalLine("wlan0: DIRECT HOST ROUTE (${vm.vpnStatusLabel})")
                    if (vm.vpnExitIp.isNotBlank()) outputLines += TerminalLine("  Last IP : ${vm.vpnExitIp}")
                }
            }
            "setprop" -> {
                if (arg1 == null || arg2 == null) {
                    outputLines += TerminalLine("usage: setprop <ro.sf.lcd_density|ro.product.model> <value>", isError = true)
                } else {
                    when (arg1) {
                        "ro.sf.lcd_density" -> {
                            val dpi = arg2.toIntOrNull()?.coerceIn(240, 560)
                            if (dpi != null) {
                                updateVm(vm.copy(dpiScale = dpi))
                                outputLines += TerminalLine("Updated virtual DPI to $dpi", isAccent = true)
                            } else {
                                outputLines += TerminalLine("Invalid DPI value (240..560)", isError = true)
                            }
                        }
                        "ro.product.model" -> {
                            updateVm(vm.copy(deviceModel = parts.drop(2).joinToString(" ")))
                            outputLines += TerminalLine("Updated virtual device model", isAccent = true)
                        }
                        else -> outputLines += TerminalLine("Property '$arg1' is read-only or unknown", isError = true)
                    }
                }
            }
            "pm" -> {
                vm.installedPackages.forEach { pkg ->
                    outputLines += TerminalLine("package:$pkg")
                }
                uiState.value.activeVmCustomApps.forEach { app ->
                    outputLines += TerminalLine("package:${app.packageName} (${app.appName})", isAccent = true)
                }
            }
            "uptime" -> {
                val secs = (System.currentTimeMillis() - sessionStartTime) / 1000L
                outputLines += TerminalLine("up ${secs / 60}m ${secs % 60}s, load avg: 0.${runtime.liveCpuLoadPercent}, 0.14, 0.08")
            }
            "neofetch" -> {
                val ver = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
                val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
                val ipSummary = if (vm.hasActiveVpnRoute) "${vm.vpnProtocol} ${vm.vpnExitIp.ifBlank { vm.vpnHost }}" else "Direct Host"
                val gmsLabel = if (vm.gmsEnabled) "GMS ${vm.gmsVersionName}" else "GMS Off"
                outputLines += TerminalLine("   .--.      ${vm.name}@droidspace", isAccent = true)
                outputLines += TerminalLine("  |o_o |     OS: ${ver.label} (API ${ver.apiLevel}) · $gmsLabel")
                outputLines += TerminalLine("  |:_/ |     Device: ${vm.manufacturer} ${vm.deviceModel}")
                outputLines += TerminalLine(" //   \\ \\    Storage: ${vm.storageQuotaGb} GB Virtual Block")
                outputLines += TerminalLine("(|     | )   Memory: ${runtime.liveRamUsedMb}MB / ${vm.ramGb * 1024}MB")
                outputLines += TerminalLine("/'\\_   _/`\\  VPN: $ipSummary")
                outputLines += TerminalLine("\\___)=(___/  DPI: ${vm.dpiScale} · TZ: ${geo.timeZoneId} (${geo.country.code})")
            }
            else -> {
                outputLines += TerminalLine("vsh: $verb: command not found (try 'help')", isError = true)
            }
        }

        runtimeState.update { state ->
            state.copy(terminalLines = (state.terminalLines + outputLines).takeLast(160))
        }
    }

    private fun resolvePath(cwd: String, target: String?): String {
        if (target.isNullOrBlank() || target == ".") return cwd
        if (target == "..") return cwd.substringBeforeLast('/').ifEmpty { "/" }
        return if (target.startsWith("/")) {
            target.trimEnd('/').ifEmpty { "/" }
        } else {
            val base = if (cwd == "/") "" else cwd
            "$base/$target".trimEnd('/').ifEmpty { "/" }
        }
    }

    fun showSnackbar(message: String) {
        runtimeState.update { it.copy(snackbarMessage = message) }
    }

    fun clearSnackbar() {
        runtimeState.update { it.copy(snackbarMessage = null) }
    }

    // =====================================================================
    // Multi-Device Simultaneous Execution & Master Synchronizer
    // =====================================================================

    fun quickLaunchMultiSync(desiredCount: Int = 4, preferredCountry: IdentityCountry? = null) {
        val targetCount = desiredCount.coerceIn(1, 24)
        viewModelScope.launch {
            var count = dao.getDeviceCount()
            while (count < targetCount) {
                repository.createRandomVm(preferredCountry = preferredCountry)
                count++
            }
            val finalIds = dao.getAllDeviceIds().take(targetCount)
            if (preferredCountry != null && finalIds.isNotEmpty()) {
                finalIds.forEachIndexed { idx, id ->
                    val existing = dao.getDeviceById(id) ?: return@forEachIndexed
                    val currentCountry = IdentityCountry.fromNameOrCode(existing.personaCountry)
                    val exitIso = VmProxyHealthService.normalizeCountryIso(existing.vpnExitCountry)
                    val hasCountryMismatch = existing.hasActiveVpnRoute &&
                        exitIso.isNotBlank() &&
                        exitIso != preferredCountry.isoAlpha2
                    if (currentCountry != preferredCountry || hasCountryMismatch) {
                        val fresh = if (currentCountry != preferredCountry) {
                            VirtualIdentityCatalog.generateUniquePersona(seedOffset = idx * 13, country = preferredCountry)
                        } else null
                        repository.updateVm(
                            existing.copy(
                                personaFirstName = fresh?.firstName ?: existing.personaFirstName,
                                personaLastName = fresh?.lastName ?: existing.personaLastName,
                                personaUsername = fresh?.username ?: existing.personaUsername,
                                personaEmail = fresh?.email ?: existing.personaEmail,
                                personaPhone = fresh?.phone ?: existing.personaPhone,
                                personaAddress = fresh?.streetAddress ?: existing.personaAddress,
                                personaCity = fresh?.city ?: existing.personaCity,
                                personaState = fresh?.state ?: existing.personaState,
                                personaPinCode = fresh?.pinCode ?: existing.personaPinCode,
                                personaCountry = fresh?.country ?: existing.personaCountry,
                                personaDob = fresh?.dob ?: existing.personaDob,
                                personaGender = fresh?.gender ?: existing.personaGender,
                                personaPassword = fresh?.defaultPassword ?: existing.personaPassword,
                                vpnEnabled = if (hasCountryMismatch) false else existing.vpnEnabled,
                                vpnExitIp = if (hasCountryMismatch) "" else existing.vpnExitIp,
                                vpnExitCountry = if (hasCountryMismatch) "" else existing.vpnExitCountry,
                                vpnStatusLabel = if (hasCountryMismatch) "Refreshing ${preferredCountry.code}" else existing.vpnStatusLabel
                            )
                        )
                    }
                }
            }
            if (finalIds.isNotEmpty()) {
                bootMultiVms(finalIds)
            }
        }
    }

    fun spawnAndAddRandomVmToMultiSession() {
        viewModelScope.launch {
            val ms = multiSessionFlow.value
            if (ms.runningVmIds.size >= 24) {
                showSnackbar("Maximum 24 concurrent virtual devices reached")
                return@launch
            }
            val newVm = repository.createRandomVm()
            addVmToMultiSession(newVm.id)
        }
    }

    fun bootMultiVms(vmIds: List<Long>) {
        val uniqueIds = vmIds.distinct().take(24)
        if (uniqueIds.isEmpty()) return

        bootJob?.cancel()
        telemetryJob?.cancel()
        multiTelemetryJob?.cancel()
        clearAllVmActionQueues()

        viewModelScope.launch {
            val devices = uniqueIds.mapNotNull { dao.getDeviceById(it) }
            if (devices.isEmpty()) return@launch

            val runtimes = devices.associate { dev ->
                repository.markVmBooted(dev)
                dev.id to RuntimeOsState(
                    route = AppScreenRoute.MultiVmSession(uniqueIds),
                    selectedVmId = dev.id,
                    bootPhase = BootPhase.BOOTING,
                    bootProgress = 0.35f,
                    bootStatusText = "Booting ${dev.manufacturer} ${dev.deviceModel}...",
                    isLocked = false,
                    deviceFrameMode = true,
                    workerStatus = WorkerStatus.WORKING,
                    workerActivity = "Booting ${dev.osSkinName}..."
                )
            }

            val firstId = devices.first().id
            val preservedDelay = multiSessionFlow.value.syncDelayPreset
            multiSessionFlow.value = MultiSessionState(
                runningVmIds = devices.map { it.id },
                runtimes = runtimes,
                syncAllEnabled = true,
                syncDelayPreset = preservedDelay,
                focusedVmId = firstId,
                masterVmId = firstId
            )

            runtimeState.update {
                it.copy(route = AppScreenRoute.MultiVmSession(devices.map { d -> d.id }))
            }

            delay(320L)
            multiSessionFlow.update { ms ->
                ms.copy(
                    runtimes = ms.runtimes.mapValues { (_, rt) ->
                        rt.copy(
                            bootPhase = BootPhase.RUNNING,
                            bootProgress = 1f,
                            bootStatusText = "Synced & Ready",
                            workerStatus = WorkerStatus.WORKING,
                            workerActivity = "Home Ready · Synced"
                        )
                    }
                )
            }
            startMultiTelemetryLoop()
            val strictLock = SystemVpnStateHolder.state.value.strictCountryLock
            val needsUniqueVpn = devices.any { dev ->
                val desiredIso = IdentityCountry.fromNameOrCode(dev.personaCountry).isoAlpha2
                val exitIso = VmProxyHealthService.normalizeCountryIso(dev.vpnExitCountry)
                !dev.hasActiveVpnRoute || dev.vpnExitIp.isBlank() ||
                    (strictLock && exitIso.isNotBlank() && exitIso != desiredIso)
            } || devices.map { it.vpnExitIp }.distinct().size < devices.size
            if (needsUniqueVpn) {
                launchUniqueVpnAssignment(
                    targetIds = devices.map { it.id },
                    preferredCountryOverride = null,
                    syncCountryToVpn = false,
                    strictCountryLock = strictLock
                )
            }
        }
    }

    fun addVmToMultiSession(vmId: Long) {
        viewModelScope.launch {
            val ms = multiSessionFlow.value
            if (vmId in ms.runningVmIds || ms.runningVmIds.size >= 24) return@launch
            val dev = dao.getDeviceById(vmId) ?: return@launch
            repository.markVmBooted(dev)
            val templateRt = ms.runtimes[ms.focusedVmId ?: ms.masterVmId ?: ms.runningVmIds.firstOrNull()]
            val newIds = ms.runningVmIds + vmId
            val newRt = RuntimeOsState(
                route = AppScreenRoute.MultiVmSession(newIds),
                selectedVmId = vmId,
                bootPhase = BootPhase.RUNNING,
                bootProgress = 1f,
                bootStatusText = "Synced & Ready",
                openAppId = if (ms.syncAllEnabled) templateRt?.openAppId else null,
                recentApps = if (ms.syncAllEnabled) templateRt?.recentApps.orEmpty() else emptyList(),
                browserUrl = if (ms.syncAllEnabled) (templateRt?.browserUrl ?: "https://mydevice.io") else "https://mydevice.io",
                browserTabs = if (ms.syncAllEnabled && templateRt != null && templateRt.browserTabs.isNotEmpty()) {
                    templateRt.browserTabs
                } else {
                    listOf(BrowserTabState())
                },
                activeTabId = if (ms.syncAllEnabled && templateRt != null) templateRt.activeTabId else "tab_1",
                browserDesktopMode = if (ms.syncAllEnabled && templateRt != null) templateRt.browserDesktopMode else false,
                isLocked = false,
                workerStatus = WorkerStatus.WORKING,
                workerActivity = if (ms.syncAllEnabled && templateRt != null) templateRt.workerActivity else "Home Ready"
            )
            multiSessionFlow.update {
                it.copy(
                    runningVmIds = newIds,
                    runtimes = it.runtimes + (vmId to newRt),
                    focusedVmId = it.focusedVmId ?: vmId
                )
            }
            runtimeState.update { it.copy(route = AppScreenRoute.MultiVmSession(newIds)) }
            val desiredCountry = IdentityCountry.fromNameOrCode(dev.personaCountry)
            val exitIso = VmProxyHealthService.normalizeCountryIso(dev.vpnExitCountry)
            val strictLock = SystemVpnStateHolder.state.value.strictCountryLock
            val otherIps = uiState.value.devices
                .filter { it.id != vmId && it.id in ms.runningVmIds && it.vpnExitIp.isNotBlank() }
                .map { it.vpnExitIp }
                .toSet()
            val needsVpn = !dev.hasActiveVpnRoute ||
                dev.vpnExitIp.isBlank() ||
                dev.vpnExitIp in otherIps ||
                (strictLock && exitIso.isNotBlank() && exitIso != desiredCountry.isoAlpha2)
            if (needsVpn) {
                BackgroundProxyPingPool.warmCountryUrgent(desiredCountry.isoAlpha2)
                launchUniqueVpnAssignment(
                    targetIds = listOf(vmId),
                    preferredCountryOverride = desiredCountry,
                    syncCountryToVpn = false,
                    strictCountryLock = strictLock
                )
            }
            showSnackbar("Added ${dev.name} (${newIds.size} Live)")
        }
    }

    fun removeVmFromMultiSession(vmId: Long) {
        removeVmActionQueue(vmId)
        val ms = multiSessionFlow.value
        val remaining = ms.runningVmIds.filterNot { it == vmId }
        if (remaining.isEmpty()) {
            backToHypervisor()
            return
        }
        multiSessionFlow.update {
            it.copy(
                runningVmIds = remaining,
                runtimes = it.runtimes - vmId,
                focusedVmId = if (it.focusedVmId == vmId) remaining.first() else it.focusedVmId,
                masterVmId = if (it.masterVmId == vmId) remaining.first() else it.masterVmId
            )
        }
        runtimeState.update { it.copy(route = AppScreenRoute.MultiVmSession(remaining)) }
    }

    fun togglePauseMultiVm(vmId: Long) {
        multiSessionFlow.update { ms ->
            val rt = ms.runtimes[vmId] ?: return@update ms
            val next = if (rt.workerStatus == WorkerStatus.PAUSED) {
                rt.copy(workerStatus = WorkerStatus.WORKING, workerActivity = "Resumed · Active", workerError = null)
            } else {
                rt.copy(workerStatus = WorkerStatus.PAUSED, workerActivity = "Paused (Stopped)")
            }
            ms.copy(runtimes = ms.runtimes + (vmId to next))
        }
    }

    fun retryErroredVms() {
        val msBefore = multiSessionFlow.value
        val erroredIds = msBefore.runningVmIds.filter { msBefore.runtimes[it]?.workerStatus == WorkerStatus.ERROR }
        multiSessionFlow.update { ms ->
            val updated = ms.runtimes.mapValues { (_, rt) ->
                if (rt.workerStatus == WorkerStatus.ERROR) {
                    rt.copy(workerStatus = WorkerStatus.WORKING, workerError = null, workerActivity = "Retrying task...")
                } else rt
            }
            ms.copy(runtimes = updated)
        }
        val targets = erroredIds.ifEmpty {
            msBefore.runningVmIds.filter { msBefore.runtimes[it]?.workerStatus != WorkerStatus.PAUSED }
        }
        val frontId = msBefore.focusedVmId?.takeIf { it in targets }
        enqueueSyncedTargets(
            command = MultiSyncCommand.BrowserReload(sourceVmId = -1L),
            targets = targets,
            immediateVmId = frontId,
            pendingLabelForVm = { "Retry page" },
            doneLabelForVm = { "Retrying page..." }
        )
        showSnackbar("Retried ${targets.size} virtual device(s)")
    }

    fun reportVmBrowserLoaded(
        vmId: Long,
        url: String,
        tabId: String? = null,
        pageTitle: String? = null
    ) {
        val cleanLabel = url.removePrefix("https://").removePrefix("http://").take(26)
        val tabLabel = pageTitle?.takeIf { it.isNotBlank() }?.take(18)
            ?: url.removePrefix("https://").removePrefix("http://").substringBefore('/').take(18).ifBlank { "Tab" }
        multiSessionFlow.update { ms ->
            val rt = ms.runtimes[vmId] ?: return@update ms
            val targetTabId = tabId ?: rt.activeTabId
            val existingTab = rt.browserTabs.find { it.tabId == targetTabId }
            val nextActivity = "Web ok · $cleanLabel"
            if (existingTab?.url == url && existingTab.title == tabLabel &&
                rt.workerError == null && rt.workerActivity == nextActivity
            ) {
                return@update ms
            }
            val updatedTabs = rt.browserTabs.map { t ->
                if (t.tabId == targetTabId) t.copy(url = url, title = tabLabel) else t
            }
            val nextRt = rt.copy(
                browserUrl = if (targetTabId == rt.activeTabId) url else rt.browserUrl,
                browserTabs = updatedTabs,
                workerStatus = if (rt.workerStatus == WorkerStatus.PAUSED) WorkerStatus.PAUSED else WorkerStatus.WORKING,
                workerError = null,
                workerActivity = nextActivity
            )
            ms.copy(runtimes = ms.runtimes + (vmId to nextRt))
        }
    }

    fun reportSingleVmBrowserLoaded(
        url: String,
        tabId: String? = null,
        pageTitle: String? = null
    ) {
        val tabLabel = pageTitle?.takeIf { it.isNotBlank() }?.take(18)
            ?: url.removePrefix("https://").removePrefix("http://").substringBefore('/').take(18).ifBlank { "Tab" }
        runtimeState.update { rt ->
            val targetTabId = tabId ?: rt.activeTabId
            val existingTab = rt.browserTabs.find { it.tabId == targetTabId }
            if (existingTab?.url == url && existingTab.title == tabLabel) return@update rt
            val updatedTabs = rt.browserTabs.map { t ->
                if (t.tabId == targetTabId) t.copy(url = url, title = tabLabel) else t
            }
            rt.copy(
                browserUrl = if (targetTabId == rt.activeTabId) url else rt.browserUrl,
                browserTabs = updatedTabs
            )
        }
    }

    fun reportVmBrowserError(vmId: Long, error: String?) {
        multiSessionFlow.update { ms ->
            val rt = ms.runtimes[vmId] ?: return@update ms
            if (error == null) {
                val nextStatus = if (rt.workerStatus == WorkerStatus.ERROR) WorkerStatus.WORKING else rt.workerStatus
                ms.copy(runtimes = ms.runtimes + (vmId to rt.copy(workerStatus = nextStatus, workerError = null)))
            } else {
                ms.copy(
                    runtimes = ms.runtimes + (vmId to rt.copy(
                        workerStatus = WorkerStatus.ERROR,
                        workerError = error,
                        workerActivity = error
                    ))
                )
            }
        }
        if (error != null) {
            val looksLikeProxyDrop = error.contains("Unreachable", ignoreCase = true) ||
                error.contains("502", ignoreCase = true) ||
                error.contains("Proxy", ignoreCase = true) ||
                error.contains("SOCKS", ignoreCase = true) ||
                error.contains("timeout", ignoreCase = true) ||
                error.contains("Failed to connect", ignoreCase = true) ||
                error.contains("Certificate", ignoreCase = true) ||
                error.contains("SSL", ignoreCase = true) ||
                error.contains("blocklisted", ignoreCase = true) ||
                error.contains("Handshake", ignoreCase = true) ||
                error.contains("reset", ignoreCase = true) ||
                error.contains("refused", ignoreCase = true) ||
                error.contains("EOF", ignoreCase = true) ||
                error.contains("Tunnel", ignoreCase = true)
            if (looksLikeProxyDrop) {
                val isHardDrop = !error.contains("timeout", ignoreCase = true) ||
                    error.contains("Failed to connect", ignoreCase = true) ||
                    error.contains("refused", ignoreCase = true) ||
                    error.contains("blocklisted", ignoreCase = true) ||
                    error.contains("Certificate", ignoreCase = true)
                autoFailoverDeadVmProxy(vmId, hardDrop = isHardDrop)
            }
        }
    }

    fun reportSingleVmBrowserError(vmId: Long, error: String?) {
        if (error == null) return
        val looksLikeProxyDrop = error.contains("Unreachable", ignoreCase = true) ||
            error.contains("502", ignoreCase = true) ||
            error.contains("Proxy", ignoreCase = true) ||
            error.contains("SOCKS", ignoreCase = true) ||
            error.contains("timeout", ignoreCase = true) ||
            error.contains("Failed to connect", ignoreCase = true) ||
            error.contains("Certificate", ignoreCase = true) ||
            error.contains("SSL", ignoreCase = true) ||
            error.contains("blocklisted", ignoreCase = true) ||
            error.contains("Handshake", ignoreCase = true) ||
            error.contains("reset", ignoreCase = true) ||
            error.contains("refused", ignoreCase = true) ||
            error.contains("EOF", ignoreCase = true) ||
            error.contains("Tunnel", ignoreCase = true)
        if (looksLikeProxyDrop) {
            val isHardDrop = !error.contains("timeout", ignoreCase = true) ||
                error.contains("Failed to connect", ignoreCase = true) ||
                error.contains("refused", ignoreCase = true) ||
                error.contains("blocklisted", ignoreCase = true) ||
                error.contains("Certificate", ignoreCase = true)
            autoFailoverDeadVmProxy(vmId, hardDrop = isHardDrop)
        }
    }

    fun reportSingleVmBrowserError(vmId: Long, error: String?) {
        if (error == null) return
        val looksLikeProxyDrop = error.contains("Unreachable", ignoreCase = true) ||
            error.contains("502", ignoreCase = true) ||
            error.contains("Proxy", ignoreCase = true) ||
            error.contains("SOCKS", ignoreCase = true) ||
            error.contains("timeout", ignoreCase = true) ||
            error.contains("Failed to connect", ignoreCase = true) ||
            error.contains("Certificate", ignoreCase = true) ||
            error.contains("SSL", ignoreCase = true) ||
            error.contains("blocklisted", ignoreCase = true) ||
            error.contains("Handshake", ignoreCase = true) ||
            error.contains("reset", ignoreCase = true) ||
            error.contains("refused", ignoreCase = true) ||
            error.contains("EOF", ignoreCase = true) ||
            error.contains("Tunnel", ignoreCase = true)
        if (looksLikeProxyDrop) {
            val isHardDrop = !error.contains("timeout", ignoreCase = true) ||
                error.contains("Failed to connect", ignoreCase = true) ||
                error.contains("refused", ignoreCase = true) ||
                error.contains("blocklisted", ignoreCase = true) ||
                error.contains("Certificate", ignoreCase = true)
            autoFailoverDeadVmProxy(vmId, hardDrop = isHardDrop)
        }
    }

    private fun handleInlineFailoverSwitched(event: LiveFailoverEvent) {
        viewModelScope.launch {
            val vmId = event.vmId
            val replacement = event.replacement
            val vm = uiState.value.devices.find { it.id == vmId } ?: dao.getDeviceById(vmId) ?: return@launch
            if (!vm.hasActiveVpnRoute) return@launch
            // Never change personaCountry, persona fields, or focusedVmId during seamless failover!
            val nextIso = VmProxyHealthService.normalizeCountryIso(replacement.countryCode).ifBlank { event.desiredIso }
            val nextIp = replacement.exitIp
            val speedSuffix = if (replacement.throughputMbps >= 0.1) " · ${"%.1f".format(replacement.throughputMbps)}Mb" else ""
            val label = "${replacement.endpoint.protocol.key} · $nextIp (${replacement.latencyMs}ms$speedSuffix)"
            consecutiveProbeFailures[vmId] = 0
            failoverBackoffMs.remove(vmId)
            liveProxyMetrics[vmId] = Triple(replacement.latencyMs, replacement.throughputMbps, replacement.stabilityScore)
            repository.updateVm(
                vm.copy(
                    vpnEnabled = true,
                    vpnProtocol = replacement.endpoint.protocol.key,
                    vpnHost = replacement.endpoint.host,
                    vpnPort = replacement.endpoint.port,
                    vpnUsername = replacement.endpoint.username,
                    vpnPassword = replacement.endpoint.password,
                    vpnExitIp = nextIp,
                    vpnExitCountry = nextIso,
                    vpnLatencyMs = replacement.latencyMs,
                    vpnStatusLabel = label
                )
            )
            multiSessionFlow.update { ms ->
                val curRt = ms.runtimes[vmId] ?: return@update ms
                ms.copy(
                    runtimes = ms.runtimes + (vmId to curRt.copy(
                        workerStatus = if (curRt.workerStatus == WorkerStatus.PAUSED) WorkerStatus.PAUSED else WorkerStatus.WORKING,
                        workerError = null,
                        workerActivity = "Switched $nextIso (${replacement.latencyMs}ms$speedSuffix)"
                    ))
                )
            }
        }
    }

    private fun autoFailoverDeadVmProxy(vmId: Long, hardDrop: Boolean = false) {
        val now = System.currentTimeMillis()
        val prevAt = lastFailoverAtMs[vmId] ?: 0L
        val requiredCooldown = failoverBackoffMs[vmId] ?: 3_000L
        if (now - prevAt < requiredCooldown) return
        if (!activeFailoverVmIds.add(vmId)) return
        lastFailoverAtMs[vmId] = now

        viewModelScope.launch {
            try {
                val rawVm = uiState.value.devices.find { it.id == vmId } ?: dao.getDeviceById(vmId) ?: return@launch
                val vm = LiveVmProxyEndpointRegistry.resolveEffectiveVm(rawVm)
                if (!vm.hasActiveVpnRoute) return@launch
                if (vm.vpnProtocol.equals(VmVpnProtocol.ORBOT_TOR.key, ignoreCase = true) && vm.vpnHost == "127.0.0.1") {
                    return@launch
                }
                val failedHost = vm.vpnHost.trim()
                val failedPort = vm.vpnPort
                BackgroundProxyPingPool.markNodeFailed(failedHost, failedPort, hardDrop = hardDrop)

                // Always preserve the VM's locked country (vpnExitCountry first, then personaCountry)
                val lockedIso = VmProxyHealthService.normalizeCountryIso(vm.vpnExitCountry).takeIf { it.length == 2 }
                    ?: VmProxyHealthService.normalizeCountryIso(LiveExitGeoRegistry.getForVm(vmId, vm.vpnExitIp)?.countryCode).takeIf { it.length == 2 }
                    ?: IdentityCountry.fromNameOrCode(vm.personaCountry).isoAlpha2

                val otherIps = uiState.value.devices
                    .filter { it.id != vmId && it.hasActiveVpnRoute && it.vpnExitIp.isNotBlank() }
                    .map { it.vpnExitIp }
                    .toSet()
                val badHostPort = setOf("$failedHost:$failedPort")

                // 1. Instant 0ms swap from pre-warmed same-country pool first so user feels zero disconnect
                val instantBackup = BackgroundProxyPingPool.getTopNodesForCountry(
                    countryIso = lockedIso,
                    excludeExitIps = otherIps,
                    excludeHostPorts = badHostPort
                ).firstOrNull()
                    ?: BackgroundProxyPingPool.pickBestCachedFallbackForCountry(
                        countryIso = lockedIso,
                        excludeHostPorts = badHostPort
                    )

                if (instantBackup != null && BackgroundProxyPingPool.getTopNodesForCountry(lockedIso).size < 6) {
                    BackgroundProxyPingPool.warmCountryUrgent(lockedIso)
                }

                val replacement = instantBackup
                    ?: BackgroundProxyPingPool.pickBestLiveNodeForCountry(
                        countryIso = lockedIso,
                        excludedExitIps = otherIps,
                        excludeHostPorts = badHostPort,
                        allowFreshFetch = true
                    )
                    ?: BackgroundProxyPingPool.pickBestLiveNodeForCountry(
                        countryIso = lockedIso,
                        excludedExitIps = emptySet(),
                        excludeHostPorts = badHostPort,
                        allowFreshFetch = false
                    )

                if (replacement == null) {
                    BackgroundProxyPingPool.warmCountryUrgent(lockedIso)
                    val nextBackoff = ((failoverBackoffMs[vmId] ?: 3_000L) * 2L).coerceAtMost(20_000L)
                    failoverBackoffMs[vmId] = nextBackoff
                    multiSessionFlow.update { ms ->
                        val curRt = ms.runtimes[vmId] ?: return@update ms
                        ms.copy(
                            runtimes = ms.runtimes + (vmId to curRt.copy(
                                workerActivity = "Warming backup $lockedIso node..."
                            ))
                        )
                    }
                    return@launch
                }

                failoverBackoffMs.remove(vmId)
                consecutiveProbeFailures[vmId] = 0
                val nextIp = replacement.exitIp
                val nextIso = VmProxyHealthService.normalizeCountryIso(replacement.countryCode).ifBlank { lockedIso }
                val speedSuffix = if (replacement.throughputMbps >= 0.1) " · ${"%.1f".format(replacement.throughputMbps)}Mb" else ""
                LiveVmProxyEndpointRegistry.record(vmId, replacement.endpoint, nextIp)
                LiveExitGeoRegistry.recordVerifiedResult(vmId, replacement)
                liveProxyMetrics[vmId] = Triple(replacement.latencyMs, replacement.throughputMbps, replacement.stabilityScore)
                repository.updateVm(
                    vm.copy(
                        vpnEnabled = true,
                        vpnProtocol = replacement.endpoint.protocol.key,
                        vpnHost = replacement.endpoint.host,
                        vpnPort = replacement.endpoint.port,
                        vpnUsername = replacement.endpoint.username,
                        vpnPassword = replacement.endpoint.password,
                        vpnExitIp = nextIp,
                        vpnExitCountry = nextIso,
                        vpnLatencyMs = replacement.latencyMs,
                        vpnStatusLabel = "${replacement.endpoint.protocol.key} · $nextIp (${replacement.latencyMs}ms$speedSuffix)"
                    )
                )
                multiSessionFlow.update { ms ->
                    val curRt = ms.runtimes[vmId] ?: return@update ms
                    ms.copy(
                        runtimes = ms.runtimes + (vmId to curRt.copy(
                            workerStatus = if (curRt.workerStatus == WorkerStatus.PAUSED) WorkerStatus.PAUSED else WorkerStatus.WORKING,
                            workerError = null,
                            workerActivity = "Auto-switched $nextIso (${replacement.latencyMs}ms$speedSuffix)"
                        ))
                    )
                }
            } finally {
                activeFailoverVmIds.remove(vmId)
            }
        }
    }

    fun rebootAllMultiVms() {
        val ids = multiSessionFlow.value.runningVmIds
        if (ids.isNotEmpty()) {
            bootMultiVms(ids)
        }
    }

    fun toggleSyncAll() {
        val next = !multiSessionFlow.value.syncAllEnabled
        if (!next) {
            clearAllVmActionQueues()
        }
        multiSessionFlow.update { ms ->
            showSnackbar(if (next) "Master Sync ON — actions mirror across active devices" else "Sync OFF — controlling devices independently")
            ms.copy(syncAllEnabled = next)
        }
    }

    fun setSyncDelayPreset(preset: SyncDelayPreset) {
        multiSessionFlow.update { it.copy(syncDelayPreset = preset) }
        showSnackbar(
            if (preset == SyncDelayPreset.INSTANT) {
                "Sync Delay OFF — All devices execute instantly"
            } else {
                "Anti-Load Random Delay: ${preset.label} per device"
            }
        )
    }

    fun cycleSyncDelayPreset() {
        setSyncDelayPreset(multiSessionFlow.value.syncDelayPreset.next())
    }

    fun toggleSyncInputMode() {
        multiSessionFlow.update { ms ->
            val next = if (ms.syncInputMode == SyncInputMode.SMART_UNIQUE) {
                SyncInputMode.EXACT_SAME
            } else {
                SyncInputMode.SMART_UNIQUE
            }
            showSnackbar(
                if (next == SyncInputMode.SMART_UNIQUE) {
                    "Smart Unique ON — Names, Emails, Phones auto-differ per device"
                } else {
                    "Exact Same ON — All devices copy identical typed input"
                }
            )
            ms.copy(syncInputMode = next)
        }
    }

    fun toggleActiveFieldUniqueOverride() {
        val ms = multiSessionFlow.value
        val key = ms.activeFieldKey ?: return
        val category = ms.activeFieldCategory ?: FormFieldCategory.GENERIC_TEXT
        val currentlyUnique = ms.isFieldUniqueEffective(category, key)
        val nextUnique = !currentlyUnique

        multiSessionFlow.update { current ->
            current.copy(fieldUniqueOverrides = current.fieldUniqueOverrides + (key to nextUnique))
        }

        val focusedId = ms.focusedVmId ?: ms.runningVmIds.firstOrNull() ?: return
        val selector = ms.activeFieldSelector ?: return
        if (ms.syncAllEnabled && ms.activeFieldLastValue.isNotEmpty()) {
            val cmd = MultiSyncCommand.SmartInputSync(
                sourceVmId = focusedId,
                fieldKey = key,
                selectorHint = selector,
                category = category,
                rawValue = ms.activeFieldLastValue,
                overrideUnique = nextUnique
            )
            emitBrowserSync(cmd)
        }
        showSnackbar(
            if (nextUnique) "${category.label}: Sending UNIQUE values per device"
            else "${category.label}: Copying EXACT SAME text to all"
        )
    }

    fun reportActiveBrowserField(
        vmId: Long,
        fieldKey: String,
        selectorHint: String,
        category: FormFieldCategory,
        typedValue: String,
        shouldBroadcast: Boolean
    ) {
        val ms = multiSessionFlow.value
        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession

        if (category == FormFieldCategory.PASSWORD && typedValue.isNotEmpty()) {
            if (!inMulti) {
                runtimeState.update { it.copy(lastCapturedPassword = typedValue) }
            } else {
                multiSessionFlow.update { current ->
                    val rt = current.runtimes[vmId] ?: return@update current
                    current.copy(runtimes = current.runtimes + (vmId to rt.copy(lastCapturedPassword = typedValue)))
                }
            }
        }

        if (!inMulti) return

        multiSessionFlow.update { current ->
            current.copy(
                activeFieldKey = fieldKey,
                activeFieldSelector = selectorHint,
                activeFieldCategory = category,
                activeFieldLastValue = typedValue
            )
        }
        if (shouldBroadcast && ms.syncAllEnabled && vmId == (ms.focusedVmId ?: vmId)) {
            if (ms.syncDelayPreset == SyncDelayPreset.INSTANT) {
                val activeTabId = ms.runtimes[vmId]?.activeTabId
                val override = ms.fieldUniqueOverrides[fieldKey]
                emitBrowserSync(
                    MultiSyncCommand.SmartInputSync(
                        sourceVmId = vmId,
                        fieldKey = fieldKey,
                        selectorHint = selectorHint,
                        category = category,
                        rawValue = typedValue,
                        overrideUnique = override,
                        tabId = activeTabId
                    )
                )
            } else {
                inputSyncDebounceJobs[fieldKey]?.cancel()
                inputSyncDebounceJobs[fieldKey] = viewModelScope.launch {
                    delay(420L)
                    val latestMs = multiSessionFlow.value
                    if (!latestMs.syncAllEnabled || vmId != (latestMs.focusedVmId ?: vmId)) return@launch
                    val activeTabId = latestMs.runtimes[vmId]?.activeTabId
                    val override = latestMs.fieldUniqueOverrides[fieldKey]
                    val latestTyped = latestMs.activeFieldLastValue.takeIf {
                        latestMs.activeFieldKey == fieldKey
                    } ?: typedValue
                    emitBrowserSync(
                        MultiSyncCommand.SmartInputSync(
                            sourceVmId = vmId,
                            fieldKey = fieldKey,
                            selectorHint = selectorHint,
                            category = category,
                            rawValue = latestTyped,
                            overrideUnique = override,
                            tabId = activeTabId
                        )
                    )
                }
            }
        }
    }

    fun reportVmWebCopy(vmId: Long, copiedText: String) {
        val clean = copiedText.trim()
        if (clean.isEmpty()) return

        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession
        val isFrontOrSingle = !inMulti || vmId == (multiSessionFlow.value.focusedVmId ?: vmId)

        if (isFrontOrSingle) {
            runCatching {
                val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("DroidSpace", clean))
            }
        }

        if (!inMulti) {
            runtimeState.update { it.copy(virtualClipboard = clean) }
            showSnackbar("Copied: ${clean.take(28)}")
            return
        }

        multiSessionFlow.update { ms ->
            val rt = ms.runtimes[vmId] ?: return@update ms
            val nextRt = rt.copy(
                virtualClipboard = clean,
                workerStatus = if (rt.workerStatus == WorkerStatus.PAUSED) WorkerStatus.PAUSED else WorkerStatus.WORKING,
                workerActivity = "Copied: ${clean.take(18)}"
            )
            ms.copy(runtimes = ms.runtimes + (vmId to nextRt))
        }
        if (isFrontOrSingle) {
            showSnackbar("Copied on VM #$vmId: ${clean.take(26)}")
        }
    }

    fun triggerBrowserCopyAll(sourceVmId: Long) {
        val ms = multiSessionFlow.value
        val activeTab = ms.runtimes[sourceVmId]?.activeTabId ?: runtimeState.value.activeTabId
        if (runtimeState.value.route !is AppScreenRoute.MultiVmSession) {
            _syncEvents.tryEmit(MultiSyncCommand.CopySelection(sourceVmId = sourceVmId, tabId = activeTab))
            return
        }
        val focusedId = ms.focusedVmId ?: sourceVmId
        val targets = if (ms.syncAllEnabled) {
            ms.runningVmIds.filter { ms.runtimes[it]?.workerStatus != WorkerStatus.PAUSED }
        } else {
            listOf(focusedId)
        }
        enqueueSyncedTargets(
            command = MultiSyncCommand.CopySelection(sourceVmId = sourceVmId, tabId = activeTab),
            targets = targets,
            immediateVmId = focusedId,
            pendingLabelForVm = { "Copy text" },
            doneLabelForVm = { "Copied text" }
        )
    }

    fun triggerSmartPasteAll(sourceVmId: Long, pasteSameAsSource: Boolean = false) {
        val ms = multiSessionFlow.value
        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession
        val systemClip = runCatching {
            val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.primaryClip?.getItemAt(0)?.coerceToText(getApplication())?.toString().orEmpty()
        }.getOrDefault("")

        if (!inMulti) {
            val clip = runtimeState.value.virtualClipboard.ifBlank { systemClip }
            if (clip.isBlank()) {
                showSnackbar("Clipboard is empty — tap Copy on any site first")
                return
            }
            _syncEvents.tryEmit(
                MultiSyncCommand.SmartPasteSync(
                    sourceVmId = sourceVmId,
                    selectorHint = "",
                    category = FormFieldCategory.GENERIC_TEXT,
                    fallbackClipboard = clip,
                    pasteSameAsSource = true,
                    tabId = runtimeState.value.activeTabId
                )
            )
            return
        }

        val focusedId = ms.focusedVmId ?: sourceVmId
        val fallbackClip = ms.runtimes[focusedId]?.virtualClipboard.orEmpty().ifBlank { systemClip }
        val activeTab = ms.runtimes[focusedId]?.activeTabId ?: "tab_1"
        val selector = ms.activeFieldSelector.orEmpty()
        val rawCategory = ms.activeFieldCategory ?: FormFieldCategory.GENERIC_TEXT
        val category = if (rawCategory == FormFieldCategory.GENERIC_TEXT && fallbackClip.contains("@") && fallbackClip.contains(".")) {
            FormFieldCategory.EMAIL
        } else {
            rawCategory
        }

        val hasAnyClip = fallbackClip.isNotBlank() || ms.runtimes.values.any { it.virtualClipboard.isNotBlank() }
        if (!hasAnyClip) {
            showSnackbar("No copied text yet — tap Copy on Temp Mail / site first")
            return
        }

        val targets = if (ms.syncAllEnabled) {
            ms.runningVmIds.filter { ms.runtimes[it]?.workerStatus != WorkerStatus.PAUSED }
        } else listOf(focusedId)

        enqueueSyncedTargets(
            command = MultiSyncCommand.SmartPasteSync(
                sourceVmId = focusedId,
                selectorHint = selector,
                category = category,
                fallbackClipboard = fallbackClip,
                pasteSameAsSource = pasteSameAsSource,
                tabId = activeTab
            ),
            targets = targets,
            immediateVmId = focusedId,
            pendingLabelForVm = { "Paste text" },
            doneLabelForVm = { id ->
                val rt = multiSessionFlow.value.runtimes[id]
                val toPaste = if (pasteSameAsSource) fallbackClip
                else VirtualIdentityCatalog.resolveClipboardForPaste(rt?.virtualClipboard.orEmpty(), fallbackClip)
                "Pasted: ${toPaste.take(18)}"
            }
        )
        showSnackbar(
            if (pasteSameAsSource) "Pasted same text across ${targets.size} device(s)"
            else "Pasting each device's clipboard (${targets.size} device(s))"
        )
    }

    fun reportChoiceEvent(
        vmId: Long,
        fieldKey: String,
        selectorHint: String,
        selectedValue: String,
        selectedIndex: Int,
        isChecked: Boolean,
        isCheckboxOrRadio: Boolean
    ) {
        val ms = multiSessionFlow.value
        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession
        if (!inMulti || !ms.syncAllEnabled || vmId != (ms.focusedVmId ?: vmId)) return
        val activeTabId = ms.runtimes[vmId]?.activeTabId
        emitBrowserSync(
            MultiSyncCommand.SmartChoiceSync(
                sourceVmId = vmId,
                fieldKey = fieldKey,
                selectorHint = selectorHint,
                selectedValue = selectedValue,
                selectedIndex = selectedIndex,
                isChecked = isChecked,
                isCheckboxOrRadio = isCheckboxOrRadio,
                tabId = activeTabId
            )
        )
    }

    fun reportFormSubmit(vmId: Long, selectorHint: String) {
        val ms = multiSessionFlow.value
        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession
        if (!inMulti || !ms.syncAllEnabled || vmId != (ms.focusedVmId ?: vmId)) return
        val activeTabId = ms.runtimes[vmId]?.activeTabId
        emitBrowserSync(
            MultiSyncCommand.FormSubmitSync(
                sourceVmId = vmId,
                selectorHint = selectorHint,
                tabId = activeTabId
            )
        )
    }

    fun triggerGrabOtpAll(sourceVmId: Long) {
        val ms = multiSessionFlow.value
        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession
        val activeTab = ms.runtimes[sourceVmId]?.activeTabId ?: runtimeState.value.activeTabId
        if (!inMulti) {
            _syncEvents.tryEmit(MultiSyncCommand.ExtractOtpSync(sourceVmId = sourceVmId, tabId = activeTab))
            return
        }
        val focusedId = ms.focusedVmId ?: sourceVmId
        val targets = if (ms.syncAllEnabled) {
            ms.runningVmIds.filter { ms.runtimes[it]?.workerStatus != WorkerStatus.PAUSED }
        } else {
            listOf(focusedId)
        }
        enqueueSyncedTargets(
            command = MultiSyncCommand.ExtractOtpSync(sourceVmId = focusedId, tabId = activeTab),
            targets = targets,
            immediateVmId = focusedId,
            pendingLabelForVm = { "Grab OTP" },
            doneLabelForVm = { id ->
                val clip = multiSessionFlow.value.runtimes[id]?.virtualClipboard
                if (!clip.isNullOrBlank()) "OTP/Clip: ${clip.take(14)}" else "Scanned OTP"
            }
        )
        showSnackbar("Extracting OTP code across ${targets.size} device(s)")
    }

    fun toggleBrowserDesktopMode(vmId: Long) {
        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession
        if (!inMulti) {
            val next = !runtimeState.value.browserDesktopMode
            runtimeState.update { it.copy(browserDesktopMode = next) }
            _syncEvents.tryEmit(
                MultiSyncCommand.ToggleDesktopMode(
                    sourceVmId = vmId,
                    desktopMode = next,
                    tabId = runtimeState.value.activeTabId,
                    targetVmId = vmId
                )
            )
            showSnackbar(if (next) "Desktop View ON (1366x768 Linux)" else "Mobile View ON")
            return
        }

        val ms = multiSessionFlow.value
        val currentRt = ms.runtimes[vmId] ?: return
        val next = !currentRt.browserDesktopMode
        val targets = targetIdsForAction(vmId)
        multiSessionFlow.update { current ->
            val updated = current.runtimes.mapValues { (id, rt) ->
                if (id in targets) {
                    rt.copy(
                        browserDesktopMode = next,
                        workerActivity = if (next) "Desktop Mode ON" else "Mobile Mode ON"
                    )
                } else rt
            }
            current.copy(runtimes = updated)
        }
        targets.forEach { targetId ->
            val tabId = multiSessionFlow.value.runtimes[targetId]?.activeTabId
            _syncEvents.tryEmit(
                MultiSyncCommand.ToggleDesktopMode(
                    sourceVmId = vmId,
                    desktopMode = next,
                    tabId = tabId,
                    targetVmId = targetId
                )
            )
        }
        showSnackbar(
            if (next) "Desktop Site ON (${targets.size} device(s))" else "Mobile Site ON (${targets.size} device(s))"
        )
    }

    fun assignMixedCountries() {
        val ms = multiSessionFlow.value
        val countries = IdentityCountry.entries
        val targets = ms.runningVmIds.ifEmpty { return }
        viewModelScope.launch {
            targets.forEachIndexed { idx, id ->
                val country = countries[idx % countries.size]
                val existing = uiState.value.devices.find { it.id == id } ?: dao.getDeviceById(id) ?: return@forEachIndexed
                val fresh = VirtualIdentityCatalog.generateUniquePersona(seedOffset = idx * 11, country = country)
                repository.updateVm(
                    existing.copy(
                        personaFirstName = fresh.firstName,
                        personaLastName = fresh.lastName,
                        personaUsername = fresh.username,
                        personaEmail = fresh.email,
                        personaPhone = fresh.phone,
                        personaAddress = fresh.streetAddress,
                        personaCity = fresh.city,
                        personaState = fresh.state,
                        personaPinCode = fresh.pinCode,
                        personaCountry = fresh.country,
                        personaDob = fresh.dob,
                        personaGender = fresh.gender,
                        personaPassword = fresh.defaultPassword
                    )
                )
            }
            showSnackbar("Mixed ${targets.size} countries + Timezone + GPS — fetching unique VPN IPs...")
            launchUniqueVpnAssignment(
                targetIds = targets,
                preferredCountryOverride = null,
                syncCountryToVpn = false
            )
        }
    }

    fun openGoogleMapsPerCountry() {
        val ms = multiSessionFlow.value
        val devsById = uiState.value.devices.associateBy { it.id }
        val activeTargets = ms.runningVmIds.filter { ms.runtimes[it]?.workerStatus != WorkerStatus.PAUSED }
        if (activeTargets.isEmpty()) return

        val browserIds = setOf(
            VirtualAppId.BROWSER_CHROME,
            VirtualAppId.BROWSER_SAMSUNG,
            VirtualAppId.BROWSER_FIREFOX,
            VirtualAppId.BROWSER_BRAVE
        )
        val perVmUrls = activeTargets.associateWith { id ->
            val vm = devsById[id]
            if (vm != null) {
                val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
                "https://www.google.com/maps/@${geo.latitude},${geo.longitude},13z?hl=${geo.jsLocaleTag}&gl=${geo.country.isoAlpha2}"
            } else {
                "https://www.google.com/maps"
            }
        }

        multiSessionFlow.update { current ->
            val updated = current.runtimes.mapValues { (id, rt) ->
                val url = perVmUrls[id] ?: return@mapValues rt
                val targetApp = if (rt.openAppId in browserIds) rt.openAppId!! else VirtualAppId.BROWSER_CHROME
                val recents = (listOf(targetApp) + rt.recentApps.filterNot { it == targetApp }).take(6)
                val nextTabs = rt.browserTabs.map { t ->
                    if (t.tabId == rt.activeTabId) t.copy(url = url, title = "Google Maps") else t
                }
                val dev = devsById[id]
                val geo = dev?.let { VirtualIdentityCatalog.resolveGeoTimezone(it) }
                rt.copy(
                    openAppId = targetApp,
                    recentApps = recents,
                    browserUrl = url,
                    browserTabs = nextTabs,
                    isLocked = false,
                    showAppDrawer = false,
                    showRecentsOverlay = false,
                    showQuickSettings = false,
                    workerStatus = WorkerStatus.WORKING,
                    workerError = null,
                    workerActivity = if (geo != null) "Maps: ${geo.city} (${geo.country.code})" else "Opening Maps"
                )
            }
            current.copy(runtimes = updated)
        }

        activeTargets.forEach { vmId ->
            val url = perVmUrls[vmId] ?: return@forEach
            val tabId = multiSessionFlow.value.runtimes[vmId]?.activeTabId ?: "tab_1"
            _syncEvents.tryEmit(
                MultiSyncCommand.NavigateUrl(
                    sourceVmId = -1L,
                    url = url,
                    tabId = tabId,
                    targetVmId = vmId
                )
            )
        }
        showSnackbar("Opened each device's own country GPS on Google Maps")
    }

    fun copyAllVaultCredentials() {
        val ms = multiSessionFlow.value
        val byId = uiState.value.devices.associateBy { it.id }
        val runningVms = ms.runningVmIds.mapNotNull { byId[it] }
        if (runningVms.isEmpty()) return
        val exportText = buildAllVaultExportText(runningVms, ms.runtimes)
        runCatching {
            val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("DroidSpace Vault Export", exportText))
        }
        showSnackbar("Copied all ${runningVms.size} device profiles, emails, GPS & passwords")
    }

    fun saveAllVaultToFiles() {
        val ms = multiSessionFlow.value
        val byId = uiState.value.devices.associateBy { it.id }
        val runningVms = ms.runningVmIds.mapNotNull { byId[it] }
        val targetVmId = ms.focusedVmId ?: runningVms.firstOrNull()?.id ?: return
        val exportText = buildAllVaultExportText(runningVms, ms.runtimes)
        val fileName = "DroidSpace_Vault_${java.text.SimpleDateFormat("MMdd_HHmm", java.util.Locale.US).format(java.util.Date())}.txt"
        viewModelScope.launch {
            repository.saveTextFile(targetVmId, "/sdcard/Documents", fileName, exportText)
            showSnackbar("Saved $fileName in /sdcard/Documents (${runningVms.size} VMs)")
        }
    }

    // =====================================================================
    // Per-VM VPN / Proxy IP Routing & Verification
    // =====================================================================

    fun toggleVmVpnEnabled(vmId: Long) {
        viewModelScope.launch {
            val vm = uiState.value.devices.find { it.id == vmId } ?: dao.getDeviceById(vmId) ?: return@launch
            val nextEnabled = !vm.vpnEnabled
            if (nextEnabled && (vm.vpnHost.isBlank() || vm.vpnPort !in 1..65535)) {
                val country = IdentityCountry.fromNameOrCode(vm.personaCountry)
                launchUniqueVpnAssignment(
                    targetIds = listOf(vmId),
                    preferredCountryOverride = country,
                    syncCountryToVpn = false
                )
                return@launch
            }
            val nextStatus = if (nextEnabled) {
                "Tunnel ${vm.vpnProtocol} ${vm.vpnExitIp.ifBlank { vm.vpnHost }}"
            } else {
                "Direct"
            }
            repository.updateVm(vm.copy(vpnEnabled = nextEnabled, vpnStatusLabel = nextStatus))
            if (nextEnabled) {
                testVmVpnIp(vmId)
            } else {
                LiveExitGeoRegistry.clearVm(vmId)
                LiveVmProxyEndpointRegistry.clear(vmId)
                consecutiveProbeFailures.remove(vmId)
                showSnackbar("${vm.name} switched to Direct host IP")
            }
        }
    }

    fun testVmVpnIp(vmId: Long) {
        viewModelScope.launch {
            val vm = uiState.value.devices.find { it.id == vmId } ?: dao.getDeviceById(vmId) ?: return@launch
            multiSessionFlow.update {
                it.copy(isVpnOperationBusy = true, vpnOperationStatus = "Checking live exit IP for ${vm.name}...")
            }
            if (!vm.hasActiveVpnRoute) {
                LiveExitGeoRegistry.clearVm(vmId)
                LiveVmProxyEndpointRegistry.clear(vmId)
                val (directIp, cc) = VmProxyHealthService.verifyDirectHostIp()
                val label = if (directIp.isNotBlank()) "Direct · $directIp" else "Direct (Offline)"
                repository.updateVm(
                    vm.copy(
                        vpnExitIp = directIp,
                        vpnExitCountry = cc,
                        vpnStatusLabel = label
                    )
                )
                multiSessionFlow.update { it.copy(isVpnOperationBusy = false, vpnOperationStatus = label) }
                showSnackbar(if (directIp.isNotBlank()) "${vm.name} Direct IP: $directIp ($cc)" else "Host IP check failed")
                return@launch
            }

            val endpoint = ParsedProxyEndpoint(
                protocol = VmVpnProtocol.fromKey(vm.vpnProtocol),
                host = vm.vpnHost.trim(),
                port = vm.vpnPort,
                username = vm.vpnUsername,
                password = vm.vpnPassword
            )
            val (hostIp, _) = VmProxyHealthService.verifyDirectHostIp()
            val result = VmProxyHealthService.verifyProxyWithGeo(endpoint, blockedDirectIp = hostIp)
            if (result.success) {
                LiveExitGeoRegistry.recordVerifiedResult(vmId, result)
                LiveVmProxyEndpointRegistry.record(vmId, endpoint, result.exitIp)
                consecutiveProbeFailures[vmId] = 0
                val statusTxt = "${endpoint.protocol.key} · ${result.exitIp} (${result.countryCode.ifBlank { "OK" }})"
                repository.updateVm(
                    vm.copy(
                        vpnExitIp = result.exitIp,
                        vpnExitCountry = result.countryCode,
                        vpnLatencyMs = result.latencyMs,
                        vpnStatusLabel = statusTxt
                    )
                )
                multiSessionFlow.update { it.copy(isVpnOperationBusy = false, vpnOperationStatus = "Verified: $statusTxt · ${result.latencyMs}ms") }
                showSnackbar("${vm.name} Exit IP: ${result.exitIp} (${result.latencyMs}ms)")
            } else {
                val isOfflineOrbot = endpoint.protocol == VmVpnProtocol.ORBOT_TOR
                if (isOfflineOrbot) LiveExitGeoRegistry.clearVm(vmId)
                repository.updateVm(
                    vm.copy(
                        vpnEnabled = if (isOfflineOrbot) false else vm.vpnEnabled,
                        vpnExitIp = if (isOfflineOrbot) "" else vm.vpnExitIp,
                        vpnStatusLabel = if (isOfflineOrbot) {
                            "Orbot offline (127.0.0.1:${endpoint.port})"
                        } else {
                            "Error: ${result.error.take(28)}"
                        },
                        vpnLatencyMs = 0
                    )
                )
                val statusMsg = if (isOfflineOrbot) {
                    "Orbot not running on 127.0.0.1:${endpoint.port} — switched to Direct Internet"
                } else {
                    "Failed: ${result.error}"
                }
                multiSessionFlow.update { it.copy(isVpnOperationBusy = false, vpnOperationStatus = statusMsg) }
                showSnackbar(
                    if (isOfflineOrbot) "${vm.name}: Orbot app offline — Direct Internet active"
                    else "${vm.name} Proxy unreachable: ${result.error}"
                )
            }
        }
    }

    private fun matchIdentityCountryByCode(rawCode: String): IdentityCountry? {
        val norm = VmProxyHealthService.normalizeCountryIso(rawCode)
        return IdentityCountry.entries.find {
            it.code.equals(rawCode, ignoreCase = true) ||
                VmProxyHealthService.normalizeCountryIso(it.code) == norm
        }
    }

    fun autoAssignUniqueVpnIps(syncCountryToVpn: Boolean = true) {
        val runningIds = multiSessionFlow.value.runningVmIds
        if (runningIds.isEmpty()) return
        val strictLock = SystemVpnStateHolder.state.value.strictCountryLock
        launchUniqueVpnAssignment(
            targetIds = runningIds,
            preferredCountryOverride = null,
            syncCountryToVpn = syncCountryToVpn,
            strictCountryLock = strictLock
        )
    }

    fun setAllowDirectHostIp(allow: Boolean) {
        multiSessionFlow.update {
            it.copy(
                allowDirectHostIp = allow,
                vpnOperationStatus = if (allow) {
                    "Direct host IP temporarily allowed (Kill-Switch OFF)"
                } else {
                    "Real-IP Kill-Switch ON — sites wait for VPN"
                }
            )
        }
        showSnackbar(
            if (allow) "Direct host IP allowed for unconnected VMs"
            else "Real-IP Kill-Switch enabled"
        )
    }

    fun retryConnectSessionVpn() {
        val ms = multiSessionFlow.value
        val targetIds = ms.runningVmIds.ifEmpty { return }
        val strictLock = SystemVpnStateHolder.state.value.strictCountryLock
        launchUniqueVpnAssignment(
            targetIds = targetIds,
            preferredCountryOverride = null,
            syncCountryToVpn = false,
            strictCountryLock = strictLock
        )
    }

    fun retryConnectSingleVmVpn(vmId: Long) {
        viewModelScope.launch {
            val vm = uiState.value.devices.find { it.id == vmId } ?: dao.getDeviceById(vmId) ?: return@launch
            val country = IdentityCountry.fromNameOrCode(vm.personaCountry)
            BackgroundProxyPingPool.warmCountryUrgent(country.isoAlpha2)
            launchUniqueVpnAssignment(
                targetIds = listOf(vmId),
                preferredCountryOverride = country,
                syncCountryToVpn = false,
                strictCountryLock = true
            )
        }
    }

    private fun launchUniqueVpnAssignment(
        targetIds: List<Long>,
        preferredCountryOverride: IdentityCountry?,
        syncCountryToVpn: Boolean,
        strictCountryLock: Boolean = SystemVpnStateHolder.state.value.strictCountryLock
    ) {
        if (targetIds.isEmpty()) return
        vpnAssignJob?.cancel()
        vpnAssignJob = viewModelScope.launch {
            BackgroundProxyPingPool.setPausedForInteractiveConnect(true)
            try {
                val devices = targetIds.mapNotNull { id ->
                    uiState.value.devices.find { it.id == id } ?: dao.getDeviceById(id)
                }
                if (devices.isEmpty()) return@launch

                val effectiveStrict = strictCountryLock || (preferredCountryOverride != null && !syncCountryToVpn)
                val devicesByDesiredIso = LinkedHashMap<String, MutableList<VirtualDeviceEntity>>()
                devices.forEach { dev ->
                    val iso = preferredCountryOverride?.isoAlpha2
                        ?: IdentityCountry.fromNameOrCode(dev.personaCountry).isoAlpha2
                    devicesByDesiredIso.getOrPut(iso) { mutableListOf() }.add(dev)
                }

                val existingOtherIps = uiState.value.devices
                    .filter { it.id !in targetIds && it.hasActiveVpnRoute && it.vpnExitIp.isNotBlank() }
                    .map { it.vpnExitIp }
                    .toSet()

                val countryBanner = when {
                    preferredCountryOverride != null -> "${preferredCountryOverride.displayName} (${preferredCountryOverride.code})"
                    devicesByDesiredIso.size == 1 -> devicesByDesiredIso.keys.first()
                    else -> devicesByDesiredIso.keys.joinToString("/")
                }
                val lockLabel = if (effectiveStrict) "Strict Lock" else "Auto"
                multiSessionFlow.update {
                    it.copy(
                        isVpnOperationBusy = true,
                        vpnOperationStatus = "Securing $countryBanner ($lockLabel) VPNs: 0/${devices.size} live..."
                    )
                }

                val assignLock = Any()
                val assignedDeviceIds = HashSet<Long>()
                val usedExitIps = HashSet<String>(existingOtherIps)
                val deviceIndexMap = devices.mapIndexed { idx, d -> d.id to idx }.toMap()
                val assignedCounter = AtomicInteger(0)
                val countryMatchCounter = AtomicInteger(0)
                val sharedReuseCounter = AtomicInteger(0)
                val poolByCountry = java.util.concurrent.ConcurrentHashMap<String, MutableList<VerifiedIpResult>>()

                suspend fun applyLiveNodeToVm(
                    dev: VirtualDeviceEntity,
                    chosen: VerifiedIpResult,
                    desiredIso: String,
                    sharedNode: Boolean
                ) {
                    val chosenIso = VmProxyHealthService.normalizeCountryIso(chosen.countryCode)
                    if (chosenIso.equals(desiredIso, ignoreCase = true)) {
                        countryMatchCounter.incrementAndGet()
                    }
                    if (sharedNode) {
                        sharedReuseCounter.incrementAndGet()
                    }
                    LiveExitGeoRegistry.recordVerifiedResult(dev.id, chosen)
                    LiveVmProxyEndpointRegistry.record(dev.id, chosen.endpoint, chosen.exitIp)
                    consecutiveProbeFailures.remove(dev.id)
                    failoverBackoffMs.remove(dev.id)
                    liveProxyMetrics[dev.id] = Triple(chosen.latencyMs, chosen.throughputMbps, chosen.stabilityScore)
                    val speedTag = if (chosen.throughputMbps >= 0.1) " · ${"%.1f".format(chosen.throughputMbps)}Mb" else ""

                    var updatedVm = dev.copy(
                        vpnEnabled = true,
                        vpnProtocol = chosen.endpoint.protocol.key,
                        vpnHost = chosen.endpoint.host,
                        vpnPort = chosen.endpoint.port,
                        vpnUsername = chosen.endpoint.username,
                        vpnPassword = chosen.endpoint.password,
                        vpnExitIp = chosen.exitIp,
                        vpnExitCountry = chosenIso.ifBlank { chosen.countryCode },
                        vpnLatencyMs = chosen.latencyMs,
                        vpnStatusLabel = if (sharedNode) {
                            "${chosen.endpoint.protocol.key} · ${chosen.exitIp} ($desiredIso Lock$speedTag)"
                        } else {
                            "${chosen.endpoint.protocol.key} · ${chosen.exitIp}$speedTag"
                        }
                    )

                    if (!effectiveStrict && syncCountryToVpn && chosen.countryCode.isNotBlank()) {
                        val matchedCountry = matchIdentityCountryByCode(chosen.countryCode)
                        if (matchedCountry != null && !matchedCountry.displayName.equals(dev.personaCountry, ignoreCase = true)) {
                            val idx = deviceIndexMap[dev.id] ?: 0
                            val freshPersona = VirtualIdentityCatalog.generateUniquePersona(
                                seedOffset = idx * 11,
                                country = matchedCountry
                            )
                            updatedVm = updatedVm.copy(
                                personaFirstName = freshPersona.firstName,
                                personaLastName = freshPersona.lastName,
                                personaUsername = freshPersona.username,
                                personaEmail = freshPersona.email,
                                personaPhone = freshPersona.phone,
                                personaAddress = freshPersona.streetAddress,
                                personaCity = freshPersona.city,
                                personaState = freshPersona.state,
                                personaPinCode = freshPersona.pinCode,
                                personaCountry = freshPersona.country,
                                personaDob = freshPersona.dob,
                                personaGender = freshPersona.gender
                            )
                        }
                    }
                    repository.updateVm(updatedVm)
                    val nowAssigned = assignedCounter.incrementAndGet()
                    multiSessionFlow.update {
                        it.copy(
                            vpnOperationStatus = "Connected $nowAssigned/${devices.size} $countryBanner VPNs (${chosen.exitIp} · ${chosen.latencyMs}ms)"
                        )
                    }
                    // Auto-load any URL that was blocked by the kill-switch gate while connecting
                    val gateUrl = multiSessionFlow.value.pendingGateUrl
                    if (!gateUrl.isNullOrBlank()) {
                        _syncEvents.tryEmit(MultiSyncCommand.NavigateUrl(sourceVmId = -1L, url = gateUrl))
                    }
                }

                suspend fun tryProgressiveAssign(iso: String, node: VerifiedIpResult) {
                    val chosenIso = VmProxyHealthService.normalizeCountryIso(node.countryCode)
                    val devToAssign: VirtualDeviceEntity? = synchronized(assignLock) {
                        if (node.exitIp.isBlank() || !usedExitIps.add(node.exitIp)) {
                            null
                        } else {
                            val exactQueue = devicesByDesiredIso[chosenIso]
                            val desiredQueue = devicesByDesiredIso[iso]
                            val candidate = exactQueue?.firstOrNull { it.id !in assignedDeviceIds }
                                ?: desiredQueue?.firstOrNull { it.id !in assignedDeviceIds }
                                ?: if (!effectiveStrict) devices.firstOrNull { it.id !in assignedDeviceIds } else null
                            if (candidate != null) {
                                assignedDeviceIds.add(candidate.id)
                            }
                            candidate
                        }
                    }
                    if (devToAssign != null) {
                        val desiredIso = preferredCountryOverride?.isoAlpha2
                            ?: IdentityCountry.fromNameOrCode(devToAssign.personaCountry).isoAlpha2
                        applyLiveNodeToVm(devToAssign, node, desiredIso, sharedNode = false)
                    }
                }

                val (hostIp, _) = VmProxyHealthService.verifyDirectHostIp()
                coroutineScope {
                    devicesByDesiredIso.entries.map { (iso, isoDevices) ->
                        async {
                            val needed = isoDevices.size
                            val bucket = poolByCountry.getOrPut(iso) { mutableListOf() }

                            // 1. ZERO-WAIT INSTANT CONNECT: immediately assign any recently verified cached nodes!
                            val warmAll = BackgroundProxyPingPool.getTopNodesForCountry(
                                countryIso = iso,
                                excludeExitIps = existingOtherIps
                            )
                            if (warmAll.size < 10) {
                                BackgroundProxyPingPool.warmCountryUrgent(iso)
                            }
                            val instantReady = warmAll.filter {
                                BackgroundProxyPingPool.isNodeFreshForInstantUse(it)
                            }.take(needed + 2)
                            instantReady.forEach { ready ->
                                synchronized(bucket) { bucket.add(ready) }
                                tryProgressiveAssign(iso, ready)
                            }

                            // 2. For any leftover VMs without a fresh cached node, softly verify stale persisted nodes in parallel
                            val afterInstantNeeded = synchronized(assignLock) {
                                isoDevices.count { it.id !in assignedDeviceIds }
                            }
                            val warmStale = if (afterInstantNeeded > 0) {
                                warmAll.filterNot { node ->
                                    instantReady.any { it.exitIp == node.exitIp }
                                }.take(afterInstantNeeded + 6)
                            } else emptyList()
                            val liveWarm = if (warmStale.isNotEmpty()) {
                                coroutineScope {
                                    warmStale.map { cached ->
                                        async {
                                            val check = VmProxyHealthService.verifyProxy(
                                                endpoint = cached.endpoint,
                                                blockedDirectIp = hostIp
                                            )
                                            if (check.success && check.exitIp.isNotBlank()) {
                                                val merged = check.copy(
                                                    countryCode = check.countryCode.ifBlank { cached.countryCode },
                                                    countryName = check.countryName.ifBlank { cached.countryName },
                                                    city = check.city.ifBlank { cached.city },
                                                    timeZoneId = check.timeZoneId.ifBlank { cached.timeZoneId },
                                                    latitude = check.latitude ?: cached.latitude,
                                                    longitude = check.longitude ?: cached.longitude,
                                                    throughputMbps = cached.throughputMbps
                                                )
                                                val enriched = if (merged.timeZoneId.isBlank() || merged.countryCode.isBlank()) {
                                                    VmProxyHealthService.enrichGeoForIp(merged)
                                                } else {
                                                    merged
                                                }
                                                synchronized(bucket) { bucket.add(enriched) }
                                                tryProgressiveAssign(iso, enriched)
                                                enriched
                                            } else {
                                                val isHard = check.error.contains("refused", ignoreCase = true) ||
                                                    check.error.contains("blocklisted", ignoreCase = true) ||
                                                    check.error.contains("Transparent", ignoreCase = true)
                                                BackgroundProxyPingPool.markNodeFailed(cached.endpoint.host, cached.endpoint.port, hardDrop = isHard)
                                                null
                                            }
                                        }
                                    }.awaitAll().filterNotNull()
                                }
                            } else emptyList()

                            if (liveWarm.isNotEmpty()) {
                                BackgroundProxyPingPool.recordVerifiedNodes(liveWarm)
                            }

                            // 2. Fetch fresh country nodes fast (no blocking Mbps probe) & assign progressively!
                            val stillNeeded = synchronized(assignLock) {
                                isoDevices.count { it.id !in assignedDeviceIds }
                            }
                            if (stillNeeded > 0) {
                                val excludeIps = synchronized(assignLock) { usedExitIps.toSet() }
                                val fresh = VmProxyHealthService.findWorkingUniqueProxies(
                                    neededCount = stillNeeded.coerceAtLeast(1) + 2,
                                    preferredCountryCode = iso,
                                    excludedExitIps = excludeIps,
                                    strictCountryOnly = effectiveStrict,
                                    measureSpeed = false,
                                    onNodeVerified = { verifiedNode ->
                                        synchronized(bucket) { bucket.add(verifiedNode) }
                                        viewModelScope.launch {
                                            tryProgressiveAssign(iso, verifiedNode)
                                        }
                                    }
                                )
                                if (fresh.isNotEmpty()) {
                                    BackgroundProxyPingPool.recordVerifiedNodes(fresh)
                                    fresh.forEach { node ->
                                        synchronized(bucket) {
                                            if (bucket.none { it.exitIp == node.exitIp }) {
                                                bucket.add(node)
                                            }
                                        }
                                        tryProgressiveAssign(iso, node)
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }

                // 3. Reuse verified same-country nodes for any leftover VMs when strict lock has fewer unique IPs than VMs
                val remainingAfterFirstPass = synchronized(assignLock) {
                    devices.filter { it.id !in assignedDeviceIds }
                }
                if (remainingAfterFirstPass.isNotEmpty()) {
                    val mergedPools = LinkedHashMap<String, List<VerifiedIpResult>>()
                    poolByCountry.forEach { (iso, list) ->
                        mergedPools[iso] = synchronized(list) {
                            list.distinctBy { it.exitIp }.sortedWith(BackgroundProxyPingPool.anonymityFirstComparator)
                        }
                    }
                    if (!effectiveStrict) {
                        val alreadyFound = synchronized(assignLock) { usedExitIps.toSet() }
                        val extraGlobal = VmProxyHealthService.findWorkingUniqueProxies(
                            neededCount = remainingAfterFirstPass.size,
                            preferredCountryCode = null,
                            excludedExitIps = alreadyFound,
                            strictCountryOnly = false,
                            measureSpeed = false
                        )
                        if (extraGlobal.isNotEmpty()) {
                            BackgroundProxyPingPool.recordVerifiedNodes(extraGlobal)
                            mergedPools["*"] = extraGlobal
                        }
                    }
                    val fallbackAllocations = allocateProxiesForDevices(
                        devices = remainingAfterFirstPass,
                        poolByCountry = mergedPools,
                        preferredOverrideIso = preferredCountryOverride?.isoAlpha2,
                        strictCountryOnly = effectiveStrict
                    )
                    remainingAfterFirstPass.forEach { dev ->
                        val desiredIso = preferredCountryOverride?.isoAlpha2
                            ?: IdentityCountry.fromNameOrCode(dev.personaCountry).isoAlpha2
                        val alloc = fallbackAllocations[dev.id]
                        if (alloc != null) {
                            val claimed = synchronized(assignLock) { assignedDeviceIds.add(dev.id) }
                            if (claimed) {
                                applyLiveNodeToVm(dev, alloc.result, desiredIso, sharedNode = alloc.sharedCountryNode)
                            }
                        } else {
                            val stillUnassigned = synchronized(assignLock) { dev.id !in assignedDeviceIds }
                            if (stillUnassigned) {
                                LiveExitGeoRegistry.clearVm(dev.id)
                                LiveVmProxyEndpointRegistry.clear(dev.id)
                                consecutiveProbeFailures.remove(dev.id)
                                repository.updateVm(
                                    dev.copy(
                                        vpnEnabled = false,
                                        vpnHost = "",
                                        vpnPort = 0,
                                        vpnUsername = "",
                                        vpnPassword = "",
                                        vpnExitIp = "",
                                        vpnExitCountry = "",
                                        vpnLatencyMs = 0,
                                        vpnStatusLabel = if (effectiveStrict) "Gate ON · Waiting $desiredIso" else "Direct Host IP"
                                    )
                                )
                            }
                        }
                    }
                }

                val assignedCount = assignedCounter.get()
                val countryMatchCount = countryMatchCounter.get()
                val sharedReuseCount = sharedReuseCounter.get()
                val unassignedCount = (devices.size - assignedCount).coerceAtLeast(0)
                val summary = when {
                    assignedCount == 0 && effectiveStrict ->
                        "0 live $countryBanner nodes responded — Real-IP Kill-Switch kept all ${devices.size} VMs protected. Tap Retry or Open-Source VPN."
                    assignedCount == 0 ->
                        "0 public proxies responded — tap Retry, Open-Source VPN, or Allow Direct IP."
                    unassignedCount > 0 ->
                        "Connected $countryMatchCount/$assignedCount $countryBanner IPs ($unassignedCount waiting · Kill-Switch ON)"
                    sharedReuseCount > 0 ->
                        "$countryBanner Lock: $assignedCount/${devices.size} live ($countryMatchCount match, ${assignedCount - sharedReuseCount} unique IPs)"
                    else ->
                        "Connected $assignedCount/${devices.size} unique $countryBanner VPN IPs"
                }
                multiSessionFlow.update {
                    it.copy(
                        isVpnOperationBusy = false,
                        vpnOperationStatus = summary,
                        pendingGateUrl = if (assignedCount > 0 && unassignedCount == 0) null else it.pendingGateUrl
                    )
                }
                showSnackbar(summary)
            } finally {
                BackgroundProxyPingPool.setPausedForInteractiveConnect(false)
            }
        }
    }

    fun enableOrbotMultiCircuitVpn() {
        val runningIds = multiSessionFlow.value.runningVmIds
        if (runningIds.isEmpty()) return
        viewModelScope.launch {
            multiSessionFlow.update {
                it.copy(
                    isVpnOperationBusy = true,
                    vpnOperationStatus = "Connecting ${runningIds.size} isolated Tor circuits via Orbot (127.0.0.1:9050)..."
                )
            }
            val nonce = System.currentTimeMillis() % 100_000L
            val results = coroutineScope {
                runningIds.map { vmId ->
                    async {
                        val existing = uiState.value.devices.find { it.id == vmId } ?: dao.getDeviceById(vmId)
                            ?: return@async false
                        val userToken = "ds_vm_${vmId}_$nonce"
                        val passToken = "tor_${vmId}"
                        val endpoint = ParsedProxyEndpoint(
                            protocol = VmVpnProtocol.ORBOT_TOR,
                            host = "127.0.0.1",
                            port = 9050,
                            username = userToken,
                            password = passToken
                        )
                        val res = VmProxyHealthService.verifyProxyWithGeo(endpoint)
                        if (res.success) {
                            LiveExitGeoRegistry.recordVerifiedResult(vmId, res)
                            LiveVmProxyEndpointRegistry.record(vmId, endpoint, res.exitIp)
                        } else {
                            LiveExitGeoRegistry.clearVm(vmId)
                            LiveVmProxyEndpointRegistry.clear(vmId)
                        }
                        repository.updateVm(
                            existing.copy(
                                vpnEnabled = res.success,
                                vpnProtocol = VmVpnProtocol.ORBOT_TOR.key,
                                vpnHost = "127.0.0.1",
                                vpnPort = 9050,
                                vpnUsername = userToken,
                                vpnPassword = passToken,
                                vpnExitIp = if (res.success) res.exitIp else existing.vpnExitIp,
                                vpnExitCountry = if (res.success) res.countryCode else existing.vpnExitCountry,
                                vpnLatencyMs = res.latencyMs,
                                vpnStatusLabel = if (res.success) "Tor · ${res.exitIp}" else "Orbot offline (127.0.0.1:9050)"
                            )
                        )
                        res.success
                    }
                }.awaitAll()
            }
            val okCount = results.count { it }
            multiSessionFlow.update {
                it.copy(
                    isVpnOperationBusy = false,
                    vpnOperationStatus = if (okCount > 0) "Orbot Tor active on $okCount/${runningIds.size} VMs"
                    else "Orbot not detected on 127.0.0.1:9050 — start Orbot app or use Auto-Fetch"
                )
            }
            showSnackbar(
                if (okCount > 0) "Tor isolated exit IPs active on $okCount/${runningIds.size} VMs"
                else "Orbot not detected on 127.0.0.1:9050"
            )
        }
    }

    fun applyBulkProxiesToRunningVms(rawList: String, syncCountryToVpn: Boolean = false) {
        val parsed = ProxyParser.parseLines(rawList)
        if (parsed.isEmpty()) {
            showSnackbar("No valid proxies found. Use ip:port or socks5://user:pass@ip:port")
            return
        }
        val runningIds = multiSessionFlow.value.runningVmIds
        if (runningIds.isEmpty()) return
        vpnAssignJob?.cancel()
        vpnAssignJob = viewModelScope.launch {
            multiSessionFlow.update {
                it.copy(
                    isVpnOperationBusy = true,
                    vpnOperationStatus = "Assigning & testing ${parsed.size} proxies across ${runningIds.size} VMs..."
                )
            }
            val (hostIp, _) = VmProxyHealthService.verifyDirectHostIp()
            val okCount = coroutineScope {
                runningIds.mapIndexed { idx, vmId ->
                    async {
                        val existing = uiState.value.devices.find { it.id == vmId } ?: dao.getDeviceById(vmId)
                            ?: return@async false
                        val ep = parsed[idx % parsed.size]
                        val res = VmProxyHealthService.verifyProxyWithGeo(ep, blockedDirectIp = hostIp)
                        if (res.success) {
                            LiveExitGeoRegistry.recordVerifiedResult(vmId, res)
                            LiveVmProxyEndpointRegistry.record(vmId, ep, res.exitIp)
                            consecutiveProbeFailures[vmId] = 0
                        } else {
                            LiveExitGeoRegistry.clearVm(vmId)
                            LiveVmProxyEndpointRegistry.clear(vmId)
                        }
                        var updatedVm = existing.copy(
                            vpnEnabled = true,
                            vpnProtocol = ep.protocol.key,
                            vpnHost = ep.host,
                            vpnPort = ep.port,
                            vpnUsername = ep.username,
                            vpnPassword = ep.password,
                            vpnExitIp = if (res.success) res.exitIp else "",
                            vpnExitCountry = if (res.success) res.countryCode else "",
                            vpnLatencyMs = res.latencyMs,
                            vpnStatusLabel = if (res.success) "${ep.protocol.key} · ${res.exitIp}" else "Error: ${res.error.take(24)}"
                        )
                        if (res.success && syncCountryToVpn && res.countryCode.isNotBlank()) {
                            val matched = matchIdentityCountryByCode(res.countryCode)
                            if (matched != null) {
                                val fresh = VirtualIdentityCatalog.generateUniquePersona(seedOffset = idx * 7, country = matched)
                                updatedVm = updatedVm.copy(
                                    personaFirstName = fresh.firstName,
                                    personaLastName = fresh.lastName,
                                    personaUsername = fresh.username,
                                    personaEmail = fresh.email,
                                    personaPhone = fresh.phone,
                                    personaAddress = fresh.streetAddress,
                                    personaCity = fresh.city,
                                    personaState = fresh.state,
                                    personaPinCode = fresh.pinCode,
                                    personaCountry = fresh.country
                                )
                            }
                        }
                        repository.updateVm(updatedVm)
                        res.success
                    }
                }.awaitAll().count { it }
            }
            multiSessionFlow.update {
                it.copy(
                    isVpnOperationBusy = false,
                    vpnOperationStatus = "Verified $okCount/${runningIds.size} custom proxy tunnels"
                )
            }
            showSnackbar("Verified $okCount/${runningIds.size} proxy routes")
        }
    }

    fun disableAllMultiVpn() {
        vpnAssignJob?.cancel()
        val runningIds = multiSessionFlow.value.runningVmIds
        viewModelScope.launch {
            runningIds.forEach { vmId ->
                LiveExitGeoRegistry.clearVm(vmId)
                LiveVmProxyEndpointRegistry.clear(vmId)
                consecutiveProbeFailures.remove(vmId)
                failoverBackoffMs.remove(vmId)
                liveProxyMetrics.remove(vmId)
                val vm = uiState.value.devices.find { it.id == vmId } ?: dao.getDeviceById(vmId) ?: return@forEach
                repository.updateVm(vm.copy(vpnEnabled = false, vpnStatusLabel = "Direct"))
            }
            multiSessionFlow.update {
                it.copy(isVpnOperationBusy = false, vpnOperationStatus = "All devices using Direct Host IP")
            }
            showSnackbar("Disconnected per-VM proxies on ${runningIds.size} device(s)")
        }
    }

    fun connectOpenSourceVpn(
        provider: OpenSourceVpnProvider = OpenSourceVpnProvider.AUTO_ALL,
        countryCode: String = "AUTO",
        vpnBookPassword: String = ""
    ) {
        val ctx = getApplication<Application>()
        if (vpnBookPassword.isNotBlank()) {
            SystemVpnStateHolder.setVpnBookPassword(vpnBookPassword)
        }
        val strictLock = SystemVpnStateHolder.state.value.strictCountryLock
        val req = PendingVpnConnectRequest(
            provider = provider,
            countryCode = countryCode,
            vpnBookPassword = vpnBookPassword,
            strictCountryLock = strictLock
        )
        val prepIntent = runCatching { VpnService.prepare(ctx) }.getOrNull()
        if (prepIntent != null) {
            SystemVpnStateHolder.update {
                it.copy(
                    phase = SystemVpnPhase.CONNECTING,
                    provider = provider,
                    statusDetail = "Waiting for Android VPN permission consent..."
                )
            }
            _pendingVpnPermissionIntent.value = prepIntent to req
            return
        }
        DroidSpaceVpnService.startConnect(ctx, provider, countryCode, vpnBookPassword, strictLock)
        val lockText = if (strictLock && countryCode != "AUTO") " · Strict Lock" else ""
        showSnackbar("Connecting ${provider.shortLabel} (${if (countryCode == "AUTO") "Any Available Country" else "$countryCode$lockText"})...")
    }

    fun onVpnPermissionResult(granted: Boolean) {
        val pending = _pendingVpnPermissionIntent.value
        _pendingVpnPermissionIntent.value = null
        if (pending == null) return
        val req = pending.second
        if (granted) {
            DroidSpaceVpnService.startConnect(
                getApplication(),
                req.provider,
                req.countryCode,
                req.vpnBookPassword,
                req.strictCountryLock
            )
            showSnackbar("VPN consent granted — connecting ${req.provider.shortLabel}...")
        } else {
            SystemVpnStateHolder.update {
                it.copy(
                    phase = SystemVpnPhase.ERROR,
                    statusDetail = "Android VPN permission denied — tap Auto-Connect to grant permission"
                )
            }
            showSnackbar("Android VPN permission denied")
        }
    }

    fun disconnectOpenSourceVpn() {
        DroidSpaceVpnService.disconnect(getApplication())
        showSnackbar("Open-Source VPN tunnel disconnected")
    }

    fun setVpnBookPassword(password: String) {
        SystemVpnStateHolder.setVpnBookPassword(password)
    }

    fun saveCapturedPassword(vmId: Long, password: String, applyToAllRunning: Boolean = true) {
        val clean = password.trim()
        if (clean.isEmpty()) {
            showSnackbar("Type a password first to save")
            return
        }
        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession
        viewModelScope.launch {
            if (inMulti && applyToAllRunning && multiSessionFlow.value.syncAllEnabled) {
                val targets = targetIdsForAction(vmId)
                targets.forEach { id ->
                    val existing = uiState.value.devices.find { it.id == id } ?: dao.getDeviceById(id)
                    if (existing != null) {
                        repository.updateVm(existing.copy(personaPassword = clean))
                    }
                }
                multiSessionFlow.update { ms ->
                    val updated = ms.runtimes.mapValues { (id, rt) ->
                        if (id in targets) rt.copy(lastCapturedPassword = clean, workerActivity = "Saved password") else rt
                    }
                    ms.copy(runtimes = updated)
                }
                showSnackbar("Password saved across ${targets.size} device(s)")
            } else {
                val existing = uiState.value.devices.find { it.id == vmId } ?: dao.getDeviceById(vmId) ?: return@launch
                repository.updateVm(existing.copy(personaPassword = clean))
                runtimeState.update { it.copy(lastCapturedPassword = clean) }
                showSnackbar("Password saved for ${existing.name}")
            }
        }
    }

    fun openBrowserTab(vmId: Long, initialUrl: String = "https://duckduckgo.com") {
        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession
        val cleanTitle = initialUrl.removePrefix("https://").removePrefix("http://").substringBefore('/').take(18).ifBlank { "New Tab" }
        val newTabId = "tab_${tabCounter.getAndIncrement()}"

        if (!inMulti) {
            runtimeState.update { rt ->
                if (rt.browserTabs.size >= 6) return@update rt
                val nextTabs = rt.browserTabs + BrowserTabState(tabId = newTabId, title = cleanTitle, url = initialUrl)
                rt.copy(browserTabs = nextTabs, activeTabId = newTabId, browserUrl = initialUrl)
            }
            return
        }

        val ms = multiSessionFlow.value
        val targets = targetIdsForAction(vmId)
        multiSessionFlow.update { current ->
            val updated = current.runtimes.mapValues { (id, rt) ->
                if (id !in targets || rt.browserTabs.size >= 6) rt
                else {
                    val nextTabs = rt.browserTabs + BrowserTabState(tabId = newTabId, title = cleanTitle, url = initialUrl)
                    rt.copy(
                        browserTabs = nextTabs,
                        activeTabId = newTabId,
                        browserUrl = initialUrl,
                        workerActivity = "Opened Tab ${nextTabs.size}"
                    )
                }
            }
            current.copy(
                runtimes = updated,
                activeFieldKey = null,
                activeFieldSelector = null,
                activeFieldCategory = null
            )
        }
        if (ms.syncAllEnabled) {
            _syncEvents.tryEmit(MultiSyncCommand.OpenBrowserTab(sourceVmId = vmId, tabId = newTabId, url = initialUrl, title = cleanTitle))
        }
    }

    fun switchBrowserTab(vmId: Long, tabId: String) {
        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession
        if (!inMulti) {
            runtimeState.update { rt ->
                val target = rt.browserTabs.find { it.tabId == tabId } ?: return@update rt
                rt.copy(activeTabId = tabId, browserUrl = target.url)
            }
            return
        }

        val ms = multiSessionFlow.value
        val targets = targetIdsForAction(vmId)
        multiSessionFlow.update { current ->
            val updated = current.runtimes.mapValues { (id, rt) ->
                if (id !in targets) rt
                else {
                    val target = rt.browserTabs.find { it.tabId == tabId }
                    if (target != null) {
                        rt.copy(
                            activeTabId = tabId,
                            browserUrl = target.url,
                            workerActivity = "Tab: ${target.title}"
                        )
                    } else rt
                }
            }
            current.copy(
                runtimes = updated,
                activeFieldKey = null,
                activeFieldSelector = null,
                activeFieldCategory = null
            )
        }
        if (ms.syncAllEnabled) {
            _syncEvents.tryEmit(MultiSyncCommand.SwitchBrowserTab(sourceVmId = vmId, tabId = tabId))
        }
    }

    fun closeBrowserTab(vmId: Long, tabId: String) {
        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession
        if (!inMulti) {
            runtimeState.update { rt ->
                if (rt.browserTabs.size <= 1) return@update rt
                val remaining = rt.browserTabs.filterNot { it.tabId == tabId }
                val nextActive = if (rt.activeTabId == tabId) remaining.last() else remaining.find { it.tabId == rt.activeTabId } ?: remaining.last()
                rt.copy(browserTabs = remaining, activeTabId = nextActive.tabId, browserUrl = nextActive.url)
            }
            return
        }

        val ms = multiSessionFlow.value
        val targets = targetIdsForAction(vmId)
        multiSessionFlow.update { current ->
            val updated = current.runtimes.mapValues { (id, rt) ->
                if (id !in targets || rt.browserTabs.size <= 1) rt
                else {
                    val remaining = rt.browserTabs.filterNot { it.tabId == tabId }
                    val nextActive = if (rt.activeTabId == tabId) remaining.last() else remaining.find { it.tabId == rt.activeTabId } ?: remaining.last()
                    rt.copy(browserTabs = remaining, activeTabId = nextActive.tabId, browserUrl = nextActive.url)
                }
            }
            current.copy(runtimes = updated)
        }
        if (ms.syncAllEnabled) {
            _syncEvents.tryEmit(MultiSyncCommand.CloseBrowserTab(sourceVmId = vmId, tabId = tabId))
        }
    }

    fun setVmIdentityCountry(vmId: Long, country: IdentityCountry, applyToAllRunning: Boolean = false) {
        val inMulti = runtimeState.value.route is AppScreenRoute.MultiVmSession
        viewModelScope.launch {
            val targetIds = if (inMulti && applyToAllRunning) {
                multiSessionFlow.value.runningVmIds
            } else {
                listOf(vmId)
            }
            targetIds.forEachIndexed { idx, id ->
                val existing = uiState.value.devices.find { it.id == id } ?: dao.getDeviceById(id) ?: return@forEachIndexed
                val fresh = VirtualIdentityCatalog.generateUniquePersona(seedOffset = idx * 7, country = country)
                repository.updateVm(
                    existing.copy(
                        personaFirstName = fresh.firstName,
                        personaLastName = fresh.lastName,
                        personaUsername = fresh.username,
                        personaEmail = fresh.email,
                        personaPhone = fresh.phone,
                        personaAddress = fresh.streetAddress,
                        personaCity = fresh.city,
                        personaState = fresh.state,
                        personaPinCode = fresh.pinCode,
                        personaCountry = fresh.country,
                        personaDob = fresh.dob,
                        personaGender = fresh.gender,
                        personaPassword = fresh.defaultPassword
                    )
                )
            }
            BackgroundProxyPingPool.warmCountryUrgent(country.isoAlpha2)
            val warmReady = BackgroundProxyPingPool.getTopNodesForCountry(country.isoAlpha2).size
            showSnackbar(
                if (warmReady > 0) "${country.displayName} (${country.code}) — instant connect from $warmReady warm nodes"
                else if (targetIds.size > 1) "${country.displayName} (${country.defaultTimeZoneId}) — securing ${country.code} VPN IPs..."
                else "${country.displayName} (${country.defaultTimeZoneId}) — securing ${country.code} IP..."
            )
            launchUniqueVpnAssignment(
                targetIds = targetIds,
                preferredCountryOverride = country,
                syncCountryToVpn = false,
                strictCountryLock = true
            )
        }
    }

    fun triggerSmartAutoFillAll(sourceVmId: Long = multiSessionFlow.value.focusedVmId ?: -1L) {
        val ms = multiSessionFlow.value
        val devsById = uiState.value.devices.associateBy { it.id }
        val focusedId = ms.focusedVmId ?: sourceVmId
        val activeTab = ms.runtimes[focusedId]?.activeTabId
        val targets = if (ms.syncAllEnabled) {
            ms.runningVmIds.filter { ms.runtimes[it]?.workerStatus != WorkerStatus.PAUSED }
        } else {
            listOf(focusedId)
        }
        enqueueSyncedTargets(
            command = MultiSyncCommand.SmartAutoFillForm(
                sourceVmId = focusedId,
                includeFrontVm = true,
                tabId = activeTab
            ),
            targets = targets,
            immediateVmId = focusedId,
            pendingLabelForVm = { "Smart Fill" },
            doneLabelForVm = { id ->
                val dev = devsById[id]
                if (dev != null) "Filled (${dev.personaCountry}): ${dev.personaFirstName}" else "Form auto-filled"
            }
        )
        showSnackbar("Smart Auto-Fill + Auto-Select scheduled for ${targets.size} device(s)")
    }

    fun shuffleVmPersona(vmId: Long) {
        viewModelScope.launch {
            val existing = uiState.value.devices.find { it.id == vmId } ?: dao.getDeviceById(vmId) ?: return@launch
            val country = IdentityCountry.fromNameOrCode(existing.personaCountry)
            val fresh = VirtualIdentityCatalog.generateUniquePersona(country = country)
            repository.updateVm(
                existing.copy(
                    personaFirstName = fresh.firstName,
                    personaLastName = fresh.lastName,
                    personaUsername = fresh.username,
                    personaEmail = fresh.email,
                    personaPhone = fresh.phone,
                    personaAddress = fresh.streetAddress,
                    personaCity = fresh.city,
                    personaState = fresh.state,
                    personaPinCode = fresh.pinCode,
                    personaCountry = fresh.country,
                    personaDob = fresh.dob,
                    personaGender = fresh.gender,
                    personaPassword = fresh.defaultPassword
                )
            )
            showSnackbar("New ${country.displayName} Persona: ${fresh.firstName} ${fresh.lastName}")
        }
    }

    fun setFocusedMultiVm(vmId: Long?) {
        val ms = multiSessionFlow.value
        val resolved = vmId ?: ms.runningVmIds.firstOrNull()
        multiSessionFlow.update { it.copy(focusedVmId = resolved, masterVmId = resolved ?: it.masterVmId) }
    }

    fun emitBrowserSync(command: MultiSyncCommand) {
        val ms = multiSessionFlow.value
        if (!ms.syncAllEnabled) return
        val devsById = uiState.value.devices.associateBy { it.id }

        if (command.sourceVmId > 0L) {
            multiSessionFlow.update { current ->
                current.copy(masterVmId = command.sourceVmId)
            }
        }

        // Scrolling and tab commands stay immediate so layout state remains instant
        if (command is MultiSyncCommand.BrowserScroll ||
            command is MultiSyncCommand.OpenBrowserTab ||
            command is MultiSyncCommand.SwitchBrowserTab ||
            command is MultiSyncCommand.CloseBrowserTab
        ) {
            _syncEvents.tryEmit(command)
            return
        }

        val targets = ms.runningVmIds.filter {
            it != command.sourceVmId && ms.runtimes[it]?.workerStatus != WorkerStatus.PAUSED
        }

        // Update source VM status immediately so user sees feedback on front row
        if (command.sourceVmId > 0L) {
            multiSessionFlow.update { current ->
                val rt = current.runtimes[command.sourceVmId] ?: return@update current
                val sourceActivity = when (command) {
                    is MultiSyncCommand.NavigateUrl -> "Synced -> ${command.url.removePrefix("https://").removePrefix("http://").take(26)}"
                    is MultiSyncCommand.BrowserReload -> "Reloaded page"
                    is MultiSyncCommand.BrowserWipe -> "Wiped browser ID"
                    is MultiSyncCommand.BrowserTap -> {
                        val txt = command.targetText.take(14).takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                        "Tapped web$txt"
                    }
                    is MultiSyncCommand.SmartInputSync -> "${command.category.label}: ${if (command.category == FormFieldCategory.PASSWORD) "••••••" else command.rawValue.take(18)}"
                    is MultiSyncCommand.SmartChoiceSync -> if (command.isCheckboxOrRadio) "Toggle checkbox" else "Select option"
                    is MultiSyncCommand.FormSubmitSync -> "Submitted form"
                    else -> rt.workerActivity
                }
                current.copy(
                    runtimes = current.runtimes + (command.sourceVmId to rt.copy(
                        workerStatus = if (rt.workerStatus == WorkerStatus.PAUSED) WorkerStatus.PAUSED else WorkerStatus.WORKING,
                        workerError = null,
                        workerActivity = sourceActivity
                    ))
                )
            }
        }

        if (targets.isEmpty()) return

        val pendingLabel: String = when (command) {
            is MultiSyncCommand.NavigateUrl -> "Open ${command.url.removePrefix("https://").removePrefix("http://").take(16)}"
            is MultiSyncCommand.BrowserBack -> "Back"
            is MultiSyncCommand.BrowserReload -> "Reload"
            is MultiSyncCommand.BrowserWipe -> "Wipe ID"
            is MultiSyncCommand.BrowserTap -> {
                val txt = command.targetText.take(12).takeIf { it.isNotBlank() }?.let { " '$it'" } ?: ""
                "Tap$txt"
            }
            is MultiSyncCommand.SmartInputSync -> "Type ${command.category.label}"
            is MultiSyncCommand.SmartAutoFillForm -> "Auto-Fill"
            is MultiSyncCommand.SmartChoiceSync -> if (command.isCheckboxOrRadio) "Toggle box" else "Select item"
            is MultiSyncCommand.FormSubmitSync -> "Submit form"
            else -> "Sync"
        }

        enqueueSyncedTargets(
            command = command,
            targets = targets,
            immediateVmId = null,
            pendingLabelForVm = { pendingLabel },
            doneLabelForVm = { id ->
                val vm = devsById[id]
                when (command) {
                    is MultiSyncCommand.NavigateUrl -> "Synced -> ${command.url.removePrefix("https://").removePrefix("http://").take(24)}"
                    is MultiSyncCommand.BrowserBack -> "Navigated Back"
                    is MultiSyncCommand.BrowserReload -> "Reloaded page"
                    is MultiSyncCommand.BrowserWipe -> "Wiped browser ID"
                    is MultiSyncCommand.BrowserTap -> "Synced tap @ web"
                    is MultiSyncCommand.SmartInputSync -> {
                        val applied = if (vm != null) {
                            VirtualIdentityCatalog.resolveSyncedInputValue(
                                targetVm = vm,
                                sourceVmId = command.sourceVmId,
                                category = command.category,
                                rawTypedValue = command.rawValue,
                                syncMode = multiSessionFlow.value.syncInputMode,
                                perFieldUniqueOverride = command.overrideUnique
                            )
                        } else command.rawValue
                        val preview = if (command.category == FormFieldCategory.PASSWORD) "••••••" else applied.take(18)
                        "${command.category.label}: $preview"
                    }
                    is MultiSyncCommand.SmartAutoFillForm ->
                        if (vm != null) "Filled: ${vm.personaFirstName} · ${vm.personaEmail.take(15)}" else "Form auto-filled"
                    is MultiSyncCommand.SmartChoiceSync ->
                        if (command.isCheckboxOrRadio) "Synced checkbox" else "Selected: ${command.selectedValue.take(16)}"
                    is MultiSyncCommand.FormSubmitSync -> "Submitted form"
                    else -> "Synced"
                }
            }
        )
    }

    fun multiBroadcastUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return
        val resolved = when {
            trimmed.startsWith("https://") || trimmed.startsWith("http://") -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://duckduckgo.com/?q=${java.net.URLEncoder.encode(trimmed, "UTF-8")}"
        }
        val browserIds = setOf(
            VirtualAppId.BROWSER_CHROME,
            VirtualAppId.BROWSER_SAMSUNG,
            VirtualAppId.BROWSER_FIREFOX,
            VirtualAppId.BROWSER_BRAVE
        )
        val cleanLabel = resolved.removePrefix("https://").removePrefix("http://").take(26)
        val tabLabel = resolved.removePrefix("https://").removePrefix("http://").substringBefore('/').take(18).ifBlank { "Web" }
        multiSessionFlow.update { ms ->
            val updated = ms.runtimes.mapValues { (_, rt) ->
                if (rt.workerStatus == WorkerStatus.PAUSED) return@mapValues rt
                val targetApp = if (rt.openAppId in browserIds) rt.openAppId!! else VirtualAppId.BROWSER_CHROME
                val recents = (listOf(targetApp) + rt.recentApps.filterNot { it == targetApp }).take(6)
                val nextTabs = rt.browserTabs.map { t ->
                    if (t.tabId == rt.activeTabId) t.copy(url = resolved, title = tabLabel) else t
                }
                rt.copy(
                    openAppId = targetApp,
                    recentApps = recents,
                    browserUrl = resolved,
                    browserTabs = nextTabs,
                    showAppDrawer = false,
                    showRecentsOverlay = false,
                    showQuickSettings = false,
                    isLocked = false,
                    workerStatus = WorkerStatus.WORKING,
                    workerError = null,
                    workerActivity = "Opening $cleanLabel"
                )
            }
            val sysConnected = SystemVpnStateHolder.state.value.isConnected
            val needsGateRemember = !ms.allowDirectHostIp && !sysConnected && ms.runningVmIds.any { id ->
                uiState.value.devices.find { it.id == id }?.hasActiveVpnRoute != true
            }
            ms.copy(
                runtimes = updated,
                pendingGateUrl = if (needsGateRemember) resolved else null
            )
        }
        val msAfter = multiSessionFlow.value
        val activeTargets = msAfter.runningVmIds.filter { msAfter.runtimes[it]?.workerStatus != WorkerStatus.PAUSED }
        val frontId = msAfter.focusedVmId?.takeIf { it in activeTargets } ?: activeTargets.firstOrNull()
        enqueueSyncedTargets(
            command = MultiSyncCommand.NavigateUrl(sourceVmId = -1L, url = resolved),
            targets = activeTargets,
            immediateVmId = frontId,
            pendingLabelForVm = { "Load $tabLabel" },
            doneLabelForVm = { "Opening $cleanLabel" }
        )
    }

    private fun clearAllVmActionQueues() {
        vmQueueJobs.values.forEach { it.cancel() }
        vmQueueJobs.clear()
        vmActionQueues.values.forEach { it.close() }
        vmActionQueues.clear()
        inputSyncDebounceJobs.values.forEach { it.cancel() }
        inputSyncDebounceJobs.clear()
    }

    private fun removeVmActionQueue(vmId: Long) {
        vmQueueJobs.remove(vmId)?.cancel()
        vmActionQueues.remove(vmId)?.close()
    }

    private fun ensureVmQueue(vmId: Long): Channel<QueuedVmCommand> {
        vmActionQueues[vmId]?.let { existing ->
            if (vmQueueJobs[vmId]?.isActive == true) return existing
        }
        val channel = Channel<QueuedVmCommand>(Channel.UNLIMITED)
        vmActionQueues[vmId] = channel
        vmQueueJobs[vmId] = viewModelScope.launch {
            for (item in channel) {
                var remainingMs = item.delayMs
                while (remainingMs > 0L) {
                    val msState = multiSessionFlow.value
                    if (msState.syncDelayPreset == SyncDelayPreset.INSTANT) break
                    val rt = msState.runtimes[vmId] ?: break
                    if (rt.workerStatus == WorkerStatus.PAUSED) break
                    val secsStr = String.format(java.util.Locale.US, "%.1fs", remainingMs / 1000f)
                    multiSessionFlow.update { cur ->
                        val curRt = cur.runtimes[vmId] ?: return@update cur
                        if (curRt.workerStatus == WorkerStatus.PAUSED) cur
                        else cur.copy(
                            runtimes = cur.runtimes + (vmId to curRt.copy(
                                workerStatus = WorkerStatus.WORKING,
                                workerActivity = "Wait $secsStr · ${item.pendingLabel}"
                            ))
                        )
                    }
                    val step = minOf(remainingMs, 500L)
                    delay(step)
                    remainingMs -= step
                }
                val latestMs = multiSessionFlow.value
                val latestRt = latestMs.runtimes[vmId]
                if (latestRt != null && latestRt.workerStatus != WorkerStatus.PAUSED) {
                    _syncEvents.tryEmit(item.command.withTargetVm(vmId))
                    multiSessionFlow.update { cur ->
                        val curRt = cur.runtimes[vmId] ?: return@update cur
                        if (curRt.workerStatus == WorkerStatus.PAUSED) cur
                        else cur.copy(
                            runtimes = cur.runtimes + (vmId to curRt.copy(
                                workerStatus = WorkerStatus.WORKING,
                                workerError = null,
                                workerActivity = item.doneLabel
                            ))
                        )
                    }
                }
            }
        }
        return channel
    }

    private fun enqueueSyncedTargets(
        command: MultiSyncCommand,
        targets: List<Long>,
        immediateVmId: Long?,
        pendingLabelForVm: (Long) -> String,
        doneLabelForVm: (Long) -> String
    ) {
        val ms = multiSessionFlow.value
        val preset = ms.syncDelayPreset

        if (immediateVmId != null && immediateVmId in targets) {
            val doneLabel = doneLabelForVm(immediateVmId)
            _syncEvents.tryEmit(command.withTargetVm(immediateVmId))
            multiSessionFlow.update { cur ->
                val curRt = cur.runtimes[immediateVmId] ?: return@update cur
                cur.copy(
                    runtimes = cur.runtimes + (immediateVmId to curRt.copy(
                        workerStatus = WorkerStatus.WORKING,
                        workerError = null,
                        workerActivity = doneLabel
                    ))
                )
            }
        }

        val queuedTargets = if (immediateVmId != null) targets.filterNot { it == immediateVmId } else targets
        if (queuedTargets.isEmpty()) return

        if (preset == SyncDelayPreset.INSTANT) {
            queuedTargets.forEach { vmId ->
                _syncEvents.tryEmit(command.withTargetVm(vmId))
                multiSessionFlow.update { cur ->
                    val curRt = cur.runtimes[vmId] ?: return@update cur
                    cur.copy(
                        runtimes = cur.runtimes + (vmId to curRt.copy(
                            workerStatus = WorkerStatus.WORKING,
                            workerError = null,
                            workerActivity = doneLabelForVm(vmId)
                        ))
                    )
                }
            }
            return
        }

        val waveSalt = Random.nextInt(queuedTargets.size.coerceAtLeast(1))
        queuedTargets.forEachIndexed { rank, vmId ->
            val delayMs = computeRandomVmDelayMs(preset, rank, queuedTargets.size, waveSalt)
            val pending = pendingLabelForVm(vmId)
            val done = doneLabelForVm(vmId)
            val secsStr = String.format(java.util.Locale.US, "%.1fs", delayMs / 1000f)
            multiSessionFlow.update { cur ->
                val curRt = cur.runtimes[vmId] ?: return@update cur
                if (curRt.workerStatus == WorkerStatus.PAUSED) cur
                else cur.copy(
                    runtimes = cur.runtimes + (vmId to curRt.copy(
                        workerStatus = WorkerStatus.WORKING,
                        workerError = null,
                        workerActivity = "Queued $secsStr · $pending"
                    ))
                )
            }
            ensureVmQueue(vmId).trySend(
                QueuedVmCommand(
                    command = command,
                    delayMs = delayMs,
                    pendingLabel = pending,
                    doneLabel = done
                )
            )
        }
    }

    private fun targetIdsForAction(sourceVmId: Long): Set<Long> {
        val ms = multiSessionFlow.value
        return if (ms.syncAllEnabled) {
            ms.runningVmIds.filter { ms.runtimes[it]?.workerStatus != WorkerStatus.PAUSED }.toSet()
        } else {
            if (ms.runtimes[sourceVmId]?.workerStatus == WorkerStatus.PAUSED) emptySet() else setOf(sourceVmId)
        }
    }

    private inline fun updateTargetRuntimes(sourceVmId: Long, crossinline transform: (RuntimeOsState) -> RuntimeOsState) {
        multiSessionFlow.update { ms ->
            val targets = if (ms.syncAllEnabled) {
                ms.runningVmIds.filter { ms.runtimes[it]?.workerStatus != WorkerStatus.PAUSED }.toSet()
            } else {
                setOf(sourceVmId)
            }
            val updated = ms.runtimes.mapValues { (id, rt) ->
                if (id in targets) transform(rt) else rt
            }
            ms.copy(masterVmId = sourceVmId, runtimes = updated)
        }
    }

    fun multiLaunchApp(sourceVmId: Long, appId: VirtualAppId) {
        val appName = VirtualAppCatalog.specFor(appId).name
        updateTargetRuntimes(sourceVmId) { rt ->
            val updatedRecents = (listOf(appId) + rt.recentApps.filterNot { it == appId }).take(6)
            rt.copy(
                openAppId = appId,
                openCustomApp = null,
                recentApps = updatedRecents,
                showAppDrawer = false,
                showRecentsOverlay = false,
                showQuickSettings = false,
                workerStatus = WorkerStatus.WORKING,
                workerError = null,
                workerActivity = "Running $appName"
            )
        }
    }

    fun multiVirtualHome(sourceVmId: Long) {
        updateTargetRuntimes(sourceVmId) { rt ->
            rt.copy(
                openAppId = null,
                openCustomApp = null,
                showAppDrawer = false,
                showRecentsOverlay = false,
                showQuickSettings = false,
                workerStatus = WorkerStatus.IDLE,
                workerActivity = "Home Screen"
            )
        }
    }

    fun multiVirtualBack(sourceVmId: Long): Boolean {
        val ms = multiSessionFlow.value
        val sourceRt = ms.runtimes[sourceVmId] ?: return false
        val anyOpen = sourceRt.showQuickSettings ||
            sourceRt.showRecentsOverlay ||
            sourceRt.showAppDrawer ||
            sourceRt.openCustomApp != null ||
            sourceRt.openAppId != null
        if (!anyOpen) return false
        updateTargetRuntimes(sourceVmId) { rt ->
            when {
                rt.showQuickSettings -> rt.copy(showQuickSettings = false)
                rt.showRecentsOverlay -> rt.copy(showRecentsOverlay = false)
                rt.showAppDrawer -> rt.copy(showAppDrawer = false)
                rt.openCustomApp != null -> rt.copy(openCustomApp = null, workerStatus = WorkerStatus.IDLE, workerActivity = "Home Screen")
                rt.openAppId == VirtualAppId.FILES && rt.currentFilesPath != "/" -> {
                    val parent = rt.currentFilesPath.substringBeforeLast('/').ifEmpty { "/" }
                    rt.copy(currentFilesPath = parent, workerActivity = "Files: $parent")
                }
                rt.openAppId != null -> rt.copy(openAppId = null, workerStatus = WorkerStatus.IDLE, workerActivity = "Home Screen")
                else -> rt
            }
        }
        return true
    }

    fun multiToggleAppDrawer(sourceVmId: Long, show: Boolean) {
        updateTargetRuntimes(sourceVmId) { it.copy(showAppDrawer = show, showRecentsOverlay = false, showQuickSettings = false) }
    }

    fun multiToggleRecents(sourceVmId: Long) {
        updateTargetRuntimes(sourceVmId) { it.copy(showRecentsOverlay = !it.showRecentsOverlay, showAppDrawer = false, showQuickSettings = false) }
    }

    fun multiCloseRecentApp(sourceVmId: Long, appId: VirtualAppId) {
        updateTargetRuntimes(sourceVmId) { rt ->
            rt.copy(
                openAppId = if (rt.openAppId == appId) null else rt.openAppId,
                recentApps = rt.recentApps.filterNot { it == appId }
            )
        }
    }

    fun multiClearAllRecents(sourceVmId: Long) {
        updateTargetRuntimes(sourceVmId) {
            it.copy(
                openAppId = null,
                openCustomApp = null,
                recentApps = emptyList(),
                showRecentsOverlay = false,
                workerStatus = WorkerStatus.IDLE,
                workerActivity = "Cleared Tasks"
            )
        }
    }

    fun multiRebootSingleVm(vmId: Long) {
        val dev = uiState.value.devices.find { it.id == vmId } ?: return
        viewModelScope.launch {
            multiSessionFlow.update { ms ->
                val cur = ms.runtimes[vmId] ?: return@update ms
                ms.copy(
                    runtimes = ms.runtimes + (vmId to cur.copy(
                        bootPhase = BootPhase.BOOTING,
                        bootProgress = 0.25f,
                        bootStatusText = "Rebooting ${dev.manufacturer} ${dev.deviceModel}...",
                        openAppId = null,
                        openCustomApp = null,
                        showAppDrawer = false,
                        showRecentsOverlay = false,
                        showQuickSettings = false,
                        workerStatus = WorkerStatus.WORKING,
                        workerError = null,
                        workerActivity = "Rebooting..."
                    ))
                )
            }
            delay(420L)
            repository.markVmBooted(dev)
            multiSessionFlow.update { ms ->
                val cur = ms.runtimes[vmId] ?: return@update ms
                ms.copy(
                    runtimes = ms.runtimes + (vmId to cur.copy(
                        bootPhase = BootPhase.RUNNING,
                        bootProgress = 1f,
                        bootStatusText = "Synced & Ready",
                        workerStatus = WorkerStatus.WORKING,
                        workerActivity = "Rebooted · Home Ready"
                    ))
                )
            }
            showSnackbar("Rebooted ${dev.name}")
        }
    }

    fun multiToggleQuickSettings(sourceVmId: Long, show: Boolean? = null) {
        updateTargetRuntimes(sourceVmId) { rt ->
            rt.copy(showQuickSettings = show ?: !rt.showQuickSettings, showAppDrawer = false, showRecentsOverlay = false)
        }
    }

    fun multiUnlockDevice(sourceVmId: Long) {
        updateTargetRuntimes(sourceVmId) { it.copy(isLocked = false, workerStatus = WorkerStatus.IDLE, workerActivity = "Unlocked") }
    }

    fun multiLockDevice(sourceVmId: Long) {
        updateTargetRuntimes(sourceVmId) { it.copy(isLocked = true, showQuickSettings = false, showRecentsOverlay = false, showAppDrawer = false, workerActivity = "Screen Locked") }
    }

    fun multiToggleWifi(sourceVmId: Long) {
        updateTargetRuntimes(sourceVmId) { it.copy(virtualWifiOn = !it.virtualWifiOn) }
    }

    fun multiToggleData(sourceVmId: Long) {
        updateTargetRuntimes(sourceVmId) { it.copy(virtualMobileDataOn = !it.virtualMobileDataOn) }
    }

    fun multiNavigateFilesPath(sourceVmId: Long, path: String) {
        updateTargetRuntimes(sourceVmId) { it.copy(currentFilesPath = path, workerStatus = WorkerStatus.WORKING, workerActivity = "Files: $path") }
    }

    fun multiNavigateFilesUp(sourceVmId: Long) {
        updateTargetRuntimes(sourceVmId) { rt ->
            if (rt.currentFilesPath == "/") rt
            else {
                val up = rt.currentFilesPath.substringBeforeLast('/').ifEmpty { "/" }
                rt.copy(currentFilesPath = up, workerActivity = "Files: $up")
            }
        }
    }

    fun multiCreateFolder(sourceVmId: Long, folderName: String) {
        val targets = targetIdsForAction(sourceVmId)
        val ms = multiSessionFlow.value
        viewModelScope.launch {
            targets.forEach { id ->
                val path = ms.runtimes[id]?.currentFilesPath ?: "/sdcard"
                repository.createFolder(id, path, folderName)
            }
            updateTargetRuntimes(sourceVmId) { it.copy(workerStatus = WorkerStatus.WORKING, workerError = null, workerActivity = "Created folder '$folderName'") }
        }
    }

    fun multiSaveFile(sourceVmId: Long, fileName: String, content: String, existingId: Long?, targetPath: String?) {
        val targets = targetIdsForAction(sourceVmId)
        val ms = multiSessionFlow.value
        viewModelScope.launch {
            targets.forEach { id ->
                val path = targetPath ?: (ms.runtimes[id]?.currentFilesPath ?: "/sdcard")
                val matchId = if (id == sourceVmId) existingId else {
                    dao.getFilesInPath(id, path).find { it.name == fileName && !it.isDirectory }?.id
                }
                repository.saveTextFile(id, path, fileName, content, matchId)
            }
            updateTargetRuntimes(sourceVmId) { it.copy(workerStatus = WorkerStatus.WORKING, workerError = null, workerActivity = "Saved $fileName") }
            showSnackbar("Saved $fileName" + if (ms.syncAllEnabled && targets.size > 1) " across ${targets.size} devices" else "")
        }
    }

    fun multiDeleteFile(sourceVmId: Long, file: VirtualFileEntity) {
        val targets = targetIdsForAction(sourceVmId)
        viewModelScope.launch {
            targets.forEach { id ->
                if (id == sourceVmId) {
                    repository.deleteFileOrFolder(file)
                } else {
                    dao.getFilesInPath(id, file.parentPath)
                        .find { it.name == file.name && it.isDirectory == file.isDirectory }
                        ?.let { repository.deleteFileOrFolder(it) }
                }
            }
            updateTargetRuntimes(sourceVmId) { it.copy(workerStatus = WorkerStatus.WORKING, workerActivity = "Deleted ${file.name}") }
            showSnackbar("Deleted ${file.name}")
        }
    }

    fun multiClearCache(sourceVmId: Long) {
        val targets = targetIdsForAction(sourceVmId)
        viewModelScope.launch {
            targets.forEach { repository.clearVmCache(it) }
            updateTargetRuntimes(sourceVmId) { it.copy(workerStatus = WorkerStatus.WORKING, workerActivity = "Cache cleared") }
            showSnackbar("Cleared cache on ${targets.size} device(s)")
        }
    }

    fun multiInstallApp(sourceVmId: Long, appId: VirtualAppId) {
        val targets = targetIdsForAction(sourceVmId)
        viewModelScope.launch {
            targets.forEach { id ->
                uiState.value.devices.find { it.id == id }?.let { repository.installVirtualApp(it, appId) }
            }
            val name = VirtualAppCatalog.specFor(appId).name
            updateTargetRuntimes(sourceVmId) { it.copy(workerStatus = WorkerStatus.WORKING, workerActivity = "Installed $name") }
            showSnackbar("Installed $name")
        }
    }

    fun multiUninstallApp(sourceVmId: Long, appId: VirtualAppId) {
        val targets = targetIdsForAction(sourceVmId)
        viewModelScope.launch {
            targets.forEach { id ->
                uiState.value.devices.find { it.id == id }?.let { repository.uninstallVirtualApp(it, appId) }
            }
            multiCloseRecentApp(sourceVmId, appId)
        }
    }

    fun multiLaunchCustomApp(sourceVmId: Long, app: VirtualInstalledAppEntity) {
        val customByVm = uiState.value.multiVmCustomApps
        val targets = targetIdsForAction(sourceVmId)
        multiSessionFlow.update { cur ->
            val updated = cur.runtimes.mapValues { (id, rt) ->
                if (id !in targets) return@mapValues rt
                val matchedApp = if (id == sourceVmId) app else {
                    customByVm[id].orEmpty().find {
                        it.packageName == app.packageName || it.launchUrl.equals(app.launchUrl, ignoreCase = true)
                    } ?: app.copy(vmId = id)
                }
                rt.copy(
                    openAppId = null,
                    openCustomApp = matchedApp,
                    showAppDrawer = false,
                    showRecentsOverlay = false,
                    showQuickSettings = false,
                    workerStatus = WorkerStatus.WORKING,
                    workerError = null,
                    workerActivity = "Running ${matchedApp.appName}"
                )
            }
            cur.copy(masterVmId = sourceVmId, runtimes = updated)
        }
    }

    fun multiOpenUrlInBrowser(sourceVmId: Long, url: String) {
        if (multiSessionFlow.value.syncAllEnabled) {
            multiBroadcastUrl(url)
        } else {
            val resolved = VirtualAppCatalog.normalizeLaunchUrl(url)
            val tabId = "tab_${tabCounter.getAndIncrement()}"
            val title = resolved.removePrefix("https://").removePrefix("http://").substringBefore('/').take(18).ifBlank { "Web" }
            multiSessionFlow.update { cur ->
                val rt = cur.runtimes[sourceVmId] ?: return@update cur
                val updatedRecents = (listOf(VirtualAppId.BROWSER_CHROME) + rt.recentApps.filterNot { it == VirtualAppId.BROWSER_CHROME }).take(6)
                val nextTabs = (rt.browserTabs + BrowserTabState(tabId = tabId, title = title, url = resolved)).takeLast(6)
                cur.copy(
                    runtimes = cur.runtimes + (sourceVmId to rt.copy(
                        openAppId = VirtualAppId.BROWSER_CHROME,
                        openCustomApp = null,
                        recentApps = updatedRecents,
                        browserUrl = resolved,
                        browserTabs = nextTabs,
                        activeTabId = tabId,
                        showAppDrawer = false,
                        showRecentsOverlay = false,
                        showQuickSettings = false,
                        workerStatus = WorkerStatus.WORKING,
                        workerError = null,
                        workerActivity = "Opening $title"
                    ))
                )
            }
        }
    }

    fun multiInstallCustomApp(
        sourceVmId: Long,
        appName: String,
        packageName: String,
        launchUrl: String,
        category: String,
        versionName: String,
        storageMb: Int,
        ramMb: Int,
        accentHex: String
    ) {
        val targets = targetIdsForAction(sourceVmId)
        viewModelScope.launch {
            targets.forEach { id ->
                repository.installCustomApp(
                    vmId = id,
                    appName = appName,
                    packageName = packageName,
                    launchUrl = launchUrl,
                    category = category,
                    versionName = versionName,
                    storageMb = storageMb,
                    ramMb = ramMb,
                    accentHex = accentHex
                )
            }
            updateTargetRuntimes(sourceVmId) {
                it.copy(workerStatus = WorkerStatus.WORKING, workerActivity = "Installed $appName")
            }
            showSnackbar("Installed $appName on ${targets.size} device(s)")
        }
    }

    fun multiUninstallCustomApp(sourceVmId: Long, app: VirtualInstalledAppEntity) {
        val targets = targetIdsForAction(sourceVmId)
        val customByVm = uiState.value.multiVmCustomApps
        viewModelScope.launch {
            targets.forEach { id ->
                val match = if (id == sourceVmId) app else {
                    customByVm[id].orEmpty().find {
                        it.packageName == app.packageName || it.launchUrl.equals(app.launchUrl, ignoreCase = true)
                    }
                }
                if (match != null) {
                    repository.uninstallCustomApp(match.id)
                }
            }
            updateTargetRuntimes(sourceVmId) { rt ->
                rt.copy(
                    openCustomApp = if (rt.openCustomApp?.packageName == app.packageName) null else rt.openCustomApp,
                    workerActivity = "Uninstalled ${app.appName}"
                )
            }
            showSnackbar("Uninstalled ${app.appName}")
        }
    }

    fun multiUpdateVm(sourceVmId: Long, updatedFromUi: VirtualDeviceEntity) {
        val ms = multiSessionFlow.value
        if (!ms.syncAllEnabled) {
            updateVm(updatedFromUi)
            return
        }
        val origSource = uiState.value.devices.find { it.id == sourceVmId }
        viewModelScope.launch {
            repository.updateVm(updatedFromUi)
            if (origSource != null) {
                ms.runningVmIds.filterNot { it == sourceVmId }.forEach { otherId ->
                    val otherRt = ms.runtimes[otherId]
                    if (otherRt?.workerStatus == WorkerStatus.PAUSED) return@forEach
                    val other = uiState.value.devices.find { it.id == otherId } ?: return@forEach
                    repository.updateVm(
                        other.copy(
                            forceDarkMode = if (updatedFromUi.forceDarkMode != origSource.forceDarkMode) updatedFromUi.forceDarkMode else other.forceDarkMode,
                            brightnessPercent = if (updatedFromUi.brightnessPercent != origSource.brightnessPercent) updatedFromUi.brightnessPercent else other.brightnessPercent,
                            wallpaperKey = if (updatedFromUi.wallpaperKey != origSource.wallpaperKey) updatedFromUi.wallpaperKey else other.wallpaperKey,
                            accentColorKey = if (updatedFromUi.accentColorKey != origSource.accentColorKey) updatedFromUi.accentColorKey else other.accentColorKey,
                            navStyleKey = if (updatedFromUi.navStyleKey != origSource.navStyleKey) updatedFromUi.navStyleKey else other.navStyleKey,
                            iconShapeKey = if (updatedFromUi.iconShapeKey != origSource.iconShapeKey) updatedFromUi.iconShapeKey else other.iconShapeKey,
                            gmsEnabled = if (updatedFromUi.gmsEnabled != origSource.gmsEnabled) updatedFromUi.gmsEnabled else other.gmsEnabled,
                            gmsVersionName = if (updatedFromUi.gmsVersionName != origSource.gmsVersionName) updatedFromUi.gmsVersionName else other.gmsVersionName,
                            gmsVersionCode = if (updatedFromUi.gmsVersionCode != origSource.gmsVersionCode) updatedFromUi.gmsVersionCode else other.gmsVersionCode,
                            playStoreVersion = if (updatedFromUi.playStoreVersion != origSource.playStoreVersion) updatedFromUi.playStoreVersion else other.playStoreVersion
                        )
                    )
                }
            }
        }
    }

    fun multiRunTerminalCommand(sourceVmId: Long, rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        val targets = targetIdsForAction(sourceVmId)
        targets.forEach { targetId ->
            executeTerminalOnMultiVm(targetId, cmd)
        }
        multiSessionFlow.update { it.copy(masterVmId = sourceVmId) }
    }

    private fun executeTerminalOnMultiVm(vmId: Long, cmd: String) {
        val vm = uiState.value.devices.find { it.id == vmId } ?: return
        val files = uiState.value.multiVmFiles[vmId].orEmpty()
        val customApps = uiState.value.multiVmCustomApps[vmId].orEmpty()
        val rt = multiSessionFlow.value.runtimes[vmId] ?: return
        val promptPrefix = if (rt.isSuperuserShell) "${vm.deviceModel.lowercase().replace(" ", "")}:/#" else "${vm.deviceModel.lowercase().replace(" ", "")}:/$"

        if (cmd == "clear") {
            multiSessionFlow.update { ms ->
                ms.copy(runtimes = ms.runtimes + (vmId to rt.copy(terminalLines = emptyList(), workerStatus = WorkerStatus.WORKING, workerError = null, workerActivity = "vsh cleared")))
            }
            return
        }

        val outputLines = mutableListOf<TerminalLine>()
        outputLines += TerminalLine("$promptPrefix $cmd", isCommand = true)
        val parts = cmd.split(Regex("\\s+"))
        val verb = parts.firstOrNull()?.lowercase() ?: ""
        val arg1 = parts.getOrNull(1)
        val arg2 = parts.getOrNull(2)
        var nextWorkingDir = rt.terminalWorkingDir
        var nextSu = rt.isSuperuserShell
        var cmdError: String? = null

        when (verb) {
            "help" -> {
                outputLines += TerminalLine("vsh Sync Commands: neofetch, uname, uptime, df, free, ls, cd, pwd, mkdir, touch, cat, getprop, setprop, gms, date, location, vpn, pm, su, clear", isAccent = true)
            }
            "uname" -> {
                val ver = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
                outputLines += TerminalLine("Linux droidspace-vm 6.6.30-android${ver.apiLevel}-gki #1 SMP PREEMPT ${vm.cpuCores}x ${hostInfo.primaryAbi}")
            }
            "pwd" -> outputLines += TerminalLine(rt.terminalWorkingDir)
            "whoami", "id" -> outputLines += TerminalLine(if (rt.isSuperuserShell) "uid=0(root)" else "uid=10148(u0_a148)")
            "su" -> {
                if (!vm.virtualRootEnabled) {
                    cmdError = "su: denied (Root disabled)"
                    outputLines += TerminalLine(cmdError, isError = true)
                } else {
                    nextSu = !rt.isSuperuserShell
                    outputLines += TerminalLine(if (nextSu) "Root shell (#)" else "User shell ($)", isAccent = true)
                }
            }
            "ls" -> {
                val target = resolvePath(rt.terminalWorkingDir, arg1)
                val entries = files.filter { it.parentPath == target }
                if (entries.isEmpty()) outputLines += TerminalLine("(empty)")
                else entries.forEach { outputLines += TerminalLine("${if (it.isDirectory) "d" else "-"} ${it.name}", isAccent = it.isDirectory) }
            }
            "cd" -> {
                val target = if (arg1 == null || arg1 == "~") "/sdcard" else resolvePath(rt.terminalWorkingDir, arg1)
                val valid = target == "/" || files.any {
                    val full = if (it.parentPath == "/") "/${it.name}" else "${it.parentPath}/${it.name}"
                    it.isDirectory && full == target
                }
                if (valid) {
                    nextWorkingDir = target
                    outputLines += TerminalLine("-> $target")
                } else {
                    cmdError = "cd: $target not found"
                    outputLines += TerminalLine(cmdError, isError = true)
                }
            }
            "mkdir" -> if (!arg1.isNullOrBlank()) {
                viewModelScope.launch { repository.createFolder(vmId, rt.terminalWorkingDir, arg1) }
                outputLines += TerminalLine("Created '$arg1'")
            } else {
                cmdError = "mkdir: missing folder name"
                outputLines += TerminalLine(cmdError, isError = true)
            }
            "touch" -> if (!arg1.isNullOrBlank()) {
                viewModelScope.launch { repository.saveTextFile(vmId, rt.terminalWorkingDir, arg1, "") }
                outputLines += TerminalLine("Created '$arg1'")
            } else {
                cmdError = "touch: missing filename"
                outputLines += TerminalLine(cmdError, isError = true)
            }
            "cat" -> {
                if (arg1.isNullOrBlank()) {
                    cmdError = "usage: cat <filename>"
                    outputLines += TerminalLine(cmdError, isError = true)
                } else {
                    val match = files.find { it.parentPath == rt.terminalWorkingDir && it.name == arg1 && !it.isDirectory }
                    if (match == null) {
                        cmdError = "cat: $arg1: No such file"
                        outputLines += TerminalLine(cmdError, isError = true)
                    } else {
                        match.content.lines().forEach { line -> outputLines += TerminalLine(line) }
                    }
                }
            }
            "getprop" -> {
                val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
                outputLines += TerminalLine("[ro.product.brand]: [${vm.manufacturer}]")
                outputLines += TerminalLine("[ro.product.model]: [${vm.deviceModelCode}]")
                outputLines += TerminalLine("[ro.build.version.sdk]: [${vm.androidVersionApi}]")
                outputLines += TerminalLine("[ro.sf.lcd_density]: [${vm.dpiScale}]")
                outputLines += TerminalLine("[persist.sys.timezone]: [${geo.timeZoneId}]")
                outputLines += TerminalLine("[persist.sys.country]: [${geo.country.code}]")
                outputLines += TerminalLine("[persist.sys.locale]: [${geo.jsLocaleTag}]")
                outputLines += TerminalLine("[persist.droidspace.vpn_ip]: [${if (vm.hasActiveVpnRoute) vm.vpnExitIp.ifBlank { vm.vpnHost } else "direct"}]")
                outputLines += TerminalLine("[ro.com.google.gmsversion]: [${vm.gmsVersionName}]")
                outputLines += TerminalLine("[persist.gms.enabled]: [${vm.gmsEnabled}]")
                outputLines += TerminalLine("[persist.gms.gsf_id]: [${vm.gsfId}]")
                outputLines += TerminalLine("[persist.vending.version]: [${vm.playStoreVersion}]")
            }
            "setprop" -> {
                if (arg1 == null || arg2 == null) {
                    cmdError = "usage: setprop <ro.sf.lcd_density|ro.product.model> <value>"
                    outputLines += TerminalLine(cmdError, isError = true)
                } else {
                    when (arg1) {
                        "ro.sf.lcd_density" -> {
                            val dpi = arg2.toIntOrNull()?.coerceIn(240, 560)
                            if (dpi != null) {
                                updateVm(vm.copy(dpiScale = dpi))
                                outputLines += TerminalLine("Updated virtual DPI to $dpi", isAccent = true)
                            } else {
                                cmdError = "Invalid DPI value (240..560)"
                                outputLines += TerminalLine(cmdError, isError = true)
                            }
                        }
                        "ro.product.model" -> {
                            updateVm(vm.copy(deviceModel = parts.drop(2).joinToString(" ")))
                            outputLines += TerminalLine("Updated virtual device model", isAccent = true)
                        }
                        else -> {
                            cmdError = "Property '$arg1' is read-only or unknown"
                            outputLines += TerminalLine(cmdError, isError = true)
                        }
                    }
                }
            }
            "gms", "play" -> {
                val preset = GmsVersionPreset.fromVersionName(vm.gmsVersionName)
                outputLines += TerminalLine("GMS ${if (vm.gmsEnabled) "ON" else "OFF"} · v${vm.gmsVersionName} (${preset.releaseYear}) · Store ${vm.playStoreVersion}", isAccent = true)
                outputLines += TerminalLine("GSF ID: ${vm.gsfId} · User Apps: ${customApps.size}")
            }
            "date" -> {
                val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
                val fmt = java.text.SimpleDateFormat("EEE MMM dd HH:mm:ss zzz yyyy", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone(geo.timeZoneId)
                }
                outputLines += TerminalLine("${fmt.format(java.util.Date())} (${geo.timeZoneId})", isAccent = true)
            }
            "location", "geo" -> {
                val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
                outputLines += TerminalLine("${geo.country.code} · ${geo.city} (${geo.latitude}, ${geo.longitude})", isAccent = true)
            }
            "vpn", "ip", "ifconfig" -> {
                if (vm.hasActiveVpnRoute) {
                    outputLines += TerminalLine("tun_vm${vm.id}: ${vm.vpnProtocol} ${vm.vpnHost}:${vm.vpnPort} -> ${vm.vpnExitIp.ifBlank { "unverified" }}", isAccent = true)
                } else {
                    outputLines += TerminalLine("wlan0: Direct Host IP (${vm.vpnStatusLabel})")
                }
            }
            "uptime" -> {
                val secs = (System.currentTimeMillis() - sessionStartTime) / 1000L
                outputLines += TerminalLine("up ${secs / 60}m ${secs % 60}s, load avg: 0.${rt.liveCpuLoadPercent}, 0.14, 0.08")
            }
            "neofetch" -> {
                val ver = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
                val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
                val vpnTxt = if (vm.hasActiveVpnRoute) "${vm.vpnProtocol} ${vm.vpnExitIp.ifBlank { vm.vpnHost }}" else "Direct"
                val gmsLabel = if (vm.gmsEnabled) "GMS ${vm.gmsVersionName}" else "GMS Off"
                outputLines += TerminalLine("${vm.name} · ${vm.manufacturer} ${vm.deviceModel}", isAccent = true)
                outputLines += TerminalLine("OS: ${ver.label} (${vm.osSkinName}) · $gmsLabel · ${geo.country.code} ${geo.timeZoneId} · VPN: $vpnTxt")
            }
            "df" -> outputLines += TerminalLine("/data ${vm.storageQuotaGb}G Virtual Block")
            "free" -> outputLines += TerminalLine("Mem: ${vm.ramGb * 1024}MB · Used ${rt.liveRamUsedMb}MB")
            "pm" -> {
                vm.installedPackages.forEach { outputLines += TerminalLine("package:$it") }
                customApps.forEach { outputLines += TerminalLine("package:${it.packageName} (${it.appName})", isAccent = true) }
            }
            else -> {
                cmdError = "vsh: '$verb' unknown command"
                outputLines += TerminalLine("$cmdError (try 'help')", isError = true)
            }
        }

        multiSessionFlow.update { ms ->
            val current = ms.runtimes[vmId] ?: rt
            ms.copy(
                runtimes = ms.runtimes + (vmId to current.copy(
                    terminalWorkingDir = nextWorkingDir,
                    isSuperuserShell = nextSu,
                    terminalLines = (current.terminalLines + outputLines).takeLast(120),
                    workerStatus = if (cmdError != null) WorkerStatus.ERROR else WorkerStatus.WORKING,
                    workerError = cmdError,
                    workerActivity = cmdError ?: "vsh: $cmd"
                ))
            )
        }
    }

    private fun startMultiTelemetryLoop() {
        multiTelemetryJob?.cancel()
        multiTelemetryJob = viewModelScope.launch {
            var tick = 0
            while (true) {
                delay(3500L)
                tick++
                val ms = multiSessionFlow.value
                if (ms.runningVmIds.isEmpty()) continue
                val devs = uiState.value.devices.associateBy { it.id }
                val updated = ms.runtimes.mapValues { (id, rt) ->
                    val vm = devs[id] ?: return@mapValues rt
                    if (rt.workerStatus == WorkerStatus.PAUSED) {
                        if (rt.liveCpuLoadPercent == 0 && rt.liveFps == 0) rt
                        else rt.copy(liveCpuLoadPercent = 0, liveFps = 0)
                    } else {
                        val baseRam = 650 + vm.ramGb * 60 + rt.recentApps.sumOf { VirtualAppCatalog.specFor(it).ramMb }
                        val cpu = (if (rt.openAppId != null) 24 else 10) + Random.nextInt(0, 10)
                        rt.copy(
                            liveCpuLoadPercent = cpu.coerceIn(5, 95),
                            liveRamUsedMb = baseRam.coerceAtMost(vm.ramGb * 1024),
                            liveFps = 60
                        )
                    }
                }
                multiSessionFlow.update { it.copy(runtimes = updated) }

                // Every ~21s, proactively health-check active VM proxies in parallel & keep reserves warm.
                if (tick % 6 == 0 && !ms.isVpnOperationBusy) {
                    launch { checkAndKeepAliveVms(ms.runningVmIds) }
                }
            }
        }
    }

    /**
     * Unified keep-alive watchdog for both Single-VM and Multi-VM sessions:
     * - Replenishes the background warm backup pool whenever an active country drops below 8 ready nodes.
     * - Automatically reconnects any active VM that lost its VPN route while Kill-Switch is ON.
     * - Probes live active tunnels softly (3 consecutive transient failures or 1 hard socket/cert drop)
     *   and silently rotates to a pre-warmed backup node in the exact same country.
     */
    private suspend fun checkAndKeepAliveVms(targetIds: List<Long>) {
        if (targetIds.isEmpty() || multiSessionFlow.value.isVpnOperationBusy) return
        val devs = uiState.value.devices.associateBy { it.id }
        val allowDirect = multiSessionFlow.value.allowDirectHostIp

        val missingRouteIds = mutableListOf<Long>()
        val activeProxied = mutableListOf<VirtualDeviceEntity>()
        targetIds.forEach { id ->
            val raw = devs[id] ?: return@forEach
            val effective = LiveVmProxyEndpointRegistry.resolveEffectiveVm(raw)
            val desiredIso = VmProxyHealthService.normalizeCountryIso(effective.vpnExitCountry).takeIf { it.length == 2 }
                ?: IdentityCountry.fromNameOrCode(effective.personaCountry).isoAlpha2
            if (BackgroundProxyPingPool.getTopNodesForCountry(desiredIso).size < 8) {
                BackgroundProxyPingPool.warmCountryUrgent(desiredIso)
            }
            if (!effective.hasActiveVpnRoute || effective.vpnExitIp.isBlank()) {
                if (!allowDirect) missingRouteIds += id
            } else if (!effective.vpnProtocol.equals(VmVpnProtocol.ORBOT_TOR.key, ignoreCase = true)) {
                activeProxied += effective
            }
        }

        if (missingRouteIds.isNotEmpty() && !multiSessionFlow.value.isVpnOperationBusy) {
            launchUniqueVpnAssignment(
                targetIds = missingRouteIds,
                preferredCountryOverride = null,
                syncCountryToVpn = false,
                strictCountryLock = SystemVpnStateHolder.state.value.strictCountryLock
            )
        }

        if (activeProxied.isEmpty()) return
        val (hostIp, _) = VmProxyHealthService.verifyDirectHostIp()
        val probeSem = Semaphore(6)
        coroutineScope {
            activeProxied.map { vm ->
                async {
                    probeSem.withPermit {
                        val ep = ParsedProxyEndpoint(
                            protocol = VmVpnProtocol.fromKey(vm.vpnProtocol),
                            host = vm.vpnHost.trim(),
                            port = vm.vpnPort,
                            username = vm.vpnUsername,
                            password = vm.vpnPassword
                        )
                        val probe = VmProxyHealthService.verifyProxy(ep, blockedDirectIp = hostIp)
                        if (probe.success) {
                            consecutiveProbeFailures[vm.id] = 0
                            BackgroundProxyPingPool.markNodePassed(ep, probe.latencyMs)
                            val prevMetrics = liveProxyMetrics[vm.id]
                            liveProxyMetrics[vm.id] = Triple(
                                probe.latencyMs,
                                prevMetrics?.second ?: 0.0,
                                prevMetrics?.third ?: 70
                            )
                        } else {
                            val isHard = probe.error.contains("refused", ignoreCase = true) ||
                                probe.error.contains("blocklisted", ignoreCase = true) ||
                                probe.error.contains("Transparent", ignoreCase = true)
                            val fails = (consecutiveProbeFailures[vm.id] ?: 0) + 1
                            consecutiveProbeFailures[vm.id] = fails
                            val shouldSwap = isHard || fails >= 3
                            BackgroundProxyPingPool.markNodeFailed(ep.host, ep.port, hardDrop = shouldSwap)
                            if (shouldSwap) {
                                consecutiveProbeFailures[vm.id] = 0
                                autoFailoverDeadVmProxy(vm.id, hardDrop = shouldSwap)
                            }
                        }
                    }
                }
            }.awaitAll()
        }
    }
}
