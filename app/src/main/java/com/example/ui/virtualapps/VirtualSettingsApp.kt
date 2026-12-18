package com.example.ui.virtualapps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.data.StorageBreakdown
import com.example.data.db.VirtualDeviceEntity
import com.example.model.AccentPaletteOption
import com.example.model.DeviceBrandCatalog
import com.example.model.GmsVersionPreset
import com.example.model.IconShapeOption
import com.example.model.NavStyleOption
import com.example.model.PlayStoreVersionPreset
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualIdentityCatalog
import com.example.model.WallpaperOption
import com.example.network.OpenSourceVpnProvider
import com.example.ui.components.OpenSourceVpnControlPanel
import com.example.ui.screens.SegmentedStorageBar
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VirtualSettingsApp(
    vm: VirtualDeviceEntity,
    storageBreakdown: StorageBreakdown?,
    accent: Color,
    isDark: Boolean,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onClearCache: () -> Unit,
    onOpenFullCustomizer: () -> Unit,
    onConnectOpenVpn: (OpenSourceVpnProvider, String, String) -> Unit = { _, _, _ -> },
    onDisconnectOpenVpn: () -> Unit = {},
    onVpnBookPasswordChange: (String) -> Unit = {}
) {
    val bg = if (isDark) Color(0xFF0A101D) else Color(0xFFF4F7FB)
    val cardBg = if (isDark) Color(0xFF121C30) else Color.White
    val textColor = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val subColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)
    val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
    var easterEggTaps by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(bg),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Settings", style = MaterialTheme.typography.headlineSmall, color = textColor)
                OutlinedButton(onClick = onOpenFullCustomizer) {
                    Text("Full Lab", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Open-Source VPN & Private Network inside Virtual Android
        item {
            OpenSourceVpnControlPanel(
                accent = accent,
                isDark = isDark,
                compact = false,
                defaultCountryCode = "AUTO",
                onConnectOpenVpn = onConnectOpenVpn,
                onDisconnectOpenVpn = onDisconnectOpenVpn,
                onVpnBookPasswordChange = onVpnBookPasswordChange
            )
        }

        // Storage live customizer inside the Virtual Android
        item {
            SettingsSectionCard(
                title = "Storage (${vm.storageQuotaGb} GB)",
                icon = Icons.Default.SdStorage,
                accent = accent,
                cardBg = cardBg,
                textColor = textColor
            ) {
                if (storageBreakdown != null) {
                    SegmentedStorageBar(breakdown = storageBreakdown, accent = accent)
                    Text(
                        text = "${String.format(Locale.US, "%.2f", storageBreakdown.totalUsedMb / 1024f)} GB used of ${vm.storageQuotaGb} GB",
                        style = MaterialTheme.typography.labelSmall,
                        color = subColor
                    )
                }
                Slider(
                    value = vm.storageQuotaGb.toFloat(),
                    onValueChange = { raw ->
                        val gb = ((raw / 4f).roundToInt() * 4).coerceIn(4, 256)
                        onUpdateVm(vm.copy(storageQuotaGb = gb))
                    },
                    valueRange = 4f..256f,
                    colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                )
                OutlinedButton(onClick = onClearCache, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Free Up Virtual Cache")
                }
            }
        }

        // Device Brand, Model & Android 5-16 OS
        item {
            SettingsSectionCard(
                title = "Brand & Android OS (5 – 16)",
                icon = Icons.Default.Devices,
                accent = accent,
                cardBg = cardBg,
                textColor = textColor
            ) {
                Text("Company / Brand", style = MaterialTheme.typography.labelMedium, color = subColor)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DeviceBrandCatalog.brands.forEach { preset ->
                        FilterChip(
                            selected = vm.manufacturer.equals(preset.brand, ignoreCase = true),
                            onClick = {
                                val firstModel = preset.models.first()
                                onUpdateVm(
                                    vm.copy(
                                        manufacturer = preset.brand,
                                        osSkinName = preset.osSkin,
                                        socChipset = preset.socChipset,
                                        gpuVendor = preset.gpuVendor,
                                        gpuRenderer = preset.gpuRenderer,
                                        deviceModel = firstModel.first,
                                        deviceModelCode = firstModel.second
                                    )
                                )
                            },
                            label = { Text(preset.brand, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                val activeBrandPreset = DeviceBrandCatalog.brands.find { it.brand.equals(vm.manufacturer, ignoreCase = true) }
                if (activeBrandPreset != null) {
                    Text("${activeBrandPreset.brand} Models", style = MaterialTheme.typography.labelMedium, color = subColor)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        activeBrandPreset.models.forEach { (modelName, modelCode) ->
                            FilterChip(
                                selected = vm.deviceModelCode == modelCode,
                                onClick = {
                                    onUpdateVm(vm.copy(deviceModel = modelName, deviceModelCode = modelCode))
                                },
                                label = { Text(modelName, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = vm.manufacturer,
                        onValueChange = { onUpdateVm(vm.copy(manufacturer = it)) },
                        label = { Text("Custom Brand") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = vm.deviceModelCode,
                        onValueChange = { onUpdateVm(vm.copy(deviceModelCode = it)) },
                        label = { Text("Model Code") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Android Version", style = MaterialTheme.typography.labelMedium, color = subColor)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    VirtualAndroidVersion.entries.forEach { ver ->
                        FilterChip(
                            selected = vm.androidVersionApi == ver.apiLevel,
                            onClick = {
                                onUpdateVm(
                                    vm.copy(
                                        androidVersionApi = ver.apiLevel,
                                        buildNumber = "${ver.buildPrefix}.${20 + (vm.id % 70)}.001"
                                    )
                                )
                            },
                            label = { Text(ver.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Apply Identity in Browsers", style = MaterialTheme.typography.bodyMedium, color = textColor)
                        Text("Spoofs UA, Client Hints, Screen & WebGL", style = MaterialTheme.typography.labelSmall, color = subColor)
                    }
                    Switch(
                        checked = vm.browserSpoofEnabled,
                        onCheckedChange = { onUpdateVm(vm.copy(browserSpoofEnabled = it)) }
                    )
                }
            }
        }

        // Google Play Services (GMS Core) & Play Store
        item {
            SettingsSectionCard(
                title = "Google & Play Services (GMS)",
                icon = Icons.Default.Shield,
                accent = accent,
                cardBg = cardBg,
                textColor = textColor
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable Google Play Services", style = MaterialTheme.typography.bodyMedium, color = textColor)
                        Text(
                            if (vm.gmsEnabled) "GMS v${vm.gmsVersionName} · Store v${vm.playStoreVersion}" else "MicroG / GMS disabled",
                            style = MaterialTheme.typography.labelSmall,
                            color = subColor
                        )
                    }
                    Switch(
                        checked = vm.gmsEnabled,
                        onCheckedChange = { onUpdateVm(vm.copy(gmsEnabled = it)) }
                    )
                }

                Text("GMS Core Release (2018 – 2026)", style = MaterialTheme.typography.labelMedium, color = subColor)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                            label = { Text("${preset.versionName} (${preset.releaseYear.substringBefore(" ")})", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Text("Google Play Store Version (2018 – 2026)", style = MaterialTheme.typography.labelMedium, color = subColor)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PlayStoreVersionPreset.entries.forEach { ps ->
                        FilterChip(
                            selected = vm.playStoreVersion == ps.versionName,
                            onClick = { onUpdateVm(vm.copy(playStoreVersion = ps.versionName)) },
                            label = { Text("${ps.releaseYear.substringBefore(" ")} · ${ps.versionName}", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("GSF Android ID", style = MaterialTheme.typography.labelMedium, color = subColor)
                        Text(vm.gsfId, style = MaterialTheme.typography.labelLarge, color = accent)
                    }
                    OutlinedButton(onClick = { onUpdateVm(vm.copy(gsfId = VirtualIdentityCatalog.generateGsfIdHex())) }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New ID", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // Display & DPI
        item {
            SettingsSectionCard(
                title = "Display & DPI",
                icon = Icons.Default.DisplaySettings,
                accent = accent,
                cardBg = cardBg,
                textColor = textColor
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Virtual DPI Density", style = MaterialTheme.typography.bodyMedium, color = textColor)
                    Text("${vm.dpiScale} dpi", style = MaterialTheme.typography.labelMedium, color = accent)
                }
                Slider(
                    value = vm.dpiScale.toFloat(),
                    onValueChange = { onUpdateVm(vm.copy(dpiScale = ((it / 20f).roundToInt() * 20).coerceIn(240, 560))) },
                    valueRange = 240f..560f,
                    colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Dark Theme", style = MaterialTheme.typography.bodyMedium, color = textColor)
                    Switch(checked = vm.forceDarkMode, onCheckedChange = { onUpdateVm(vm.copy(forceDarkMode = it)) })
                }
            }
        }

        // Wallpaper & Launcher
        item {
            SettingsSectionCard(
                title = "Wallpaper & Style",
                icon = Icons.Default.Palette,
                accent = accent,
                cardBg = cardBg,
                textColor = textColor
            ) {
                Text("Wallpaper", style = MaterialTheme.typography.labelMedium, color = subColor)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        WallpaperOption.CYBER_AURORA,
                        WallpaperOption.MINIMAL_GRID,
                        WallpaperOption.NEON_CIRCUIT
                    ).forEach { w ->
                        FilterChip(
                            selected = vm.wallpaperKey == w.key,
                            onClick = { onUpdateVm(vm.copy(wallpaperKey = w.key)) },
                            label = { Text(w.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Text("Accent", style = MaterialTheme.typography.labelMedium, color = subColor)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AccentPaletteOption.entries.forEach { a ->
                        FilterChip(
                            selected = vm.accentColorKey == a.key,
                            onClick = { onUpdateVm(vm.copy(accentColorKey = a.key)) },
                            label = { Text(a.label.substringAfter(" "), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Text("Icon Shape & Nav", style = MaterialTheme.typography.labelMedium, color = subColor)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconShapeOption.entries.forEach { s ->
                        FilterChip(
                            selected = vm.iconShapeKey == s.key,
                            onClick = { onUpdateVm(vm.copy(iconShapeKey = s.key)) },
                            label = { Text(s.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NavStyleOption.entries.forEach { n ->
                        FilterChip(
                            selected = vm.navStyleKey == n.key,
                            onClick = { onUpdateVm(vm.copy(navStyleKey = n.key)) },
                            label = { Text(n.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        // Developer Options
        item {
            SettingsSectionCard(
                title = "Developer Options",
                icon = Icons.Default.DeveloperMode,
                accent = accent,
                cardBg = cardBg,
                textColor = textColor
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Virtual Root (su)", style = MaterialTheme.typography.bodyMedium, color = textColor)
                    Switch(checked = vm.virtualRootEnabled, onCheckedChange = { onUpdateVm(vm.copy(virtualRootEnabled = it)) })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("FPS & RAM HUD", style = MaterialTheme.typography.bodyMedium, color = textColor)
                    Switch(checked = vm.showFpsHud, onCheckedChange = { onUpdateVm(vm.copy(showFpsHud = it)) })
                }
            }
        }

        // About Virtual Phone
        item {
            SettingsSectionCard(
                title = "About Virtual Phone",
                icon = Icons.Default.Android,
                accent = accent,
                cardBg = cardBg,
                textColor = textColor
            ) {
                AboutRow("Device Name", vm.name, textColor, subColor)
                AboutRow("Brand & Model", "${vm.manufacturer} ${vm.deviceModel} (${vm.deviceModelCode})", textColor, subColor)
                AboutRow("OS Skin", vm.osSkinName, textColor, subColor)
                AboutRow("Android Version", "${androidVer.label} (API ${androidVer.apiLevel})", textColor, subColor, modifier = Modifier.clickable { easterEggTaps++ })
                AboutRow("Processor / GPU", "${vm.socChipset} · ${vm.gpuRenderer}", textColor, subColor)
                AboutRow("RAM / vCPU", "${vm.ramGb} GB RAM · ${vm.cpuCores} Cores", textColor, subColor)
                AboutRow("GMS Core", if (vm.gmsEnabled) "${vm.gmsVersionName} (${vm.gmsVersionCode})" else "Disabled", textColor, subColor)
                AboutRow("Play Store", vm.playStoreVersion, textColor, subColor)
                AboutRow("GSF Android ID", vm.gsfId, textColor, subColor)
                AboutRow("Build Number", vm.buildNumber, textColor, subColor)
                if (easterEggTaps >= 3) {
                    Text(
                        text = "Android ${androidVer.label} Easter Egg Unlocked — Running Smoothly on DroidSpace!",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    cardBg: Color,
    textColor: Color,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, color = textColor)
            }
            content()
        }
    }
}

@Composable
private fun AboutRow(
    label: String,
    value: String,
    textColor: Color,
    subColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = subColor)
        Text(value, style = MaterialTheme.typography.labelMedium, color = textColor)
    }
}
