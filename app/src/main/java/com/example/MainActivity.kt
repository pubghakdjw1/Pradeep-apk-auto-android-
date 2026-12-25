package com.example

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.screens.HypervisorHomeScreen
import com.example.ui.screens.MultiVmSessionScreen
import com.example.ui.screens.VirtualOsShellScreen
import com.example.ui.screens.VmCustomizerScreen
import com.example.ui.theme.DroidSpaceTheme
import com.example.viewmodel.AppScreenRoute
import com.example.viewmodel.DroidSpaceViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DroidSpaceRoot()
        }
    }
}

@Composable
fun DroidSpaceRoot(viewModel: DroidSpaceViewModel = viewModel()) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pendingVpnReq by viewModel.pendingVpnPermissionIntent.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val vpnConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.onVpnPermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingVpnReq?.let { req -> vpnConsentLauncher.launch(req.first) }
    }

    LaunchedEffect(pendingVpnReq) {
        val req = pendingVpnReq
        if (req != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } else {
                vpnConsentLauncher.launch(req.first)
            }
        }
    }

    LaunchedEffect(uiState.runtime.snackbarMessage) {
        val msg = uiState.runtime.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    DroidSpaceTheme(darkTheme = uiState.hostPrefs.hostDarkTheme) {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0)
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Crossfade(targetState = uiState.runtime.route, label = "root_route") { route ->
                    when (route) {
                        AppScreenRoute.HypervisorHome -> {
                            HypervisorHomeScreen(
                                uiState = uiState,
                                calculateStorage = viewModel::calculateStorageForCard,
                                onBootVm = viewModel::bootVm,
                                onQuickLaunchMulti = viewModel::quickLaunchMultiSync,
                                onBootMultiVms = viewModel::bootMultiVms,
                                onCustomizeVm = viewModel::openCustomizer,
                                onCloneVm = viewModel::cloneVm,
                                onDeleteVm = viewModel::deleteVm,
                                onCreateVm = viewModel::createNewVm,
                                onCreateRandomVm = { viewModel.createRandomVm(openCustomizerAfter = false) },
                                onToggleHostDark = viewModel::setHostDarkTheme,
                                onToggleFastBoot = viewModel::setFastBootEnabled,
                                onToggleAutoBoot = viewModel::setAutoBootLastVm
                            )
                        }
                        is AppScreenRoute.VmCustomizer -> {
                            val vm = uiState.activeVm ?: uiState.devices.find { it.id == route.vmId }
                            if (vm != null) {
                                VmCustomizerScreen(
                                    vm = vm,
                                    storageBreakdown = uiState.storageBreakdown,
                                    onUpdateVm = viewModel::updateVm,
                                    onClearCache = viewModel::clearVmCache,
                                    onBootVm = viewModel::bootVm,
                                    onBack = viewModel::backFromCustomizer,
                                    onShufflePersona = { viewModel.shuffleVmPersona(vm.id) },
                                    onSelectCountry = { country ->
                                        viewModel.setVmIdentityCountry(vm.id, country, applyToAllRunning = false)
                                    },
                                    onTestVmVpn = { viewModel.testVmVpnIp(vm.id) },
                                    onConnectOpenVpn = viewModel::connectOpenSourceVpn,
                                    onDisconnectOpenVpn = viewModel::disconnectOpenSourceVpn,
                                    onVpnBookPasswordChange = viewModel::setVpnBookPassword
                                )
                            }
                        }
                        is AppScreenRoute.VirtualOsSession -> {
                            val vm = uiState.activeVm ?: uiState.devices.find { it.id == route.vmId }
                            if (vm != null) {
                                VirtualOsShellScreen(
                                    vm = vm,
                                    files = uiState.activeVmFiles,
                                    customApps = uiState.activeVmCustomApps,
                                    storageBreakdown = uiState.storageBreakdown,
                                    runtime = uiState.runtime,
                                    onUpdateVm = viewModel::updateVm,
                                    onClearCache = { viewModel.clearVmCache(vm.id) },
                                    onUnlockDevice = viewModel::unlockVirtualDevice,
                                    onLockDevice = viewModel::lockVirtualDevice,
                                    onToggleQuickSettings = viewModel::toggleQuickSettings,
                                    onOpenFloatingApp = viewModel::openFloatingApp,
                                    onCloseFloatingApp = viewModel::closeFloatingApp,
                                    onExpandFloatingApp = viewModel::expandFloatingApp,
                                    onLaunchApp = viewModel::launchVirtualApp,
                                    onLaunchCustomApp = viewModel::launchCustomApp,
                                    onVirtualBack = viewModel::virtualBack,
                                    onVirtualHome = viewModel::virtualHome,
                                    onToggleRecents = viewModel::toggleRecents,
                                    onCloseRecentApp = viewModel::closeRecentApp,
                                    onClearAllRecents = viewModel::clearAllRecentApps,
                                    onToggleAppDrawer = viewModel::toggleAppDrawer,
                                    onToggleDeviceFrame = viewModel::toggleDeviceFrame,
                                    onToggleWifi = viewModel::toggleVirtualWifi,
                                    onToggleData = viewModel::toggleVirtualData,
                                    onNavigateFilesPath = viewModel::navigateFilesPath,
                                    onNavigateFilesUp = viewModel::navigateFilesUp,
                                    onCreateFolder = viewModel::createVirtualFolder,
                                    onSaveFile = viewModel::saveVirtualFile,
                                    onDeleteFile = viewModel::deleteVirtualFile,
                                    onInstallApp = viewModel::installAppInVm,
                                    onUninstallApp = viewModel::uninstallAppInVm,
                                    onInstallCustomApp = viewModel::installCustomAppInVm,
                                    onUninstallCustomApp = viewModel::uninstallCustomAppInVm,
                                    onOpenUrlInBrowser = viewModel::openUrlInVmBrowser,
                                    onRunTerminalCommand = viewModel::executeTerminalCommand,
                                    onOpenCustomizer = { viewModel.openCustomizer(vm.id) },
                                    onReboot = viewModel::rebootCurrentVm,
                                    onPowerOff = viewModel::backToHypervisor,
                                    onShowMessage = viewModel::showSnackbar,
                                    onShufflePersona = { viewModel.shuffleVmPersona(vm.id) },
                                    syncEvents = viewModel.syncEvents,
                                    onFieldEvent = { key, sel, cat, value, isInput ->
                                        viewModel.reportActiveBrowserField(vm.id, key, sel, cat, value, isInput)
                                    },
                                    onWebCopy = { copied -> viewModel.reportVmWebCopy(vm.id, copied) },
                                    onTriggerCopyAll = { viewModel.triggerBrowserCopyAll(vm.id) },
                                    onTriggerPasteAll = { same -> viewModel.triggerSmartPasteAll(vm.id, same) },
                                    onSavePassword = { pass -> viewModel.saveCapturedPassword(vm.id, pass, applyToAllRunning = false) },
                                    onOpenTab = { url -> viewModel.openBrowserTab(vm.id, url) },
                                    onSwitchTab = { tabId -> viewModel.switchBrowserTab(vm.id, tabId) },
                                    onCloseTab = { tabId -> viewModel.closeBrowserTab(vm.id, tabId) },
                                    onSelectCountry = { country, _ -> viewModel.setVmIdentityCountry(vm.id, country, applyToAllRunning = false) },
                                    onTriggerGrabOtp = { viewModel.triggerGrabOtpAll(vm.id) },
                                    onToggleDesktopMode = { viewModel.toggleBrowserDesktopMode(vm.id) },
                                    onBrowserLoaded = { url, tabId, title -> viewModel.reportSingleVmBrowserLoaded(url, tabId, title) },
                                    onBrowserError = { err -> viewModel.reportSingleVmBrowserError(vm.id, err) },
                                    onConnectOpenVpn = viewModel::connectOpenSourceVpn,
                                    onDisconnectOpenVpn = viewModel::disconnectOpenSourceVpn,
                                    onVpnBookPasswordChange = viewModel::setVpnBookPassword,
                                    requireVpnGate = !uiState.multiSession.allowDirectHostIp,
                                    vpnGateStatusText = uiState.multiSession.vpnOperationStatus,
                                    isVpnBusy = uiState.multiSession.isVpnOperationBusy,
                                    onRetryVpn = { viewModel.retryConnectSingleVmVpn(vm.id) },
                                    onAllowDirectIp = { viewModel.setAllowDirectHostIp(true) }
                                )
                            }
                        }
                        is AppScreenRoute.MultiVmSession -> {
                            MultiVmSessionScreen(
                                uiState = uiState,
                                calculateStorage = viewModel::calculateStorageForCardWithFiles,
                                syncEvents = viewModel.syncEvents,
                                onEmitBrowserSync = viewModel::emitBrowserSync,
                                onBroadcastUrl = viewModel::multiBroadcastUrl,
                                onToggleSyncAll = viewModel::toggleSyncAll,
                                onToggleSyncInputMode = viewModel::toggleSyncInputMode,
                                onSelectSyncDelay = viewModel::setSyncDelayPreset,
                                onToggleActiveFieldUnique = viewModel::toggleActiveFieldUniqueOverride,
                                onReportFieldEvent = viewModel::reportActiveBrowserField,
                                onReportChoiceEvent = viewModel::reportChoiceEvent,
                                onReportFormSubmit = viewModel::reportFormSubmit,
                                onReportWebCopy = viewModel::reportVmWebCopy,
                                onTriggerCopyAll = viewModel::triggerBrowserCopyAll,
                                onTriggerPasteAll = viewModel::triggerSmartPasteAll,
                                onTriggerGrabOtp = viewModel::triggerGrabOtpAll,
                                onToggleDesktopMode = viewModel::toggleBrowserDesktopMode,
                                onSavePassword = { id, pass -> viewModel.saveCapturedPassword(id, pass, applyToAllRunning = true) },
                                onOpenTab = viewModel::openBrowserTab,
                                onSwitchTab = viewModel::switchBrowserTab,
                                onCloseTab = viewModel::closeBrowserTab,
                                onSelectCountry = viewModel::setVmIdentityCountry,
                                onAssignMixedCountries = viewModel::assignMixedCountries,
                                onOpenMapsPerCountry = viewModel::openGoogleMapsPerCountry,
                                onAutoAssignUniqueVpnIps = viewModel::autoAssignUniqueVpnIps,
                                onEnableOrbotMultiVpn = viewModel::enableOrbotMultiCircuitVpn,
                                onApplyBulkProxies = viewModel::applyBulkProxiesToRunningVms,
                                onTestVmVpnIp = viewModel::testVmVpnIp,
                                onToggleVmVpn = viewModel::toggleVmVpnEnabled,
                                onDisableAllVpn = viewModel::disableAllMultiVpn,
                                onConnectOpenVpn = viewModel::connectOpenSourceVpn,
                                onDisconnectOpenVpn = viewModel::disconnectOpenSourceVpn,
                                onVpnBookPasswordChange = viewModel::setVpnBookPassword,
                                onCopyAllVault = viewModel::copyAllVaultCredentials,
                                onSaveAllVaultToFiles = viewModel::saveAllVaultToFiles,
                                onTriggerSmartAutoFill = viewModel::triggerSmartAutoFillAll,
                                onShufflePersona = viewModel::shuffleVmPersona,
                                onSelectFrontVm = viewModel::setFocusedMultiVm,
                                onTogglePauseVm = viewModel::togglePauseMultiVm,
                                onRetryErrors = viewModel::retryErroredVms,
                                onSpawnRandomVm = viewModel::spawnAndAddRandomVmToMultiSession,
                                onAddVm = viewModel::addVmToMultiSession,
                                onRemoveVm = viewModel::removeVmFromMultiSession,
                                onRebootAll = viewModel::rebootAllMultiVms,
                                onRebootSingleVm = viewModel::multiRebootSingleVm,
                                onPowerOffAll = viewModel::backToHypervisor,
                                onReportBrowserLoaded = viewModel::reportVmBrowserLoaded,
                                onReportBrowserError = viewModel::reportVmBrowserError,
                                onUpdateVm = viewModel::multiUpdateVm,
                                onClearCache = viewModel::multiClearCache,
                                onLaunchApp = viewModel::multiLaunchApp,
                                onLaunchCustomApp = viewModel::multiLaunchCustomApp,
                                onVirtualBack = viewModel::multiVirtualBack,
                                onVirtualHome = viewModel::multiVirtualHome,
                                onToggleRecents = viewModel::multiToggleRecents,
                                onCloseRecentApp = viewModel::multiCloseRecentApp,
                                onClearAllRecents = viewModel::multiClearAllRecents,
                                onToggleAppDrawer = viewModel::multiToggleAppDrawer,
                                onToggleQuickSettings = viewModel::multiToggleQuickSettings,
                                onUnlockDevice = viewModel::multiUnlockDevice,
                                onLockDevice = viewModel::multiLockDevice,
                                onToggleWifi = viewModel::multiToggleWifi,
                                onToggleData = viewModel::multiToggleData,
                                onNavigateFilesPath = viewModel::multiNavigateFilesPath,
                                onNavigateFilesUp = viewModel::multiNavigateFilesUp,
                                onCreateFolder = viewModel::multiCreateFolder,
                                onSaveFile = viewModel::multiSaveFile,
                                onDeleteFile = viewModel::multiDeleteFile,
                                onInstallApp = viewModel::multiInstallApp,
                                onUninstallApp = viewModel::multiUninstallApp,
                                onInstallCustomApp = viewModel::multiInstallCustomApp,
                                onUninstallCustomApp = viewModel::multiUninstallCustomApp,
                                onOpenUrlInBrowser = viewModel::multiOpenUrlInBrowser,
                                onRunTerminalCommand = viewModel::multiRunTerminalCommand,
                                onOpenCustomizer = viewModel::openCustomizer,
                                onShowMessage = viewModel::showSnackbar,
                                onRetrySessionVpn = viewModel::retryConnectSessionVpn,
                                onAllowDirectHostIp = viewModel::setAllowDirectHostIp
                            )
                        }
                    }
                }
            }
        }
    }
}
