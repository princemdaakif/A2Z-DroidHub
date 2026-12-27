package com.example.feature.tools.utilities

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.InfoKeyValueRow
import com.example.core.ui.MlKitQrScannerView
import com.example.core.ui.PermissionRationaleDialog
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.ui.theme.SyncModalSystemBars
import com.example.data.local.QuickNoteEntity
import com.example.feature.tools.network.buildQrBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

// -----------------------------------------------------------------------------
// 1. FLASHLIGHT (Torch, Android 13+ Brightness, SOS Morse, Strobe, Screen Light)
// -----------------------------------------------------------------------------
@Composable
fun FlashlightScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val cm = remember { context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager }
    val backCamId = remember {
        runCatching {
            cm?.cameraIdList?.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }
    val maxStrength = remember(backCamId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backCamId != null) {
            runCatching { cm?.getCameraCharacteristics(backCamId)?.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1 }.getOrDefault(1)
        } else 1
    }

    var torchOn by remember { mutableStateOf(false) }
    var strength by remember { mutableFloatStateOf(maxStrength.toFloat().coerceAtLeast(1f)) }
    var mode by remember { mutableStateOf("STEADY") } // STEADY, SOS, STROBE
    var strobeHz by remember { mutableFloatStateOf(4f) }
    var showScreenLight by remember { mutableStateOf(false) }

    fun applyTorch(on: Boolean) {
        val id = backCamId ?: return
        runCatching {
            if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxStrength > 1) {
                cm?.turnOnTorchWithStrengthLevel(id, strength.roundToInt().coerceIn(1, maxStrength))
            } else {
                cm?.setTorchMode(id, on)
            }
        }
    }

    LaunchedEffect(torchOn, mode, strobeHz, strength) {
        if (!torchOn) {
            applyTorch(false)
            return@LaunchedEffect
        }
        when (mode) {
            "STEADY" -> applyTorch(true)
            "STROBE" -> {
                val periodMs = (500f / strobeHz.coerceIn(1f, 12f)).toLong().coerceAtLeast(45L)
                while (isActive && torchOn && mode == "STROBE") {
                    applyTorch(true); delay(periodMs)
                    applyTorch(false); delay(periodMs)
                }
            }
            "SOS" -> {
                val pattern = listOf(200L, 200L, 200L, 600L, 600L, 600L, 200L, 200L, 200L)
                while (isActive && torchOn && mode == "SOS") {
                    pattern.forEach { dur ->
                        if (!torchOn || mode != "SOS") return@LaunchedEffect
                        applyTorch(true); delay(dur)
                        applyTorch(false); delay(200L)
                    }
                    delay(900L)
                }
            }
        }
    }

    DisposableEffect(Unit) { onDispose { applyTorch(false) } }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_flashlight"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "fl_main") {
            CleanCard {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(
                        imageVector = if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                        contentDescription = null,
                        tint = if (torchOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Button(
                        onClick = { torchOn = !torchOn },
                        enabled = backCamId != null,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (torchOn) "Turn off flashlight" else "Turn on flashlight") }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("STEADY" to "Steady", "SOS" to "SOS Morse", "STROBE" to "Strobe").forEach { (k, lbl) ->
                            FilterChip(selected = mode == k, onClick = { mode = k }, label = { Text(lbl) })
                        }
                    }

                    if (maxStrength > 1) {
                        Column(Modifier.fillMaxWidth()) {
                            Text("Torch brightness level: ${strength.roundToInt()} / $maxStrength", style = MaterialTheme.typography.labelMedium)
                            Slider(value = strength, onValueChange = { strength = it }, valueRange = 1f..maxStrength.toFloat())
                        }
                    }

                    if (mode == "STROBE") {
                        Column(Modifier.fillMaxWidth()) {
                            Text("Strobe speed: ${strobeHz.roundToInt()} Hz", style = MaterialTheme.typography.labelMedium)
                            Slider(value = strobeHz, onValueChange = { strobeHz = it }, valueRange = 1f..12f)
                        }
                    }

                    OutlinedButton(onClick = { showScreenLight = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Open full-screen screen light")
                    }
                }
            }
        }
    }

    if (showScreenLight) {
        var warm by remember { mutableStateOf(false) }
        Dialog(
            onDismissRequest = { showScreenLight = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            SyncModalSystemBars(isDark = false)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (warm) Color(0xFFFFE4B5) else Color.White)
                    .clickable { warm = !warm },
                contentAlignment = Alignment.BottomCenter
            ) {
                FilledTonalButton(
                    onClick = { showScreenLight = false },
                    modifier = Modifier.navigationBarsPadding().padding(28.dp)
                ) {
                    Text("Close (tap screen for warm/white)")
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 2. STOPWATCH, TIMER & WORLD CLOCK
// -----------------------------------------------------------------------------
@Composable
fun ClockToolsScreen(modifier: Modifier = Modifier) {
    var swRunning by remember { mutableStateOf(false) }
    var swElapsedMs by remember { mutableLongStateOf(0L) }
    var laps by remember { mutableStateOf<List<Long>>(emptyList()) }

    var timerSeconds by remember { mutableIntStateOf(60) }
    var timerRemaining by remember { mutableIntStateOf(60) }
    var timerRunning by remember { mutableStateOf(false) }

    var clockTick by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(swRunning) {
        var last = System.currentTimeMillis()
        while (isActive && swRunning) {
            delay(50L)
            val now = System.currentTimeMillis()
            swElapsedMs += (now - last)
            last = now
        }
    }
    LaunchedEffect(timerRunning) {
        while (isActive && timerRunning && timerRemaining > 0) {
            delay(1_000L)
            timerRemaining--
            if (timerRemaining == 0) timerRunning = false
        }
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            clockTick = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val zones = remember { listOf("UTC", "America/New_York", "Europe/London", "Asia/Dubai", "Asia/Kolkata", "Asia/Tokyo") }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_clock_tools"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "clk_sw") {
            CleanCard {
                Text("Stopwatch", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                val secs = swElapsedMs / 1000
                val tenths = (swElapsedMs % 1000) / 100
                Text(String.format(Locale.US, "%02d:%02d.%d", secs / 60, secs % 60, tenths), style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { swRunning = !swRunning }, modifier = Modifier.weight(1f)) { Text(if (swRunning) "Pause" else "Start") }
                    OutlinedButton(onClick = { if (swElapsedMs > 0) laps = listOf(swElapsedMs) + laps }, modifier = Modifier.weight(1f)) { Text("Lap") }
                    OutlinedButton(onClick = { swRunning = false; swElapsedMs = 0L; laps = emptyList() }) { Text("Reset") }
                }
                if (laps.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    laps.take(5).forEachIndexed { idx, l ->
                        val s = l / 1000
                        InfoKeyValueRow("Lap ${laps.size - idx}", String.format(Locale.US, "%02d:%02d.%d", s / 60, s % 60, (l % 1000) / 100))
                    }
                }
            }
        }

        item(key = "clk_timer") {
            CleanCard {
                Text("Countdown timer", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(String.format(Locale.US, "%02d:%02d", timerRemaining / 60, timerRemaining % 60), style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30 to "30s", 60 to "1m", 300 to "5m", 600 to "10m").forEach { (s, lbl) ->
                        FilterChip(selected = timerSeconds == s, onClick = { timerRunning = false; timerSeconds = s; timerRemaining = s }, label = { Text(lbl) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { if (timerRemaining == 0) timerRemaining = timerSeconds; timerRunning = !timerRunning }, modifier = Modifier.weight(1f)) {
                        Text(if (timerRunning) "Pause" else "Start timer")
                    }
                    OutlinedButton(onClick = { timerRunning = false; timerRemaining = timerSeconds }) { Text("Reset") }
                }
            }
        }

        item(key = "clk_world") {
            CleanCard {
                Text("World clock", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                zones.forEach { tz ->
                    val fmt = SimpleDateFormat("HH:mm:ss · EEE", Locale.US).apply { timeZone = TimeZone.getTimeZone(tz) }
                    InfoKeyValueRow(tz.substringAfter("/").replace("_", " "), fmt.format(Date(clockTick)))
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 3. UNIT CONVERTER & QUICK CALCULATOR
// -----------------------------------------------------------------------------
@Composable
fun UnitConverterCalcScreen(modifier: Modifier = Modifier) {
    val unitsByCategory = remember {
        mapOf(
            "Length" to listOf("m", "km", "cm", "mm", "mi", "ft", "in"),
            "Weight" to listOf("kg", "g", "mg", "lb", "oz"),
            "Temperature" to listOf("°C", "°F", "K"),
            "Data" to listOf("B", "KB", "MB", "GB", "TB"),
            "Speed" to listOf("km/h", "mph", "m/s", "knot")
        )
    }
    var category by remember { mutableStateOf("Length") }
    var fromUnit by remember { mutableStateOf("km") }
    var toUnit by remember { mutableStateOf("mi") }
    var inputVal by remember { mutableStateOf("10") }

    var calcA by remember { mutableStateOf("") }
    var calcB by remember { mutableStateOf("") }
    var calcOp by remember { mutableStateOf("+") }

    val converted = remember(inputVal, category, fromUnit, toUnit) {
        val v = inputVal.toDoubleOrNull() ?: return@remember "—"
        String.format(Locale.US, "%.4f %s", UtilitiesExtendedViewModel.convertUnit(v, category, fromUnit, toUnit), toUnit)
    }

    val calcResult = remember(calcA, calcB, calcOp) {
        val a = calcA.toDoubleOrNull() ?: return@remember "—"
        val b = calcB.toDoubleOrNull() ?: return@remember "—"
        val res = when (calcOp) {
            "+" -> a + b
            "-" -> a - b
            "×" -> a * b
            "÷" -> if (b != 0.0) a / b else Double.NaN
            "%" -> a * (b / 100.0)
            else -> a + b
        }
        if (res.isNaN()) "Divide by zero" else String.format(Locale.US, "%.4f", res).trimEnd('0').trimEnd('.')
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_unit_converter"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "uc_conv") {
            CleanCard {
                Text("Unit converter", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    unitsByCategory.keys.forEach { cat ->
                        FilterChip(selected = category == cat, onClick = {
                            category = cat
                            val list = unitsByCategory[cat].orEmpty()
                            fromUnit = list.first()
                            toUnit = list.getOrElse(1) { list.first() }
                        }, label = { Text(cat) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = inputVal, onValueChange = { inputVal = it }, label = { Text("Value ($fromUnit)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                val units = unitsByCategory[category].orEmpty()
                Text("From:", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    units.take(5).forEach { u -> FilterChip(selected = fromUnit == u, onClick = { fromUnit = u }, label = { Text(u) }) }
                }
                Text("To:", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    units.take(5).forEach { u -> FilterChip(selected = toUnit == u, onClick = { toUnit = u }, label = { Text(u) }) }
                }
                Spacer(Modifier.height(8.dp))
                Text("Result: $converted", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        item(key = "uc_calc") {
            CleanCard {
                Text("Quick calculator", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = calcA, onValueChange = { calcA = it }, label = { Text("A") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = calcB, onValueChange = { calcB = it }, label = { Text("B") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("+", "-", "×", "÷", "%").forEach { op ->
                        FilterChip(selected = calcOp == op, onClick = { calcOp = op }, label = { Text(op) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("= $calcResult", style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 4. PASSWORD GENERATOR & STRENGTH CHECKER (100% Offline)
// -----------------------------------------------------------------------------
@Composable
fun PasswordToolsScreen(
    viewModel: UtilitiesExtendedViewModel,
    modifier: Modifier = Modifier
) {
    var length by remember { mutableFloatStateOf(16f) }
    var upper by remember { mutableStateOf(true) }
    var lower by remember { mutableStateOf(true) }
    var digits by remember { mutableStateOf(true) }
    var symbols by remember { mutableStateOf(true) }
    var generated by remember { mutableStateOf(UtilitiesExtendedViewModel.generatePassword(16, true, true, true, true)) }
    var checkInput by remember { mutableStateOf("") }

    val (strengthLabel, _) = remember(checkInput) { UtilitiesExtendedViewModel.passwordStrengthLabel(checkInput) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_password_tools"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "pw_gen") {
            CleanCard {
                Text("Offline password generator", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(generated, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    IconButton(onClick = { viewModel.copyText(generated) }) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy") }
                    IconButton(onClick = { generated = UtilitiesExtendedViewModel.generatePassword(length.roundToInt(), upper, lower, digits, symbols) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Regenerate")
                    }
                }
                Text("Length: ${length.roundToInt()} characters", style = MaterialTheme.typography.labelMedium)
                Slider(value = length, onValueChange = {
                    length = it
                    generated = UtilitiesExtendedViewModel.generatePassword(it.roundToInt(), upper, lower, digits, symbols)
                }, valueRange = 8f..40f)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(upper, { upper = it }); Text("A-Z") }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(lower, { lower = it }); Text("a-z") }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(digits, { digits = it }); Text("0-9") }
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(symbols, { symbols = it }); Text("!@#") }
                }
            }
        }

        item(key = "pw_check") {
            CleanCard {
                Text("Password strength checker (offline)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = checkInput, onValueChange = { checkInput = it }, label = { Text("Enter password to test") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                SubtleStatusChip(strengthLabel)
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 5. QUICK NOTES (Room-backed Offline Notes + Instant Search)
// -----------------------------------------------------------------------------
@Composable
fun QuickNotesScreen(
    viewModel: UtilitiesExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<QuickNoteEntity?>(null) }

    val filtered = remember(notes, search) {
        val q = search.trim().lowercase()
        if (q.isBlank()) notes else notes.filter { it.title.lowercase().contains(q) || it.body.lowercase().contains(q) }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_quick_notes"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "qn_top") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = search, onValueChange = { search = it }, placeholder = { Text("Search notes…") }, singleLine = true, modifier = Modifier.weight(1f))
                    FilledTonalButton(onClick = { editing = QuickNoteEntity(title = "", body = "") }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("New")
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            item(key = "qn_empty") {
                CleanEmptyState(Icons.Rounded.EditNote, "No notes yet", "Tap New to jot down a local offline note.")
            }
        } else {
            items(filtered, key = { it.id }) { note ->
                CleanCard(onClick = { editing = note }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(note.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(note.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { viewModel.deleteNote(note.id) }) { Icon(Icons.Rounded.Delete, contentDescription = "Delete note") }
                    }
                }
            }
        }
    }

    editing?.let { n ->
        var title by remember(n.id) { mutableStateOf(n.title) }
        var body by remember(n.id) { mutableStateOf(n.body) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (n.id == 0L) "New note" else "Edit note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Note") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.saveNote(n.id, title, body); editing = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}

// -----------------------------------------------------------------------------
// 6. TEXT SCANNER (OCR — ML Kit Text Recognition from Gallery or Camera)
// -----------------------------------------------------------------------------
@Composable
fun TextScannerOcrScreen(
    viewModel: UtilitiesExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val ocrText by viewModel.ocrText.collectAsStateWithLifecycle()
    val running by viewModel.isRunningOcr.collectAsStateWithLifecycle()

    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.recognizeTextFromUri(uri)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_ocr_scanner"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "ocr_ctrl") {
            CleanCard {
                Text("On-device text scanner (ML Kit OCR)", style = MaterialTheme.typography.titleMedium)
                Text("Extract text locally from photos, screenshots, or documents. Nothing leaves your device.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Pick image to scan text")
                }
                if (running) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Recognizing text on device…")
                    }
                }
            }
        }

        if (ocrText.isNotBlank()) {
            item(key = "ocr_out") {
                CleanCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Extracted text", style = MaterialTheme.typography.titleMedium)
                        Row {
                            IconButton(onClick = { viewModel.copyText(ocrText) }) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy text") }
                            IconButton(onClick = { viewModel.shareText(ocrText) }) { Icon(Icons.Rounded.Share, contentDescription = "Share text") }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(ocrText, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 7. COLOR PICKER (Sample HEX, RGB, HSL from Image)
// -----------------------------------------------------------------------------
@Composable
fun ColorPickerScreen(
    viewModel: UtilitiesExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val bmp by viewModel.pickedBitmap.collectAsStateWithLifecycle()
    var sampledColorInt by remember { mutableIntStateOf(AndroidColor.rgb(0, 106, 106)) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.loadColorPickerImage(uri)
    }

    val r = AndroidColor.red(sampledColorInt)
    val g = AndroidColor.green(sampledColorInt)
    val b = AndroidColor.blue(sampledColorInt)
    val hex = String.format("#%02X%02X%02X", r, g, b)
    val hsl = FloatArray(3).also { ColorUtils.RGBToHSL(r, g, b, it) }
    val hslText = String.format(Locale.US, "H %d° · S %d%% · L %d%%", hsl[0].roundToInt(), (hsl[1] * 100).roundToInt(), (hsl[2] * 100).roundToInt())

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_color_picker"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "cp_swatch") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Color(sampledColorInt)))
                    Column(Modifier.weight(1f)) {
                        Text(hex, style = MaterialTheme.typography.titleLarge)
                        Text("RGB($r, $g, $b)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(hslText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { viewModel.copyText("$hex · RGB($r,$g,$b)") }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy color")
                    }
                }
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.ColorLens, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Pick image to sample colors")
                }
            }
        }

        bmp?.let { image ->
            item(key = "cp_img") {
                CleanCard {
                    Text("Tap anywhere on the image to sample its pixel color", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Image(
                        bitmap = image.asImageBitmap(),
                        contentDescription = "Color picker image",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .pointerInput(image) {
                                detectTapGestures { offset ->
                                    val px = ((offset.x / size.width) * image.width).toInt().coerceIn(0, image.width - 1)
                                    val py = ((offset.y / size.height) * image.height).toInt().coerceIn(0, image.height - 1)
                                    sampledColorInt = image.getPixel(px, py)
                                }
                            }
                    )
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 8. TEXT & FILE HASH TOOLS (Counters, Case Changer, Text & File MD5/SHA-1/SHA-256/CRC32)
// -----------------------------------------------------------------------------
@Composable
fun TextToolsScreen(
    viewModel: UtilitiesExtendedViewModel,
    modifier: Modifier = Modifier
) {
    var text by remember { mutableStateOf("A2Z DroidHub") }
    val words = remember(text) { text.trim().split(Regex("\\s+")).count { it.isNotEmpty() } }
    val lines = remember(text) { if (text.isEmpty()) 0 else text.lines().size }
    val md5 = remember(text) { UtilitiesExtendedViewModel.computeHash(text, "MD5") }
    val sha1 = remember(text) { UtilitiesExtendedViewModel.computeHash(text, "SHA-1") }
    val sha256 = remember(text) { UtilitiesExtendedViewModel.computeHash(text, "SHA-256") }

    val fileHash by viewModel.fileHashReport.collectAsStateWithLifecycle()
    val isHashingFile by viewModel.isHashingFile.collectAsStateWithLifecycle()
    var expectedHash by remember { mutableStateOf("") }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.computeFileHashesForUri(uri)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_text_tools"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "tt_file_hash") {
            CleanCard {
                Text("File Hash Generator & Verifier", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Compute MD5, SHA-1, SHA-256 & CRC32 locally on any file and compare checksums.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { filePicker.launch(arrayOf("*/*")) },
                    enabled = !isHashingFile,
                    modifier = Modifier.fillMaxWidth().testTag("file_hash_pick_btn")
                ) {
                    Text(if (isHashingFile) "Computing hashes…" else "Pick Any File to Hash")
                }

                fileHash?.let { report ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "${report.fileName} (${com.example.feature.home.formatBytes(report.fileSizeBytes)})",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    HashCopyRow("SHA-256", report.sha256) { viewModel.copyText(report.sha256) }
                    HashCopyRow("SHA-1", report.sha1) { viewModel.copyText(report.sha1) }
                    HashCopyRow("MD5", report.md5) { viewModel.copyText(report.md5) }
                    HashCopyRow("CRC32", report.crc32) { viewModel.copyText(report.crc32) }

                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = expectedHash,
                        onValueChange = { expectedHash = it },
                        label = { Text("Compare expected hash (paste MD5/SHA-1/SHA-256)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("file_hash_compare_input")
                    )
                    if (expectedHash.isNotBlank()) {
                        val matchedAlg = UtilitiesExtendedViewModel.matchHashAlgorithm(report, expectedHash)
                        Spacer(Modifier.height(6.dp))
                        SubtleStatusChip(
                            text = if (matchedAlg != null) "MATCH ($matchedAlg)" else "MISMATCH — does not match file",
                            containerColor = if (matchedAlg != null) com.example.core.ui.DsColors.Success.copy(alpha = 0.18f) else com.example.core.ui.DsColors.Error.copy(alpha = 0.18f),
                            contentColor = if (matchedAlg != null) com.example.core.ui.DsColors.Success else com.example.core.ui.DsColors.Error
                        )
                    }
                }
            }
        }
        item(key = "tt_input") {
            CleanCard {
                Text("Text Tools & Case Converter", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Enter text") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SubtleStatusChip("${text.length} chars")
                    SubtleStatusChip("$words words")
                    SubtleStatusChip("$lines lines")
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { text = text.uppercase() }, modifier = Modifier.weight(1f)) { Text("UPPER") }
                    OutlinedButton(onClick = { text = text.lowercase() }, modifier = Modifier.weight(1f)) { Text("lower") }
                    OutlinedButton(onClick = {
                        text = text.lowercase().split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.titlecase() } }
                    }, modifier = Modifier.weight(1f)) { Text("Title") }
                }
            }
        }
        item(key = "tt_hashes") {
            CleanCard {
                Text("Text hashes", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                HashCopyRow("MD5", md5) { viewModel.copyText(md5) }
                HashCopyRow("SHA-1", sha1) { viewModel.copyText(sha1) }
                HashCopyRow("SHA-256", sha256) { viewModel.copyText(sha256) }
            }
        }
    }
}

@Composable
private fun HashCopyRow(label: String, value: String, onCopy: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onCopy) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy $label") }
    }
}

// -----------------------------------------------------------------------------
// 9. SCREEN FILTERS (Blue Light Filter & Extra Dim Overlay)
// -----------------------------------------------------------------------------
@Composable
fun ScreenFilterScreen(
    viewModel: UtilitiesExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val running by viewModel.screenFilterRunning.collectAsStateWithLifecycle()
    var showOverlayRationale by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_screen_filters"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "sf_card") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Blue light & extra dim filter", style = MaterialTheme.typography.titleMedium)
                        Text("Applies a gentle warm amber tint and lowers brightness below system minimum.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = running || settings.screenFilterEnabled,
                        onCheckedChange = { enable ->
                            if (enable && !Settings.canDrawOverlays(context)) {
                                showOverlayRationale = true
                            } else {
                                viewModel.updateScreenFilter(enabled = enable, warmth = null, dimAlpha = null)
                            }
                        }
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text("Blue light warmth: ${(settings.screenFilterWarmth * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = settings.screenFilterWarmth,
                    onValueChange = { viewModel.updateScreenFilter(enabled = null, warmth = it, dimAlpha = null) },
                    valueRange = 0f..0.65f
                )
                Spacer(Modifier.height(6.dp))
                Text("Extra dim opacity: ${(settings.screenFilterDimAlpha * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = settings.screenFilterDimAlpha,
                    onValueChange = { viewModel.updateScreenFilter(enabled = null, warmth = null, dimAlpha = it) },
                    valueRange = 0f..0.7f
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                val sysVm: com.example.feature.tools.system.SystemToolsViewModel = androidx.hilt.navigation.compose.hiltViewModel()
                val toolsCfg by sysVm.config.collectAsStateWithLifecycle()
                Text("Eye Comfort tint mode", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("WARM" to "Warm", "SEPIA" to "Sepia Reading", "GRAYSCALE" to "Grayscale").forEach { (id, label) ->
                        FilterChip(
                            selected = toolsCfg.eyeComfortMode == id,
                            onClick = {
                                sysVm.updateConfig { it.copy(eyeComfortMode = id) }
                                if (running && Settings.canDrawOverlays(context)) {
                                    ScreenFilterService.startOrUpdate(context, settings.screenFilterWarmth, settings.screenFilterDimAlpha, mode = id)
                                }
                            },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
    }

    if (showOverlayRationale) {
        PermissionRationaleDialog(
            title = "Display over other apps",
            message = "A2Z DroidHub needs overlay permission to draw the non-touchable blue-light and extra-dim tint across your screen.",
            confirmLabel = "Open settings",
            onConfirm = {
                showOverlayRationale = false
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    )
                }
            },
            onDismiss = { showOverlayRationale = false }
        )
    }
}

// -----------------------------------------------------------------------------
// 10. ENHANCED QR SCANNER & GENERATOR (ML Kit + Text QR + vCard QR + Room History)
// -----------------------------------------------------------------------------
@Composable
fun EnhancedQrScreen(
    viewModel: UtilitiesExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val history by viewModel.qrHistory.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf("TEXT") } // TEXT or VCARD
    var showScanner by remember { mutableStateOf(false) }
    var showCamRationale by remember { mutableStateOf(false) }
    var textInput by remember { mutableStateOf("https://github.com/ReVanced") }
    var vName by remember { mutableStateOf("") }
    var vPhone by remember { mutableStateOf("") }
    var vEmail by remember { mutableStateOf("") }

    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) showScanner = true
    }

    val payload = remember(tab, textInput, vName, vPhone, vEmail) {
        if (tab == "TEXT") textInput.ifBlank { "A2Z DroidHub" }
        else buildString {
            appendLine("BEGIN:VCARD")
            appendLine("VERSION:3.0")
            appendLine("FN:${vName.ifBlank { "Contact" }}")
            if (vPhone.isNotBlank()) appendLine("TEL:$vPhone")
            if (vEmail.isNotBlank()) appendLine("EMAIL:$vEmail")
            append("END:VCARD")
        }
    }
    val qrBitmap = remember(payload) { buildQrBitmap(payload) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_qr_enhanced"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "qr_main") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("QR scanner & generator", style = MaterialTheme.typography.titleMedium)
                    FilledTonalButton(onClick = {
                        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                        if (ok) showScanner = !showScanner else showCamRationale = true
                    }) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (showScanner) "Close" else "Scan")
                    }
                }
                if (showScanner) {
                    Spacer(Modifier.height(10.dp))
                    MlKitQrScannerView(onBarcodeDetected = { value ->
                        showScanner = false
                        viewModel.recordQrHistory(value, "SCANNED")
                        viewModel.copyText(value)
                    })
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = tab == "TEXT", onClick = { tab = "TEXT" }, label = { Text("Text / URL") })
                    FilterChip(selected = tab == "VCARD", onClick = { tab = "VCARD" }, label = { Text("vCard Contact") })
                }
                Spacer(Modifier.height(8.dp))
                if (tab == "TEXT") {
                    OutlinedTextField(value = textInput, onValueChange = { textInput = it }, label = { Text("Text or URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                } else {
                    OutlinedTextField(value = vName, onValueChange = { vName = it }, label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = vPhone, onValueChange = { vPhone = it }, label = { Text("Phone number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = vEmail, onValueChange = { vEmail = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (qrBitmap != null) {
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Generated QR code",
                            modifier = Modifier.size(184.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(8.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { viewModel.recordQrHistory(payload, tab) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Save to QR history")
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            item(key = "qr_hist_hdr") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader("History (${history.size})")
                    TextButton(onClick = viewModel::clearQrHistory) { Text("Clear all") }
                }
            }
            items(history, key = { it.id }) { item ->
                CleanCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            SubtleStatusChip(item.kind)
                            Spacer(Modifier.height(4.dp))
                            Text(item.content, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { viewModel.copyText(item.content) }) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy") }
                        IconButton(onClick = { viewModel.deleteQrHistory(item.id) }) { Icon(Icons.Rounded.Delete, contentDescription = "Delete") }
                    }
                }
            }
        }
    }

    if (showCamRationale) {
        PermissionRationaleDialog(
            title = "Camera permission",
            message = "Camera access is used locally with ML Kit to scan QR codes and barcodes.",
            confirmLabel = "Allow",
            onConfirm = { showCamRationale = false; camLauncher.launch(Manifest.permission.CAMERA) },
            onDismiss = { showCamRationale = false }
        )
    }
}
