package com.example.ui.virtualapps

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.db.VirtualDeviceEntity
import com.example.model.FormFieldCategory
import com.example.model.MultiSyncCommand
import com.example.model.ResolutionPreset
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualBrowserEngine
import com.example.model.VirtualIdentityCatalog
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.math.abs

class WebViewSlotCallbacks {
    var vm: VirtualDeviceEntity? = null
    var tabId: String = "tab_1"
    var engine: VirtualBrowserEngine = VirtualBrowserEngine.CHROME
    var desktopMode: Boolean = false
    var allowAudio: Boolean = true
    var customUserAgent: String? = null
    var spoofScript: String = ""
    var customHeaders: Map<String, String> = emptyMap()
    var isSyncSource: Boolean = false
    var syncAllEnabled: Boolean = false
    var suppressScrollUntilMs: Long = 0L
    var lastSpoofedUrl: String? = null
    var lastAudioGuardUrl: String? = null
    var onEmitSync: (MultiSyncCommand) -> Unit = {}
    var onPageLoaded: (String, String?) -> Unit = { _, _ -> }
    var onPageError: (String?) -> Unit = {}
    var onProgressChanged: (Int) -> Unit = {}
    var onFieldEvent: (String, String, FormFieldCategory, String, Boolean) -> Unit = { _, _, _, _, _ -> }
    var onWebCopy: (String) -> Unit = {}
    var onChoiceEvent: (String, String, String, Int, Boolean, Boolean) -> Unit = { _, _, _, _, _, _ -> }
    var onFormSubmit: (String) -> Unit = {}
}

class MultiWebViewPool {
    private data class SlotKey(val vmId: Long, val tabId: String)

    private data class Slot(
        val webView: WebView,
        var engine: VirtualBrowserEngine,
        val callbacks: WebViewSlotCallbacks,
        var lastVmSignature: String
    )

    private val slots = mutableMapOf<SlotKey, Slot>()
    private val lastPowerStates = mutableMapOf<SlotKey, Triple<String, Boolean, Boolean>>()

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    fun acquire(
        context: Context,
        vm: VirtualDeviceEntity,
        tabId: String = "tab_1",
        engine: VirtualBrowserEngine,
        desktopMode: Boolean = false,
        initialUrl: String,
        isSyncSource: Boolean,
        allowAudio: Boolean = true,
        syncAllEnabled: Boolean,
        onEmitSync: (MultiSyncCommand) -> Unit,
        onPageLoaded: (String, String?) -> Unit,
        onPageError: (String?) -> Unit,
        onProgressChanged: (Int) -> Unit,
        onFieldEvent: (String, String, FormFieldCategory, String, Boolean) -> Unit,
        onWebCopy: (String) -> Unit,
        onChoiceEvent: (String, String, String, Int, Boolean, Boolean) -> Unit = { _, _, _, _, _, _ -> },
        onFormSubmit: (String) -> Unit = {}
    ): WebView {
        val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
        val resolution = ResolutionPreset.fromKey(vm.resolutionKey)
        val customUa = if (!vm.browserSpoofEnabled && !desktopMode) null else buildUserAgent(vm, androidVer, engine, desktopMode)
        val spoofScript = if (!vm.browserSpoofEnabled || customUa == null) "" else {
            buildFingerprintShimJs(vm, androidVer, resolution, engine, customUa, desktopMode)
        }
        val headers = if (!vm.browserSpoofEnabled && !desktopMode) emptyMap() else {
            buildBrowserClientHints(vm, androidVer, engine, desktopMode)
        }
        val signature = vmFingerprintSignature(vm, engine, desktopMode)

        val key = SlotKey(vm.id, tabId)
        val existing = slots[key]
        if (existing != null && existing.engine == engine) {
            existing.callbacks.apply {
                this.vm = vm
                this.tabId = tabId
                this.engine = engine
                this.desktopMode = desktopMode
                this.allowAudio = allowAudio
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
                this.onWebCopy = onWebCopy
                this.onChoiceEvent = onChoiceEvent
                this.onFormSubmit = onFormSubmit
            }
            val wv = existing.webView
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.visibility = if (allowAudio || isSyncSource) View.VISIBLE else View.INVISIBLE
            if (allowAudio) {
                wv.onResume()
            }
            wv.evaluateJavascript(buildAudioStreamGuardJs(allowAudio), null)
            lastPowerStates[key] = Triple(tabId, false, allowAudio)
            if (existing.lastVmSignature != signature) {
                existing.lastVmSignature = signature
                wv.settings.userAgentString = customUa
                wv.settings.useWideViewPort = desktopMode
                wv.settings.loadWithOverviewMode = desktopMode
                if (spoofScript.isNotEmpty()) {
                    wv.evaluateJavascript(spoofScript, null)
                }
                val urlToReload = wv.url ?: initialUrl
                if (urlToReload.startsWith("http")) {
                    wv.loadUrl(urlToReload, headers)
                }
            }
            return wv
        }

        // Destroy old slot if engine changed
        existing?.webView?.let { old ->
            destroyWebViewSafely(old)
        }
        lastPowerStates.remove(key)

        val cb = WebViewSlotCallbacks().apply {
            this.vm = vm
            this.tabId = tabId
            this.engine = engine
            this.desktopMode = desktopMode
            this.allowAudio = allowAudio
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
            this.onWebCopy = onWebCopy
            this.onChoiceEvent = onChoiceEvent
            this.onFormSubmit = onFormSubmit
        }

        val wv = createConfiguredWebView(context, cb, initialUrl)
        slots[key] = Slot(wv, engine, cb, signature)
        lastPowerStates[key] = Triple(tabId, false, allowAudio)
        return wv
    }

