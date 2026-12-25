package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.StorageBreakdown
import com.example.data.db.VirtualDeviceEntity
import com.example.data.db.VirtualFileEntity
import com.example.data.db.VirtualInstalledAppEntity
import com.example.model.AccentPaletteOption
import com.example.model.FormFieldCategory
import com.example.model.IconShapeOption
import com.example.model.IdentityCountry
import com.example.model.MultiSyncCommand
import com.example.model.NavStyleOption
import com.example.model.SyncInputMode
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualAppCatalog
import com.example.model.VirtualAppId
import com.example.model.VirtualAppSpec
import com.example.model.VirtualBrowserEngine
import com.example.model.VirtualIdentityCatalog
import com.example.model.WallpaperOption
import com.example.network.OpenSourceVpnProvider
import com.example.network.SystemVpnPhase
import com.example.network.SystemVpnStateHolder
import com.example.ui.virtualapps.MultiWebViewPool
import com.example.ui.virtualapps.VirtualBrowserApp
import com.example.ui.virtualapps.VirtualCalculatorApp
import com.example.ui.virtualapps.VirtualClockApp
import com.example.ui.virtualapps.VirtualFilesApp
import com.example.ui.virtualapps.VirtualNotesApp
import com.example.ui.virtualapps.VirtualPackageManagerApp
import com.example.ui.virtualapps.VirtualPlayStoreApp
import com.example.ui.virtualapps.VirtualSettingsApp
import com.example.ui.virtualapps.VirtualSketchApp
import com.example.ui.virtualapps.VirtualSysMonApp
import com.example.ui.virtualapps.VirtualTerminalApp
import com.example.viewmodel.BootPhase
import com.example.viewmodel.BrowserTabState
import com.example.viewmodel.RuntimeOsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

