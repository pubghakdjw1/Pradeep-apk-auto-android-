package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.data.StorageBreakdown
import com.example.data.db.VirtualDeviceEntity
import com.example.model.AccentPaletteOption
import com.example.model.CpuProfile
import com.example.model.DeviceBrandCatalog
import com.example.model.GmsVersionPreset
import com.example.model.IconShapeOption
import com.example.model.IdentityCountry
import com.example.model.NavStyleOption
import com.example.model.PlayStoreVersionPreset
import com.example.model.ResolutionPreset
import com.example.model.SmoothnessMode
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualBrowserEngine
import com.example.model.VirtualIdentityCatalog
import com.example.model.WallpaperOption
import com.example.network.OpenSourceVpnProvider
import com.example.network.VmVpnProtocol
import com.example.ui.components.OpenSourceVpnControlPanel
import com.example.ui.virtualapps.buildUserAgent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VmCustomizerScreen(
    vm: VirtualDeviceEntity,
    storageBreakdown: StorageBreakdown?,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onClearCache: (Long) -> Unit,
    onBootVm: (Long) -> Unit,
    onBack: () -> Unit,
    onShufflePersona: () -> Unit = {},
    onSelectCountry: (IdentityCountry) -> Unit = {},
    onTestVmVpn: () -> Unit = {},
    onConnectOpenVpn: (OpenSourceVpnProvider, String, String) -> Unit = { _, _, _ -> },
    onDisconnectOpenVpn: () -> Unit = {},
    onVpnBookPasswordChange: (String) -> Unit = {}
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Storage", "Hardware", "OS", "Style", "Identity", "VPN / IP")
    val accent = AccentPaletteOption.fromKey(vm.accentColorKey).color

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(vm.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${vm.storageQuotaGb} GB · ${vm.ramGb} GB RAM · API ${vm.androidVersionApi}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("customizer_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Hypervisor")
                    }
                },
                actions = {
                    Button(
                        onClick = { onBootVm(vm.id) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color(0xFF061018)
                        ),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .testTag("customizer_boot_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Boot", fontWeight = FontWeight.Bold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = accent,
                edgePadding = 12.dp,
                modifier = Modifier.widthIn(max = 680.dp)
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title, style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.testTag("customizer_tab_${title.lowercase()}")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (selectedTab) {
                    0 -> item {
                        StorageCustomizerSection(
                            vm = vm,
                            breakdown = storageBreakdown,
                            accent = accent,
                            onUpdateVm = onUpdateVm,
                            onClearCache = { onClearCache(vm.id) }
                        )
                    }
                    1 -> item {
                        HardwareCustomizerSection(
                            vm = vm,
                            accent = accent,
                            onUpdateVm = onUpdateVm
                        )
                    }
                    2 -> item {
                        SoftwareCustomizerSection(
                            vm = vm,
                            accent = accent,
                            onUpdateVm = onUpdateVm
                        )
                    }
                    3 -> item {
                        StyleCustomizerSection(
                            vm = vm,
                            accent = accent,
                            onUpdateVm = onUpdateVm
                        )
                    }
                    4 -> item {
                        IdentityCustomizerSection(
                            vm = vm,
                            accent = accent,
                            onUpdateVm = onUpdateVm,
                            onShufflePersona = onShufflePersona,
                            onSelectCountry = onSelectCountry
                        )
                    }
                    5 -> item {
                        NetworkVpnCustomizerSection(
                            vm = vm,
                            accent = accent,
                            onUpdateVm = onUpdateVm,
                            onTestVmVpn = onTestVmVpn,
                            onConnectOpenVpn = onConnectOpenVpn,
                            onDisconnectOpenVpn = onDisconnectOpenVpn,
                            onVpnBookPasswordChange = onVpnBookPasswordChange
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageCustomizerSection(
    vm: VirtualDeviceEntity,
    breakdown: StorageBreakdown?,
    accent: Color,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onClearCache: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CustomizerCard(title = "Total Virtual Storage Quota") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${vm.storageQuotaGb} GB",
                    style = MaterialTheme.typography.displaySmall,
                    color = accent
                )
                if (breakdown != null) {
                    Text(
                        text = "${String.format(Locale.US, "%.2f", breakdown.totalUsedMb / 1024f)} GB Used · ${String.format(Locale.US, "%.2f", breakdown.freeMb / 1024f)} GB Free",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (breakdown != null) {
                SegmentedStorageBar(breakdown = breakdown, accent = accent)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    LegendDot("System ${(breakdown.systemMb / 1024f).format1()}G", accent)
                    LegendDot("Apps ${(breakdown.appsMb).roundToInt()}M", MaterialTheme.colorScheme.secondary)
                    LegendDot("Files ${(breakdown.mediaAndDocsMb).roundToInt()}M", MaterialTheme.colorScheme.tertiary)
                    LegendDot("Cache ${(breakdown.cacheMb).roundToInt()}M", Color(0xFFFBBF24))
                }
            }

            Slider(
                value = vm.storageQuotaGb.toFloat(),
                onValueChange = { raw ->
                    val gb = ((raw / 4f).roundToInt() * 4).coerceIn(4, 256)
                    onUpdateVm(
                        vm.copy(
                            storageQuotaGb = gb,
                            systemPartitionMb = (gb * 1024 * 0.14).toInt().coerceAtLeast(1536),
                            appsPartitionMb = (gb * 1024 * 0.30).toInt().coerceAtLeast(2048),
                            mediaPartitionMb = (gb * 1024 * 0.48).toInt().coerceAtLeast(2048),
                            cachePartitionMb = (gb * 1024 * 0.08).toInt().coerceAtLeast(512)
                        )
                    )
                },
                valueRange = 4f..256f,
                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                modifier = Modifier.testTag("storage_quota_slider")
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(4, 8, 16, 32, 64, 128, 256).forEach { gb ->
                    FilterChip(
                        selected = vm.storageQuotaGb == gb,
                        onClick = {
                            onUpdateVm(
                                vm.copy(
                                    storageQuotaGb = gb,
                                    systemPartitionMb = (gb * 1024 * 0.14).toInt().coerceAtLeast(1536),
                                    appsPartitionMb = (gb * 1024 * 0.30).toInt().coerceAtLeast(2048),
                                    mediaPartitionMb = (gb * 1024 * 0.48).toInt().coerceAtLeast(2048),
                                    cachePartitionMb = (gb * 1024 * 0.08).toInt().coerceAtLeast(512)
                                )
                            )
                        },
                        label = { Text("$gb GB") }
                    )
                }
            }
        }

        CustomizerCard(title = "Partition Allocation (Custom Limits)") {
            PartitionSliderRow(
                label = "/system ROM Partition",
                mb = vm.systemPartitionMb,
                range = 1024f..16384f,
                accent = accent
            ) { onUpdateVm(vm.copy(systemPartitionMb = it)) }

            PartitionSliderRow(
                label = "/data/app Partition",
                mb = vm.appsPartitionMb,
                range = 1024f..65536f,
                accent = MaterialTheme.colorScheme.secondary
            ) { onUpdateVm(vm.copy(appsPartitionMb = it)) }

            PartitionSliderRow(
                label = "/sdcard Media & Docs",
                mb = vm.mediaPartitionMb,
                range = 1024f..131072f,
                accent = MaterialTheme.colorScheme.tertiary
            ) { onUpdateVm(vm.copy(mediaPartitionMb = it)) }

            PartitionSliderRow(
                label = "/cache Dalvik & Shader",
                mb = vm.cachePartitionMb,
                range = 256f..8192f,
                accent = Color(0xFFFBBF24)
            ) { onUpdateVm(vm.copy(cachePartitionMb = it)) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onClearCache,
                    modifier = Modifier.weight(1f).testTag("clear_vm_cache_button")
                ) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Trim Cache")
                }
                OutlinedButton(
                    onClick = {
                        val gb = vm.storageQuotaGb
                        onUpdateVm(
                            vm.copy(
                                systemPartitionMb = (gb * 1024 * 0.14).toInt().coerceAtLeast(1536),
                                appsPartitionMb = (gb * 1024 * 0.30).toInt().coerceAtLeast(2048),
                                mediaPartitionMb = (gb * 1024 * 0.48).toInt().coerceAtLeast(2048),
                                cachePartitionMb = (gb * 1024 * 0.08).toInt().coerceAtLeast(512)
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Auto Balance")
                }
            }
        }
    }
}

@Composable
private fun PartitionSliderRow(
    label: String,
    mb: Int,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onChange: (Int) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = if (mb >= 1024) "${String.format(Locale.US, "%.1f", mb / 1024f)} GB" else "$mb MB",
                style = MaterialTheme.typography.labelMedium,
                color = accent
            )
        }
        Slider(
            value = mb.toFloat().coerceIn(range.start, range.endInclusive),
            onValueChange = { onChange((it / 256f).roundToInt() * 256) },
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HardwareCustomizerSection(
    vm: VirtualDeviceEntity,
    accent: Color,
    onUpdateVm: (VirtualDeviceEntity) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CustomizerCard(title = "Memory & Smoothness Engine") {
            Text("Allocated Virtual RAM: ${vm.ramGb} GB", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(1, 2, 4, 6, 8, 12, 16).forEach { ram ->
                    FilterChip(
                        selected = vm.ramGb == ram,
                        onClick = { onUpdateVm(vm.copy(ramGb = ram)) },
                        label = { Text("${ram} GB") }
                    )
                }
            }

            ToggleRow(
                title = "ZRAM Swap Compression",
                subtitle = "Boosts multitasking smoothness on low-RAM host devices",
                checked = vm.zramEnabled,
                onCheckedChange = { onUpdateVm(vm.copy(zramEnabled = it)) }
            )

            Text("Smoothness Pacing Mode", style = MaterialTheme.typography.titleMedium)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SmoothnessMode.entries.forEach { mode ->
                    val selected = vm.smoothnessModeKey == mode.key
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onUpdateVm(vm.copy(smoothnessModeKey = mode.key)) },
                        color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, if (selected) accent else Color.Transparent)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(mode.label, style = MaterialTheme.typography.titleMedium)
                            Text(mode.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        CustomizerCard(title = "Virtual CPU & Display") {
            Text("Virtual CPU Cores: ${vm.cpuCores} vCores", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 4, 6, 8).forEach { cores ->
                    FilterChip(
                        selected = vm.cpuCores == cores,
                        onClick = { onUpdateVm(vm.copy(cpuCores = cores)) },
                        label = { Text("$cores Cores") }
                    )
                }
            }

            Text("CPU Governor Profile", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CpuProfile.entries.forEach { profile ->
                    FilterChip(
                        selected = vm.cpuProfileKey == profile.name,
                        onClick = { onUpdateVm(vm.copy(cpuProfileKey = profile.name)) },
                        label = { Text(profile.label) }
                    )
                }
            }

            Text("Resolution Preset", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ResolutionPreset.entries.forEach { res ->
                    FilterChip(
                        selected = vm.resolutionKey == res.key,
                        onClick = { onUpdateVm(vm.copy(resolutionKey = res.key)) },
                        label = { Text(res.label) }
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Virtual DPI Scale", style = MaterialTheme.typography.titleMedium)
                Text("${vm.dpiScale} dpi", style = MaterialTheme.typography.labelLarge, color = accent)
            }
            Slider(
                value = vm.dpiScale.toFloat(),
                onValueChange = { onUpdateVm(vm.copy(dpiScale = ((it / 20f).roundToInt() * 20).coerceIn(240, 560))) },
                valueRange = 240f..560f,
                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
            )
        }

        CustomizerCard(title = "Battery & Thermal Simulator") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Virtual Battery Level", style = MaterialTheme.typography.titleMedium)
                Text("${vm.batteryLevel}%", style = MaterialTheme.typography.labelLarge, color = accent)
            }
            Slider(
                value = vm.batteryLevel.toFloat(),
                onValueChange = { onUpdateVm(vm.copy(batteryLevel = it.roundToInt().coerceIn(5, 100))) },
                valueRange = 5f..100f
            )
            ToggleRow(
                title = "Simulate Charging Cable",
                subtitle = "Shows charging bolt in Virtual Status Bar",
                checked = vm.isCharging,
                onCheckedChange = { onUpdateVm(vm.copy(isCharging = it)) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoftwareCustomizerSection(
    vm: VirtualDeviceEntity,
    accent: Color,
    onUpdateVm: (VirtualDeviceEntity) -> Unit
) {
    val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CustomizerCard(title = "Device Brand, Model & OS Identity") {
            OutlinedTextField(
                value = vm.name,
                onValueChange = { onUpdateVm(vm.copy(name = it)) },
                label = { Text("Virtual Space Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Brand Company Preset", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                DeviceBrandCatalog.brands.forEach { preset ->
                    FilterChip(
                        selected = vm.manufacturer.equals(preset.brand, ignoreCase = true),
                        onClick = {
                            val firstModel = preset.models.first()
                            onUpdateVm(
                                vm.copy(
                                    manufacturer = preset.brand,
                                    deviceModel = firstModel.first,
                                    deviceModelCode = firstModel.second,
                                    osSkinName = preset.osSkin,
                                    socChipset = preset.socChipset,
                                    gpuVendor = preset.gpuVendor,
                                    gpuRenderer = preset.gpuRenderer
                                )
                            )
                        },
                        label = { Text(preset.brand) }
                    )
                }
            }

            val matchedBrand = DeviceBrandCatalog.brands.find { it.brand.equals(vm.manufacturer, ignoreCase = true) }
            if (matchedBrand != null) {
                Text("${matchedBrand.brand} Models", style = MaterialTheme.typography.labelMedium, color = accent)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    matchedBrand.models.forEach { (display, code) ->
                        FilterChip(
                            selected = vm.deviceModelCode == code,
                            onClick = { onUpdateVm(vm.copy(deviceModel = display, deviceModelCode = code)) },
                            label = { Text("$display ($code)") }
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.manufacturer,
                    onValueChange = { onUpdateVm(vm.copy(manufacturer = it)) },
                    label = { Text("Custom Brand") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = vm.deviceModel,
                    onValueChange = { onUpdateVm(vm.copy(deviceModel = it)) },
                    label = { Text("Model Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1.3f)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.deviceModelCode,
                    onValueChange = { onUpdateVm(vm.copy(deviceModelCode = it)) },
                    label = { Text("Model Code (UA)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = vm.osSkinName,
                    onValueChange = { onUpdateVm(vm.copy(osSkinName = it)) },
                    label = { Text("OS Skin (e.g. One UI)") },
                    singleLine = true,
                    modifier = Modifier.weight(1.2f)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.socChipset,
                    onValueChange = { onUpdateVm(vm.copy(socChipset = it)) },
                    label = { Text("Processor / SoC") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = vm.gpuRenderer,
                    onValueChange = { onUpdateVm(vm.copy(gpuRenderer = it)) },
                    label = { Text("GPU Renderer") },
                    singleLine = true,
                    modifier = Modifier.weight(1.2f)
                )
            }

            Text("Android OS Version (5 to 16)", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                VirtualAndroidVersion.entries.forEach { ver ->
                    FilterChip(
                        selected = vm.androidVersionApi == ver.apiLevel,
                        onClick = {
                            onUpdateVm(
                                vm.copy(
                                    androidVersionApi = ver.apiLevel,
                                    buildNumber = "${ver.buildPrefix}.008"
                                )
                            )
                        },
                        label = { Text("${ver.label} (API ${ver.apiLevel})") }
                    )
                }
            }
        }

        CustomizerCard(title = "Google Play Services (GMS Core) & Store") {
            val activeGms = GmsVersionPreset.fromVersionName(vm.gmsVersionName)
            ToggleRow(
                title = "Enable Google Play Services (GMS Core)",
                subtitle = if (vm.gmsEnabled) "GMS v${vm.gmsVersionName} · Play Store v${vm.playStoreVersion}" else "Disabled (AOSP / No GMS)",
                checked = vm.gmsEnabled,
                onCheckedChange = { onUpdateVm(vm.copy(gmsEnabled = it)) }
            )

            Text("GMS Core Release (2018 – 2026)", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                GmsVersionPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = vm.gmsEnabled && vm.gmsVersionName == preset.versionName,
                        onClick = {
                            onUpdateVm(
                                vm.copy(
                                    gmsEnabled = true,
                                    gmsVersionName = preset.versionName,
                                    gmsVersionCode = preset.versionCode,
                                    playStoreVersion = preset.playStoreVersion
                                )
                            )
                        },
                        label = { Text("${preset.versionName} (${preset.releaseYear.substringBefore(" ")})") }
                    )
                }
            }

            Text("Play Store Version (2018 – 2026)", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PlayStoreVersionPreset.entries.forEach { ps ->
                    FilterChip(
                        selected = vm.playStoreVersion == ps.versionName,
                        onClick = { onUpdateVm(vm.copy(playStoreVersion = ps.versionName)) },
                        label = { Text("${ps.releaseYear.substringBefore(" ")} · ${ps.versionName}") }
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Best for ${activeGms.supportedApiRange} · Code ${vm.gmsVersionCode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                        Text(
                            text = "GSF Android ID: ${vm.gsfId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { onUpdateVm(vm.copy(gsfId = VirtualIdentityCatalog.generateGsfIdHex())) }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New GSF ID")
                    }
                }
            }
        }

        CustomizerCard(title = "Browser Identity & Anti-Detection") {
            ToggleRow(
                title = "Spoof Browser Fingerprint & User-Agent",
                subtitle = "Makes MyDevice.io / DeviceInfo see this virtual Android, Brand, Model, RAM, CPU & DPI",
                checked = vm.browserSpoofEnabled,
                onCheckedChange = { onUpdateVm(vm.copy(browserSpoofEnabled = it)) }
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Active Chrome UA:\n${buildUserAgent(vm, androidVer, VirtualBrowserEngine.CHROME)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        CustomizerCard(title = "Developer & System Flags") {
            ToggleRow(
                title = "Virtual Root Access (su)",
                subtitle = "Allow superuser commands inside Virtual Terminal",
                checked = vm.virtualRootEnabled,
                onCheckedChange = { onUpdateVm(vm.copy(virtualRootEnabled = it)) }
            )
            ToggleRow(
                title = "Virtual USB Debugging",
                subtitle = "Expose local adb-style prop inspection",
                checked = vm.usbDebuggingEnabled,
                onCheckedChange = { onUpdateVm(vm.copy(usbDebuggingEnabled = it)) }
            )
            ToggleRow(
                title = "Live FPS & RAM Overlay HUD",
                subtitle = "Display live performance chip inside Virtual OS",
                checked = vm.showFpsHud,
                onCheckedChange = { onUpdateVm(vm.copy(showFpsHud = it)) }
            )
            ToggleRow(
                title = "Force Dark SystemUI",
                subtitle = "Dark theme across virtual launcher and apps",
                checked = vm.forceDarkMode,
                onCheckedChange = { onUpdateVm(vm.copy(forceDarkMode = it)) }
            )
            ToggleRow(
                title = "Virtual Lock Screen",
                subtitle = "Show lock screen with slide or PIN unlock on boot",
                checked = vm.lockScreenEnabled,
                onCheckedChange = { onUpdateVm(vm.copy(lockScreenEnabled = it)) }
            )
            if (vm.lockScreenEnabled) {
                OutlinedTextField(
                    value = vm.virtualPin,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(6)
                        onUpdateVm(vm.copy(virtualPin = digits))
                    },
                    label = { Text("Optional Lock PIN (leave blank for swipe unlock)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text("Window Animation Scale", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0f to "Off", 0.5f to "0.5x Fast", 1.0f to "1.0x Normal", 1.5f to "1.5x").forEach { (scale, label) ->
                    FilterChip(
                        selected = vm.animationScale == scale,
                        onClick = { onUpdateVm(vm.copy(animationScale = scale)) },
                        label = { Text(label) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StyleCustomizerSection(
    vm: VirtualDeviceEntity,
    accent: Color,
    onUpdateVm: (VirtualDeviceEntity) -> Unit
) {
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            onUpdateVm(
                vm.copy(
                    wallpaperKey = WallpaperOption.CUSTOM_PHOTO.key,
                    customWallpaperUri = uri.toString()
                )
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CustomizerCard(title = "Virtual Wallpaper") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf(
                    WallpaperOption.CYBER_AURORA to R.drawable.img_wall_cyber_aurora,
                    WallpaperOption.MINIMAL_GRID to R.drawable.img_wall_minimal_grid,
                    WallpaperOption.NEON_CIRCUIT to R.drawable.img_wall_neon_circuit
                ).forEach { (opt, resId) ->
                    val selected = vm.wallpaperKey == opt.key
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) accent else MaterialTheme.colorScheme.outline,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onUpdateVm(vm.copy(wallpaperKey = opt.key)) },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            painter = painterResource(id = resId),
                            contentDescription = opt.label,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp),
                            contentScale = ContentScale.Crop
                        )
                        Text(
                            text = opt.label,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(6.dp)
                        )
                    }
                }
            }

            if (vm.customWallpaperUri != null && vm.wallpaperKey == WallpaperOption.CUSTOM_PHOTO.key) {
                Image(
                    painter = rememberAsyncImagePainter(vm.customWallpaperUri),
                    contentDescription = "Selected custom wallpaper",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
            }

            OutlinedButton(
                onClick = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Choose Custom Photo Wallpaper")
            }
        }

        CustomizerCard(title = "Accent Color & Launcher Layout") {
            Text("System Accent Color", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AccentPaletteOption.entries.forEach { option ->
                    val selected = vm.accentColorKey == option.key
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(option.color)
                            .border(
                                width = if (selected) 3.dp else 0.dp,
                                color = Color.White,
                                shape = CircleShape
                            )
                            .clickable { onUpdateVm(vm.copy(accentColorKey = option.key)) }
                    )
                }
            }

            Text("App Icon Shape", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconShapeOption.entries.forEach { shape ->
                    FilterChip(
                        selected = vm.iconShapeKey == shape.key,
                        onClick = { onUpdateVm(vm.copy(iconShapeKey = shape.key)) },
                        label = { Text(shape.label) }
                    )
                }
            }

            Text("Home Screen Grid Columns", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3 to "3 Columns", 4 to "4 Columns", 5 to "5 Columns").forEach { (cols, label) ->
                    FilterChip(
                        selected = vm.gridColumns == cols,
                        onClick = { onUpdateVm(vm.copy(gridColumns = cols)) },
                        label = { Text(label) }
                    )
                }
            }

            Text("Virtual Navigation Bar", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NavStyleOption.entries.forEach { nav ->
                    FilterChip(
                        selected = vm.navStyleKey == nav.key,
                        onClick = { onUpdateVm(vm.copy(navStyleKey = nav.key)) },
                        label = { Text(nav.label) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdentityCustomizerSection(
    vm: VirtualDeviceEntity,
    accent: Color,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onShufflePersona: () -> Unit,
    onSelectCountry: (IdentityCountry) -> Unit
) {
    val selectedCountry = IdentityCountry.fromNameOrCode(vm.personaCountry)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CustomizerCard(title = "Pre-Default Auto-Fill Persona") {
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
                    Icon(Icons.Default.Person, contentDescription = null, tint = accent)
                    Text(
                        text = "100+ country-specific names & details used automatically by Smart Fill & Sync",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onShufflePersona,
                    modifier = Modifier.testTag("shuffle_persona_btn")
                ) {
                    Icon(Icons.Default.Shuffle, contentDescription = "Generate random persona", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Shuffle")
                }
            }

            Text("Country / Region Preset", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IdentityCountry.entries.forEach { country ->
                    FilterChip(
                        selected = selectedCountry == country,
                        onClick = { onSelectCountry(country) },
                        label = { Text("${country.code} · ${country.displayName}") },
                        modifier = Modifier.testTag("identity_country_${country.code.lowercase()}")
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.personaFirstName,
                    onValueChange = { onUpdateVm(vm.copy(personaFirstName = it)) },
                    label = { Text("First Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = vm.personaLastName,
                    onValueChange = { onUpdateVm(vm.copy(personaLastName = it)) },
                    label = { Text("Last Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.personaUsername,
                    onValueChange = { onUpdateVm(vm.copy(personaUsername = it)) },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = vm.personaDob,
                    onValueChange = { onUpdateVm(vm.copy(personaDob = it)) },
                    label = { Text("DOB (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = vm.personaEmail,
                onValueChange = { onUpdateVm(vm.copy(personaEmail = it)) },
                label = { Text("Email / Gmail Address") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.personaPhone,
                    onValueChange = { onUpdateVm(vm.copy(personaPhone = it)) },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = vm.personaPassword,
                    onValueChange = { onUpdateVm(vm.copy(personaPassword = it)) },
                    label = { Text("Default Password") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text("Gender (Auto-Select Radio / Dropdown)", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Male", "Female", "Other").forEach { g ->
                    FilterChip(
                        selected = vm.personaGender.equals(g, ignoreCase = true),
                        onClick = { onUpdateVm(vm.copy(personaGender = g)) },
                        label = { Text(g) }
                    )
                }
            }
        }

        CustomizerCard(title = "Address & Location Details") {
            OutlinedTextField(
                value = vm.personaAddress,
                onValueChange = { onUpdateVm(vm.copy(personaAddress = it)) },
                label = { Text("Street / House Address") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.personaCity,
                    onValueChange = { onUpdateVm(vm.copy(personaCity = it)) },
                    label = { Text("City") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = vm.personaState,
                    onValueChange = { onUpdateVm(vm.copy(personaState = it)) },
                    label = { Text("State") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.personaPinCode,
                    onValueChange = { onUpdateVm(vm.copy(personaPinCode = it)) },
                    label = { Text("PIN / Zip Code") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = vm.personaCountry,
                    onValueChange = { onUpdateVm(vm.copy(personaCountry = it)) },
                    label = { Text("Country") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            val geo = remember(vm.id, vm.personaCountry, vm.personaCity) {
                VirtualIdentityCatalog.resolveGeoTimezone(vm)
            }
            val localClockStr = remember(geo.timeZoneId) {
                SimpleDateFormat("EEE, MMM d · HH:mm", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone(geo.timeZoneId)
                }.format(Date())
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Synced Country Clock, Timezone & Maps GPS",
                        style = MaterialTheme.typography.labelLarge,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Local Time: $localClockStr (${geo.gmtLabel})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "IANA Timezone: ${geo.timeZoneId} · Locale: ${geo.jsLocaleTag}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF38BDF8)
                    )
                    Text(
                        text = "GPS Pin: ${geo.latitude}, ${geo.longitude} (${geo.city}, ${geo.country.code})",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF34D399)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NetworkVpnCustomizerSection(
    vm: VirtualDeviceEntity,
    accent: Color,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onTestVmVpn: () -> Unit,
    onConnectOpenVpn: (OpenSourceVpnProvider, String, String) -> Unit,
    onDisconnectOpenVpn: () -> Unit,
    onVpnBookPasswordChange: (String) -> Unit
) {
    val activeProtocol = VmVpnProtocol.fromKey(vm.vpnProtocol)
    val preferredCountry = IdentityCountry.fromNameOrCode(vm.personaCountry).code
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CustomizerCard(title = "Open-Source VPN (WARP / VPN Gate / VPNBook)") {
            OpenSourceVpnControlPanel(
                accent = accent,
                isDark = true,
                compact = false,
                defaultCountryCode = preferredCountry,
                onConnectOpenVpn = onConnectOpenVpn,
                onDisconnectOpenVpn = onDisconnectOpenVpn,
                onVpnBookPasswordChange = onVpnBookPasswordChange
            )
        }
        CustomizerCard(title = "Dedicated Per-Device Proxy IP (Optional Override)") {
            ToggleRow(
                title = "Enable Isolated VPN / Proxy Tunnel",
                subtitle = "Routes this VM's virtual browser traffic through its own dedicated IP endpoint",
                checked = vm.vpnEnabled,
                onCheckedChange = { enabled ->
                    onUpdateVm(
                        vm.copy(
                            vpnEnabled = enabled,
                            vpnStatusLabel = when {
                                !enabled -> "Direct"
                                vm.vpnHost.isNotBlank() -> "Pending Verify"
                                else -> "Host IP Missing"
                            }
                        )
                    )
                }
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = if (vm.hasActiveVpnRoute) Color(0xFF34D399) else Color(0xFFFB7185),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (vm.vpnExitIp.isNotBlank()) {
                                "Exit IP: ${vm.vpnExitIp} (${vm.vpnExitCountry.ifBlank { "Live" }})"
                            } else {
                                "Route Status: ${vm.vpnStatusLabel}"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (vm.hasActiveVpnRoute) Color(0xFF34D399) else Color(0xFFFB7185)
                        )
                    }
                    if (vm.vpnLatencyMs > 0 || vm.hasActiveVpnRoute) {
                        Text(
                            text = "${activeProtocol.label} · ${vm.vpnHost}:${vm.vpnPort}" +
                                if (vm.vpnLatencyMs > 0) " · ${vm.vpnLatencyMs}ms" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "Use the Open-Source VPN panel above (Cloudflare WARP, VPN Gate, VPNBook) for full encrypted tunneling with auto-country failover, or configure a per-VM private HTTP/HTTPS/SOCKS5 proxy / Orbot Tor below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Text("Tunnel Protocol", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VmVpnProtocol.entries.forEach { proto ->
                    FilterChip(
                        selected = activeProtocol == proto,
                        onClick = {
                            val nextPort = if (vm.vpnPort <= 0 || vm.vpnPort == activeProtocol.defaultPort) {
                                proto.defaultPort
                            } else {
                                vm.vpnPort
                            }
                            onUpdateVm(
                                vm.copy(
                                    vpnProtocol = proto.key,
                                    vpnPort = nextPort
                                )
                            )
                        },
                        label = { Text(proto.label) },
                        modifier = Modifier.testTag("customizer_vpn_proto_${proto.key.lowercase()}")
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.vpnHost,
                    onValueChange = { onUpdateVm(vm.copy(vpnHost = it.trim())) },
                    label = { Text("Proxy / VPN Host IP") },
                    placeholder = { Text("127.0.0.1 or proxy host") },
                    singleLine = true,
                    modifier = Modifier.weight(1.5f).testTag("customizer_vpn_host")
                )
                OutlinedTextField(
                    value = if (vm.vpnPort > 0) vm.vpnPort.toString() else "",
                    onValueChange = { raw ->
                        val parsed = raw.filter { it.isDigit() }.take(5).toIntOrNull() ?: 0
                        onUpdateVm(vm.copy(vpnPort = parsed.coerceIn(0, 65535)))
                    },
                    label = { Text("Port") },
                    placeholder = { Text(activeProtocol.defaultPort.toString()) },
                    singleLine = true,
                    modifier = Modifier.weight(0.8f).testTag("customizer_vpn_port")
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.vpnUsername,
                    onValueChange = { onUpdateVm(vm.copy(vpnUsername = it)) },
                    label = { Text("Auth Username (Optional)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = vm.vpnPassword,
                    onValueChange = { onUpdateVm(vm.copy(vpnPassword = it)) },
                    label = { Text("Auth Password") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onUpdateVm(
                            vm.copy(
                                vpnEnabled = true,
                                vpnProtocol = VmVpnProtocol.ORBOT_TOR.key,
                                vpnHost = "127.0.0.1",
                                vpnPort = 9050,
                                vpnUsername = "ds_vm_${vm.id}",
                                vpnPassword = "tor_${vm.id}",
                                vpnExitIp = "",
                                vpnStatusLabel = "Checking Orbot..."
                            )
                        )
                        onTestVmVpn()
                    },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("customizer_orbot_preset_btn")
                ) {
                    Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Orbot Tor")
                }
                Button(
                    onClick = onTestVmVpn,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color(0xFF061018)
                    ),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("customizer_test_vpn_btn")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Test Live IP", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun CustomizerCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LegendDot(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun Float.format1(): String = String.format(Locale.US, "%.1f", this)
