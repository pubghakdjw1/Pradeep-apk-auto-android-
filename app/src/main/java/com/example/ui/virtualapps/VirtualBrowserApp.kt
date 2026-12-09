package com.example.ui.virtualapps

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.model.MultiSyncCommand
import com.example.model.ResolutionPreset
import com.example.model.SyncInputMode
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualBrowserEngine
import com.example.model.VirtualIdentityCatalog
import kotlinx.coroutines.flow.SharedFlow
import java.net.URLEncoder
import kotlin.math.roundToInt

private object BrowserSessionTracker {
    var lastVmId: Long = -1L
}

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
    onTriggerSmartFill: () -> Unit = {},
    onShufflePersona: () -> Unit = {},
    onPageLoaded: (String) -> Unit = {},
    onPageError: (String?) -> Unit = {}
) {
    var addressInput by remember(vm.id, engine) { mutableStateOf(initialUrl) }
    var currentUrl by remember(vm.id, engine) { mutableStateOf(initialUrl) }
    var loadProgress by remember(vm.id, engine) { mutableIntStateOf(100) }
    var webViewRef by remember(vm.id, engine) { mutableStateOf<WebView?>(null) }

    val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
    val resolution = ResolutionPreset.fromKey(vm.resolutionKey)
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

    // Only reload standalone WebView if fingerprint signature actually changed after initial mount
    val vmSignature = vmFingerprintSignature(vm, engine)
    var lastLoadedSig by remember(vm.id, engine) { mutableStateOf(vmSignature) }
    LaunchedEffect(vmSignature, engine) {
        if (lastLoadedSig != vmSignature) {
            lastLoadedSig = vmSignature
            val wv = webViewRef ?: return@LaunchedEffect
            wv.settings.userAgentString = customUserAgent
            if (currentUrl.startsWith("http")) {
                wv.loadUrl(currentUrl, customHeaders)
            }
        }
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
        webViewRef?.settings?.userAgentString = customUserAgent
        webViewRef?.loadUrl(resolved, customHeaders)
        if (emitSync && isMultiInstance && syncAllEnabled) {
            onEmitSync(MultiSyncCommand.NavigateUrl(vm.id, resolved))
        }
    }

    // Keep synced when background initialUrl changes via Master Bar broadcast
    LaunchedEffect(initialUrl, vm.id) {
        if (initialUrl.isNotBlank() && initialUrl != currentUrl) {
            val existingWebUrl = webViewRef?.url
            currentUrl = initialUrl
            addressInput = initialUrl
            if (existingWebUrl != initialUrl) {
                webViewRef?.loadUrl(initialUrl, customHeaders)
            }
        }
    }

    // Receive live sync commands for Front Stage WebView
    LaunchedEffect(syncEvents, vm.id, syncAllEnabled, syncInputMode) {
        val flow = syncEvents ?: return@LaunchedEffect
        flow.collect { cmd ->
            val wv = webViewRef ?: return@collect
            if (cmd is MultiSyncCommand.SmartAutoFillForm) {
                if (cmd.includeFrontVm || cmd.sourceVmId != vm.id) {
                    wv.evaluateJavascript(BrowserFormScripts.buildSmartAutoFillJs(vm), null)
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
                    webViewPool?.markScrollSuppressed(vm.id, System.currentTimeMillis() + 350L)
                    wv.evaluateJavascript(
                        "window.scrollTo({ top: Math.max(0, (document.documentElement.scrollHeight - window.innerHeight) * ${cmd.fractionY}), behavior: 'auto' });",
                        null
                    )
                }
                is MultiSyncCommand.BrowserTap -> {
                    val js = """
                        (function() {
                            var x = ${cmd.normX} * window.innerWidth;
                            var y = ${cmd.normY} * window.innerHeight;
                            var el = document.elementFromPoint(x, y);
                            if (el) {
                                if (el.focus) el.focus();
                                if (el.click) el.click();
                            }
                        })();
                    """.trimIndent()
                    wv.evaluateJavascript(js, null)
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
            Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Active Spoofed Identity Banner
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
                    Text(
                        text = "${vm.ramGb}G/${vm.cpuCores}C/${vm.dpiScale}dpi",
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.7f)
                    )
                }

                // URL Navigation Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (webViewRef?.canGoBack() == true) webViewRef?.goBack()
                            if (isMultiInstance && syncAllEnabled) {
                                onEmitSync(MultiSyncCommand.BrowserBack(vm.id))
                            }
                        },
                        modifier = Modifier.size(36.dp)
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
                            wipeBrowserSession(webViewRef)
                            onShowMessage("Cookies & browser fingerprint cache wiped")
                            webViewRef?.loadUrl(currentUrl, customHeaders)
                            if (isMultiInstance && syncAllEnabled) {
                                onEmitSync(MultiSyncCommand.BrowserWipe(vm.id))
                            }
                        },
                        modifier = Modifier.size(36.dp).testTag("virtual_browser_wipe")
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = "New Private Identity", tint = accent)
                    }

                    IconButton(
                        onClick = {
                            webViewRef?.reload()
                            if (isMultiInstance && syncAllEnabled) {
                                onEmitSync(MultiSyncCommand.BrowserReload(vm.id))
                            }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reload", tint = textColor)
                    }
                }

                // Smart Auto-Fill, Persona Preview & Unique Sync Mode Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = {
                            if (isMultiInstance) {
                                onTriggerSmartFill()
                            } else {
                                webViewRef?.evaluateJavascript(BrowserFormScripts.buildSmartAutoFillJs(vm), null)
                                onShowMessage("Auto-filled ${vm.personaFullName} (${vm.personaEmail})")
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
                                text = "${vm.personaFirstName} · ${vm.personaEmail.substringBefore('@')}",
                                style = MaterialTheme.typography.labelSmall,
                                color = textColor,
                                maxLines = 1
                            )
                            Icon(Icons.Default.Shuffle, contentDescription = "Shuffle Persona", tint = accent, modifier = Modifier.size(12.dp))
                        }
                    }

                    listOf(
                        "MyDevice.io" to "https://mydevice.io",
                        "DeviceInfo" to "https://www.deviceinfo.me",
                        "Search" to "https://duckduckgo.com",
                        "BrowserLeaks" to "https://browserleaks.com/javascript"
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
            key(vm.id, engine) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        val wv = if (webViewPool != null) {
                            webViewPool.acquire(
                                context = context,
                                vm = vm,
                                engine = engine,
                                initialUrl = currentUrl,
                                isSyncSource = isMultiInstance,
                                syncAllEnabled = syncAllEnabled,
                                onEmitSync = onEmitSync,
                                onPageLoaded = { url ->
                                    currentUrl = url
                                    addressInput = url
                                    onPageLoaded(url)
                                },
                                onPageError = onPageError,
                                onProgressChanged = { loadProgress = it },
                                onFieldEvent = onFieldEvent
                            )
                        } else {
                            val cb = WebViewSlotCallbacks().apply {
                                this.vm = vm
                                this.engine = engine
                                this.customUserAgent = customUserAgent
                                this.spoofScript = spoofScript
                                this.customHeaders = customHeaders
                                this.isSyncSource = isMultiInstance
                                this.syncAllEnabled = syncAllEnabled
                                this.onEmitSync = onEmitSync
                                this.onPageLoaded = { url ->
                                    currentUrl = url
                                    addressInput = url
                                    onPageLoaded(url)
                                }
                                this.onPageError = onPageError
                                this.onProgressChanged = { loadProgress = it }
                                this.onFieldEvent = onFieldEvent
                            }
                            createConfiguredWebView(context, cb, currentUrl)
                        }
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
