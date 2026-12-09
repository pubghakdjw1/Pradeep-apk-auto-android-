package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncDisabled
import androidx.compose.material.icons.filled.ViewAgenda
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.data.StorageBreakdown
import com.example.data.db.VirtualDeviceEntity
import com.example.data.db.VirtualFileEntity
import com.example.model.AccentPaletteOption
import com.example.model.IconShapeOption
import com.example.model.MultiSyncCommand
import com.example.model.NavStyleOption
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualAppCatalog
import com.example.model.VirtualAppId
import com.example.viewmodel.BootPhase
import com.example.viewmodel.DroidSpaceUiState
import com.example.viewmodel.RuntimeOsState
import kotlinx.coroutines.flow.SharedFlow

enum class MultiLayoutMode { GRID, STACK, FOCUS }

@Composable
fun MultiVmSessionScreen(
    uiState: DroidSpaceUiState,
    calculateStorage: (VirtualDeviceEntity, List<VirtualFileEntity>) -> StorageBreakdown,
    syncEvents: SharedFlow<MultiSyncCommand>,
    onEmitBrowserSync: (MultiSyncCommand) -> Unit,
    onBroadcastUrl: (String) -> Unit,
    onToggleSyncAll: () -> Unit,
    onSetFocusedVm: (Long?) -> Unit,
    onAddVm: (Long) -> Unit,
    onRemoveVm: (Long) -> Unit,
    onRebootAll: () -> Unit,
    onPowerOffAll: () -> Unit,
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

    var layoutMode by remember { mutableStateOf(MultiLayoutMode.GRID) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var masterUrlInput by remember { mutableStateOf("https://mydevice.io") }

    val primaryVmId = ms.focusedVmId ?: ms.masterVmId ?: runningVms.firstOrNull()?.id

    BackHandler {
        if (primaryVmId != null && onVirtualBack(primaryVmId)) {
            return@BackHandler
        }
        if (ms.focusedVmId != null) {
            onSetFocusedVm(null)
            layoutMode = MultiLayoutMode.GRID
        } else {
            showExitDialog = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04070D))
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // Master Multi-Device Synchronizer Toolbar
        Surface(color = Color(0xFF0B1220), tonalElevation = 4.dp) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(Color(0xFF34D399)))
                        Text(
                            text = "${runningVms.size} VMs Live",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (ms.syncAllEnabled) Color(0xFF10B981).copy(alpha = 0.22f) else Color(0xFF334155),
                            border = BorderStroke(
                                1.dp,
                                if (ms.syncAllEnabled) Color(0xFF34D399) else Color(0xFF64748B)
                            ),
                            modifier = Modifier
                                .clickable(onClick = onToggleSyncAll)
                                .testTag("multi_sync_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (ms.syncAllEnabled) Icons.Default.Sync else Icons.Default.SyncDisabled,
                                    contentDescription = "Toggle Sync All",
                                    tint = if (ms.syncAllEnabled) Color(0xFF34D399) else Color(0xFFCBD5E1),
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (ms.syncAllEnabled) "SYNC ON" else "SYNC OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (ms.syncAllEnabled) Color(0xFF34D399) else Color(0xFFCBD5E1)
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                layoutMode = when (layoutMode) {
                                    MultiLayoutMode.GRID -> MultiLayoutMode.STACK
                                    MultiLayoutMode.STACK -> MultiLayoutMode.FOCUS
                                    MultiLayoutMode.FOCUS -> MultiLayoutMode.GRID
                                }
                                if (layoutMode == MultiLayoutMode.FOCUS && ms.focusedVmId == null) {
                                    onSetFocusedVm(runningVms.firstOrNull()?.id)
                                } else if (layoutMode != MultiLayoutMode.FOCUS) {
                                    onSetFocusedVm(null)
                                }
                            },
                            modifier = Modifier.size(36.dp).testTag("multi_layout_toggle")
                        ) {
                            Icon(
                                imageVector = if (layoutMode == MultiLayoutMode.STACK) Icons.Default.ViewAgenda else Icons.Default.GridView,
                                contentDescription = "Switch Multi Layout",
                                tint = Color(0xFF38BDF8)
                            )
                        }
                        if (availableToAdd.isNotEmpty() && runningVms.size < 6) {
                            IconButton(
                                onClick = { showAddDialog = true },
                                modifier = Modifier.size(36.dp).testTag("multi_add_vm_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Add Running Device", tint = Color.White)
                            }
                        }
                        IconButton(onClick = onRebootAll, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reboot All", tint = Color.White)
                        }
                        IconButton(
                            onClick = { showExitDialog = true },
                            modifier = Modifier.size(36.dp).testTag("multi_power_off_all")
                        ) {
                            Icon(Icons.Default.PowerSettingsNew, contentDescription = "Exit Multi Space", tint = Color(0xFFFB7185))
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
                        placeholder = { Text("Sync URL across all devices...", style = MaterialTheme.typography.labelSmall) },
                        textStyle = MaterialTheme.typography.labelMedium.copy(color = Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onBroadcastUrl(masterUrlInput) }),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF22D3EE),
                            unfocusedBorderColor = Color(0xFF24324D)
                        ),
                        modifier = Modifier.weight(1f).height(46.dp)
                    )
                    IconButton(
                        onClick = { onBroadcastUrl(masterUrlInput) },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF22D3EE).copy(alpha = 0.2f))
                            .testTag("multi_broadcast_url_btn")
                    ) {
                        Icon(Icons.Default.Send, contentDescription = "Open on All Devices", tint = Color(0xFF22D3EE), modifier = Modifier.size(18.dp))
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val anchorId = primaryVmId ?: runningVms.firstOrNull()?.id ?: 0L
                    AssistChip(
                        onClick = { onVirtualHome(anchorId) },
                        leadingIcon = { Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        label = { Text("All Home", style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = { onBroadcastUrl("https://mydevice.io") },
                        label = { Text("MyDevice.io (All)", style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = { onLaunchApp(anchorId, VirtualAppId.BROWSER_CHROME) },
                        label = { Text("All Chrome", style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = { onLaunchApp(anchorId, VirtualAppId.BROWSER_SAMSUNG) },
                        label = { Text("All Samsung Net", style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = { onLaunchApp(anchorId, VirtualAppId.TERMINAL) },
                        label = { Text("All Shell", style = MaterialTheme.typography.labelSmall) }
                    )
                    AssistChip(
                        onClick = { onLaunchApp(anchorId, VirtualAppId.FILES) },
                        label = { Text("All Files", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        // Live Multi-Device Grid / Stack / Focus Viewport
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(6.dp)
        ) {
            val availHeight = maxHeight
            val effectiveFocusedId = if (layoutMode == MultiLayoutMode.FOCUS) {
                ms.focusedVmId ?: runningVms.firstOrNull()?.id
            } else {
                ms.focusedVmId
            }

            if (effectiveFocusedId != null) {
                val focusedVm = runningVms.find { it.id == effectiveFocusedId } ?: runningVms.firstOrNull()
                val others = runningVms.filterNot { it.id == focusedVm?.id }
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (focusedVm != null) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            MultiVmViewportTile(
                                vm = focusedVm,
                                runtime = ms.runtimes[focusedVm.id] ?: RuntimeOsState(),
                                files = uiState.multiVmFiles[focusedVm.id].orEmpty(),
                                storage = calculateStorage(focusedVm, uiState.multiVmFiles[focusedVm.id].orEmpty()),
                                isMaster = ms.masterVmId == focusedVm.id,
                                isFocused = true,
                                syncAllEnabled = ms.syncAllEnabled,
                                syncEvents = syncEvents,
                                densityScale = 0.85f,
                                onToggleFocus = {
                                    onSetFocusedVm(null)
                                    layoutMode = MultiLayoutMode.GRID
                                },
                                onCloseVm = { onRemoveVm(focusedVm.id) },
                                onEmitBrowserSync = onEmitBrowserSync,
                                onUpdateVm = { onUpdateVm(focusedVm.id, it) },
                                onClearCache = { onClearCache(focusedVm.id) },
                                onLaunchApp = { onLaunchApp(focusedVm.id, it) },
                                onVirtualBack = { onVirtualBack(focusedVm.id) },
                                onVirtualHome = { onVirtualHome(focusedVm.id) },
                                onToggleRecents = { onToggleRecents(focusedVm.id) },
                                onCloseRecentApp = { onCloseRecentApp(focusedVm.id, it) },
                                onClearAllRecents = { onClearAllRecents(focusedVm.id) },
                                onToggleAppDrawer = { onToggleAppDrawer(focusedVm.id, it) },
                                onToggleQuickSettings = { onToggleQuickSettings(focusedVm.id, it) },
                                onUnlockDevice = { onUnlockDevice(focusedVm.id) },
                                onLockDevice = { onLockDevice(focusedVm.id) },
                                onToggleWifi = { onToggleWifi(focusedVm.id) },
                                onToggleData = { onToggleData(focusedVm.id) },
                                onNavigateFilesPath = { onNavigateFilesPath(focusedVm.id, it) },
                                onNavigateFilesUp = { onNavigateFilesUp(focusedVm.id) },
                                onCreateFolder = { onCreateFolder(focusedVm.id, it) },
                                onSaveFile = { n, c, eid, tp -> onSaveFile(focusedVm.id, n, c, eid, tp) },
                                onDeleteFile = { onDeleteFile(focusedVm.id, it) },
                                onInstallApp = { onInstallApp(focusedVm.id, it) },
                                onUninstallApp = { onUninstallApp(focusedVm.id, it) },
                                onRunTerminalCommand = { onRunTerminalCommand(focusedVm.id, it) },
                                onOpenCustomizer = { onOpenCustomizer(focusedVm.id) },
                                onShowMessage = onShowMessage
                            )
                        }
                    }

                    if (others.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((availHeight * 0.34f).coerceIn(170.dp, 250.dp)),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(others, key = { it.id }) { vm ->
                                Box(modifier = Modifier.width(185.dp).fillMaxHeight()) {
                                    MultiVmViewportTile(
                                        vm = vm,
                                        runtime = ms.runtimes[vm.id] ?: RuntimeOsState(),
                                        files = uiState.multiVmFiles[vm.id].orEmpty(),
                                        storage = calculateStorage(vm, uiState.multiVmFiles[vm.id].orEmpty()),
                                        isMaster = ms.masterVmId == vm.id,
                                        isFocused = false,
                                        syncAllEnabled = ms.syncAllEnabled,
                                        syncEvents = syncEvents,
                                        densityScale = 0.56f,
                                        onToggleFocus = { onSetFocusedVm(vm.id) },
                                        onCloseVm = { onRemoveVm(vm.id) },
                                        onEmitBrowserSync = onEmitBrowserSync,
                                        onUpdateVm = { onUpdateVm(vm.id, it) },
                                        onClearCache = { onClearCache(vm.id) },
                                        onLaunchApp = { onLaunchApp(vm.id, it) },
                                        onVirtualBack = { onVirtualBack(vm.id) },
                                        onVirtualHome = { onVirtualHome(vm.id) },
                                        onToggleRecents = { onToggleRecents(vm.id) },
                                        onCloseRecentApp = { onCloseRecentApp(vm.id, it) },
                                        onClearAllRecents = { onClearAllRecents(vm.id) },
                                        onToggleAppDrawer = { onToggleAppDrawer(vm.id, it) },
                                        onToggleQuickSettings = { onToggleQuickSettings(vm.id, it) },
                                        onUnlockDevice = { onUnlockDevice(vm.id) },
                                        onLockDevice = { onLockDevice(vm.id) },
                                        onToggleWifi = { onToggleWifi(vm.id) },
                                        onToggleData = { onToggleData(vm.id) },
                                        onNavigateFilesPath = { onNavigateFilesPath(vm.id, it) },
                                        onNavigateFilesUp = { onNavigateFilesUp(vm.id) },
                                        onCreateFolder = { onCreateFolder(vm.id, it) },
                                        onSaveFile = { n, c, eid, tp -> onSaveFile(vm.id, n, c, eid, tp) },
                                        onDeleteFile = { onDeleteFile(vm.id, it) },
                                        onInstallApp = { onInstallApp(vm.id, it) },
                                        onUninstallApp = { onUninstallApp(vm.id, it) },
                                        onRunTerminalCommand = { onRunTerminalCommand(vm.id, it) },
                                        onOpenCustomizer = { onOpenCustomizer(vm.id) },
                                        onShowMessage = onShowMessage
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (layoutMode == MultiLayoutMode.STACK) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(runningVms, key = { it.id }) { vm ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((availHeight * 0.49f).coerceAtLeast(290.dp))
                        ) {
                            MultiVmViewportTile(
                                vm = vm,
                                runtime = ms.runtimes[vm.id] ?: RuntimeOsState(),
                                files = uiState.multiVmFiles[vm.id].orEmpty(),
                                storage = calculateStorage(vm, uiState.multiVmFiles[vm.id].orEmpty()),
                                isMaster = ms.masterVmId == vm.id,
                                isFocused = false,
                                syncAllEnabled = ms.syncAllEnabled,
                                syncEvents = syncEvents,
                                densityScale = 0.78f,
                                onToggleFocus = {
                                    layoutMode = MultiLayoutMode.FOCUS
                                    onSetFocusedVm(vm.id)
                                },
                                onCloseVm = { onRemoveVm(vm.id) },
                                onEmitBrowserSync = onEmitBrowserSync,
                                onUpdateVm = { onUpdateVm(vm.id, it) },
                                onClearCache = { onClearCache(vm.id) },
                                onLaunchApp = { onLaunchApp(vm.id, it) },
                                onVirtualBack = { onVirtualBack(vm.id) },
                                onVirtualHome = { onVirtualHome(vm.id) },
                                onToggleRecents = { onToggleRecents(vm.id) },
                                onCloseRecentApp = { onCloseRecentApp(vm.id, it) },
                                onClearAllRecents = { onClearAllRecents(vm.id) },
                                onToggleAppDrawer = { onToggleAppDrawer(vm.id, it) },
                                onToggleQuickSettings = { onToggleQuickSettings(vm.id, it) },
                                onUnlockDevice = { onUnlockDevice(vm.id) },
                                onLockDevice = { onLockDevice(vm.id) },
                                onToggleWifi = { onToggleWifi(vm.id) },
                                onToggleData = { onToggleData(vm.id) },
                                onNavigateFilesPath = { onNavigateFilesPath(vm.id, it) },
                                onNavigateFilesUp = { onNavigateFilesUp(vm.id) },
                                onCreateFolder = { onCreateFolder(vm.id, it) },
                                onSaveFile = { n, c, eid, tp -> onSaveFile(vm.id, n, c, eid, tp) },
                                onDeleteFile = { onDeleteFile(vm.id, it) },
                                onInstallApp = { onInstallApp(vm.id, it) },
                                onUninstallApp = { onUninstallApp(vm.id, it) },
                                onRunTerminalCommand = { onRunTerminalCommand(vm.id, it) },
                                onOpenCustomizer = { onOpenCustomizer(vm.id) },
                                onShowMessage = onShowMessage
                            )
                        }
                    }
                }
            } else {
                // 2-Column Live Grid (Side-by-Side Phones)
                val rows = runningVms.chunked(2)
                val rowHeight = when {
                    rows.size <= 1 -> availHeight
                    rows.size == 2 -> (availHeight - 6.dp) / 2f
                    else -> 320.dp
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(rows) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowHeight),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            pair.forEach { vm ->
                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    MultiVmViewportTile(
                                        vm = vm,
                                        runtime = ms.runtimes[vm.id] ?: RuntimeOsState(),
                                        files = uiState.multiVmFiles[vm.id].orEmpty(),
                                        storage = calculateStorage(vm, uiState.multiVmFiles[vm.id].orEmpty()),
                                        isMaster = ms.masterVmId == vm.id,
                                        isFocused = false,
                                        syncAllEnabled = ms.syncAllEnabled,
                                        syncEvents = syncEvents,
                                        densityScale = 0.64f,
                                        onToggleFocus = {
                                            layoutMode = MultiLayoutMode.FOCUS
                                            onSetFocusedVm(vm.id)
                                        },
                                        onCloseVm = { onRemoveVm(vm.id) },
                                        onEmitBrowserSync = onEmitBrowserSync,
                                        onUpdateVm = { onUpdateVm(vm.id, it) },
                                        onClearCache = { onClearCache(vm.id) },
                                        onLaunchApp = { onLaunchApp(vm.id, it) },
                                        onVirtualBack = { onVirtualBack(vm.id) },
                                        onVirtualHome = { onVirtualHome(vm.id) },
                                        onToggleRecents = { onToggleRecents(vm.id) },
                                        onCloseRecentApp = { onCloseRecentApp(vm.id, it) },
                                        onClearAllRecents = { onClearAllRecents(vm.id) },
                                        onToggleAppDrawer = { onToggleAppDrawer(vm.id, it) },
                                        onToggleQuickSettings = { onToggleQuickSettings(vm.id, it) },
                                        onUnlockDevice = { onUnlockDevice(vm.id) },
                                        onLockDevice = { onLockDevice(vm.id) },
                                        onToggleWifi = { onToggleWifi(vm.id) },
                                        onToggleData = { onToggleData(vm.id) },
                                        onNavigateFilesPath = { onNavigateFilesPath(vm.id, it) },
                                        onNavigateFilesUp = { onNavigateFilesUp(vm.id) },
                                        onCreateFolder = { onCreateFolder(vm.id, it) },
                                        onSaveFile = { n, c, eid, tp -> onSaveFile(vm.id, n, c, eid, tp) },
                                        onDeleteFile = { onDeleteFile(vm.id, it) },
                                        onInstallApp = { onInstallApp(vm.id, it) },
                                        onUninstallApp = { onUninstallApp(vm.id, it) },
                                        onRunTerminalCommand = { onRunTerminalCommand(vm.id, it) },
                                        onOpenCustomizer = { onOpenCustomizer(vm.id) },
                                        onShowMessage = onShowMessage
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Device to Live Sync") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableToAdd.forEach { dev ->
                        val ver = VirtualAndroidVersion.fromApi(dev.androidVersionApi)
                        OutlinedButton(
                            onClick = {
                                showAddDialog = false
                                onAddVm(dev.id)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${dev.name} (${dev.manufacturer} ${dev.deviceModel} · ${ver.label})")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Close") }
            }
        )
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text("Power Off Multi-Device Space?") },
            text = { Text("All ${runningVms.size} running virtual Android instances will be shut down safely.") },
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
private fun MultiVmViewportTile(
    vm: VirtualDeviceEntity,
    runtime: RuntimeOsState,
    files: List<VirtualFileEntity>,
    storage: StorageBreakdown,
    isMaster: Boolean,
    isFocused: Boolean,
    syncAllEnabled: Boolean,
    syncEvents: SharedFlow<MultiSyncCommand>,
    densityScale: Float,
    onToggleFocus: () -> Unit,
    onCloseVm: () -> Unit,
    onEmitBrowserSync: (MultiSyncCommand) -> Unit,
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
    val accent = AccentPaletteOption.fromKey(vm.accentColorKey).color
    val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
    val installedApps = remember(vm.installedPackagesCsv) {
        vm.installedPackages.mapNotNull { VirtualAppId.fromPackage(it) }.map { VirtualAppCatalog.specFor(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (isMaster && syncAllEnabled) 2.dp else 1.dp,
                color = if (isMaster && syncAllEnabled) accent else accent.copy(alpha = 0.45f),
                shape = RoundedCornerShape(16.dp)
            )
            .background(Color.Black)
    ) {
        // Mini-Instance Header Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0E1728))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (syncAllEnabled) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = (if (isMaster) accent else Color(0xFF34D399)).copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = if (isMaster) "MASTER" else "SYNC",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isMaster) accent else Color(0xFF34D399),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    text = "${vm.manufacturer} ${vm.deviceModel} · ${androidVer.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleFocus, modifier = Modifier.size(26.dp)) {
                    Icon(
                        imageVector = if (isFocused) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = "Focus VM",
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onCloseVm, modifier = Modifier.size(26.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove VM",
                        tint = Color(0xFFFB7185),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        // Virtual OS Screen inside tile
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (runtime.bootPhase == BootPhase.BOOTING) {
                BootSplashOverlay(
                    vm = vm,
                    androidVer = androidVer,
                    progress = runtime.bootProgress,
                    statusText = runtime.bootStatusText,
                    accent = accent
                )
            } else {
                val hostDensity = LocalDensity.current
                val scaledDensity = Density(
                    density = hostDensity.density * densityScale,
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
                                    onEmitSync = onEmitBrowserSync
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
        }
    }
}
