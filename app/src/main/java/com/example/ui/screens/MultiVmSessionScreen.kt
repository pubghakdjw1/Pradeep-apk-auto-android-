package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncDisabled
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.StorageBreakdown
import com.example.data.db.VirtualDeviceEntity
import com.example.data.db.VirtualFileEntity
import com.example.data.db.VirtualInstalledAppEntity
import com.example.model.AccentPaletteOption
import com.example.model.FormFieldCategory
import com.example.model.IconShapeOption
import com.example.model.MultiSyncCommand
import com.example.model.NavStyleOption
import com.example.model.SyncInputMode
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualAppCatalog
import com.example.model.VirtualAppId
import com.example.model.VirtualBrowserEngine
import com.example.model.VirtualIdentityCatalog
import com.example.ui.virtualapps.BrowserFormScripts
import com.example.ui.virtualapps.MultiWebViewPool
import com.example.ui.virtualapps.buildBrowserClientHints
import com.example.viewmodel.BootPhase
import com.example.viewmodel.DroidSpaceUiState
import com.example.viewmodel.RuntimeOsState
import com.example.viewmodel.WorkerStatus
import com.example.network.LiveExitGeoRegistry
import kotlinx.coroutines.flow.SharedFlow

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.IdentityCountry
import com.example.model.SyncDelayPreset
import com.example.network.OpenSourceVpnProvider
import com.example.network.SystemVpnPhase
import com.example.network.SystemVpnStateHolder
import com.example.network.VmProxyHealthService
import com.example.ui.components.OpenSourceVpnControlPanel
import com.example.viewmodel.BrowserTabState
import kotlinx.coroutines.delay

