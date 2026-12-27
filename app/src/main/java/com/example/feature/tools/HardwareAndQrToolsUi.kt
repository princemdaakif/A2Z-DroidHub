package com.example.feature.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.feature.home.NOT_SUPPORTED
import androidx.core.content.ContextCompat
import com.example.core.ui.CleanCard
import com.example.ui.theme.SyncModalSystemBars
import com.example.core.ui.InfoKeyValueRow
import com.example.core.ui.MlKitQrScannerView
import com.example.core.ui.PermissionRationaleDialog
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.data.local.ClipboardEntryEntity
import com.example.feature.tools.network.buildQrBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun NetworkToolsSection(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tools_network_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "net_ping") {
            CleanCard {
                Text("TCP ping test", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = state.pingHost,
                        onValueChange = viewModel::updatePingHost,
                        label = { Text("Host") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("network_ping_input")
                    )
                    FilledTonalButton(
                        onClick = viewModel::runPing,
                        enabled = !state.isPinging,
                        modifier = Modifier.testTag("network_ping_btn")
                    ) {
                        Text(if (state.isPinging) "…" else "Ping")
                    }
                }
                state.pingResult?.let { res ->
                    Spacer(Modifier.height(10.dp))
                    InfoKeyValueRow("Average latency", res.avgMs?.let { "$it ms" } ?: "Unreachable")
                    InfoKeyValueRow("Packet loss", "${res.packetLossPct}%")
                    if (res.samplesMs.isNotEmpty()) {
                        InfoKeyValueRow("Samples", res.samplesMs.joinToString(", ") { "${it} ms" })
                    }
                }
            }
        }

        item(key = "net_speed") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Download speed test", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "5 MB test payload via Cloudflare",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = viewModel::runSpeedTest,
                        enabled = !state.isTestingSpeed,
                        modifier = Modifier.testTag("network_speed_btn")
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isTestingSpeed) "Running" else "Start")
                    }
                }
                if (state.isTestingSpeed) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(progress = { state.speedTestProgress }, modifier = Modifier.fillMaxWidth())
                }
                state.speedTestResult?.let { spd ->
                    Spacer(Modifier.height(10.dp))
                    InfoKeyValueRow("Download speed", String.format(Locale.US, "%.2f Mbps", spd.downloadMbps))
                    InfoKeyValueRow("Duration", "${spd.elapsedMs} ms")
                }
            }
        }

        item(key = "net_ip") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Public IP & ISP", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = viewModel::refreshPublicIp, enabled = !state.isLoadingIp) {
                        if (state.isLoadingIp) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh public IP")
                        }
                    }
                }
                val ip = state.ipInfo
                if (ip != null) {
                    InfoKeyValueRow("IP address", ip.ip ?: "Unavailable")
                    InfoKeyValueRow("Location", listOfNotNull(ip.city, ip.region, ip.country).joinToString(", ").ifBlank { "Unknown" })
                    InfoKeyValueRow("ISP", ip.connection?.isp ?: ip.connection?.org ?: "Unknown")
                } else {
                    Text(
                        "Tap refresh to check your public IP and ISP.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
fun HardwareTestsSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var showDeadPixelDialog by remember { mutableStateOf(false) }
    var deadPixelIndex by remember { mutableIntStateOf(0) }
    var flashlightOn by remember { mutableStateOf(false) }
    var touchPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var accelText by remember { mutableStateOf("Waiting for accelerometer…") }
    var lightText by remember { mutableStateOf("Waiting for light sensor…") }
    var proximityText by remember { mutableStateOf("Waiting for proximity sensor…") }

    // Mic live amplitude test
    var micTesting by remember { mutableStateOf(false) }
    var micAmplitude by remember { mutableFloatStateOf(0f) }
    var showMicRationale by remember { mutableStateOf(false) }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) micTesting = true
    }

    val cameraSummary = remember(context) {
        runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val ids = cm.cameraIdList
            val backCount = ids.count {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
            val frontCount = ids.count {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            }
            "${ids.size} camera(s) detected · $backCount rear, $frontCount front"
        }.getOrDefault("Camera status unavailable")
    }

    LaunchedEffect(micTesting) {
        if (!micTesting) {
            micAmplitude = 0f
            return@LaunchedEffect
        }
        withContext(Dispatchers.IO) {
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                .coerceAtLeast(1024)
            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
            }.getOrNull()
            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                micTesting = false
                return@withContext
            }
            val buf = ShortArray(minBuf / 2)
            runCatching {
                recorder.startRecording()
                while (isActive && micTesting) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read > 0) {
                        var peak = 0
                        for (i in 0 until read) {
                            val v = abs(buf[i].toInt())
                            if (v > peak) peak = v
                        }
                        micAmplitude = (peak / 18000f).coerceIn(0f, 1f)
                    }
                }
            }
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }
    }

    DisposableEffect(context) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        accelText = String.format(Locale.US, "X %.2f · Y %.2f · Z %.2f m/s²", event.values[0], event.values[1], event.values[2])
                    }
                    Sensor.TYPE_LIGHT -> {
                        lightText = String.format(Locale.US, "%.1f lux", event.values[0])
                    }
                    Sensor.TYPE_PROXIMITY -> {
                        proximityText = if (event.values[0] < 3f) "Near (${String.format(Locale.US, "%.1f cm", event.values[0])})"
                        else "Far (${String.format(Locale.US, "%.1f cm", event.values[0])})"
                    }
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        sm?.getDefaultSensor(Sensor.TYPE_LIGHT)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        sm?.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose {
            micTesting = false
            sm?.unregisterListener(listener)
            if (flashlightOn) toggleTorch(context, false)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tools_hardware_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "hw_display") {
            CleanCard {
                Text("Display dead-pixel & uniformity check", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Cycle full-screen colors (Red, Green, Blue, White, Black), 5% Gray Uniformity Grid, and Grayscale Gradient to inspect OLED burn-in or dead subpixels.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = {
                        deadPixelIndex = 0
                        showDeadPixelDialog = true
                    },
                    modifier = Modifier.fillMaxWidth().testTag("hw_dead_pixel_btn")
                ) {
                    Text("Start 7-step display test")
                }
            }
        }

        item(key = "hw_multitouch") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Multi-touch test", style = MaterialTheme.typography.titleMedium)
                    SubtleStatusChip("${touchPoints.size} touch${if (touchPoints.size == 1) "" else "es"}")
                }
                Spacer(Modifier.height(8.dp))
                val accent = MaterialTheme.colorScheme.primary
                val bg = MaterialTheme.colorScheme.surfaceContainerHigh
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    touchPoints = event.changes.filter { it.pressed }.map { it.position }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        touchPoints.forEach { pt -> drawCircle(color = accent, radius = 44f, center = pt) }
                    }
                    if (touchPoints.isEmpty()) {
                        Text(
                            "Touch here with one or more fingers",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item(key = "hw_audio_haptics") {
            val vibratorCapabilities = remember(context) { inspectVibratorCapabilities(context) }
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Speaker, haptics & flashlight", style = MaterialTheme.typography.titleMedium)
                    SubtleStatusChip(vibratorCapabilities)
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { playToneAsync(440.0, 500) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Tone")
                    }
                    FilledTonalButton(
                        onClick = {
                            val next = !flashlightOn
                            if (toggleTorch(context, next)) flashlightOn = next
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.FlashlightOn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (flashlightOn) "Torch Off" else "Torch On")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Multi-pattern haptic tester", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Tap", "Double", "Heartbeat", "Ramp").forEach { pattern ->
                        OutlinedButton(
                            onClick = { triggerVibrationPattern(context, pattern) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text(pattern, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }
        }

        item(key = "hw_mic") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Microphone level test", style = MaterialTheme.typography.titleMedium)
                        Text("Live local amplitude check — nothing is recorded or saved", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(onClick = {
                        if (micTesting) {
                            micTesting = false
                        } else {
                            val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (ok) micTesting = true else showMicRationale = true
                        }
                    }) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (micTesting) "Stop" else "Test")
                    }
                }
                if (micTesting) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(progress = { micAmplitude }, modifier = Modifier.fillMaxWidth().height(8.dp))
                }
            }
        }

        item(key = "hw_sensors_cam") {
            CleanCard {
                Text("Proximity, camera & sensors", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                InfoKeyValueRow("Proximity sensor", proximityText)
                InfoKeyValueRow("Accelerometer", accelText)
                InfoKeyValueRow("Ambient light", lightText)
                InfoKeyValueRow("Camera hardware", cameraSummary)
            }
        }
    }

    if (showMicRationale) {
        PermissionRationaleDialog(
            title = "Microphone permission",
            message = "A2Z DroidHub needs temporary microphone access to measure live input volume for the hardware test. No audio is saved or transmitted.",
            confirmLabel = "Allow",
            onConfirm = {
                showMicRationale = false
                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onDismiss = { showMicRationale = false }
        )
    }

    if (showDeadPixelDialog) {
        val stepLabels = listOf("Red", "Green", "Blue", "White", "Black", "5% Uniformity Grid", "Grayscale Gradient")
        val stepIdx = deadPixelIndex % stepLabels.size
        Dialog(
            onDismissRequest = { showDeadPixelDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            SyncModalSystemBars(isDark = !(stepIdx == 1 || stepIdx == 3))
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable {
                        if (deadPixelIndex + 1 >= stepLabels.size) showDeadPixelDialog = false else deadPixelIndex++
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    when (stepIdx) {
                        0 -> drawRect(Color.Red)
                        1 -> drawRect(Color.Green)
                        2 -> drawRect(Color.Blue)
                        3 -> drawRect(Color.White)
                        4 -> drawRect(Color.Black)
                        5 -> {
                            drawRect(Color(0xFF121212))
                            val cols = 8
                            val rows = 16
                            val cellW = size.width / cols
                            val cellH = size.height / rows
                            for (c in 0..cols) {
                                val x = c * cellW
                                drawLine(Color(0xFF2F2F2F), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.5f)
                            }
                            for (r in 0..rows) {
                                val y = r * cellH
                                drawLine(Color(0xFF2F2F2F), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f)
                            }
                        }
                        else -> {
                            drawRect(
                                Brush.verticalGradient(
                                    listOf(Color.Black, Color(0xFF2A2A2A), Color(0xFF666666), Color(0xFFAAAAAA), Color.White)
                                ),
                                size = Size(size.width, size.height)
                            )
                        }
                    }
                }
                Text(
                    text = "${stepLabels[stepIdx]} · Tap to continue (${stepIdx + 1}/${stepLabels.size})",
                    color = if (stepIdx == 3) Color.Black else Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.navigationBarsPadding().padding(24.dp)
                )
            }
        }
    }
}

