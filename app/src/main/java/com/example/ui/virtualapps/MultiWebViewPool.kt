package com.example.ui.virtualapps

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.db.VirtualDeviceEntity
import com.example.model.FormFieldCategory
import com.example.model.MultiSyncCommand
import com.example.model.ResolutionPreset
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualBrowserEngine
import kotlin.math.abs

class WebViewSlotCallbacks {
    var vm: VirtualDeviceEntity? = null
    var engine: VirtualBrowserEngine = VirtualBrowserEngine.CHROME
    var customUserAgent: String? = null
    var spoofScript: String = ""
    var customHeaders: Map<String, String> = emptyMap()
    var isSyncSource: Boolean = false
    var syncAllEnabled: Boolean = false
    var suppressScrollUntilMs: Long = 0L
    var onEmitSync: (MultiSyncCommand) -> Unit = {}
    var onPageLoaded: (String) -> Unit = {}
    var onPageError: (String?) -> Unit = {}
    var onProgressChanged: (Int) -> Unit = {}
    var onFieldEvent: (String, String, FormFieldCategory, String, Boolean) -> Unit = { _, _, _, _, _ -> }
}

class MultiWebViewPool {
    private data class Slot(
        val webView: WebView,
        var engine: VirtualBrowserEngine,
        val callbacks: WebViewSlotCallbacks,
        var lastVmSignature: String
    )

    private val slots = mutableMapOf<Long, Slot>()

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    fun acquire(
        context: Context,
        vm: VirtualDeviceEntity,
        engine: VirtualBrowserEngine,
        initialUrl: String,
        isSyncSource: Boolean,
        syncAllEnabled: Boolean,
        onEmitSync: (MultiSyncCommand) -> Unit,
        onPageLoaded: (String) -> Unit,
        onPageError: (String?) -> Unit,
        onProgressChanged: (Int) -> Unit,
        onFieldEvent: (String, String, FormFieldCategory, String, Boolean) -> Unit
    ): WebView {
        val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
        val resolution = ResolutionPreset.fromKey(vm.resolutionKey)
        val customUa = if (!vm.browserSpoofEnabled) null else buildUserAgent(vm, androidVer, engine)
        val spoofScript = if (!vm.browserSpoofEnabled || customUa == null) "" else {
            buildFingerprintShimJs(vm, androidVer, resolution, engine, customUa)
        }
        val headers = if (!vm.browserSpoofEnabled) emptyMap() else {
            buildBrowserClientHints(vm, androidVer, engine)
        }
        val signature = vmFingerprintSignature(vm, engine)

        val existing = slots[vm.id]
        if (existing != null && existing.engine == engine) {
            existing.callbacks.apply {
                this.vm = vm
                this.engine = engine
                this.customUserAgent = customUa
                this.spoofScript = spoofScript
                this.customHeaders = headers
                this.isSyncSource = isSyncSource
                this.syncAllEnabled = syncAllEnabled
                this.onEmitSync = onEmitSync
                this.onPageLoaded = onPageLoaded
                this.onPageError = onPageError
                this.onProgressChanged = onProgressChanged
                this.onFieldEvent = onFieldEvent
            }
            val wv = existing.webView
            (wv.parent as? ViewGroup)?.removeView(wv)
            if (existing.lastVmSignature != signature) {
                existing.lastVmSignature = signature
                wv.settings.userAgentString = customUa
                val urlToReload = wv.url ?: initialUrl
                if (urlToReload.startsWith("http")) {
                    wv.loadUrl(urlToReload, headers)
                }
            }
            return wv
        }

        // Destroy old slot if engine changed
        existing?.webView?.let { old ->
            (old.parent as? ViewGroup)?.removeView(old)
            old.destroy()
        }

        val cb = WebViewSlotCallbacks().apply {
            this.vm = vm
            this.engine = engine
            this.customUserAgent = customUa
            this.spoofScript = spoofScript
            this.customHeaders = headers
            this.isSyncSource = isSyncSource
            this.syncAllEnabled = syncAllEnabled
            this.onEmitSync = onEmitSync
            this.onPageLoaded = onPageLoaded
            this.onPageError = onPageError
            this.onProgressChanged = onProgressChanged
            this.onFieldEvent = onFieldEvent
        }

        val wv = createConfiguredWebView(context, cb, initialUrl)
        slots[vm.id] = Slot(wv, engine, cb, signature)
        return wv
    }

    fun getWebView(vmId: Long): WebView? = slots[vmId]?.webView