    fun getWebView(vmId: Long, tabId: String = "tab_1"): WebView? = slots[SlotKey(vmId, tabId)]?.webView

    fun syncVmIdentityIfChanged(
        vm: VirtualDeviceEntity,
        tabId: String,
        engine: VirtualBrowserEngine,
        desktopMode: Boolean = false
    ) {
        val slot = slots[SlotKey(vm.id, tabId)] ?: return
        val signature = vmFingerprintSignature(vm, engine, desktopMode)
        if (slot.lastVmSignature == signature) return

        val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
        val resolution = ResolutionPreset.fromKey(vm.resolutionKey)
        val customUa = if (!vm.browserSpoofEnabled && !desktopMode) null else buildUserAgent(vm, androidVer, engine, desktopMode)
        val spoofScript = if (!vm.browserSpoofEnabled || customUa == null) "" else {
            buildFingerprintShimJs(vm, androidVer, resolution, engine, customUa, desktopMode)
        }
        val headers = if (!vm.browserSpoofEnabled && !desktopMode) emptyMap() else {
            buildBrowserClientHints(vm, androidVer, engine, desktopMode)
        }

        slot.lastVmSignature = signature
        slot.callbacks.apply {
            this.vm = vm
            this.desktopMode = desktopMode
            this.customUserAgent = customUa
            this.spoofScript = spoofScript
            this.customHeaders = headers
        }
        val wv = slot.webView
        wv.settings.userAgentString = customUa
        wv.settings.useWideViewPort = desktopMode
        wv.settings.loadWithOverviewMode = desktopMode
        if (spoofScript.isNotEmpty()) {
            wv.evaluateJavascript(spoofScript, null)
        }
        val currentUrl = wv.url
        if (!currentUrl.isNullOrBlank() && currentUrl.startsWith("http")) {
            wv.loadUrl(currentUrl, headers)
        }
    }

    fun markScrollSuppressed(vmId: Long, tabId: String = "tab_1", untilMs: Long) {
        slots[SlotKey(vmId, tabId)]?.callbacks?.suppressScrollUntilMs = untilMs
    }

