package com.example.ui.virtualapps

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.VirtualDeviceEntity
import com.example.model.GmsVersionPreset
import com.example.model.PlayStoreVersionPreset
import com.example.model.VirtualAndroidVersion
import com.example.model.VirtualIdentityCatalog

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayStoreAndGmsVersionsTab(
    vm: VirtualDeviceEntity,
    accent: Color,
    isDark: Boolean,
    cardBg: Color,
    textColor: Color,
    subColor: Color,
    onUpdateVm: (VirtualDeviceEntity) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val activeGms = GmsVersionPreset.fromVersionName(vm.gmsVersionName)
    val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
    var showCustomGmsDialog by remember { mutableStateOf(false) }
    var showCustomStoreDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                            Icon(Icons.Default.Shield, contentDescription = null, tint = Color(0xFF4285F4))
                            Column {
                                Text(
                                    "Google Play Services (GMS Core)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = textColor,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (vm.gmsEnabled) {
                                        "v${vm.gmsVersionName} (${activeGms.releaseYear})"
                                    } else {
                                        "Disabled on this VM"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (vm.gmsEnabled) Color(0xFF34D399) else Color(0xFFFB7185)
                                )
                            }
                        }
                        Switch(
                            checked = vm.gmsEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateVm(vm.copy(gmsEnabled = enabled))
                                onShowMessage(if (enabled) "Google Play Services enabled" else "Google Play Services disabled")
                            },
                            modifier = Modifier.testTag("play_store_gms_switch")
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDark) Color(0xFF0C1424) else Color(0xFFEFF4FA),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "GMS Core: v${vm.gmsVersionName} (Code ${vm.gmsVersionCode})",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Google Play Store: v${vm.playStoreVersion} · GSF ID: ${vm.gsfId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = subColor
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val newGsf = VirtualIdentityCatalog.generateGsfIdHex()
                                onUpdateVm(vm.copy(gsfId = newGsf))
                                onShowMessage("Generated new GSF ID: $newGsf")
                            },
                            modifier = Modifier.weight(1f).testTag("play_store_new_gsf_btn")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New GSF ID", style = MaterialTheme.typography.labelSmall)
                        }
                        Button(
                            onClick = {
                                val rec = GmsVersionPreset.recommendedForApi(vm.androidVersionApi)
                                onUpdateVm(
                                    vm.copy(
                                        gmsEnabled = true,
                                        gmsVersionName = rec.versionName,
                                        gmsVersionCode = rec.versionCode,
                                        playStoreVersion = rec.playStoreVersion
                                    )
                                )
                                onShowMessage("Matched GMS ${rec.versionName} & Store ${rec.playStoreVersion} for ${androidVer.label}")
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061018)),
                            modifier = Modifier.weight(1f).testTag("play_store_auto_gms_btn")
                        ) {
                            Text("Match ${androidVer.label}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Google Play Store (com.android.vending) Independent Version Switcher (2018 - 2026)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                            Icon(Icons.Default.Storefront, contentDescription = null, tint = Color(0xFF34D399))
                            Column {
                                Text(
                                    "Google Play Store Version (2018–2026)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor
                                )
                                Text(
                                    "Active: com.android.vending v${vm.playStoreVersion}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF34D399)
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { showCustomStoreDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("custom_play_store_version_btn")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Custom Play Store Version", modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Custom", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PlayStoreVersionPreset.entries.forEach { ps ->
                            val selected = vm.playStoreVersion == ps.versionName
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onUpdateVm(vm.copy(playStoreVersion = ps.versionName))
                                    onShowMessage("Play Store switched to v${ps.versionName} (${ps.releaseYear})")
                                },
                                label = {
                                    Text(
                                        text = "${ps.releaseYear.substringBefore(" ")} · v${ps.versionName}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag("play_store_ver_${ps.key.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Google Play Services (2018 – 2026)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = textColor
                )
                OutlinedButton(
                    onClick = { showCustomGmsDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.testTag("custom_gms_version_btn")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Custom GMS Version", modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Custom GMS", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        items(GmsVersionPreset.entries, key = { it.key }) { preset ->
            val isSelected = vm.gmsVersionName == preset.versionName && vm.gmsEnabled
            Surface(
                onClick = {
                    onUpdateVm(
                        vm.copy(
                            gmsEnabled = true,
                            gmsVersionName = preset.versionName,
                            gmsVersionCode = preset.versionCode,
                            playStoreVersion = preset.playStoreVersion
                        )
                    )
                    onShowMessage("Switched to GMS v${preset.versionName} & Store v${preset.playStoreVersion} (${preset.releaseYear})")
                },
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) accent.copy(alpha = 0.16f) else cardBg,
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) accent else Color.White.copy(alpha = 0.08f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gms_preset_${preset.key.lowercase()}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RadioButton(selected = isSelected, onClick = null)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "GMS v${preset.versionName} · ${preset.releaseYear}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) accent else textColor
                        )
                        Text(
                            text = "${preset.supportedApiRange} · Play Store v${preset.playStoreVersion} · Code ${preset.versionCode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = subColor
                        )
                    }
                }
            }
        }
    }

    if (showCustomGmsDialog) {
        var verNameInput by remember { mutableStateOf(vm.gmsVersionName) }
        var verCodeInput by remember { mutableStateOf(vm.gmsVersionCode.toString()) }
        AlertDialog(
            onDismissRequest = { showCustomGmsDialog = false },
            title = { Text("Custom GMS Core Version") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter any Google Play Services version from 2018–2026 (e.g. 14.7.99, 19.8.31, 25.08.33).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = verNameInput,
                        onValueChange = { verNameInput = it },
                        label = { Text("GMS Version Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = verCodeInput,
                        onValueChange = { verCodeInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("GMS Version Code") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanVer = verNameInput.trim().ifBlank { vm.gmsVersionName }
                        val cleanCode = verCodeInput.trim().toLongOrNull() ?: vm.gmsVersionCode
                        onUpdateVm(
                            vm.copy(
                                gmsEnabled = true,
                                gmsVersionName = cleanVer,
                                gmsVersionCode = cleanCode
                            )
                        )
                        showCustomGmsDialog = false
                        onShowMessage("Custom GMS v$cleanVer applied")
                    }
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomGmsDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCustomStoreDialog) {
        var storeVerInput by remember { mutableStateOf(vm.playStoreVersion) }
        AlertDialog(
            onDismissRequest = { showCustomStoreDialog = false },
            title = { Text("Custom Google Play Store Version") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter any Google Play Store version (e.g. 12.9.12-all, 28.4.12-21, 49.4.21-31).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = storeVerInput,
                        onValueChange = { storeVerInput = it },
                        label = { Text("Play Store Version") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanStore = storeVerInput.trim().ifBlank { vm.playStoreVersion }
                        onUpdateVm(vm.copy(playStoreVersion = cleanStore))
                        showCustomStoreDialog = false
                        onShowMessage("Play Store v$cleanStore applied")
                    }
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomStoreDialog = false }) { Text("Cancel") }
            }
        )
    }
}
