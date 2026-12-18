package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.StorageBreakdown
import com.example.data.db.VirtualDeviceEntity
import com.example.model.VirtualIdentityCatalog
import com.example.network.SystemVpnStateHolder
import com.example.viewmodel.RuntimeOsState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

@Composable
fun VirtualLockScreenOverlay(
    vm: VirtualDeviceEntity,
    accent: Color,
    onUnlock: () -> Unit
) {
    val geo = remember(vm.id, vm.personaCountry, vm.personaCity) {
        VirtualIdentityCatalog.resolveGeoTimezone(vm)
    }
    val clockText = remember(geo.timeZoneId) {
        SimpleDateFormat("HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone(geo.timeZoneId)
        }.format(Date())
    }
    val dateText = remember(geo.timeZoneId) {
        SimpleDateFormat("EEEE, MMMM d", Locale.US).apply {
            timeZone = TimeZone.getTimeZone(geo.timeZoneId)
        }.format(Date())
    }
    var enteredPin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8040812))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 28.dp)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.height(10.dp))
                Text(clockText, style = MaterialTheme.typography.displaySmall, color = Color.White)
                Text(dateText, style = MaterialTheme.typography.bodyLarge, color = Color(0xFFCBD5E1))
                Spacer(Modifier.height(6.dp))
                Text(
                    "${vm.name} · ${geo.city}, ${geo.country.code} (${geo.gmtLabel})",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent
                )
            }

            if (vm.virtualPin.isNotBlank()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (pinError) "Incorrect PIN — try again" else "Enter Virtual PIN",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (pinError) Color(0xFFFB7185) else Color.White
                    )
                    Text(
                        text = "•".repeat(enteredPin.length).ifEmpty { "____" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = accent
                    )
                    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK"))
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { key ->
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(if (key == "OK") accent else Color(0xFF162138))
                                        .clickable {
                                            pinError = false
                                            when (key) {
                                                "⌫" -> if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1)
                                                "OK" -> {
                                                    if (enteredPin == vm.virtualPin) {
                                                        onUnlock()
                                                    } else {
                                                        pinError = true
                                                        enteredPin = ""
                                                    }
                                                }
                                                else -> if (enteredPin.length < 6) {
                                                    val next = enteredPin + key
                                                    enteredPin = next
                                                    if (next == vm.virtualPin) onUnlock()
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = key,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (key == "OK") Color(0xFF061018) else Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(bottom = 24.dp)
                ) {
                    Button(
                        onClick = onUnlock,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061018)),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("virtual_unlock_button")
                    ) {
                        Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Unlock Virtual Android", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun VirtualQuickSettingsOverlay(
    vm: VirtualDeviceEntity,
    runtime: RuntimeOsState,
    storage: StorageBreakdown?,
    accent: Color,
    onDismiss: () -> Unit,
    onToggleWifi: () -> Unit,
    onToggleData: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onBrightnessChange: (Int) -> Unit,
    onLockDevice: () -> Unit,
    onOpenCustomizer: () -> Unit,
    onReboot: () -> Unit,
    onToggleOpenVpn: () -> Unit = {}
) {
    val systemVpn by SystemVpnStateHolder.state.collectAsStateWithLifecycle()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8040812))
            .clickable(onClick = onDismiss)
            .padding(14.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false) {},
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Quick Control Center", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close Quick Settings", tint = Color(0xFF94A3B8))
                    }
                }

                // Brightness slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.BrightnessHigh, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    Slider(
                        value = vm.brightnessPercent.toFloat(),
                        onValueChange = { onBrightnessChange(it.roundToInt().coerceIn(25, 100)) },
                        valueRange = 25f..100f,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                        modifier = Modifier.weight(1f)
                    )
                    Text("${vm.brightnessPercent}%", style = MaterialTheme.typography.labelSmall, color = Color.White)
                }

                // Quick Tiles
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickTile(
                        icon = if (runtime.virtualWifiOn) Icons.Default.Wifi else Icons.Default.WifiOff,
                        label = "Wi-Fi",
                        active = runtime.virtualWifiOn,
                        accent = accent,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleWifi
                    )
                    QuickTile(
                        icon = Icons.Default.SignalCellularAlt,
                        label = "5G Data",
                        active = runtime.virtualMobileDataOn,
                        accent = accent,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleData
                    )
                    QuickTile(
                        icon = Icons.Default.DarkMode,
                        label = "Dark UI",
                        active = vm.forceDarkMode,
                        accent = accent,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleDarkMode
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickTile(
                        icon = Icons.Default.VpnLock,
                        label = when {
                            systemVpn.isConnected -> systemVpn.countryCode.ifBlank { "VPN On" }
                            systemVpn.isConnecting -> "Sync..."
                            else -> "Open VPN"
                        },
                        active = systemVpn.isConnected || systemVpn.isConnecting,
                        accent = if (systemVpn.isConnected) Color(0xFF34D399) else accent,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleOpenVpn
                    )
                    QuickTile(
                        icon = Icons.Default.Lock,
                        label = "Lock",
                        active = false,
                        accent = accent,
                        modifier = Modifier.weight(1f),
                        onClick = onLockDevice
                    )
                    QuickTile(
                        icon = Icons.Default.Tune,
                        label = "Customize",
                        active = false,
                        accent = accent,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            onOpenCustomizer()
                        }
                    )
                    QuickTile(
                        icon = Icons.Default.Refresh,
                        label = "Reboot",
                        active = false,
                        accent = accent,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            onReboot()
                        }
                    )
                }

                if (storage != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Space Storage: ${String.format(Locale.US, "%.1f", storage.totalUsedMb / 1024f)} / ${vm.storageQuotaGb} GB",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8)
                        )
                        SegmentedStorageBar(breakdown = storage, accent = accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = if (active) accent else Color(0xFF19243B)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) Color(0xFF061018) else Color.White,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) Color(0xFF061018) else Color.White
            )
        }
    }
}
