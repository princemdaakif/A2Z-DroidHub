package com.example.feature.tools.system

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.DsHeroCard
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 18) Screen Recorder UI with MediaProjection capture and saved recordings gallery.
 */
@Composable
fun ScreenRecorderToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val recording by ScreenRecorderService.isRecording.collectAsStateWithLifecycle()
    val elapsed by ScreenRecorderService.elapsedSec.collectAsStateWithLifecycle()
    val lastSaved by ScreenRecorderService.lastSavedPath.collectAsStateWithLifecycle()
    val lastError by ScreenRecorderService.lastError.collectAsStateWithLifecycle()

    var recordings by remember(lastSaved, recording) {
        mutableStateOf(
            ScreenRecorderService.recordingsDir(context).listFiles()
                ?.filter { it.isFile && it.extension.equals("mp4", true) }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
        )
    }

    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) {
            ScreenRecorderService.start(context, res.resultCode, data, cfg.recorderQuality, cfg.recorderMicEnabled)
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text(
                if (recording) String.format(Locale.US, "Recording · %02d:%02d", elapsed / 60, elapsed % 60) else "Screen Recorder",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Uses Android MediaProjection with floating stop pill. Saved privately to DroidHub Movies.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (lastError != null) {
                Text(lastError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(10.dp))
            if (recording) {
                Button(
                    onClick = { ScreenRecorderService.stop(context) },
                    modifier = Modifier.fillMaxWidth().testTag("screen_rec_stop_btn")
                ) { Text("Stop Recording") }
            } else {
                Button(
                    onClick = {
                        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (cfg.recorderMicEnabled && !hasMic) {
                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            projectionLauncher.launch(mpm.createScreenCaptureIntent())
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("screen_rec_start_btn")
                ) { Text("Start Screen Recording") }
            }
        }

        CleanCard {
            Text("Video quality", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("720P", "1080P").forEach { q ->
                    FilterChip(
                        selected = cfg.recorderQuality == q,
                        onClick = { viewModel.updateConfig { it.copy(recorderQuality = q) } },
                        label = { Text(q) }
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Record microphone audio", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = cfg.recorderMicEnabled, onCheckedChange = { v -> viewModel.updateConfig { it.copy(recorderMicEnabled = v) } })
            }
        }

        CleanCard {
            Text("Recordings (${recordings.size})", style = MaterialTheme.typography.titleMedium)
            if (recordings.isEmpty()) {
                Text("No screen recordings yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                recordings.take(15).forEach { file ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(file.name, style = MaterialTheme.typography.bodyMedium)
                            Text("${file.length() / 1024} KB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = { shareLocalFile(context, file, "video/mp4") }) { Text("Share") }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(onClick = {
                            file.delete()
                            recordings = recordings.filterNot { it.absolutePath == file.absolutePath }
                        }) { Text("Delete") }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

/**
 * 19) Smart Screenshot Tools (Photo Picker + On-device ML Kit OCR + Share).
 */
@Composable
fun SmartScreenshotToolScreen() {
    val context = LocalContext.current
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var pickedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var ocrText by remember { mutableStateOf("") }
    var isScanning by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            pickedUri = uri
            ocrText = ""
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    pickedBitmap = BitmapFactory.decodeStream(stream)
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text("Smart Screenshot & OCR", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "Pick any screenshot with the zero-permission Android Photo Picker to extract text on-device with ML Kit OCR.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.weight(1f).testTag("smart_screenshot_pick_btn")
                ) { Text("Pick Screenshot") }
                if (com.example.core.flavor.FlavorFeatures.isFullVersion &&
                    com.example.core.flavor.PlatformBridge.isAccessibilityConnected.value &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ) {
                    FilledTonalButton(
                        onClick = {
                            com.example.core.flavor.PlatformBridge.performGlobalTakeScreenshot()
                        }
                    ) { Text("Capture Now") }
                }
            }
        }

        pickedBitmap?.let { bmp ->
            CleanCard {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Selected screenshot preview",
                    modifier = Modifier.fillMaxWidth().height(220.dp)
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        isScanning = true
                        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                        val image = InputImage.fromBitmap(bmp, 0)
                        recognizer.process(image)
                            .addOnSuccessListener { result ->
                                ocrText = result.text.ifBlank { "No readable text found in this image." }
                                isScanning = false
                            }
                            .addOnFailureListener {
                                ocrText = "OCR could not process this image."
                                isScanning = false
                            }
                    },
                    enabled = !isScanning,
                    modifier = Modifier.fillMaxWidth().testTag("smart_screenshot_ocr_btn")
                ) { Text(if (isScanning) "Extracting text…" else "Extract Text (OCR)") }
            }
        }

        if (ocrText.isNotBlank()) {
            CleanCard {
                Text("Extracted text", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(ocrText, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("OCR text", ocrText))
                        Toast.makeText(context, "Copied extracted text", Toast.LENGTH_SHORT).show()
                    }) { Text("Copy") }
                    OutlinedButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, ocrText)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(Intent.createChooser(send, "Share text").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text("Share") }
                }
            }
        }
    }
}

/**
 * 20) Magnifier (CameraX live zoom, torch, freeze frame, brightness/contrast).
 */