private enum class WorkerFilter { ALL, WORKING, PAUSED, ERROR }
private enum class StageSplitMode { BALANCED, FOCUS_FRONT, EXPAND_QUEUE }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MultiVmSessionScreen(
    uiState: DroidSpaceUiState,
    calculateStorage: (VirtualDeviceEntity, List<VirtualFileEntity>, List<VirtualInstalledAppEntity>) -> StorageBreakdown,
    syncEvents: SharedFlow<MultiSyncCommand>,
    onEmitBrowserSync: (MultiSyncCommand) -> Unit,
    onBroadcastUrl: (String) -> Unit,
    onToggleSyncAll: () -> Unit,
    onToggleSyncInputMode: () -> Unit,
    onSelectSyncDelay: (SyncDelayPreset) -> Unit,
    onToggleActiveFieldUnique: () -> Unit,
    onReportFieldEvent: (Long, String, String, FormFieldCategory, String, Boolean) -> Unit,
    onReportChoiceEvent: (Long, String, String, String, Int, Boolean, Boolean) -> Unit,
    onReportFormSubmit: (Long, String) -> Unit,
    onReportWebCopy: (Long, String) -> Unit,
    onTriggerCopyAll: (Long) -> Unit,
    onTriggerPasteAll: (Long, Boolean) -> Unit,
    onTriggerGrabOtp: (Long) -> Unit,
    onToggleDesktopMode: (Long) -> Unit,
    onSavePassword: (Long, String) -> Unit,
    onOpenTab: (Long, String) -> Unit,
    onSwitchTab: (Long, String) -> Unit,
    onCloseTab: (Long, String) -> Unit,
    onSelectCountry: (Long, IdentityCountry, Boolean) -> Unit,
    onAssignMixedCountries: () -> Unit,
    onOpenMapsPerCountry: () -> Unit,
    onAutoAssignUniqueVpnIps: (Boolean) -> Unit,
    onEnableOrbotMultiVpn: () -> Unit,
    onApplyBulkProxies: (String, Boolean) -> Unit,
    onTestVmVpnIp: (Long) -> Unit,
    onToggleVmVpn: (Long) -> Unit,
    onDisableAllVpn: () -> Unit,
    onConnectOpenVpn: (OpenSourceVpnProvider, String, String) -> Unit = { _, _, _ -> },
    onDisconnectOpenVpn: () -> Unit = {},
    onVpnBookPasswordChange: (String) -> Unit = {},
    onCopyAllVault: () -> Unit,
    onSaveAllVaultToFiles: () -> Unit,
    onTriggerSmartAutoFill: (Long) -> Unit,
    onShufflePersona: (Long) -> Unit,
    onSelectFrontVm: (Long) -> Unit,
    onTogglePauseVm: (Long) -> Unit,
    onRetryErrors: () -> Unit,
    onSpawnRandomVm: () -> Unit,
    onAddVm: (Long) -> Unit,
    onRemoveVm: (Long) -> Unit,
    onRebootAll: () -> Unit,
    onRebootSingleVm: (Long) -> Unit,
    onPowerOffAll: () -> Unit,
    onReportBrowserLoaded: (Long, String, String, String?) -> Unit,
    onReportBrowserError: (Long, String?) -> Unit,
    onUpdateVm: (Long, VirtualDeviceEntity) -> Unit,
    onClearCache: (Long) -> Unit,
    onLaunchApp: (Long, VirtualAppId) -> Unit,
    onLaunchCustomApp: (Long, VirtualInstalledAppEntity) -> Unit,
    onVirtualBack: (Long) -> Boolean,
    onVirtualHome: (Long) -> Unit,
    onToggleRecents: (Long) -> Unit,
    onCloseRecentApp: (Long, VirtualAppId) -> Unit,
    onClearAllRecents: (Long) -> Unit,
    onToggleAppDrawer: (Long, Boolean) -> Unit,
    onToggleQuickSettings: (Long, Boolean?) -> Unit,
    onUnlockDevice: (Long) -> Unit,
    onLockDevice: (Long) -> Unit,
    onToggleWifi: (Long) -> Unit,
    onToggleData: (Long) -> Unit,
    onNavigateFilesPath: (Long, String) -> Unit,
    onNavigateFilesUp: (Long) -> Unit,
    onCreateFolder: (Long, String) -> Unit,
    onSaveFile: (Long, String, String, Long?, String?) -> Unit,
    onDeleteFile: (Long, VirtualFileEntity) -> Unit,
    onInstallApp: (Long, VirtualAppId) -> Unit,
    onUninstallApp: (Long, VirtualAppId) -> Unit,
    onInstallCustomApp: (Long, String, String, String, String, String, Int, Int, String) -> Unit,
    onUninstallCustomApp: (Long, VirtualInstalledAppEntity) -> Unit,
    onOpenUrlInBrowser: (Long, String) -> Unit,
    onRunTerminalCommand: (Long, String) -> Unit,
    onOpenCustomizer: (Long) -> Unit,
    onShowMessage: (String) -> Unit,
    onRetrySessionVpn: () -> Unit = {},
    onAllowDirectHostIp: (Boolean) -> Unit = {}
) {
    val ms = uiState.multiSession
    val runningVms = remember(uiState.devices, ms.runningVmIds) {
        val byId = uiState.devices.associateBy { it.id }
        ms.runningVmIds.mapNotNull { byId[it] }
    }
    val availableToAdd = remember(uiState.devices, ms.runningVmIds) {
        uiState.devices.filterNot { it.id in ms.runningVmIds }
    }

    val frontVm = remember(runningVms, ms.focusedVmId) {
        runningVms.find { it.id == ms.focusedVmId } ?: runningVms.firstOrNull()
    }
    val frontIndex = remember(runningVms, frontVm) {
        runningVms.indexOfFirst { it.id == frontVm?.id }.coerceAtLeast(0)
    }

    var splitMode by remember { mutableStateOf(StageSplitMode.FOCUS_FRONT) }
    var showTopTools by remember { mutableStateOf(false) }
    var showFullQueue by remember { mutableStateOf(false) }
    var workerFilter by remember { mutableStateOf(WorkerFilter.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showMasterCountryDialog by remember { mutableStateOf(false) }
    var showAllVaultDialog by remember { mutableStateOf(false) }
    var showGuideDialog by remember { mutableStateOf(false) }
    var showDelayDialog by remember { mutableStateOf(false) }
    var showMasterVpnDialog by remember { mutableStateOf(false) }
    var frontWebViewportPx by remember { mutableStateOf(0 to 0) }
    var masterUrlInput by remember { mutableStateOf("https://whoer.net/") }
    val systemVpnState by SystemVpnStateHolder.state.collectAsStateWithLifecycle()
    val requireVpnGate = !ms.allowDirectHostIp

    val workingCount = runningVms.count {
        val st = ms.runtimes[it.id]?.workerStatus ?: WorkerStatus.IDLE
        st == WorkerStatus.WORKING || st == WorkerStatus.IDLE
    }
    val pausedCount = runningVms.count { ms.runtimes[it.id]?.workerStatus == WorkerStatus.PAUSED }
    val errorCount = runningVms.count { ms.runtimes[it.id]?.workerStatus == WorkerStatus.ERROR }

    val filteredWorkers = remember(runningVms, ms.runtimes, workerFilter) {
        runningVms.mapIndexed { idx, vm -> idx to vm }.filter { (_, vm) ->
            val st = ms.runtimes[vm.id]?.workerStatus ?: WorkerStatus.IDLE
            when (workerFilter) {
                WorkerFilter.ALL -> true
                WorkerFilter.WORKING -> st == WorkerStatus.WORKING || st == WorkerStatus.IDLE
                WorkerFilter.PAUSED -> st == WorkerStatus.PAUSED
                WorkerFilter.ERROR -> st == WorkerStatus.ERROR
            }
        }
    }

    val webViewPool = remember { MultiWebViewPool() }
    LaunchedEffect(ms.runningVmIds) {
        webViewPool.retainOnly(ms.runningVmIds.toSet())
    }
    DisposableEffect(Unit) {
        onDispose { webViewPool.destroyAll() }
    }

    BackHandler {
        if (frontVm != null && onVirtualBack(frontVm.id)) {
            return@BackHandler
        }
        showExitDialog = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04070D))
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // Live Headless Worker Pool for background active browser VMs & all their open tabs
        MultiBackgroundWebViewRunner(
            runningVms = runningVms,
            frontVmId = frontVm?.id,
            frontViewportPx = frontWebViewportPx,
            runtimes = ms.runtimes,
            syncAllEnabled = ms.syncAllEnabled,
            syncInputMode = ms.syncInputMode,
            syncEvents = syncEvents,
            webViewPool = webViewPool,
            requireVpnGate = requireVpnGate,
            vpnGateStatusText = ms.vpnOperationStatus,
            onBrowserLoaded = onReportBrowserLoaded,
            onBrowserError = onReportBrowserError,
            onWebCopy = onReportWebCopy
        )

        val activeVpnCount = runningVms.count { it.hasActiveVpnRoute }
        val vpnBadgeColor = when {
            activeVpnCount == runningVms.size && runningVms.isNotEmpty() -> Color(0xFF34D399)
            systemVpnState.isConnected -> Color(0xFF34D399)
            ms.isVpnOperationBusy -> Color(0xFF38BDF8)
            activeVpnCount > 0 -> Color(0xFFFBBF24)
            else -> Color(0xFFFB7185)
        }

        // Sleek Single 48dp Top Bar (Maximizes live Android viewport!)
        Surface(
            color = Color(0xFF0A111F),
            tonalElevation = 4.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(start = 10.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState())
                    ) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF34D399)))
                        Text(
                            text = "${runningVms.size}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Surface(
                            onClick = onToggleSyncAll,
                            shape = RoundedCornerShape(50),
                            color = if (ms.syncAllEnabled) Color(0xFF10B981).copy(alpha = 0.22f) else Color(0xFF334155),
                            border = BorderStroke(1.dp, if (ms.syncAllEnabled) Color(0xFF34D399) else Color(0xFF64748B)),
                            modifier = Modifier.testTag("multi_sync_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (ms.syncAllEnabled) Icons.Default.Sync else Icons.Default.SyncDisabled,
                                    contentDescription = "Toggle Sync",
                                    tint = if (ms.syncAllEnabled) Color(0xFF34D399) else Color(0xFFCBD5E1),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (ms.syncAllEnabled) "SYNC" else "SOLO",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (ms.syncAllEnabled) Color(0xFF34D399) else Color(0xFFCBD5E1)
                                )
                            }
                        }

                        // Tappable Live VPN Shield Pill (opens Master VPN modal)
                        Surface(
                            onClick = { showMasterVpnDialog = true },
                            shape = RoundedCornerShape(50),
                            color = vpnBadgeColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, vpnBadgeColor),
                            modifier = Modifier.testTag("master_vpn_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = "Open VPN Manager",
                                    tint = vpnBadgeColor,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = when {
                                        systemVpnState.isConnected -> "VPN ON"
                                        ms.isVpnOperationBusy -> "$activeVpnCount/${runningVms.size}..."
                                        else -> "VPN $activeVpnCount/${runningVms.size}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = vpnBadgeColor
                                )
                            }
                        }

                        if (errorCount > 0) {
                            Surface(
                                onClick = {
                                    workerFilter = WorkerFilter.ERROR
                                    showFullQueue = true
                                },
                                shape = RoundedCornerShape(50),
                                color = Color(0xFFEF4444).copy(alpha = 0.24f),
                                border = BorderStroke(1.dp, Color(0xFFFB7185))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(Icons.Default.ErrorOutline, contentDescription = "Errors", tint = Color(0xFFFB7185), modifier = Modifier.size(12.dp))
                                    Text("$errorCount", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFB7185), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showTopTools = !showTopTools },
                            modifier = Modifier.testTag("multi_tools_toggle_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Toggle Multi-VM Tools",
                                tint = if (showTopTools) Color(0xFF38BDF8) else Color(0xFFE2E8F0),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                splitMode = if (splitMode == StageSplitMode.EXPAND_QUEUE) {
                                    showFullQueue = false
                                    StageSplitMode.FOCUS_FRONT
                                } else {
                                    showFullQueue = !showFullQueue
                                    if (showFullQueue) StageSplitMode.BALANCED else StageSplitMode.FOCUS_FRONT
                                }
                            },
                            modifier = Modifier.testTag("multi_fullscreen_toggle_btn")
                        ) {
                            Icon(
                                imageVector = if (showFullQueue) Icons.Default.Fullscreen else Icons.Default.FullscreenExit,
                                contentDescription = "Toggle Full Screen View",
                                tint = if (!showFullQueue) Color(0xFF34D399) else Color(0xFFE2E8F0),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onSpawnRandomVm,
                            modifier = Modifier.testTag("multi_spawn_random_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddCircleOutline,
                                contentDescription = "Spawn Random VM",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { showExitDialog = true },
                            modifier = Modifier.testTag("multi_power_off_all")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PowerSettingsNew,
                                contentDescription = "Power Off All",
                                tint = Color(0xFFFB7185),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Collapsible Master Tools Panel (Broadcast URL + Quick Action Chips)
                AnimatedVisibility(
                    visible = showTopTools,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF070E1A))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = masterUrlInput,
                                onValueChange = { masterUrlInput = it },
                                singleLine = true,
                                placeholder = { Text("Run URL across all ${runningVms.size} devices...", style = MaterialTheme.typography.labelSmall) },
                                textStyle = MaterialTheme.typography.labelMedium.copy(color = Color.White),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = {
                                    onBroadcastUrl(masterUrlInput)
                                    showTopTools = false
                                }),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color(0xFF22D3EE),
                                    unfocusedBorderColor = Color(0xFF1E293B)
                                ),
                                modifier = Modifier.weight(1f).height(46.dp)
                            )
                            IconButton(
                                onClick = {
                                    onBroadcastUrl(masterUrlInput)
                                    showTopTools = false
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF22D3EE).copy(alpha = 0.22f))
                                    .testTag("multi_broadcast_url_btn")
                            ) {
                                Icon(Icons.Default.Send, contentDescription = "Sync URL to All", tint = Color(0xFF22D3EE), modifier = Modifier.size(18.dp))
                            }
                        }

                        val anchorId = frontVm?.id ?: runningVms.firstOrNull()?.id ?: 0L
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AssistChip(
                                onClick = {
                                    onBroadcastUrl("https://whoer.net/")
                                    showTopTools = false
                                },
                                label = { Text("Whoer.net", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("master_whoer_chip")
                            )
                            AssistChip(
                                onClick = { onRetrySessionVpn() },
                                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF38BDF8)) },
                                label = { Text("Retry VPN", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("master_retry_vpn_chip")
                            )
                            AssistChip(
                                onClick = { onAllowDirectHostIp(!ms.allowDirectHostIp) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Shield,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = if (ms.allowDirectHostIp) Color(0xFFFB7185) else Color(0xFF34D399)
                                    )
                                },
                                label = {
                                    Text(
                                        if (ms.allowDirectHostIp) "Kill-Switch OFF" else "Kill-Switch ON",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("master_killswitch_chip")
                            )
                            val frontGeo = frontVm?.let { VirtualIdentityCatalog.resolveGeoTimezone(it) }
                            AssistChip(
                                onClick = { showMasterCountryDialog = true },
                                leadingIcon = { Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF38BDF8)) },
                                label = {
                                    val labelTxt = if (frontGeo != null) {
                                        "${frontGeo.country.code} · ${frontGeo.gmtLabel}"
                                    } else {
                                        IdentityCountry.fromNameOrCode(frontVm?.personaCountry).code
                                    }
                                    Text(labelTxt, style = MaterialTheme.typography.labelSmall)
                                },
                                modifier = Modifier.testTag("master_country_chip")
                            )
                            if (ms.syncAllEnabled) {
                                val isSmart = ms.syncInputMode == SyncInputMode.SMART_UNIQUE
                                AssistChip(
                                    onClick = onToggleSyncInputMode,
                                    label = { Text(if (isSmart) "UNIQUE" else "SAME", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("multi_sync_input_mode_pill")
                                )
                                AssistChip(
                                    onClick = { showDelayDialog = true },
                                    leadingIcon = { Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFFA78BFA)) },
                                    label = { Text(ms.syncDelayPreset.shortLabel, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("multi_sync_delay_pill")
                                )
                            }
                            AssistChip(
                                onClick = { onVirtualHome(anchorId) },
                                leadingIcon = { Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = { Text("All Home", style = MaterialTheme.typography.labelSmall) }
                            )
                            AssistChip(
                                onClick = { onTriggerSmartAutoFill(anchorId) },
                                leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF34D399)) },
                                label = { Text("Fill All", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("master_fill_all_chip")
                            )
                            AssistChip(
                                onClick = { onTriggerPasteAll(anchorId, false) },
                                leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFFC4B5FD)) },
                                label = { Text("Paste Each", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("master_paste_each_chip")
                            )
                            AssistChip(
                                onClick = { onTriggerGrabOtp(anchorId) },
                                leadingIcon = { Icon(Icons.Default.Pin, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF22D3EE)) },
                                label = { Text("Grab OTP", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("master_grab_otp_chip")
                            )
                            AssistChip(
                                onClick = { showAllVaultDialog = true },
                                leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFFFBBF24)) },
                                label = { Text("All Vault", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("master_vault_chip")
                            )
                            if (availableToAdd.isNotEmpty() && runningVms.size < 24) {
                                AssistChip(
                                    onClick = { showAddDialog = true },
                                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                    label = { Text("Add VM", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("multi_add_vm_button")
                                )
                            }
                            AssistChip(
                                onClick = onRebootAll,
                                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = { Text("Reboot All", style = MaterialTheme.typography.labelSmall) }
                            )
                            AssistChip(
                                onClick = { showGuideDialog = true },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF38BDF8)) },
                                label = { Text("Guide", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("master_guide_chip")
                            )
                            AssistChip(
                                onClick = onOpenMapsPerCountry,
                                label = { Text("Maps", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("master_maps_chip")
                            )
                            AssistChip(onClick = { onLaunchApp(anchorId, VirtualAppId.PLAY_STORE) }, label = { Text("Play Store", style = MaterialTheme.typography.labelSmall) })
                            AssistChip(onClick = { onLaunchApp(anchorId, VirtualAppId.PLAY_SERVICES) }, label = { Text("GMS", style = MaterialTheme.typography.labelSmall) })
                            AssistChip(onClick = { onBroadcastUrl("https://10minutemail.com") }, label = { Text("10MinMail", style = MaterialTheme.typography.labelSmall) })
                            AssistChip(onClick = { onBroadcastUrl("https://mydevice.io") }, label = { Text("MyDevice.io", style = MaterialTheme.typography.labelSmall) })
                            AssistChip(onClick = { onLaunchApp(anchorId, VirtualAppId.TERMINAL) }, label = { Text("Terminal", style = MaterialTheme.typography.labelSmall) })
                            AssistChip(onClick = { onLaunchApp(anchorId, VirtualAppId.FILES) }, label = { Text("Files", style = MaterialTheme.typography.labelSmall) })
                            if (errorCount > 0) {
                                AssistChip(onClick = onRetryErrors, label = { Text("Retry Errors", style = MaterialTheme.typography.labelSmall) })
                            }
                        }
                    }
                }
            }
        }

        // Front Stage — Edge-to-Edge Spacious Full Android Viewport (~85% height by default!)
        val stageWeight = when {
            !showFullQueue -> 1f
            splitMode == StageSplitMode.EXPAND_QUEUE -> 0.35f
            else -> 0.62f
        }

        if (frontVm != null) {
            val frontRt = ms.runtimes[frontVm.id] ?: RuntimeOsState()
            val frontAccent = AccentPaletteOption.fromKey(frontVm.accentColorKey).color
            val frontVer = VirtualAndroidVersion.fromApi(frontVm.androidVersionApi)

            Column(
                modifier = Modifier
                    .weight(stageWeight)
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Razor-thin Active Device Strip (24dp)
                Row(
                    modifier = Modifier
                        .widthIn(max = 580.dp)
                        .fillMaxWidth()
                        .height(24.dp)
                        .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(frontAccent.copy(alpha = 0.22f), Color(0xFF0C1424))
                            )
                        )
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "#${frontIndex + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = frontAccent
                        )
                        Text(
                            text = "${frontVm.manufacturer} ${frontVm.deviceModel} · ${frontVer.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val frontVpnChip = when {
                        frontVm.hasActiveVpnRoute -> "${VmProxyHealthService.normalizeCountryIso(frontVm.vpnExitCountry).ifBlank { "VPN" }} ${frontVm.vpnLatencyMs}ms"
                        systemVpnState.isConnected -> "VPN ON"
                        requireVpnGate -> "GATE"
                        else -> "DIRECT"
                    }
                    Text(
                        text = frontVpnChip,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (frontVm.hasActiveVpnRoute || systemVpnState.isConnected) Color(0xFF34D399) else Color(0xFF38BDF8)
                    )
                }

                // Full Interactive Front Phone Frame
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 580.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                        .border(
                            width = 1.dp,
                            color = frontAccent.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp)
                        )
                        .background(Color.Black)
                ) {
                    val frontFiles = uiState.multiVmFiles[frontVm.id].orEmpty()
                    val frontCustomApps = uiState.multiVmCustomApps[frontVm.id].orEmpty()
                    FrontDeviceStage(
                        vm = frontVm,
                        runtime = frontRt,
                        files = frontFiles,
                        customApps = frontCustomApps,
                        storage = calculateStorage(frontVm, frontFiles, frontCustomApps),
                        accent = frontAccent,
                        syncAllEnabled = ms.syncAllEnabled,
                        syncInputMode = ms.syncInputMode,
                        activeFieldCategory = ms.activeFieldCategory,
                        activeFieldEffectiveUnique = ms.isFieldUniqueEffective(ms.activeFieldCategory, ms.activeFieldKey),
                        webViewPool = webViewPool,
                        syncEvents = syncEvents,
                        onEmitBrowserSync = onEmitBrowserSync,
                        onToggleSyncInputMode = onToggleSyncInputMode,
                        onToggleActiveFieldUnique = onToggleActiveFieldUnique,
                        onFieldEvent = { key, sel, cat, valText, isInput ->
                            onReportFieldEvent(frontVm.id, key, sel, cat, valText, isInput)
                        },
                        onChoiceEvent = { key, sel, valText, selIdx, isChecked, isBox ->
                            onReportChoiceEvent(frontVm.id, key, sel, valText, selIdx, isChecked, isBox)
                        },
                        onFormSubmit = { sel -> onReportFormSubmit(frontVm.id, sel) },
                        onWebCopy = { copied -> onReportWebCopy(frontVm.id, copied) },
                        onTriggerCopyAll = { onTriggerCopyAll(frontVm.id) },
                        onTriggerPasteAll = { same -> onTriggerPasteAll(frontVm.id, same) },
                        onTriggerGrabOtp = { onTriggerGrabOtp(frontVm.id) },
                        onToggleDesktopMode = { onToggleDesktopMode(frontVm.id) },
                        onSavePassword = { pass -> onSavePassword(frontVm.id, pass) },
                        onOpenTab = { url -> onOpenTab(frontVm.id, url) },
                        onSwitchTab = { tabId -> onSwitchTab(frontVm.id, tabId) },
                        onCloseTab = { tabId -> onCloseTab(frontVm.id, tabId) },
                        onSelectCountry = { country, all -> onSelectCountry(frontVm.id, country, all) },
                        onTriggerSmartFill = { onTriggerSmartAutoFill(frontVm.id) },
                        onShufflePersona = { onShufflePersona(frontVm.id) },
                        onWebViewportMeasured = { wPx, hPx -> frontWebViewportPx = wPx to hPx },
                        onBrowserLoaded = { url, tabId, title -> onReportBrowserLoaded(frontVm.id, url, tabId, title) },
                        onBrowserError = { err -> onReportBrowserError(frontVm.id, err) },
                        onUpdateVm = { onUpdateVm(frontVm.id, it) },
                        onClearCache = { onClearCache(frontVm.id) },
                        onLaunchApp = { onLaunchApp(frontVm.id, it) },
                        onLaunchCustomApp = { onLaunchCustomApp(frontVm.id, it) },
                        onVirtualBack = { onVirtualBack(frontVm.id) },
                        onVirtualHome = { onVirtualHome(frontVm.id) },
                        onToggleRecents = { onToggleRecents(frontVm.id) },
                        onCloseRecentApp = { onCloseRecentApp(frontVm.id, it) },
                        onClearAllRecents = { onClearAllRecents(frontVm.id) },
                        onToggleAppDrawer = { onToggleAppDrawer(frontVm.id, it) },
                        onToggleQuickSettings = { onToggleQuickSettings(frontVm.id, it) },
                        onUnlockDevice = { onUnlockDevice(frontVm.id) },
                        onLockDevice = { onLockDevice(frontVm.id) },
                        onToggleWifi = { onToggleWifi(frontVm.id) },
                        onToggleData = { onToggleData(frontVm.id) },
                        onNavigateFilesPath = { onNavigateFilesPath(frontVm.id, it) },
                        onNavigateFilesUp = { onNavigateFilesUp(frontVm.id) },
                        onCreateFolder = { onCreateFolder(frontVm.id, it) },
                        onSaveFile = { n, c, eid, tp -> onSaveFile(frontVm.id, n, c, eid, tp) },
                        onDeleteFile = { onDeleteFile(frontVm.id, it) },
                        onInstallApp = { onInstallApp(frontVm.id, it) },
                        onUninstallApp = { onUninstallApp(frontVm.id, it) },
                        onInstallCustomApp = { appName, pkg, url, cat, verName, stMb, rMb, hex ->
                            onInstallCustomApp(frontVm.id, appName, pkg, url, cat, verName, stMb, rMb, hex)
                        },
                        onUninstallCustomApp = { onUninstallCustomApp(frontVm.id, it) },
                        onOpenUrlInBrowser = { onOpenUrlInBrowser(frontVm.id, it) },
                        onRunTerminalCommand = { onRunTerminalCommand(frontVm.id, it) },
                        onOpenCustomizer = { onOpenCustomizer(frontVm.id) },
                        onRebootSingle = { onRebootSingleVm(frontVm.id) },
                        onShowMessage = onShowMessage,
                        onConnectOpenVpn = onConnectOpenVpn,
                        onDisconnectOpenVpn = onDisconnectOpenVpn,
                        onVpnBookPasswordChange = onVpnBookPasswordChange,
                        requireVpnGate = requireVpnGate,
                        vpnGateStatusText = ms.vpnOperationStatus,
                        isVpnBusy = ms.isVpnOperationBusy,
                        onRetryVpn = onRetrySessionVpn,
                        onOpenVpnModal = { showMasterVpnDialog = true },
                        onAllowDirectIp = { onAllowDirectHostIp(true) }
                    )
                }
            }
        }

        // Bottom Device Dock (Slim 50dp horizontal switcher pills by default; expands to full queue on tap!)
        if (!showFullQueue) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFF080E1B),
                border = BorderStroke(1.dp, Color(0xFF162238))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .padding(start = 8.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        runningVms.forEachIndexed { idx, vm ->
                            val rt = ms.runtimes[vm.id] ?: RuntimeOsState()
                            val isViewing = frontVm?.id == vm.id
                            val dotColor = when {
                                rt.workerStatus == WorkerStatus.ERROR -> Color(0xFFFB7185)
                                rt.workerStatus == WorkerStatus.PAUSED -> Color(0xFFFBBF24)
                                vm.hasActiveVpnRoute || systemVpnState.isConnected -> Color(0xFF34D399)
                                requireVpnGate -> Color(0xFF38BDF8)
                                else -> Color(0xFF94A3B8)
                            }
                            val isoTag = if (vm.hasActiveVpnRoute) {
                                VmProxyHealthService.normalizeCountryIso(vm.vpnExitCountry)
                                    .ifBlank { IdentityCountry.fromNameOrCode(vm.personaCountry).isoAlpha2 }
                            } else {
                                IdentityCountry.fromNameOrCode(vm.personaCountry).isoAlpha2
                            }
                            Surface(
                                onClick = { onSelectFrontVm(vm.id) },
                                shape = RoundedCornerShape(50),
                                color = if (isViewing) Color(0xFF132642) else Color(0xFF0E1728),
                                border = BorderStroke(
                                    width = if (isViewing) 1.5.dp else 1.dp,
                                    color = if (isViewing) Color(0xFF38BDF8) else Color(0xFF1E2E4A)
                                ),
                                modifier = Modifier.testTag("dock_vm_chip_${idx + 1}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Text(
                                        text = "#${idx + 1} $isoTag",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isViewing) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isViewing) Color.White else Color(0xFFCBD5E1)
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            showFullQueue = true
                            splitMode = StageSplitMode.BALANCED
                        },
                        modifier = Modifier.testTag("toggle_queue_size_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ExpandLess,
                            contentDescription = "Expand device queue",
                            tint = Color(0xFF94A3B8)
                        )
                    }
                }
            }
        } else {
            // Full Expanded Line-by-Line Device Queue (on demand)
            val queueWeight = (1f - stageWeight).coerceAtLeast(0.28f)
            Surface(
                modifier = Modifier
                    .weight(queueWeight)
                    .fillMaxWidth(),
                color = Color(0xFF080E1B),
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                border = BorderStroke(1.dp, Color(0xFF1B2842))
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            QueueFilterChip("All (${runningVms.size})", workerFilter == WorkerFilter.ALL, Color(0xFF38BDF8)) { workerFilter = WorkerFilter.ALL }
                            QueueFilterChip("Active ($workingCount)", workerFilter == WorkerFilter.WORKING, Color(0xFF34D399)) { workerFilter = WorkerFilter.WORKING }
                            QueueFilterChip("Paused ($pausedCount)", workerFilter == WorkerFilter.PAUSED, Color(0xFFFBBF24)) { workerFilter = WorkerFilter.PAUSED }
                            QueueFilterChip("Errors ($errorCount)", workerFilter == WorkerFilter.ERROR, Color(0xFFFB7185)) { workerFilter = WorkerFilter.ERROR }
                        }

                        IconButton(
                            onClick = {
                                showFullQueue = false
                                splitMode = StageSplitMode.FOCUS_FRONT
                            },
                            modifier = Modifier.testTag("toggle_queue_size_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ExpandMore,
                                contentDescription = "Collapse device queue",
                                tint = Color(0xFF94A3B8)
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        itemsIndexed(filteredWorkers, key = { _, pair -> pair.second.id }) { _, (index, vm) ->
                            val rt = ms.runtimes[vm.id] ?: RuntimeOsState()
                            WorkerQueueRow(
                                index = index + 1,
                                vm = vm,
                                runtime = rt,
                                isViewing = frontVm?.id == vm.id,
                                onInspect = {
                                    onSelectFrontVm(vm.id)
                                    showFullQueue = false
                                    splitMode = StageSplitMode.FOCUS_FRONT
                                },
                                onTogglePause = { onTogglePauseVm(vm.id) },
                                onRemove = { onRemoveVm(vm.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Virtual Device (${runningVms.size} live)") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(availableToAdd, key = { _, d -> d.id }) { _, dev ->
                        val ver = VirtualAndroidVersion.fromApi(dev.androidVersionApi)
                        OutlinedButton(
                            onClick = {
                                showAddDialog = false
                                onAddVm(dev.id)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${dev.name} · ${dev.manufacturer} ${dev.deviceModel} (${ver.label})")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showAddDialog = false
                    onSpawnRandomVm()
                }) { Text("Spawn +1 Random") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Close") }
            }
        )
    }

    if (showMasterCountryDialog) {
        val anchorId = frontVm?.id ?: runningVms.firstOrNull()?.id ?: 0L
        val currentCountry = IdentityCountry.fromNameOrCode(frontVm?.personaCountry)
        AlertDialog(
            onDismissRequest = { showMasterCountryDialog = false },
            title = { Text("Country for All ${runningVms.size} Devices") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "1-Click Country Auto-Sync: Automatically sets matching unique Country Names, Addresses, Phones, IANA Timezone, Date/Time, Locale, Google Maps GPS AND fetches unique Country VPN IPs together.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = {
                                showMasterCountryDialog = false
                                onAssignMixedCountries()
                            },
                            leadingIcon = { Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text("Mix Different Countries (1 per device)") },
                            modifier = Modifier.testTag("mix_countries_chip")
                        )
                        IdentityCountry.entries.forEach { country ->
                            FilterChip(
                                selected = currentCountry == country,
                                onClick = {
                                    showMasterCountryDialog = false
                                    onSelectCountry(anchorId, country, true)
                                },
                                label = { Text("${country.code} · ${country.displayName} (${country.defaultTimeZoneId})") }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMasterCountryDialog = false }) { Text("Close") }
            }
        )
    }

    if (showAllVaultDialog) {
        AlertDialog(
            onDismissRequest = { showAllVaultDialog = false },
            title = { Text("All Live Devices Identity & Passwords") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(runningVms, key = { _, d -> d.id }) { idx, dev ->
                        val rt = ms.runtimes[dev.id]
                        val devGeo = VirtualIdentityCatalog.resolveGeoTimezone(dev)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "#${idx + 1} ${dev.name} (${dev.personaCountry} · ${devGeo.gmtLabel})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Zone: ${devGeo.timeZoneId} · GPS: ${devGeo.latitude}, ${devGeo.longitude}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF38BDF8)
                                )
                                Text("${dev.personaFullName} · ${dev.personaPhone}", style = MaterialTheme.typography.labelSmall)
                                Text("Email: ${dev.personaEmail}", style = MaterialTheme.typography.labelSmall)
                                Text("Pass: ${dev.personaPassword}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF34D399))
                                if (!rt?.virtualClipboard.isNullOrBlank()) {
                                    Text("Clip: ${rt?.virtualClipboard}", style = MaterialTheme.typography.labelSmall, color = Color(0xFFA78BFA))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = { onCopyAllVault() },
                        modifier = Modifier.testTag("vault_copy_all_btn")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Copy All")
                    }
                    TextButton(
                        onClick = { onSaveAllVaultToFiles() },
                        modifier = Modifier.testTag("vault_save_txt_btn")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Save .TXT")
                    }
                    TextButton(onClick = { showAllVaultDialog = false }) { Text("Close") }
                }
            }
        )
    }

    if (showGuideDialog) {
        val ctx = LocalContext.current
        val guideText = remember {
            runCatching {
                ctx.assets.open("DroidSpace_Features_Guide.txt").bufferedReader().use { it.readText() }
            }.getOrDefault("Open /DroidSpace_Features_Guide.txt for full instructions.")
        }
        AlertDialog(
            onDismissRequest = { showGuideDialog = false },
            title = { Text("DroidSpace Guide & Copy-Paste Help") },
            text = {
                Column(
                    modifier = Modifier
                        .height(340.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = guideText,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showGuideDialog = false }) { Text("Close") }
            }
        )
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text("Power Off ${runningVms.size} Virtual Devices?") },
            text = { Text("All active background workers and the front device will shut down cleanly.") },
            confirmButton = {
                Button(
                    onClick = {
                        showExitDialog = false
                        onPowerOffAll()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Power Off All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDelayDialog) {
        AlertDialog(
            onDismissRequest = { showDelayDialog = false },
            title = { Text("Anti-Load Random Delay Gap") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Each background device waits its own random duration before running your tap or form input, keeping every step strictly in order so websites don't get overloaded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SyncDelayPreset.entries.forEach { preset ->
                        val selected = ms.syncDelayPreset == preset
                        Surface(
                            onClick = {
                                onSelectSyncDelay(preset)
                                showDelayDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) Color(0xFFA78BFA).copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) Color(0xFFA78BFA) else Color.Transparent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("delay_preset_${preset.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(selected = selected, onClick = null)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = when (preset) {
                                            SyncDelayPreset.INSTANT -> "All devices act at the exact same moment"
                                            SyncDelayPreset.FAST_2_4 -> "Staggers each device randomly between 2 and 4 seconds"
                                            SyncDelayPreset.MEDIUM_2_10 -> "Staggers each device randomly between 2 and 10 seconds"
                                            SyncDelayPreset.SLOW_5_15 -> "Safe heavy-traffic gap: 5 to 15 seconds per device"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDelayDialog = false }) { Text("Close") }
            }
        )
    }

    if (showMasterVpnDialog) {
        val sysVpnState by SystemVpnStateHolder.state.collectAsStateWithLifecycle()
        val frontCountryIso = frontVm?.let { IdentityCountry.fromNameOrCode(it.personaCountry).isoAlpha2 } ?: "AUTO"
        var syncCountryToVpn by remember { mutableStateOf(!sysVpnState.strictCountryLock) }
        var showBulkInput by remember { mutableStateOf(false) }
        var bulkProxyText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showMasterVpnDialog = false },
            title = {
                Text("Per-Device Unique VPN / IP (${runningVms.count { it.hasActiveVpnRoute }}/${runningVms.size})")
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (ms.isVpnOperationBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    if (ms.vpnOperationStatus.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = ms.vpnOperationStatus,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF38BDF8),
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }

                    OpenSourceVpnControlPanel(
                        accent = Color(0xFF22D3EE),
                        isDark = true,
                        compact = true,
                        defaultCountryCode = frontCountryIso,
                        onConnectOpenVpn = onConnectOpenVpn,
                        onDisconnectOpenVpn = onDisconnectOpenVpn,
                        onVpnBookPasswordChange = onVpnBookPasswordChange
                    )

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF1E293B),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Strict Lock ON ensures every device (even 6+ profiles) only accepts exit IPs matching its assigned country — never mixing e.g. Indonesia IPs onto India VMs.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFCBD5E1),
                            modifier = Modifier.padding(8.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Strict Country Lock (Exact Country Only)", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Rejects wrong-country exit IPs instead of mixing regions",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = sysVpnState.strictCountryLock,
                            onCheckedChange = { locked ->
                                SystemVpnStateHolder.setStrictCountryLock(locked)
                                if (locked) syncCountryToVpn = false
                            },
                            modifier = Modifier.testTag("master_vpn_strict_lock_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Sync Country, Timezone & GPS to Proxy", style = MaterialTheme.typography.labelLarge)
                            Text(
                                if (sysVpnState.strictCountryLock) {
                                    "Turn off Strict Lock above if you want profile country to follow any available proxy"
                                } else {
                                    "Auto-aligns each device's clock & location to its proxy country"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = syncCountryToVpn && !sysVpnState.strictCountryLock,
                            enabled = !sysVpnState.strictCountryLock,
                            onCheckedChange = { syncCountryToVpn = it }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onAutoAssignUniqueVpnIps(syncCountryToVpn) },
                            enabled = !ms.isVpnOperationBusy,
                            modifier = Modifier.weight(1f).testTag("vpn_auto_fetch_btn")
                        ) {
                            Text("Auto-Fetch IPs", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = onEnableOrbotMultiVpn,
                            enabled = !ms.isVpnOperationBusy,
                            modifier = Modifier.weight(1f).testTag("vpn_orbot_multi_btn")
                        ) {
                            Text("Orbot / Tor", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showBulkInput = !showBulkInput },
                            modifier = Modifier.weight(1f).testTag("vpn_toggle_bulk_btn")
                        ) {
                            Text(if (showBulkInput) "Hide List" else "Custom Proxies", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = onDisableAllVpn,
                            enabled = !ms.isVpnOperationBusy,
                            modifier = Modifier.weight(1f).testTag("vpn_disable_all_btn")
                        ) {
                            Text("All Direct", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    if (showBulkInput) {
                        OutlinedTextField(
                            value = bulkProxyText,
                            onValueChange = { bulkProxyText = it },
                            label = { Text("Paste 1 proxy per line") },
                            placeholder = { Text("ip:port or socks5://user:pass@host:port") },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth().testTag("vpn_bulk_input")
                        )
                        Button(
                            onClick = { onApplyBulkProxies(bulkProxyText, syncCountryToVpn) },
                            enabled = bulkProxyText.isNotBlank() && !ms.isVpnOperationBusy,
                            modifier = Modifier.fillMaxWidth().testTag("vpn_apply_bulk_btn")
                        ) {
                            Text("Apply & Verify Custom List")
                        }
                    }

                    Text(
                        text = "Active Devices (${runningVms.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        runningVms.forEachIndexed { idx, dev ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        val desiredCountry = IdentityCountry.fromNameOrCode(dev.personaCountry)
                                        val exitIso = VmProxyHealthService.normalizeCountryIso(dev.vpnExitCountry)
                                        val isCountryMismatch = dev.hasActiveVpnRoute &&
                                            exitIso.length == 2 &&
                                            exitIso != desiredCountry.isoAlpha2
                                        Text(
                                            text = "#${idx + 1} ${dev.name} (${desiredCountry.code})",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val routeLine = when {
                                            isCountryMismatch ->
                                                "MISMATCH ${dev.vpnExitIp} ($exitIso ≠ ${desiredCountry.isoAlpha2}) · Tap Refresh"
                                            dev.hasActiveVpnRoute && dev.vpnExitIp.isNotBlank() ->
                                                "${dev.vpnExitIp} (${exitIso.ifBlank { "VPN" }}) · ${dev.vpnLatencyMs}ms"
                                            dev.hasActiveVpnRoute ->
                                                "${dev.vpnProtocol}: ${dev.vpnHost}:${dev.vpnPort} (${dev.vpnStatusLabel})"
                                            else ->
                                                "NO VPN · Direct Host IP (${dev.vpnStatusLabel})"
                                        }
                                        Text(
                                            text = routeLine,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = when {
                                                isCountryMismatch -> Color(0xFFFBBF24)
                                                dev.hasActiveVpnRoute -> Color(0xFF34D399)
                                                else -> Color(0xFFFB7185)
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onTestVmVpnIp(dev.id) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "Test ${dev.name} IP",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    TextButton(
                                        onClick = { onToggleVmVpn(dev.id) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = if (dev.vpnEnabled) "ON" else "OFF",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (dev.vpnEnabled) Color(0xFF34D399) else Color(0xFF94A3B8)
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            showMasterVpnDialog = false
                                            onOpenCustomizer(dev.id)
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("Edit", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMasterVpnDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun QueueFilterChip(
    label: String,
    selected: Boolean,
    color: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) color.copy(alpha = 0.22f) else Color(0xFF10192D),
        border = BorderStroke(1.dp, if (selected) color else Color(0xFF1E293B))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) color else Color(0xFF94A3B8),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun StatusPill(status: WorkerStatus) {
    val (label, color) = when (status) {
        WorkerStatus.WORKING -> "WORKING" to Color(0xFF34D399)
        WorkerStatus.IDLE -> "READY" to Color(0xFF38BDF8)
        WorkerStatus.PAUSED -> "PAUSED" to Color(0xFFFBBF24)
        WorkerStatus.ERROR -> "ERROR" to Color(0xFFFB7185)
    }
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.18f)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WorkerQueueRow(
    index: Int,
    vm: VirtualDeviceEntity,
    runtime: RuntimeOsState,
    isViewing: Boolean,
    onInspect: () -> Unit,
    onTogglePause: () -> Unit,
    onRemove: () -> Unit
) {
    val accent = AccentPaletteOption.fromKey(vm.accentColorKey).color
    val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
    val statusColor = when (runtime.workerStatus) {
        WorkerStatus.WORKING -> Color(0xFF34D399)
        WorkerStatus.IDLE -> Color(0xFF38BDF8)
        WorkerStatus.PAUSED -> Color(0xFFFBBF24)
        WorkerStatus.ERROR -> Color(0xFFFB7185)
    }
    val borderColor by animateColorAsState(
        targetValue = when {
            runtime.workerStatus == WorkerStatus.ERROR -> Color(0xFFFB7185)
            isViewing -> accent
            else -> Color(0xFF1D2B46)
        },
        label = "worker_border"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = {},
                onDoubleClick = onInspect
            )
            .testTag("worker_row_${vm.id}"),
        shape = RoundedCornerShape(14.dp),
        color = if (isViewing) Color(0xFF13203A) else Color(0xFF0D1526),
        border = BorderStroke(if (isViewing || runtime.workerStatus == WorkerStatus.ERROR) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Index + Status Indicator
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(statusColor.copy(alpha = 0.18f))
                    .border(1.dp, statusColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$index",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = vm.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = "${vm.manufacturer} · ${androidVer.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        maxLines = 1
                    )
                }

                val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
                val vpnBadge = when {
                    vm.hasActiveVpnRoute && vm.vpnExitIp.isNotBlank() -> vm.vpnExitIp
                    vm.hasActiveVpnRoute -> vm.vpnHost
                    else -> "NO-VPN"
                }
                val clipBadge = if (runtime.virtualClipboard.isNotBlank()) " · Clip: ${runtime.virtualClipboard.take(14)}" else ""
                val statusText = when {
                    runtime.workerError != null -> "ERROR: ${runtime.workerError}"
                    runtime.workerStatus == WorkerStatus.PAUSED -> "Paused (Stopped)"
                    else -> "IP:$vpnBadge · ${geo.country.code} (${geo.gmtLabel}) · ${vm.personaFirstName}$clipBadge · ${runtime.workerActivity}"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = when (runtime.workerStatus) {
                        WorkerStatus.ERROR -> Color(0xFFFB7185)
                        WorkerStatus.PAUSED -> Color(0xFFFBBF24)
                        else -> Color(0xFF94A3B8)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Eye (Inspect / Bring to Front) Button
            IconButton(
                onClick = onInspect,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (isViewing) accent.copy(alpha = 0.25f) else Color(0xFF17233B))
                    .testTag("inspect_vm_eye_${vm.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Visibility,
                    contentDescription = "Inspect ${vm.name} on front screen",
                    tint = if (isViewing) accent else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Pause / Resume Button
            IconButton(
                onClick = onTogglePause,
                modifier = Modifier.size(34.dp).testTag("pause_vm_btn_${vm.id}")
            ) {
                Icon(
                    imageVector = if (runtime.workerStatus == WorkerStatus.PAUSED) Icons.Default.PlayArrow else Icons.Default.Pause,
                    contentDescription = if (runtime.workerStatus == WorkerStatus.PAUSED) "Resume device" else "Pause device",
                    tint = if (runtime.workerStatus == WorkerStatus.PAUSED) Color(0xFF34D399) else Color(0xFFFBBF24),
                    modifier = Modifier.size(18.dp)
                )
            }

            // Close / Stop Device Button
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Stop device",
                    tint = Color(0xFFFB7185),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun FrontDeviceStage(
    vm: VirtualDeviceEntity,
    runtime: RuntimeOsState,
    files: List<VirtualFileEntity>,
    customApps: List<VirtualInstalledAppEntity>,
    storage: StorageBreakdown,
    accent: Color,
    syncAllEnabled: Boolean,
    syncInputMode: SyncInputMode,
    activeFieldCategory: FormFieldCategory?,
    activeFieldEffectiveUnique: Boolean,
    webViewPool: MultiWebViewPool,
    syncEvents: SharedFlow<MultiSyncCommand>,
    onEmitBrowserSync: (MultiSyncCommand) -> Unit,
    onToggleSyncInputMode: () -> Unit,
    onToggleActiveFieldUnique: () -> Unit,
    onFieldEvent: (String, String, FormFieldCategory, String, Boolean) -> Unit,
    onChoiceEvent: (String, String, String, Int, Boolean, Boolean) -> Unit,
    onFormSubmit: (String) -> Unit,
    onWebCopy: (String) -> Unit,
    onTriggerCopyAll: () -> Unit,
    onTriggerPasteAll: (Boolean) -> Unit,
    onTriggerGrabOtp: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onSavePassword: (String) -> Unit,
    onOpenTab: (String) -> Unit,
    onSwitchTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onSelectCountry: (IdentityCountry, Boolean) -> Unit,
    onTriggerSmartFill: () -> Unit,
    onShufflePersona: () -> Unit,
    onWebViewportMeasured: (Int, Int) -> Unit,
    onBrowserLoaded: (String, String, String?) -> Unit,
    onBrowserError: (String?) -> Unit,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onClearCache: () -> Unit,
    onLaunchApp: (VirtualAppId) -> Unit,
    onLaunchCustomApp: (VirtualInstalledAppEntity) -> Unit,
    onVirtualBack: () -> Boolean,
    onVirtualHome: () -> Unit,
    onToggleRecents: () -> Unit,
    onCloseRecentApp: (VirtualAppId) -> Unit,
    onClearAllRecents: () -> Unit,
    onToggleAppDrawer: (Boolean) -> Unit,
    onToggleQuickSettings: (Boolean?) -> Unit,
    onUnlockDevice: () -> Unit,
    onLockDevice: () -> Unit,
    onToggleWifi: () -> Unit,
    onToggleData: () -> Unit,
    onNavigateFilesPath: (String) -> Unit,
    onNavigateFilesUp: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onSaveFile: (String, String, Long?, String?) -> Unit,
    onDeleteFile: (VirtualFileEntity) -> Unit,
    onInstallApp: (VirtualAppId) -> Unit,
    onUninstallApp: (VirtualAppId) -> Unit,
    onInstallCustomApp: (String, String, String, String, String, Int, Int, String) -> Unit,
    onUninstallCustomApp: (VirtualInstalledAppEntity) -> Unit,
    onOpenUrlInBrowser: (String) -> Unit,
    onRunTerminalCommand: (String) -> Unit,
    onOpenCustomizer: () -> Unit,
    onRebootSingle: () -> Unit,
    onShowMessage: (String) -> Unit,
    onConnectOpenVpn: (OpenSourceVpnProvider, String, String) -> Unit = { _, _, _ -> },
    onDisconnectOpenVpn: () -> Unit = {},
    onVpnBookPasswordChange: (String) -> Unit = {},
    requireVpnGate: Boolean = false,
    vpnGateStatusText: String = "",
    isVpnBusy: Boolean = false,
    onRetryVpn: () -> Unit = {},
    onOpenVpnModal: () -> Unit = {},
    onAllowDirectIp: () -> Unit = {}
) {
    val systemVpnState by SystemVpnStateHolder.state.collectAsStateWithLifecycle()
    val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
    val installedApps = remember(vm.installedPackagesCsv) {
        vm.installedPackages.mapNotNull { VirtualAppId.fromPackage(it) }.map { VirtualAppCatalog.specFor(it) }
    }

    if (runtime.bootPhase == BootPhase.BOOTING) {
        BootSplashOverlay(
            vm = vm,
            androidVer = androidVer,
            progress = runtime.bootProgress,
            statusText = runtime.bootStatusText,
            accent = accent
        )
        return
    }

    val hostDensity = LocalDensity.current
    val scaledDensity = Density(
        density = hostDensity.density * 0.86f,
        fontScale = hostDensity.fontScale
    )

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        Column(modifier = Modifier.fillMaxSize()) {
            VirtualStatusBar(
                vm = vm,
                runtime = runtime,
                accent = accent,
                onOpenQuickSettings = { onToggleQuickSettings(null) }
            )

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                VirtualWallpaperLayer(vm = vm)

                if (runtime.openCustomApp != null) {
                    VirtualCustomAppContainer(
                        app = runtime.openCustomApp,
                        vm = vm,
                        accent = accent,
                        isDark = vm.forceDarkMode,
                        onShowMessage = onShowMessage,
                        onBackToHome = onVirtualHome,
                        onOpenInChrome = { onOpenUrlInBrowser(runtime.openCustomApp.launchUrl) },
                        isMultiInstance = true,
                        syncEvents = syncEvents,
                        syncAllEnabled = syncAllEnabled,
                        syncInputMode = syncInputMode,
                        activeFieldCategory = activeFieldCategory,
                        activeFieldEffectiveUnique = activeFieldEffectiveUnique,
                        webViewPool = webViewPool,
                        onEmitSync = onEmitBrowserSync,
                        onToggleSyncInputMode = onToggleSyncInputMode,
                        onToggleActiveFieldUnique = onToggleActiveFieldUnique,
                        onFieldEvent = onFieldEvent,
                        onChoiceEvent = onChoiceEvent,
                        onFormSubmit = onFormSubmit,
                        onWebCopy = onWebCopy,
                        onTriggerCopyAll = onTriggerCopyAll,
                        onTriggerPasteAll = onTriggerPasteAll,
                        onTriggerGrabOtp = onTriggerGrabOtp,
                        onToggleDesktopMode = onToggleDesktopMode,
                        onSavePassword = onSavePassword,
                        onSelectCountry = onSelectCountry,
                        onTriggerSmartFill = onTriggerSmartFill,
                        onShufflePersona = onShufflePersona,
                        onWebViewportMeasured = onWebViewportMeasured,
                        onBrowserLoaded = onBrowserLoaded,
                        onBrowserError = onBrowserError,
                        onDisableVpn = {
                            onUpdateVm(vm.copy(vpnEnabled = false, vpnExitIp = "", vpnStatusLabel = "Direct"))
                        },
                        requireVpnGate = requireVpnGate,
                        vpnGateStatusText = vpnGateStatusText,
                        isVpnBusy = isVpnBusy,
                        onRetryVpn = onRetryVpn,
                        onOpenVpnModal = onOpenVpnModal,
                        onAllowDirectIp = onAllowDirectIp
                    )
                } else if (runtime.openAppId == null) {
                    VirtualHomeScreen(
                        vm = vm,
                        installedApps = installedApps,
                        customApps = customApps,
                        storageBreakdown = storage,
                        runtime = runtime,
                        accent = accent,
                        onLaunchApp = onLaunchApp,
                        onLaunchCustomApp = onLaunchCustomApp,
                        onOpenDrawer = { onToggleAppDrawer(true) },
                        onOpenCustomizer = onOpenCustomizer
                    )
                } else {
                    VirtualAppHost(
                        appId = runtime.openAppId,
                        vm = vm,
                        files = files,
                        customApps = customApps,
                        storageBreakdown = storage,
                        runtime = runtime,
                        accent = accent,
                        onUpdateVm = onUpdateVm,
                        onClearCache = onClearCache,
                        onNavigateFilesPath = onNavigateFilesPath,
                        onNavigateFilesUp = onNavigateFilesUp,
                        onCreateFolder = onCreateFolder,
                        onSaveFile = onSaveFile,
                        onDeleteFile = onDeleteFile,
                        onInstallApp = onInstallApp,
                        onUninstallApp = onUninstallApp,
                        onInstallCustomApp = onInstallCustomApp,
                        onUninstallCustomApp = onUninstallCustomApp,
                        onLaunchCustomApp = onLaunchCustomApp,
                        onOpenUrlInBrowser = onOpenUrlInBrowser,
                        onLaunchApp = onLaunchApp,
                        onRunTerminalCommand = onRunTerminalCommand,
                        onOpenCustomizer = onOpenCustomizer,
                        onShowMessage = onShowMessage,
                        isMultiInstance = true,
                        syncEvents = syncEvents,
                        syncAllEnabled = syncAllEnabled,
                        syncInputMode = syncInputMode,
                        activeFieldCategory = activeFieldCategory,
                        activeFieldEffectiveUnique = activeFieldEffectiveUnique,
                        webViewPool = webViewPool,
                        onEmitSync = onEmitBrowserSync,
                        onToggleSyncInputMode = onToggleSyncInputMode,
                        onToggleActiveFieldUnique = onToggleActiveFieldUnique,
                        onFieldEvent = onFieldEvent,
                        onChoiceEvent = onChoiceEvent,
                        onFormSubmit = onFormSubmit,
                        onWebCopy = onWebCopy,
                        onTriggerCopyAll = onTriggerCopyAll,
                        onTriggerPasteAll = onTriggerPasteAll,
                        onTriggerGrabOtp = onTriggerGrabOtp,
                        onToggleDesktopMode = onToggleDesktopMode,
                        onSavePassword = onSavePassword,
                        onOpenTab = onOpenTab,
                        onSwitchTab = onSwitchTab,
                        onCloseTab = onCloseTab,
                        onSelectCountry = onSelectCountry,
                        onTriggerSmartFill = onTriggerSmartFill,
                        onShufflePersona = onShufflePersona,
                        onWebViewportMeasured = onWebViewportMeasured,
                        onBrowserLoaded = onBrowserLoaded,
                        onBrowserError = onBrowserError,
                        onConnectOpenVpn = onConnectOpenVpn,
                        onDisconnectOpenVpn = onDisconnectOpenVpn,
                        onVpnBookPasswordChange = onVpnBookPasswordChange,
                        requireVpnGate = requireVpnGate,
                        vpnGateStatusText = vpnGateStatusText,
                        isVpnBusy = isVpnBusy,
                        onRetryVpn = onRetryVpn,
                        onOpenVpnModal = onOpenVpnModal,
                        onAllowDirectIp = onAllowDirectIp
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = runtime.showAppDrawer,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150))
                ) {
                    VirtualAppDrawerOverlay(
                        apps = installedApps,
                        customApps = customApps,
                        accent = accent,
                        isDark = vm.forceDarkMode,
                        iconShape = IconShapeOption.fromKey(vm.iconShapeKey),
                        onLaunchApp = onLaunchApp,
                        onLaunchCustomApp = onLaunchCustomApp,
                        onClose = { onToggleAppDrawer(false) }
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = runtime.showRecentsOverlay,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150))
                ) {
                    VirtualRecentsOverlay(
                        recentApps = runtime.recentApps,
                        accent = accent,
                        onSelectApp = onLaunchApp,
                        onFloatApp = null,
                        onCloseApp = onCloseRecentApp,
                        onClearAll = onClearAllRecents,
                        onDismiss = onToggleRecents
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = runtime.showQuickSettings,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150))
                ) {
                    VirtualQuickSettingsOverlay(
                        vm = vm,
                        runtime = runtime,
                        storage = storage,
                        accent = accent,
                        onDismiss = { onToggleQuickSettings(false) },
                        onToggleWifi = onToggleWifi,
                        onToggleData = onToggleData,
                        onToggleDarkMode = { onUpdateVm(vm.copy(forceDarkMode = !vm.forceDarkMode)) },
                        onBrightnessChange = { onUpdateVm(vm.copy(brightnessPercent = it)) },
                        onLockDevice = onLockDevice,
                        onOpenCustomizer = onOpenCustomizer,
                        onReboot = onRebootSingle,
                        onToggleOpenVpn = {
                            if (systemVpnState.phase == SystemVpnPhase.CONNECTED ||
                                systemVpnState.phase == SystemVpnPhase.CONNECTING
                            ) {
                                onDisconnectOpenVpn()
                            } else {
                                onConnectOpenVpn(OpenSourceVpnProvider.AUTO_ALL, "AUTO", "")
                            }
                        }
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = runtime.isLocked,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150))
                ) {
                    VirtualLockScreenOverlay(
                        vm = vm,
                        accent = accent,
                        onUnlock = onUnlockDevice
                    )
                }
            }

            if (!runtime.isLocked) {
                VirtualNavigationBar(
                    navStyle = NavStyleOption.fromKey(vm.navStyleKey),
                    accent = accent,
                    onBack = { onVirtualBack() },
                    onHome = onVirtualHome,
                    onRecents = onToggleRecents
                )
            }
        }
    }
}

@Composable
private fun MultiBackgroundWebViewRunner(
    runningVms: List<VirtualDeviceEntity>,
    frontVmId: Long?,
    frontViewportPx: Pair<Int, Int>,
    runtimes: Map<Long, RuntimeOsState>,
    syncAllEnabled: Boolean,
    syncInputMode: SyncInputMode,
    syncEvents: SharedFlow<MultiSyncCommand>,
    webViewPool: MultiWebViewPool,
    onBrowserLoaded: (Long, String, String, String?) -> Unit,
    onBrowserError: (Long, String?) -> Unit,
    onWebCopy: (Long, String) -> Unit,
    requireVpnGate: Boolean = false,
    vpnGateStatusText: String = ""
) {
    // Only extract lightweight power/visibility keys so timer countdowns & telemetry never re-trigger WebView loops
    val powerStateSignature = runningVms.associate { vm ->
        val rt = runtimes[vm.id]
        val resolvedTab = if (rt?.openCustomApp != null) "app_${rt.openCustomApp.id}" else (rt?.activeTabId ?: "tab_1")
        vm.id to Triple(
            resolvedTab,
            rt?.workerStatus == WorkerStatus.PAUSED,
            vm.id == frontVmId
        )
    }

    LaunchedEffect(powerStateSignature) {
        powerStateSignature.forEach { (vmId, state) ->
            webViewPool.syncTabPowerState(
                vmId = vmId,
                activeTabId = state.first,
                isPaused = state.second,
                isFrontVm = state.third
            )
        }
    }

    val backgroundBrowserVms = runningVms.filter { vm ->
        if (vm.id == frontVmId) return@filter false
        val rt = runtimes[vm.id] ?: return@filter false
        val isBrowser = rt.openCustomApp != null ||
            rt.openAppId == VirtualAppId.BROWSER_CHROME ||
            rt.openAppId == VirtualAppId.BROWSER_SAMSUNG ||
            rt.openAppId == VirtualAppId.BROWSER_FIREFOX ||
            rt.openAppId == VirtualAppId.BROWSER_BRAVE
        isBrowser && rt.workerStatus != WorkerStatus.PAUSED
    }

    if (backgroundBrowserVms.isEmpty()) return

    // Stagger WebView instantiation (one background VM per 150ms) to prevent ANR on 6-24 live VMs
    var staggeredLimit by remember { mutableIntStateOf(1) }
    LaunchedEffect(backgroundBrowserVms.size) {
        if (staggeredLimit < backgroundBrowserVms.size) {
            for (i in (staggeredLimit + 1)..backgroundBrowserVms.size) {
                delay(150L)
                staggeredLimit = i
            }
        }
    }

    val latestSyncAll = rememberUpdatedState(syncAllEnabled)
    val latestSyncMode = rememberUpdatedState(syncInputMode)
    val liveExitGeoVersion by LiveExitGeoRegistry.version.collectAsStateWithLifecycle()
    val systemVpnState by SystemVpnStateHolder.state.collectAsStateWithLifecycle()

    Box(modifier = Modifier.size(1.dp).clipToBounds()) {
        backgroundBrowserVms.take(staggeredLimit).forEach { bgVm ->
            val rt = runtimes[bgVm.id] ?: RuntimeOsState()
            val latestRt = rememberUpdatedState(rt)
            val latestBgVm = rememberUpdatedState(bgVm)
            val engine = when (rt.openAppId) {
                VirtualAppId.BROWSER_SAMSUNG -> VirtualBrowserEngine.SAMSUNG
                VirtualAppId.BROWSER_FIREFOX -> VirtualBrowserEngine.FIREFOX
                VirtualAppId.BROWSER_BRAVE -> VirtualBrowserEngine.BRAVE
                else -> VirtualBrowserEngine.CHROME
            }
            val desktopMode = rt.browserDesktopMode
            val ver = VirtualAndroidVersion.fromApi(bgVm.androidVersionApi)
            val headers = remember(
                bgVm,
                ver,
                engine,
                desktopMode,
                liveExitGeoVersion,
                systemVpnState.phase,
                systemVpnState.exitIp,
                systemVpnState.countryCode,
                systemVpnState.timeZoneId
            ) {
                if (!bgVm.browserSpoofEnabled && !desktopMode) emptyMap()
                else buildBrowserClientHints(bgVm, ver, engine, desktopMode)
            }
            val latestHeaders = rememberUpdatedState(headers)
            val customApp = rt.openCustomApp
            val tabs = if (customApp != null) {
                listOf(BrowserTabState(tabId = "app_${customApp.id}", title = customApp.appName, url = customApp.launchUrl))
            } else {
                rt.browserTabs.ifEmpty { listOf(BrowserTabState(url = rt.browserUrl)) }
            }
            val activeTab = if (customApp != null) {
                tabs.first()
            } else {
                tabs.find { it.tabId == rt.activeTabId } ?: tabs.first()
            }

            LaunchedEffect(bgVm.id, tabs) {
                webViewPool.retainOnlyTabs(bgVm.id, tabs.map { it.tabId }.toSet())
            }

            val bgSizeModifier = with(LocalDensity.current) {
                if (frontViewportPx.first > 0 && frontViewportPx.second > 0) {
                    Modifier.requiredSize(frontViewportPx.first.toDp(), frontViewportPx.second.toDp())
                } else {
                    Modifier.requiredSize(360.dp, 520.dp)
                }
            }

            LaunchedEffect(
                bgVm,
                engine,
                desktopMode,
                liveExitGeoVersion,
                systemVpnState.phase,
                systemVpnState.exitIp,
                systemVpnState.countryCode,
                systemVpnState.timeZoneId,
                requireVpnGate,
                vpnGateStatusText
            ) {
                webViewPool.syncAllTabsForVm(
                    vm = bgVm,
                    engine = engine,
                    desktopMode = desktopMode,
                    requireVpnGate = requireVpnGate,
                    vpnGateStatusText = vpnGateStatusText
                )
            }

            var bgRecreateNonce by remember(bgVm.id, activeTab.tabId, engine) { mutableIntStateOf(0) }
            var bgCrashCount by remember(bgVm.id, activeTab.tabId, engine) { mutableIntStateOf(0) }

            key(bgVm.id, activeTab.tabId, engine, bgRecreateNonce) {
                Box(modifier = bgSizeModifier.alpha(0f)) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            webViewPool.acquire(
                                context = ctx,
                                vm = bgVm,
                                tabId = activeTab.tabId,
                                engine = engine,
                                desktopMode = desktopMode,
                                initialUrl = activeTab.url,
                                isSyncSource = false,
                                allowAudio = false,
                                syncAllEnabled = latestSyncAll.value,
                                onEmitSync = {},
                                onPageLoaded = { loadedUrl, title ->
                                    onBrowserLoaded(bgVm.id, loadedUrl, activeTab.tabId, title)
                                },
                                onPageError = { err -> onBrowserError(bgVm.id, err) },
                                onProgressChanged = {},
                                onFieldEvent = { _, _, _, _, _ -> },
                                onWebCopy = { copied -> onWebCopy(bgVm.id, copied) },
                                onRenderProcessCrashed = {
                                    if (bgCrashCount < 2) {
                                        bgCrashCount++
                                        bgRecreateNonce++
                                    } else {
                                        onBrowserError(bgVm.id, "Renderer paused to save memory")
                                    }
                                },
                                requireVpnGate = requireVpnGate,
                                vpnGateStatusText = vpnGateStatusText
                            ).apply {
                                visibility = android.view.View.INVISIBLE
                            }
                        },
                        update = { wv ->
                            if (wv.visibility != android.view.View.INVISIBLE) {
                                wv.visibility = android.view.View.INVISIBLE
                            }
                        }
                    )
                }
            }

            LaunchedEffect(syncEvents, bgVm.id) {
                syncEvents.collect { cmd ->
                    val curRt = latestRt.value
                    val curVm = latestBgVm.value
                    if (cmd.targetVmId != null && cmd.targetVmId != curVm.id) return@collect
                    val isDirectTarget = cmd.targetVmId == curVm.id
                    val curSyncAll = latestSyncAll.value
                    val curSyncMode = latestSyncMode.value
                    val targetTab = when (cmd) {
                        is MultiSyncCommand.NavigateUrl -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.BrowserBack -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.BrowserReload -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.BrowserWipe -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.BrowserScroll -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.BrowserTap -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.CopySelection -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.SmartPasteSync -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.SmartInputSync -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.SmartAutoFillForm -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.SmartChoiceSync -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.FormSubmitSync -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.ExtractOtpSync -> cmd.tabId ?: curRt.activeTabId
                        is MultiSyncCommand.ToggleDesktopMode -> cmd.tabId ?: curRt.activeTabId
                        else -> curRt.activeTabId
                    }
                    val wv = webViewPool.getWebView(curVm.id, targetTab) ?: return@collect

                    if (cmd is MultiSyncCommand.SmartAutoFillForm) {
                        if (isDirectTarget || cmd.includeFrontVm || cmd.sourceVmId != curVm.id) {
                            wv.evaluateJavascript(BrowserFormScripts.buildSmartAutoFillJs(curVm), null)
                        }
                        return@collect
                    }
                    if (cmd is MultiSyncCommand.CopySelection) {
                        if (isDirectTarget || curSyncAll) {
                            wv.evaluateJavascript("window.__dsCopyCurrentContext && window.__dsCopyCurrentContext();", null)
                        }
                        return@collect
                    }
                    if (cmd is MultiSyncCommand.ExtractOtpSync) {
                        if (isDirectTarget || curSyncAll) {
                            wv.evaluateJavascript("window.__dsExtractOtpAndCopy && window.__dsExtractOtpAndCopy();", null)
                        }
                        return@collect
                    }
                    if (cmd is MultiSyncCommand.SmartPasteSync) {
                        if (isDirectTarget || (curSyncAll && cmd.sourceVmId != curVm.id)) {
                            val toPaste = if (cmd.pasteSameAsSource) {
                                cmd.fallbackClipboard
                            } else {
                                VirtualIdentityCatalog.resolveClipboardForPaste(curRt.virtualClipboard, cmd.fallbackClipboard)
                            }
                            wv.evaluateJavascript(
                                BrowserFormScripts.buildApplySyncedInputJs(cmd.selectorHint, cmd.category, toPaste, "#A78BFA"),
                                null
                            )
                        }
                        return@collect
                    }
                    if (cmd is MultiSyncCommand.ToggleDesktopMode) {
                        if (isDirectTarget || curSyncAll) {
                            val vmEngine = when (curRt.openAppId) {
                                VirtualAppId.BROWSER_SAMSUNG -> VirtualBrowserEngine.SAMSUNG
                                VirtualAppId.BROWSER_FIREFOX -> VirtualBrowserEngine.FIREFOX
                                VirtualAppId.BROWSER_BRAVE -> VirtualBrowserEngine.BRAVE
                                else -> VirtualBrowserEngine.CHROME
                            }
                            webViewPool.syncVmIdentityIfChanged(curVm, targetTab, vmEngine, cmd.desktopMode)
                        }
                        return@collect
                    }
                    if (!isDirectTarget && (!curSyncAll || cmd.sourceVmId == curVm.id)) return@collect
                    when (cmd) {
                        is MultiSyncCommand.NavigateUrl -> {
                            wv.loadUrl(cmd.url, latestHeaders.value)
                        }
                        is MultiSyncCommand.BrowserBack -> if (wv.canGoBack()) wv.goBack()
                        is MultiSyncCommand.BrowserReload -> wv.reload()
                        is MultiSyncCommand.BrowserWipe -> {
                            wv.evaluateJavascript("window.__dsWipeVmStorage && window.__dsWipeVmStorage();", null)
                            wv.clearCache(true)
                            wv.clearHistory()
                            wv.loadUrl(curRt.browserUrl, latestHeaders.value)
                        }
                        is MultiSyncCommand.BrowserScroll -> {
                            webViewPool.markScrollSuppressed(curVm.id, targetTab, System.currentTimeMillis() + 350L)
                            wv.evaluateJavascript(
                                "window.scrollTo({ top: Math.max(0, (document.documentElement.scrollHeight - window.innerHeight) * ${cmd.fractionY}), behavior: 'auto' });",
                                null
                            )
                        }
                        is MultiSyncCommand.BrowserTap -> {
                            wv.evaluateJavascript(
                                BrowserFormScripts.buildSmartTapJs(
                                    normX = cmd.normX,
                                    normY = cmd.normY,
                                    selectorHint = cmd.selectorHint,
                                    domPath = cmd.domPath,
                                    targetText = cmd.targetText,
                                    targetTag = cmd.targetTag
                                ),
                                null
                            )
                        }
                        is MultiSyncCommand.SmartInputSync -> {
                            val resolvedVal = VirtualIdentityCatalog.resolveSyncedInputValue(
                                targetVm = curVm,
                                sourceVmId = cmd.sourceVmId,
                                category = cmd.category,
                                rawTypedValue = cmd.rawValue,
                                syncMode = curSyncMode,
                                perFieldUniqueOverride = cmd.overrideUnique
                            )
                            wv.evaluateJavascript(
                                BrowserFormScripts.buildApplySyncedInputJs(cmd.selectorHint, cmd.category, resolvedVal),
                                null
                            )
                        }
                        is MultiSyncCommand.SmartChoiceSync -> {
                            wv.evaluateJavascript(
                                BrowserFormScripts.buildApplyChoiceJs(
                                    selectorHint = cmd.selectorHint,
                                    selectedValue = cmd.selectedValue,
                                    selectedIndex = cmd.selectedIndex,
                                    isChecked = cmd.isChecked,
                                    isCheckboxOrRadio = cmd.isCheckboxOrRadio
                                ),
                                null
                            )
                        }
                        is MultiSyncCommand.FormSubmitSync -> {
                            wv.evaluateJavascript(BrowserFormScripts.buildFormSubmitJs(cmd.selectorHint), null)
                        }
                        else -> {}
                    }
                }
            }
        }
    }
}
