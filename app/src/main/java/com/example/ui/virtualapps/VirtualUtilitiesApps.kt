package com.example.ui.virtualapps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.StorageBreakdown
import com.example.data.db.VirtualDeviceEntity
import com.example.data.db.VirtualFileEntity
import com.example.model.VirtualIdentityCatalog
import com.example.viewmodel.RuntimeOsState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun VirtualNotesApp(
    files: List<VirtualFileEntity>,
    accent: Color,
    isDark: Boolean,
    onSaveNote: (String, String, Long?) -> Unit
) {
    val docFiles = remember(files) {
        files.filter { it.parentPath == "/sdcard/Documents" && !it.isDirectory }
    }
    var title by remember { mutableStateOf("note_${docFiles.size + 1}.md") }
    var body by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<Long?>(null) }

    val bg = if (isDark) Color(0xFF0A101D) else Color(0xFFF4F7FB)
    val cardBg = if (isDark) Color(0xFF121C30) else Color.White
    val textColor = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Virtual Notes (/sdcard/Documents)", style = MaterialTheme.typography.titleLarge, color = textColor)
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Note Filename") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            label = { Text("Write note...") },
            modifier = Modifier.fillMaxWidth().height(130.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    onSaveNote(title, body, editingId)
                    editingId = null
                    body = ""
                    title = "note_${docFiles.size + 2}.md"
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061018))
            ) {
                Text("Save to VM")
            }
            OutlinedButton(onClick = {
                editingId = null
                body = ""
                title = "note_${docFiles.size + 1}.md"
            }) { Text("New") }
        }

        Text("Saved Notes (${docFiles.size})", style = MaterialTheme.typography.titleMedium, color = textColor)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(docFiles, key = { it.id }) { doc ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            editingId = doc.id
                            title = doc.name
                            body = doc.content
                        },
                    colors = CardDefaults.cardColors(containerColor = cardBg)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(doc.name, style = MaterialTheme.typography.titleMedium, color = accent)
                        Text(doc.content.take(90), style = MaterialTheme.typography.bodyMedium, color = textColor)
                    }
                }
            }
        }
    }
}

@Composable
fun VirtualSysMonApp(
    vm: VirtualDeviceEntity,
    runtime: RuntimeOsState,
    storage: StorageBreakdown?,
    accent: Color,
    isDark: Boolean
) {
    val bg = if (isDark) Color(0xFF0A101D) else Color(0xFFF4F7FB)
    val cardBg = if (isDark) Color(0xFF121C30) else Color.White
    val textColor = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val ramTotalMb = vm.ramGb * 1024
    val ramFrac = (runtime.liveRamUsedMb.toFloat() / ramTotalMb.toFloat()).coerceIn(0f, 1f)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(bg),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("System Monitor", style = MaterialTheme.typography.headlineSmall, color = textColor) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = cardBg)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Virtual CPU (${vm.cpuCores} vCores)", style = MaterialTheme.typography.titleMedium, color = textColor)
                        Text("${runtime.liveCpuLoadPercent}% · ${runtime.liveFps} FPS", style = MaterialTheme.typography.labelLarge, color = accent)
                    }
                    LinearProgressIndicator(
                        progress = { runtime.liveCpuLoadPercent / 100f },
                        modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
                        color = accent
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Virtual RAM (${vm.ramGb} GB)", style = MaterialTheme.typography.titleMedium, color = textColor)
                        Text("${runtime.liveRamUsedMb} / $ramTotalMb MB", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    }
                    LinearProgressIndicator(
                        progress = { ramFrac },
                        modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (storage != null) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Storage Quota (${vm.storageQuotaGb} GB)", style = MaterialTheme.typography.titleMedium, color = textColor)
                            Text("${String.format(Locale.US, "%.2f", storage.totalUsedMb / 1024f)} GB", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                        }
                        LinearProgressIndicator(
                            progress = { storage.usedFraction },
                            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    Text(
                        "Battery: ${vm.batteryLevel}% ${if (vm.isCharging) "(Charging)" else ""} · Thermal: ${vm.thermalTempC}°C",
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.75f)
                    )
                }
            }
        }
    }
}