@Composable
fun VirtualOsShellScreen(
    vm: VirtualDeviceEntity,
    files: List<VirtualFileEntity>,
    customApps: List<VirtualInstalledAppEntity> = emptyList(),
    storageBreakdown: StorageBreakdown?,
    runtime: RuntimeOsState,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onClearCache: () -> Unit,
    onUnlockDevice: () -> Unit,
    onLockDevice: () -> Unit,
    onToggleQuickSettings: (Boolean?) -> Unit,
    onOpenFloatingApp: (VirtualAppId) -> Unit,
    onCloseFloatingApp: () -> Unit,
    onExpandFloatingApp: () -> Unit,
    onLaunchApp: (VirtualAppId) -> Unit,
    onLaunchCustomApp: (VirtualInstalledAppEntity) -> Unit = {},
    onVirtualBack: () -> Boolean,
    onVirtualHome: () -> Unit,
    onToggleRecents: () -> Unit,
    onCloseRecentApp: (VirtualAppId) -> Unit,
    onClearAllRecents: () -> Unit,
    onToggleAppDrawer: (Boolean) -> Unit,
    onToggleDeviceFrame: () -> Unit,
    onToggleWifi: () -> Unit,
    onToggleData: () -> Unit,
    onNavigateFilesPath: (String) -> Unit,
    onNavigateFilesUp: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onSaveFile: (String, String, Long?, String?) -> Unit,
    onDeleteFile: (VirtualFileEntity) -> Unit,
    onInstallApp: (VirtualAppId) -> Unit,
    onUninstallApp: (VirtualAppId) -> Unit,
    onInstallCustomApp: (String, String, String, String, String, Int, Int, String) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onUninstallCustomApp: (VirtualInstalledAppEntity) -> Unit = {},
    onOpenUrlInBrowser: (String) -> Unit = {},
    onRunTerminalCommand: (String) -> Unit,
    onOpenCustomizer: () -> Unit,
    onReboot: () -> Unit,
    onPowerOff: () -> Unit,
    onShowMessage: (String) -> Unit,
    onShufflePersona: () -> Unit = {},
    syncEvents: SharedFlow<MultiSyncCommand>? = null,
    onFieldEvent: (String, String, FormFieldCategory, String, Boolean) -> Unit = { _, _, _, _, _ -> },
    onWebCopy: (String) -> Unit = {},
    onTriggerCopyAll: () -> Unit = {},
    onTriggerPasteAll: (Boolean) -> Unit = {},
    onSavePassword: (String) -> Unit = {},
    onOpenTab: (String) -> Unit = {},
    onSwitchTab: (String) -> Unit = {},
    onCloseTab: (String) -> Unit = {},
    onSelectCountry: (IdentityCountry, Boolean) -> Unit = { _, _ -> },
    onTriggerGrabOtp: () -> Unit = {},
    onToggleDesktopMode: () -> Unit = {},
    onChoiceEvent: (String, String, String, Int, Boolean, Boolean) -> Unit = { _, _, _, _, _, _ -> },
    onFormSubmit: (String) -> Unit = {},
    onBrowserLoaded: (String, String, String?) -> Unit = { _, _, _ -> },
    onBrowserError: (String?) -> Unit = {},
    onConnectOpenVpn: (OpenSourceVpnProvider, String, String) -> Unit = { _, _, _ -> },
    onDisconnectOpenVpn: () -> Unit = {},
    onVpnBookPasswordChange: (String) -> Unit = {},
    requireVpnGate: Boolean = true,
    vpnGateStatusText: String = "",
    isVpnBusy: Boolean = false,
    onRetryVpn: () -> Unit = {},
    onAllowDirectIp: () -> Unit = {}
) {
    var showPowerDialog by remember { mutableStateOf(false) }
    val systemVpnState by SystemVpnStateHolder.state.collectAsStateWithLifecycle()

    BackHandler {
        val handledInsideVm = onVirtualBack()
        if (!handledInsideVm) {
            showPowerDialog = true
        }
    }

    val accent = AccentPaletteOption.fromKey(vm.accentColorKey).color
    val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
    val installedApps = remember(vm.installedPackagesCsv) {
        vm.installedPackages.mapNotNull { VirtualAppId.fromPackage(it) }.map { VirtualAppCatalog.specFor(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04070D))
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HostSessionToolbar(
            vm = vm,
            runtime = runtime,
            accent = accent,
            onToggleFrame = onToggleDeviceFrame,
            onFloatActiveApp = { runtime.openAppId?.let(onOpenFloatingApp) },
            onOpenCustomizer = onOpenCustomizer,
            onReboot = onReboot,
            onPowerMenu = { showPowerDialog = true }
        )

        val framePadding = if (runtime.deviceFrameMode) 10.dp else 0.dp
        val frameCorner = if (runtime.deviceFrameMode) 28.dp else 0.dp

        Box(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(horizontal = framePadding, vertical = if (runtime.deviceFrameMode) 6.dp else 0.dp)
                .clip(RoundedCornerShape(frameCorner))
                .border(
                    width = if (runtime.deviceFrameMode) 2.5.dp else 0.dp,
                    color = if (runtime.deviceFrameMode) accent.copy(alpha = 0.55f) else Color.Transparent,
                    shape = RoundedCornerShape(frameCorner)
                )
                .background(Color.Black)
        ) {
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
                val dpiScaleFactor = remember(vm.dpiScale) {
                    (420f / vm.dpiScale.toFloat()).coerceIn(0.80f, 1.22f)
                }
                val virtualDensity = Density(
                    density = hostDensity.density * dpiScaleFactor,
                    fontScale = hostDensity.fontScale
                )

                CompositionLocalProvider(LocalDensity provides virtualDensity) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Tappable Virtual Status Bar -> opens Quick Control Center!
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
                                    onDisableVpn = {
                                        onUpdateVm(vm.copy(vpnEnabled = false, vpnExitIp = "", vpnStatusLabel = "Direct"))
                                    },
                                    onBrowserError = onBrowserError,
                                    requireVpnGate = requireVpnGate,
                                    vpnGateStatusText = vpnGateStatusText,
                                    isVpnBusy = isVpnBusy,
                                    onRetryVpn = onRetryVpn,
                                    onOpenVpnModal = onOpenCustomizer,
                                    onAllowDirectIp = onAllowDirectIp,
                                    onBrowserError = onBrowserError
                                )
                            } else if (runtime.openAppId == null) {
                                VirtualHomeScreen(
                                    vm = vm,
                                    installedApps = installedApps,
                                    customApps = customApps,
                                    storageBreakdown = storageBreakdown,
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
                                    storageBreakdown = storageBreakdown,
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
                                    syncEvents = syncEvents,
                                    onFieldEvent = onFieldEvent,
                                    onWebCopy = onWebCopy,
                                    onTriggerCopyAll = onTriggerCopyAll,
                                    onTriggerPasteAll = onTriggerPasteAll,
                                    onSavePassword = onSavePassword,
                                    onOpenTab = onOpenTab,
                                    onSwitchTab = onSwitchTab,
                                    onCloseTab = onCloseTab,
                                    onSelectCountry = onSelectCountry,
                                    onTriggerGrabOtp = onTriggerGrabOtp,
                                    onToggleDesktopMode = onToggleDesktopMode,
                                    onChoiceEvent = onChoiceEvent,
                                    onFormSubmit = onFormSubmit,
                                    onShufflePersona = onShufflePersona,
                                    onBrowserLoaded = onBrowserLoaded,
                                    onBrowserError = onBrowserError,
                                    onConnectOpenVpn = onConnectOpenVpn,
                                    onDisconnectOpenVpn = onDisconnectOpenVpn,
                                    onVpnBookPasswordChange = onVpnBookPasswordChange,
                                    requireVpnGate = requireVpnGate,
                                    vpnGateStatusText = vpnGateStatusText,
                                    isVpnBusy = isVpnBusy,
                                    onRetryVpn = onRetryVpn,
                                    onOpenVpnModal = onOpenCustomizer,
                                    onAllowDirectIp = onAllowDirectIp
                                )
                            }

                            // Floating Mini-Window inside the Hosted Android
                            runtime.floatingAppId?.let { floatId ->
                                DraggableFloatingMiniWindow(
                                    appId = floatId,
                                    vm = vm,
                                    files = files,
                                    storageBreakdown = storageBreakdown,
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
                                    onExpand = onExpandFloatingApp,
                                    onClose = onCloseFloatingApp,
                                    requireVpnGate = requireVpnGate,
                                    vpnGateStatusText = vpnGateStatusText,
                                    isVpnBusy = isVpnBusy,
                                    onRetryVpn = onRetryVpn,
                                    onAllowDirectIp = onAllowDirectIp
                                )
                            }

                            val animDuration = (220 * vm.animationScale).toInt().coerceAtLeast(1)
                            androidx.compose.animation.AnimatedVisibility(
                                visible = runtime.showAppDrawer,
                                enter = slideInVertically(tween(animDuration)) { it / 2 } + fadeIn(tween(animDuration)),
                                exit = slideOutVertically(tween(animDuration)) { it / 2 } + fadeOut(tween(animDuration))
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
                                enter = fadeIn(tween(animDuration)),
                                exit = fadeOut(tween(animDuration))
                            ) {
                                VirtualRecentsOverlay(
                                    recentApps = runtime.recentApps,
                                    accent = accent,
                                    onSelectApp = onLaunchApp,
                                    onFloatApp = onOpenFloatingApp,
                                    onCloseApp = onCloseRecentApp,
                                    onClearAll = onClearAllRecents,
                                    onDismiss = onToggleRecents
                                )
                            }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = runtime.showQuickSettings,
                                enter = slideInVertically(tween(animDuration)) { -it / 2 } + fadeIn(tween(animDuration)),
                                exit = slideOutVertically(tween(animDuration)) { -it / 2 } + fadeOut(tween(animDuration))
                            ) {
                                VirtualQuickSettingsOverlay(
                                    vm = vm,
                                    runtime = runtime,
                                    storage = storageBreakdown,
                                    accent = accent,
                                    onDismiss = { onToggleQuickSettings(false) },
                                    onToggleWifi = onToggleWifi,
                                    onToggleData = onToggleData,
                                    onToggleDarkMode = { onUpdateVm(vm.copy(forceDarkMode = !vm.forceDarkMode)) },
                                    onBrightnessChange = { onUpdateVm(vm.copy(brightnessPercent = it)) },
                                    onLockDevice = onLockDevice,
                                    onOpenCustomizer = onOpenCustomizer,
                                    onReboot = onReboot,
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

                            // Virtual Lock Screen
                            androidx.compose.animation.AnimatedVisibility(
                                visible = runtime.isLocked,
                                enter = fadeIn(tween(180)),
                                exit = slideOutVertically(tween(240)) { -it } + fadeOut(tween(180))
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

            // Virtual Screen Brightness Dimming Layer
            val dimAlpha = ((100 - vm.brightnessPercent).coerceIn(0, 75) / 100f) * 0.65f
            if (dimAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dimAlpha))
                )
            }
        }
    }

    if (showPowerDialog) {
        AlertDialog(
            onDismissRequest = { showPowerDialog = false },
            title = { Text("${vm.name} Power Menu") },
            text = { Text("Choose an action for this hosted virtual Android environment.") },
            confirmButton = {
                Button(
                    onClick = {
                        showPowerDialog = false
                        onPowerOff()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_power_off_button")
                ) {
                    Text("Power Off")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        showPowerDialog = false
                        onOpenCustomizer()
                    }) { Text("Lab") }
                    TextButton(onClick = {
                        showPowerDialog = false
                        onReboot()
                    }) { Text("Reboot") }
                    TextButton(onClick = { showPowerDialog = false }) { Text("Cancel") }
                }
            }
        )
    }
}

