package com.example.ui.virtualapps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.StorageBreakdown
import com.example.data.db.VirtualFileEntity
import com.example.ui.screens.SegmentedStorageBar
import java.util.Locale

@Composable
fun VirtualFilesApp(
    currentPath: String,
    allFiles: List<VirtualFileEntity>,
    storageBreakdown: StorageBreakdown?,
    accent: Color,
    isDark: Boolean,
    onNavigatePath: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onSaveFile: (String, String, Long?) -> Unit,
    onDeleteFile: (VirtualFileEntity) -> Unit,
    onClearCache: () -> Unit
) {
    val entries = remember(currentPath, allFiles) {
        allFiles.filter { it.parentPath == currentPath }
            .sortedWith(compareByDescending<VirtualFileEntity> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var editingFile by remember { mutableStateOf<VirtualFileEntity?>(null) }
    var creatingNewFile by remember { mutableStateOf(false) }

    val bg = if (isDark) Color(0xFF0A101D) else Color(0xFFF4F7FB)
    val cardBg = if (isDark) Color(0xFF121C30) else Color.White
    val textColor = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val subTextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
    ) {
        // App Header
        Surface(color = cardBg, tonalElevation = 2.dp) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (currentPath != "/") {
                            IconButton(onClick = onNavigateUp, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up", tint = textColor)
                            }
                        }
                        Column {
                            Text("Virtual Files", style = MaterialTheme.typography.titleMedium, color = textColor)
                            Text(
                                currentPath,
                                style = MaterialTheme.typography.labelSmall,
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row {
                        IconButton(
                            onClick = { showNewFolderDialog = true },
                            modifier = Modifier.size(40.dp).testTag("vfiles_new_folder_btn")
                        ) {
                            Icon(Icons.Default.CreateNewFolder, contentDescription = "New folder", tint = accent)
                        }
                        IconButton(
                            onClick = { creatingNewFile = true },
                            modifier = Modifier.size(40.dp).testTag("vfiles_new_file_btn")
                        ) {
                            Icon(Icons.Default.NoteAdd, contentDescription = "New file", tint = accent)
                        }
                    }
                }

                // Quick storage bar + roots
                if (storageBreakdown != null) {
                    SegmentedStorageBar(breakdown = storageBreakdown, accent = accent)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${String.format(Locale.US, "%.1f", storageBreakdown.totalUsedMb / 1024f)} / ${(storageBreakdown.totalQuotaMb / 1024f).toInt()} GB used",
                            style = MaterialTheme.typography.labelSmall,
                            color = subTextColor
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PathShortcutChip("/", currentPath == "/", accent) { onNavigatePath("/") }
                            PathShortcutChip("/sdcard", currentPath == "/sdcard", accent) { onNavigatePath("/sdcard") }
                            PathShortcutChip("/system", currentPath == "/system", accent) { onNavigatePath("/system") }
                        }
                    }
                }
            }
        }

        if (currentPath == "/cache") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(onClick = onClearCache) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Cache")
                }
            }
        }

        if (entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Folder, contentDescription = null, tint = subTextColor, modifier = Modifier.size(42.dp))
                    Text("Empty Directory", style = MaterialTheme.typography.titleMedium, color = textColor)
                    Text("Tap + to add folders or files in $currentPath", style = MaterialTheme.typography.bodyMedium, color = subTextColor)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(entries, key = { it.id }) { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (item.isDirectory) {
                                    val next = if (currentPath == "/") "/${item.name}" else "$currentPath/${item.name}"
                                    onNavigatePath(next)
                                } else {
                                    editingFile = item
                                }
                            },
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accent.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (item.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (item.isDirectory) "Directory · ${item.category}" else "${formatBytes(item.sizeBytes)} · ${item.category}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = subTextColor
                                    )
                                }
                            }

                            IconButton(onClick = { onDeleteFile(item) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create Virtual Folder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (folderName.isNotBlank()) onCreateFolder(folderName.trim())
                    showNewFolderDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (creatingNewFile || editingFile != null) {
        var fileName by remember(editingFile) { mutableStateOf(editingFile?.name ?: "new_note.txt") }
        var fileContent by remember(editingFile) { mutableStateOf(editingFile?.content ?: "") }
        AlertDialog(
            onDismissRequest = {
                creatingNewFile = false
                editingFile = null
            },
            title = { Text(if (editingFile != null) "Edit ${editingFile?.name}" else "New Virtual File") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("Filename") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = fileContent,
                        onValueChange = { fileContent = it },
                        label = { Text("Content") },
                        minLines = 5,
                        maxLines = 9,
                        modifier = Modifier.fillMaxWidth().height(150.dp)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveFile(fileName, fileContent, editingFile?.id)
                    creatingNewFile = false
                    editingFile = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    creatingNewFile = false
                    editingFile = null
                }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun PathShortcutChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) accent.copy(alpha = 0.22f) else Color.Gray.copy(alpha = 0.15f),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
        else -> "$bytes B"
    }
}
