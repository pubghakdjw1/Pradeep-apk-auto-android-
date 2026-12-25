package com.example.ui.virtualapps

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.VirtualDeviceEntity
import com.example.model.FormFieldCategory
import com.example.model.IdentityCountry
import com.example.model.MultiSyncCommand
import com.example.model.ResolutionPreset
import com.example.model.SyncInputMode
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualBrowserEngine
import com.example.model.VirtualIdentityCatalog
import com.example.network.LiveExitGeoRegistry
import com.example.network.SystemVpnPhase
import com.example.network.SystemVpnStateHolder
import com.example.network.VmProxyHealthService
import com.example.network.VmProxyNetworkPool
import com.example.viewmodel.BrowserTabState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.roundToInt

private object BrowserSessionTracker {
    var lastVmId: Long = -1L
}

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun VirtualBrowserApp(
    vm: VirtualDeviceEntity,
    engine: VirtualBrowserEngine,
    accent: Color,
    isDark: Boolean,
    onShowMessage: (String) -> Unit,
    isMultiInstance: Boolean = false,
    initialUrl: String = "https://mydevice.io",
    browserTabs: List<BrowserTabState> = listOf(BrowserTabState(url = initialUrl)),
    activeTabId: String = "tab_1",
    virtualClipboard: String = "",
    lastCapturedPassword: String = "",
    syncEvents: SharedFlow<MultiSyncCommand>? = null,
    syncAllEnabled: Boolean = false,
    syncInputMode: SyncInputMode = SyncInputMode.SMART_UNIQUE,
    activeFieldCategory: FormFieldCategory? = null,
    activeFieldEffectiveUnique: Boolean = true,
    desktopMode: Boolean = false,
    webViewPool: MultiWebViewPool? = null,
    onEmitSync: (MultiSyncCommand) -> Unit = {},
    onToggleSyncInputMode: () -> Unit = {},
    onToggleActiveFieldUnique: () -> Unit = {},
    onFieldEvent: (fieldKey: String, selectorHint: String, category: FormFieldCategory, typedValue: String, isInputEvent: Boolean) -> Unit = { _, _, _, _, _ -> },
    onChoiceEvent: (fieldKey: String, selectorHint: String, selectedValue: String, selectedIndex: Int, isChecked: Boolean, isCheckboxOrRadio: Boolean) -> Unit = { _, _, _, _, _, _ -> },
    onFormSubmit: (selectorHint: String) -> Unit = {},
    onWebCopy: (String) -> Unit = {},
    onTriggerCopyAll: () -> Unit = {},
    onTriggerPasteAll: (pasteSameAsSource: Boolean) -> Unit = {},
    onTriggerGrabOtp: () -> Unit = {},
    onToggleDesktopMode: () -> Unit = {},
    onSavePassword: (String) -> Unit = {},
    onOpenTab: (String) -> Unit = {},
    onSwitchTab: (String) -> Unit = {},
    onCloseTab: (String) -> Unit = {},
    onSelectCountry: (IdentityCountry, applyToAll: Boolean) -> Unit = { _, _ -> },
    onTriggerSmartFill: () -> Unit = {},
    onShufflePersona: () -> Unit = {},
    onWebViewportMeasured: (widthPx: Int, heightPx: Int) -> Unit = { _, _ -> },
    onPageLoaded: (url: String, tabId: String, title: String?) -> Unit = { _, _, _ -> },
    onPageError: (String?) -> Unit = {},
    onDisableVpn: (() -> Unit)? = null,
    requireVpnGate: Boolean = false,
    vpnGateStatusText: String = "",
    isVpnBusy: Boolean = false,
    onRetryVpn: () -> Unit = {},
    onOpenVpnModal: () -> Unit = {},
    onAllowDirectIp: () -> Unit = {}
) {
    // Use shared pool in multi-VM or local pool in single-VM so tab switches never reload pages
    val localPool = remember(vm.id) { MultiWebViewPool() }
    val activePool = webViewPool ?: localPool
    if (webViewPool == null) {
        DisposableEffect(vm.id) {
            onDispose { localPool.destroyAll() }
        }
    }

    val safeTabs = remember(browserTabs, initialUrl) {
        browserTabs.ifEmpty { listOf(BrowserTabState(tabId = "tab_1", title = "MyDevice", url = initialUrl)) }
    }
    val currentTab = remember(safeTabs, activeTabId) {
        safeTabs.find { it.tabId == activeTabId } ?: safeTabs.first()
    }

    LaunchedEffect(safeTabs) {
        if (webViewPool == null) {
            localPool.retainOnlyTabs(vm.id, safeTabs.map { it.tabId }.toSet())
        }
    }

    var addressInput by remember(vm.id, currentTab.tabId, engine) { mutableStateOf(currentTab.url) }
    var currentUrl by remember(vm.id, currentTab.tabId, engine) { mutableStateOf(currentTab.url) }
    var loadProgress by remember(vm.id, currentTab.tabId, engine) { mutableIntStateOf(100) }
    var webViewRef by remember(vm.id, currentTab.tabId, engine) { mutableStateOf<WebView?>(null) }
    var pageErrorBanner by remember(vm.id, currentTab.tabId, engine) { mutableStateOf<String?>(null) }
    var vpnTunnelError by remember(vm.id, currentTab.tabId, engine) { mutableStateOf<String?>(null) }
    var dismissGoogleTip by remember(vm.id) { mutableStateOf(false) }
    var webViewRecreateNonce by remember(vm.id, currentTab.tabId, engine) { mutableIntStateOf(0) }
    var crashRecoveryCount by remember(vm.id, currentTab.tabId, engine) { mutableIntStateOf(0) }

    var showCountryDialog by remember { mutableStateOf(false) }
    var showCredentialsDialog by remember { mutableStateOf(false) }
    var showTabsStrip by remember { mutableStateOf(false) }
    var showBrowserTools by remember { mutableStateOf(false) }

    val liveExitGeoVersion by LiveExitGeoRegistry.version.collectAsStateWithLifecycle()
    val systemVpnState by SystemVpnStateHolder.state.collectAsStateWithLifecycle()

    val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
    val resolution = ResolutionPreset.fromKey(vm.resolutionKey)
    val geo = remember(
        vm.id,
        vm.personaCountry,
        vm.personaCity,
        vm.vpnEnabled,
        vm.vpnExitIp,
        vm.vpnExitCountry,
        liveExitGeoVersion,
        systemVpnState.phase,
        systemVpnState.exitIp,
        systemVpnState.countryCode,
        systemVpnState.timeZoneId
    ) {
        VirtualIdentityCatalog.resolveGeoTimezone(vm)
    }
    val currentCountry = geo.country
    val customUserAgent = remember(
        vm.androidVersionApi,
        vm.deviceModelCode,
        vm.buildNumber,
        engine,
        vm.browserSpoofEnabled,
        desktopMode
    ) {
        if (!vm.browserSpoofEnabled && !desktopMode) null else buildUserAgent(vm, androidVer, engine, desktopMode)
    }
    val customHeaders = remember(
        vm,
        androidVer,
        engine,
        desktopMode,
        liveExitGeoVersion,
        systemVpnState.phase,
        systemVpnState.exitIp,
        systemVpnState.timeZoneId
    ) {
        if (!vm.browserSpoofEnabled && !desktopMode) emptyMap()
        else buildBrowserClientHints(vm, androidVer, engine, desktopMode)
    }

    LaunchedEffect(
        vm,
        engine,
        desktopMode,
        liveExitGeoVersion,
        systemVpnState.phase,
        systemVpnState.exitIp,
        systemVpnState.timeZoneId,
        requireVpnGate,
        vpnGateStatusText
    ) {
        if (!vm.hasActiveVpnRoute && vpnTunnelError != null) {
            vpnTunnelError = null
        }
        activePool.syncAllTabsForVm(
            vm = vm,
            engine = engine,
            desktopMode = desktopMode,
            requireVpnGate = requireVpnGate,
            vpnGateStatusText = vpnGateStatusText
        )
    }

    // Isolate cookies/storage when switching VMs in single-VM mode
    LaunchedEffect(vm.id, isMultiInstance) {
        if (!isMultiInstance && BrowserSessionTracker.lastVmId != -1L && BrowserSessionTracker.lastVmId != vm.id) {
            wipeBrowserSession(webViewRef, vm.id, wipeGlobalCookies = true)
        }
        BrowserSessionTracker.lastVmId = vm.id
    }

    val bg = if (isDark) Color(0xFF0A101D) else Color(0xFFF4F7FB)
    val barBg = if (isDark) Color(0xFF11192B) else Color.White
    val textColor = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A)

    fun navigateTo(raw: String, emitSync: Boolean = true) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val resolved = when {
            trimmed.startsWith("https://") || trimmed.startsWith("http://") -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://duckduckgo.com/?q=${URLEncoder.encode(trimmed, "UTF-8")}"
        }
        addressInput = resolved
        currentUrl = resolved
        pageErrorBanner = null
        vpnTunnelError = null
        onPageError(null)
        val wv = activePool.getWebView(vm.id, currentTab.tabId)
        if (wv == null) {
            crashRecoveryCount = 0
            webViewRecreateNonce++
        } else {
            wv.settings.userAgentString = customUserAgent
            wv.loadUrl(resolved, customHeaders)
        }
        if (emitSync && isMultiInstance && syncAllEnabled) {
            onEmitSync(MultiSyncCommand.NavigateUrl(vm.id, resolved, tabId = currentTab.tabId))
        }
    }

    // Keep address bar in sync when Master Bar changes tab URL without causing redirect loops
    LaunchedEffect(currentTab.url, currentTab.tabId, vm.id) {
        if (currentTab.url.isNotBlank() && currentTab.url != currentUrl) {
            val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
            val existingWebUrl = wv?.url
            currentUrl = currentTab.url
            addressInput = currentTab.url
            if (existingWebUrl.isNullOrBlank() || existingWebUrl == "about:blank") {
                wv?.loadUrl(currentTab.url, customHeaders)
            }
        }
    }

    val latestTabState = rememberUpdatedState(currentTab)
    val latestSyncAll = rememberUpdatedState(syncAllEnabled)
    val latestSyncMode = rememberUpdatedState(syncInputMode)
    val latestClipboard = rememberUpdatedState(virtualClipboard)
    val latestHeaders = rememberUpdatedState(customHeaders)
    val latestVm = rememberUpdatedState(vm)

    val latestViewportCallback = rememberUpdatedState(onWebViewportMeasured)
    var lastViewportPx by remember { mutableStateOf(0 to 0) }

    // Persistent collector for Front Stage WebView sync commands
    LaunchedEffect(syncEvents, vm.id) {
        val flow = syncEvents ?: return@LaunchedEffect
        flow.collect { cmd ->
            val curTab = latestTabState.value
            val curSyncAll = latestSyncAll.value
            val curSyncMode = latestSyncMode.value
            val curClipboard = latestClipboard.value
            val curVm = latestVm.value
            if (cmd.targetVmId != null && cmd.targetVmId != curVm.id) return@collect
            val isDirectTarget = cmd.targetVmId == curVm.id
            val targetTab = when (cmd) {
                is MultiSyncCommand.NavigateUrl -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.BrowserBack -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.BrowserReload -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.BrowserWipe -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.BrowserScroll -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.BrowserTap -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.CopySelection -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.SmartPasteSync -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.SmartInputSync -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.SmartAutoFillForm -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.SmartChoiceSync -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.FormSubmitSync -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.ExtractOtpSync -> cmd.tabId ?: curTab.tabId
                is MultiSyncCommand.ToggleDesktopMode -> cmd.tabId ?: curTab.tabId
                else -> curTab.tabId
            }
            val wv = activePool.getWebView(curVm.id, targetTab) ?: webViewRef ?: return@collect

            if (cmd is MultiSyncCommand.SmartAutoFillForm) {
                if (isDirectTarget || cmd.includeFrontVm || cmd.sourceVmId != curVm.id) {
                    wv.evaluateJavascript(BrowserFormScripts.buildSmartAutoFillJs(curVm), null)
                }
                return@collect
            }
            if (cmd is MultiSyncCommand.CopySelection) {
                if (isDirectTarget || cmd.sourceVmId == curVm.id || curSyncAll) {
                    wv.evaluateJavascript("window.__dsCopyCurrentContext && window.__dsCopyCurrentContext();", null)
                }
                return@collect
            }
            if (cmd is MultiSyncCommand.ExtractOtpSync) {
                if (isDirectTarget || cmd.sourceVmId == curVm.id || curSyncAll) {
                    wv.evaluateJavascript("window.__dsExtractOtpAndCopy && window.__dsExtractOtpAndCopy();", null)
                }
                return@collect
            }
            if (cmd is MultiSyncCommand.SmartPasteSync) {
                if (isDirectTarget || cmd.sourceVmId == curVm.id || curSyncAll) {
                    val toPaste = if (cmd.pasteSameAsSource) {
                        cmd.fallbackClipboard
                    } else {
                        VirtualIdentityCatalog.resolveClipboardForPaste(curClipboard, cmd.fallbackClipboard)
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
                    activePool.syncVmIdentityIfChanged(curVm, targetTab, engine, cmd.desktopMode)
                }
                return@collect
            }

            if (!isDirectTarget && (!curSyncAll || cmd.sourceVmId == curVm.id)) return@collect
            when (cmd) {
                is MultiSyncCommand.NavigateUrl -> navigateTo(cmd.url, emitSync = false)
                is MultiSyncCommand.BrowserBack -> if (wv.canGoBack()) wv.goBack()
                is MultiSyncCommand.BrowserReload -> wv.reload()
                is MultiSyncCommand.BrowserWipe -> {
                    wipeBrowserSession(wv, curVm.id, wipeGlobalCookies = false)
                    wv.loadUrl(currentUrl, latestHeaders.value)
                }
                is MultiSyncCommand.BrowserScroll -> {
                    activePool.markScrollSuppressed(curVm.id, targetTab, System.currentTimeMillis() + 350L)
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
    ) {
        Surface(color = barBg, tonalElevation = 2.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                val isAnyVpnLive = vm.hasActiveVpnRoute || systemVpnState.isConnected
                val vpnDotColor = when {
                    isAnyVpnLive -> Color(0xFF34D399)
                    requireVpnGate -> Color(0xFF38BDF8)
                    else -> Color(0xFFFB7185)
                }

                // Single Sleek Android Chrome Omnibox Row (~48dp tall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
                            if (wv?.canGoBack() == true) wv.goBack()
                            if (isMultiInstance && syncAllEnabled) {
                                onEmitSync(MultiSyncCommand.BrowserBack(vm.id, tabId = currentTab.tabId))
                            }
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Browser Back",
                            tint = textColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Rounded Chrome Pill Address Bar
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isDark) Color(0xFF1A253A) else Color(0xFFE8EEF5),
                        border = BorderStroke(
                            1.dp,
                            if (isAnyVpnLive) Color(0xFF34D399).copy(alpha = 0.45f)
                            else engine.barColor.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(vpnDotColor)
                                    .clickable { onOpenVpnModal() }
                            )
                            Icon(
                                imageVector = if (currentUrl.startsWith("https://")) Icons.Default.Lock else Icons.Default.Search,
                                contentDescription = null,
                                tint = if (isAnyVpnLive) Color(0xFF34D399) else engine.barColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (addressInput.isBlank()) {
                                    Text(
                                        text = "Search or enter URL...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = textColor.copy(alpha = 0.5f),
                                        maxLines = 1
                                    )
                                }
                                BasicTextField(
                                    value = addressInput,
                                    onValueChange = { addressInput = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(color = textColor),
                                    cursorBrush = SolidColor(engine.barColor),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(onGo = { navigateTo(addressInput) }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("virtual_browser_address")
                                )
                            }
                        }
                    }

                    // Tab Count Square Badge (Chrome-style, toggles tab strip)
                    IconButton(
                        onClick = { showTabsStrip = !showTabsStrip },
                        modifier = Modifier.testTag("browser_tabs_toggle_btn")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (showTabsStrip) engine.barColor.copy(alpha = 0.22f) else Color.Transparent)
                                .padding(1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = Color.Transparent,
                                border = BorderStroke(1.6.dp, if (showTabsStrip) engine.barColor else textColor.copy(alpha = 0.85f)),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${safeTabs.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (showTabsStrip) engine.barColor else textColor
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            val existingWv = activePool.getWebView(vm.id, currentTab.tabId)
                            if (existingWv == null || crashRecoveryCount >= 2) {
                                crashRecoveryCount = 0
                                pageErrorBanner = null
                                onPageError(null)
                                webViewRecreateNonce++
                            } else {
                                existingWv.reload()
                            }
                            if (isMultiInstance && syncAllEnabled) {
                                onEmitSync(MultiSyncCommand.BrowserReload(vm.id, tabId = currentTab.tabId))
                            }
                        }
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Reload",
                            tint = textColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = { showBrowserTools = !showBrowserTools },
                        modifier = Modifier.testTag("browser_tools_toggle_btn")
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "Browser Tools",
                            tint = if (showBrowserTools) engine.barColor else textColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Collapsible Multi-Tab Strip (opens when tapping [N] badge)
                AnimatedVisibility(
                    visible = showTabsStrip,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        safeTabs.forEachIndexed { idx, tab ->
                            val isActive = tab.tabId == currentTab.tabId
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = if (isActive) engine.barColor.copy(alpha = 0.22f) else textColor.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, if (isActive) engine.barColor else Color.Transparent),
                                modifier = Modifier
                                    .clickable {
                                        onSwitchTab(tab.tabId)
                                        showTabsStrip = false
                                    }
                                    .testTag("browser_tab_${idx + 1}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${tab.title}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isActive) engine.barColor else textColor.copy(alpha = 0.8f),
                                        maxLines = 1
                                    )
                                    if (safeTabs.size > 1) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Close tab",
                                            tint = textColor.copy(alpha = 0.65f),
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clickable { onCloseTab(tab.tabId) }
                                        )
                                    }
                                }
                            }
                        }

                        if (safeTabs.size < 6) {
                            Surface(
                                onClick = {
                                    onOpenTab("https://10minutemail.com")
                                    showTabsStrip = false
                                },
                                shape = RoundedCornerShape(9.dp),
                                color = accent.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                                modifier = Modifier.testTag("browser_new_tab_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Open New Tab", tint = accent, modifier = Modifier.size(13.dp))
                                    Text("Tab", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = accent)
                                }
                            }
                        }
                    }
                }

                // Collapsible Browser Tools Strip (opens when tapping ⋮ button)
                AnimatedVisibility(
                    visible = showBrowserTools,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Default.VerifiedUser,
                                    contentDescription = null,
                                    tint = engine.barColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "${engine.title} · ${vm.manufacturer} ${vm.deviceModelCode} · ${androidVer.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = engine.barColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    onClick = {
                                        val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
                                        wipeBrowserSession(wv, vm.id, wipeGlobalCookies = !isMultiInstance)
                                        onShowMessage("VM #${vm.id} storage & cache wiped")
                                        wv?.loadUrl(currentUrl, customHeaders)
                                        if (isMultiInstance && syncAllEnabled) {
                                            onEmitSync(MultiSyncCommand.BrowserWipe(vm.id, tabId = currentTab.tabId))
                                        }
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    color = accent.copy(alpha = 0.14f),
                                    modifier = Modifier.testTag("virtual_browser_wipe")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Default.CleaningServices, contentDescription = "Wipe Session", tint = accent, modifier = Modifier.size(12.dp))
                                        Text("Wipe", style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Surface(
                                    onClick = { showCredentialsDialog = true },
                                    shape = RoundedCornerShape(6.dp),
                                    color = accent.copy(alpha = 0.14f),
                                    modifier = Modifier.testTag("browser_vault_btn")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Default.Key, contentDescription = "View Saved Identity & Password", tint = accent, modifier = Modifier.size(12.dp))
                                        Text("Vault", style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        // Copy / Paste / Smart Fill / Country / VPN / Quick Sites Strip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                    // Country Picker Chip (Selects country for unique names, phone & address)
                    Surface(
                        onClick = { showCountryDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF38BDF8).copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, Color(0xFF38BDF8)),
                        modifier = Modifier.testTag("browser_country_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Public, contentDescription = "Select Country", tint = Color(0xFF38BDF8), modifier = Modifier.size(13.dp))
                            Text(
                                text = "${geo.countryDisplayCode} · ${geo.gmtLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF38BDF8)
                            )
                        }
                    }

                    // Copy Context / Selection Chip
                    Surface(
                        onClick = {
                            if (isMultiInstance) {
                                onTriggerCopyAll()
                            } else {
                                val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
                                wv?.evaluateJavascript("window.__dsCopyCurrentContext && window.__dsCopyCurrentContext();", null)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF818CF8).copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, Color(0xFF818CF8)),
                        modifier = Modifier.testTag("browser_copy_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = Color(0xFFA5B4FC), modifier = Modifier.size(13.dp))
                            Text("Copy", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color(0xFFA5B4FC))
                        }
                    }

                    // Paste Per-Device Clipboard Chip
                    Surface(
                        onClick = { onTriggerPasteAll(false) },
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFA78BFA).copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, Color(0xFFA78BFA)),
                        modifier = Modifier.testTag("browser_paste_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = "Paste", tint = Color(0xFFC4B5FD), modifier = Modifier.size(13.dp))
                            val clipPreview = virtualClipboard.take(10).let { if (it.isNotEmpty()) " · $it.." else "" }
                            Text(
                                text = if (isMultiInstance && syncAllEnabled) "Paste Each$clipPreview" else "Paste$clipPreview",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFC4B5FD)
                            )
                        }
                    }

                    // Grab OTP Chip (extracts verification code from Temp Mail / page)
                    Surface(
                        onClick = {
                            if (isMultiInstance) {
                                onTriggerGrabOtp()
                            } else {
                                val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
                                wv?.evaluateJavascript("window.__dsExtractOtpAndCopy && window.__dsExtractOtpAndCopy();", null)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF06B6D4).copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, Color(0xFF22D3EE)),
                        modifier = Modifier.testTag("browser_grab_otp_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Pin, contentDescription = "Grab OTP", tint = Color(0xFF22D3EE), modifier = Modifier.size(13.dp))
                            Text("Grab OTP", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color(0xFF22D3EE))
                        }
                    }

                    // Per-VM or System Open-Source VPN / Unique Exit IP Pill
                    val systemVpn by SystemVpnStateHolder.state.collectAsStateWithLifecycle()
                    val isAnyVpnConnected = vm.hasActiveVpnRoute || systemVpn.isConnected
                    val activeExitCc = when {
                        vm.hasActiveVpnRoute -> VmProxyHealthService.normalizeCountryIso(vm.vpnExitCountry)
                        systemVpn.isConnected -> VmProxyHealthService.normalizeCountryIso(systemVpn.countryCode)
                        else -> ""
                    }
                    val hasCountryMismatch = isAnyVpnConnected &&
                        activeExitCc.length == 2 &&
                        activeExitCc != currentCountry.isoAlpha2 &&
                        !( !vm.hasActiveVpnRoute && systemVpn.warpActive )
                    val vpnColor = when {
                        hasCountryMismatch -> Color(0xFFFBBF24)
                        isAnyVpnConnected -> Color(0xFF34D399)
                        systemVpn.phase == SystemVpnPhase.CONNECTING -> Color(0xFF38BDF8)
                        else -> Color(0xFFFB7185)
                    }
                    val vpnText = when {
                        hasCountryMismatch -> {
                            val ipPart = if (vm.hasActiveVpnRoute) vm.vpnExitIp.ifBlank { vm.vpnHost } else systemVpn.exitIp
                            "VPN: $ipPart ($activeExitCc ≠ ${currentCountry.isoAlpha2})"
                        }
                        vm.hasActiveVpnRoute -> {
                            val ipPart = vm.vpnExitIp.ifBlank { "${vm.vpnHost}:${vm.vpnPort}" }
                            val ccPart = activeExitCc.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                            "VPN: $ipPart$ccPart"
                        }
                        systemVpn.isConnected -> {
                            val providerPart = systemVpn.provider.shortLabel
                            val ipPart = systemVpn.exitIp.ifBlank { activeExitCc }
                            "$providerPart: $ipPart (${activeExitCc.ifBlank { "Auto" }})"
                        }
                        systemVpn.phase == SystemVpnPhase.CONNECTING -> "VPN Connecting..."
                        else -> "NO VPN · Direct IP"
                    }
                    Surface(
                        onClick = { navigateTo("https://ipwho.is/") },
                        shape = RoundedCornerShape(10.dp),
                        color = vpnColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, vpnColor),
                        modifier = Modifier.testTag("browser_vpn_ip_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.VpnLock, contentDescription = "VM VPN IP", tint = vpnColor, modifier = Modifier.size(13.dp))
                            Text(
                                text = vpnText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = vpnColor,
                                maxLines = 1
                            )
                        }
                    }

                    // Desktop / Mobile View Mode Toggle
                    val modeColor = if (desktopMode) Color(0xFFF472B6) else Color(0xFF94A3B8)
                    Surface(
                        onClick = onToggleDesktopMode,
                        shape = RoundedCornerShape(10.dp),
                        color = modeColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, modeColor),
                        modifier = Modifier.testTag("browser_desktop_toggle_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (desktopMode) Icons.Default.Computer else Icons.Default.Smartphone,
                                contentDescription = if (desktopMode) "Desktop Site ON" else "Mobile Site ON",
                                tint = modeColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (desktopMode) "Desktop" else "Mobile",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = modeColor
                            )
                        }
                    }

                    // Quick Scroll Top & Bottom Buttons
                    Surface(
                        onClick = {
                            val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
                            wv?.evaluateJavascript("window.scrollTo({ top: 0, behavior: 'smooth' });", null)
                            if (isMultiInstance && syncAllEnabled) {
                                onEmitSync(MultiSyncCommand.BrowserScroll(vm.id, 0f, tabId = currentTab.tabId))
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = textColor.copy(alpha = 0.08f),
                        modifier = Modifier.testTag("browser_scroll_top_btn")
                    ) {
                        Icon(
                            Icons.Default.KeyboardArrowUp,
                            contentDescription = "Scroll to Top",
                            tint = textColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp).size(15.dp)
                        )
                    }
                    Surface(
                        onClick = {
                            val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
                            wv?.evaluateJavascript("window.scrollTo({ top: Math.max(0, document.documentElement.scrollHeight - window.innerHeight), behavior: 'smooth' });", null)
                            if (isMultiInstance && syncAllEnabled) {
                                onEmitSync(MultiSyncCommand.BrowserScroll(vm.id, 1f, tabId = currentTab.tabId))
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = textColor.copy(alpha = 0.08f),
                        modifier = Modifier.testTag("browser_scroll_bottom_btn")
                    ) {
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = "Scroll to Bottom",
                            tint = textColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp).size(15.dp)
                        )
                    }

                    // Smart Auto-Fill All Fields + Dropdowns + Checkboxes
                    Surface(
                        onClick = {
                            if (isMultiInstance) {
                                onTriggerSmartFill()
                            } else {
                                val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
                                wv?.evaluateJavascript(BrowserFormScripts.buildSmartAutoFillJs(vm), null)
                                onShowMessage("Auto-filled ${vm.personaFullName} (${vm.personaCountry})")
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF10B981).copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, Color(0xFF34D399)),
                        modifier = Modifier.testTag("smart_autofill_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = "Smart Fill Form", tint = Color(0xFF34D399), modifier = Modifier.size(14.dp))
                            Text(
                                text = if (isMultiInstance && syncAllEnabled) "Smart Fill All" else "Smart Fill",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF34D399)
                            )
                        }
                    }

                    // Save Password Quick Chip
                    val passToSave = lastCapturedPassword.ifBlank { vm.personaPassword }
                    Surface(
                        onClick = { onSavePassword(passToSave) },
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, Color(0xFFFBBF24)),
                        modifier = Modifier.testTag("browser_save_pass_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = "Save Password", tint = Color(0xFFFBBF24), modifier = Modifier.size(13.dp))
                            Text(
                                text = if (lastCapturedPassword.isNotBlank()) "Save Pass*" else "Save Pass",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFBBF24)
                            )
                        }
                    }

                    if (isMultiInstance && syncAllEnabled) {
                        val isSmart = syncInputMode == SyncInputMode.SMART_UNIQUE
                        val pillColor = if (isSmart) Color(0xFF22D3EE) else Color(0xFFFBBF24)
                        Surface(
                            onClick = onToggleSyncInputMode,
                            shape = RoundedCornerShape(10.dp),
                            color = pillColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, pillColor),
                            modifier = Modifier.testTag("browser_sync_mode_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = "Input Sync Mode", tint = pillColor, modifier = Modifier.size(13.dp))
                                Text(
                                    text = syncInputMode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = pillColor
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onShufflePersona,
                        shape = RoundedCornerShape(10.dp),
                        color = accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("browser_persona_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
                            Text(
                                text = "${vm.personaFirstName} ${vm.personaLastName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = textColor,
                                maxLines = 1
                            )
                            Icon(Icons.Default.Shuffle, contentDescription = "Shuffle Persona", tint = accent, modifier = Modifier.size(12.dp))
                        }
                    }

                    listOf(
                        "Whoer.net" to "https://whoer.net/",
                        "Check IP" to "https://ipwho.is/",
                        "Google Maps" to "https://www.google.com/maps/@${geo.latitude},${geo.longitude},13z?hl=${geo.jsLocaleTag}&gl=${currentCountry.isoAlpha2}",
                        "Time & TZ" to "https://time.is",
                        "10MinMail" to "https://10minutemail.com",
                        "TempMail" to "https://temp-mail.org",
                        "MyDevice.io" to "https://mydevice.io",
                        "DeviceInfo" to "https://www.deviceinfo.me",
                        "Search" to "https://duckduckgo.com"
                    ).forEach { (label, url) ->
                        AssistChip(
                            onClick = { navigateTo(url) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                }
                }

                // Live Sync Intent Banner (shows exact anti-duplicate status for the focused input field)
                if (isMultiInstance && syncAllEnabled && activeFieldCategory != null) {
                    val intentColor = if (activeFieldEffectiveUnique) Color(0xFF34D399) else Color(0xFFFBBF24)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = intentColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, intentColor.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth().testTag("live_sync_intent_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (activeFieldEffectiveUnique) {
                                    "${activeFieldCategory.label}: Sending UNIQUE value per device"
                                } else {
                                    "${activeFieldCategory.label}: Copying EXACT SAME to all"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = intentColor,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                onClick = onToggleActiveFieldUnique,
                                shape = RoundedCornerShape(8.dp),
                                color = intentColor.copy(alpha = 0.25f),
                                modifier = Modifier.testTag("toggle_field_unique_btn")
                            ) {
                                Text(
                                    text = if (activeFieldEffectiveUnique) "Make Same" else "Make Unique",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = intentColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = engine.barColor
            )
        }

        val isGoogleAccounts = currentUrl.contains("accounts.google.com", ignoreCase = true)
        val isGmsBlocked = pageErrorBanner == "GMS_DEVICE_CHECK_BLOCKED"
        val effectiveTunnelErr = vpnTunnelError ?: if (vm.hasActiveVpnRoute && pageErrorBanner == "HTTP 502") {
            "${vm.vpnProtocol} ${vm.vpnHost}:${vm.vpnPort} unreachable"
        } else null
        if (isGmsBlocked || effectiveTunnelErr != null || (pageErrorBanner != null) || (isGoogleAccounts && !desktopMode && !dismissGoogleTip)) {
            val bannerColor = if (isGmsBlocked || effectiveTunnelErr != null || pageErrorBanner != null) {
                Color(0xFFF59E0B)
            } else {
                Color(0xFF38BDF8)
            }
            Surface(
                color = bannerColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth().testTag("browser_helper_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = when {
                            effectiveTunnelErr != null -> "Proxy Offline ($effectiveTunnelErr)"
                            isGmsBlocked -> "Google Device Check needs Desktop Mode in WebView."
                            pageErrorBanner != null -> pageErrorBanner!!
                            else -> "Google Signup Tip: Switch to Desktop Mode if 'Continue' stalls."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (effectiveTunnelErr != null && vm.hasActiveVpnRoute && onDisableVpn != null) {
                        Surface(
                            onClick = {
                                vpnTunnelError = null
                                pageErrorBanner = null
                                onPageError(null)
                                onDisableVpn()
                                onShowMessage("Switched ${vm.name} to Direct Internet — reloading")
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = bannerColor.copy(alpha = 0.25f),
                            modifier = Modifier.testTag("browser_use_direct_btn")
                        ) {
                            Text(
                                text = "Direct Internet",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = bannerColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    } else if (isGmsBlocked || isGoogleAccounts) {
                        Surface(
                            onClick = {
                                pageErrorBanner = null
                                onPageError(null)
                                if (!desktopMode) {
                                    onToggleDesktopMode()
                                    onShowMessage("Switched to Desktop Mode — reloading page")
                                } else {
                                    val existingWv = activePool.getWebView(vm.id, currentTab.tabId)
                                    if (existingWv == null || crashRecoveryCount >= 2) {
                                        crashRecoveryCount = 0
                                        webViewRecreateNonce++
                                    } else {
                                        existingWv.reload()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = bannerColor.copy(alpha = 0.25f),
                            modifier = Modifier.testTag("browser_switch_desktop_btn")
                        ) {
                            Text(
                                text = if (!desktopMode) "Desktop Mode" else "Reload",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = bannerColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    } else {
                        Surface(
                            onClick = {
                                pageErrorBanner = null
                                vpnTunnelError = null
                                onPageError(null)
                                val existingWv = activePool.getWebView(vm.id, currentTab.tabId)
                                if (existingWv == null || crashRecoveryCount >= 2) {
                                    crashRecoveryCount = 0
                                    webViewRecreateNonce++
                                } else {
                                    existingWv.reload()
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = bannerColor.copy(alpha = 0.25f)
                        ) {
                            Text(
                                text = "Reload",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = bannerColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            pageErrorBanner = null
                            vpnTunnelError = null
                            if (isGoogleAccounts && !desktopMode) dismissGoogleTip = true
                        },
                        modifier = Modifier.size(22.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Dismiss tip",
                            tint = textColor.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { size ->
                    if (size.width > 0 && size.height > 0) {
                        if (kotlin.math.abs(size.width - lastViewportPx.first) > 4 ||
                            kotlin.math.abs(size.height - lastViewportPx.second) > 4
                        ) {
                            lastViewportPx = size.width to size.height
                            latestViewportCallback.value(size.width, size.height)
                        }
                    }
                }
        ) {
            key(vm.id, currentTab.tabId, engine, webViewRecreateNonce) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        val wv = activePool.acquire(
                            context = context,
                            vm = vm,
                            tabId = currentTab.tabId,
                            engine = engine,
                            desktopMode = desktopMode,
                            initialUrl = currentUrl.ifBlank { currentTab.url },
                            isSyncSource = isMultiInstance,
                            allowAudio = true,
                            syncAllEnabled = syncAllEnabled,
                            onEmitSync = onEmitSync,
                            onPageLoaded = { url, title ->
                                currentUrl = url
                                addressInput = url
                                pageErrorBanner = null
                                onPageLoaded(url, currentTab.tabId, title)
                            },
                            onPageError = { err ->
                                pageErrorBanner = err
                                onPageError(if (err == "GMS_DEVICE_CHECK_BLOCKED") null else err)
                            },
                            onProgressChanged = { loadProgress = it },
                            onFieldEvent = onFieldEvent,
                            onWebCopy = onWebCopy,
                            onChoiceEvent = onChoiceEvent,
                            onFormSubmit = onFormSubmit,
                            onRenderProcessCrashed = {
                                webViewRef = null
                                if (crashRecoveryCount < 2) {
                                    crashRecoveryCount++
                                    webViewRecreateNonce++
                                    onShowMessage("Browser renderer recovered")
                                } else {
                                    pageErrorBanner = "Renderer paused to save memory — tap Reload"
                                    onPageError(null)
                                }
                            },
                            onTunnelError = { err ->
                                vpnTunnelError = err
                            },
                            requireVpnGate = requireVpnGate,
                            vpnGateStatusText = vpnGateStatusText
                        )
                        wv.url?.takeIf { it.isNotBlank() }?.let { loaded ->
                            currentUrl = loaded
                            addressInput = loaded
                        }
                        webViewRef = wv
                        wv
                    }
                )
            }

            // Hard Real-IP Kill-Switch Gate Overlay (never leaks real IP while waiting for VPN)
            if (requireVpnGate && !vm.hasActiveVpnRoute && !systemVpnState.isConnected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xF0060B16))
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF0E1729),
                        border = BorderStroke(1.dp, Color(0xFF1E3A5F)),
                        modifier = Modifier
                            .widthIn(max = 360.dp)
                            .fillMaxWidth()
                            .testTag("vpn_gate_overlay")
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = "Real-IP Kill-Switch Active",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = "Real-IP Kill-Switch ON",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF38BDF8)
                            )
                            Text(
                                text = "Securing ${currentCountry.displayName} (${currentCountry.isoAlpha2}) VPN...",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            if (isVpnBusy) {
                                CircularProgressIndicator(
                                    color = Color(0xFF38BDF8),
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Text(
                                text = vpnGateStatusText.ifBlank {
                                    "Websites are paused so your real IP never leaks. This page will open automatically once VPN connects."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8),
                                textAlign = TextAlign.Center
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onRetryVpn,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF0284C7),
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("vpn_gate_retry_btn")
                                ) {
                                    Text("Retry VPN", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onOpenVpnModal,
                                    border = BorderStroke(1.dp, Color(0xFF34D399)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("vpn_gate_opensource_btn")
                                ) {
                                    Text("Free VPNs", color = Color(0xFF34D399), maxLines = 1)
                                }
                            }
                            TextButton(
                                onClick = onAllowDirectIp,
                                modifier = Modifier.testTag("vpn_gate_allow_direct_btn")
                            ) {
                                Text(
                                    text = "Allow Direct IP (Unprotected)",
                                    color = Color(0xFF94A3B8),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCountryDialog) {
        AlertDialog(
            onDismissRequest = { showCountryDialog = false },
            title = { Text("Select Identity Country") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "1-Click Auto-Sync: Picks Country Names, Phone, Address, IANA Timezone, Date/Time, Maps GPS & fetches matching Unique Country VPN IP automatically.",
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
                                    showCountryDialog = false
                                    onSelectCountry(country, isMultiInstance && syncAllEnabled)
                                },
                                label = { Text("${country.code} · ${country.displayName} (${country.defaultTimeZoneId})") }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCountryDialog = false }) { Text("Close") }
            }
        )
    }

    if (showCredentialsDialog) {
        AlertDialog(
            onDismissRequest = { showCredentialsDialog = false },
            title = { Text("${vm.name} Saved Vault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Country: ${vm.personaCountry} · ${geo.jsLocaleTag}", style = MaterialTheme.typography.labelMedium, color = accent)
                    Text("Timezone: ${geo.timeZoneId} (${geo.gmtLabel})", style = MaterialTheme.typography.bodySmall, color = Color(0xFF38BDF8))
                    Text("Maps GPS: ${geo.latitude}, ${geo.longitude} (${geo.city})", style = MaterialTheme.typography.bodySmall, color = Color(0xFF34D399))
                    Text("Name: ${vm.personaFullName}", style = MaterialTheme.typography.bodySmall)
                    Text("Email: ${vm.personaEmail}", style = MaterialTheme.typography.bodySmall)
                    Text("Phone: ${vm.personaPhone}", style = MaterialTheme.typography.bodySmall)
                    Text("Address: ${vm.personaAddress}, ${vm.personaCity}, ${vm.personaState} ${vm.personaPinCode}", style = MaterialTheme.typography.bodySmall)
                    Text("Saved Password: ${vm.personaPassword}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                    if (virtualClipboard.isNotBlank()) {
                        Text("Copied Clipboard: $virtualClipboard", style = MaterialTheme.typography.bodySmall, color = Color(0xFFA78BFA))
                    }
                    if (lastCapturedPassword.isNotBlank() && lastCapturedPassword != vm.personaPassword) {
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(onClick = { onSavePassword(lastCapturedPassword) }) {
                            Text("Save New Password ($lastCapturedPassword)")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCredentialsDialog = false }) { Text("Close") }
            }
        )
    }
}

private fun wipeBrowserSession(
    webView: WebView?,
    vmId: Long = -1L,
    wipeGlobalCookies: Boolean = true
) {
    runCatching {
        if (vmId > 0L) {
            webView?.evaluateJavascript("window.__dsWipeVmStorage && window.__dsWipeVmStorage();", null)
        }
        webView?.clearCache(true)
        webView?.clearHistory()
        if (wipeGlobalCookies) {
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                }
            }
            WebStorage.getInstance().deleteAllData()
        }
    }
}

fun buildUserAgent(
    vm: VirtualDeviceEntity,
    ver: VirtualAndroidVersion,
    engine: VirtualBrowserEngine,
    desktopMode: Boolean = false
): String {
    val chromeVer = VmProxyNetworkPool.effectiveChromeVersion(engine)
    if (desktopMode) {
        return when (engine) {
            VirtualBrowserEngine.FIREFOX ->
                "Mozilla/5.0 (X11; Linux x86_64; rv:${engine.majorVersion}) Gecko/20100101 Firefox/${engine.majorVersion}"
            VirtualBrowserEngine.BRAVE ->
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Safari/537.36 Brave/${engine.majorVersion}"
            else ->
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Safari/537.36"
        }
    }
    val model = vm.deviceModelCode.ifBlank { vm.deviceModel }
    return when (engine) {
        VirtualBrowserEngine.CHROME ->
            "Mozilla/5.0 (Linux; Android ${ver.versionNumber}; $model Build/${vm.buildNumber}) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Mobile Safari/537.36"
        VirtualBrowserEngine.SAMSUNG ->
            "Mozilla/5.0 (Linux; Android ${ver.versionNumber}; $model) AppleWebKit/537.36 (KHTML, like Gecko) SamsungBrowser/27.0 Chrome/$chromeVer Mobile Safari/537.36"
        VirtualBrowserEngine.FIREFOX ->
            "Mozilla/5.0 (Android ${ver.versionNumber}; Mobile; rv:${engine.majorVersion}) Gecko/${engine.majorVersion} Firefox/${engine.majorVersion}"
        VirtualBrowserEngine.BRAVE ->
            "Mozilla/5.0 (Linux; Android ${ver.versionNumber}; $model) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Mobile Safari/537.36 Brave/${engine.majorVersion}"
    }
}

internal fun buildFingerprintShimJs(
    vm: VirtualDeviceEntity,
    ver: VirtualAndroidVersion,
    res: ResolutionPreset,
    engine: VirtualBrowserEngine,
    ua: String,
    desktopMode: Boolean = false
): String {
    val dpr = if (desktopMode) 1.0f else (vm.dpiScale / 160f).coerceIn(1.25f, 4.0f)
    val cssWidth = if (desktopMode) 1366 else (res.widthPx / dpr).roundToInt().coerceAtLeast(320)
    val cssHeight = if (desktopMode) 768 else (res.heightPx / dpr).roundToInt().coerceAtLeast(560)
    val deviceMem = when {
        vm.ramGb >= 8 -> 8
        vm.ramGb >= 4 -> 4
        vm.ramGb >= 2 -> 2
        else -> 1
    }
    val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
    val jsTimezoneOffset = -geo.utcOffsetMinutes
    val safeUa = ua.replace("\"", "\\\"")
    val safeAppVer = safeUa.removePrefix("Mozilla/")
    val safeModel = vm.deviceModelCode.ifBlank { vm.deviceModel }.replace("\"", "\\\"")
    val (effGpuVendor, effGpuRenderer) = VmProxyNetworkPool.resolveEffectiveWebGl(vm, desktopMode)
    val safeGpuVendor = effGpuVendor.replace("\"", "\\\"")
    val safeGpuRenderer = effGpuRenderer.replace("\"", "\\\"")
    val safeTz = geo.timeZoneId.replace("\"", "\\\"")
    val safeLocale = geo.jsLocaleTag.replace("\"", "\\\"")
    val langArrayJson = geo.acceptLanguageHeader
        .split(',')
        .map { it.substringBefore(';').trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .ifEmpty { listOf(geo.jsLocaleTag, "en-US", "en") }
        .joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }
    val safeGmsVer = vm.gmsVersionName.replace("\"", "\\\"")
    val safeStoreVer = vm.playStoreVersion.replace("\"", "\\\"")
    val safeGsfId = vm.gsfId.replace("\"", "\\\"")
    val chromeFull = VmProxyNetworkPool.effectiveChromeVersion(engine)
    val chromeMajor = VmProxyNetworkPool.effectiveChromeMajor(engine)
    val major = if (engine == VirtualBrowserEngine.CHROME) chromeMajor else engine.majorVersion.substringBefore('.')
    val uaFullVer = if (engine == VirtualBrowserEngine.CHROME) chromeFull else engine.majorVersion
    val navPlatform = if (desktopMode) "Linux x86_64" else "Linux armv8l"
    val vmNoiseSeed = ((vm.id.coerceAtLeast(1L) * 37L) % 97L + 3L).toInt()
    val batteryLevelFrac = (vm.batteryLevel.coerceIn(5, 100) / 100.0)
    val isChargingBool = if (vm.isCharging) "true" else "false"
    val downlinkMbps = String.format(java.util.Locale.US, "%.1f", 18.0 + ((vm.id % 9) * 3.5))
    val rttMs = 35 + ((vm.id % 6) * 8)

    val workerPreamble = "(function(){try{var defW=function(o,p,g){try{Object.defineProperty(o,p,{get:g,configurable:true});}catch(e){}};if(self.navigator){defW(self.navigator,'language',function(){return \"$safeLocale\";});defW(self.navigator,'languages',function(){return [$langArrayJson];});defW(self.navigator,'userAgent',function(){return \"$safeUa\";});defW(self.navigator,'appVersion',function(){return \"$safeAppVer\";});defW(self.navigator,'platform',function(){return \"$navPlatform\";});defW(self.navigator,'hardwareConcurrency',function(){return ${vm.cpuCores};});defW(self.navigator,'deviceMemory',function(){return $deviceMem;});defW(self.navigator,'webdriver',function(){return false;});}if(self.Date&&self.Intl&&self.Intl.DateTimeFormat){var tz=\"$safeTz\",loc=\"$safeLocale\",defOff=${geo.utcOffsetMinutes};var OrigWDTF=self.Intl.DateTimeFormat;var calcW=function(d,t){try{var s=Math.floor(d.getTime()/1000)*1000;if(isNaN(s))return defOff;var dtf=new OrigWDTF('en-US',{timeZone:t,year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23'});var o={};dtf.formatToParts(s).forEach(function(x){o[x.type]=x.value;});var h=o.hour==='24'?0:Number(o.hour);return Math.round((self.Date.UTC(Number(o.year),Number(o.month)-1,Number(o.day),h,Number(o.minute),Number(o.second))-s)/60000);}catch(e){return defOff;}};self.Date.prototype.getTimezoneOffset=function(){return isNaN(this.getTime())?NaN:-calcW(this,tz);};var PW=function(l,op){var nl=(l!==undefined&&l!==null&&l!==''&&!(Array.isArray(l)&&l.length===0))?l:loc;var no=Object.assign({},op||{});if(!no.timeZone)no.timeZone=tz;try{return new OrigWDTF(nl,no);}catch(e){return new OrigWDTF('en-US',no);}};PW.prototype=OrigWDTF.prototype;if(OrigWDTF.supportedLocalesOf)PW.supportedLocalesOf=OrigWDTF.supportedLocalesOf.bind(OrigWDTF);self.Intl.DateTimeFormat=PW;}}catch(e){}})();"
    val escapedWorkerPreamble = VmProxyNetworkPool.quoteJsString(workerPreamble)

    val isFirefox = engine == VirtualBrowserEngine.FIREFOX
    val uaDataShim = if (isFirefox) {
        "def(w.navigator, 'userAgentData', () => undefined);"
    } else {
        """
            const uaDataObj = {
                brands: [
                    { brand: "Not A(Brand", version: "99" },
                    { brand: "${engine.uaBrandName}", version: "$major" },
                    { brand: "Chromium", version: "$chromeMajor" }
                ],
                mobile: ${!desktopMode},
                platform: "${if (desktopMode) "Linux" else "Android"}",
                getHighEntropyValues: function(hints) {
                    return Promise.resolve({
                        brands: this.brands,
                        mobile: ${!desktopMode},
                        platform: "${if (desktopMode) "Linux" else "Android"}",
                        platformVersion: "${if (desktopMode) "6.6.0" else ver.versionNumber}",
                        model: "${if (desktopMode) "" else safeModel}",
                        architecture: "${if (desktopMode) "x86" else "arm"}",
                        bitness: "64",
                        uaFullVersion: "$uaFullVer"
                    });
                },
                toJSON: function() { return { brands: this.brands, mobile: ${!desktopMode}, platform: "${if (desktopMode) "Linux" else "Android"}" }; }
            };
            def(w.navigator, 'userAgentData', () => uaDataObj);
        """.trimIndent()
    }

    return """
        (function() {
            try {
                const def = (obj, prop, getter) => {
                    try {
                        Object.defineProperty(obj, prop, { get: getter, configurable: true });
                    } catch(e) {}
                };
                const sharedGms = {
                    enabled: ${vm.gmsEnabled},
                    gmsVersionName: "$safeGmsVer",
                    gmsVersionCode: ${vm.gmsVersionCode},
                    playStoreVersion: "$safeStoreVer",
                    gsfId: "$safeGsfId"
                };
                const sharedGeo = {
                    tz: "$safeTz",
                    offsetMin: ${geo.utcOffsetMinutes},
                    jsOffsetMin: $jsTimezoneOffset,
                    locale: "$safeLocale",
                    languages: [$langArrayJson],
                    lat: ${geo.latitude},
                    lng: ${geo.longitude},
                    accuracy: 16.0
                };
                const sharedBattery = {
                    charging: $isChargingBool,
                    chargingTime: ${if (vm.isCharging) 1800 else "Infinity"},
                    dischargingTime: ${if (vm.isCharging) "Infinity" else 14400},
                    level: $batteryLevelFrac
                };

                const patchWindowRuntime = function(w) {
                    try {
                        if (!w || !w.navigator) return;
                        w.__dsVmStoragePrefix = "ds_vm_${vm.id}::";
                        w.__dsNoiseSeed = $vmNoiseSeed;
                        w.__dsGmsConfig = sharedGms;
                        w.__dsGeoConfig = sharedGeo;
                        w.__dsBatteryConfig = sharedBattery;
                        w.__dsGpuVendor = "$safeGpuVendor";
                        w.__dsGpuRenderer = "$safeGpuRenderer";

                        def(w.navigator, 'userAgent', () => "$safeUa");
                        def(w.navigator, 'appVersion', () => "${safeUa.removePrefix("Mozilla/")}");
                        def(w.navigator, 'platform', () => "${if (desktopMode) "Linux x86_64" else "Linux armv8l"}");
                        def(w.navigator, 'hardwareConcurrency', () => ${vm.cpuCores});
                        def(w.navigator, 'deviceMemory', () => $deviceMem);
                        def(w.navigator, 'maxTouchPoints', () => ${if (desktopMode) 0 else 5});
                        def(w.navigator, 'vendor', () => "${if (isFirefox) "" else "Google Inc."}");
                        def(w.navigator, 'language', () => sharedGeo.locale);
                        def(w.navigator, 'languages', () => sharedGeo.languages.slice());
                        def(w.navigator, 'webdriver', () => false);
                        def(w.navigator, 'doNotTrack', () => null);
                        $uaDataShim
                        def(w.navigator, 'connection', () => ({
                            effectiveType: '4g',
                            type: 'wifi',
                            downlink: $downlinkMbps,
                            rtt: $rttMs,
                            saveData: false
                        }));
                        if (typeof w.navigator.getBattery === 'function' || !('getBattery' in w.navigator)) {
                            w.navigator.getBattery = function() {
                                const b = w.__dsBatteryConfig || sharedBattery;
                                return Promise.resolve({
                                    charging: b.charging,
                                    chargingTime: b.chargingTime,
                                    dischargingTime: b.dischargingTime,
                                    level: b.level,
                                    onchargingchange: null,
                                    onlevelchange: null,
                                    addEventListener: function() {},
                                    removeEventListener: function() {}
                                });
                            };
                        }
                        def(w, 'devicePixelRatio', () => $dpr);
                        if (w.screen) {
                            def(w.screen, 'width', () => $cssWidth);
                            def(w.screen, 'height', () => $cssHeight);
                            def(w.screen, 'availWidth', () => $cssWidth);
                            def(w.screen, 'availHeight', () => $cssHeight);
                            def(w.screen, 'colorDepth', () => 24);
                            def(w.screen, 'pixelDepth', () => 24);
                        }

                        // Per-VM Partitioned localStorage / sessionStorage namespace
                        if (!w.__dsStoragePatched && w.Storage && w.Storage.prototype) {
                            w.__dsStoragePatched = true;
                            const SP = w.Storage.prototype;
                            const origGet = SP.getItem;
                            const origSet = SP.setItem;
                            const origRemove = SP.removeItem;
                            const origClear = SP.clear;
                            const origKey = SP.key;

                            const getPrefix = () => w.__dsVmStoragePrefix || "ds_vm_1::";
                            const pKey = (k) => {
                                const ks = String(k);
                                const pref = getPrefix();
                                return ks.startsWith(pref) ? ks : (pref + ks);
                            };

                            SP.getItem = function(k) {
                                const raw = origGet.call(this, pKey(k));
                                return raw !== null ? raw : origGet.call(this, k);
                            };
                            SP.setItem = function(k, v) {
                                return origSet.call(this, pKey(k), String(v));
                            };
                            SP.removeItem = function(k) {
                                origRemove.call(this, pKey(k));
                                origRemove.call(this, k);
                            };
                            SP.clear = function() {
                                try {
                                    const pref = getPrefix();
                                    const toDel = [];
                                    for (let i = 0; i < this.length; i++) {
                                        const name = origKey.call(this, i);
                                        if (name && name.startsWith(pref)) toDel.push(name);
                                    }
                                    toDel.forEach((n) => origRemove.call(this, n));
                                } catch(e) { origClear.call(this); }
                            };
                            w.__dsWipeVmStorage = () => {
                                try { w.localStorage.clear(); } catch(e) {}
                                try { w.sessionStorage.clear(); } catch(e) {}
                            };
                        }

                        // Deterministic Canvas + AudioContext Micro-Noise & WebRTC Guard
                        if (!w.__dsAntiDetectPatched) {
                            w.__dsAntiDetectPatched = true;

                            if (w.CanvasRenderingContext2D && w.CanvasRenderingContext2D.prototype.getImageData) {
                                const origGetImage = w.CanvasRenderingContext2D.prototype.getImageData;
                                w.CanvasRenderingContext2D.prototype.getImageData = function(sx, sy, sw, sh) {
                                    const img = origGetImage.apply(this, arguments);
                                    try {
                                        if (img && img.data && img.data.length >= 4) {
                                            const s = (w.__dsNoiseSeed || 7) % 3;
                                            img.data[0] = (img.data[0] ^ s) & 0xFF;
                                        }
                                    } catch(e) {}
                                    return img;
                                };
                            }
                            if (w.HTMLCanvasElement && w.HTMLCanvasElement.prototype.toDataURL) {
                                const origToDataUrl = w.HTMLCanvasElement.prototype.toDataURL;
                                w.HTMLCanvasElement.prototype.toDataURL = function() {
                                    try {
                                        const ctx = this.getContext && this.getContext('2d');
                                        if (ctx && this.width > 0 && this.width <= 512 && this.height > 0 && this.height <= 512) {
                                            const px = ctx.getImageData(0, 0, 1, 1);
                                            const shift = ((w.__dsNoiseSeed || 5) % 2) === 0 ? 1 : -1;
                                            px.data[3] = Math.max(0, Math.min(255, px.data[3] + shift));
                                            ctx.putImageData(px, 0, 0);
                                        }
                                    } catch(e) {}
                                    return origToDataUrl.apply(this, arguments);
                                };
                            }

                            if (w.AudioBuffer && w.AudioBuffer.prototype.getChannelData) {
                                const origChan = w.AudioBuffer.prototype.getChannelData;
                                w.AudioBuffer.prototype.getChannelData = function(channel) {
                                    const arr = origChan.apply(this, arguments);
                                    try {
                                        if (arr && arr.length > 0 && !arr.__dsJit) {
                                            arr[0] = arr[0] + (((w.__dsNoiseSeed || 5) % 10) * 1e-7);
                                            arr.__dsJit = true;
                                        }
                                    } catch(e) {}
                                    return arr;
                                };
                            }

                            const scrubSdp = (sdp) => {
                                if (!sdp) return sdp;
                                return String(sdp)
                                    .replace(/^a=candidate:.*(?:\r?\n|$)/gm, '')
                                    .replace(/^c=IN IP[46] .+$/gm, 'c=IN IP4 0.0.0.0');
                            };
                            const wrapDesc = (d) => {
                                if (!d || !d.sdp) return d;
                                const cleaned = scrubSdp(d.sdp);
                                try {
                                    if (typeof w.RTCSessionDescription === 'function') {
                                        return new w.RTCSessionDescription({ type: d.type, sdp: cleaned });
                                    }
                                } catch(e) {}
                                return { type: d.type, sdp: cleaned };
                            };
                            const patchRtcCtor = (origRTC) => {
                                if (!origRTC || origRTC.__dsWrapped) return origRTC;
                                if (origRTC.prototype) {
                                    if (origRTC.prototype.setConfiguration && !origRTC.prototype.setConfiguration.__dsWrapped) {
                                        const origSetCfg = origRTC.prototype.setConfiguration;
                                        const safeSetCfg = function(cfg) {
                                            const sc = Object.assign({}, cfg || {});
                                            sc.iceTransportPolicy = 'relay';
                                            sc.iceServers = [];
                                            return origSetCfg.call(this, sc);
                                        };
                                        safeSetCfg.__dsWrapped = true;
                                        origRTC.prototype.setConfiguration = safeSetCfg;
                                    }
                                    if (origRTC.prototype.createOffer && !origRTC.prototype.createOffer.__dsWrapped) {
                                        const origCo = origRTC.prototype.createOffer;
                                        const wrappedCo = function(a, b) {
                                            if (typeof a === 'function') {
                                                return origCo.call(this, function(desc) {
                                                    try { a(wrapDesc(desc)); } catch(e) { a(desc); }
                                                }, b);
                                            }
                                            return Promise.resolve(origCo.apply(this, arguments)).then(wrapDesc);
                                        };
                                        wrappedCo.__dsWrapped = true;
                                        origRTC.prototype.createOffer = wrappedCo;
                                    }
                                    if (origRTC.prototype.createAnswer && !origRTC.prototype.createAnswer.__dsWrapped) {
                                        const origCa = origRTC.prototype.createAnswer;
                                        const wrappedCa = function(a, b) {
                                            if (typeof a === 'function') {
                                                return origCa.call(this, function(desc) {
                                                    try { a(wrapDesc(desc)); } catch(e) { a(desc); }
                                                }, b);
                                            }
                                            return Promise.resolve(origCa.apply(this, arguments)).then(wrapDesc);
                                        };
                                        wrappedCa.__dsWrapped = true;
                                        origRTC.prototype.createAnswer = wrappedCa;
                                    }
                                    ['localDescription', 'currentLocalDescription', 'pendingLocalDescription'].forEach((prop) => {
                                        const pd = Object.getOwnPropertyDescriptor(origRTC.prototype, prop);
                                        if (pd && pd.get && !pd.get.__dsWrapped) {
                                            const wg = function() { return wrapDesc(pd.get.call(this)); };
                                            wg.__dsWrapped = true;
                                            try {
                                                Object.defineProperty(origRTC.prototype, prop, { get: wg, configurable: true });
                                            } catch(e) {}
                                        }
                                    });
                                }
                                const WrappedRTC = function(config, constraints) {
                                    const safeCfg = Object.assign({}, config || {});
                                    safeCfg.iceTransportPolicy = 'relay';
                                    safeCfg.iceServers = [];
                                    const pc = new origRTC(safeCfg, constraints);
                                    try {
                                        const origAdd = pc.addEventListener.bind(pc);
                                        pc.addEventListener = function(t, fn, opts) {
                                            if (t === 'icecandidate' && typeof fn === 'function') {
                                                return origAdd(t, function(ev) {
                                                    if (ev && ev.candidate) return;
                                                    return fn.call(this, ev);
                                                }, opts);
                                            }
                                            return origAdd(t, fn, opts);
                                        };
                                        Object.defineProperty(pc, 'onicecandidate', {
                                            set: function(fn) {
                                                origAdd('icecandidate', function(ev) {
                                                    if (ev && ev.candidate) return;
                                                    if (typeof fn === 'function') fn.call(pc, ev);
                                                });
                                            },
                                            configurable: true
                                        });
                                    } catch(e) {}
                                    return pc;
                                };
                                WrappedRTC.prototype = origRTC.prototype;
                                if (typeof origRTC.generateCertificate === 'function') {
                                    WrappedRTC.generateCertificate = origRTC.generateCertificate.bind(origRTC);
                                }
                                WrappedRTC.__dsWrapped = true;
                                return WrappedRTC;
                            };
                            if (w.RTCPeerConnection) w.RTCPeerConnection = patchRtcCtor(w.RTCPeerConnection);
                            if (w.webkitRTCPeerConnection) w.webkitRTCPeerConnection = patchRtcCtor(w.webkitRTCPeerConnection);
                            if (w.mozRTCPeerConnection) w.mozRTCPeerConnection = patchRtcCtor(w.mozRTCPeerConnection);
                        }

                        if (!w.__dsWorkerPatched && typeof w.Worker === 'function' && typeof w.Blob === 'function' && w.URL && typeof w.URL.createObjectURL === 'function') {
                            w.__dsWorkerPatched = true;
                            const OrigWorker = w.Worker;
                            const OrigBlob = w.Blob;
                            const origCreateObj = w.URL.createObjectURL.bind(w.URL);
                            w.Worker = function(scriptUrl, opts) {
                                try {
                                    let abs = String(scriptUrl || '');
                                    if (!abs.startsWith('blob:') && !abs.startsWith('data:')) {
                                        abs = new URL(abs, w.location.href).href;
                                    }
                                    const isMod = opts && opts.type === 'module';
                                    const code = $escapedWorkerPreamble + (isMod ? ('\nimport ' + JSON.stringify(abs) + ';') : ('\nimportScripts(' + JSON.stringify(abs) + ');'));
                                    const b = new OrigBlob([code], { type: 'application/javascript' });
                                    return new OrigWorker(origCreateObj(b), opts);
                                } catch(e) {
                                    return new OrigWorker(scriptUrl, opts);
                                }
                            };
                            w.Worker.prototype = OrigWorker.prototype;
                        }

                        if (!w.__dsGeoTzPatched && w.Date && w.Intl && w.Intl.DateTimeFormat) {
                            w.__dsGeoTzPatched = true;
                            const OrigDTF = w.Intl.DateTimeFormat;
                            const origToString = w.Date.prototype.toString;
                            const origToDateString = w.Date.prototype.toDateString;
                            const origToTimeString = w.Date.prototype.toTimeString;
                            const origToLocaleString = w.Date.prototype.toLocaleString;
                            const origToLocaleDateString = w.Date.prototype.toLocaleDateString;
                            const origToLocaleTimeString = w.Date.prototype.toLocaleTimeString;

                            const formatGmtTag = (offsetMin) => {
                                const sign = offsetMin >= 0 ? '+' : '-';
                                const abs = Math.abs(offsetMin);
                                const hh = String(Math.floor(abs / 60)).padStart(2, '0');
                                const mm = String(abs % 60).padStart(2, '0');
                                return 'GMT' + sign + hh + mm;
                            };

                            const calcOffsetMin = (dateObj, tz) => {
                                try {
                                    const secMs = Math.floor(dateObj.getTime() / 1000) * 1000;
                                    if (isNaN(secMs)) return sharedGeo.offsetMin;
                                    const dtf = new OrigDTF('en-US', {
                                        timeZone: tz,
                                        year: 'numeric', month: '2-digit', day: '2-digit',
                                        hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23'
                                    });
                                    const out = {};
                                    dtf.formatToParts(secMs).forEach(p => { out[p.type] = p.value; });
                                    const hh = out.hour === '24' ? 0 : Number(out.hour);
                                    const utcTs = w.Date.UTC(Number(out.year), Number(out.month) - 1, Number(out.day), hh, Number(out.minute), Number(out.second));
                                    return Math.round((utcTs - secMs) / 60000);
                                } catch(e) {
                                    return sharedGeo.offsetMin;
                                }
                            };

                            const tzLongName = (dateObj, tz) => {
                                try {
                                    const partsList = new OrigDTF('en-US', { timeZone: tz, timeZoneName: 'long' }).formatToParts(dateObj);
                                    for (let i = 0; i < partsList.length; i++) {
                                        if (partsList[i].type === 'timeZoneName' && partsList[i].value) {
                                            return partsList[i].value;
                                        }
                                    }
                                } catch(e) {}
                                return tz;
                            };

                            const extractParts = (dateObj, tz) => {
                                const dtf = new OrigDTF('en-US', {
                                    timeZone: tz,
                                    weekday: 'short', month: 'short', day: '2-digit', year: 'numeric',
                                    hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23'
                                });
                                const out = {};
                                dtf.formatToParts(dateObj).forEach(p => { out[p.type] = p.value; });
                                if (out.hour === '24') out.hour = '00';
                                return out;
                            };

                            w.Date.prototype.getTimezoneOffset = function() {
                                if (isNaN(this.getTime())) return NaN;
                                return -calcOffsetMin(this, w.__dsGeoConfig.tz);
                            };

                            const PatchedDTF = function(locales, options) {
                                const cfg = w.__dsGeoConfig || sharedGeo;
                                const nextLoc = (locales !== undefined && locales !== null && locales !== '' && !(Array.isArray(locales) && locales.length === 0)) ? locales : cfg.locale;
                                const nextOpts = Object.assign({}, options || {});
                                if (!nextOpts.timeZone) nextOpts.timeZone = cfg.tz;
                                try {
                                    return new OrigDTF(nextLoc, nextOpts);
                                } catch(e) {
                                    return new OrigDTF('en-US', nextOpts);
                                }
                            };
                            PatchedDTF.prototype = OrigDTF.prototype;
                            if (OrigDTF.supportedLocalesOf) {
                                PatchedDTF.supportedLocalesOf = OrigDTF.supportedLocalesOf.bind(OrigDTF);
                            }
                            try {
                                Object.defineProperty(w.Intl, 'DateTimeFormat', {
                                    value: PatchedDTF, configurable: true, writable: true
                                });
                            } catch(e) {
                                w.Intl.DateTimeFormat = PatchedDTF;
                            }

                            w.Date.prototype.toLocaleString = function(locales, options) {
                                try {
                                    const cfg = w.__dsGeoConfig || sharedGeo;
                                    const nextOpts = Object.assign({}, options || {});
                                    if (!nextOpts.timeZone) nextOpts.timeZone = cfg.tz;
                                    return origToLocaleString.call(this, locales !== undefined ? locales : cfg.locale, nextOpts);
                                } catch(e) { return origToLocaleString.apply(this, arguments); }
                            };
                            w.Date.prototype.toLocaleDateString = function(locales, options) {
                                try {
                                    const cfg = w.__dsGeoConfig || sharedGeo;
                                    const nextOpts = Object.assign({}, options || {});
                                    if (!nextOpts.timeZone) nextOpts.timeZone = cfg.tz;
                                    return origToLocaleDateString.call(this, locales !== undefined ? locales : cfg.locale, nextOpts);
                                } catch(e) { return origToLocaleDateString.apply(this, arguments); }
                            };
                            w.Date.prototype.toLocaleTimeString = function(locales, options) {
                                try {
                                    const cfg = w.__dsGeoConfig || sharedGeo;
                                    const nextOpts = Object.assign({}, options || {});
                                    if (!nextOpts.timeZone) nextOpts.timeZone = cfg.tz;
                                    return origToLocaleTimeString.call(this, locales !== undefined ? locales : cfg.locale, nextOpts);
                                } catch(e) { return origToLocaleTimeString.apply(this, arguments); }
                            };
                            w.Date.prototype.toDateString = function() {
                                try {
                                    if (isNaN(this.getTime())) return origToDateString.call(this);
                                    const p = extractParts(this, (w.__dsGeoConfig || sharedGeo).tz);
                                    return p.weekday + ' ' + p.month + ' ' + p.day + ' ' + p.year;
                                } catch(e) { return origToDateString.call(this); }
                            };
                            w.Date.prototype.toTimeString = function() {
                                try {
                                    if (isNaN(this.getTime())) return origToTimeString.call(this);
                                    const cfg = w.__dsGeoConfig || sharedGeo;
                                    const p = extractParts(this, cfg.tz);
                                    const om = calcOffsetMin(this, cfg.tz);
                                    return p.hour + ':' + p.minute + ':' + p.second + ' ' + formatGmtTag(om) + ' (' + tzLongName(this, cfg.tz) + ')';
                                } catch(e) { return origToTimeString.call(this); }
                            };
                            w.Date.prototype.toString = function() {
                                try {
                                    if (isNaN(this.getTime())) return origToString.call(this);
                                    const cfg = w.__dsGeoConfig || sharedGeo;
                                    const p = extractParts(this, cfg.tz);
                                    const om = calcOffsetMin(this, cfg.tz);
                                    return p.weekday + ' ' + p.month + ' ' + p.day + ' ' + p.year + ' ' +
                                        p.hour + ':' + p.minute + ':' + p.second + ' ' + formatGmtTag(om) + ' (' + tzLongName(this, cfg.tz) + ')';
                                } catch(e) { return origToString.call(this); }
                            };
                        }

                        if (!w.__dsGeoLocPatched) {
                            w.__dsGeoLocPatched = true;
                            const makePosition = () => {
                                const c = w.__dsGeoConfig || sharedGeo;
                                return {
                                    coords: {
                                        latitude: c.lat,
                                        longitude: c.lng,
                                        altitude: 28.0,
                                        accuracy: c.accuracy || 16.0,
                                        altitudeAccuracy: 8.0,
                                        heading: null,
                                        speed: null
                                    },
                                    timestamp: Date.now()
                                };
                            };
                            const geoProxy = {
                                getCurrentPosition: function(success) {
                                    if (typeof success === 'function') {
                                        setTimeout(() => { try { success(makePosition()); } catch(e) {} }, 50);
                                    }
                                },
                                watchPosition: function(success) {
                                    const watchId = Math.floor(Math.random() * 90000) + 1000;
                                    if (typeof success === 'function') {
                                        setTimeout(() => { try { success(makePosition()); } catch(e) {} }, 60);
                                    }
                                    return watchId;
                                },
                                clearWatch: function() {}
                            };
                            try {
                                Object.defineProperty(w.navigator, 'geolocation', {
                                    get: () => geoProxy,
                                    configurable: true
                                });
                            } catch(e) {}

                            if (w.navigator.permissions && w.navigator.permissions.query) {
                                const origQuery = w.navigator.permissions.query.bind(w.navigator.permissions);
                                w.navigator.permissions.query = function(desc) {
                                    if (desc && desc.name === 'geolocation') {
                                        return Promise.resolve({ state: 'granted', onchange: null });
                                    }
                                    return origQuery(desc);
                                };
                            }
                        }

                        const patchWebGl = (proto) => {
                            if (!proto) return;
                            if (!proto.__dsOrigGetParameter) {
                                proto.__dsOrigGetParameter = proto.getParameter;
                                proto.getParameter = function(p) {
                                    if (p === 37445) return w.__dsGpuVendor || "$safeGpuVendor";
                                    if (p === 37446) return w.__dsGpuRenderer || "$safeGpuRenderer";
                                    return proto.__dsOrigGetParameter.apply(this, arguments);
                                };
                            }
                            const guardElementDraw = (fnName) => {
                                const orig = proto[fnName];
                                if (typeof orig === 'function' && !orig.__dsGlGuard) {
                                    const wrapped = function() {
                                        try {
                                            if (typeof this.isContextLost === 'function' && this.isContextLost()) return;
                                            const boundEbo = proto.__dsOrigGetParameter.call(this, 0x8895);
                                            if (!boundEbo) return;
                                        } catch(e) {}
                                        return orig.apply(this, arguments);
                                    };
                                    wrapped.__dsGlGuard = true;
                                    proto[fnName] = wrapped;
                                }
                            };
                            guardElementDraw('drawElements');
                            guardElementDraw('drawElementsInstanced');
                            guardElementDraw('drawRangeElements');
                        };
                        if (w.WebGLRenderingContext) patchWebGl(w.WebGLRenderingContext.prototype);
                        if (w.WebGL2RenderingContext) patchWebGl(w.WebGL2RenderingContext.prototype);

                        if (!w.__dsIframeHooked && w.HTMLIFrameElement && w.HTMLIFrameElement.prototype) {
                            w.__dsIframeHooked = true;
                            const descCW = Object.getOwnPropertyDescriptor(w.HTMLIFrameElement.prototype, 'contentWindow');
                            if (descCW && descCW.get) {
                                Object.defineProperty(w.HTMLIFrameElement.prototype, 'contentWindow', {
                                    get: function() {
                                        const cw = descCW.get.call(this);
                                        try { if (cw) patchWindowRuntime(cw); } catch(e) {}
                                        return cw;
                                    },
                                    configurable: true
                                });
                            }
                            const descCD = Object.getOwnPropertyDescriptor(w.HTMLIFrameElement.prototype, 'contentDocument');
                            if (descCD && descCD.get) {
                                Object.defineProperty(w.HTMLIFrameElement.prototype, 'contentDocument', {
                                    get: function() {
                                        const cd = descCD.get.call(this);
                                        try { if (cd && cd.defaultView) patchWindowRuntime(cd.defaultView); } catch(e) {}
                                        return cd;
                                    },
                                    configurable: true
                                });
                            }
                            if (w.Node && w.Node.prototype) {
                                const origAppend = w.Node.prototype.appendChild;
                                w.Node.prototype.appendChild = function() {
                                    const r = origAppend.apply(this, arguments);
                                    try { if (r && r.tagName === 'IFRAME' && r.contentWindow) patchWindowRuntime(r.contentWindow); } catch(e) {}
                                    return r;
                                };
                                const origInsert = w.Node.prototype.insertBefore;
                                w.Node.prototype.insertBefore = function() {
                                    const r = origInsert.apply(this, arguments);
                                    try { if (r && r.tagName === 'IFRAME' && r.contentWindow) patchWindowRuntime(r.contentWindow); } catch(e) {}
                                    return r;
                                };
                            }
                        }
                    } catch(e) {}
                };

                patchWindowRuntime(window);
            } catch(e) {}
        })();
        ${buildVpnNetworkBridgeJs(vm.hasActiveVpnRoute)}
    """.trimIndent()
}

internal fun buildVpnNetworkBridgeJs(vpnActive: Boolean): String {
    val activeFlag = if (vpnActive) "true" else "false"
    return """
        (function() {
            try {
                window.__dsVpnActive = $activeFlag;
                window.__dsProxyCallbacks = window.__dsProxyCallbacks || {};
                window.__dsProxyReqSeq = window.__dsProxyReqSeq || 0;

                const decodeB64Bytes = function(b64) {
                    if (!b64) return new Uint8Array(0);
                    const bin = atob(b64);
                    const arr = new Uint8Array(bin.length);
                    for (let i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
                    return arr;
                };

                window.__dsResolveProxyHttp = function(reqId, payload) {
                    const cb = window.__dsProxyCallbacks[reqId];
                    if (!cb) return;
                    delete window.__dsProxyCallbacks[reqId];
                    try {
                        const data = typeof payload === 'string' ? JSON.parse(payload) : payload;
                        cb(data);
                    } catch(e) {
                        cb({ status: 502, statusText: 'Bridge Error', headers: {}, bodyBase64: '', error: String(e) });
                    }
                };

                if (window.__dsVpnActive && navigator.serviceWorker && navigator.serviceWorker.getRegistrations) {
                    try {
                        navigator.serviceWorker.getRegistrations().then(function(regs) {
                            regs.forEach(function(r) { try { r.unregister(); } catch(e) {} });
                        });
                    } catch(e) {}
                }
                if (!window.__dsSwGuardInstalled && navigator.serviceWorker && navigator.serviceWorker.register) {
                    window.__dsSwGuardInstalled = true;
                    const origReg = navigator.serviceWorker.register.bind(navigator.serviceWorker);
                    navigator.serviceWorker.register = function() {
                        if (window.__dsVpnActive) {
                            return Promise.reject(new Error('ServiceWorker isolated while per-VM VPN tunnel is active'));
                        }
                        return origReg.apply(this, arguments);
                    };
                }

                if (!navigator.__dsBeaconWrapped && typeof navigator.sendBeacon === 'function') {
                    navigator.__dsBeaconWrapped = true;
                    const origBeacon = navigator.sendBeacon.bind(navigator);
                    navigator.sendBeacon = function(url, data) {
                        if (window.__dsVpnActive) {
                            try {
                                const abs = new URL(String(url || ''), window.location.href).href;
                                if (window.DroidSpaceBridge && typeof window.DroidSpaceBridge.proxyHttpAsync === 'function' && (abs.startsWith('https://') || abs.startsWith('http://'))) {
                                    const reqId = 'dsb_' + (++window.__dsProxyReqSeq);
                                    window.DroidSpaceBridge.proxyHttpAsync(reqId, abs, 'POST', '{}', data !== undefined && data !== null ? String(data) : '');
                                    return true;
                                }
                            } catch(e) {}
                            return true;
                        }
                        return origBeacon.apply(this, arguments);
                    };
                }

                const bridgeAvailable = function() {
                    return !!(window.__dsVpnActive && window.DroidSpaceBridge && typeof window.DroidSpaceBridge.proxyHttpAsync === 'function');
                };

                const toAbsUrl = function(rawUrl) {
                    try { return new URL(String(rawUrl || ''), window.location.href).href; }
                    catch(e) { return String(rawUrl || ''); }
                };

                if (!window.__dsFetchProxyInstalled && typeof window.fetch === 'function') {
                    window.__dsFetchProxyInstalled = true;
                    const origFetch = window.fetch.bind(window);
                    window.fetch = function(input, init) {
                        try {
                            const reqUrl = toAbsUrl(typeof input === 'string' ? input : (input && input.url ? input.url : ''));
                            const method = String((init && init.method) || (typeof input !== 'string' && input && input.method) || 'GET').toUpperCase();
                            if (bridgeAvailable() && (reqUrl.startsWith('https://') || reqUrl.startsWith('http://')) && method !== 'GET' && method !== 'HEAD') {
                                return new Promise(function(resolve, reject) {
                                    const hdrs = {};
                                    const rawHdrs = (init && init.headers) || (typeof input !== 'string' && input && input.headers);
                                    if (rawHdrs) {
                                        if (typeof rawHdrs.forEach === 'function') {
                                            rawHdrs.forEach(function(v, k) { hdrs[k] = v; });
                                        } else if (typeof rawHdrs === 'object') {
                                            Object.keys(rawHdrs).forEach(function(k) { hdrs[k] = String(rawHdrs[k]); });
                                        }
                                    }
                                    const bodyVal = (init && init.body !== undefined && init.body !== null) ? String(init.body) : '';
                                    const reqId = 'dsf_' + (++window.__dsProxyReqSeq);
                                    window.__dsProxyCallbacks[reqId] = function(res) {
                                        if (!res || res.status === 0) {
                                            reject(new TypeError((res && res.error) || 'Proxy fetch failed'));
                                            return;
                                        }
                                        const bytes = decodeB64Bytes(res.bodyBase64 || '');
                                        const rHeaders = new Headers();
                                        if (res.headers && typeof res.headers === 'object') {
                                            Object.keys(res.headers).forEach(function(hk) {
                                                try { rHeaders.append(hk, String(res.headers[hk])); } catch(e) {}
                                            });
                                        }
                                        resolve(new Response(bytes, {
                                            status: res.status || 200,
                                            statusText: res.statusText || 'OK',
                                            headers: rHeaders
                                        }));
                                    };
                                    window.DroidSpaceBridge.proxyHttpAsync(reqId, reqUrl, method, JSON.stringify(hdrs), bodyVal);
                                });
                            }
                        } catch(e) {}
                        return origFetch.apply(this, arguments);
                    };
                }

                if (!window.__dsXhrProxyInstalled && window.XMLHttpRequest && XMLHttpRequest.prototype) {
                    window.__dsXhrProxyInstalled = true;
                    const XProto = XMLHttpRequest.prototype;
                    const origOpen = XProto.open;
                    const origSetHdr = XProto.setRequestHeader;
                    const origSend = XProto.send;

                    XProto.open = function(method, url, asyncFlag) {
                        this.__dsMethod = String(method || 'GET').toUpperCase();
                        this.__dsUrl = toAbsUrl(url);
                        this.__dsHeaders = {};
                        this.__dsAsync = asyncFlag !== false;
                        return origOpen.apply(this, arguments);
                    };
                    XProto.setRequestHeader = function(k, v) {
                        if (this.__dsHeaders) this.__dsHeaders[k] = String(v);
                        return origSetHdr.apply(this, arguments);
                    };
                    XProto.send = function(body) {
                        const self = this;
                        const method = self.__dsMethod || 'GET';
                        const url = self.__dsUrl || '';
                        if (bridgeAvailable() && self.__dsAsync && (url.startsWith('https://') || url.startsWith('http://')) && method !== 'GET' && method !== 'HEAD') {
                            const reqId = 'dsx_' + (++window.__dsProxyReqSeq);
                            window.__dsProxyCallbacks[reqId] = function(res) {
                                try {
                                    const bytes = decodeB64Bytes((res && res.bodyBase64) || '');
                                    const text = new TextDecoder('utf-8', { fatal: false }).decode(bytes);
                                    const hdrMap = (res && res.headers) || {};
                                    Object.defineProperty(self, 'readyState', { value: 4, configurable: true });
                                    Object.defineProperty(self, 'status', { value: (res && res.status) || 502, configurable: true });
                                    Object.defineProperty(self, 'statusText', { value: (res && res.statusText) || 'OK', configurable: true });
                                    Object.defineProperty(self, 'responseURL', { value: url, configurable: true });
                                    Object.defineProperty(self, 'responseText', { value: text, configurable: true });
                                    Object.defineProperty(self, 'response', {
                                        value: self.responseType === 'json' ? (function(){ try { return JSON.parse(text); } catch(e) { return null; } })() : text,
                                        configurable: true
                                    });
                                    self.getResponseHeader = function(name) {
                                        const key = String(name || '').toLowerCase();
                                        return hdrMap[key] !== undefined ? String(hdrMap[key]) : null;
                                    };
                                    self.getAllResponseHeaders = function() {
                                        return Object.keys(hdrMap).map(function(k) { return k + ': ' + hdrMap[k]; }).join('\r\n');
                                    };
                                    self.dispatchEvent(new Event('readystatechange'));
                                    self.dispatchEvent(new ProgressEvent('load'));
                                    self.dispatchEvent(new ProgressEvent('loadend'));
                                } catch(err) {
                                    try {
                                        self.dispatchEvent(new ProgressEvent('error'));
                                        self.dispatchEvent(new ProgressEvent('loadend'));
                                    } catch(e2) {}
                                }
                            };
                            window.DroidSpaceBridge.proxyHttpAsync(
                                reqId,
                                url,
                                method,
                                JSON.stringify(self.__dsHeaders || {}),
                                body !== undefined && body !== null ? String(body) : ''
                            );
                            return;
                        }
                        return origSend.apply(this, arguments);
                    };
                }
            } catch(e) {}
        })();
    """.trimIndent()
}
