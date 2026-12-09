package com.example.ui.virtualapps

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.db.VirtualDeviceEntity
import com.example.model.MultiSyncCommand
import com.example.model.ResolutionPreset
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualBrowserEngine
import kotlinx.coroutines.flow.SharedFlow
import java.net.URLEncoder
import kotlin.math.abs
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
    syncEvents: SharedFlow<MultiSyncCommand>? = null,
    syncAllEnabled: Boolean = false,
    onEmitSync: (MultiSyncCommand) -> Unit = {}
) {
    var addressInput by remember(engine) { mutableStateOf("https://mydevice.io") }
    var currentUrl by remember(engine) { mutableStateOf("https://mydevice.io") }
    var loadProgress by remember { mutableIntStateOf(100) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var suppressEchoUntilMs by remember { mutableStateOf(0L) }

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
        else mapOf(
            "Sec-CH-UA" to "\"${engine.uaBrandName}\";v=\"${engine.majorVersion.substringBefore('.')}\", \"Chromium\";v=\"131\"",
            "Sec-CH-UA-Mobile" to "?1",
            "Sec-CH-UA-Platform" to "\"Android\"",
            "Sec-CH-UA-Platform-Version" to "\"${androidVer.versionNumber}\"",
            "Sec-CH-UA-Model" to "\"${vm.deviceModelCode}\""
        )
    }

    // Isolate cookies/storage when switching VMs in single-VM mode
    LaunchedEffect(vm.id, isMultiInstance) {
        if (!isMultiInstance && BrowserSessionTracker.lastVmId != -1L && BrowserSessionTracker.lastVmId != vm.id) {
            wipeBrowserSession(webViewRef)
        }
        BrowserSessionTracker.lastVmId = vm.id
    }

    // Re-apply live UA and reload when VM hardware/brand/version changes
    val vmSignature = "${vm.id}_${vm.androidVersionApi}_${vm.deviceModelCode}_${vm.manufacturer}_${vm.dpiScale}_${vm.ramGb}_${vm.cpuCores}_${vm.resolutionKey}_${vm.browserSpoofEnabled}"
    LaunchedEffect(vmSignature, engine) {
        val wv = webViewRef ?: return@LaunchedEffect
        wv.settings.userAgentString = customUserAgent
        if (currentUrl.startsWith("http")) {
            wv.loadUrl(currentUrl, customHeaders)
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
        webViewRef?.settings?.userAgentString = customUserAgent
        webViewRef?.loadUrl(resolved, customHeaders)
        if (emitSync && isMultiInstance && syncAllEnabled) {
            onEmitSync(MultiSyncCommand.NavigateUrl(vm.id, resolved))
        }
    }

    // Receive live sync commands from sibling VMs or Master Sync Bar
    LaunchedEffect(syncEvents, vm.id, syncAllEnabled) {
        val flow = syncEvents ?: return@LaunchedEffect
        flow.collect { cmd ->
            if (!syncAllEnabled || cmd.sourceVmId == vm.id) return@collect
            when (cmd) {
                is MultiSyncCommand.NavigateUrl -> navigateTo(cmd.url, emitSync = false)
                is MultiSyncCommand.BrowserBack -> {
                    if (webViewRef?.canGoBack() == true) webViewRef?.goBack()
                }
                is MultiSyncCommand.BrowserReload -> webViewRef?.reload()
                is MultiSyncCommand.BrowserWipe -> {
                    wipeBrowserSession(webViewRef)
                    webViewRef?.loadUrl(currentUrl, customHeaders)
                }
                is MultiSyncCommand.BrowserScroll -> {
                    suppressEchoUntilMs = System.currentTimeMillis() + 350L
                    webViewRef?.evaluateJavascript(
                        "window.scrollTo({ top: Math.max(0, (document.documentElement.scrollHeight - window.innerHeight) * ${cmd.fractionY}), behavior: 'auto' });",
                        null
                    )
                }
                is MultiSyncCommand.BrowserTap -> {
                    suppressEchoUntilMs = System.currentTimeMillis() + 250L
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
                    webViewRef?.evaluateJavascript(js, null)
                }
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

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "MyDevice.io" to "https://mydevice.io",
                        "DeviceInfo" to "https://www.deviceinfo.me",
                        "WhatIsMyBrowser" to "https://www.whatismybrowser.com",
                        "Search" to "https://duckduckgo.com",
                        "BrowserLeaks" to "https://browserleaks.com/javascript"
                    ).forEach { (label, url) ->
                        AssistChip(
                            onClick = { navigateTo(url) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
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
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
                    var downX = 0f
                    var downY = 0f
                    var downTime = 0L
                    var lastScrollEmitMs = 0L

                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.userAgentString = customUserAgent
                        setOnTouchListener { v, event ->
                            if (isMultiInstance && syncAllEnabled && v.width > 0 && v.height > 0) {
                                when (event.actionMasked) {
                                    MotionEvent.ACTION_DOWN -> {
                                        downX = event.x
                                        downY = event.y
                                        downTime = System.currentTimeMillis()
                                    }
                                    MotionEvent.ACTION_UP -> {
                                        val dt = System.currentTimeMillis() - downTime
                                        if (dt in 10..280 &&
                                            abs(event.x - downX) < touchSlop &&
                                            abs(event.y - downY) < touchSlop
                                        ) {
                                            val nx = (event.x / v.width.toFloat()).coerceIn(0f, 1f)
                                            val ny = (event.y / v.height.toFloat()).coerceIn(0f, 1f)
                                            onEmitSync(MultiSyncCommand.BrowserTap(vm.id, nx, ny))
                                        }
                                    }
                                }
                            }
                            false
                        }
                        setOnScrollChangeListener { v, _, scrollY, _, _ ->
                            val now = System.currentTimeMillis()
                            if (isMultiInstance && syncAllEnabled &&
                                now > suppressEchoUntilMs &&
                                now - lastScrollEmitMs > 120L &&
                                v is WebView && v.height > 0
                            ) {
                                val maxScroll = ((v.contentHeight * v.scale) - v.height).coerceAtLeast(1f)
                                val frac = (scrollY.toFloat() / maxScroll).coerceIn(0f, 1f)
                                lastScrollEmitMs = now
                                onEmitSync(MultiSyncCommand.BrowserScroll(vm.id, frac))
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val next = request?.url?.toString() ?: return false
                                return !(next.startsWith("https://") || next.startsWith("http://"))
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                if (spoofScript.isNotEmpty()) {
                                    view?.evaluateJavascript(spoofScript, null)
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (spoofScript.isNotEmpty()) {
                                    view?.evaluateJavascript(spoofScript, null)
                                }
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                    addressInput = url
                                }
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                                if (newProgress in 10..40 && spoofScript.isNotEmpty()) {
                                    view?.evaluateJavascript(spoofScript, null)
                                }
                            }
                        }
                        loadUrl(currentUrl, customHeaders)
                        webViewRef = this
                    }
                }
            )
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

private fun buildFingerprintShimJs(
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