@Composable
fun MagnifierToolScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var zoomLinear by remember { mutableFloatStateOf(0.25f) }
    var torchOn by remember { mutableStateOf(false) }
    var frozenBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var contrast by remember { mutableFloatStateOf(1.0f) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
    }

    LaunchedEffect(zoomLinear, cameraRef) {
        cameraRef?.cameraControl?.setLinearZoom(zoomLinear.coerceIn(0f, 1f))
    }
    LaunchedEffect(torchOn, cameraRef) {
        cameraRef?.cameraControl?.enableTorch(torchOn)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!hasCameraPerm) {
            PermissionInlineCard(
                reason = "Camera permission is needed to magnify small text and objects live.",
                actionLabel = "Allow Camera",
                onClick = { permLauncher.launch(Manifest.permission.CAMERA) }
            )
            return@Column
        }

        CleanCard {
            Box(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                if (frozenBitmap != null) {
                    val matrix = ColorMatrix().apply {
                        setToScale(contrast, contrast, contrast, 1f)
                    }
                    Image(
                        bitmap = frozenBitmap!!.asImageBitmap(),
                        contentDescription = "Frozen magnifier image",
                        colorFilter = ColorFilter.colorMatrix(matrix),
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            PreviewView(ctx).also { pv ->
                                previewViewRef = pv
                                val future = ProcessCameraProvider.getInstance(ctx)
                                future.addListener({
                                    val provider = runCatching { future.get() }.getOrNull() ?: return@addListener
                                    val preview = Preview.Builder().build().also {
                                        it.setSurfaceProvider(pv.surfaceProvider)
                                    }
                                    runCatching {
                                        provider.unbindAll()
                                        cameraRef = provider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview
                                        )
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                            }
                        }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Zoom: ${(zoomLinear * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
            Slider(value = zoomLinear, onValueChange = { zoomLinear = it }, valueRange = 0f..1f)
            if (frozenBitmap != null) {
                Text("Contrast boost: ${String.format(Locale.US, "%.1fx", contrast)}", style = MaterialTheme.typography.bodyMedium)
                Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.8f..2.0f)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        frozenBitmap = if (frozenBitmap == null) previewViewRef?.bitmap else null
                    },
                    modifier = Modifier.weight(1f).testTag("magnifier_freeze_btn")
                ) { Text(if (frozenBitmap == null) "Freeze Frame" else "Unfreeze") }
                FilledTonalButton(
                    onClick = { torchOn = !torchOn },
                    modifier = Modifier.weight(1f).testTag("magnifier_torch_btn")
                ) { Text(if (torchOn) "Torch Off" else "Torch On") }
            }
        }
    }
}

/**
 * 21) Voice Recorder (MediaRecorder + live waveform + playback + share + delete).
 */
@Composable
fun VoiceRecorderToolScreen() {
    val context = LocalContext.current
    val dir = remember {
        File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir, "DroidHubVoice").apply { mkdirs() }
    }
    var hasMicPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var isRecording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playingFile by remember { mutableStateOf<String?>(null) }
    val amplitudes = remember { mutableStateListOf<Float>() }
    var files by remember { mutableStateOf(dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPerm = granted
    }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
            amplitudes.add((amp / 32767f).coerceIn(0.05f, 1f))
            if (amplitudes.size > 48) amplitudes.removeAt(0)
            delay(120L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            runCatching { player?.release() }
        }
    }

    val waveColor = MaterialTheme.colorScheme.primary

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!hasMicPerm) {
            PermissionInlineCard(
                reason = "Microphone permission is needed to record voice memos.",
                actionLabel = "Allow Mic",
                onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
            )
            return@Column
        }

        DsHeroCard {
            Text(if (isRecording) "Recording voice note…" else "Voice Recorder", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Canvas(modifier = Modifier.fillMaxWidth().height(64.dp)) {
                val barCount = amplitudes.size.coerceAtLeast(1)
                val step = size.width / 48f
                amplitudes.forEachIndexed { idx, v ->
                    val h = (v * size.height).coerceAtLeast(6f)
                    val x = idx * step + step / 2f
                    drawLine(
                        color = waveColor,
                        start = Offset(x, (size.height - h) / 2f),
                        end = Offset(x, (size.height + h) / 2f),
                        strokeWidth = 6f
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    if (isRecording) {
                        runCatching { recorder?.stop() }
                        runCatching { recorder?.release() }
                        recorder = null
                        isRecording = false
                        files = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
                    } else {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                        val out = File(dir, "Voice_$stamp.m4a")
                        @Suppress("DEPRECATION")
                        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
                        runCatching {
                            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
                            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                            mr.setAudioSamplingRate(44100)
                            mr.setAudioEncodingBitRate(128_000)
                            mr.setOutputFile(out.absolutePath)
                            mr.prepare()
                            mr.start()
                            amplitudes.clear()
                            recorder = mr
                            isRecording = true
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("voice_recorder_btn")
            ) { Text(if (isRecording) "Stop & Save" else "Start Recording") }
        }

        CleanCard {
            Text("Saved voice notes (${files.size})", style = MaterialTheme.typography.titleMedium)
            if (files.isEmpty()) {
                Text("No voice recordings saved yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                files.take(20).forEach { file ->
                    val isThisPlaying = playingFile == file.absolutePath
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(file.name, style = MaterialTheme.typography.bodyMedium)
                            Text("${file.length() / 1024} KB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = {
                            if (isThisPlaying) {
                                runCatching { player?.stop(); player?.release() }
                                player = null
                                playingFile = null
                            } else {
                                runCatching { player?.release() }
                                player = MediaPlayer().apply {
                                    setDataSource(file.absolutePath)
                                    setOnCompletionListener { playingFile = null }
                                    prepare()
                                    start()
                                }
                                playingFile = file.absolutePath
                            }
                        }) { Text(if (isThisPlaying) "Stop" else "Play") }
                        Spacer(Modifier.width(4.dp))
                        OutlinedButton(onClick = { shareLocalFile(context, file, "audio/mp4") }) { Text("Share") }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

private fun shareLocalFile(context: Context, file: File, mime: String) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share file").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