    fun markScrollSuppressed(vmId: Long, untilMs: Long) {
        slots[vmId]?.callbacks?.suppressScrollUntilMs = untilMs
    }

    fun retainOnly(activeVmIds: Set<Long>) {
        val toRemove = slots.keys.filterNot { it in activeVmIds }
        toRemove.forEach { id ->
            slots.remove(id)?.webView?.let { wv ->
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.destroy()
            }
        }
    }

    fun destroyAll() {
        slots.values.forEach { slot ->
            (slot.webView.parent as? ViewGroup)?.removeView(slot.webView)
            slot.webView.destroy()
        }
        slots.clear()
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
fun createConfiguredWebView(
    context: Context,
    cb: WebViewSlotCallbacks,
    initialUrl: String
): WebView {
    val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    var downX = 0f
    var downY = 0f
    var downTime = 0L
    var lastScrollEmitMs = 0L

    return WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.userAgentString = cb.customUserAgent

        addJavascriptInterface(
            DroidSpaceFormJsBridge { key, selector, category, typedValue, isInput ->
                cb.onFieldEvent(key, selector, category, typedValue, isInput)
            },
            "DroidSpaceBridge"
        )

        setOnTouchListener { v, event ->
            val currentVm = cb.vm
            if (cb.isSyncSource && cb.syncAllEnabled && currentVm != null && v.width > 0 && v.height > 0) {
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
                            cb.onEmitSync(MultiSyncCommand.BrowserTap(currentVm.id, nx, ny))
                        }
                    }
                }
            }
            false
        }

        setOnScrollChangeListener { v, _, scrollY, _, _ ->
            val now = System.currentTimeMillis()
            val currentVm = cb.vm
            if (cb.isSyncSource && cb.syncAllEnabled && currentVm != null &&
                now > cb.suppressScrollUntilMs &&
                now - lastScrollEmitMs > 120L &&
                v is WebView && v.height > 0
            ) {
                val maxScroll = ((v.contentHeight * v.scale) - v.height).coerceAtLeast(1f)
                val frac = (scrollY.toFloat() / maxScroll).coerceIn(0f, 1f)
                lastScrollEmitMs = now
                cb.onEmitSync(MultiSyncCommand.BrowserScroll(currentVm.id, frac))
            }
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val next = request?.url?.toString() ?: return false
                return !(next.startsWith("https://") || next.startsWith("http://"))
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (cb.spoofScript.isNotEmpty()) {
                    view?.evaluateJavascript(cb.spoofScript, null)
                }
                view?.evaluateJavascript(BrowserFormScripts.buildFormObserverJs(), null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (cb.spoofScript.isNotEmpty()) {
                    view?.evaluateJavascript(cb.spoofScript, null)
                }
                view?.evaluateJavascript(BrowserFormScripts.buildFormObserverJs(), null)
                if (!url.isNullOrBlank()) {
                    cb.onPageLoaded(url)
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    cb.onPageError("Web error: ${error?.description ?: "Failed to load"}")
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
                    cb.onPageError("HTTP ${errorResponse?.statusCode}")
                }
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                cb.onProgressChanged(newProgress)
                if (newProgress in 10..40 && cb.spoofScript.isNotEmpty()) {
                    view?.evaluateJavascript(cb.spoofScript, null)
                }
            }
        }

        loadUrl(initialUrl, cb.customHeaders)
    }
}

fun buildBrowserClientHints(
    vm: VirtualDeviceEntity,
    androidVer: VirtualAndroidVersion,
    engine: VirtualBrowserEngine
): Map<String, String> = mapOf(
    "Sec-CH-UA" to "\"${engine.uaBrandName}\";v=\"${engine.majorVersion.substringBefore('.')}\", \"Chromium\";v=\"131\"",
    "Sec-CH-UA-Mobile" to "?1",
    "Sec-CH-UA-Platform" to "\"Android\"",
    "Sec-CH-UA-Platform-Version" to "\"${androidVer.versionNumber}\"",
    "Sec-CH-UA-Model" to "\"${vm.deviceModelCode}\""
)

fun vmFingerprintSignature(vm: VirtualDeviceEntity, engine: VirtualBrowserEngine): String =
    "${vm.id}_${vm.androidVersionApi}_${vm.deviceModelCode}_${vm.manufacturer}_${vm.dpiScale}_${vm.ramGb}_${vm.cpuCores}_${vm.resolutionKey}_${vm.browserSpoofEnabled}_${engine.name}"
