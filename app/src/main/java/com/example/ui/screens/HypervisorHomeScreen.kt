package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewQuilt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.StorageBreakdown
import com.example.data.db.VirtualDeviceEntity
import com.example.model.AccentPaletteOption
import com.example.model.SmoothnessMode
import com.example.model.VirtualAndroidVersion
import com.example.model.VmPresetTemplate
import com.example.viewmodel.DroidSpaceUiState
import java.util.Locale

@Composable
fun HypervisorHomeScreen(
    uiState: DroidSpaceUiState,
    calculateStorage: (VirtualDeviceEntity) -> StorageBreakdown,
    onBootVm: (Long) -> Unit,
    onQuickLaunchMulti: (Int) -> Unit,
    onBootMultiVms: (List<Long>) -> Unit,
    onCustomizeVm: (Long) -> Unit,
    onCloneVm: (VirtualDeviceEntity) -> Unit,
    onDeleteVm: (VirtualDeviceEntity) -> Unit,
    onCreateVm: (VmPresetTemplate, String, Int, Int, Int, String, String, String, String, String, String, String) -> Unit,
    onToggleHostDark: (Boolean) -> Unit,
    onToggleFastBoot: (Boolean) -> Unit,
    onToggleAutoBoot: (Boolean) -> Unit
) {
    var showCreateSheet by remember { mutableStateOf(false) }
    var showMultiPicker by remember { mutableStateOf(false) }
    var vmPendingDelete by remember { mutableStateOf<VirtualDeviceEntity?>(null) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateSheet = true },
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag("create_vm_fab"),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(Icons.Default.Add, contentDescription = "Create Virtual Android") },
                text = { Text("New Virtual OS", style = MaterialTheme.typography.labelLarge) }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(
                    top = 0.dp,
                    bottom = 112.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    HypervisorHeroHeader(
                        uiState = uiState,
                        onToggleHostDark = onToggleHostDark,
                        onToggleFastBoot = onToggleFastBoot,
                        onToggleAutoBoot = onToggleAutoBoot
                    )
                }

                item {
                    HostTelemetryStrip(uiState = uiState)
                }

                item {
                    MultiDeviceSyncCard(
                        deviceCount = uiState.devices.size,
                        onLaunch2x = { onQuickLaunchMulti(2) },
                        onLaunch3x = { onQuickLaunchMulti(3) },
                        onOpenPicker = { showMultiPicker = true }
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Virtual Androids (${uiState.devices.size})",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Local Sandboxed Engine",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                if (uiState.devices.isEmpty()) {
                    item {
                        EmptyVmCard(onCreateClick = { showCreateSheet = true })
                    }
                } else {
                    items(uiState.devices, key = { it.id }) { vm ->
                        VmInstanceCard(
                            vm = vm,
                            storage = calculateStorage(vm),
                            canDelete = uiState.devices.size > 1,
                            onBoot = { onBootVm(vm.id) },
                            onCustomize = { onCustomizeVm(vm.id) },
                            onClone = { onCloneVm(vm) },
                            onDelete = { vmPendingDelete = vm }
                        )
                    }
                }
            }
        }
    }

    if (showCreateSheet) {
        CreateVmDialog(
            onDismiss = { showCreateSheet = false },
            onCreate = { template, name, storageGb, ramGb, api, brand, model, modelCode, skin, soc, gpuVendor, gpuRenderer ->
                showCreateSheet = false
                onCreateVm(template, name, storageGb, ramGb, api, brand, model, modelCode, skin, soc, gpuVendor, gpuRenderer)
            }
        )
    }

    if (showMultiPicker) {
        val selectedIds = remember(uiState.devices) {
            mutableStateListOf<Long>().apply { addAll(uiState.devices.take(2).map { it.id }) }
        }
        AlertDialog(
            onDismissRequest = { showMultiPicker = false },
            title = { Text("Run Multiple Devices + Sync") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Pick devices to boot simultaneously. Actions in any one device will automatically mirror to all selected devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    uiState.devices.forEach { dev ->
                        val checked = dev.id in selectedIds
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    if (isChecked) {
                                        if (selectedIds.size < 6) selectedIds.add(dev.id)
                                    } else {
                                        selectedIds.remove(dev.id)
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${dev.manufacturer} ${dev.deviceModel} · ${VirtualAndroidVersion.fromApi(dev.androidVersionApi).label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (uiState.devices.size < 2) {
                        OutlinedButton(
                            onClick = {
                                showMultiPicker = false
                                onQuickLaunchMulti(2)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Auto-Create 2nd Device & Run Both")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedIds.isNotEmpty(),
                    onClick = {
                        showMultiPicker = false
                        onBootMultiVms(selectedIds.toList())
                    },
                    modifier = Modifier.testTag("confirm_multi_boot_btn")
                ) {
                    Text("Boot (${selectedIds.size}) Sync")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMultiPicker = false }) { Text("Cancel") }
            }
        )
    }

    vmPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { vmPendingDelete = null },
            title = { Text("Delete ${target.name}?") },
            text = {
                Text("This permanently removes the virtual Android instance, its custom partitions, and its sandboxed files.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteVm(target)
                        vmPendingDelete = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { vmPendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun MultiDeviceSyncCard(
    deviceCount: Int,
    onLaunch2x: () -> Unit,
    onLaunch3x: () -> Unit,
    onOpenPicker: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Sync, contentDescription = "Multi-Device Sync", tint = MaterialTheme.colorScheme.primary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Multi-Device Sync Space", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Run multiple Androids simultaneously — work in 1 and mirror across all",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onLaunch2x,
                    modifier = Modifier.weight(1f).testTag("launch_2x_sync_btn")
                ) {
                    Icon(Icons.Default.ViewQuilt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Run 2x Sync", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onLaunch3x,
                    modifier = Modifier.weight(1f).testTag("launch_3x_sync_btn")
                ) {
                    Text("Run 3x", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onOpenPicker,
                    modifier = Modifier.weight(1f).testTag("pick_multi_vm_btn")
                ) {
                    Text(if (deviceCount > 1) "Pick ($deviceCount)" else "Pick", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun HypervisorHeroHeader(
    uiState: DroidSpaceUiState,
    onToggleHostDark: (Boolean) -> Unit,
    onToggleFastBoot: (Boolean) -> Unit,
    onToggleAutoBoot: (Boolean) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(228.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_lab_hero),
            contentDescription = "DroidSpace Hypervisor banner",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.45f),
                            MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "DROIDSPACE",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Virtual Android Lab",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                }
                IconButton(
                    onClick = { onToggleHostDark(!uiState.hostPrefs.hostDarkTheme) },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .testTag("toggle_host_theme_button")
                ) {
                    Icon(
                        imageVector = if (uiState.hostPrefs.hostDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = "Toggle host theme",
                        tint = Color.White
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = uiState.hostInfo.recommendedSmoothness.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                FilterChip(
                    selected = uiState.hostPrefs.fastBootEnabled,
                    onClick = { onToggleFastBoot(!uiState.hostPrefs.fastBootEnabled) },
                    label = { Text("Instant Boot", style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("fast_boot_chip")
                )

                FilterChip(
                    selected = uiState.hostPrefs.autoBootLastVm,
                    onClick = { onToggleAutoBoot(!uiState.hostPrefs.autoBootLastVm) },
                    label = { Text("Auto-Boot Space", style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier.testTag("auto_boot_chip")
                )
            }
        }
    }
}

@Composable
private fun HostTelemetryStrip(uiState: DroidSpaceUiState) {
    val host = uiState.hostInfo
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Host: ${host.hostModel}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Android ${host.hostAndroidVersion} · ${host.primaryAbi}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SpecMiniPill(
                    icon = Icons.Default.Memory,
                    label = "${String.format(Locale.US, "%.1f", host.totalRamMb / 1024f)} GB Host RAM",
                    modifier = Modifier.weight(1f)
                )
                SpecMiniPill(
                    icon = Icons.Default.SdStorage,
                    label = "${String.format(Locale.US, "%.0f", host.freeStorageGb)} GB Free",
                    modifier = Modifier.weight(1f)
                )
                SpecMiniPill(
                    icon = Icons.Default.Settings,
                    label = "${host.cpuCores} Cores",
                    modifier = Modifier.weight(0.8f)
                )
            }
        }
    }
}

@Composable
private fun SpecMiniPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VmInstanceCard(
    vm: VirtualDeviceEntity,
    storage: StorageBreakdown,
    canDelete: Boolean,
    onBoot: () -> Unit,
    onCustomize: () -> Unit,
    onClone: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = AccentPaletteOption.fromKey(vm.accentColorKey).color
    val androidVer = VirtualAndroidVersion.fromApi(vm.androidVersionApi)
    val smoothness = SmoothnessMode.fromKey(vm.smoothnessModeKey)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("vm_card_${vm.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Smartphone,
                            contentDescription = "Virtual phone icon",
                            tint = accent,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column {
                        Text(
                            text = vm.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${androidVer.label} · ${vm.manufacturer} ${vm.deviceModel}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row {
                    IconButton(
                        onClick = onClone,
                        modifier = Modifier.size(48.dp).testTag("clone_vm_button_${vm.id}")
                    ) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "Clone Virtual Android",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (canDelete) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(48.dp).testTag("delete_vm_button_${vm.id}")
                        ) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = "Delete Virtual Android",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Hardware Specs Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpecTagChip("${vm.storageQuotaGb} GB Disk", accent)
                SpecTagChip("${vm.ramGb} GB RAM", MaterialTheme.colorScheme.secondary)
                SpecTagChip("${vm.cpuCores} vCPU", MaterialTheme.colorScheme.tertiary)
                SpecTagChip("${vm.dpiScale} DPI", MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // Storage Allocation Bar
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Virtual Storage (${String.format(Locale.US, "%.1f", storage.totalUsedMb / 1024f)} / ${vm.storageQuotaGb} GB)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = smoothness.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }
                SegmentedStorageBar(breakdown = storage, accent = accent)
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCustomize,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("customize_vm_button_${vm.id}"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Customize")
                }

                Button(
                    onClick = onBoot,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp)
                        .testTag("boot_vm_button_${vm.id}"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color(0xFF061018)
                    )
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Boot OS", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SpecTagChip(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.13f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun SegmentedStorageBar(
    breakdown: StorageBreakdown,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val total = breakdown.totalQuotaMb.coerceAtLeast(1f)
    val sysW = (breakdown.systemMb / total).coerceAtLeast(0.03f)
    val appsW = (breakdown.appsMb / total).coerceAtLeast(0.02f)
    val mediaW = (breakdown.mediaAndDocsMb / total).coerceAtLeast(0.02f)
    val cacheW = (breakdown.cacheMb / total).coerceAtLeast(0.01f)
    val freeW = (1f - (sysW + appsW + mediaW + cacheW)).coerceAtLeast(0.02f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(modifier = Modifier.weight(sysW).fillMaxSize().background(accent))
        Box(modifier = Modifier.weight(appsW).fillMaxSize().background(MaterialTheme.colorScheme.secondary))
        Box(modifier = Modifier.weight(mediaW).fillMaxSize().background(MaterialTheme.colorScheme.tertiary))
        Box(modifier = Modifier.weight(cacheW).fillMaxSize().background(Color(0xFFFBBF24)))
        Box(modifier = Modifier.weight(freeW).fillMaxSize().background(Color.Transparent))
    }
}

@Composable
private fun EmptyVmCard(onCreateClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                Icons.Default.Smartphone,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text("No Virtual Androids Yet", style = MaterialTheme.typography.titleLarge)
            Text(
                "Create a custom virtual Android with tailored storage, RAM, DPI, and system settings.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onCreateClick) {
                Text("Create First Virtual OS")
            }
        }
    }
}
