package com.example.ui.virtualapps

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.db.VirtualDeviceEntity
import com.example.model.FormFieldCategory
import com.example.model.IdentityCountry
import com.example.model.MultiSyncCommand
import com.example.model.ResolutionPreset
import com.example.model.SyncInputMode
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualBrowserEngine
import com.example.model.VirtualIdentityCatalog
import com.example.viewmodel.BrowserTabState
import kotlinx.coroutines.flow.SharedFlow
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
    webViewPool: MultiWebViewPool? = null,
    onEmitSync: (MultiSyncCommand) -> Unit = {},
    onToggleSyncInputMode: () -> Unit = {},
    onToggleActiveFieldUnique: () -> Unit = {},
    onFieldEvent: (fieldKey: String, selectorHint: String, category: FormFieldCategory, typedValue: String, isInputEvent: Boolean) -> Unit = { _, _, _, _, _ -> },
    onWebCopy: (String) -> Unit = {},
    onTriggerCopyAll: () -> Unit = {},
    onTriggerPasteAll: (pasteSameAsSource: Boolean) -> Unit = {},
    onSavePassword: (String) -> Unit = {},
    onOpenTab: (String) -> Unit = {},
    onSwitchTab: (String) -> Unit = {},
    onCloseTab: (String) -> Unit = {},
    onSelectCountry: (IdentityCountry, applyToAll: Boolean) -> Unit = { _, _ -> },
    onTriggerSmartFill: () -> Unit = {},
    onShufflePersona: () -> Unit = {},
    onPageLoaded: (url: String, tabId: String, title: String?) -> Unit = { _, _, _ -> },
    onPageError: (String?) -> Unit = {}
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

    var showCountryDialog by remember { mutableStateOf(false) }
    var showCredentialsDialog by remember { mutableStateOf(false) }

    val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
    val resolution = ResolutionPreset.fromKey(vm.resolutionKey)
    val currentCountry = IdentityCountry.fromNameOrCode(vm.personaCountry)
    val customUserAgent = remember(
        vm.androidVersionApi,
        vm.deviceModelCode,
        vm.buildNumber,
        engine,
        vm.browserSpoofEnabled
    ) {
        if (!vm.browserSpoofEnabled) null else buildUserAgent(vm, androidVer, engine)
    }
    val spoofScript = remember(vm, androidVer, resolution, engine, customUserAgent) {
        if (!vm.browserSpoofEnabled || customUserAgent == null) ""
        else buildFingerprintShimJs(vm, androidVer, resolution, engine, customUserAgent)
    }
    val customHeaders = remember(vm, androidVer, engine) {
        if (!vm.browserSpoofEnabled) emptyMap()
        else buildBrowserClientHints(vm, androidVer, engine)
    }

    // Isolate cookies/storage when switching VMs in single-VM mode
    LaunchedEffect(vm.id, isMultiInstance) {
        if (!isMultiInstance && BrowserSessionTracker.lastVmId != -1L && BrowserSessionTracker.lastVmId != vm.id) {
            wipeBrowserSession(webViewRef)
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
        onPageError(null)
        val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
        wv?.settings?.userAgentString = customUserAgent
        wv?.loadUrl(resolved, customHeaders)
        if (emitSync && isMultiInstance && syncAllEnabled) {
            onEmitSync(MultiSyncCommand.NavigateUrl(vm.id, resolved, tabId = currentTab.tabId))
        }
    }

    // Keep synced when background tab URL changes via Master Bar broadcast
    LaunchedEffect(currentTab.url, currentTab.tabId, vm.id) {
        if (currentTab.url.isNotBlank() && currentTab.url != currentUrl) {
            val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
            val existingWebUrl = wv?.url
            currentUrl = currentTab.url
            addressInput = currentTab.url
            if (existingWebUrl != currentTab.url) {
                wv?.loadUrl(currentTab.url, customHeaders)
            }
        }
    }

    // Receive live sync commands for Front Stage WebView
    LaunchedEffect(syncEvents, vm.id, currentTab.tabId, syncAllEnabled, syncInputMode, virtualClipboard) {
        val flow = syncEvents ?: return@LaunchedEffect
        flow.collect { cmd ->
            val targetTab = when (cmd) {
                is MultiSyncCommand.NavigateUrl -> cmd.tabId ?: currentTab.tabId
                is MultiSyncCommand.BrowserBack -> cmd.tabId ?: currentTab.tabId
                is MultiSyncCommand.BrowserReload -> cmd.tabId ?: currentTab.tabId
                is MultiSyncCommand.BrowserWipe -> cmd.tabId ?: currentTab.tabId
                is MultiSyncCommand.BrowserScroll -> cmd.tabId ?: currentTab.tabId
                is MultiSyncCommand.BrowserTap -> cmd.tabId ?: currentTab.tabId
                is MultiSyncCommand.CopySelection -> cmd.tabId ?: currentTab.tabId
                is MultiSyncCommand.SmartPasteSync -> cmd.tabId ?: currentTab.tabId
                is MultiSyncCommand.SmartInputSync -> cmd.tabId ?: currentTab.tabId
                is MultiSyncCommand.SmartAutoFillForm -> cmd.tabId ?: currentTab.tabId
                else -> currentTab.tabId
            }
            val wv = activePool.getWebView(vm.id, targetTab) ?: webViewRef ?: return@collect

            if (cmd is MultiSyncCommand.SmartAutoFillForm) {
                if (cmd.includeFrontVm || cmd.sourceVmId != vm.id) {
                    wv.evaluateJavascript(BrowserFormScripts.buildSmartAutoFillJs(vm), null)
                }
                return@collect
            }
            if (cmd is MultiSyncCommand.CopySelection) {
                if (cmd.sourceVmId == vm.id || syncAllEnabled) {
                    wv.evaluateJavascript("window.__dsCopyCurrentContext && window.__dsCopyCurrentContext();", null)
                }
                return@collect
            }
            if (cmd is MultiSyncCommand.SmartPasteSync) {
                if (cmd.sourceVmId == vm.id || syncAllEnabled) {
                    val toPaste = if (cmd.pasteSameAsSource) {
                        cmd.fallbackClipboard
                    } else {
                        VirtualIdentityCatalog.resolveClipboardForPaste(virtualClipboard, cmd.fallbackClipboard)
                    }
                    wv.evaluateJavascript(
                        BrowserFormScripts.buildApplySyncedInputJs(cmd.selectorHint, cmd.category, toPaste, "#A78BFA"),
                        null
                    )
                }
                return@collect
            }

            if (!syncAllEnabled || cmd.sourceVmId == vm.id) return@collect
            when (cmd) {
                is MultiSyncCommand.NavigateUrl -> navigateTo(cmd.url, emitSync = false)
                is MultiSyncCommand.BrowserBack -> if (wv.canGoBack()) wv.goBack()
                is MultiSyncCommand.BrowserReload -> wv.reload()
                is MultiSyncCommand.BrowserWipe -> {
                    wipeBrowserSession(wv)
                    wv.loadUrl(currentUrl, customHeaders)
                }
                is MultiSyncCommand.BrowserScroll -> {
                    activePool.markScrollSuppressed(vm.id, targetTab, System.currentTimeMillis() + 350L)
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
                        targetVm = vm,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
    ) {
        Surface(color = barBg, tonalElevation = 2.dp) {
            Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                // Active Spoofed Identity + Credentials Vault Header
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
                    Surface(
                        onClick = { showCredentialsDialog = true },
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.14f),
                        modifier = Modifier.testTag("browser_vault_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Key, contentDescription = "View Saved Identity & Password", tint = accent, modifier = Modifier.size(11.dp))
                            Text("Vault", style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Multi-Tab Strip (+ New Tab, Switch Tabs, Close Tabs)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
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
                                .clickable { onSwitchTab(tab.tabId) }
                                .testTag("browser_tab_${idx + 1}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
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
                                            .size(13.dp)
                                            .clickable { onCloseTab(tab.tabId) }
                                    )
                                }
                            }
                        }
                    }

                    if (safeTabs.size < 6) {
                        Surface(
                            onClick = { onOpenTab("https://10minutemail.com") },
                            shape = RoundedCornerShape(9.dp),
                            color = accent.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("browser_new_tab_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Open New Tab", tint = accent, modifier = Modifier.size(13.dp))
                                Text("Tab", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = accent)
                            }
                        }
                    }
                }

                // URL Navigation Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
                            if (wv?.canGoBack() == true) wv.goBack()
                            if (isMultiInstance && syncAllEnabled) {
                                onEmitSync(MultiSyncCommand.BrowserBack(vm.id, tabId = currentTab.tabId))
                            }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Browser Back", tint = textColor)
                    }

                    OutlinedTextField(
                        value = addressInput,
                        onValueChange = { addressInput = it },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = if (currentUrl.startsWith("https://")) Icons.Default.Lock else Icons.Default.Search,
                                contentDescription = null,
                                tint = engine.barColor,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        textStyle = MaterialTheme.typography.labelMedium.copy(color = textColor),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { navigateTo(addressInput) }),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = engine.barColor,
                            unfocusedBorderColor = engine.barColor.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("virtual_browser_address")
                    )

                    IconButton(
                        onClick = {
                            val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
                            wipeBrowserSession(wv)
                            onShowMessage("Cookies & browser fingerprint cache wiped")
                            wv?.loadUrl(currentUrl, customHeaders)
                            if (isMultiInstance && syncAllEnabled) {
                                onEmitSync(MultiSyncCommand.BrowserWipe(vm.id, tabId = currentTab.tabId))
                            }
                        },
                        modifier = Modifier.size(34.dp).testTag("virtual_browser_wipe")
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = "New Private Identity", tint = accent)
                    }

                    IconButton(
                        onClick = {
                            val wv = activePool.getWebView(vm.id, currentTab.tabId) ?: webViewRef
                            wv?.reload()
                            if (isMultiInstance && syncAllEnabled) {
                                onEmitSync(MultiSyncCommand.BrowserReload(vm.id, tabId = currentTab.tabId))
                            }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reload", tint = textColor)
                    }
                }

                // Copy / Paste / Smart Fill / Country / Sync Mode Strip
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
                                text = currentCountry.code,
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

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            key(vm.id, currentTab.tabId, engine) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        val wv = activePool.acquire(
                            context = context,
                            vm = vm,
                            tabId = currentTab.tabId,
                            engine = engine,
                            initialUrl = currentTab.url,
                            isSyncSource = isMultiInstance,
                            syncAllEnabled = syncAllEnabled,
                            onEmitSync = onEmitSync,
                            onPageLoaded = { url, title ->
                                currentUrl = url
                                addressInput = url
                                onPageLoaded(url, currentTab.tabId, title)
                            },
                            onPageError = onPageError,
                            onProgressChanged = { loadProgress = it },
                            onFieldEvent = onFieldEvent,
                            onWebCopy = onWebCopy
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
        }
    }

    if (showCountryDialog) {
        AlertDialog(
            onDismissRequest = { showCountryDialog = false },
            title = { Text("Select Identity Country") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Generates 100+ country-specific names, addresses, postal codes & phones.",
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
                                label = { Text("${country.code} · ${country.displayName}") }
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
                    Text("Country: ${vm.personaCountry}", style = MaterialTheme.typography.labelMedium, color = accent)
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

private fun wipeBrowserSession(webView: WebView?) {
    runCatching {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        webView?.clearCache(true)
        webView?.clearHistory()
    }
}

fun buildUserAgent(
    vm: VirtualDeviceEntity,
    ver: VirtualAndroidVersion,
    engine: VirtualBrowserEngine
): String {
    val model = vm.deviceModelCode.ifBlank { vm.deviceModel }
    return when (engine) {
        VirtualBrowserEngine.CHROME ->
            "Mozilla/5.0 (Linux; Android ${ver.versionNumber}; $model Build/${vm.buildNumber}) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/${engine.majorVersion} Mobile Safari/537.36"
        VirtualBrowserEngine.SAMSUNG ->
            "Mozilla/5.0 (Linux; Android ${ver.versionNumber}; $model) AppleWebKit/537.36 (KHTML, like Gecko) SamsungBrowser/27.0 Chrome/125.0.6422.165 Mobile Safari/537.36"
        VirtualBrowserEngine.FIREFOX ->
            "Mozilla/5.0 (Android ${ver.versionNumber}; Mobile; rv:${engine.majorVersion}) Gecko/${engine.majorVersion} Firefox/${engine.majorVersion}"
        VirtualBrowserEngine.BRAVE ->
            "Mozilla/5.0 (Linux; Android ${ver.versionNumber}; $model) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36 Brave/${engine.majorVersion}"
    }
}

internal fun buildFingerprintShimJs(
    vm: VirtualDeviceEntity,
    ver: VirtualAndroidVersion,
    res: ResolutionPreset,
    engine: VirtualBrowserEngine,
    ua: String
): String {
    val dpr = (vm.dpiScale / 160f).coerceIn(1.25f, 4.0f)
    val cssWidth = (res.widthPx / dpr).roundToInt().coerceAtLeast(320)
    val cssHeight = (res.heightPx / dpr).roundToInt().coerceAtLeast(560)
    val deviceMem = when {
        vm.ramGb >= 8 -> 8
        vm.ramGb >= 4 -> 4
        vm.ramGb >= 2 -> 2
        else -> 1
    }
    val safeUa = ua.replace("\"", "\\\"")
    val safeModel = vm.deviceModelCode.ifBlank { vm.deviceModel }.replace("\"", "\\\"")
    val safeGpuVendor = vm.gpuVendor.replace("\"", "\\\"")
    val safeGpuRenderer = vm.gpuRenderer.replace("\"", "\\\"")
    val major = engine.majorVersion.substringBefore('.')

    return """
        (function() {
            try {
                const def = (obj, prop, getter) => {
                    try {
                        Object.defineProperty(obj, prop, { get: getter, configurable: true });
                    } catch(e) {}
                };
                def(navigator, 'userAgent', () => "$safeUa");
                def(navigator, 'appVersion', () => "${safeUa.removePrefix("Mozilla/")}");
                def(navigator, 'platform', () => "Linux armv81");
                def(navigator, 'hardwareConcurrency', () => ${vm.cpuCores});
                def(navigator, 'deviceMemory', () => $deviceMem);
                def(navigator, 'vendor', () => "${if (engine == VirtualBrowserEngine.FIREFOX) "" else "Google Inc."}");
                const uaDataObj = {
                    brands: [
                        { brand: "${engine.uaBrandName}", version: "$major" },
                        { brand: "Chromium", version: "131" }
                    ],
                    mobile: true,
                    platform: "Android",
                    getHighEntropyValues: function(hints) {
                        return Promise.resolve({
                            brands: this.brands,
                            mobile: true,
                            platform: "Android",
                            platformVersion: "${ver.versionNumber}",
                            model: "$safeModel",
                            architecture: "arm",
                            bitness: "64",
                            uaFullVersion: "${engine.majorVersion}"
                        });
                    },
                    toJSON: function() { return { brands: this.brands, mobile: true, platform: "Android" }; }
                };
                def(navigator, 'userAgentData', () => uaDataObj);
                def(window, 'devicePixelRatio', () => $dpr);
                def(screen, 'width', () => $cssWidth);
                def(screen, 'height', () => $cssHeight);
                def(screen, 'availWidth', () => $cssWidth);
                def(screen, 'availHeight', () => $cssHeight);
                const patchWebGl = (proto) => {
                    if (!proto || proto.__dsPatched) return;
                    const orig = proto.getParameter;
                    proto.getParameter = function(p) {
                        if (p === 37445) return "$safeGpuVendor";
                        if (p === 37446) return "$safeGpuRenderer";
                        return orig.apply(this, arguments);
                    };
                    proto.__dsPatched = true;
                };
                if (window.WebGLRenderingContext) patchWebGl(WebGLRenderingContext.prototype);
                if (window.WebGL2RenderingContext) patchWebGl(WebGL2RenderingContext.prototype);
            } catch(e) {}
        })();
    """.trimIndent()
}
