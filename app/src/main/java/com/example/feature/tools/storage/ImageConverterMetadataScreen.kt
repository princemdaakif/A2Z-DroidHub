package com.example.feature.tools.storage

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import coil.compose.AsyncImage
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DsColors
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.feature.home.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

enum class ImageOutputFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    JPEG("JPEG", "jpg", "image/jpeg"),
    PNG("PNG", "png", "image/png"),
    WEBP("WEBP", "webp", "image/webp")
}

@Immutable
data class ImageExifSummary(
    val fileName: String,
    val fileSizeBytes: Long,
    val widthPx: Int,
    val heightPx: Int,
    val mimeType: String,
    val hasGpsLocation: Boolean,
    val gpsCoordinatesLabel: String?,
    val fields: List<Pair<String, String>>
)

@Immutable
data class ConvertedImageOutput(
    val sourceName: String,
    val savedUri: Uri,
    val format: ImageOutputFormat,
    val originalBytes: Long,
    val outputBytes: Long,
    val strippedMetadata: Boolean
)

object ImageConverterEngine {

    fun computeSizeDeltaPercent(originalBytes: Long, outputBytes: Long): Int {
        if (originalBytes <= 0L) return 0
        return (((originalBytes - outputBytes).toDouble() / originalBytes.toDouble()) * 100.0).roundToInt()
    }

    fun inspectExif(context: Context, uri: Uri): ImageExifSummary {
        val fileName = resolveFileName(context, uri) ?: "image"
        val sizeBytes = resolveFileSize(context, uri)
        val mime = context.contentResolver.getType(uri) ?: "image/*"

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }

        val fields = mutableListOf<Pair<String, String>>()
        var hasGps = false
        var gpsCoords: String? = null

        runCatching {
            context.contentResolver.openInputStream(uri)?.use { ins ->
                val exif = ExifInterface(ins)
                val latLng = exif.latLong
                if (latLng != null) {
                    hasGps = true
                    gpsCoords = "${"%.5f".format(latLng[0])}, ${"%.5f".format(latLng[1])}"
                }

                fun addIfPresent(label: String, tag: String) {
                    exif.getAttribute(tag)?.takeIf { it.isNotBlank() }?.let { fields += label to it }
                }
                addIfPresent("Camera Make", ExifInterface.TAG_MAKE)
                addIfPresent("Camera Model", ExifInterface.TAG_MODEL)
                addIfPresent("Date Taken", ExifInterface.TAG_DATETIME_ORIGINAL)
                addIfPresent("Aperture", ExifInterface.TAG_F_NUMBER)
                addIfPresent("Shutter Speed", ExifInterface.TAG_EXPOSURE_TIME)
                addIfPresent("ISO", ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                addIfPresent("Focal Length", ExifInterface.TAG_FOCAL_LENGTH)
                addIfPresent("White Balance", ExifInterface.TAG_WHITE_BALANCE)
                addIfPresent("Orientation", ExifInterface.TAG_ORIENTATION)
                addIfPresent("Software", ExifInterface.TAG_SOFTWARE)
            }
        }

        val w = bounds.outWidth.coerceAtLeast(0)
        val h = bounds.outHeight.coerceAtLeast(0)
        if (fields.isEmpty()) {
            fields += "EXIF Metadata" to "None / already stripped"
        }

        return ImageExifSummary(
            fileName = fileName,
            fileSizeBytes = sizeBytes,
            widthPx = w,
            heightPx = h,
            mimeType = mime,
            hasGpsLocation = hasGps,
            gpsCoordinatesLabel = gpsCoords,
            fields = fields
        )
    }

