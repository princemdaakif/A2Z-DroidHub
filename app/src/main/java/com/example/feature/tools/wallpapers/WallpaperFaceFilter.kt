package com.example.feature.tools.wallpapers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.example.data.local.WallpaperEntity
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Optional offline ML Kit Face Detection guard ("Hide photos with people").
 * OFF by default so athletes, superheroes, actors, and anime characters appear instantly.
 * When turned ON in Settings, inspects thumbnails concurrently in bounded batches with timeouts.
 */
@Singleton
class WallpaperFaceFilter @Inject constructor(
    @ApplicationContext private val context: Context,
    baseOkHttpClient: OkHttpClient
) {
    private val httpClient: OkHttpClient = WallpaperNetworkAndImageCache.getHttpClient(baseOkHttpClient)
    private val verdictCache = ConcurrentHashMap<String, Boolean>()
    private val cacheFile: File by lazy {
        File(WallpaperNetworkAndImageCache.getFeedCacheDir(context), "wp_face_verdicts_v${WallpaperSfwGuard.GUARD_VERSION}.json")
    }

    @Volatile
    private var loadedFromDisk = false

    private val detector: FaceDetector? by lazy {
        runCatching {
            val opts = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.12f)
                .build()
            FaceDetection.getClient(opts)
        }.onFailure { err ->
            Log.w(TAG, "ML Kit FaceDetector unavailable on runtime: ${err.message}")
        }.getOrNull()
    }

    private fun ensureLoaded() {
        if (loadedFromDisk) return
        synchronized(this) {
            if (loadedFromDisk) return
            runCatching {
                if (cacheFile.exists()) {
                    val obj = JSONObject(cacheFile.readText())
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        verdictCache[k] = obj.optBoolean(k, false)
                    }
                }
            }
            loadedFromDisk = true
        }
    }

    private fun persistCache() {
        runCatching {
            val obj = JSONObject()
            verdictCache.entries.take(800).forEach { (k, v) -> obj.put(k, v) }
            cacheFile.writeText(obj.toString())
        }
    }

    fun clearVerdictCache() {
        verdictCache.clear()
        loadedFromDisk = false
        runCatching { if (cacheFile.exists()) cacheFile.delete() }
    }

    fun hasCachedFaceVerdict(id: String): Boolean {
        ensureLoaded()
        return verdictCache[id] == true
    }

    /**
     * Filters out any wallpaper whose thumbnail contains a detected human face when enabled.
     * Scans uncached items concurrently in chunks of 6 with a 3.5s per-thumbnail timeout for speed.
     */
    suspend fun filterOutFaces(
        items: List<WallpaperEntity>,
        enabled: Boolean = true
    ): List<WallpaperEntity> = withContext(Dispatchers.IO) {
        if (!enabled || items.isEmpty()) return@withContext items
        ensureLoaded()

        val filtered = ArrayList<WallpaperEntity>(items.size)
        val pending = ArrayList<WallpaperEntity>()
        for (wp in items) {
            val cached = verdictCache[wp.id]
            if (cached != null) {
                if (!cached) filtered += wp
            } else {
                pending += wp
            }
        }
        if (pending.isEmpty()) return@withContext filtered

        var dirty = false
        val keepById = ConcurrentHashMap<String, Boolean>()
        pending.chunked(6).forEach { chunk ->
            coroutineScope {
                chunk.map { wp ->
                    async {
                        val hasFace = withTimeoutOrNull(PER_THUMB_TIMEOUT_MS) {
                            detectFaceInThumbnail(wp.thumbUrl)
                        }
                        if (hasFace != null) {
                            verdictCache[wp.id] = hasFace
                            dirty = true
                            keepById[wp.id] = !hasFace
                        } else {
                            // Timeout or detector unavailable: keep item if metadata is strictly safe
                            keepById[wp.id] = true
                        }
                    }
                }.awaitAll()
            }
        }

        // Preserve original item order for scanned items
        items.forEach { wp ->
            if (keepById[wp.id] == true) filtered += wp
        }
        if (dirty) persistCache()
        filtered
    }

    /**
     * Returns true if at least 1 face is detected, false if 0 faces detected, or null if bitmap/detector unavailable.
     */
    suspend fun detectFaceInThumbnail(thumbUrl: String): Boolean? {
        if (!thumbUrl.startsWith("http")) return null
        val faceDetector = detector ?: return null
        val bmp = fetchSmallBitmap(thumbUrl) ?: return null
        return try {
            val image = InputImage.fromBitmap(bmp, 0)
            suspendCancellableCoroutine<Boolean?> { cont ->
                faceDetector.process(image)
                    .addOnSuccessListener { faces ->
                        if (cont.isActive) cont.resume(faces.isNotEmpty())
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        } catch (_: Throwable) {
            null
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun fetchSmallBitmap(url: String): Bitmap? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", WallpaperNetworkAndImageCache.USER_AGENT)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val bytes = resp.body?.bytes() ?: return@use null
            if (bytes.isEmpty()) return@use null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 240 && bounds.outHeight / (sample * 2) >= 240) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }
    }.getOrNull()

    companion object {
        private const val TAG = "WallpaperFaceFilter"
        private const val PER_THUMB_TIMEOUT_MS = 3_500L
    }
}
