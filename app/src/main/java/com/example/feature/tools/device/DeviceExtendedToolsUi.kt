package com.example.feature.tools.device

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.InfoKeyValueRow
import com.example.core.ui.PermissionRationaleDialog
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// -----------------------------------------------------------------------------
// 1. DISPLAY INFO & TESTS (Refresh rates, Colors, Brightness, Touch Hz, Flicker)
// -----------------------------------------------------------------------------
@Composable
fun DisplayInfoAndTestsScreen(
    viewModel: DeviceExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val deviceInfo = remember { viewModel.deviceStatsCollector.collectSnapshot().device }

    var showColorTest by remember { mutableStateOf(false) }
    var colorIndex by remember { mutableIntStateOf(0) }
    var brightnessLevel by remember { mutableFloatStateOf(0.5f) }
    var touchRateHz by remember { mutableIntStateOf(0) }
    var peakTouchHz by remember { mutableIntStateOf(0) }
    var showFlickerCam by remember { mutableStateOf(false) }
    var showCamRationale by remember { mutableStateOf(false) }
    var flickerVariance by remember { mutableFloatStateOf(0f) }

    val camPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) showFlickerCam = true
    }

    DisposableEffect(Unit) {
        onDispose {
            activity?.window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = -1f // restore system brightness
                w.attributes = lp
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_display_info_tests"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "disp_specs") {
            CleanCard {
                Text("Display specifications", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                InfoKeyValueRow("Resolution", deviceInfo.resolution)
                InfoKeyValueRow("Density", "${deviceInfo.densityDpi} dpi")
                InfoKeyValueRow("Current refresh rate", "${deviceInfo.refreshInfo.currentHz} Hz")
                InfoKeyValueRow("Max supported rate", "${deviceInfo.refreshInfo.maxHz} Hz")
                InfoKeyValueRow("Supported rates", deviceInfo.refreshInfo.supportedRatesHz.joinToString(", ") { "${it} Hz" })
            }
        }

        item(key = "disp_colors") {
            CleanCard {
                Text("Color & uniformity test screens", style = MaterialTheme.typography.titleMedium)
                Text("Inspect tint, banding, burn-in and dead pixels across solid screens.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = { colorIndex = 0; showColorTest = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Launch color screens") }
            }
        }

        item(key = "disp_brightness") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Window brightness test", style = MaterialTheme.typography.titleMedium)
                    SubtleStatusChip("${(brightnessLevel * 100).roundToInt()}%")
                }
                Slider(
                    value = brightnessLevel,
                    onValueChange = { v ->
                        brightnessLevel = v
                        activity?.window?.let { w ->
                            val lp = w.attributes
                            lp.screenBrightness = v.coerceIn(0.01f, 1f)
                            w.attributes = lp
                        }
                    }
                )
            }
        }

        item(key = "disp_touch_hz") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Touch sampling rate test", style = MaterialTheme.typography.titleMedium)
                    SubtleStatusChip("${touchRateHz} Hz · Peak ${peakTouchHz} Hz")
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                var events = 0
                                var windowStart = System.nanoTime()
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    if (ev.changes.any { it.pressed }) {
                                        events++
                                        val now = System.nanoTime()
                                        val elapsedSec = (now - windowStart) / 1_000_000_000.0
                                        if (elapsedSec >= 0.4) {
                                            val hz = (events / elapsedSec).roundToInt()
                                            touchRateHz = hz
                                            if (hz > peakTouchHz) peakTouchHz = hz
                                            events = 0
                                            windowStart = now
                                        }
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Swipe your finger continuously here", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item(key = "disp_flicker") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Approximate PWM flicker check", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Point camera at another screen to inspect brightness variance. Approximate only — phone camera rolling shutter cannot replace an oscilloscope.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = {
                        if (showFlickerCam) {
                            showFlickerCam = false
                        } else {
                            val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                            if (ok) showFlickerCam = true else showCamRationale = true
                        }
                    }) {
                        Text(if (showFlickerCam) "Stop" else "Test")
                    }
                }
                if (showFlickerCam) {
                    Spacer(Modifier.height(10.dp))
                    FlickerCameraAnalyzerView(onVariance = { flickerVariance = it })
                    Spacer(Modifier.height(6.dp))
                    val rating = when {
                        flickerVariance < 4f -> "Low flicker detected"
                        flickerVariance < 14f -> "Moderate banding variance"
                        else -> "High banding / PWM modulation"
                    }
                    InfoKeyValueRow("Luma variance index", String.format(Locale.US, "%.1f (%s)", flickerVariance, rating))
                }
            }
        }
    }

    if (showCamRationale) {
        PermissionRationaleDialog(
            title = "Camera permission",
            message = "Camera access is used locally to observe luminance banding on external screens for the approximate flicker check.",
            confirmLabel = "Allow",
            onConfirm = { showCamRationale = false; camPermLauncher.launch(Manifest.permission.CAMERA) },
            onDismiss = { showCamRationale = false }
        )
    }

    if (showColorTest) {
        val colors = listOf(Color.Red, Color.Green, Color.Blue, Color.Cyan, Color.Magenta, Color.Yellow, Color.White, Color.Gray, Color.Black)
        Dialog(onDismissRequest = { showColorTest = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors[colorIndex % colors.size])
                    .clickable { if (colorIndex + 1 >= colors.size) showColorTest = false else colorIndex++ },
                contentAlignment = Alignment.BottomCenter
            ) {
                Text(
                    "Tap for next (${colorIndex + 1}/${colors.size})",
                    color = if (colors[colorIndex % colors.size] == Color.White || colors[colorIndex % colors.size] == Color.Yellow) Color.Black else Color.White,
                    modifier = Modifier.padding(24.dp)
                )
            }
        }
    }
}

