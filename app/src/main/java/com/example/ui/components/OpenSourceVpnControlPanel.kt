package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.network.BackgroundProxyPingPool
import com.example.network.OpenSourceVpnProvider
import com.example.network.SystemVpnPhase
import com.example.network.SystemVpnStateHolder
import com.example.network.VmProxyHealthService

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpenSourceVpnControlPanel(
    accent: Color,
    isDark: Boolean = true,
    compact: Boolean = false,
    defaultCountryCode: String = "AUTO",
    onConnectOpenVpn: (OpenSourceVpnProvider, String, String) -> Unit,
    onDisconnectOpenVpn: () -> Unit,
    onVpnBookPasswordChange: (String) -> Unit = {}
) {
    val vpnState by SystemVpnStateHolder.state.collectAsStateWithLifecycle()
    val poolState by BackgroundProxyPingPool.state.collectAsStateWithLifecycle()
    var selectedProvider by remember(vpnState.provider) { mutableStateOf(vpnState.provider) }
    val normalizedDefaultCountry = remember(defaultCountryCode) {
        VmProxyHealthService.normalizeCountryIso(defaultCountryCode).ifBlank { "AUTO" }
    }
    var selectedCountry by remember(normalizedDefaultCountry) {
        mutableStateOf(
            vpnState.requestedCountryCode.takeIf { it.isNotBlank() && it != "AUTO" } ?: normalizedDefaultCountry
        )
    }
    var vpnBookPass by remember(vpnState.vpnBookPasswordInput) {
        mutableStateOf(vpnState.vpnBookPasswordInput)
    }

    val panelBg = if (isDark) Color(0xFF0E1729) else Color(0xFFF1F5F9)
    val subColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)
    val statusColor = when (vpnState.phase) {
        SystemVpnPhase.CONNECTED -> Color(0xFF34D399)
        SystemVpnPhase.CONNECTING -> Color(0xFF38BDF8)
        SystemVpnPhase.ERROR -> Color(0xFFFB7185)
        SystemVpnPhase.DISCONNECTED -> Color(0xFF94A3B8)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = panelBg,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(if (compact) 12.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Live Tunnel Status Banner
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
                    Icon(
                        imageVector = if (vpnState.isConnected) Icons.Default.CloudDone else Icons.Default.VpnLock,
                        contentDescription = "Open Source VPN Status",
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                vpnState.isConnected ->
                                    "${vpnState.provider.shortLabel} · ${vpnState.countryCode.ifBlank { "VPN" }} · ${vpnState.exitIp}"
                                vpnState.isConnecting -> "Connecting ${vpnState.provider.shortLabel}..."
                                vpnState.phase == SystemVpnPhase.ERROR -> "Tunnel Retry Needed"
                                else -> "10 Open-Source VPN Engines (WARP, Riseup, Calyx, VPN Gate +6)"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = vpnState.statusDetail,
                            style = MaterialTheme.typography.labelSmall,
                            color = subColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (vpnState.isConnecting) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().clip(CircleShape),
                    color = Color(0xFF38BDF8)
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF0B1322),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (poolState.totalLiveNodes > 0) Color(0xFF34D399).copy(alpha = 0.4f) else Color(0xFF38BDF8).copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth().testTag("background_ping_pool_banner")
            ) {
                Text(
                    text = if (poolState.totalLiveNodes > 0) {
                        "Instant Warm Pool: ${poolState.summaryBadgeText()}"
                    } else {
                        "Warm Pool: ${poolState.summaryBadgeText()}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (poolState.totalLiveNodes > 0) Color(0xFF34D399) else Color(0xFF38BDF8),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }

            // Provider Picker (Auto-10 + 10 Individual Open-Source Providers)
            Text(
                text = "Open-Source VPN Engine (10 Providers + Auto-10)",
                style = MaterialTheme.typography.labelMedium,
                color = subColor
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OpenSourceVpnProvider.entries.forEach { provider ->
                    FilterChip(
                        selected = selectedProvider == provider,
                        onClick = { selectedProvider = provider },
                        label = {
                            Text(
                                text = "${provider.shortLabel} (${provider.protocolBadge.substringBefore(" ")})",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag("open_vpn_provider_${provider.key.lowercase()}")
                    )
                }
            }

            // Preferred Country Picker + Strict Country Lock
            if (selectedProvider != OpenSourceVpnProvider.CLOUDFLARE_WARP) {
                Text(
                    text = if (vpnState.strictCountryLock && selectedCountry != "AUTO") {
                        "Target Country ($selectedCountry · Strict Lock ON — rejects other countries)"
                    } else {
                        "Preferred Country (Auto-switches if unavailable)"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = subColor
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    vpnState.availableCountries.forEach { code ->
                        val normIso = VmProxyHealthService.normalizeCountryIso(code)
                        val warmCount = if (code == "AUTO") poolState.totalLiveNodes else (poolState.liveCountByCountry[normIso] ?: 0)
                        val bestPing = if (code == "AUTO") null else poolState.bestPingByCountry[normIso]
                        val chipText = when {
                            code == "AUTO" && warmCount > 0 -> "Auto ($warmCount)"
                            code == "AUTO" -> "Auto (Any Country)"
                            warmCount > 0 && bestPing != null -> "$code · $warmCount (${bestPing}ms)"
                            warmCount > 0 -> "$code · $warmCount"
                            else -> code
                        }
                        FilterChip(
                            selected = selectedCountry.equals(code, ignoreCase = true),
                            onClick = {
                                selectedCountry = code
                                if (code != "AUTO") {
                                    BackgroundProxyPingPool.warmCountryUrgent(code)
                                }
                            },
                            leadingIcon = if (code == "AUTO") {
                                { Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            } else null,
                            label = {
                                Text(
                                    text = chipText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (warmCount > 0 && !selectedCountry.equals(code, ignoreCase = true)) {
                                        Color(0xFF34D399)
                                    } else {
                                        Color.Unspecified
                                    }
                                )
                            },
                            modifier = Modifier.testTag("open_vpn_country_${code.lowercase()}")
                        )
                    }
                }

                if (selectedCountry != "AUTO") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Strict Country Lock",
                                tint = if (vpnState.strictCountryLock) Color(0xFF34D399) else subColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Column {
                                Text(
                                    text = "Strict Country Lock ($selectedCountry)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Blocks non-$selectedCountry IPs so location & VPN never mismatch",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = subColor
                                )
                            }
                        }
                        Switch(
                            checked = vpnState.strictCountryLock,
                            onCheckedChange = { SystemVpnStateHolder.setStrictCountryLock(it) },
                            modifier = Modifier.testTag("open_vpn_strict_lock_switch")
                        )
                    }
                }
            }

            if (selectedProvider == OpenSourceVpnProvider.VPN_BOOK) {
                OutlinedTextField(
                    value = vpnBookPass,
                    onValueChange = {
                        vpnBookPass = it
                        onVpnBookPasswordChange(it)
                    },
                    label = { Text("VPNBook Free Password (vpnbook.com/freevpn)") },
                    placeholder = { Text(vpnState.vpnBookPasswordHint.ifBlank { "Auto-detected or paste current password" }) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("vpnbook_password_input")
                )
            }

            // Action Buttons: Auto-Connect & Quick Connect + Disconnect
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onConnectOpenVpn(selectedProvider, selectedCountry, vpnBookPass) },
                    enabled = !vpnState.isConnecting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = Color(0xFF061018)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("open_vpn_connect_btn")
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (vpnState.isConnected) "Reconnect ${selectedProvider.shortLabel}" else "Auto-Connect ${selectedProvider.shortLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (vpnState.isConnected || vpnState.isConnecting) {
                    OutlinedButton(
                        onClick = onDisconnectOpenVpn,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("open_vpn_disconnect_btn")
                    ) {
                        Icon(Icons.Default.PowerSettingsNew, contentDescription = "Disconnect VPN", tint = Color(0xFFFB7185), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Off", color = Color(0xFFFB7185), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // 1-Tap Quick Launch Row for Auto-10 Country Lock & RiseupVPN / VPN Gate
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        selectedProvider = OpenSourceVpnProvider.AUTO_ALL
                        onConnectOpenVpn(OpenSourceVpnProvider.AUTO_ALL, selectedCountry, "")
                    },
                    enabled = !vpnState.isConnecting,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("quick_connect_auto10_btn")
                ) {
                    Text(
                        text = if (selectedCountry == "AUTO") "Auto-10 (Any)" else "Auto-10 ($selectedCountry)",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = {
                        selectedProvider = OpenSourceVpnProvider.RISEUP_VPN
                        onConnectOpenVpn(OpenSourceVpnProvider.RISEUP_VPN, selectedCountry, "")
                    },
                    enabled = !vpnState.isConnecting,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("quick_connect_riseup_btn")
                ) {
                    Text("RiseupVPN", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        selectedProvider = OpenSourceVpnProvider.CLOUDFLARE_WARP
                        onConnectOpenVpn(OpenSourceVpnProvider.CLOUDFLARE_WARP, "AUTO", "")
                    },
                    enabled = !vpnState.isConnecting,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("quick_connect_warp_btn")
                ) {
                    Text("WARP WG", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
