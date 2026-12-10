package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncDisabled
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
import kotlinx.coroutines.flow.SharedFlow

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.FilterChip
import com.example.model.IdentityCountry
import com.example.viewmodel.BrowserTabState

private enum class WorkerFilter { ALL, WORKING, PAUSED, ERROR }
private enum class StageSplitMode { BALANCED, FOCUS_FRONT, EXPAND_QUEUE }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MultiVmSessionScreen(
    uiState: DroidSpaceUiState,
    calculateStorage: (VirtualDeviceEntity, List<VirtualFileEntity>) -> StorageBreakdown,
    syncEvents: SharedFlow<MultiSyncCommand>,
    onEmitBrowserSync: (MultiSyncCommand) -> Unit,
    onBroadcastUrl: (String) -> Unit,
    onToggleSyncAll: () -> Unit,
    onToggleSyncInputMode: () -> Unit,
    onToggleActiveFieldUnique: () -> Unit,
    onReportFieldEvent: (Long, String, String, FormFieldCategory, String, Boolean) -> Unit,
    onReportWebCopy: (Long, String) -> Unit,
    onTriggerCopyAll: (Long) -> Unit,
    onTriggerPasteAll: (Long, Boolean) -> Unit,
    onSavePassword: (Long, String) -> Unit,
    onOpenTab: (Long, String) -> Unit,
    onSwitchTab: (Long, String) -> Unit,
    onCloseTab: (Long, String) -> Unit,
    onSelectCountry: (Long, IdentityCountry, Boolean) -> Unit,
    onTriggerSmartAutoFill: (Long) -> Unit,
    onShufflePersona: (Long) -> Unit,
    onSelectFrontVm: (Long) -> Unit,
    onTogglePauseVm: (Long) -> Unit,
    onRetryErrors: () -> Unit,
    onSpawnRandomVm: () -> Unit,
    onAddVm: (Long) -> Unit,
    onRemoveVm: (Long) -> Unit,
    onRebootAll: () -> Unit,
    onPowerOffAll: () -> Unit,
    onReportBrowserLoaded: (Long, String, String, String?) -> Unit,
    onReportBrowserError: (Long, String?) -> Unit,
    onUpdateVm: (Long, VirtualDeviceEntity) -> Unit,
    onClearCache: (Long) -> Unit,
    onLaunchApp: (Long, VirtualAppId) -> Unit,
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
    onRunTerminalCommand: (Long, String) -> Unit,
    onOpenCustomizer: (Long) -> Unit,
    onShowMessage: (String) -> Unit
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

    var splitMode by remember { mutableStateOf(StageSplitMode.BALANCED) }
    var workerFilter by remember { mutableStateOf(WorkerFilter.ALL) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showMasterCountryDialog by remember { mutableStateOf(false) }
    var showAllVaultDialog by remember { mutableStateOf(false) }
    var masterUrlInput by remember { mutableStateOf("https://mydevice.io") }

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
            runtimes = ms.runtimes,
            syncAllEnabled = ms.syncAllEnabled,
            syncInputMode = ms.syncInputMode,
            syncEvents = syncEvents,
            webViewPool = webViewPool,
            onBrowserLoaded = onReportBrowserLoaded,
            onBrowserError = onReportBrowserError,
            onWebCopy = onReportWebCopy
        )

        // Master Multi-Device Header & Sync Bar
        Surface(
            color = Color(0xFF0A111F),
            tonalElevation = 4.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState())
                    ) {
                        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF34D399)))
                        Text(
                            text = "${runningVms.size} Live",
                            style = MaterialTheme.typography.titleMedium,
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
                                    text = if (ms.syncAllEnabled) "SYNC ON" else "SYNC OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (ms.syncAllEnabled) Color(0xFF34D399) else Color(0xFFCBD5E1)
                                )
                            }
                        }
                        if (ms.syncAllEnabled) {
                            val isSmart = ms.syncInputMode == SyncInputMode.SMART_UNIQUE
                            val modeColor = if (isSmart) Color(0xFF22D3EE) else Color(0xFFFBBF24)
                            Surface(
                                onClick = onToggleSyncInputMode,
                                shape = RoundedCornerShape(50),
                                color = modeColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, modeColor),
                                modifier = Modifier.testTag("multi_sync_input_mode_pill")
                            ) {
                                Text(
                                    text = if (isSmart) "UNIQUE" else "SAME",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = modeColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (errorCount > 0) {
                            Surface(
                                onClick = { workerFilter = WorkerFilter.ERROR },
                                shape = RoundedCornerShape(50),
                                color = Color(0xFFEF4444).copy(alpha = 0.24f),
                                border = BorderStroke(1.dp, Color(0xFFFB7185))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(Icons.Default.ErrorOutline, contentDescription = "Errors", tint = Color(0xFFFB7185), modifier = Modifier.size(13.dp))
                                    Text("$errorCount Err", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFB7185), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onSpawnRandomVm, modifier = Modifier.size(34.dp).testTag("multi_spawn_random_btn")) {
                            Icon(Icons.Default.AddCircleOutline, contentDescription = "Spawn Random VM", tint = Color(0xFF38BDF8))
                        }
                        if (availableToAdd.isNotEmpty() && runningVms.size < 24) {
                            IconButton(onClick = { showAddDialog = true }, modifier = Modifier.size(34.dp).testTag("multi_add_vm_button")) {
                                Icon(Icons.Default.Add, contentDescription = "Add Saved VM", tint = Color.White)
                            }
                        }
                        IconButton(onClick = onRebootAll, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reboot All", tint = Color.White)
                        }
                        IconButton(onClick = { showExitDialog = true }, modifier = Modifier.size(34.dp).testTag("multi_power_off_all")) {
                            Icon(Icons.Default.PowerSettingsNew, contentDescription = "Power Off All", tint = Color(0xFFFB7185))
                        }
                    }
                }

                // Master Broadcast Bar
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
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
                        keyboardActions = KeyboardActions(onGo = { onBroadcastUrl(masterUrlInput) }),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF22D3EE),
                            unfocusedBorderColor = Color(0xFF1E293B)
                        ),
                        modifier = Modifier.weight(1f).height(44.dp)
                    )
                    IconButton(
                        onClick = { onBroadcastUrl(masterUrlInput) },
                        modifier = Modifier
                            .size(42.dp)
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
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = { onVirtualHome(anchorId) },
                        leadingIcon = { Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        label = { Text("All Home", style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = { showMasterCountryDialog = true },
                        leadingIcon = { Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF38BDF8)) },
                        label = {
                            val code = IdentityCountry.fromNameOrCode(frontVm?.personaCountry).code
                            Text("Country: $code", style = MaterialTheme.typography.labelSmall)
                        },
                        modifier = Modifier.testTag("master_country_chip")
                    )
                    AssistChip(
                        onClick = { onTriggerSmartAutoFill(anchorId) },
                        leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF34D399)) },
                        label = { Text("Fill All Forms", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("master_fill_all_chip")
                    )
                    AssistChip(
                        onClick = { onTriggerPasteAll(anchorId, false) },
                        leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFFC4B5FD)) },
                        label = { Text("Paste Each", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("master_paste_each_chip")
                    )
                    AssistChip(
                        onClick = { showAllVaultDialog = true },
                        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFFFBBF24)) },
                        label = { Text("All Vault", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("master_vault_chip")
                    )
                    AssistChip(onClick = { onBroadcastUrl("https://10minutemail.com") }, label = { Text("10MinMail", style = MaterialTheme.typography.labelSmall) })
                    AssistChip(onClick = { onBroadcastUrl("https://mydevice.io") }, label = { Text("MyDevice.io", style = MaterialTheme.typography.labelSmall) })
                    AssistChip(onClick = { onLaunchApp(anchorId, VirtualAppId.BROWSER_CHROME) }, label = { Text("Chrome", style = MaterialTheme.typography.labelSmall) })
                    AssistChip(onClick = { onLaunchApp(anchorId, VirtualAppId.BROWSER_SAMSUNG) }, label = { Text("Samsung Net", style = MaterialTheme.typography.labelSmall) })
                    AssistChip(onClick = { onLaunchApp(anchorId, VirtualAppId.TERMINAL) }, label = { Text("Terminal", style = MaterialTheme.typography.labelSmall) })
                    AssistChip(onClick = { onLaunchApp(anchorId, VirtualAppId.FILES) }, label = { Text("Files", style = MaterialTheme.typography.labelSmall) })
                    if (errorCount > 0) {
                        AssistChip(onClick = onRetryErrors, label = { Text("Retry Errors", style = MaterialTheme.typography.labelSmall) })
                    }
                }
            }
        }

        // Front Stage (Single Comfortable Full Device View)
        val stageWeight = when (splitMode) {
            StageSplitMode.BALANCED -> 0.58f
            StageSplitMode.FOCUS_FRONT -> 0.78f
            StageSplitMode.EXPAND_QUEUE -> 0.30f
        }
        val queueWeight = 1f - stageWeight

        if (frontVm != null) {
            val frontRt = ms.runtimes[frontVm.id] ?: RuntimeOsState()
            val frontAccent = AccentPaletteOption.fromKey(frontVm.accentColorKey).color
            val frontVer = VirtualAndroidVersion.fromApi(frontVm.androidVersionApi)

            Column(
                modifier = Modifier
                    .weight(stageWeight)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Active Front Device Banner
                Row(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(frontAccent.copy(alpha = 0.24f), Color(0xFF0E1728))
                            )
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(shape = RoundedCornerShape(6.dp), color = frontAccent) {
                            Text(
                                text = "VIEWING #${frontIndex + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF040A12),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "${frontVm.name} · ${frontVm.manufacturer} ${frontVm.deviceModel} (${frontVer.label})",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    StatusPill(status = frontRt.workerStatus)
                }

                // Full Interactive Front Phone Frame
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp))
                        .border(
                            width = 1.5.dp,
                            color = frontAccent.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                        )
                        .background(Color.Black)
                ) {
                    FrontDeviceStage(
                        vm = frontVm,
                        runtime = frontRt,
                        files = uiState.multiVmFiles[frontVm.id].orEmpty(),
                        storage = calculateStorage(frontVm, uiState.multiVmFiles[frontVm.id].orEmpty()),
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
                        onWebCopy = { copied -> onReportWebCopy(frontVm.id, copied) },
                        onTriggerCopyAll = { onTriggerCopyAll(frontVm.id) },
                        onTriggerPasteAll = { same -> onTriggerPasteAll(frontVm.id, same) },
                        onSavePassword = { pass -> onSavePassword(frontVm.id, pass) },
                        onOpenTab = { url -> onOpenTab(frontVm.id, url) },
                        onSwitchTab = { tabId -> onSwitchTab(frontVm.id, tabId) },
                        onCloseTab = { tabId -> onCloseTab(frontVm.id, tabId) },
                        onSelectCountry = { country, all -> onSelectCountry(frontVm.id, country, all) },
                        onTriggerSmartFill = { onTriggerSmartAutoFill(frontVm.id) },
                        onShufflePersona = { onShufflePersona(frontVm.id) },
                        onBrowserLoaded = { url, tabId, title -> onReportBrowserLoaded(frontVm.id, url, tabId, title) },
                        onBrowserError = { err -> onReportBrowserError(frontVm.id, err) },
                        onUpdateVm = { onUpdateVm(frontVm.id, it) },
                        onClearCache = { onClearCache(frontVm.id) },
                        onLaunchApp = { onLaunchApp(frontVm.id, it) },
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
                        onRunTerminalCommand = { onRunTerminalCommand(frontVm.id, it) },
                        onOpenCustomizer = { onOpenCustomizer(frontVm.id) },
                        onShowMessage = onShowMessage
                    )
                }
            }
        }

        // Bottom Live Line-by-Line Device Queue
        Surface(
            modifier = Modifier
                .weight(queueWeight)
                .fillMaxWidth(),
            color = Color(0xFF080E1B),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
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
                            splitMode = when (splitMode) {
                                StageSplitMode.BALANCED -> StageSplitMode.EXPAND_QUEUE
                                StageSplitMode.EXPAND_QUEUE -> StageSplitMode.FOCUS_FRONT
                                StageSplitMode.FOCUS_FRONT -> StageSplitMode.BALANCED
                            }
                        },
                        modifier = Modifier.size(34.dp).testTag("toggle_queue_size_btn")
                    ) {
                        Icon(
                            imageVector = if (splitMode == StageSplitMode.EXPAND_QUEUE) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                            contentDescription = "Resize device queue",
                            tint = Color(0xFF94A3B8)
                        )
                    }
                }

                Text(
                    text = "Tap Eye icon or double-tap any row to view that device on screen",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF64748B),
                    modifier = Modifier.padding(bottom = 4.dp)
                )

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
                            onInspect = { onSelectFrontVm(vm.id) },
                            onTogglePause = { onTogglePauseVm(vm.id) },
                            onRemove = { onRemoveVm(vm.id) }
                        )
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
                        text = "Updates all active devices with unique country-specific names, addresses, ZIP/PIN & mobile numbers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IdentityCountry.entries.forEach { country ->
                            FilterChip(
                                selected = currentCountry == country,
                                onClick = {
                                    showMasterCountryDialog = false
                                    onSelectCountry(anchorId, country, true)
                                },
                                label = { Text("${country.code} · ${country.displayName}") }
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
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "#${idx + 1} ${dev.name} (${dev.personaCountry})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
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
                TextButton(onClick = { showAllVaultDialog = false }) { Text("Close") }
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

                val countryCode = IdentityCountry.fromNameOrCode(vm.personaCountry).code
                val clipBadge = if (runtime.virtualClipboard.isNotBlank()) " · Clip: ${runtime.virtualClipboard.take(14)}" else ""
                val statusText = when {
                    runtime.workerError != null -> "ERROR: ${runtime.workerError}"
                    runtime.workerStatus == WorkerStatus.PAUSED -> "Paused (Stopped)"
                    else -> "$countryCode · ${vm.personaFirstName}$clipBadge · ${runtime.workerActivity}"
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
    onWebCopy: (String) -> Unit,
    onTriggerCopyAll: () -> Unit,
    onTriggerPasteAll: (Boolean) -> Unit,
    onSavePassword: (String) -> Unit,
    onOpenTab: (String) -> Unit,
    onSwitchTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onSelectCountry: (IdentityCountry, Boolean) -> Unit,
    onTriggerSmartFill: () -> Unit,
    onShufflePersona: () -> Unit,
    onBrowserLoaded: (String, String, String?) -> Unit,
    onBrowserError: (String?) -> Unit,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onClearCache: () -> Unit,
    onLaunchApp: (VirtualAppId) -> Unit,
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
    onRunTerminalCommand: (String) -> Unit,
    onOpenCustomizer: () -> Unit,
    onShowMessage: (String) -> Unit
) {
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

                if (runtime.openAppId == null) {
                    VirtualHomeScreen(
                        vm = vm,
                        installedApps = installedApps,
                        storageBreakdown = storage,
                        runtime = runtime,
                        accent = accent,
                        onLaunchApp = onLaunchApp,
                        onOpenDrawer = { onToggleAppDrawer(true) },
                        onOpenCustomizer = onOpenCustomizer
                    )
                } else {
                    VirtualAppHost(
                        appId = runtime.openAppId,
                        vm = vm,
                        files = files,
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
                        onWebCopy = onWebCopy,
                        onTriggerCopyAll = onTriggerCopyAll,
                        onTriggerPasteAll = onTriggerPasteAll,
                        onSavePassword = onSavePassword,
                        onOpenTab = onOpenTab,
                        onSwitchTab = onSwitchTab,
                        onCloseTab = onCloseTab,
                        onSelectCountry = onSelectCountry,
                        onTriggerSmartFill = onTriggerSmartFill,
                        onShufflePersona = onShufflePersona,
                        onBrowserLoaded = onBrowserLoaded,
                        onBrowserError = onBrowserError
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = runtime.showAppDrawer,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150))
                ) {
                    VirtualAppDrawerOverlay(
                        apps = installedApps,
                        accent = accent,
                        isDark = vm.forceDarkMode,
                        iconShape = IconShapeOption.fromKey(vm.iconShapeKey),
                        onLaunchApp = onLaunchApp,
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
                        onFloatApp = {},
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
                        onReboot = {}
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
    runtimes: Map<Long, RuntimeOsState>,
    syncAllEnabled: Boolean,
    syncInputMode: SyncInputMode,
    syncEvents: SharedFlow<MultiSyncCommand>,
    webViewPool: MultiWebViewPool,
    onBrowserLoaded: (Long, String, String, String?) -> Unit,
    onBrowserError: (Long, String?) -> Unit,
    onWebCopy: (Long, String) -> Unit
) {
    val backgroundBrowserVms = remember(runningVms, frontVmId, runtimes) {
        runningVms.filter { vm ->
            if (vm.id == frontVmId) return@filter false
            val rt = runtimes[vm.id] ?: return@filter false
            val isBrowser = rt.openAppId == VirtualAppId.BROWSER_CHROME ||
                rt.openAppId == VirtualAppId.BROWSER_SAMSUNG ||
                rt.openAppId == VirtualAppId.BROWSER_FIREFOX ||
                rt.openAppId == VirtualAppId.BROWSER_BRAVE
            isBrowser && rt.workerStatus != WorkerStatus.PAUSED
        }
    }

    if (backgroundBrowserVms.isEmpty()) return

    Box(modifier = Modifier.size(1.dp).clipToBounds()) {
        backgroundBrowserVms.forEach { bgVm ->
            val rt = runtimes[bgVm.id] ?: RuntimeOsState()
            val engine = when (rt.openAppId) {
                VirtualAppId.BROWSER_SAMSUNG -> VirtualBrowserEngine.SAMSUNG
                VirtualAppId.BROWSER_FIREFOX -> VirtualBrowserEngine.FIREFOX
                VirtualAppId.BROWSER_BRAVE -> VirtualBrowserEngine.BRAVE
                else -> VirtualBrowserEngine.CHROME
            }
            val ver = VirtualAndroidVersion.fromApi(bgVm.androidVersionApi)
            val headers = remember(bgVm, ver, engine) {
                if (!bgVm.browserSpoofEnabled) emptyMap() else buildBrowserClientHints(bgVm, ver, engine)
            }
            val tabs = rt.browserTabs.ifEmpty { listOf(BrowserTabState(url = rt.browserUrl)) }

            LaunchedEffect(bgVm.id, tabs) {
                webViewPool.retainOnlyTabs(bgVm.id, tabs.map { it.tabId }.toSet())
            }

            tabs.forEach { tab ->
                var pendingAutoFill by remember(bgVm.id, tab.tabId) { mutableStateOf(false) }

                key(bgVm.id, tab.tabId, engine) {
                    Box(modifier = Modifier.requiredSize(360.dp, 640.dp).alpha(0f)) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                webViewPool.acquire(
                                    context = ctx,
                                    vm = bgVm,
                                    tabId = tab.tabId,
                                    engine = engine,
                                    initialUrl = tab.url,
                                    isSyncSource = false,
                                    syncAllEnabled = syncAllEnabled,
                                    onEmitSync = {},
                                    onPageLoaded = { loadedUrl, title ->
                                        onBrowserLoaded(bgVm.id, loadedUrl, tab.tabId, title)
                                        if (pendingAutoFill) {
                                            pendingAutoFill = false
                                            webViewPool.getWebView(bgVm.id, tab.tabId)?.evaluateJavascript(
                                                BrowserFormScripts.buildSmartAutoFillJs(bgVm),
                                                null
                                            )
                                        }
                                    },
                                    onPageError = { err -> onBrowserError(bgVm.id, err) },
                                    onProgressChanged = {},
                                    onFieldEvent = { _, _, _, _, _ -> },
                                    onWebCopy = { copied -> onWebCopy(bgVm.id, copied) }
                                )
                            }
                        )
                    }
                }
            }

            LaunchedEffect(syncEvents, bgVm.id, rt.activeTabId, rt.virtualClipboard, syncAllEnabled, syncInputMode) {
                syncEvents.collect { cmd ->
                    val targetTab = when (cmd) {
                        is MultiSyncCommand.NavigateUrl -> cmd.tabId ?: rt.activeTabId
                        is MultiSyncCommand.BrowserBack -> cmd.tabId ?: rt.activeTabId
                        is MultiSyncCommand.BrowserReload -> cmd.tabId ?: rt.activeTabId
                        is MultiSyncCommand.BrowserWipe -> cmd.tabId ?: rt.activeTabId
                        is MultiSyncCommand.BrowserScroll -> cmd.tabId ?: rt.activeTabId
                        is MultiSyncCommand.BrowserTap -> cmd.tabId ?: rt.activeTabId
                        is MultiSyncCommand.CopySelection -> cmd.tabId ?: rt.activeTabId
                        is MultiSyncCommand.SmartPasteSync -> cmd.tabId ?: rt.activeTabId
                        is MultiSyncCommand.SmartInputSync -> cmd.tabId ?: rt.activeTabId
                        is MultiSyncCommand.SmartAutoFillForm -> cmd.tabId ?: rt.activeTabId
                        else -> rt.activeTabId
                    }
                    val wv = webViewPool.getWebView(bgVm.id, targetTab) ?: return@collect

                    if (cmd is MultiSyncCommand.SmartAutoFillForm) {
                        if (cmd.includeFrontVm || cmd.sourceVmId != bgVm.id) {
                            wv.evaluateJavascript(BrowserFormScripts.buildSmartAutoFillJs(bgVm), null)
                        }
                        return@collect
                    }
                    if (cmd is MultiSyncCommand.CopySelection) {
                        if (syncAllEnabled) {
                            wv.evaluateJavascript("window.__dsCopyCurrentContext && window.__dsCopyCurrentContext();", null)
                        }
                        return@collect
                    }
                    if (cmd is MultiSyncCommand.SmartPasteSync) {
                        if (syncAllEnabled && cmd.sourceVmId != bgVm.id) {
                            val toPaste = if (cmd.pasteSameAsSource) {
                                cmd.fallbackClipboard
                            } else {
                                VirtualIdentityCatalog.resolveClipboardForPaste(rt.virtualClipboard, cmd.fallbackClipboard)
                            }
                            wv.evaluateJavascript(
                                BrowserFormScripts.buildApplySyncedInputJs(cmd.selectorHint, cmd.category, toPaste, "#A78BFA"),
                                null
                            )
                        }
                        return@collect
                    }
                    if (!syncAllEnabled || cmd.sourceVmId == bgVm.id) return@collect
                    when (cmd) {
                        is MultiSyncCommand.NavigateUrl -> {
                            wv.loadUrl(cmd.url, headers)
                        }
                        is MultiSyncCommand.BrowserBack -> if (wv.canGoBack()) wv.goBack()
                        is MultiSyncCommand.BrowserReload -> wv.reload()
                        is MultiSyncCommand.BrowserWipe -> {
                            wv.clearCache(true)
                            wv.clearHistory()
                            wv.loadUrl(rt.browserUrl, headers)
                        }
                        is MultiSyncCommand.BrowserScroll -> {
                            webViewPool.markScrollSuppressed(bgVm.id, targetTab, System.currentTimeMillis() + 350L)
                            wv.evaluateJavascript(
                                "window.scrollTo({ top: Math.max(0, (document.documentElement.scrollHeight - window.innerHeight) * ${cmd.fractionY}), behavior: 'auto' });",
                                null
                            )
                        }
                        is MultiSyncCommand.BrowserTap -> {
                            wv.evaluateJavascript(
                                BrowserFormScripts.buildSmartTapJs(cmd.normX, cmd.normY, cmd.selectorHint),
                                null
                            )
                        }
                        is MultiSyncCommand.SmartInputSync -> {
                            val resolvedVal = VirtualIdentityCatalog.resolveSyncedInputValue(
                                targetVm = bgVm,
                                sourceVmId = cmd.sourceVmId,
                                category = cmd.category,
                                rawTypedValue = cmd.rawValue,
                                syncMode = syncInputMode,
                                perFieldUniqueOverride = cmd.overrideUnique
                            )
                            wv.evaluateJavascript(
                                BrowserFormScripts.buildApplySyncedInputJs(cmd.selectorHint, cmd.category, resolvedVal),
                                null
                            )
                        }
                        else -> {}
                    }
                }
            }
        }
    }
}