    fun syncTabPowerState(vmId: Long, activeTabId: String, isPaused: Boolean, isFrontVm: Boolean) {
        val nextPowerState = Triple(activeTabId, isPaused, isFrontVm)
        slots.forEach { (key, slot) ->
            if (key.vmId != vmId) return@forEach
            val prevState = lastPowerStates[key]
            if (prevState == nextPowerState) return@forEach
            lastPowerStates[key] = nextPowerState

            val wv = slot.webView
            val isActiveTab = key.tabId == activeTabId
            val shouldPause = isPaused || !isActiveTab
            val allowAudio = isFrontVm && !isPaused && isActiveTab
            slot.callbacks.allowAudio = allowAudio

            wv.evaluateJavascript(
                "window.__dsSyncAudioPolicy ? window.__dsSyncAudioPolicy($allowAudio) : document.querySelectorAll('video,audio').forEach(function(m){try{if(!${allowAudio}){m.muted=true;m.volume=0;m.pause();}}catch(e){}});",
                null
            )

            if (shouldPause) {
                wv.onPause()
            } else if (!allowAudio && prevState?.third == true) {
                // Flush Chromium hardware audio output sink immediately when a VM leaves Front Stage
                wv.onPause()
                wv.postDelayed({
                    val cur = lastPowerStates[key]
                    if (cur != null && !cur.second && cur.first == key.tabId && !cur.third) {
                        wv.onResume()
                    }
                }, 180L)
            } else {
                wv.onResume()
            }
        }
    }

    fun retainOnly(activeVmIds: Set<Long>) {
        val toRemove = slots.keys.filterNot { it.vmId in activeVmIds }
        toRemove.forEach { key ->
            lastPowerStates.remove(key)
            slots.remove(key)?.webView?.let { wv ->
                destroyWebViewSafely(wv)
            }
        }
    }

    fun retainOnlyTabs(vmId: Long, activeTabIds: Set<String>) {
        val toRemove = slots.keys.filter { it.vmId == vmId && it.tabId !in activeTabIds }
        toRemove.forEach { key ->
            lastPowerStates.remove(key)
            slots.remove(key)?.webView?.let { wv ->
                destroyWebViewSafely(wv)
            }
        }
    }

    fun destroyAll() {
        slots.values.forEach { slot ->
            destroyWebViewSafely(slot.webView)
        }
        slots.clear()
        lastPowerStates.clear()
    }

