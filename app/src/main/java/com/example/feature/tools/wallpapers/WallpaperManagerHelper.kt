package com.example.feature.tools.wallpapers

import android.app.WallpaperManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.local.PreferencesRepository
import com.example.data.local.WallpaperDao
import com.example.data.local.WallpaperEntity
import com.example.data.local.WallpaperHistoryEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

@Singleton
class WallpaperManagerHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    baseOkHttpClient: OkHttpClient,
    private val apiProviders: WallpaperApiProviders,
    private val wallpaperDao: WallpaperDao,
    private val preferencesRepository: PreferencesRepository
) {
    private val httpClient: OkHttpClient = WallpaperNetworkAndImageCache.getHttpClient(baseOkHttpClient)

    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress.asStateFlow()

    companion object {
        const val GALLERY_RELATIVE_PATH = "Pictures/A2Z-DroidHub/Wallpapers"
        private const val SUBFOLDER_PATH = "A2Z-DroidHub/Wallpapers"
        private const val PROGRESS_EMIT_INTERVAL_MS = 32L
    }

    /**
     * Downloads original HD/4K wallpaper via a `.part` temp file with smooth monotonic progress,
     * then atomically commits into MediaStore under `Pictures/A2Z-DroidHub/Wallpapers`.
     */
    suspend fun downloadWallpaper(wallpaper: WallpaperEntity): Result<Uri> = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "wp_downloads").apply { if (!exists()) mkdirs() }
        val safeId = wallpaper.id.replace(Regex("[^A-Za-z0-9_-]+"), "_").take(24)
        val partFile = File(tempDir, "${safeId}_${System.currentTimeMillis()}.part")

        runCatching {
            updateProgress(wallpaper.id, 0.04f)
            val candidateUrl = selectReachableUrl(wallpaper)
                ?: error("Image URL unavailable or unreachable")

            val (contentType, ext) = streamUrlToPartFile(
                url = candidateUrl,
                partFile = partFile,
                wallpaperId = wallpaper.id,
                fallbackMime = wallpaper.mimeType
            )

            if (!partFile.exists() || partFile.length() < 1024L) {
                error("Downloaded image was incomplete")
            }

            updateProgress(wallpaper.id, 0.94f)
            val safeTitle = wallpaper.title
                .replace(Regex("[^A-Za-z0-9_-]+"), "_")
                .trim('_')
                .take(28)
                .ifBlank { "Wallpaper" }
            val fileName = "A2Z_${safeTitle}_${safeId.take(10)}.$ext"

            val savedUri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, contentType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$SUBFOLDER_PATH")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not allocate Gallery entry")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(partFile).use { input ->
                            input.copyTo(out, bufferSize = 32 * 1024)
                        }
                    } ?: error("Failed to open Gallery output stream")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (t: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw t
                }
                uri
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    SUBFOLDER_PATH
                )
                if (!dir.exists()) dir.mkdirs()
                val destFile = File(dir, fileName)
                FileOutputStream(destFile).use { out ->
                    FileInputStream(partFile).use { input ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(destFile.absolutePath),
                    arrayOf(contentType),
                    null
                )
                Uri.fromFile(destFile)
            }

            updateProgress(wallpaper.id, 1f)
            wallpaperDao.recordDownloaded(wallpaper.id, savedUri.toString(), fileName)
            wallpaperDao.insertHistory(
                WallpaperHistoryEntity(
                    wallpaperId = wallpaper.id,
                    title = wallpaper.title,
                    thumbUrl = wallpaper.thumbUrl,
                    category = wallpaper.category,
                    sourceProvider = wallpaper.sourceProvider,
                    eventType = "DOWNLOADED",
                    detail = fileName
                )
            )
            savedUri
        }.also {
            runCatching { if (partFile.exists()) partFile.delete() }
            clearProgress(wallpaper.id)
        }
    }

    /**
     * Applies wallpaper cleanly scaled to the device screen resolution to prevent OOM crashes.
     */
    suspend fun applyWallpaper(
        wallpaper: WallpaperEntity,
        target: WallpaperTarget
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = loadSafeScreenScaledBitmap(wallpaper)
                ?: error("Unable to load wallpaper image")
            try {
                val wm = WallpaperManager.getInstance(context)
                val flags = when (target) {
                    WallpaperTarget.HOME -> WallpaperManager.FLAG_SYSTEM
                    WallpaperTarget.LOCK -> WallpaperManager.FLAG_LOCK
                    WallpaperTarget.BOTH -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                }
                wm.setBitmap(bitmap, null, true, flags)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }

            val event = when (target) {
                WallpaperTarget.HOME -> "SET_HOME"
                WallpaperTarget.LOCK -> "SET_LOCK"
                WallpaperTarget.BOTH -> "SET_BOTH"
            }
            wallpaperDao.recordApplied(wallpaper.id, target.name)
            wallpaperDao.insertHistory(
                WallpaperHistoryEntity(
                    wallpaperId = wallpaper.id,
                    title = wallpaper.title,
                    thumbUrl = wallpaper.thumbUrl,
                    category = wallpaper.category,
                    sourceProvider = wallpaper.sourceProvider,
                    eventType = event,
                    detail = target.label
                )
            )
        }
    }

    /**
     * Prepares a FileProvider content:// URI for Sharing or System Crop & Set without storage permissions.
     */
    suspend fun prepareShareableFileUri(wallpaper: WallpaperEntity): Result<Pair<Uri, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val shareDir = File(context.cacheDir, "shared_wallpapers").apply { if (!exists()) mkdirs() }
                val safeId = wallpaper.id.replace(Regex("[^A-Za-z0-9_-]+"), "_").take(24)

                // Reuse cached shareable file if present
                val existing = shareDir.listFiles()?.firstOrNull {
                    it.name.startsWith("wp_${safeId}.") && it.length() > 1024L
                }
                if (existing != null) {
                    val mime = mimeFromExt(existing.extension)
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", existing)
                    return@runCatching uri to mime
                }

                // Copy from already downloaded local MediaStore / file URI if available
                val localUriStr = wallpaper.localFileUri
                if (!localUriStr.isNullOrBlank()) {
                    val copied = runCatching {
                        val parsed = Uri.parse(localUriStr)
                        val mime = wallpaper.mimeType.ifBlank { "image/jpeg" }
                        val ext = extFromMime(mime)
                        val dest = File(shareDir, "wp_${safeId}.$ext")
                        if (parsed.scheme == "file") {
                            parsed.path?.let { File(it).copyTo(dest, overwrite = true) }
                        } else {
                            context.contentResolver.openInputStream(parsed)?.use { input ->
                                FileOutputStream(dest).use { out -> input.copyTo(out) }
                            }
                        }
                        if (dest.exists() && dest.length() > 1024L) dest to mime else null
                    }.getOrNull()
                    if (copied != null) {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copied.first)
                        return@runCatching uri to copied.second
                    }
                }

                // Otherwise download HD file into temp `.part` then rename atomically
                val candidateUrl = selectReachableUrl(wallpaper)
                    ?: error("Wallpaper image unreachable")
                val partFile = File(shareDir, "wp_${safeId}.part")
                try {
                    val (mime, ext) = streamUrlToPartFile(
                        url = candidateUrl,
                        partFile = partFile,
                        wallpaperId = null,
                        fallbackMime = wallpaper.mimeType
                    )
                    if (!partFile.exists() || partFile.length() < 1024L) {
                        error("Downloaded file was empty")
                    }
                    val dest = File(shareDir, "wp_${safeId}.$ext")
                    if (dest.exists()) dest.delete()
                    if (!partFile.renameTo(dest)) {
                        partFile.copyTo(dest, overwrite = true)
                        partFile.delete()
                    }
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
                    uri to mime
                } finally {
                    runCatching { if (partFile.exists()) partFile.delete() }
                }
            }
        }

    fun buildShareIntent(contentUri: Uri, mimeType: String, title: String): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TEXT, "$title — Shared from A2Z DroidHub")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Share Wallpaper").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildCropAndSetIntent(contentUri: Uri, mimeType: String): Intent {
        val wm = WallpaperManager.getInstance(context)
        val systemCrop = runCatching {
            wm.getCropAndSetWallpaperIntent(contentUri).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }.getOrNull()
        if (systemCrop != null && systemCrop.resolveActivity(context.packageManager) != null) {
            return systemCrop
        }
        return Intent(Intent.ACTION_ATTACH_DATA).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            setDataAndType(contentUri, mimeType)
            putExtra("mimeType", mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun getCacheSizeBytes(): Long = WallpaperNetworkAndImageCache.getTotalCacheBytes(context)

    fun clearImageCaches() {
        WallpaperNetworkAndImageCache.clearAllWallpaperCaches(context)
    }

    suspend fun deleteDownloadedWallpaper(wallpaper: WallpaperEntity): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val rawUri = wallpaper.localFileUri
            if (!rawUri.isNullOrBlank()) {
                val parsed = Uri.parse(rawUri)
                if (parsed.scheme == "file") {
                    parsed.path?.let { File(it).takeIf { f -> f.exists() }?.delete() }
                } else {
                    runCatching { context.contentResolver.delete(parsed, null, null) }
                }
            }
            wallpaperDao.clearDownloadRecord(wallpaper.id)
        }
    }

    private fun streamUrlToPartFile(
        url: String,
        partFile: File,
        wallpaperId: String?,
        fallbackMime: String
    ): Pair<String, String> {
        if (url.startsWith("android.resource://")) {
            val uri = Uri.parse(url)
            val contentType = fallbackMime.ifBlank { "image/jpeg" }
            val ext = extFromMime(contentType)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(partFile).use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        out.write(buf, 0, read)
                    }
                    out.flush()
                }
            } ?: error("Bundled wallpaper stream unavailable")
            if (wallpaperId != null) updateProgress(wallpaperId, 0.90f)
            return contentType to ext
        }
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", WallpaperNetworkAndImageCache.USER_AGENT)
            .build()
        httpClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                error("Download failed (HTTP ${response.code})")
            }
            val body = response.body ?: error("Empty image stream")
            val contentType = response.header("Content-Type")
                ?.substringBefore(';')
                ?.trim()
                ?.takeIf { it.startsWith("image/") }
                ?: fallbackMime.ifBlank { "image/jpeg" }
            val ext = extFromMime(contentType)
            val total = body.contentLength()
            var lastEmit = 0L
            var copied = 0L

            FileOutputStream(partFile).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        out.write(buf, 0, read)
                        copied += read
                        if (wallpaperId != null) {
                            val now = SystemClock.uptimeMillis()
                            if (now - lastEmit >= PROGRESS_EMIT_INTERVAL_MS) {
                                lastEmit = now
                                val pct = if (total > 0L) {
                                    (copied.toFloat() / total.toFloat()).coerceIn(0.06f, 0.92f)
                                } else {
                                    (0.15f + (copied / (1024f * 1024f)) * 0.25f).coerceAtMost(0.88f)
                                }
                                updateProgress(wallpaperId, pct)
                            }
                        }
                    }
                    out.flush()
                }
            }
            return contentType to ext
        }
    }

    private suspend fun selectReachableUrl(wallpaper: WallpaperEntity): String? {
        val snap = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
        val preferred = snap?.wallpaperDefaultQuality ?: "ALL"
        val rawOrder = if (preferred == "FHD" && wallpaper.previewUrl.isNotBlank() && wallpaper.sourceProvider == WallpaperSourceId.BING.name) {
            listOf(wallpaper.previewUrl, wallpaper.fullUrl, wallpaper.thumbUrl)
        } else {
            listOf(wallpaper.fullUrl, wallpaper.downloadCallbackUrl, wallpaper.previewUrl, wallpaper.thumbUrl)
        }
        val candidates = rawOrder
            .filter { WallpaperParsingAndValidation.isValidImageUrl(it) }
            .distinct()
        for (url in candidates) {
            val (ok, _) = apiProviders.validateImageUrlReachable(url)
            if (ok) return url
        }
        return candidates.firstOrNull()
    }

    private suspend fun loadSafeScreenScaledBitmap(wallpaper: WallpaperEntity): Bitmap? {
        val localUriStr = wallpaper.localFileUri
        if (!localUriStr.isNullOrBlank()) {
            val localBmp = runCatching {
                val uri = Uri.parse(localUriStr)
                if (uri.scheme == "file") {
                    uri.path?.let { decodeScreenScaledFromBytes(File(it).readBytes()) }
                } else {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        decodeScreenScaledFromBytes(stream.readBytes())
                    }
                }
            }.getOrNull()
            if (localBmp != null) return localBmp
        }

        val url = selectReachableUrl(wallpaper) ?: return null
        if (url.startsWith("android.resource://")) {
            return runCatching {
                context.contentResolver.openInputStream(Uri.parse(url))?.use { stream ->
                    decodeScreenScaledFromBytes(stream.readBytes())
                }
            }.getOrNull()
        }
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", WallpaperNetworkAndImageCache.USER_AGENT)
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val bytes = resp.body?.bytes() ?: return@use null
            decodeScreenScaledFromBytes(bytes)
        }
    }

    private fun decodeScreenScaledFromBytes(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty()) return null
        val dm = context.resources.displayMetrics
        val targetLongEdge = min(max(dm.widthPixels, dm.heightPixels) * 2, 3840).coerceAtLeast(1920)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val srcLongEdge = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (srcLongEdge / (sample * 2) >= targetLongEdge) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null

        // If still oversized beyond targetLongEdge, scale down smoothly so WallpaperManager never OOMs
        val decodedLong = max(decoded.width, decoded.height)
        if (decodedLong <= targetLongEdge) return decoded
        val scale = targetLongEdge.toFloat() / decodedLong.toFloat()
        val outW = (decoded.width * scale).toInt().coerceAtLeast(1)
        val outH = (decoded.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(decoded, outW, outH, true)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    private fun extFromMime(mime: String): String = when {
        mime.contains("png", ignoreCase = true) -> "png"
        mime.contains("webp", ignoreCase = true) -> "webp"
        else -> "jpg"
    }

    private fun mimeFromExt(ext: String): String = when (ext.lowercase()) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> "image/jpeg"
    }

    private fun updateProgress(id: String, pct: Float) {
        _downloadProgress.value = _downloadProgress.value + (id to pct)
    }

    private fun clearProgress(id: String) {
        _downloadProgress.value = _downloadProgress.value - id
    }
}
