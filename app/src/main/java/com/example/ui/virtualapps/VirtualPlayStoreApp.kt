package com.example.ui.virtualapps

import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.VirtualDeviceEntity
import com.example.data.db.VirtualInstalledAppEntity
import com.example.model.IdentityCountry
import com.example.model.PopularCloudAppPreset
import com.example.model.VirtualAppCatalog
import com.example.model.VirtualBrowserEngine
import com.example.model.VirtualIdentityCatalog
import com.example.network.SystemVpnStateHolder
import java.net.URLDecoder
import java.net.URLEncoder

data class DetectedPlayApp(
    val packageName: String,
    val appName: String,
    val storeUrl: String
)

internal fun extractPlayStoreAppDetails(url: String?, pageTitle: String?): DetectedPlayApp? {
    val cleanUrl = url?.trim().orEmpty()
    if (!cleanUrl.contains("play.google.com/store/apps/details", ignoreCase = true) &&
        !cleanUrl.startsWith("market://details", ignoreCase = true)
    ) {
        return null
    }
    val pkgMatch = Regex("""[?&]id=([a-zA-Z0-9._-]+)""").find(cleanUrl) ?: return null
    val rawPkg = pkgMatch.groupValues[1]
    val pkg = runCatching { URLDecoder.decode(rawPkg, "UTF-8") }.getOrDefault(rawPkg).trim()
    if (pkg.isBlank()) return null

    val titleCandidate = pageTitle
        ?.substringBefore(" - Apps on Google Play")
        ?.substringBefore(" - Google Play")
        ?.trim()
        .orEmpty()
    val derivedName = if (titleCandidate.isNotBlank() &&
        !titleCandidate.equals("Google Play", ignoreCase = true) &&
        !titleCandidate.startsWith("http", ignoreCase = true)
    ) {
        titleCandidate
    } else {
        pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }
    return DetectedPlayApp(
        packageName = pkg,
        appName = derivedName,
        storeUrl = "https://play.google.com/store/apps/details?id=$pkg"
    )
}

