package com.example.feature.tools.wallpapers

import android.app.WallpaperManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.BuildConfig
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
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

@Singleton
class WallpaperManagerHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val apiProviders: WallpaperApiProviders,
    private val wallpaperDao: WallpaperDao,
    private val preferencesRepository: PreferencesRepository
) {
    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress.asStateFlow()

    suspend fun downloadWallpaper(wallpaper: WallpaperEntity): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            updateProgress(wallpaper.id, 0.05f)
            val candidateUrl = selectReachableUrl(wallpaper)
                ?: error("Image URL unavailable or unreachable")

            val req = Request.Builder()
                .url(candidateUrl)
                .header("User-Agent", WallpaperNetworkAndImageCache.USER_AGENT)
                .build()

            val response = okHttpClient.newCall(req).execute()
            if (!response.isSuccessful) {
                response.close()
                error("Download failed (HTTP ${response.code})")
            }

            val body = response.body ?: run {
                response.close()
                error("Empty image stream")
            }

            val contentType = response.header("Content-Type")
                ?.substringBefore(';')
                ?.trim()
                ?.takeIf { it.startsWith("image/") }
                ?: wallpaper.mimeType.ifBlank { "image/jpeg" }
            val ext = when {
                contentType.contains("png", ignoreCase = true) -> "png"
                contentType.contains("webp", ignoreCase = true) -> "webp"
                else -> "jpg"
            }
            val safeTitle = wallpaper.title
                .replace(Regex("[^A-Za-z0-9_-]+"), "_")
                .trim('_')
                .take(28)
                .ifBlank { "Wallpaper" }
            val fileName = "DroidHub_${safeTitle}_${wallpaper.id.take(10)}.$ext"

            val savedUri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, contentType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/A2Z DroidHub Wallpapers")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not allocate MediaStore image entry")

                try {
                    val total = body.contentLength()
                    resolver.openOutputStream(uri)?.use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(16 * 1024)
                            var copied = 0L
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                out.write(buf, 0, read)
                                copied += read
                                if (total > 0L) {
                                    updateProgress(wallpaper.id, (copied.toFloat() / total.toFloat()).coerceIn(0.1f, 0.98f))
                                }
                            }
                        }
                    } ?: error("Failed to open destination stream")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (t: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw t
                } finally {
                    response.close()
                }
                uri
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "A2Z DroidHub Wallpapers"
                )
                if (!dir.exists()) dir.mkdirs()
                val destFile = File(dir, fileName)
                try {
                    val total = body.contentLength()
                    FileOutputStream(destFile).use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(16 * 1024)
                            var copied = 0L
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                out.write(buf, 0, read)
                                copied += read
                                if (total > 0L) {
                                    updateProgress(wallpaper.id, (copied.toFloat() / total.toFloat()).coerceIn(0.1f, 0.98f))
                                }
                            }
                        }
                    }
                    MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), arrayOf(contentType), null)
                } finally {
                    response.close()
                }
                Uri.fromFile(destFile)
            }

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
            clearProgress(wallpaper.id)
        }
    }

    suspend fun applyWallpaper(
        wallpaper: WallpaperEntity,
        target: WallpaperTarget
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = loadSafeBitmap(wallpaper)
                ?: error("Unable to load wallpaper image bytes")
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

    private suspend fun selectReachableUrl(wallpaper: WallpaperEntity): String? {
        val candidates = listOf(wallpaper.fullUrl, wallpaper.previewUrl, wallpaper.thumbUrl)
            .filter { WallpaperParsingAndValidation.isValidImageUrl(it) }
            .distinct()
        for (url in candidates) {
            val (ok, _) = apiProviders.validateImageUrlReachable(url)
            if (ok) return url
        }
        return null
    }

    private suspend fun loadSafeBitmap(wallpaper: WallpaperEntity): Bitmap? {
        val localUriStr = wallpaper.localFileUri
        if (!localUriStr.isNullOrBlank()) {
            val localBmp = runCatching {
                val uri = Uri.parse(localUriStr)
                if (uri.scheme == "file") {
                    uri.path?.let { decodeDownsampledFromBytes(File(it).readBytes()) }
                } else {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        decodeDownsampledFromBytes(stream.readBytes())
                    }
                }
            }.getOrNull()
            if (localBmp != null) return localBmp
        }

        val url = selectReachableUrl(wallpaper) ?: return null
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", WallpaperNetworkAndImageCache.USER_AGENT)
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val bytes = resp.body?.bytes() ?: return@use null
            decodeDownsampledFromBytes(bytes)
        }
    }

    private fun decodeDownsampledFromBytes(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxDim = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDim / sample > 4096) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun updateProgress(id: String, pct: Float) {
        _downloadProgress.value = _downloadProgress.value + (id to pct)
    }

    private fun clearProgress(id: String) {
        _downloadProgress.value = _downloadProgress.value - id
    }
}
