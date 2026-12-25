package com.example.ui.virtualapps

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Message
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.net.URLDecoder
import java.util.Collections
import java.util.WeakHashMap
import com.example.data.db.VirtualDeviceEntity
import com.example.model.FormFieldCategory
import com.example.model.IdentityCountry
import com.example.model.MultiSyncCommand
import com.example.model.ResolutionPreset
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualBrowserEngine
import com.example.model.VirtualIdentityCatalog
import com.example.network.LiveExitGeoRegistry
import com.example.network.LiveVmProxyEndpointRegistry
import com.example.network.SystemVpnStateHolder
import com.example.network.VmProxyNetworkPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.math.abs

private val sharedBridgeHttpScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
    var requireVpnGate: Boolean = false
    var vpnGateStatusText: String = ""
    var isShowingVpnGatePage: Boolean = false
    var suppressScrollUntilMs: Long = 0L
    var lastSpoofedUrl: String? = null
    var lastAudioGuardUrl: String? = null
    var lastRequestedUrl: String? = null
    var onEmitSync: (MultiSyncCommand) -> Unit = {}
    var onPageLoaded: (String, String?) -> Unit = { _, _ -> }
    var onPageError: (String?) -> Unit = {}
    var onProgressChanged: (Int) -> Unit = {}
    var onFieldEvent: (String, String, FormFieldCategory, String, Boolean) -> Unit = { _, _, _, _, _ -> }
    var onWebCopy: (String) -> Unit = {}
    var onChoiceEvent: (String, String, String, Int, Boolean, Boolean) -> Unit = { _, _, _, _, _, _ -> }
    var onFormSubmit: (String) -> Unit = {}
    var onRenderProcessCrashed: () -> Unit = {}
    var onTunnelError: (String?) -> Unit = {}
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
    private val destroyedViews = Collections.newSetFromMap(WeakHashMap<WebView, Boolean>())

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
        onFormSubmit: (String) -> Unit = {},
        onRenderProcessCrashed: () -> Unit = {},
        onTunnelError: (String?) -> Unit = {},
        requireVpnGate: Boolean = false,
        vpnGateStatusText: String = ""
    ): WebView {
        runCatching { VmProxyNetworkPool.syncHostChromeVersion(WebSettings.getDefaultUserAgent(context)) }
        val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
        val resolution = ResolutionPreset.fromKey(vm.resolutionKey)
        val customUa = if (!vm.browserSpoofEnabled && !desktopMode) null else buildUserAgent(vm, androidVer, engine, desktopMode)
        val spoofScript = if (vm.browserSpoofEnabled) {
            buildFingerprintShimJs(
                vm = vm,
                ver = androidVer,
                res = resolution,
                engine = engine,
                ua = customUa ?: buildUserAgent(vm, androidVer, engine, desktopMode),
                desktopMode = desktopMode
            )
        } else {
            buildVpnNetworkBridgeJs(vm.hasActiveVpnRoute)
        }
        val headers = if (!vm.browserSpoofEnabled && !desktopMode) emptyMap() else {
            buildBrowserClientHints(vm, androidVer, engine, desktopMode)
        }
        val signature = vmFingerprintSignature(vm, engine, desktopMode)

        val key = SlotKey(vm.id, tabId)
        val existing = slots[key]?.takeIf { !destroyedViews.contains(it.webView) }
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
                this.requireVpnGate = requireVpnGate
                this.vpnGateStatusText = vpnGateStatusText
                this.onEmitSync = onEmitSync
                this.onPageLoaded = onPageLoaded
                this.onPageError = onPageError
                this.onProgressChanged = onProgressChanged
                this.onFieldEvent = onFieldEvent
                this.onWebCopy = onWebCopy
                this.onChoiceEvent = onChoiceEvent
                this.onFormSubmit = onFormSubmit
                this.onRenderProcessCrashed = onRenderProcessCrashed
                this.onTunnelError = onTunnelError
            }
            val wv = existing.webView
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.visibility = if (allowAudio || isSyncSource) View.VISIBLE else View.INVISIBLE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching {
                    wv.setRendererPriorityPolicy(
                        if (allowAudio || isSyncSource) WebView.RENDERER_PRIORITY_IMPORTANT else WebView.RENDERER_PRIORITY_BOUND,
                        !(allowAudio || isSyncSource)
                    )
                }
            }
            if (allowAudio) {
                wv.onResume()
            }
            runCatching { wv.evaluateJavascript(buildAudioStreamGuardJs(allowAudio), null) }
            lastPowerStates[key] = Triple(tabId, false, allowAudio)
            if (existing.lastVmSignature != signature) {
                val hardChanged = shouldHardReloadWebView(existing.lastVmSignature, signature)
                existing.lastVmSignature = signature
                wv.settings.userAgentString = customUa
                wv.settings.useWideViewPort = desktopMode
                wv.settings.loadWithOverviewMode = desktopMode
                if (spoofScript.isNotEmpty()) {
                    runCatching { wv.evaluateJavascript(spoofScript, null) }
                }
                if (hardChanged || (existing.callbacks.isShowingVpnGatePage && vm.hasActiveVpnRoute)) {
                    runCatching { wv.clearCache(true) }
                    val urlToReload = existing.callbacks.lastRequestedUrl?.takeIf { it.startsWith("http") }
                        ?: wv.url?.takeIf { it.startsWith("http") }
                        ?: initialUrl
                    if (urlToReload.startsWith("http")) {
                        existing.callbacks.isShowingVpnGatePage = false
                        wv.loadUrl(urlToReload, headers)
                    }
                }
            } else if (existing.callbacks.isShowingVpnGatePage && (vm.hasActiveVpnRoute || !requireVpnGate)) {
                val urlToReload = existing.callbacks.lastRequestedUrl?.takeIf { it.startsWith("http") } ?: initialUrl
                if (urlToReload.startsWith("http")) {
                    existing.callbacks.isShowingVpnGatePage = false
                    wv.loadUrl(urlToReload, headers)
                }
            }
            return wv
        }

        // Destroy old slot if engine changed or marked stale
        slots.remove(key)?.webView?.let { old ->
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
            this.lastRequestedUrl = initialUrl
            this.isSyncSource = isSyncSource
            this.syncAllEnabled = syncAllEnabled
            this.requireVpnGate = requireVpnGate
            this.vpnGateStatusText = vpnGateStatusText
            this.onEmitSync = onEmitSync
            this.onPageLoaded = onPageLoaded
            this.onPageError = onPageError
            this.onProgressChanged = onProgressChanged
            this.onFieldEvent = onFieldEvent
            this.onWebCopy = onWebCopy
            this.onChoiceEvent = onChoiceEvent
            this.onFormSubmit = onFormSubmit
            this.onRenderProcessCrashed = onRenderProcessCrashed
            this.onTunnelError = onTunnelError
        }

        val wv = createConfiguredWebView(context, cb, initialUrl) { crashedView ->
            evictCrashedView(key, crashedView)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                wv.setRendererPriorityPolicy(
                    if (allowAudio || isSyncSource) WebView.RENDERER_PRIORITY_IMPORTANT else WebView.RENDERER_PRIORITY_BOUND,
                    !(allowAudio || isSyncSource)
                )
            }
        }
        slots[key] = Slot(wv, engine, cb, signature)
        lastPowerStates[key] = Triple(tabId, false, allowAudio)
        return wv
    }

    fun getWebView(vmId: Long, tabId: String = "tab_1"): WebView? = slots[SlotKey(vmId, tabId)]?.webView

    fun syncAllTabsForVm(
        vm: VirtualDeviceEntity,
        engine: VirtualBrowserEngine,
        desktopMode: Boolean = false,
        requireVpnGate: Boolean = false,
        vpnGateStatusText: String = ""
    ) {
        val matchingTabs = slots.keys.filter { it.vmId == vm.id }.map { it.tabId }
        matchingTabs.forEach { tId ->
            syncVmIdentityIfChanged(vm, tId, engine, desktopMode, requireVpnGate, vpnGateStatusText)
        }
    }

    fun syncVmIdentityIfChanged(
        vm: VirtualDeviceEntity,
        tabId: String,
        engine: VirtualBrowserEngine,
        desktopMode: Boolean = false,
        requireVpnGate: Boolean = false,
        vpnGateStatusText: String = ""
    ) {
        val slot = slots[SlotKey(vm.id, tabId)] ?: return
        val gateReleased = slot.callbacks.isShowingVpnGatePage &&
            (vm.hasActiveVpnRoute || SystemVpnStateHolder.state.value.isConnected || !requireVpnGate)
        slot.callbacks.requireVpnGate = requireVpnGate
        slot.callbacks.vpnGateStatusText = vpnGateStatusText

        val signature = vmFingerprintSignature(vm, engine, desktopMode)
        if (slot.lastVmSignature == signature && !gateReleased) return

        val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
        val resolution = ResolutionPreset.fromKey(vm.resolutionKey)
        val customUa = if (!vm.browserSpoofEnabled && !desktopMode) null else buildUserAgent(vm, androidVer, engine, desktopMode)
        val spoofScript = if (vm.browserSpoofEnabled) {
            buildFingerprintShimJs(
                vm = vm,
                ver = androidVer,
                res = resolution,
                engine = engine,
                ua = customUa ?: buildUserAgent(vm, androidVer, engine, desktopMode),
                desktopMode = desktopMode
            )
        } else {
            buildVpnNetworkBridgeJs(vm.hasActiveVpnRoute)
        }
        val headers = if (!vm.browserSpoofEnabled && !desktopMode) emptyMap() else {
            buildBrowserClientHints(vm, androidVer, engine, desktopMode)
        }

        val hardChanged = shouldHardReloadWebView(slot.lastVmSignature, signature)
        slot.lastVmSignature = signature
        slot.callbacks.apply {
            this.vm = vm
            this.desktopMode = desktopMode
            this.customUserAgent = customUa
            this.spoofScript = spoofScript
            this.customHeaders = headers
            this.requireVpnGate = requireVpnGate
            this.vpnGateStatusText = vpnGateStatusText
        }
        val wv = slot.webView
        if (destroyedViews.contains(wv)) return
        wv.settings.userAgentString = customUa
        wv.settings.useWideViewPort = desktopMode
        wv.settings.loadWithOverviewMode = desktopMode
        if (spoofScript.isNotEmpty()) {
            runCatching { wv.evaluateJavascript(spoofScript, null) }
        }
        // Only wipe cache & reload if device identity, engine, mode, VPN toggle, effective country/TZ changed,
        // or if the VPN gate just lifted and we need to load the waiting page on the newly connected VPN IP.
        if (hardChanged || gateReleased) {
            if (hardChanged) {
                runCatching { wv.clearCache(true) }
            }
            slot.callbacks.isShowingVpnGatePage = false
            val currentUrl = slot.callbacks.lastRequestedUrl?.takeIf { it.startsWith("http") }
                ?: wv.url?.takeIf { it.startsWith("http") }
            if (!currentUrl.isNullOrBlank()) {
                wv.loadUrl(currentUrl, headers)
            }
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
            if (destroyedViews.contains(wv)) return@forEach
            val isActiveTab = key.tabId == activeTabId
            val shouldPause = isPaused || !isActiveTab
            val allowAudio = isFrontVm && !isPaused && isActiveTab
            slot.callbacks.allowAudio = allowAudio

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching {
                    wv.setRendererPriorityPolicy(
                        if (isFrontVm && !shouldPause) WebView.RENDERER_PRIORITY_IMPORTANT else WebView.RENDERER_PRIORITY_BOUND,
                        !(isFrontVm && !shouldPause)
                    )
                }
            }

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
                    if (!destroyedViews.contains(wv) &&
                        slots[key]?.webView === wv &&
                        cur != null && !cur.second && cur.first == key.tabId && !cur.third
                    ) {
                        runCatching { wv.onResume() }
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

    private fun evictCrashedView(key: SlotKey, crashedView: WebView?) {
        if (crashedView != null && slots[key]?.webView === crashedView) {
            slots.remove(key)
            lastPowerStates.remove(key)
        } else {
            val matchingKeys = slots.entries.filter { it.value.webView === crashedView }.map { it.key }
            matchingKeys.forEach { k ->
                slots.remove(k)
                lastPowerStates.remove(k)
            }
        }
        if (crashedView != null) {
            destroyWebViewSafely(crashedView)
        }
    }

    private fun destroyWebViewSafely(wv: WebView) {
        if (!destroyedViews.add(wv)) return
        runCatching {
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.onPause()
            wv.destroy()
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
fun createConfiguredWebView(
    context: Context,
    cb: WebViewSlotCallbacks,
    initialUrl: String,
    onEvictCrashedView: (WebView?) -> Unit = {}
): WebView {
    val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    var downX = 0f
    var downY = 0f
    var downTime = 0L
    var lastScrollEmitMs = 0L

    return WebView(context).apply {
        runCatching {
            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)
        }

        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.setGeolocationEnabled(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)
        // Allow HTTP DNS leak test endpoints inside HTTPS diagnostic sites (e.g. whoer.net) so DNS resolves cleanly
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { settings.safeBrowsingEnabled = false }
        }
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
                },
                onProxyHttpRequest = { requestId, reqUrl, reqMethod, headersJson, bodyText ->
                    val rawVm = cb.vm
                    val targetVm = rawVm?.let { LiveVmProxyEndpointRegistry.resolveEffectiveVm(it) }
                    val ua = cb.customUserAgent
                    val hints = cb.customHeaders
                    sharedBridgeHttpScope.launch {
                        val payloadJson = runCatching {
                            if (targetVm != null && targetVm.hasActiveVpnRoute) {
                                VmProxyNetworkPool.executeBridgeHttp(
                                    vm = targetVm,
                                    url = reqUrl,
                                    method = reqMethod,
                                    headersJson = headersJson,
                                    bodyText = bodyText,
                                    customUserAgent = ua,
                                    customClientHints = hints
                                )
                            } else if (cb.requireVpnGate && !SystemVpnStateHolder.state.value.isConnected) {
                                JSONObject()
                                    .put("status", 503)
                                    .put("error", "Real-IP Kill-Switch active — waiting for VPN")
                                    .toString()
                            } else {
                                JSONObject()
                                    .put("status", 0)
                                    .put("error", "No active VM VPN route")
                                    .toString()
                            }
                        }.getOrElse { err ->
                            JSONObject()
                                .put("status", 0)
                                .put("error", err.message ?: "Bridge request failed")
                                .toString()
                        }
                        val quotedId = JSONObject.quote(requestId)
                        post {
                            runCatching {
                                evaluateJavascript(
                                    "window.__dsResolveProxyHttp && window.__dsResolveProxyHttp($quotedId, $payloadJson);",
                                    null
                                )
                            }
                        }
                    }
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
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val rawVm = cb.vm ?: return null
                if (request == null) return null
                val scheme = request.url?.scheme.orEmpty()
                val isHttp = scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)
                if (!rawVm.hasActiveVpnRoute) {
                    val sysConnected = SystemVpnStateHolder.state.value.isConnected
                    if (isHttp && cb.requireVpnGate && !sysConnected) {
                        if (request.isForMainFrame) {
                            cb.isShowingVpnGatePage = true
                            cb.lastRequestedUrl = request.url?.toString()
                        }
                        val desiredIso = IdentityCountry.fromNameOrCode(rawVm.personaCountry).isoAlpha2
                        return VmProxyNetworkPool.buildVpnGateBlockedResponse(
                            lockedIso = desiredIso,
                            statusDetail = cb.vpnGateStatusText,
                            isMainFrame = request.isForMainFrame
                        )
                    }
                    return null
                }
                if (request.isForMainFrame) {
                    cb.isShowingVpnGatePage = false
                }
                val currentVm = LiveVmProxyEndpointRegistry.resolveEffectiveVm(rawVm)
                return runCatching {
                    VmProxyNetworkPool.interceptWebViewRequest(
                        vm = currentVm,
                        request = request,
                        customUserAgent = cb.customUserAgent,
                        customClientHints = cb.customHeaders,
                        engine = cb.engine,
                        desktopMode = cb.desktopMode
                    )
                }.getOrNull()
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val next = request?.url?.toString() ?: return false
                if (next.startsWith("https://", ignoreCase = true) ||
                    next.startsWith("http://", ignoreCase = true) ||
                    next.equals("about:blank", ignoreCase = true)
                ) {
                    return false
                }
                val fallback = extractIntentFallbackUrl(next)
                if (fallback != null) {
                    view?.post { view.loadUrl(fallback, cb.customHeaders) }
                    return true
                }
                if (next.startsWith("intent://", ignoreCase = true) ||
                    next.contains("com.google.android.gms", ignoreCase = true) ||
                    next.startsWith("gms:", ignoreCase = true) ||
                    next.startsWith("fido:", ignoreCase = true)
                ) {
                    cb.onPageError("GMS_DEVICE_CHECK_BLOCKED")
                    return true
                }
                return true
            }

            override fun onLoadResource(view: WebView?, url: String?) {
                val pageUrl = view?.url
                if (!pageUrl.isNullOrBlank()) {
                    if (cb.lastAudioGuardUrl != pageUrl) {
                        cb.lastAudioGuardUrl = pageUrl
                        view.evaluateJavascript(buildAudioStreamGuardJs(cb.allowAudio), null)
                    }
                    if (cb.spoofScript.isNotEmpty() && cb.lastSpoofedUrl != pageUrl) {
                        cb.lastSpoofedUrl = pageUrl
                        view.evaluateJavascript(cb.spoofScript, null)
                    }
                }
                super.onLoadResource(view, url)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                cb.onTunnelError(null)
                if (!url.isNullOrBlank() && url.startsWith("http")) {
                    cb.lastRequestedUrl = url
                }
                cb.lastSpoofedUrl = url
                cb.lastAudioGuardUrl = url
                view?.evaluateJavascript(buildAudioStreamGuardJs(cb.allowAudio), null)
                if (cb.spoofScript.isNotEmpty()) {
                    view?.evaluateJavascript(cb.spoofScript, null)
                }
                view?.evaluateJavascript(BrowserFormScripts.buildFormObserverJs(), null)
                view?.evaluateJavascript(BrowserFormScripts.buildAutoAcceptCookiesJs(), null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript(buildAudioStreamGuardJs(cb.allowAudio), null)
                if (cb.spoofScript.isNotEmpty()) {
                    view?.evaluateJavascript(cb.spoofScript, null)
                }
                view?.evaluateJavascript(BrowserFormScripts.buildFormObserverJs(), null)
                view?.evaluateJavascript(BrowserFormScripts.buildAutoAcceptCookiesJs(), null)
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
                    val desc = error?.description?.toString().orEmpty()
                    if (desc.contains("ERR_ABORTED", ignoreCase = true)) return
                    cb.onPageError("Web error: ${desc.ifBlank { "Failed to load" }}")
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                val code = errorResponse?.statusCode ?: 0
                if (request?.isForMainFrame == true) {
                    val gateHeader = errorResponse?.responseHeaders?.entries
                        ?.firstOrNull { it.key.equals(VmProxyNetworkPool.VPN_GATE_HEADER, ignoreCase = true) }
                        ?.value
                    if (!gateHeader.isNullOrBlank()) {
                        // Intentional Real-IP Kill-Switch waiting state, not a crash or tunnel error
                        cb.onTunnelError(null)
                        return
                    }
                    val tunnelHeader = errorResponse?.responseHeaders?.entries
                        ?.firstOrNull { it.key.equals(VmProxyNetworkPool.TUNNEL_ERROR_HEADER, ignoreCase = true) }
                        ?.value
                    if (!tunnelHeader.isNullOrBlank()) {
                        cb.onTunnelError(tunnelHeader)
                        cb.onPageError(tunnelHeader)
                    } else if (code >= 500 || code == 404) {
                        cb.onPageError("HTTP $code")
                    }
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                onEvictCrashedView(view)
                cb.onRenderProcessCrashed()
                return true
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                cb.onProgressChanged(newProgress)
                val u = view?.url
                if (newProgress >= 1 && !u.isNullOrBlank() && cb.lastAudioGuardUrl != u) {
                    cb.lastAudioGuardUrl = u
                    view.evaluateJavascript(buildAudioStreamGuardJs(cb.allowAudio), null)
                }
                if (newProgress >= 1 && cb.spoofScript.isNotEmpty() && !u.isNullOrBlank() && cb.lastSpoofedUrl != u) {
                    cb.lastSpoofedUrl = u
                    view.evaluateJavascript(cb.spoofScript, null)
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val parent = view ?: return false
                val hitUrl = runCatching { parent.hitTestResult?.extra }.getOrNull()
                val transport = resultMsg?.obj as? WebView.WebViewTransport
                if (transport != null) {
                    val popupHolder = WebView(parent.context).apply {
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                popupView: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val target = request?.url?.toString().orEmpty()
                                val resolved = when {
                                    target.startsWith("https://", ignoreCase = true) ||
                                        target.startsWith("http://", ignoreCase = true) -> target
                                    else -> extractIntentFallbackUrl(target)
                                }
                                if (!resolved.isNullOrBlank()) {
                                    parent.post { parent.loadUrl(resolved, cb.customHeaders) }
                                } else if (target.startsWith("intent://", ignoreCase = true) ||
                                    target.contains("com.google.android.gms", ignoreCase = true)
                                ) {
                                    parent.post { cb.onPageError("GMS_DEVICE_CHECK_BLOCKED") }
                                }
                                popupView?.post {
                                    runCatching {
                                        popupView.stopLoading()
                                        popupView.destroy()
                                    }
                                }
                                return true
                            }

                            override fun onRenderProcessGone(
                                popupView: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                popupView?.post { runCatching { popupView.destroy() } }
                                return true
                            }
                        }
                    }
                    popupHolder.postDelayed({
                        runCatching {
                            popupHolder.stopLoading()
                            popupHolder.destroy()
                        }
                    }, 3500L)
                    transport.webView = popupHolder
                    resultMsg.sendToTarget()
                    return true
                }
                if (!hitUrl.isNullOrBlank() &&
                    (hitUrl.startsWith("https://", ignoreCase = true) || hitUrl.startsWith("http://", ignoreCase = true))
                ) {
                    parent.loadUrl(hitUrl, cb.customHeaders)
                    return true
                }
                return false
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

internal fun extractIntentFallbackUrl(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("market://", ignoreCase = true)) {
        val rest = trimmed.substringAfter("://").trimStart('/')
        return when {
            rest.startsWith("details", ignoreCase = true) || rest.startsWith("search", ignoreCase = true) ->
                "https://play.google.com/store/apps/$rest"
            else -> "https://play.google.com/store/apps"
        }
    }
    if (!trimmed.startsWith("intent://", ignoreCase = true)) return null

    // 1. Parse S.browser_fallback_url=...; or url=/link= inside Intent URI fragments
    val fallbackMatch = Regex("""(?:^|[;#&])(?:S\.browser_fallback_url|browser_fallback_url|link|url)=([^;&]+)""")
        .find(trimmed)
    if (fallbackMatch != null) {
        val decoded = runCatching { URLDecoder.decode(fallbackMatch.groupValues[1], "UTF-8") }.getOrNull()
        if (!decoded.isNullOrBlank() &&
            (decoded.startsWith("https://", ignoreCase = true) || decoded.startsWith("http://", ignoreCase = true))
        ) {
            return decoded
        }
    }

    // 2. Fallback to Android Intent.parseUri when running inside Android runtime
    val parsed = runCatching { Intent.parseUri(trimmed, Intent.URI_INTENT_SCHEME) }.getOrNull()
    val extraFallback = parsed?.getStringExtra("browser_fallback_url")
    if (!extraFallback.isNullOrBlank() &&
        (extraFallback.startsWith("https://", ignoreCase = true) || extraFallback.startsWith("http://", ignoreCase = true))
    ) {
        return extraFallback
    }
    val dataUrl = parsed?.dataString
    if (!dataUrl.isNullOrBlank() &&
        (dataUrl.startsWith("https://", ignoreCase = true) || dataUrl.startsWith("http://", ignoreCase = true))
    ) {
        return dataUrl
    }
    return null
}

fun buildBrowserClientHints(
    vm: VirtualDeviceEntity,
    androidVer: VirtualAndroidVersion,
    engine: VirtualBrowserEngine,
    desktopMode: Boolean = false
): Map<String, String> {
    val geo = VirtualIdentityCatalog.resolveGeoTimezone(vm)
    if (engine == VirtualBrowserEngine.FIREFOX) {
        return mapOf("Accept-Language" to geo.acceptLanguageHeader)
    }
    val chromeMajor = VmProxyNetworkPool.effectiveChromeMajor(engine)
    val brandMajor = if (engine == VirtualBrowserEngine.CHROME) chromeMajor else engine.majorVersion.substringBefore('.')
    return mapOf(
        "Sec-CH-UA" to "\"Not A(Brand\";v=\"99\", \"${engine.uaBrandName}\";v=\"$brandMajor\", \"Chromium\";v=\"$chromeMajor\"",
        "Sec-CH-UA-Mobile" to if (desktopMode) "?0" else "?1",
        "Sec-CH-UA-Platform" to if (desktopMode) "\"Linux\"" else "\"Android\"",
        "Sec-CH-UA-Platform-Version" to if (desktopMode) "\"6.6.0\"" else "\"${androidVer.versionNumber}\"",
        "Sec-CH-UA-Model" to if (desktopMode) "\"\"" else "\"${vm.deviceModelCode}\"",
        "Accept-Language" to geo.acceptLanguageHeader
    )
}

private const val VM_SIG_SOFT_DELIM = "||SOFT||"

internal fun shouldHardReloadWebView(previousSig: String, nextSig: String): Boolean {
    if (previousSig.isBlank() || nextSig.isBlank()) return false
    val prevHard = previousSig.substringBefore(VM_SIG_SOFT_DELIM)
    val nextHard = nextSig.substringBefore(VM_SIG_SOFT_DELIM)
    return prevHard != nextHard
}

fun vmFingerprintSignature(
    vm: VirtualDeviceEntity,
    engine: VirtualBrowserEngine,
    desktopMode: Boolean = false
): String {
    val liveGeo = if (vm.hasActiveVpnRoute) LiveExitGeoRegistry.getForVm(vm.id, vm.vpnExitIp) else null
    val sysVpn = if (!vm.hasActiveVpnRoute) SystemVpnStateHolder.state.value else null
    val sysSig = if (sysVpn != null && sysVpn.isConnected) {
        "${sysVpn.phase.name}_${sysVpn.exitIp}_${sysVpn.countryCode}_${sysVpn.timeZoneId}"
    } else {
        "nosys"
    }
    // Hard part: changing ANY of these (device, browser, country, TZ, VPN on/off, system VPN) reloads the tab.
    val hardPart = "${vm.id}_${vm.androidVersionApi}_${vm.deviceModelCode}_${vm.manufacturer}_${vm.dpiScale}_${vm.ramGb}_${vm.cpuCores}_${vm.resolutionKey}_${vm.browserSpoofEnabled}_${engine.name}_${vm.personaCountry}_${vm.personaCity}_${desktopMode}_${vm.vpnEnabled}_${vm.vpnExitCountry}_${liveGeo?.countryCode.orEmpty()}_${liveGeo?.timeZoneId.orEmpty()}_$sysSig"
    // Soft part: rotating proxy host/port/IP inside the SAME country updates routing silently without reloading!
    val softPart = "${vm.vpnProtocol}_${vm.vpnHost}_${vm.vpnPort}_${vm.vpnUsername}_${vm.vpnExitIp}"
    return "$hardPart$VM_SIG_SOFT_DELIM$softPart"
}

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