@Composable
private fun HostSessionToolbar(
    vm: VirtualDeviceEntity,
    runtime: RuntimeOsState,
    accent: Color,
    onToggleFrame: () -> Unit,
    onFloatActiveApp: () -> Unit,
    onOpenCustomizer: () -> Unit,
    onReboot: () -> Unit,
    onPowerMenu: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF34D399)))
            Text(
                text = vm.name,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (vm.showFpsHud) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = accent.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "${runtime.liveFps}FPS · ${runtime.liveRamUsedMb}M",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (runtime.openAppId != null) {
                IconButton(
                    onClick = onFloatActiveApp,
                    modifier = Modifier.size(38.dp).testTag("vm_toolbar_float_app")
                ) {
                    Icon(Icons.Default.PictureInPictureAlt, contentDescription = "Float Window", tint = accent)
                }
            }
            IconButton(onClick = onToggleFrame, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = if (runtime.deviceFrameMode) Icons.Default.Fullscreen else Icons.Default.FullscreenExit,
                    contentDescription = "Toggle Device Frame",
                    tint = Color.White
                )
            }
            IconButton(onClick = onOpenCustomizer, modifier = Modifier.size(38.dp).testTag("vm_toolbar_customize")) {
                Icon(Icons.Default.Tune, contentDescription = "Customize VM", tint = accent)
            }
            IconButton(onClick = onReboot, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Reboot VM", tint = Color.White)
            }
            IconButton(onClick = onPowerMenu, modifier = Modifier.size(38.dp).testTag("vm_toolbar_power")) {
                Icon(Icons.Default.PowerSettingsNew, contentDescription = "Power Options", tint = Color(0xFFFB7185))
            }
        }
    }
}

@Composable
private fun DraggableFloatingMiniWindow(
    appId: VirtualAppId,
    vm: VirtualDeviceEntity,
    files: List<VirtualFileEntity>,
    storageBreakdown: StorageBreakdown?,
    runtime: RuntimeOsState,
    accent: Color,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onClearCache: () -> Unit,
    onNavigateFilesPath: (String) -> Unit,
    onNavigateFilesUp: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onSaveFile: (String, String, Long?, String?) -> Unit,
    onDeleteFile: (VirtualFileEntity) -> Unit,
    onInstallApp: (VirtualAppId) -> Unit,
    onUninstallApp: (VirtualAppId) -> Unit,
    onLaunchApp: (VirtualAppId) -> Unit,
    onRunTerminalCommand: (String) -> Unit,
    onOpenCustomizer: () -> Unit,
    onShowMessage: (String) -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    requireVpnGate: Boolean = true,
    vpnGateStatusText: String = "",
    isVpnBusy: Boolean = false,
    onRetryVpn: () -> Unit = {},
    onAllowDirectIp: () -> Unit = {}
) {
    var offsetX by remember { mutableFloatStateOf(24f) }
    var offsetY by remember { mutableFloatStateOf(80f) }
    val spec = VirtualAppCatalog.specFor(appId)

    Card(
        modifier = Modifier
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .width(275.dp)
            .height(340.dp)
            .testTag("floating_mini_window"),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.5.dp, accent),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A101D)),
        elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141F35))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount.x).coerceIn(0f, 320f)
                            offsetY = (offsetY + dragAmount.y).coerceIn(0f, 520f)
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${spec.name} (Floating)",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onExpand, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.OpenInFull, contentDescription = "Expand", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close floating window", tint = Color(0xFFFB7185), modifier = Modifier.size(16.dp))
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                VirtualAppHost(
                    appId = appId,
                    vm = vm,
                    files = files,
                    storageBreakdown = storageBreakdown,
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
                    requireVpnGate = requireVpnGate,
                    vpnGateStatusText = vpnGateStatusText,
                    isVpnBusy = isVpnBusy,
                    onRetryVpn = onRetryVpn,
                    onOpenVpnModal = onOpenCustomizer,
                    onAllowDirectIp = onAllowDirectIp
                )
            }
        }
    }
}

