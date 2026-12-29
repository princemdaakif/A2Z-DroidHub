package com.example.feature.media

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.yausername.ffmpeg.FFmpeg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Document Scanner (CameraX capture + manual crop + contrast enhance) saving strictly as JPEG (no PDF).
 */
@Composable
fun DocumentScannerScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission = granted }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var horizontalCropPct by remember { mutableFloatStateOf(0.05f) }
    var verticalCropPct by remember { mutableFloatStateOf(0.05f) }
    var enhanceContrast by remember { mutableStateOf(true) }
    var statusMessage by remember { mutableStateOf("Align document in camera preview and tap Capture, or pick a photo.") }
    var isBusy by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { decodeScaledBitmap(context, uri, 2048) }
                if (bmp != null) {
                    capturedBitmap = bmp
                    statusMessage = "Photo loaded. Adjust crop margins and tap Save JPEG."
                } else {
                    statusMessage = "Could not open selected image."
                }
            }
        }
    }

    val previewBitmap = remember(capturedBitmap, horizontalCropPct, verticalCropPct, enhanceContrast) {
        capturedBitmap?.let { src ->
            applyDocumentCropAndEnhance(src, horizontalCropPct, verticalCropPct, enhanceContrast)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        item {
            DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.DocumentScanner, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Document Scanner (JPEG)", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            statusMessage,
                            style = DsType.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (capturedBitmap == null) {
            item {
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    if (hasCameraPermission) {
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx)
                                val future = ProcessCameraProvider.getInstance(ctx)
                                future.addListener({
                                    runCatching {
                                        val provider = future.get()
                                        val preview = Preview.Builder().build().also {
                                            it.surfaceProvider = previewView.surfaceProvider
                                        }
                                        val capture = ImageCapture.Builder()
                                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                            .build()
                                        imageCapture = capture
                                        provider.unbindAll()
                                        provider.bindToLifecycle(
                                            lifecycleOwner,
                                            CameraSelector.DEFAULT_BACK_CAMERA,
                                            preview,
                                            capture
                                        )
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(340.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
                        ) {
                            Text("Camera permission needed to scan documents.", style = DsType.bodyMedium)
                            Button(
                                onClick = { cameraPermLauncher.launch(Manifest.permission.CAMERA) },
                                modifier = Modifier.testTag("doc_scanner_grant_camera")
                            ) { Text("Grant Camera Permission") }
                        }
                    }

                    Spacer(Modifier.height(DsSpace.md))
                    Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = hasCameraPermission && !isBusy,
                            onClick = {
                                val cap = imageCapture ?: return@Button
                                isBusy = true
                                val tmpFile = File(context.cacheDir, "doc_scan_${System.currentTimeMillis()}.jpg")
                                val opts = ImageCapture.OutputFileOptions.Builder(tmpFile).build()
                                cap.takePicture(
                                    opts,
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                            scope.launch {
                                                val bmp = withContext(Dispatchers.IO) {
                                                    BitmapFactory.decodeFile(tmpFile.absolutePath)
                                                }
                                                runCatching { tmpFile.delete() }
                                                capturedBitmap = bmp
                                                statusMessage = if (bmp != null) {
                                                    "Captured! Adjust crop margins and save as JPEG."
                                                } else "Capture failed."
                                                isBusy = false
                                            }
                                        }

                                        override fun onError(exception: ImageCaptureException) {
                                            isBusy = false
                                            statusMessage = "Capture failed: ${exception.message}"
                                        }
                                    }
                                )
                            },
                            modifier = Modifier.weight(1f).testTag("doc_scanner_capture_btn")
                        ) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Capture")
                        }
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.weight(1f).testTag("doc_scanner_pick_btn")
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Gallery")
                        }
                    }
                }
            }
        } else {
            item {
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    previewBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Cropped document preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.08f))
                        )
                    }

                    Spacer(Modifier.height(DsSpace.md))
                    Text("Horizontal Crop Margin: ${(horizontalCropPct * 100).roundToInt()}%", style = DsType.labelMedium)
                    Slider(
                        value = horizontalCropPct,
                        onValueChange = { horizontalCropPct = it },
                        valueRange = 0f..0.35f
                    )

                    Text("Vertical Crop Margin: ${(verticalCropPct * 100).roundToInt()}%", style = DsType.labelMedium)
                    Slider(
                        value = verticalCropPct,
                        onValueChange = { verticalCropPct = it },
                        valueRange = 0f..0.35f
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Enhance Document Contrast", style = DsType.bodyMedium)
                        Switch(checked = enhanceContrast, onCheckedChange = { enhanceContrast = it })
                    }

                    Spacer(Modifier.height(DsSpace.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                capturedBitmap = null
                                statusMessage = "Ready to capture next document."
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Retake") }
                        Button(
                            enabled = !isBusy && previewBitmap != null,
                            onClick = {
                                val toSave = previewBitmap ?: return@Button
                                isBusy = true
                                scope.launch {
                                    val saved = withContext(Dispatchers.IO) {
                                        saveBitmapToGallery(
                                            context = context,
                                            bitmap = toSave,
                                            fileName = "DroidHub_Scan_${System.currentTimeMillis()}.jpg",
                                            mimeType = "image/jpeg",
                                            subFolder = "Pictures/DroidHub_Scans",
                                            format = Bitmap.CompressFormat.JPEG,
                                            quality = 92
                                        )
                                    }
                                    isBusy = false
                                    statusMessage = if (saved != null) {
                                        "Saved JPEG to Pictures/DroidHub_Scans!"
                                    } else "Failed to save JPEG."
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("doc_scanner_save_jpeg_btn")
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Save JPEG")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Video Trimmer & GIF Maker powered by the FFmpeg binary bundled via youtubedl-android.
 */
@Composable
fun GifAndVideoTrimmerScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var startSeconds by remember { mutableStateOf("0") }
    var endSeconds by remember { mutableStateOf("5") }
    var gifFps by remember { mutableStateOf("12") }
    var gifWidth by remember { mutableStateOf("480") }
    var isProcessing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("Pick a video to trim as MP4 or convert a short clip into an animated GIF.") }

    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedVideoUri = uri
            statusMessage = "Video selected. Set start & end seconds, then choose Trim Video or Create GIF."
        }
    }

    fun runFfmpegJob(asGif: Boolean) {
        val uri = selectedVideoUri ?: return
        val start = startSeconds.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        val end = endSeconds.toDoubleOrNull()?.coerceAtLeast(start + 0.5) ?: (start + 5.0)
        val duration = (end - start).coerceAtLeast(0.5)
        val fps = gifFps.toIntOrNull()?.coerceIn(5, 24) ?: 12
        val width = gifWidth.toIntOrNull()?.coerceIn(240, 720) ?: 480

        isProcessing = true
        statusMessage = if (asGif) "Initializing FFmpeg & creating GIF..." else "Initializing FFmpeg & trimming video..."

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    runCatching { FFmpeg.getInstance().init(context.applicationContext) }
                    val ffmpegBin = resolveFfmpegExecutable(context)
                        ?: error("Bundled FFmpeg binary not found on this device ABI.")

                    val inputTmp = File(context.cacheDir, "ffmpeg_in_${System.currentTimeMillis()}.mp4")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        inputTmp.outputStream().use { out -> input.copyTo(out, 65536) }
                    } ?: error("Cannot read selected video")

                    val outExt = if (asGif) "gif" else "mp4"
                    val outTmp = File(context.cacheDir, "ffmpeg_out_${System.currentTimeMillis()}.$outExt")

                    val cmd = if (asGif) {
                        listOf(
                            ffmpegBin.absolutePath,
                            "-y",
                            "-ss", String.format(Locale.US, "%.2f", start),
                            "-t", String.format(Locale.US, "%.2f", duration.coerceAtMost(20.0)),
                            "-i", inputTmp.absolutePath,
                            "-vf", "fps=$fps,scale=$width:-1:flags=lanczos,split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse",
                            outTmp.absolutePath
                        )
                    } else {
                        listOf(
                            ffmpegBin.absolutePath,
                            "-y",
                            "-ss", String.format(Locale.US, "%.2f", start),
                            "-t", String.format(Locale.US, "%.2f", duration),
                            "-i", inputTmp.absolutePath,
                            "-c", "copy",
                            outTmp.absolutePath
                        )
                    }

                    val pb = ProcessBuilder(cmd).redirectErrorStream(true)
                    val env = pb.environment()
                    val nativeDir = context.applicationInfo.nativeLibraryDir
                    val pkgLibDir = File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib").absolutePath
                    env["LD_LIBRARY_PATH"] = listOfNotNull(nativeDir, pkgLibDir, env["LD_LIBRARY_PATH"]).joinToString(":")

                    val process = pb.start()
                    val outputLog = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
                    val exitCode = process.waitFor()
                    runCatching { inputTmp.delete() }

                    if (exitCode != 0 || !outTmp.exists() || outTmp.length() == 0L) {
                        runCatching { outTmp.delete() }
                        error("FFmpeg failed (code $exitCode): ${outputLog.takeLast(180)}")
                    }

                    val savedUri = saveFileToMediaStore(
                        context = context,
                        sourceFile = outTmp,
                        displayName = if (asGif) "DroidHub_${System.currentTimeMillis()}.gif" else "DroidHub_Trim_${System.currentTimeMillis()}.mp4",
                        mimeType = if (asGif) "image/gif" else "video/mp4",
                        isVideo = !asGif,
                        relativeSubFolder = if (asGif) "Pictures/DroidHub_GIFs" else "Movies/DroidHub"
                    )
                    runCatching { outTmp.delete() }
                    if (savedUri == null) error("Could not save output to gallery")
                    if (asGif) "GIF saved to Pictures/DroidHub_GIFs!" else "Trimmed video saved to Movies/DroidHub!"
                }
            }
            isProcessing = false
            statusMessage = result.getOrElse { "Error: ${it.message}" }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        item {
            DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.GifBox, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("GIF Maker & Video Trimmer", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Powered by bundled FFmpeg (youtubedl-android).",
                            style = DsType.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(DsSpace.sm))
                Text(statusMessage, style = DsType.bodySmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(DsSpace.sm))
                FilledTonalButton(
                    onClick = {
                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    },
                    modifier = Modifier.fillMaxWidth().testTag("pick_video_trim_btn")
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (selectedVideoUri == null) "Pick Video" else "Change Selected Video")
                }
            }
        }

        item {
            DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Text("Clip Range & GIF Settings", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(DsSpace.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startSeconds,
                        onValueChange = { startSeconds = it },
                        label = { Text("Start (sec)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endSeconds,
                        onValueChange = { endSeconds = it },
                        label = { Text("End (sec)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(DsSpace.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = gifFps,
                        onValueChange = { gifFps = it },
                        label = { Text("GIF FPS (5-24)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = gifWidth,
                        onValueChange = { gifWidth = it },
                        label = { Text("GIF Width (px)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(DsSpace.md))
                if (isProcessing) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.width(12.dp))
                        Text("Processing with FFmpeg...", style = DsType.bodySmall)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = selectedVideoUri != null,
                            onClick = { runFfmpegJob(asGif = false) },
                            modifier = Modifier.weight(1f).testTag("trim_video_btn")
                        ) {
                            Icon(Icons.Rounded.ContentCut, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Trim MP4")
                        }
                        FilledTonalButton(
                            enabled = selectedVideoUri != null,
                            onClick = { runFfmpegJob(asGif = true) },
                            modifier = Modifier.weight(1f).testTag("make_gif_btn")
                        ) {
                            Icon(Icons.Rounded.GifBox, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Create GIF")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Background Remover powered by Google ML Kit Subject Segmentation, saving a transparent PNG.
 */
@Composable
fun BackgroundRemoverScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var cutoutBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("Pick a photo with a clear subject to remove its background offline.") }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) { decodeScaledBitmap(context, uri, 1600) }
                sourceBitmap = bmp
                cutoutBitmap = null
                statusMessage = if (bmp != null) {
                    "Image loaded. Tap Remove Background to extract the subject."
                } else "Could not decode image."
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        item {
            DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Background Remover (Transparent PNG)", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            statusMessage,
                            style = DsType.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(DsSpace.sm))
                FilledTonalButton(
                    onClick = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().testTag("bg_remover_pick_btn")
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Pick Photo")
                }
            }
        }

        val shown = cutoutBitmap ?: sourceBitmap
        if (shown != null) {
            item {
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(com.example.core.ui.droidHubTokens().cardSub),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = shown.asImageBitmap(),
                            contentDescription = "Subject cutout preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(Modifier.height(DsSpace.md))
                    if (isProcessing) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator()
                            Spacer(Modifier.width(12.dp))
                            Text("Running ML Kit Subject Segmentation...", style = DsType.bodySmall)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    val src = sourceBitmap ?: return@Button
                                    isProcessing = true
                                    statusMessage = "Segmenting subject..."
                                    scope.launch {
                                        val segResult = runSubjectSegmentation(src)
                                        isProcessing = false
                                        segResult.onSuccess { fg ->
                                            cutoutBitmap = fg
                                            statusMessage = "Background removed! Tap Save PNG to export with transparency."
                                        }.onFailure { err ->
                                            statusMessage = "Segmentation failed (Play Services may be downloading the model): ${err.message}"
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("bg_remover_run_btn")
                            ) {
                                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Remove BG")
                            }

                            OutlinedButton(
                                enabled = cutoutBitmap != null,
                                onClick = {
                                    val pngBmp = cutoutBitmap ?: return@OutlinedButton
                                    scope.launch {
                                        val saved = withContext(Dispatchers.IO) {
                                            saveBitmapToGallery(
                                                context = context,
                                                bitmap = pngBmp,
                                                fileName = "DroidHub_Cutout_${System.currentTimeMillis()}.png",
                                                mimeType = "image/png",
                                                subFolder = "Pictures/DroidHub_Cutouts",
                                                format = Bitmap.CompressFormat.PNG,
                                                quality = 100
                                            )
                                        }
                                        statusMessage = if (saved != null) {
                                            "Saved transparent PNG to Pictures/DroidHub_Cutouts!"
                                        } else "Failed to save PNG."
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("bg_remover_save_png_btn")
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Save PNG")
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun runSubjectSegmentation(bitmap: Bitmap): Result<Bitmap> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
        return Result.failure(UnsupportedOperationException("Background removal requires Android 7.0 (API 24) or newer."))
    }
    return suspendCancellableCoroutine { cont ->
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundBitmap()
            .build()
        val segmenter = SubjectSegmentation.getClient(options)
        val image = InputImage.fromBitmap(bitmap, 0)
        segmenter.process(image)
            .addOnSuccessListener { result ->
                val fg = result.foregroundBitmap
                segmenter.close()
                if (cont.isActive) {
                    if (fg != null) cont.resume(Result.success(fg))
                    else cont.resume(Result.failure(IllegalStateException("No foreground subject detected.")))
                }
            }
            .addOnFailureListener { err ->
                segmenter.close()
                if (cont.isActive) cont.resume(Result.failure(err))
            }
    }
}

private fun resolveFfmpegExecutable(context: Context): File? {
    val candidates = listOf(
        File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/bin/ffmpeg"),
        File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
    )
    return candidates.firstOrNull { it.exists() && it.canExecute() }
        ?: candidates.firstOrNull { it.exists() }
}

private fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? = runCatching {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    var sample = 1
    while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
        sample *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
}.getOrNull()

private fun applyDocumentCropAndEnhance(
    src: Bitmap,
    hMarginPct: Float,
    vMarginPct: Float,
    enhance: Boolean
): Bitmap {
    val left = (src.width * hMarginPct).roundToInt().coerceIn(0, src.width / 2 - 1)
    val top = (src.height * vMarginPct).roundToInt().coerceIn(0, src.height / 2 - 1)
    val width = (src.width - left * 2).coerceAtLeast(16)
    val height = (src.height - top * 2).coerceAtLeast(16)
    val cropped = Bitmap.createBitmap(src, left, top, width, height, Matrix(), true)
    if (!enhance) return cropped

    val out = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val contrast = 1.25f
    val translate = (-0.5f * contrast + 0.5f) * 255f
    val cm = ColorMatrix(
        floatArrayOf(
            contrast, 0f, 0f, 0f, translate,
            0f, contrast, 0f, 0f, translate,
            0f, 0f, contrast, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
    val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
    canvas.drawBitmap(cropped, 0f, 0f, paint)
    return out
}

private fun saveBitmapToGallery(
    context: Context,
    bitmap: Bitmap,
    fileName: String,
    mimeType: String,
    subFolder: String,
    format: Bitmap.CompressFormat,
    quality: Int
): Uri? = runCatching {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Images.Media.MIME_TYPE, mimeType)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, subFolder)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    resolver.openOutputStream(uri)?.use { out ->
        bitmap.compress(format, quality, out)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }
    uri
}.getOrNull()

private fun saveFileToMediaStore(
    context: Context,
    sourceFile: File,
    displayName: String,
    mimeType: String,
    isVideo: Boolean,
    relativeSubFolder: String
): Uri? = runCatching {
    val collection = if (isVideo) {
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    } else {
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeSubFolder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(collection, values) ?: return null
    resolver.openOutputStream(uri)?.use { out ->
        sourceFile.inputStream().use { input -> input.copyTo(out, 65536) }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }
    uri
}.getOrNull()