@SuppressLint("UnsafeOptInUsageError")
@Composable
private fun FlickerCameraAnalyzerView(onVariance: (Float) -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                runCatching {
                    val provider = future.get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { proxy ->
                        val plane = proxy.planes.firstOrNull()
                        if (plane != null) {
                            val buf = plane.buffer
                            val step = (buf.remaining() / 240).coerceAtLeast(1)
                            var prev = -1
                            var diffSum = 0f
                            var count = 0
                            var pos = 0
                            while (pos < buf.remaining()) {
                                val y = buf.get(pos).toInt() and 0xFF
                                if (prev >= 0) {
                                    diffSum += abs(y - prev)
                                    count++
                                }
                                prev = y
                                pos += step
                            }
                            if (count > 0) {
                                previewView.post { onVariance(diffSum / count) }
                            }
                        }
                        proxy.close()
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
        modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(12.dp))
    )
}

// -----------------------------------------------------------------------------
// 2. CAMERA INFO (Camera2 Sensors, MP, Focal Length, Aperture, Hardware Level)
// -----------------------------------------------------------------------------
@Composable
fun CameraInfoScreen(
    viewModel: DeviceExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val cameras by viewModel.cameras.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadCameras() }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_camera_info"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (cameras.isEmpty()) {
            item(key = "cam_empty") {
                CleanEmptyState(Icons.Default.CameraAlt, "No cameras reported", "Camera2 API did not report any camera sensors on this device.")
            }
        } else {
            items(cameras, key = { it.id }) { cam ->
                CleanCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Camera #${cam.id} (${cam.facing})", style = MaterialTheme.typography.titleMedium)
                        SubtleStatusChip(cam.hardwareLevel)
                    }
                    Spacer(Modifier.height(8.dp))
                    InfoKeyValueRow("Sensor resolution", cam.megapixels)
                    InfoKeyValueRow("Focal lengths", cam.focalLengths)
                    InfoKeyValueRow("Apertures", cam.apertures)
                    InfoKeyValueRow("Capabilities", cam.capabilities)
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 3. AUDIO TOOLS (L/R Stereo Test, Mic Meter, 165 Hz Speaker Water-Eject Cleaner)
// -----------------------------------------------------------------------------
@SuppressLint("MissingPermission")
@Composable
fun AudioToolsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var micOn by remember { mutableStateOf(false) }
    var micLevel by remember { mutableFloatStateOf(0f) }
    var ejecting by remember { mutableStateOf(false) }
    var showMicRationale by remember { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) micOn = true
    }

    LaunchedEffect(micOn) {
        if (!micOn) { micLevel = 0f; return@LaunchedEffect }
        withContext(Dispatchers.IO) {
            val sr = 16000
            val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(1024)
            val rec = runCatching { AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf) }.getOrNull()
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { micOn = false; return@withContext }
            val buf = ShortArray(minBuf / 2)
            runCatching {
                rec.startRecording()
                while (isActive && micOn) {
                    val r = rec.read(buf, 0, buf.size)
                    if (r > 0) {
                        var peak = 0
                        for (i in 0 until r) peak = maxOf(peak, abs(buf[i].toInt()))
                        micLevel = (peak / 18000f).coerceIn(0f, 1f)
                    }
                }
            }
            runCatching { rec.stop(); rec.release() }
        }
    }

    DisposableEffect(Unit) { onDispose { micOn = false; ejecting = false } }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_audio_tools"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "audio_stereo") {
            CleanCard {
                Text("Left / right stereo speaker test", style = MaterialTheme.typography.titleMedium)
                Text("Play a pure 440 Hz tone isolated to each speaker channel.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { playStereoTone(440.0, 900, left = true, right = false) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Left")
                    }
                    OutlinedButton(onClick = { playStereoTone(440.0, 900, left = false, right = true) }, modifier = Modifier.weight(1f)) {
                        Text("Right")
                    }
                    FilledTonalButton(onClick = { playStereoTone(523.25, 900, left = true, right = true) }, modifier = Modifier.weight(1f)) {
                        Text("Both")
                    }
                }
            }
        }

        item(key = "audio_cleaner") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Speaker cleaner (water-eject tone)", style = MaterialTheme.typography.titleMedium)
                        Text("Plays a 165 Hz low-frequency vibration pulse for 6 seconds to help clear moisture.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(
                        enabled = !ejecting,
                        onClick = {
                            ejecting = true
                            playStereoTone(165.0, 6000, left = true, right = true, amplitude = 0.85) { ejecting = false }
                        }
                    ) {
                        Icon(Icons.Default.WaterDrop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (ejecting) "Running…" else "Eject")
                    }
                }
            }
        }

        item(key = "audio_mic") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Live microphone level meter", style = MaterialTheme.typography.titleMedium)
                        Text("Monitors local input amplitude — nothing is recorded.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(onClick = {
                        if (micOn) micOn = false
                        else {
                            val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (ok) micOn = true else showMicRationale = true
                        }
                    }) {
                        Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (micOn) "Stop" else "Start")
                    }
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(progress = { micLevel }, modifier = Modifier.fillMaxWidth().height(8.dp))
            }
        }
    }

    if (showMicRationale) {
        PermissionRationaleDialog(
            title = "Microphone permission",
            message = "A2Z DroidHub needs microphone access to show live input volume. Audio is never recorded or saved.",
            confirmLabel = "Allow",
            onConfirm = { showMicRationale = false; micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            onDismiss = { showMicRationale = false }
        )
    }
}