@Composable
fun QuickShortcutsSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val shortcuts = remember {
        listOf(
            "Developer options" to Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
            "Battery settings" to Intent.ACTION_POWER_USAGE_SUMMARY,
            "Manage apps" to Settings.ACTION_APPLICATION_SETTINGS,
            "Storage settings" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
            "Wi-Fi settings" to Settings.ACTION_WIFI_SETTINGS,
            "Network & internet" to Settings.ACTION_WIRELESS_SETTINGS,
            "Display settings" to Settings.ACTION_DISPLAY_SETTINGS,
            "Accessibility" to Settings.ACTION_ACCESSIBILITY_SETTINGS,
            "Default apps" to Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
            "Notification settings" to Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tools_shortcuts_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(shortcuts, key = { it.first }) { (title, action) ->
            CleanCard(onClick = { launchSettingAction(context, action) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Icon(
                        Icons.Rounded.OpenInNew,
                        contentDescription = "Open $title",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun QrScannerGeneratorSection(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showScanner by remember { mutableStateOf(false) }
    var showCamRationale by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showScanner = true
    }

    val qrBitmap = remember(state.qrInputText) {
        buildQrBitmap(state.qrInputText.ifBlank { "A2Z DroidHub" })
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tools_qr_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "qr_card") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("QR scanner (ML Kit) & generator", style = MaterialTheme.typography.titleMedium)
                    FilledTonalButton(
                        onClick = {
                            val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                            if (ok) showScanner = !showScanner else showCamRationale = true
                        },
                        modifier = Modifier.testTag("qr_scan_btn")
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (showScanner) "Close" else "Scan")
                    }
                }

                if (showScanner) {
                    Spacer(Modifier.height(10.dp))
                    MlKitQrScannerView(
                        onBarcodeDetected = { value ->
                            showScanner = false
                            viewModel.onQrScanned(value)
                        }
                    )
                }

                state.scannedQrValue?.let { scanned ->
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Last scanned", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(scanned, style = MaterialTheme.typography.bodyMedium)
                        }
                        IconButton(onClick = { viewModel.copyToSystemClipboard(scanned) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy QR result")
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.qrInputText,
                    onValueChange = viewModel::onQrInputChanged,
                    label = { Text("Text or URL to encode") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (qrBitmap != null) {
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Generated QR code",
                            modifier = Modifier
                                .size(190.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(8.dp)
                        )
                    }
                }
            }
        }
    }

    if (showCamRationale) {
        PermissionRationaleDialog(
            title = "Camera permission",
            message = "A2Z DroidHub uses your camera on-device with ML Kit to decode QR codes and barcodes.",
            confirmLabel = "Allow",
            onConfirm = {
                showCamRationale = false
                cameraLauncher.launch(Manifest.permission.CAMERA)
            },
            onDismiss = { showCamRationale = false }
        )
    }
}

@Composable
fun ClipboardHistorySection(
    entries: List<ClipboardEntryEntity>,
    viewModel: ToolsViewModel,
    modifier: Modifier = Modifier
) {
    var manualClip by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tools_clipboard_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "clip_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader("Clipboard history (${entries.size})")
                if (entries.isNotEmpty()) {
                    OutlinedButton(onClick = viewModel::clearUnpinnedClipboard) {
                        Text("Clear unpinned")
                    }
                }
            }
        }

        item(key = "clip_add") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = manualClip,
                        onValueChange = { manualClip = it },
                        placeholder = { Text("Save snippet to clipboard") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        viewModel.saveManualClipboard(manualClip)
                        manualClip = ""
                    }) {
                        Text("Save")
                    }
                }
            }
        }

        item(key = "clip_auto_clean") {
            val sysVm: com.example.feature.tools.system.SystemToolsViewModel = androidx.hilt.navigation.compose.hiltViewModel()
            val toolsCfg by sysVm.config.collectAsStateWithLifecycle()
            CleanCard {
                Text("Auto-clean unpinned clips", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Off", 15 to "15m", 60 to "1h", 1440 to "24h").forEach { (mins, label) ->
                        FilterChip(
                            selected = toolsCfg.clipboardAutoCleanMinutes == mins,
                            onClick = { sysVm.updateConfig { it.copy(clipboardAutoCleanMinutes = mins) } },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        items(entries, key = { it.id }) { entry ->
            val ctx = LocalContext.current
            val trimmed = entry.content.trim()
            val isUrl = trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)
            val isPhone = trimmed.length in 7..18 && trimmed.all { it.isDigit() || it in "+- ()" } && trimmed.count { it.isDigit() } >= 7
            CleanCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(entry.content, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { viewModel.copyToSystemClipboard(entry.content) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                    }
                    IconButton(onClick = { viewModel.togglePinClipboard(entry) }) {
                        Icon(
                            Icons.Rounded.PushPin,
                            contentDescription = if (entry.pinned) "Unpin" else "Pin",
                            tint = if (entry.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { viewModel.deleteClipboard(entry.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isUrl) {
                        TextButton(onClick = {
                            runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(trimmed)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }) { Text("Open link") }
                    }
                    if (isPhone) {
                        TextButton(onClick = {
                            runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:$trimmed")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }) { Text("Call") }
                    }
                    TextButton(onClick = {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, entry.content)
                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { ctx.startActivity(android.content.Intent.createChooser(send, "Share text").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text("Share") }
                }
            }
        }
    }
}

private fun toggleTorch(context: Context, enable: Boolean): Boolean = runCatching {
    val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    val camId = cm.cameraIdList.firstOrNull() ?: return false
    cm.setTorchMode(camId, enable)
    true
}.getOrDefault(false)

private fun obtainVibrator(context: Context): Vibrator? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }
}.getOrNull()

private fun inspectVibratorCapabilities(context: Context): String {
    val vibrator = obtainVibrator(context) ?: return NOT_SUPPORTED
    if (!vibrator.hasVibrator()) return NOT_SUPPORTED
    return if (vibrator.hasAmplitudeControl()) "HD Amplitude" else "Basic On/Off"
}

private fun triggerVibrationPattern(context: Context, pattern: String) {
    runCatching {
        val vibrator = obtainVibrator(context) ?: return
        if (!vibrator.hasVibrator()) return
        val effect = when (pattern) {
            "Tap" -> VibrationEffect.createOneShot(60L, VibrationEffect.DEFAULT_AMPLITUDE)
            "Double" -> VibrationEffect.createWaveform(longArrayOf(0L, 65L, 70L, 85L), -1)
            "Heartbeat" -> VibrationEffect.createWaveform(longArrayOf(0L, 90L, 90L, 140L, 380L, 90L, 90L, 140L), -1)
            "Ramp" -> if (vibrator.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(
                    longArrayOf(0L, 80L, 80L, 80L, 100L),
                    intArrayOf(0, 60, 125, 190, 255),
                    -1
                )
            } else {
                VibrationEffect.createWaveform(longArrayOf(0L, 70L, 60L, 120L, 60L, 200L), -1)
            }
            else -> VibrationEffect.createOneShot(220L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrator.vibrate(effect)
    }
}

private fun playToneAsync(freqHz: Double, durationMs: Int) {
    CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    ).launch {
        runCatching {
            val sampleRate = 44100
            val count = (sampleRate * durationMs) / 1000
            val buffer = ShortArray(count) { i ->
                (sin(2.0 * PI * i * freqHz / sampleRate) * Short.MAX_VALUE * 0.35).toInt().toShort()
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(buffer.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(buffer, 0, buffer.size)
            track.play()
            kotlinx.coroutines.delay(durationMs.toLong() + 80L)
            track.stop()
            track.release()
        }
    }
}

private fun launchSettingAction(context: Context, action: String) {
    val opened = runCatching {
        context.startActivity(Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        true
    }.getOrDefault(false)
    if (!opened) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        }
    }
}