@Composable
fun VirtualCalculatorApp(accent: Color, isDark: Boolean) {
    var display by remember { mutableStateOf("0") }
    var firstOperand by remember { mutableStateOf<Double?>(null) }
    var pendingOp by remember { mutableStateOf<String?>(null) }
    var resetOnNext by remember { mutableStateOf(false) }

    val bg = if (isDark) Color(0xFF0A101D) else Color(0xFFF4F7FB)
    val btnBg = if (isDark) Color(0xFF152036) else Color.White
    val textColor = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A)

    fun pressDigit(d: String) {
        display = if (display == "0" || resetOnNext) {
            resetOnNext = false
            if (d == ".") "0." else d
        } else {
            if (d == "." && display.contains(".")) display else display + d
        }
    }

    fun applyOp(op: String) {
        val current = display.toDoubleOrNull() ?: 0.0
        if (firstOperand != null && pendingOp != null && !resetOnNext) {
            val res = when (pendingOp) {
                "+" -> firstOperand!! + current
                "-" -> firstOperand!! - current
                "×" -> firstOperand!! * current
                "÷" -> if (current != 0.0) firstOperand!! / current else 0.0
                else -> current
            }
            display = if (res % 1.0 == 0.0) res.toLong().toString() else String.format(Locale.US, "%.4f", res).trimEnd('0').trimEnd('.')
            firstOperand = res
        } else {
            firstOperand = current
        }
        pendingOp = if (op == "=") null else op
        resetOnNext = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(8.dp),
            verticalArrangement = Arrangement.Bottom,
            horizontalAlignment = Alignment.End
        ) {
            if (pendingOp != null && firstOperand != null) {
                Text("${firstOperand?.toLong()} $pendingOp", style = MaterialTheme.typography.labelLarge, color = accent)
            }
            Text(
                text = display,
                style = MaterialTheme.typography.displaySmall,
                color = textColor,
                maxLines = 1
            )
        }

        val rows = listOf(
            listOf("C", "⌫", "%", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "-"),
            listOf("1", "2", "3", "+"),
            listOf("0", ".", "=", "")
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { key ->
                        if (key.isEmpty()) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            val isOp = key in listOf("÷", "×", "-", "+", "=")
                            Box(
                                modifier = Modifier
                                    .weight(if (key == "0") 1f else 1f)
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (key == "=") accent else if (isOp) accent.copy(alpha = 0.2f) else btnBg)
                                    .clickable {
                                        when (key) {
                                            "C" -> {
                                                display = "0"; firstOperand = null; pendingOp = null; resetOnNext = false
                                            }
                                            "⌫" -> display = if (display.length > 1) display.dropLast(1) else "0"
                                            "%" -> display = ((display.toDoubleOrNull() ?: 0.0) / 100.0).toString()
                                            "÷", "×", "-", "+", "=" -> applyOp(key)
                                            else -> pressDigit(key)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = key,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = if (key == "=") Color(0xFF061018) else if (isOp) accent else textColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class StrokeSegment(val points: List<Offset>, val color: Color)

@Composable
fun VirtualSketchApp(accent: Color, isDark: Boolean) {
    val strokes = remember { mutableStateListOf<StrokeSegment>() }
    var currentPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var activeColor by remember { mutableStateOf(accent) }
    val bg = if (isDark) Color(0xFF0A101D) else Color.White

    Column(modifier = Modifier.fillMaxSize().background(bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(accent, Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFFFB7185), Color.White).forEach { c ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(if (activeColor == c) 2.dp else 0.dp, Color.Gray, CircleShape)
                            .clickable { activeColor = c }
                    )
                }
            }
            OutlinedButton(onClick = { strokes.clear() }) { Text("Clear") }
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(activeColor) {
                    detectDragGestures(
                        onDragStart = { offset -> currentPoints = listOf(offset) },
                        onDrag = { change, _ ->
                            change.consume()
                            currentPoints = currentPoints + change.position
                        },
                        onDragEnd = {
                            if (currentPoints.isNotEmpty()) {
                                strokes.add(StrokeSegment(currentPoints, activeColor))
                                currentPoints = emptyList()
                            }
                        }
                    )
                }
        ) {
            (strokes + StrokeSegment(currentPoints, activeColor)).forEach { seg ->
                if (seg.points.size > 1) {
                    val path = Path().apply {
                        moveTo(seg.points.first().x, seg.points.first().y)
                        seg.points.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(
                        path = path,
                        color = seg.color,
                        style = Stroke(width = 8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
        }
    }
}

@Composable
fun VirtualClockApp(
    vm: VirtualDeviceEntity = VirtualDeviceEntity(name = "Virtual Device"),
    accent: Color,
    isDark: Boolean
) {
    val geo = remember(vm.id, vm.personaCountry, vm.personaCity) {
        VirtualIdentityCatalog.resolveGeoTimezone(vm)
    }
    var localTime by remember { mutableStateOf("--:--:--") }
    var localDate by remember { mutableStateOf("") }
    LaunchedEffect(geo.timeZoneId) {
        val tz = TimeZone.getTimeZone(geo.timeZoneId)
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US).apply { timeZone = tz }
        val dateFmt = SimpleDateFormat("EEE, MMM d, yyyy", Locale.US).apply { timeZone = tz }
        while (true) {
            val now = Date()
            localTime = timeFmt.format(now)
            localDate = dateFmt.format(now)
            delay(1000L)
        }
    }

    var running by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(running) {
        while (running) {
            delay(100L)
            elapsedMs += 100L
        }
    }

    val bg = if (isDark) Color(0xFF0A101D) else Color(0xFFF4F7FB)
    val cardBg = if (isDark) Color(0xFF121C30) else Color.White
    val textColor = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val secs = (elapsedMs / 1000L) % 60L
    val mins = (elapsedMs / 60000L)
    val tenths = (elapsedMs / 100L) % 10L

    Column(
        modifier = Modifier.fillMaxSize().background(bg).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = cardBg),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "${geo.city}, ${geo.country.displayName} (${geo.country.code})",
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = localTime,
                    style = MaterialTheme.typography.displaySmall,
                    color = textColor,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$localDate · ${geo.gmtLabel}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor.copy(alpha = 0.8f)
                )
                Text(
                    text = "Zone: ${geo.timeZoneId} · Locale: ${geo.jsLocaleTag}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF38BDF8)
                )
                Text(
                    text = "Maps GPS: ${geo.latitude}, ${geo.longitude}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF34D399)
                )
            }
        }

        Text("Virtual Stopwatch", style = MaterialTheme.typography.titleMedium, color = textColor)
        Text(
            text = String.format(Locale.US, "%02d:%02d.%d", mins, secs, tenths),
            style = MaterialTheme.typography.headlineLarge,
            color = accent,
            textAlign = TextAlign.Center
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { running = !running },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF061018))
            ) {
                Text(if (running) "Pause" else "Start")
            }
            OutlinedButton(onClick = { running = false; elapsedMs = 0L }) {
                Text("Reset")
            }
        }
    }
}
