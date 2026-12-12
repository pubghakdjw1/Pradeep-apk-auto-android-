package com.example.ui.virtualapps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.db.VirtualDeviceEntity
import com.example.data.db.VirtualInstalledAppEntity
import com.example.model.VirtualAppCatalog
import com.example.model.VirtualAppId

@Composable
fun VirtualPackageManagerApp(
    vm: VirtualDeviceEntity,
    accent: Color,
    isDark: Boolean,
    installedCustomApps: List<VirtualInstalledAppEntity> = emptyList(),
    onInstall: (VirtualAppId) -> Unit,
    onUninstall: (VirtualAppId) -> Unit,
    onOpenApp: (VirtualAppId) -> Unit,
    onLaunchCustomApp: (VirtualInstalledAppEntity) -> Unit = {},
    onUninstallCustomApp: (VirtualInstalledAppEntity) -> Unit = {}
) {
    val installed = vm.installedPackages.toSet()
    val bg = if (isDark) Color(0xFF0A101D) else Color(0xFFF4F7FB)
    val cardBg = if (isDark) Color(0xFF121C30) else Color.White
    val textColor = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val subColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(bg),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Virtual App Vault", style = MaterialTheme.typography.headlineSmall, color = textColor)
                Text(
                    "Install or remove sandboxed virtual packages inside ${vm.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = subColor
                )
                Button(
                    onClick = { onOpenApp(VirtualAppId.PLAY_STORE) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399), contentColor = Color(0xFF04140B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open Play Store & Install Apps / Pick GMS")
                }
            }
        }

        if (installedCustomApps.isNotEmpty()) {
            item {
                Text(
                    text = "User-Installed VM Apps (${installedCustomApps.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = accent
                )
            }
            items(installedCustomApps, key = { "custom_${it.id}" }) { app ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    shape = RoundedCornerShape(14.dp)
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.appName, style = MaterialTheme.typography.titleMedium, color = textColor)
                                Text(
                                    "${app.category} · v${app.versionName} · ${app.storageMb} MB · ${app.packageName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = accent.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "VM App",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onLaunchCustomApp(app) },
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061018))
                            ) {
                                Text("Open")
                            }
                            OutlinedButton(onClick = { onUninstallCustomApp(app) }) {
                                Text("Uninstall")
                            }
                        }
                    }
                }
            }
        }

        items(VirtualAppCatalog.allApps, key = { it.id.packageName }) { spec ->
            val isInstalled = installed.contains(spec.id.packageName)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                shape = RoundedCornerShape(14.dp)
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(spec.name, style = MaterialTheme.typography.titleMedium, color = textColor)
                            Text(
                                "${spec.category} · v${spec.version} · ${spec.storageMb} MB · ${spec.ramMb} MB RAM",
                                style = MaterialTheme.typography.labelSmall,
                                color = accent
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (spec.isCoreSystem) accent.copy(alpha = 0.16f) else Color.Gray.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = if (spec.isCoreSystem) "System" else if (isInstalled) "Installed" else "Available",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (spec.isCoreSystem) accent else textColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(spec.description, style = MaterialTheme.typography.bodyMedium, color = subColor)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isInstalled) {
                            Button(
                                onClick = { onOpenApp(spec.id) },
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061018))
                            ) {
                                Text("Open")
                            }
                            if (!spec.isCoreSystem && spec.id != VirtualAppId.APP_VAULT) {
                                OutlinedButton(onClick = { onUninstall(spec.id) }) {
                                    Text("Uninstall")
                                }
                            }
                        } else {
                            Button(
                                onClick = { onInstall(spec.id) },
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061018))
                            ) {
                                Text("Install (${spec.storageMb} MB)")
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                }
            }
        }
    }
}