@Composable
internal fun BootSplashOverlay(
    vm: VirtualDeviceEntity,
    androidVer: VirtualAndroidVersion,
    progress: Float,
    statusText: String,
    accent: Color
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060A13))
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Android, contentDescription = null, tint = accent, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text("${vm.manufacturer} ${vm.deviceModel}", style = MaterialTheme.typography.headlineMedium, color = Color.White, textAlign = TextAlign.Center)
        Text("${vm.osSkinName} · ${androidVer.label} · ${vm.storageQuotaGb} GB · ${vm.ramGb} GB RAM", style = MaterialTheme.typography.labelMedium, color = accent, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth(0.75f).height(6.dp).clip(RoundedCornerShape(50)),
            color = accent,
            trackColor = Color(0xFF1B2741)
        )
        Spacer(Modifier.height(12.dp))
        Text(statusText, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF94A3B8), textAlign = TextAlign.Center)
    }
}

@Composable
internal fun VirtualStatusBar(
    vm: VirtualDeviceEntity,
    runtime: RuntimeOsState,
    accent: Color,
    onOpenQuickSettings: () -> Unit
) {
    val systemVpn by SystemVpnStateHolder.state.collectAsStateWithLifecycle()
    val geo = remember(vm.id, vm.personaCountry, vm.personaCity) {
        VirtualIdentityCatalog.resolveGeoTimezone(vm)
    }
    var timeText by remember { mutableStateOf("") }
    LaunchedEffect(geo.timeZoneId) {
        val fmt = SimpleDateFormat("HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone(geo.timeZoneId)
        }
        while (true) {
            timeText = fmt.format(Date())
            delay(15_000L)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(onClick = onOpenQuickSettings)
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("virtual_status_bar"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("$timeText · ${geo.country.code}", style = MaterialTheme.typography.labelMedium, color = Color.White)
            if (vm.virtualRootEnabled) {
                Text("#", style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Bold)
            }
            Text("API ${vm.androidVersionApi}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
            Icon(Icons.Default.ExpandMore, contentDescription = "Quick Settings", tint = Color(0xFF94A3B8), modifier = Modifier.size(14.dp))
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (systemVpn.isConnected || vm.hasActiveVpnRoute) {
                val vpnLabel = when {
                    systemVpn.isConnected -> systemVpn.countryCode.ifBlank { "VPN" }
                    vm.vpnExitCountry.isNotBlank() -> vm.vpnExitCountry
                    else -> "VPN"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VpnLock,
                        contentDescription = "Active VPN",
                        tint = Color(0xFF34D399),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(vpnLabel, style = MaterialTheme.typography.labelSmall, color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                }
            }
            Icon(
                imageVector = if (runtime.virtualWifiOn) Icons.Default.Wifi else Icons.Default.WifiOff,
                contentDescription = "Wi-Fi",
                tint = if (runtime.virtualWifiOn) accent else Color(0xFF64748B),
                modifier = Modifier.size(16.dp)
            )
            Icon(
                imageVector = Icons.Default.SignalCellularAlt,
                contentDescription = "5G",
                tint = if (runtime.virtualMobileDataOn) Color.White else Color(0xFF64748B),
                modifier = Modifier.size(16.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Icon(
                    imageVector = if (vm.isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
                    contentDescription = "Battery",
                    tint = if (vm.batteryLevel <= 20) Color(0xFFFB7185) else Color(0xFF34D399),
                    modifier = Modifier.size(16.dp)
                )
                Text("${vm.batteryLevel}%", style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
        }
    }
}

@Composable
internal fun VirtualWallpaperLayer(vm: VirtualDeviceEntity) {
    val option = WallpaperOption.fromKey(vm.wallpaperKey)
    if (option == WallpaperOption.CUSTOM_PHOTO && !vm.customWallpaperUri.isNullOrBlank()) {
        Image(
            painter = rememberAsyncImagePainter(vm.customWallpaperUri),
            contentDescription = "Virtual Wallpaper",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
    } else {
        val resId = when (option) {
            WallpaperOption.MINIMAL_GRID -> R.drawable.img_wall_minimal_grid
            WallpaperOption.NEON_CIRCUIT -> R.drawable.img_wall_neon_circuit
            else -> R.drawable.img_wall_cyber_aurora
        }
        Image(
            painter = painterResource(id = resId),
            contentDescription = "Virtual Wallpaper",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.20f), Color.Black.copy(alpha = 0.50f))
                )
            )
    )
}

@Composable
internal fun VirtualHomeScreen(
    vm: VirtualDeviceEntity,
    installedApps: List<VirtualAppSpec>,
    customApps: List<VirtualInstalledAppEntity> = emptyList(),
    storageBreakdown: StorageBreakdown?,
    runtime: RuntimeOsState,
    accent: Color,
    onLaunchApp: (VirtualAppId) -> Unit,
    onLaunchCustomApp: (VirtualInstalledAppEntity) -> Unit = {},
    onOpenDrawer: () -> Unit,
    onOpenCustomizer: () -> Unit
) {
    val iconShape = IconShapeOption.fromKey(vm.iconShapeKey)
    val geo = remember(vm.id, vm.personaCountry, vm.personaCity) {
        VirtualIdentityCatalog.resolveGeoTimezone(vm)
    }
    var dateText by remember { mutableStateOf("") }
    var clockText by remember { mutableStateOf("") }
    LaunchedEffect(geo.timeZoneId) {
        val tz = TimeZone.getTimeZone(geo.timeZoneId)
        val df = SimpleDateFormat("EEE, MMM d", Locale.US).apply { timeZone = tz }
        val tf = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = tz }
        while (true) {
            val now = Date()
            dateText = df.format(now)
            clockText = tf.format(now)
            delay(15_000L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onLaunchApp(VirtualAppId.SYS_MON) },
            colors = CardDefaults.cardColors(containerColor = Color(0xAA0C1424)),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(clockText, style = MaterialTheme.typography.displaySmall, color = Color.White)
                    Text("$dateText · ${vm.deviceModel}", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFCBD5E1), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${geo.city}, ${geo.country.code} · ${geo.gmtLabel} · ${geo.latitude},${geo.longitude}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF38BDF8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${vm.storageQuotaGb} GB Disk", style = MaterialTheme.typography.labelLarge, color = accent)
                    if (storageBreakdown != null) {
                        Text(
                            "${String.format(Locale.US, "%.1f", storageBreakdown.freeMb / 1024f)} GB free",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                    Text(
                        "CPU ${runtime.liveCpuLoadPercent}% · ${vm.ramGb}G RAM",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF34D399)
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(vm.gridColumns.coerceIn(3, 5)),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(installedApps, key = { it.id.packageName }) { app ->
                VirtualAppIconTile(
                    app = app,
                    accent = accent,
                    iconShape = iconShape,
                    onClick = { onLaunchApp(app.id) }
                )
            }
            items(customApps, key = { "custom_${it.id}_${it.packageName}" }) { custom ->
                CustomAppIconTile(
                    app = custom,
                    fallbackAccent = accent,
                    iconShape = iconShape,
                    onClick = { onLaunchCustomApp(custom) }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xAA0D1525),
                modifier = Modifier
                    .clickable(onClick = onOpenDrawer)
                    .testTag("virtual_app_drawer_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Apps, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Text("All Apps", style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xBB0B1220),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    DockShortcutIcon(Icons.Default.Folder, "Files", accent, iconShape) { onLaunchApp(VirtualAppId.FILES) }
                    DockShortcutIcon(Icons.Default.Public, "Chrome", accent, iconShape) { onLaunchApp(VirtualAppId.BROWSER_CHROME) }
                    DockShortcutIcon(Icons.Default.PlayArrow, "Play Store", Color(0xFF34D399), iconShape) { onLaunchApp(VirtualAppId.PLAY_STORE) }
                    DockShortcutIcon(Icons.Default.Settings, "Settings", accent, iconShape) { onLaunchApp(VirtualAppId.SETTINGS) }
                    DockShortcutIcon(Icons.Default.Tune, "Lab", accent, iconShape, onClick = onOpenCustomizer)
                }
            }
        }
    }
}

@Composable
private fun VirtualAppIconTile(
    app: VirtualAppSpec,
    accent: Color,
    iconShape: IconShapeOption,
    onClick: () -> Unit
) {
    val (icon, tint) = appIconAndColor(app.id, accent)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(4.dp)
            .testTag("virtual_app_icon_${app.id.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(percent = (iconShape.cornerFraction * 100).toInt()))
                .background(tint.copy(alpha = 0.20f))
                .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(percent = (iconShape.cornerFraction * 100).toInt())),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = app.name, tint = tint, modifier = Modifier.size(28.dp))
        }
        Text(
            text = app.name,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun CustomAppIconTile(
    app: VirtualInstalledAppEntity,
    fallbackAccent: Color,
    iconShape: IconShapeOption,
    onClick: () -> Unit
) {
    val tint = remember(app.accentHex, fallbackAccent) {
        runCatching { Color(android.graphics.Color.parseColor(app.accentHex)) }.getOrElse { fallbackAccent }
    }
    val initial = app.appName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(4.dp)
            .testTag("custom_app_icon_${app.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(percent = (iconShape.cornerFraction * 100).toInt()))
                .background(tint.copy(alpha = 0.22f))
                .border(1.dp, tint.copy(alpha = 0.6f), RoundedCornerShape(percent = (iconShape.cornerFraction * 100).toInt())),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = tint
            )
        }
        Text(
            text = app.appName,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun VirtualCustomAppContainer(
    app: VirtualInstalledAppEntity,
    vm: VirtualDeviceEntity,
    accent: Color,
    isDark: Boolean,
    onShowMessage: (String) -> Unit,
    onBackToHome: () -> Unit,
    onOpenInChrome: () -> Unit,
    isMultiInstance: Boolean = false,
    syncEvents: SharedFlow<MultiSyncCommand>? = null,
    syncAllEnabled: Boolean = false,
    syncInputMode: SyncInputMode = SyncInputMode.SMART_UNIQUE,
    activeFieldCategory: FormFieldCategory? = null,
    activeFieldEffectiveUnique: Boolean = true,
    webViewPool: MultiWebViewPool? = null,
    onEmitSync: (MultiSyncCommand) -> Unit = {},
    onToggleSyncInputMode: () -> Unit = {},
    onToggleActiveFieldUnique: () -> Unit = {},
    onFieldEvent: (String, String, FormFieldCategory, String, Boolean) -> Unit = { _, _, _, _, _ -> },
    onChoiceEvent: (String, String, String, Int, Boolean, Boolean) -> Unit = { _, _, _, _, _, _ -> },
    onFormSubmit: (String) -> Unit = {},
    onWebCopy: (String) -> Unit = {},
    onTriggerCopyAll: () -> Unit = {},
    onTriggerPasteAll: (Boolean) -> Unit = {},
    onTriggerGrabOtp: () -> Unit = {},
    onToggleDesktopMode: () -> Unit = {},
    onSavePassword: (String) -> Unit = {},
    onSelectCountry: (IdentityCountry, Boolean) -> Unit = { _, _ -> },
    onTriggerSmartFill: () -> Unit = {},
    onShufflePersona: () -> Unit = {},
    onWebViewportMeasured: (Int, Int) -> Unit = { _, _ -> },
    onBrowserLoaded: (String, String, String?) -> Unit = { _, _, _ -> },
    onBrowserError: (String?) -> Unit = {},
    onDisableVpn: (() -> Unit)? = null,
    requireVpnGate: Boolean = false,
    vpnGateStatusText: String = "",
    isVpnBusy: Boolean = false,
    onRetryVpn: () -> Unit = {},
    onOpenVpnModal: () -> Unit = {},
    onAllowDirectIp: () -> Unit = {}
) {
    val appTint = remember(app.accentHex, accent) {
        runCatching { Color(android.graphics.Color.parseColor(app.accentHex)) }.getOrElse { accent }
    }
    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0A101D))) {
        Surface(color = Color(0xFF10192D), tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(onClick = onBackToHome, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close App", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${app.appName} v${app.versionName}",
                            style = MaterialTheme.typography.titleSmall,
                            color = appTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${app.packageName} · ${if (vm.gmsEnabled) "GMS ${vm.gmsVersionName}" else "GMS Off"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                TextButton(onClick = onOpenInChrome, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                    Text("Chrome", style = MaterialTheme.typography.labelSmall, color = appTint)
                }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            VirtualBrowserApp(
                vm = vm,
                engine = VirtualBrowserEngine.CHROME,
                accent = appTint,
                isDark = isDark,
                onShowMessage = onShowMessage,
                isMultiInstance = isMultiInstance,
                initialUrl = app.launchUrl,
                browserTabs = listOf(BrowserTabState(tabId = "app_${app.id}", title = app.appName, url = app.launchUrl)),
                activeTabId = "app_${app.id}",
                syncEvents = syncEvents,
                syncAllEnabled = syncAllEnabled,
                syncInputMode = syncInputMode,
                activeFieldCategory = activeFieldCategory,
                activeFieldEffectiveUnique = activeFieldEffectiveUnique,
                webViewPool = webViewPool,
                onEmitSync = onEmitSync,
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
                onPageLoaded = onBrowserLoaded,
                onPageError = onBrowserError,
                onDisableVpn = onDisableVpn,
                requireVpnGate = requireVpnGate,
                vpnGateStatusText = vpnGateStatusText,
                isVpnBusy = isVpnBusy,
                onRetryVpn = onRetryVpn,
                onOpenVpnModal = onOpenVpnModal,
                onAllowDirectIp = onAllowDirectIp
            )
        }
    }
}

@Composable
private fun DockShortcutIcon(
    icon: ImageVector,
    label: String,
    accent: Color,
    iconShape: IconShapeOption,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(percent = (iconShape.cornerFraction * 100).toInt()))
            .background(accent.copy(alpha = 0.16f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(24.dp))
    }
}

@Composable
internal fun VirtualAppHost(
    appId: VirtualAppId,
    vm: VirtualDeviceEntity,
    files: List<VirtualFileEntity>,
    customApps: List<VirtualInstalledAppEntity> = emptyList(),
    storageBreakdown: StorageBreakdown?,
    runtime: RuntimeOsState,
    accent: Color,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onClearCache: () -> Unit,
    onNavigateFilesPath: (String) -> Unit,
    onNavigateFilesUp: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onSaveFile: (String, String, Long?, String?) -> Unit,
    onDeleteFile: (VirtualFileEntity) -> Unit,
    onInstallApp: (VirtualAppId) -> Unit,
    onUninstallApp: (VirtualAppId) -> Unit,
    onInstallCustomApp: (String, String, String, String, String, Int, Int, String) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onUninstallCustomApp: (VirtualInstalledAppEntity) -> Unit = {},
    onLaunchCustomApp: (VirtualInstalledAppEntity) -> Unit = {},
    onOpenUrlInBrowser: (String) -> Unit = {},
    onLaunchApp: (VirtualAppId) -> Unit,
    onRunTerminalCommand: (String) -> Unit,
    onOpenCustomizer: () -> Unit,
    onShowMessage: (String) -> Unit,
    isMultiInstance: Boolean = false,
    syncEvents: SharedFlow<MultiSyncCommand>? = null,
    syncAllEnabled: Boolean = false,
    syncInputMode: SyncInputMode = SyncInputMode.SMART_UNIQUE,
    activeFieldCategory: FormFieldCategory? = null,
    activeFieldEffectiveUnique: Boolean = true,
    webViewPool: MultiWebViewPool? = null,
    onEmitSync: (MultiSyncCommand) -> Unit = {},
    onToggleSyncInputMode: () -> Unit = {},
    onToggleActiveFieldUnique: () -> Unit = {},
    onFieldEvent: (String, String, FormFieldCategory, String, Boolean) -> Unit = { _, _, _, _, _ -> },
    onWebCopy: (String) -> Unit = {},
    onTriggerCopyAll: () -> Unit = {},
    onTriggerPasteAll: (Boolean) -> Unit = {},
    onSavePassword: (String) -> Unit = {},
    onOpenTab: (String) -> Unit = {},
    onSwitchTab: (String) -> Unit = {},
    onCloseTab: (String) -> Unit = {},
    onSelectCountry: (IdentityCountry, Boolean) -> Unit = { _, _ -> },
    onTriggerSmartFill: () -> Unit = {},
    onTriggerGrabOtp: () -> Unit = {},
    onToggleDesktopMode: () -> Unit = {},
    onChoiceEvent: (String, String, String, Int, Boolean, Boolean) -> Unit = { _, _, _, _, _, _ -> },
    onFormSubmit: (String) -> Unit = {},
    onShufflePersona: () -> Unit = {},
    onWebViewportMeasured: (Int, Int) -> Unit = { _, _ -> },
    onBrowserLoaded: (String, String, String?) -> Unit = { _, _, _ -> },
    onBrowserError: (String?) -> Unit = {},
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
    when (appId) {
        VirtualAppId.FILES -> VirtualFilesApp(
            currentPath = runtime.currentFilesPath,
            allFiles = files,
            storageBreakdown = storageBreakdown,
            accent = accent,
            isDark = vm.forceDarkMode,
            onNavigatePath = onNavigateFilesPath,
            onNavigateUp = onNavigateFilesUp,
            onCreateFolder = onCreateFolder,
            onSaveFile = { name, content, id -> onSaveFile(name, content, id, null) },
            onDeleteFile = onDeleteFile,
            onClearCache = onClearCache
        )
        VirtualAppId.SETTINGS -> VirtualSettingsApp(
            vm = vm,
            storageBreakdown = storageBreakdown,
            accent = accent,
            isDark = vm.forceDarkMode,
            onUpdateVm = onUpdateVm,
            onClearCache = onClearCache,
            onOpenFullCustomizer = onOpenCustomizer,
            onConnectOpenVpn = onConnectOpenVpn,
            onDisconnectOpenVpn = onDisconnectOpenVpn,
            onVpnBookPasswordChange = onVpnBookPasswordChange
        )
        VirtualAppId.BROWSER_CHROME,
        VirtualAppId.BROWSER_SAMSUNG,
        VirtualAppId.BROWSER_FIREFOX,
        VirtualAppId.BROWSER_BRAVE -> {
            val engine = when (appId) {
                VirtualAppId.BROWSER_SAMSUNG -> VirtualBrowserEngine.SAMSUNG
                VirtualAppId.BROWSER_FIREFOX -> VirtualBrowserEngine.FIREFOX
                VirtualAppId.BROWSER_BRAVE -> VirtualBrowserEngine.BRAVE
                else -> VirtualBrowserEngine.CHROME
            }
            VirtualBrowserApp(
                vm = vm,
                engine = engine,
                accent = accent,
                isDark = vm.forceDarkMode,
                onShowMessage = onShowMessage,
                isMultiInstance = isMultiInstance,
                initialUrl = runtime.browserUrl,
                browserTabs = runtime.browserTabs,
                activeTabId = runtime.activeTabId,
                virtualClipboard = runtime.virtualClipboard,
                lastCapturedPassword = runtime.lastCapturedPassword,
                syncEvents = syncEvents,
                syncAllEnabled = syncAllEnabled,
                syncInputMode = syncInputMode,
                activeFieldCategory = activeFieldCategory,
                activeFieldEffectiveUnique = activeFieldEffectiveUnique,
                desktopMode = runtime.browserDesktopMode,
                webViewPool = webViewPool,
                onEmitSync = onEmitSync,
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
                onPageLoaded = onBrowserLoaded,
                onPageError = onBrowserError,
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
        }
        VirtualAppId.TERMINAL -> VirtualTerminalApp(
            lines = runtime.terminalLines,
            workingDir = runtime.terminalWorkingDir,
            isSuperuser = runtime.isSuperuserShell,
            accent = accent,
            onRunCommand = onRunTerminalCommand
        )
        VirtualAppId.APP_VAULT -> VirtualPackageManagerApp(
            vm = vm,
            accent = accent,
            isDark = vm.forceDarkMode,
            installedCustomApps = customApps,
            onInstall = onInstallApp,
            onUninstall = onUninstallApp,
            onOpenApp = onLaunchApp,
            onLaunchCustomApp = onLaunchCustomApp,
            onUninstallCustomApp = onUninstallCustomApp
        )
        VirtualAppId.PLAY_STORE -> VirtualPlayStoreApp(
            vm = vm,
            installedCustomApps = customApps,
            accent = accent,
            isDark = vm.forceDarkMode,
            initialTab = 0,
            onInstallCustomApp = onInstallCustomApp,
            onUninstallCustomApp = onUninstallCustomApp,
            onLaunchCustomApp = onLaunchCustomApp,
            onOpenUrlInBrowser = onOpenUrlInBrowser,
            onUpdateVm = onUpdateVm,
            onShowMessage = onShowMessage
        )
        VirtualAppId.PLAY_SERVICES -> VirtualPlayStoreApp(
            vm = vm,
            installedCustomApps = customApps,
            accent = accent,
            isDark = vm.forceDarkMode,
            initialTab = 2,
            onInstallCustomApp = onInstallCustomApp,
            onUninstallCustomApp = onUninstallCustomApp,
            onLaunchCustomApp = onLaunchCustomApp,
            onOpenUrlInBrowser = onOpenUrlInBrowser,
            onUpdateVm = onUpdateVm,
            onShowMessage = onShowMessage
        )
        VirtualAppId.NOTES -> VirtualNotesApp(
            files = files,
            accent = accent,
            isDark = vm.forceDarkMode,
            onSaveNote = { name, content, id -> onSaveFile(name, content, id, "/sdcard/Documents") }
        )
        VirtualAppId.SYS_MON -> VirtualSysMonApp(
            vm = vm,
            runtime = runtime,
            storage = storageBreakdown,
            accent = accent,
            isDark = vm.forceDarkMode
        )
        VirtualAppId.CALCULATOR -> VirtualCalculatorApp(accent = accent, isDark = vm.forceDarkMode)
        VirtualAppId.SKETCH -> VirtualSketchApp(accent = accent, isDark = vm.forceDarkMode)
        VirtualAppId.CLOCK -> VirtualClockApp(vm = vm, accent = accent, isDark = vm.forceDarkMode)
    }
}

@Composable
internal fun VirtualAppDrawerOverlay(
    apps: List<VirtualAppSpec>,
    customApps: List<VirtualInstalledAppEntity> = emptyList(),
    accent: Color,
    isDark: Boolean,
    iconShape: IconShapeOption,
    onLaunchApp: (VirtualAppId) -> Unit,
    onLaunchCustomApp: (VirtualInstalledAppEntity) -> Unit = {},
    onClose: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = (if (isDark) Color(0xF0080D18) else Color(0xF5F4F7FB))
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("App Drawer (${apps.size + customApps.size})", style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close Drawer")
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(apps, key = { it.id.packageName }) { app ->
                    VirtualAppIconTile(
                        app = app,
                        accent = accent,
                        iconShape = iconShape,
                        onClick = { onLaunchApp(app.id) }
                    )
                }
                items(customApps, key = { "drawer_custom_${it.id}_${it.packageName}" }) { custom ->
                    CustomAppIconTile(
                        app = custom,
                        fallbackAccent = accent,
                        iconShape = iconShape,
                        onClick = { onLaunchCustomApp(custom) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun VirtualRecentsOverlay(
    recentApps: List<VirtualAppId>,
    accent: Color,
    onSelectApp: (VirtualAppId) -> Unit,
    onFloatApp: ((VirtualAppId) -> Unit)? = null,
    onCloseApp: (VirtualAppId) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onDismiss),
        color = Color(0xDD060A14)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Running Apps (${recentApps.size})", style = MaterialTheme.typography.titleLarge, color = Color.White)
                if (recentApps.isNotEmpty()) {
                    OutlinedButton(onClick = onClearAll) { Text("Clear All") }
                }
            }

            if (recentApps.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("No recent virtual tasks", style = MaterialTheme.typography.bodyLarge, color = Color(0xFF94A3B8))
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                    contentPadding = PaddingValues(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(recentApps, key = { it.packageName }) { appId ->
                        val spec = VirtualAppCatalog.specFor(appId)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectApp(appId) },
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF131D31)),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(spec.name, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    Text("${spec.ramMb} MB active RAM", style = MaterialTheme.typography.labelSmall, color = accent)
                                }
                                Row {
                                    if (onFloatApp != null) {
                                        IconButton(onClick = { onFloatApp(appId) }) {
                                            Icon(Icons.Default.PictureInPictureAlt, contentDescription = "Float Window", tint = accent)
                                        }
                                    }
                                    IconButton(onClick = { onCloseApp(appId) }) {
                                        Icon(Icons.Default.Close, contentDescription = "Close app", tint = Color(0xFFFB7185))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun VirtualNavigationBar(
    navStyle: NavStyleOption,
    accent: Color,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onRecents: () -> Unit
) {
    Surface(color = Color.Black.copy(alpha = 0.88f)) {
        if (navStyle == NavStyleOption.THREE_BUTTON) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("virtual_nav_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Virtual Back", tint = Color.White)
                }
                IconButton(onClick = onHome, modifier = Modifier.testTag("virtual_nav_home")) {
                    Icon(Icons.Default.Home, contentDescription = "Virtual Home", tint = accent)
                }
                IconButton(onClick = onRecents, modifier = Modifier.testTag("virtual_nav_recents")) {
                    Icon(Icons.Default.ViewCarousel, contentDescription = "Virtual Recents", tint = Color.White)
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp).testTag("virtual_nav_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Virtual Back", tint = Color(0xFF94A3B8), modifier = Modifier.size(18.dp))
                }
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onHome)
                        .testTag("virtual_nav_home"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(104.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.85f))
                    )
                }
                IconButton(onClick = onRecents, modifier = Modifier.size(40.dp).testTag("virtual_nav_recents")) {
                    Icon(Icons.Default.ViewCarousel, contentDescription = "Virtual Recents", tint = Color(0xFF94A3B8), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

private fun appIconAndColor(id: VirtualAppId, accent: Color): Pair<ImageVector, Color> = when (id) {
    VirtualAppId.FILES -> Icons.Default.Folder to accent
    VirtualAppId.SETTINGS -> Icons.Default.Settings to Color(0xFF94A3B8)
    VirtualAppId.BROWSER_CHROME -> Icons.Default.Public to Color(0xFF4285F4)
    VirtualAppId.BROWSER_SAMSUNG -> Icons.Default.Language to Color(0xFF818CF8)
    VirtualAppId.BROWSER_FIREFOX -> Icons.Default.TravelExplore to Color(0xFFFF7139)
    VirtualAppId.BROWSER_BRAVE -> Icons.Default.Shield to Color(0xFFFB542B)
    VirtualAppId.TERMINAL -> Icons.Default.Terminal to Color(0xFF34D399)
    VirtualAppId.APP_VAULT -> Icons.Default.Storefront to Color(0xFFA78BFA)
    VirtualAppId.PLAY_STORE -> Icons.Default.PlayArrow to Color(0xFF34D399)
    VirtualAppId.PLAY_SERVICES -> Icons.Default.Shield to Color(0xFF4285F4)
    VirtualAppId.NOTES -> Icons.Default.NoteAlt to Color(0xFFFBBF24)
    VirtualAppId.SYS_MON -> Icons.Default.MonitorHeart to Color(0xFFFB7185)
    VirtualAppId.CALCULATOR -> Icons.Default.Calculate to Color(0xFF38BDF8)
    VirtualAppId.SKETCH -> Icons.Default.Brush to Color(0xFFF472B6)
    VirtualAppId.CLOCK -> Icons.Default.Schedule to Color(0xFF2DD4BF)
}