    private fun destroyWebViewSafely(wv: WebView) {
        runCatching {
            wv.evaluateJavascript("window.__dsSyncAudioPolicy && window.__dsSyncAudioPolicy(false);", null)
            wv.onPause()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        }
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
        settings.setGeolocationEnabled(true)
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mediaPlaybackRequiresUserGesture = true
        settings.offscreenPreRaster = false
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.useWideViewPort = cb.desktopMode
        settings.loadWithOverviewMode = cb.desktopMode
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.userAgentString = cb.customUserAgent

        addJavascriptInterface(
            DroidSpaceFormJsBridge(
                onFormEventCallback = { key, selector, category, typedValue, isInput ->
                    cb.onFieldEvent(key, selector, category, typedValue, isInput)
                },
                onWebCopyCallback = { copiedText ->
                    cb.onWebCopy(copiedText)
                },
                onChoiceEventCallback = { key, selector, selectedValue, selectedIndex, isChecked, isCheckboxOrRadio ->
                    cb.onChoiceEvent(key, selector, selectedValue, selectedIndex, isChecked, isCheckboxOrRadio)
                },
                onFormSubmitCallback = { selector ->
                    cb.onFormSubmit(selector)
                }
            ),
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
                        if (dt in 10..320 &&
                            abs(event.x - downX) < touchSlop &&
                            abs(event.y - downY) < touchSlop
                        ) {
                            val nx = (event.x / v.width.toFloat()).coerceIn(0f, 1f)
                            val ny = (event.y / v.height.toFloat()).coerceIn(0f, 1f)
                            val webView = v as? WebView
                            if (webView != null) {
                                webView.evaluateJavascript("window.__dsGetTapTargetAtPoint ? window.__dsGetTapTargetAtPoint($nx, $ny) : '{}'") { rawJson ->
                                    val parsed = runCatching {
                                        val str = JSONTokener(rawJson).nextValue()?.toString().orEmpty()
                                        if (str.startsWith("{")) JSONObject(str) else null
                                    }.getOrNull()
                                    cb.onEmitSync(
                                        MultiSyncCommand.BrowserTap(
                                            sourceVmId = currentVm.id,
                                            normX = nx,
                                            normY = ny,
                                            selectorHint = parsed?.optString("selector").orEmpty(),
                                            domPath = parsed?.optString("domPath").orEmpty(),
                                            targetText = parsed?.optString("text").orEmpty(),
                                            targetTag = parsed?.optString("tag").orEmpty(),
                                            tabId = cb.tabId
                                        )
                                    )
                                }
                            } else {
                                cb.onEmitSync(
                                    MultiSyncCommand.BrowserTap(
                                        sourceVmId = currentVm.id,
                                        normX = nx,
                                        normY = ny,
                                        tabId = cb.tabId
                                    )
                                )
                            }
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
                cb.onEmitSync(MultiSyncCommand.BrowserScroll(currentVm.id, frac, tabId = cb.tabId))
            }
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val next = request?.url?.toString() ?: return false
                return !(next.startsWith("https://") || next.startsWith("http://"))
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                cb.lastSpoofedUrl = url
                cb.lastAudioGuardUrl = url
                view?.evaluateJavascript(buildAudioStreamGuardJs(cb.allowAudio), null)
                if (cb.spoofScript.isNotEmpty()) {
                    view?.evaluateJavascript(cb.spoofScript, null)
                }
                view?.evaluateJavascript(BrowserFormScripts.buildFormObserverJs(), null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript(buildAudioStreamGuardJs(cb.allowAudio), null)
                if (cb.spoofScript.isNotEmpty()) {
                    view?.evaluateJavascript(cb.spoofScript, null)
                }
                view?.evaluateJavascript(BrowserFormScripts.buildFormObserverJs(), null)
                if (!cb.allowAudio) {
                    view?.evaluateJavascript(
                        "window.__dsSyncAudioPolicy && window.__dsSyncAudioPolicy(false);",
                        null
                    )
                }
                if (!url.isNullOrBlank()) {
                    cb.onPageLoaded(url, view?.title)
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
                val u = view?.url
                if (newProgress >= 5 && !u.isNullOrBlank() && cb.lastAudioGuardUrl != u) {
                    cb.lastAudioGuardUrl = u
                    view.evaluateJavascript(buildAudioStreamGuardJs(cb.allowAudio), null)
                }
                if (newProgress >= 20 && cb.spoofScript.isNotEmpty() && !u.isNullOrBlank() && cb.lastSpoofedUrl != u) {
                    cb.lastSpoofedUrl = u
                    view.evaluateJavascript(cb.spoofScript, null)
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String?,
                callback: GeolocationPermissions.Callback?
            ) {
                callback?.invoke(origin, true, false)
            }
        }

        loadUrl(initialUrl, cb.customHeaders)
    }
}

fun buildBrowserClientHints(
    vm: VirtualDeviceEntity,
    androidVer: VirtualAndroidVersion,
    engine: VirtualBrowserEngine,
    desktopMode: Boolean = false
): Map<String, String> {
    val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
    return mapOf(
        "Sec-CH-UA" to "\"${engine.uaBrandName}\";v=\"${engine.majorVersion.substringBefore('.')}\", \"Chromium\";v=\"131\"",
        "Sec-CH-UA-Mobile" to if (desktopMode) "?0" else "?1",
        "Sec-CH-UA-Platform" to if (desktopMode) "\"Linux\"" else "\"Android\"",
        "Sec-CH-UA-Platform-Version" to if (desktopMode) "\"6.6.0\"" else "\"${androidVer.versionNumber}\"",
        "Sec-CH-UA-Model" to if (desktopMode) "\"\"" else "\"${vm.deviceModelCode}\"",
        "Accept-Language" to geo.acceptLanguageHeader
    )
}

fun vmFingerprintSignature(
    vm: VirtualDeviceEntity,
    engine: VirtualBrowserEngine,
    desktopMode: Boolean = false
): String =
    "${vm.id}_${vm.androidVersionApi}_${vm.deviceModelCode}_${vm.manufacturer}_${vm.dpiScale}_${vm.ramGb}_${vm.cpuCores}_${vm.resolutionKey}_${vm.browserSpoofEnabled}_${engine.name}_${vm.personaCountry}_${vm.personaCity}_$desktopMode"

internal fun buildAudioStreamGuardJs(allowAudio: Boolean): String {
    val allowStr = if (allowAudio) "true" else "false"
    return """
        (function() {
            try {
                window.__dsAllowAudio = $allowStr;
                window.__dsLiveAudioContexts = window.__dsLiveAudioContexts || [];

                const silenceMedia = function() {
                    try {
                        document.querySelectorAll('video,audio').forEach(function(m) {
                            try {
                                m.muted = true;
                                m.volume = 0;
                                if (!m.paused) m.pause();
                            } catch(e) {}
                        });
                    } catch(e) {}
                };

                const closeAllAudioContexts = function() {
                    try {
                        const list = window.__dsLiveAudioContexts || [];
                        while (list.length > 0) {
                            const ctx = list.shift();
                            try {
                                if (ctx && ctx.state !== 'closed' && typeof ctx.close === 'function') {
                                    ctx.close().catch(function(){});
                                }
                            } catch(e) {}
                        }
                    } catch(e) {}
                };

                window.__dsSyncAudioPolicy = function(allow) {
                    window.__dsAllowAudio = !!allow;
                    if (!window.__dsAllowAudio) {
                        closeAllAudioContexts();
                        silenceMedia();
                    }
                };

                if (!window.__dsAudioStreamGuardInstalled) {
                    window.__dsAudioStreamGuardInstalled = true;

                    const makeNoopNode = function() {
                        const node = {
                            connect: function(dest) { return dest || node; },
                            disconnect: function() {},
                            addEventListener: function() {},
                            removeEventListener: function() {},
                            start: function() {},
                            stop: function() {},
                            setValueAtTime: function() {},
                            linearRampToValueAtTime: function() {},
                            exponentialRampToValueAtTime: function() {},
                            gain: { value: 0, setValueAtTime: function() {}, linearRampToValueAtTime: function() {}, exponentialRampToValueAtTime: function() {} },
                            frequency: { value: 440, setValueAtTime: function() {} },
                            detune: { value: 0, setValueAtTime: function() {} },
                            Q: { value: 1, setValueAtTime: function() {} },
                            threshold: { value: -24 },
                            knee: { value: 30 },
                            ratio: { value: 12 },
                            attack: { value: 0.003 },
                            release: { value: 0.25 },
                            buffer: null,
                            loop: false,
                            fftSize: 2048,
                            frequencyBinCount: 1024,
                            getByteFrequencyData: function(a) { if (a && a.fill) a.fill(0); },
                            getByteTimeDomainData: function(a) { if (a && a.fill) a.fill(128); },
                            getFloatFrequencyData: function(a) { if (a && a.fill) a.fill(-100); },
                            getFloatTimeDomainData: function(a) { if (a && a.fill) a.fill(0); },
                            onended: null,
                            onaudioprocess: null
                        };
                        return node;
                    };

                    const makeVirtualAudioContext = function() {
                        return {
                            state: 'suspended',
                            sampleRate: 48000,
                            currentTime: 0,
                            baseLatency: 0.01,
                            outputLatency: 0.02,
                            destination: Object.assign(makeNoopNode(), { maxChannelCount: 2, channelCount: 2, numberOfInputs: 1, numberOfOutputs: 0 }),
                            listener: {
                                positionX: { value: 0 }, positionY: { value: 0 }, positionZ: { value: 0 },
                                forwardX: { value: 0 }, forwardY: { value: 0 }, forwardZ: { value: -1 },
                                upX: { value: 0 }, upY: { value: 1 }, upZ: { value: 0 },
                                setPosition: function() {}, setOrientation: function() {}
                            },
                            audioWorklet: { addModule: function() { return Promise.resolve(); } },
                            createGain: makeNoopNode,
                            createOscillator: makeNoopNode,
                            createAnalyser: makeNoopNode,
                            createBiquadFilter: makeNoopNode,
                            createBufferSource: makeNoopNode,
                            createMediaElementSource: makeNoopNode,
                            createMediaStreamSource: makeNoopNode,
                            createMediaStreamDestination: makeNoopNode,
                            createDynamicsCompressor: makeNoopNode,
                            createDelay: makeNoopNode,
                            createConvolver: makeNoopNode,
                            createPanner: makeNoopNode,
                            createStereoPanner: makeNoopNode,
                            createWaveShaper: makeNoopNode,
                            createChannelSplitter: makeNoopNode,
                            createChannelMerger: makeNoopNode,
                            createScriptProcessor: makeNoopNode,
                            createConstantSource: makeNoopNode,
                            createBuffer: function(ch, len, sr) {
                                const channels = Math.max(1, ch || 1);
                                const length = Math.max(1, len || 1);
                                const data = new Float32Array(length);
                                return {
                                    numberOfChannels: channels,
                                    length: length,
                                    sampleRate: sr || 48000,
                                    duration: length / (sr || 48000),
                                    getChannelData: function() { return data; },
                                    copyFromChannel: function() {},
                                    copyToChannel: function() {}
                                };
                            },
                            decodeAudioData: function(buf, ok) {
                                const empty = this.createBuffer(2, 1024, 48000);
                                if (typeof ok === 'function') {
                                    try { ok(empty); } catch(e) {}
                                }
                                return Promise.resolve(empty);
                            },
                            resume: function() { return Promise.resolve(); },
                            suspend: function() { return Promise.resolve(); },
                            close: function() { this.state = 'closed'; return Promise.resolve(); },
                            addEventListener: function() {},
                            removeEventListener: function() {},
                            onstatechange: null
                        };
                    };

                    const wrapAudioContext = function(OrigAC) {
                        if (!OrigAC) return null;
                        const WrappedAC = function(opts) {
                            if (!window.__dsAllowAudio) {
                                return makeVirtualAudioContext();
                            }
                            const list = window.__dsLiveAudioContexts;
                            while (list.length >= 2) {
                                const oldest = list.shift();
                                try {
                                    if (oldest && oldest.state !== 'closed' && typeof oldest.close === 'function') {
                                        oldest.close().catch(function(){});
                                    }
                                } catch(e) {}
                            }
                            const ctx = arguments.length > 0 ? new OrigAC(opts) : new OrigAC();
                            list.push(ctx);
                            return ctx;
                        };
                        WrappedAC.prototype = OrigAC.prototype;
                        return WrappedAC;
                    };

                    if (window.AudioContext) {
                        window.AudioContext = wrapAudioContext(window.AudioContext);
                    }
                    if (window.webkitAudioContext) {
                        window.webkitAudioContext = wrapAudioContext(window.webkitAudioContext);
                    }

                    if (window.HTMLMediaElement && HTMLMediaElement.prototype.play) {
                        const origMediaPlay = HTMLMediaElement.prototype.play;
                        HTMLMediaElement.prototype.play = function() {
                            if (!window.__dsAllowAudio) {
                                try {
                                    this.muted = true;
                                    this.volume = 0;
                                    this.pause();
                                } catch(e) {}
                                return Promise.resolve();
                            }
                            return origMediaPlay.apply(this, arguments);
                        };
                    }

                    document.addEventListener('play', function(e) {
                        if (!window.__dsAllowAudio && e && e.target && typeof e.target.pause === 'function') {
                            try {
                                e.target.muted = true;
                                e.target.volume = 0;
                                e.target.pause();
                            } catch(err) {}
                        }
                    }, true);

                    document.addEventListener('playing', function(e) {
                        if (!window.__dsAllowAudio && e && e.target && typeof e.target.pause === 'function') {
                            try {
                                e.target.muted = true;
                                e.target.volume = 0;
                                e.target.pause();
                            } catch(err) {}
                        }
                    }, true);
                }

                window.__dsSyncAudioPolicy(window.__dsAllowAudio);
            } catch(e) {}
        })();
    """.trimIndent()
}