    suspend fun convertImages(
        context: Context,
        uris: List<Uri>,
        format: ImageOutputFormat,
        quality: Int,
        maxDimensionPx: Int, // 0 = Keep original
        stripMetadata: Boolean
    ): List<ConvertedImageOutput> = withContext(Dispatchers.IO) {
        val results = mutableListOf<ConvertedImageOutput>()
        for (uri in uris) {
            runCatching {
                val srcName = resolveFileName(context, uri) ?: "image_${System.currentTimeMillis()}"
                val origSize = resolveFileSize(context, uri)
                val decoded = decodeOrientedBitmap(context, uri, maxDimensionPx) ?: return@runCatching
                try {
                    val compressFmt = when (format) {
                        ImageOutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
                        ImageOutputFormat.PNG -> Bitmap.CompressFormat.PNG
                        ImageOutputFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            Bitmap.CompressFormat.WEBP_LOSSY
                        } else {
                            @Suppress("DEPRECATION")
                            Bitmap.CompressFormat.WEBP
                        }
                    }

                    val baos = ByteArrayOutputStream()
                    decoded.compress(compressFmt, quality.coerceIn(10, 100), baos)
                    val outBytes = baos.toByteArray()

                    val baseName = srcName.substringBeforeLast('.').ifBlank { "converted" }
                    val cleanTag = if (stripMetadata) "_clean" else ""
                    val outDisplayName = "${baseName}${cleanTag}_${System.currentTimeMillis() % 10_000}.${format.extension}"

                    val cv = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, outDisplayName)
                        put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/DroidHub Converted")
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                    }
                    val resolver = context.contentResolver
                    val destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                        ?: return@runCatching
                    resolver.openOutputStream(destUri)?.use { out ->
                        out.write(outBytes)
                    }
                    if (!stripMetadata && format == ImageOutputFormat.JPEG) {
                        runCatching { copyBasicExif(context, uri, destUri) }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                        resolver.update(destUri, done, null, null)
                    }

                    results += ConvertedImageOutput(
                        sourceName = outDisplayName,
                        savedUri = destUri,
                        format = format,
                        originalBytes = origSize,
                        outputBytes = outBytes.size.toLong(),
                        strippedMetadata = stripMetadata
                    )
                } finally {
                    decoded.recycle()
                }
            }
        }
        results
    }

    private fun decodeOrientedBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val raw = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: return null

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }

        val currentMax = maxOf(raw.width, raw.height)
        if (maxDim > 0 && currentMax > maxDim) {
            val scale = maxDim.toFloat() / currentMax.toFloat()
            matrix.postScale(scale, scale)
        }

        return if (matrix.isIdentity) {
            raw
        } else {
            val transformed = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (transformed !== raw) raw.recycle()
            transformed
        }
    }

    private fun copyBasicExif(context: Context, src: Uri, dst: Uri) {
        val srcExif = context.contentResolver.openInputStream(src)?.use { ExifInterface(it) } ?: return
        context.contentResolver.openFileDescriptor(dst, "rw")?.use { pfd ->
            val dstExif = ExifInterface(pfd.fileDescriptor)
            listOf(
                ExifInterface.TAG_MAKE,
                ExifInterface.TAG_MODEL,
                ExifInterface.TAG_DATETIME_ORIGINAL,
                ExifInterface.TAG_F_NUMBER,
                ExifInterface.TAG_EXPOSURE_TIME,
                ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY
            ).forEach { tag ->
                srcExif.getAttribute(tag)?.let { dstExif.setAttribute(tag, it) }
            }
            dstExif.saveAttributes()
        }
    }

    private fun resolveFileName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun resolveFileSize(context: Context, uri: Uri): Long = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        } ?: 0L
    }.getOrDefault(0L)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageConverterMetadataScreen(
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pickedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var inspectedExif by remember { mutableStateOf<ImageExifSummary?>(null) }
    var selectedFormat by remember { mutableStateOf(ImageOutputFormat.WEBP) }
    var quality by remember { mutableFloatStateOf(90f) }
    var maxDim by remember { mutableIntStateOf(0) } // 0 = Original
    var stripMetadata by remember { mutableStateOf(true) }
    var isProcessing by remember { mutableStateOf(false) }
    var outputs by remember { mutableStateOf<List<ConvertedImageOutput>>(emptyList()) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(12)
    ) { uris ->
        if (uris.isNotEmpty()) {
            pickedUris = uris
            outputs = emptyList()
            scope.launch(Dispatchers.IO) {
                val summary = ImageConverterEngine.inspectExif(context, uris.first())
                withContext(Dispatchers.Main) { inspectedExif = summary }
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tool_image_converter"),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        item(key = "img_conv_hdr") {
            DsSurfaceCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Transform,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Image Converter & EXIF Viewer", style = DsType.sectionTitle)
                        Text(
                            "Convert JPEG, PNG & WEBP offline, inspect camera metadata, or strip GPS tags safely.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("img_conv_pick_btn")
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (pickedUris.isEmpty()) "Select Image(s)" else "Selected ${pickedUris.size} Image(s) · Change")
                }
            }
        }

        if (pickedUris.isEmpty()) {
            item(key = "img_conv_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.Collections,
                    title = "Pick one or more photos",
                    subtitle = "Uses Android's zero-permission Photo Picker. View EXIF/GPS details or batch convert."
                )
            }
        } else {
            // EXIF Metadata Card (for first selected photo)
            inspectedExif?.let { exif ->
                item(key = "img_conv_exif_card") {
                    DsSurfaceCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = pickedUris.first(),
                                contentDescription = exif.fileName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(exif.fileName, style = DsType.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${exif.widthPx}×${exif.heightPx}px · ${formatBytes(exif.fileSizeBytes)}",
                                    style = DsType.monoLabel,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = if (exif.hasGpsLocation) DsColors.Warning.copy(alpha = 0.16f) else DsColors.Success.copy(alpha = 0.16f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = if (exif.hasGpsLocation) DsColors.Warning else DsColors.Success,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (exif.hasGpsLocation) "GPS Embedded: ${exif.gpsCoordinatesLabel}" else "No GPS Coordinates",
                                            style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (exif.hasGpsLocation) DsColors.Warning else DsColors.Success
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text("EXIF Metadata", style = DsType.titleSmall)
                        }
                        Spacer(Modifier.height(6.dp))
                        exif.fields.forEach { (k, v) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(k, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(v, style = DsType.monoLabel)
                            }
                        }
                    }
                }
            }

            // Conversion Settings Card
            item(key = "img_conv_controls") {
                DsSurfaceCard {
                    Text("Output Format & Privacy", style = DsType.sectionTitle)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ImageOutputFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = selectedFormat == fmt,
                                onClick = { selectedFormat = fmt },
                                label = { Text(fmt.label) }
                            )
                        }
                    }

                    if (selectedFormat != ImageOutputFormat.PNG) {
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Encoding Quality", style = DsType.bodySecondary)
                            Text("${quality.roundToInt()}%", style = DsType.mono)
                        }
                        Slider(
                            value = quality,
                            onValueChange = { quality = it },
                            valueRange = 50f..100f
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    Text("Resolution", style = DsType.bodySecondary)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Original", 2048 to "2048px", 1600 to "1600px", 1080 to "1080px").forEach { (dim, label) ->
                            FilterChip(
                                selected = maxDim == dim,
                                onClick = { maxDim = dim },
                                label = { Text(label) }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Strip EXIF & GPS Metadata", style = DsType.titleSmall)
                            Text(
                                "Removes camera serials, timestamps & GPS location from saved copies.",
                                style = DsType.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = stripMetadata, onCheckedChange = { stripMetadata = it })
                    }

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                isProcessing = true
                                val res = ImageConverterEngine.convertImages(
                                    context = context,
                                    uris = pickedUris,
                                    format = selectedFormat,
                                    quality = quality.roundToInt(),
                                    maxDimensionPx = maxDim,
                                    stripMetadata = stripMetadata
                                )
                                outputs = res
                                isProcessing = false
                                onNotify("Saved ${res.size} converted image(s) to Pictures/DroidHub Converted")
                            }
                        },
                        enabled = !isProcessing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("img_conv_convert_btn")
                    ) {
                        if (isProcessing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Converting…")
                        } else {
                            Text("Convert & Save (${pickedUris.size})")
                        }
                    }
                }
            }

            if (outputs.isNotEmpty()) {
                items(outputs, key = { it.savedUri.toString() }) { out ->
                    val deltaPct = ImageConverterEngine.computeSizeDeltaPercent(out.originalBytes, out.outputBytes)
                    DsSurfaceCard(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = DsColors.Success)
                            Column(Modifier.weight(1f)) {
                                Text(out.sourceName, style = DsType.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${out.format.label} · ${formatBytes(out.outputBytes)}" +
                                        (if (deltaPct != 0) " (${if (deltaPct > 0) "-$deltaPct%" else "+${-deltaPct}%"} vs orig)" else "") +
                                        if (out.strippedMetadata) " · Metadata stripped" else "",
                                    style = DsType.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = out.format.mimeType
                                        putExtra(Intent.EXTRA_STREAM, out.savedUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share converted image"))
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.Share,
                                    contentDescription = "Share converted image",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(8.dp).size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