private fun playStereoTone(
    freqHz: Double,
    durationMs: Int,
    left: Boolean,
    right: Boolean,
    amplitude: Double = 0.4,
    onDone: (() -> Unit)? = null
) {
    CoroutineScope(Dispatchers.IO).launch {
        runCatching {
            val sr = 44100
            val frames = (sr * durationMs) / 1000
            val buf = ShortArray(frames * 2)
            for (i in 0 until frames) {
                val sample = (sin(2.0 * PI * i * freqHz / sr) * Short.MAX_VALUE * amplitude).toInt().toShort()
                buf[i * 2] = if (left) sample else 0
                buf[i * 2 + 1] = if (right) sample else 0
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(buf.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(buf, 0, buf.size)
            track.play()
            delay(durationMs.toLong() + 100L)
            track.stop()
            track.release()
        }
        withContext(Dispatchers.Main) { onDone?.invoke() }
    }
}

// -----------------------------------------------------------------------------
// 4. DECIBEL METER (Live dB Graph + Min/Max/Avg + Background Mic Service)
// -----------------------------------------------------------------------------
@Composable
fun DecibelMeterScreen(
    viewModel: DeviceExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val db by viewModel.decibelState.collectAsStateWithLifecycle()
    var showRationale by remember { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) DecibelMeterService.start(context)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_decibel_meter"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "db_main") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(String.format(Locale.US, "%.1f dB", db.currentDb), style = MaterialTheme.typography.displaySmall)
                        Text(
                            when {
                                !db.isRunning -> "Tap Start to measure live ambient sound"
                                db.currentDb < 40f -> "Quiet room"
                                db.currentDb < 65f -> "Normal conversation"
                                db.currentDb < 85f -> "Loud traffic / busy environment"
                                else -> "Very loud — hearing protection advised"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SubtleStatusChip("Min ${String.format(Locale.US, "%.1f", db.minDb)} dB")
                    SubtleStatusChip("Avg ${String.format(Locale.US, "%.1f", db.avgDb)} dB")
                    SubtleStatusChip("Max ${String.format(Locale.US, "%.1f", db.maxDb)} dB")
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (db.isRunning) DecibelMeterService.stop(context)
                            else {
                                val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                if (ok) DecibelMeterService.start(context) else showRationale = true
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(if (db.isRunning) "Stop" else "Start meter") }
                    OutlinedButton(onClick = { DecibelMeterService.resetStats(context) }) { Text("Reset") }
                }
            }
        }

        item(key = "db_graph") {
            CleanCard {
                Text("Live sound pressure graph (0–110 dB)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                val lineColor = MaterialTheme.colorScheme.primary
                val gridColor = MaterialTheme.colorScheme.outlineVariant
                Canvas(modifier = Modifier.fillMaxWidth().height(150.dp)) {
                    for (i in 0..4) {
                        val y = size.height * i / 4f
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                    val pts = db.history
                    if (pts.size >= 2) {
                        val path = Path()
                        pts.forEachIndexed { idx, v ->
                            val x = idx.toFloat() / (pts.size - 1) * size.width
                            val y = size.height * (1f - (v / 110f).coerceIn(0f, 1f))
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, lineColor, style = Stroke(width = 4f))
                    }
                }
            }
        }
    }

    if (showRationale) {
        PermissionRationaleDialog(
            title = "Microphone permission",
            message = "Decibel Meter measures sound levels in real time (and optionally in a foreground service). No audio is stored.",
            confirmLabel = "Allow",
            onConfirm = { showRationale = false; micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            onDismiss = { showRationale = false }
        )
    }
}

// -----------------------------------------------------------------------------
// 5. SENSOR TOOLS (Compass, 2D Spirit Level, Barometer & Altitude + Sensor Viewer)
// -----------------------------------------------------------------------------
@Composable
fun SensorCompassLevelScreen(
    viewModel: DeviceExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var azimuthDeg by remember { mutableFloatStateOf(0f) }
    var pitchDeg by remember { mutableFloatStateOf(0f) }
    var rollDeg by remember { mutableFloatStateOf(0f) }
    var pressureHpa by remember { mutableStateOf<Float?>(null) }

    DisposableEffect(context) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val gravity = FloatArray(3)
        val geomag = FloatArray(3)
        var hasGrav = false
        var hasMag = false
        val rMat = FloatArray(9)
        val orient = FloatArray(3)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, gravity, 0, 3)
                        hasGrav = true
                        rollDeg = (Math.toDegrees(kotlin.math.atan2(event.values[0].toDouble(), event.values[2].toDouble()))).toFloat()
                        pitchDeg = (Math.toDegrees(kotlin.math.atan2(event.values[1].toDouble(), event.values[2].toDouble()))).toFloat()
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, geomag, 0, 3)
                        hasMag = true
                    }
                    Sensor.TYPE_PRESSURE -> pressureHpa = event.values[0]
                }
                if (hasGrav && hasMag && SensorManager.getRotationMatrix(rMat, null, gravity, geomag)) {
                    SensorManager.getOrientation(rMat, orient)
                    azimuthDeg = ((Math.toDegrees(orient[0].toDouble()) + 360.0) % 360.0).toFloat()
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        sm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        sm?.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { sm?.unregisterListener(listener) }
    }

    val cardinal = when (((azimuthDeg + 22.5f) / 45f).toInt() % 8) {
        0 -> "N"; 1 -> "NE"; 2 -> "E"; 3 -> "SE"; 4 -> "S"; 5 -> "SW"; 6 -> "W"; else -> "NW"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_sensor_tools"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "sens_compass") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Compass", style = MaterialTheme.typography.titleMedium)
                    SubtleStatusChip("${azimuthDeg.roundToInt()}° $cardinal")
                }
                Spacer(Modifier.height(10.dp))
                val primary = MaterialTheme.colorScheme.primary
                val outline = MaterialTheme.colorScheme.outlineVariant
                Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(140.dp)) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val radius = size.minDimension / 2f - 8f
                        drawCircle(outline, radius = radius, center = center, style = Stroke(3f))
                        val rad = Math.toRadians((-azimuthDeg - 90f).toDouble())
                        val tip = Offset(center.x + (radius - 12f) * cos(rad).toFloat(), center.y + (radius - 12f) * sin(rad).toFloat())
                        drawLine(primary, center, tip, strokeWidth = 8f)
                        drawCircle(primary, radius = 8f, center = center)
                    }
                }
            }
        }

        item(key = "sens_level") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Spirit level", style = MaterialTheme.typography.titleMedium)
                    SubtleStatusChip("X ${rollDeg.roundToInt()}° · Y ${pitchDeg.roundToInt()}°")
                }
                Spacer(Modifier.height(10.dp))
                val primary = MaterialTheme.colorScheme.primary
                val ring = MaterialTheme.colorScheme.outlineVariant
                Box(Modifier.fillMaxWidth().height(130.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(120.dp)) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxR = size.minDimension / 2f - 14f
                        drawCircle(ring, radius = maxR, center = center, style = Stroke(3f))
                        drawCircle(ring, radius = 14f, center = center, style = Stroke(2f))
                        val dx = (rollDeg / 45f).coerceIn(-1f, 1f) * (maxR - 14f)
                        val dy = (pitchDeg / 45f).coerceIn(-1f, 1f) * (maxR - 14f)
                        drawCircle(primary, radius = 14f, center = Offset(center.x - dx, center.y + dy))
                    }
                }
            }
        }

        item(key = "sens_baro") {
            CleanCard {
                Text("Barometer & altitude", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                val p = pressureHpa
                if (p != null) {
                    InfoKeyValueRow("Atmospheric pressure", String.format(Locale.US, "%.1f hPa", p))
                    InfoKeyValueRow("Estimated altitude", "${DeviceExtendedViewModel.approxAltitudeFromPressure(p)} m")
                } else {
                    Text("Barometer sensor not supported by this device.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item(key = "sens_all_header") {
            SectionHeader("All device sensors")
        }

        val sensors = viewModel.deviceStatsCollector.collectSnapshot().sensors
        items(sensors, key = { "${it.typeName}_${it.name}" }) { s ->
            CleanCard {
                Text(s.name, style = MaterialTheme.typography.titleMedium)
                Text("${s.typeName} · ${s.vendor} · ${String.format(Locale.US, "%.2f mA", s.powerMa)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 6. SIGNAL INFO (Network Type, Cell Info, 5G Band & History Graph)
// -----------------------------------------------------------------------------
@Composable
fun SignalInfoScreen(
    viewModel: DeviceExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val signal by viewModel.signal.collectAsStateWithLifecycle()
    var showRationale by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.refreshSignal()
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            viewModel.refreshSignal()
            delay(2_500L)
        }
    }

    val needsPerms = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_signal_info"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (needsPerms) {
            item(key = "sig_perm") {
                CleanCard {
                    Text("Cell telemetry permissions", style = MaterialTheme.typography.titleMedium)
                    Text("Grant Phone State and Location to read live signal strength (dBm), 4G/5G band info, and nearby cell towers.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(onClick = { showRationale = true }) { Text("Grant permissions") }
                }
            }
        }

        item(key = "sig_card") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Cellular signal", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = viewModel::refreshSignal) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh signal")
                    }
                }
                InfoKeyValueRow("Operator", signal.operatorName)
                InfoKeyValueRow("Network type", signal.networkType)
                InfoKeyValueRow("Signal strength", signal.dbm?.let { "$it dBm" } ?: "Not available")
                InfoKeyValueRow("Band / channel", signal.bandInfo)
                InfoKeyValueRow("Cell info", signal.cellSummary)
            }
        }

        item(key = "sig_graph") {
            CleanCard {
                Text("Signal strength history (-130 to -50 dBm)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                val lineColor = MaterialTheme.colorScheme.primary
                val gridColor = MaterialTheme.colorScheme.outlineVariant
                Canvas(Modifier.fillMaxWidth().height(130.dp)) {
                    for (i in 0..3) {
                        val y = size.height * i / 3f
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                    val pts = signal.historyDbm
                    if (pts.size >= 2) {
                        val p = Path()
                        pts.forEachIndexed { idx, v ->
                            val x = idx.toFloat() / (pts.size - 1) * size.width
                            val norm = ((v + 130f) / 80f).coerceIn(0f, 1f)
                            val y = size.height * (1f - norm)
                            if (idx == 0) p.moveTo(x, y) else p.lineTo(x, y)
                        }
                        drawPath(p, lineColor, style = Stroke(width = 4f))
                    }
                }
            }
        }
    }

    if (showRationale) {
        PermissionRationaleDialog(
            title = "Phone state & location",
            message = "Android requires Phone State and Fine Location to read cellular tower IDs, 5G NR band info, and signal strength. All data stays on your device.",
            confirmLabel = "Allow",
            onConfirm = {
                showRationale = false
                permLauncher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ACCESS_FINE_LOCATION))
            },
            onDismiss = { showRationale = false }
        )
    }
}

// -----------------------------------------------------------------------------
// 7. SECURITY CHECK (Patch Age, Root/Bootloader, Encryption, Dev/ADB, Lock, Unknown)
// -----------------------------------------------------------------------------
@Composable
fun SecurityCheckScreen(
    viewModel: DeviceExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val items by viewModel.securityItems.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.runSecurityAudit() }

    val goodCount = items.count { it.status == "GOOD" }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_security_check"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "sec_summary") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Device security audit", style = MaterialTheme.typography.titleMedium)
                            Text("$goodCount of ${items.size} checks passed cleanly", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = viewModel::runSecurityAudit) {
                        Icon(Icons.Default.Refresh, contentDescription = "Recheck")
                    }
                }
            }
        }

        items(items, key = { it.id }) { check ->
            val (container, content) = when (check.status) {
                "GOOD" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                "WARNING" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                else -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
            }
            CleanCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(check.title, style = MaterialTheme.typography.titleMedium)
                        Text(check.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    SubtleStatusChip(check.status, containerColor = container, contentColor = content)
                }
            }
        }
    }
}