@Composable
fun VirtualPlayStoreApp(
    vm: VirtualDeviceEntity,
    installedCustomApps: List<VirtualInstalledAppEntity>,
    accent: Color,
    isDark: Boolean,
    initialTab: Int = 0,
    onInstallCustomApp: (
        appName: String,
        packageName: String,
        launchUrl: String,
        category: String,
        versionName: String,
        storageMb: Int,
        ramMb: Int,
        accentHex: String
    ) -> Unit,
    onUninstallCustomApp: (VirtualInstalledAppEntity) -> Unit,
    onLaunchCustomApp: (VirtualInstalledAppEntity) -> Unit,
    onOpenUrlInBrowser: (String) -> Unit,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onShowMessage: (String) -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddCustomDialog by remember { mutableStateOf(false) }

    val geo = remember(vm.id, vm.personaCountry, vm.personaCity) {
        VirtualIdentityCatalog.resolveGeoTimezone(vm)
    }
    val country = IdentityCountry.fromNameOrCode(vm.personaCountry)
    val playHomeUrl = remember(geo.jsLocaleTag, country.code) {
        "https://play.google.com/store/apps?hl=${geo.jsLocaleTag}&gl=${country.code}"
    }

    val playPool = remember(vm.id) { MultiWebViewPool() }
    DisposableEffect(vm.id) {
        onDispose { playPool.destroyAll() }
    }

    var playSearchInput by remember(vm.id) { mutableStateOf("") }
    var currentPlayUrl by remember(vm.id) { mutableStateOf(playHomeUrl) }
    var currentPlayTitle by remember(vm.id) { mutableStateOf<String?>(null) }
    var playLoadProgress by remember(vm.id) { mutableIntStateOf(100) }
    var playErrorBanner by remember(vm.id) { mutableStateOf<String?>(null) }
    var vpnTunnelError by remember(vm.id) { mutableStateOf<String?>(null) }
    var playRecreateNonce by remember(vm.id) { mutableIntStateOf(0) }
    var playCrashCount by remember(vm.id) { mutableIntStateOf(0) }
    var playWebRef by remember(vm.id) { mutableStateOf<WebView?>(null) }

    LaunchedEffect(vm) {
        if (!vm.hasActiveVpnRoute && vpnTunnelError != null) {
            vpnTunnelError = null
        }
        playPool.syncAllTabsForVm(vm, VirtualBrowserEngine.CHROME, desktopMode = false)
    }

    val bg = if (isDark) Color(0xFF0A101D) else Color(0xFFF4F7FB)
    val cardBg = if (isDark) Color(0xFF121C30) else Color.White
    val textColor = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val subColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)
    val playGreen = Color(0xFF01875F)
    val playEmerald = Color(0xFF34D399)
    val isServicesMode = initialTab == 2
    val systemVpn by SystemVpnStateHolder.state.collectAsStateWithLifecycle()

    fun navigatePlayStore(url: String) {
        currentPlayUrl = url
        playErrorBanner = null
        vpnTunnelError = null
        val existingWv = playPool.getWebView(vm.id, "__play_store_web__")
        if (existingWv == null || playCrashCount >= 2) {
            playCrashCount = 0
            playRecreateNonce++
        } else {
            existingWv.loadUrl(url)
        }
        selectedTab = 0
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
    ) {
        // Google Play Store / Play Services Header
        Surface(
            color = if (isDark) Color(0xFF0F182B) else Color.White,
            tonalElevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.linearGradient(
                                        if (isServicesMode) {
                                            listOf(Color(0xFF4285F4), Color(0xFF34D399))
                                        } else {
                                            listOf(Color(0xFF00C853), Color(0xFF0288D1))
                                        }
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isServicesMode) Icons.Default.Shield else Icons.Default.PlayArrow,
                                contentDescription = if (isServicesMode) "Google Play Services" else "Google Play Store",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isServicesMode) "Google Play Services" else "Google Play Store",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                onClick = { selectedTab = 2 },
                                shape = RoundedCornerShape(6.dp),
                                color = Color.Transparent
                            ) {
                                val vpnBadgeText = when {
                                    vm.hasActiveVpnRoute -> " · VPN ${vm.vpnExitCountry.ifBlank { "ON" }}"
                                    systemVpn.isConnected -> " · ${systemVpn.provider.shortLabel} (${systemVpn.countryCode.ifBlank { "Auto" }})"
                                    else -> ""
                                }
                                Text(
                                    text = "Play v${vm.playStoreVersion} · ${if (vm.gmsEnabled) "GMS ${vm.gmsVersionName}" else "GMS Off"}$vpnBadgeText",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (vm.gmsEnabled) playEmerald else Color(0xFFFB7185),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            onClick = {
                                navigatePlayStore("https://accounts.google.com/ServiceLogin?service=googleplay&hl=${geo.jsLocaleTag}")
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF4285F4).copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, Color(0xFF4285F4).copy(alpha = 0.5f)),
                            modifier = Modifier.testTag("play_store_google_account_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.AccountCircle, contentDescription = "Google Account", tint = Color(0xFF4285F4), modifier = Modifier.size(15.dp))
                                Text(
                                    text = vm.personaEmail.substringBefore("@").take(10),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF60A5FA),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { showAddCustomDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("play_store_add_custom_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Custom", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                    contentColor = playEmerald
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Google Play", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                        modifier = Modifier.testTag("play_store_tab_web")
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("My Apps (${installedCustomApps.size})", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                        modifier = Modifier.testTag("play_store_tab_apps")
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Versions (2018–26)", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                        modifier = Modifier.testTag("play_store_tab_gms")
                    )
                }
            }
        }

        when (selectedTab) {
            0 -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Live Google Play Search Bar + Quick Store Navigation
                    Surface(color = if (isDark) Color(0xFF10192D) else Color(0xFFF8FAFC)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        val wv = playPool.getWebView(vm.id, "__play_store_web__") ?: playWebRef
                                        if (wv?.canGoBack() == true) wv.goBack()
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back in Play Store", tint = textColor)
                                }
                                OutlinedTextField(
                                    value = playSearchInput,
                                    onValueChange = { playSearchInput = it },
                                    placeholder = { Text("Search Google Play Store...", style = MaterialTheme.typography.labelMedium) },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = playEmerald, modifier = Modifier.size(16.dp)) },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.labelMedium.copy(color = textColor),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = {
                                        val q = playSearchInput.trim()
                                        if (q.isNotEmpty()) {
                                            val searchUrl = "https://play.google.com/store/search?q=${URLEncoder.encode(q, "UTF-8")}&c=apps&hl=${geo.jsLocaleTag}&gl=${country.code}"
                                            navigatePlayStore(searchUrl)
                                        }
                                    }),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("live_play_search_input")
                                )
                                IconButton(
                                    onClick = {
                                        val wv = playPool.getWebView(vm.id, "__play_store_web__")
                                        if (wv == null || playCrashCount >= 2) {
                                            playCrashCount = 0
                                            playRecreateNonce++
                                        } else {
                                            wv.reload()
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Reload Play Store", tint = textColor)
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AssistChip(
                                    onClick = { navigatePlayStore(playHomeUrl) },
                                    label = { Text("Store Home", style = MaterialTheme.typography.labelSmall) }
                                )
                                AssistChip(
                                    onClick = { navigatePlayStore("https://play.google.com/store/apps/top?hl=${geo.jsLocaleTag}&gl=${country.code}") },
                                    label = { Text("Top Charts", style = MaterialTheme.typography.labelSmall) }
                                )
                                AssistChip(
                                    onClick = { navigatePlayStore("https://play.google.com/store/games?hl=${geo.jsLocaleTag}&gl=${country.code}") },
                                    label = { Text("Games", style = MaterialTheme.typography.labelSmall) }
                                )
                                AssistChip(
                                    onClick = { navigatePlayStore("https://accounts.google.com/ServiceLogin?service=googleplay&hl=${geo.jsLocaleTag}") },
                                    label = { Text("Sign In", style = MaterialTheme.typography.labelSmall) }
                                )
                                AssistChip(
                                    onClick = { selectedTab = 2 },
                                    label = { Text("GMS ${vm.gmsVersionName}", style = MaterialTheme.typography.labelSmall) }
                                )
                                AssistChip(
                                    onClick = { onOpenUrlInBrowser(currentPlayUrl) },
                                    label = { Text("Chrome", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }

                    if (playLoadProgress in 1..99) {
                        LinearProgressIndicator(
                            progress = { playLoadProgress / 100f },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = playEmerald
                        )
                    }

                    // Detected Play Store App Action Banner (Install directly from Google Play page!)
                    val detected = remember(currentPlayUrl, currentPlayTitle) {
                        extractPlayStoreAppDetails(currentPlayUrl, currentPlayTitle)
                    }
                    if (detected != null) {
                        val existing = installedCustomApps.find {
                            it.packageName.equals(detected.packageName, ignoreCase = true)
                        }
                        Surface(
                            color = playGreen.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, playEmerald.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth().testTag("play_store_detected_app_bar")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, tint = playEmerald, modifier = Modifier.size(18.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = detected.appName,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = detected.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = playEmerald,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (existing != null) {
                                            onLaunchCustomApp(existing)
                                        } else {
                                            val matchingPreset = VirtualAppCatalog.popularCloudApps.find {
                                                it.packageName.equals(detected.packageName, ignoreCase = true)
                                            }
                                            onInstallCustomApp(
                                                matchingPreset?.appName ?: detected.appName,
                                                detected.packageName,
                                                matchingPreset?.launchUrl ?: detected.storeUrl,
                                                matchingPreset?.category ?: "Play Store",
                                                matchingPreset?.versionName ?: "1.0.0",
                                                matchingPreset?.storageMb ?: 88,
                                                matchingPreset?.ramMb ?: 110,
                                                matchingPreset?.accentHex ?: "#34D399"
                                            )
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = playEmerald, contentColor = Color(0xFF04140B)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("play_store_install_detected_btn")
                                ) {
                                    Text(
                                        text = if (existing != null) "Open App" else "Install to VM",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    val activeTunnelBanner = vpnTunnelError ?: if (vm.hasActiveVpnRoute && playErrorBanner?.contains("502") == true) {
                        "${vm.vpnProtocol} ${vm.vpnHost}:${vm.vpnPort} unreachable"
                    } else null
                    if (activeTunnelBanner != null) {
                        Surface(
                            color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth().testTag("play_store_tunnel_error_banner")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "VPN Proxy Offline ($activeTunnelBanner)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (vm.hasActiveVpnRoute) {
                                    Button(
                                        onClick = {
                                            vpnTunnelError = null
                                            playErrorBanner = null
                                            onUpdateVm(vm.copy(vpnEnabled = false, vpnExitIp = "", vpnStatusLabel = "Direct"))
                                            onShowMessage("Switched ${vm.name} to Direct Internet — reloading Play Store")
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061018)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("play_store_use_direct_btn")
                                    ) {
                                        Text("Use Direct Internet", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                }
                                TextButton(onClick = {
                                    vpnTunnelError = null
                                    playErrorBanner = null
                                    playCrashCount = 0
                                    playRecreateNonce++
                                }) { Text("Reload") }
                            }
                        }
                    } else if (playErrorBanner != null) {
                        Surface(
                            color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = playErrorBanner!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textColor,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { selectedTab = 1 }) { Text("My Apps") }
                                TextButton(onClick = {
                                    playErrorBanner = null
                                    playCrashCount = 0
                                    playRecreateNonce++
                                }) { Text("Reload") }
                            }
                        }
                    }

                    // Live Embedded Google Play Store WebView
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        key(vm.id, playHomeUrl, playRecreateNonce) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    val wv = playPool.acquire(
                                        context = ctx,
                                        vm = vm,
                                        tabId = "__play_store_web__",
                                        engine = VirtualBrowserEngine.CHROME,
                                        desktopMode = false,
                                        initialUrl = currentPlayUrl.ifBlank { playHomeUrl },
                                        isSyncSource = false,
                                        allowAudio = true,
                                        syncAllEnabled = false,
                                        onEmitSync = {},
                                        onPageLoaded = { url, title ->
                                            currentPlayUrl = url
                                            currentPlayTitle = title
                                            playErrorBanner = null
                                        },
                                        onPageError = { err ->
                                            if (err != null && err != "GMS_DEVICE_CHECK_BLOCKED") {
                                                playErrorBanner = err
                                            }
                                        },
                                        onProgressChanged = { playLoadProgress = it },
                                        onFieldEvent = { _, _, _, _, _ -> },
                                        onWebCopy = {},
                                        onRenderProcessCrashed = {
                                            playWebRef = null
                                            if (playCrashCount < 2) {
                                                playCrashCount++
                                                playRecreateNonce++
                                                onShowMessage("Play Store view recovered")
                                            } else {
                                                playErrorBanner = "Play Store paused to save memory — tap Reload"
                                            }
                                        },
                                        onTunnelError = { err ->
                                            vpnTunnelError = err
                                        }
                                    )
                                    playWebRef = wv
                                    wv
                                }
                            )
                        }
                    }
                }
            }

            1 -> {
                val filteredPresets = remember(searchQuery) {
                    val q = searchQuery.trim()
                    if (q.isEmpty()) VirtualAppCatalog.popularCloudApps
                    else VirtualAppCatalog.popularCloudApps.filter {
                        it.appName.contains(q, ignoreCase = true) ||
                            it.category.contains(q, ignoreCase = true) ||
                            it.packageName.contains(q, ignoreCase = true)
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            placeholder = { Text("Search WhatsApp, Telegram, Instagram, YouTube...") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("play_store_search_input")
                        )
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = accent.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Apps installed here appear on ${vm.name}'s Home Screen & App Drawer in isolated sandboxes (separate cookies, fingerprint, GPS & VPN IP).",
                                style = MaterialTheme.typography.labelSmall,
                                color = textColor,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (installedCustomApps.isNotEmpty()) {
                        item {
                            Text(
                                text = "Installed on ${vm.name} (${installedCustomApps.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                        }
                        items(installedCustomApps, key = { "inst_${it.id}" }) { installed ->
                            val badgeColor = parseHexColorOrDefault(installed.accentHex, accent)
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("installed_custom_app_${installed.id}"),
                                colors = CardDefaults.cardColors(containerColor = cardBg),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(badgeColor.copy(alpha = 0.22f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = installed.appName.take(2).uppercase(),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = badgeColor
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = installed.appName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = textColor,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${installed.category} · v${installed.versionName} · ${installed.storageMb} MB",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = subColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Button(
                                        onClick = { onLaunchCustomApp(installed) },
                                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061018)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text("Open", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { onUninstallCustomApp(installed) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Uninstall ${installed.appName}", tint = Color(0xFFFB7185), modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "Popular Cloud & Social Apps (1-Tap Install)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = textColor,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    items(filteredPresets, key = { it.packageName }) { preset ->
                        val existing = installedCustomApps.find {
                            it.packageName.equals(preset.packageName, ignoreCase = true) ||
                                it.launchUrl.equals(preset.launchUrl, ignoreCase = true)
                        }
                        PopularAppStoreCard(
                            preset = preset,
                            existing = existing,
                            accent = accent,
                            cardBg = cardBg,
                            textColor = textColor,
                            subColor = subColor,
                            onInstall = {
                                onInstallCustomApp(
                                    preset.appName,
                                    preset.packageName,
                                    preset.launchUrl,
                                    preset.category,
                                    preset.versionName,
                                    preset.storageMb,
                                    preset.ramMb,
                                    preset.accentHex
                                )
                            },
                            onOpen = { existing?.let(onLaunchCustomApp) },
                            onUninstall = { existing?.let(onUninstallCustomApp) }
                        )
                    }
                }
            }

            2 -> {
                PlayStoreAndGmsVersionsTab(
                    vm = vm,
                    accent = accent,
                    isDark = isDark,
                    cardBg = cardBg,
                    textColor = textColor,
                    subColor = subColor,
                    onUpdateVm = onUpdateVm,
                    onShowMessage = onShowMessage
                )
            }
        }
    }

    if (showAddCustomDialog) {
        var customName by remember { mutableStateOf("") }
        var customUrl by remember { mutableStateOf("") }
        var customPkg by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCustomDialog = false },
            title = { Text("Install Custom App in ${vm.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Creates a dedicated, isolated app container on ${vm.name}'s Home Screen with separate cookies, storage, fingerprint & proxy IP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("App Name (e.g. Threads, Canva)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("custom_app_name_input")
                    )
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it },
                        label = { Text("Web App URL (e.g. threads.net)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("custom_app_url_input")
                    )
                    OutlinedTextField(
                        value = customPkg,
                        onValueChange = { customPkg = it },
                        label = { Text("Package ID (Optional)") },
                        placeholder = { Text("com.instagram.barcelona") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val safeName = customName.trim().ifBlank { "Web App" }
                        val safeUrl = VirtualAppCatalog.normalizeLaunchUrl(customUrl.ifBlank { safeName })
                        onInstallCustomApp(
                            safeName,
                            customPkg.trim(),
                            safeUrl,
                            "Custom App",
                            "1.0.0",
                            72,
                            96,
                            "#22D3EE"
                        )
                        showAddCustomDialog = false
                    },
                    enabled = customName.isNotBlank() || customUrl.isNotBlank(),
                    modifier = Modifier.testTag("custom_app_confirm_btn")
                ) {
                    Text("Install on VM")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCustomDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PopularAppStoreCard(
    preset: PopularCloudAppPreset,
    existing: VirtualInstalledAppEntity?,
    accent: Color,
    cardBg: Color,
    textColor: Color,
    subColor: Color,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
    onUninstall: () -> Unit
) {
    val badgeColor = parseHexColorOrDefault(preset.accentHex, accent)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("play_store_preset_${preset.packageName}"),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(badgeColor.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = preset.appName.take(2).uppercase(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = preset.appName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (existing != null) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Installed", tint = Color(0xFF34D399), modifier = Modifier.size(15.dp))
                        }
                    }
                    Text(
                        text = "${preset.category} · v${preset.versionName} · ${preset.storageMb} MB",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = preset.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = subColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Text(
                text = preset.description,
                style = MaterialTheme.typography.bodySmall,
                color = subColor
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (existing != null) {
                    Button(
                        onClick = onOpen,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061018)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("Open App", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onUninstall,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Uninstall", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFB7185))
                    }
                } else {
                    Button(
                        onClick = onInstall,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399), contentColor = Color(0xFF04140B)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("Install (${preset.storageMb} MB)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

fun parseHexColorOrDefault(hex: String, fallback: Color): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(fallback)
}
