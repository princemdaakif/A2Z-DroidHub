package com.example.feature.tools.aiphotostudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Memory-safe bitmap decoder and tiled processor tuned for 6 GB RAM Android devices.
 * Avoids loading full 12MP–50MP camera bitmaps into interactive preview or NN tensors.
 */
object TiledBitmapProcessor {

    fun decodeBoundedBitmap(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = 1440
    ): Result<Bitmap> = runCatching {
        val tempFile = File.createTempFile("aips_pick_", ".img", context.cacheDir)
        try {
            val copiedOk = runCatching { copyUriToFile(context, uri, tempFile) }.isSuccess

            val decodedFromFile: Bitmap? = if (copiedOk) {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(tempFile.absolutePath, boundsOpts)
                val rawW = boundsOpts.outWidth
                val rawH = boundsOpts.outHeight

                if (rawW > 0 && rawH > 0) {
                    var inSampleSize = 1
                    while ((rawW / inSampleSize) > maxDimensionPx * 2 || (rawH / inSampleSize) > maxDimensionPx * 2) {
                        inSampleSize *= 2
                    }
                    val decodeOpts = BitmapFactory.Options().apply {
                        this.inSampleSize = inSampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                        inMutable = false
                    }
                    BitmapFactory.decodeFile(tempFile.absolutePath, decodeOpts)
                        ?: decodeWithImageDecoder(tempFile, maxDimensionPx)
                } else {
                    decodeWithImageDecoder(tempFile, maxDimensionPx)
                }
            } else {
                null
            }

            val decoded = decodedFromFile
                ?: decodeUriDirectlyWithImageDecoder(context, uri, maxDimensionPx)
                ?: decodeUriDirectlyWithStream(context, uri, maxDimensionPx)
                ?: throw IllegalStateException("Could not open selected image. Try 'Browse Files' or pick a JPG/PNG photo.")

            val oriented = if (copiedOk) applyExifOrientation(tempFile, decoded) else decoded
            val longest = max(oriented.width, oriented.height)
            if (longest > maxDimensionPx) {
                val scale = maxDimensionPx.toFloat() / longest.toFloat()
                val targetW = (oriented.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (oriented.height * scale).roundToInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
                if (scaled != oriented) oriented.recycle()
                scaled
            } else {
                oriented
            }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun copyUriToFile(context: Context, uri: Uri, dest: File) {
        val resolver = context.contentResolver
        val opened = runCatching { resolver.openInputStream(uri) }.getOrNull()
            ?: runCatching { resolver.openTypedAssetFileDescriptor(uri, "image/*", null)?.createInputStream() }.getOrNull()
            ?: runCatching { resolver.openAssetFileDescriptor(uri, "r")?.createInputStream() }.getOrNull()
            ?: runCatching {
                resolver.openFileDescriptor(uri, "r")?.let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it) }
            }.getOrNull()
            ?: uri.path?.takeIf { uri.scheme == "file" }?.let { File(it).takeIf(File::exists)?.inputStream() }
            ?: throw IllegalStateException("Cannot open selected image stream")

        opened.use { input ->
            FileOutputStream(dest).use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        }
        if (dest.length() <= 0L) {
            throw IllegalStateException("Selected image file is empty")
        }
    }

    private fun decodeUriDirectlyWithImageDecoder(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val longest = max(w, h)
                if (longest > maxDimensionPx && longest > 0) {
                    val scale = maxDimensionPx.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        }.getOrNull()
    }

    private fun decodeUriDirectlyWithStream(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int
    ): Bitmap? = runCatching {
        val resolver = context.contentResolver
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
        if (bytes.isEmpty()) return@runCatching null
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        var inSampleSize = 1
        while ((boundsOpts.outWidth / inSampleSize) > maxDimensionPx * 2 ||
            (boundsOpts.outHeight / inSampleSize) > maxDimensionPx * 2
        ) {
            inSampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }.getOrNull()

    private fun decodeWithImageDecoder(file: File, maxDimensionPx: Int): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val longest = max(w, h)
                if (longest > maxDimensionPx && longest > 0) {
                    val scale = maxDimensionPx.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
        }.getOrNull()
    }

    private fun applyExifOrientation(file: File, src: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return src
        }
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        if (rotated != src) src.recycle()
        return rotated
    }

    fun downscaleIfNeeded(src: Bitmap, maxEdgePx: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxEdgePx) return src
        val ratio = maxEdgePx.toFloat() / longest.toFloat()
        val w = (src.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (src.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    /**
     * Runs an operation over overlapping image tiles to stay strictly within 6 GB RAM limits,
     * feather-blending seams between tiles. Supports output scale multipliers (e.g. 2x/4x SR).
     */
    fun processTiled(
        source: Bitmap,
        tileSize: Int = 256,
        overlap: Int = 24,
        scaleFactor: Int = 1,
        isCancelled: () -> Boolean = { false },
        onTileProgress: (Float) -> Unit = {},
        transformTile: (tile: Bitmap) -> Bitmap
    ): Bitmap {
        val safeTile = tileSize.coerceIn(64, 512)
        val safeOverlap = overlap.coerceIn(0, safeTile / 4)
        val step = (safeTile - safeOverlap * 2).coerceAtLeast(32)
        val outW = (source.width * scaleFactor).coerceAtLeast(1)
        val outH = (source.height * scaleFactor).coerceAtLeast(1)

        if (isCancelled() || Thread.currentThread().isInterrupted) {
            throw kotlinx.coroutines.CancellationException("Tiled processing cancelled")
        }

        if (source.width <= safeTile && source.height <= safeTile) {
            onTileProgress(0.25f)
            val result = transformTile(source)
            onTileProgress(1f)
            return if (result.width == outW && result.height == outH) {
                result
            } else {
                Bitmap.createScaledBitmap(result, outW, outH, true).also {
                    if (it !== result && result !== source) result.recycle()
                }
            }
        }

        val cols = ceil(source.width.toDouble() / step.toDouble()).toInt().coerceAtLeast(1)
        val rows = ceil(source.height.toDouble() / step.toDouble()).toInt().coerceAtLeast(1)
        val totalTiles = cols * rows
        var completed = 0

        val outPixels = IntArray(outW * outH)
        val accumWeight = FloatArray(outW * outH)
        val accumR = FloatArray(outW * outH)
        val accumG = FloatArray(outW * outH)
        val accumB = FloatArray(outW * outH)
        val accumA = FloatArray(outW * outH)

        for (row in 0 until rows) {
            if (isCancelled() || Thread.currentThread().isInterrupted) {
                throw kotlinx.coroutines.CancellationException("Tiled processing cancelled")
            }
            val y0 = (row * step - safeOverlap).coerceIn(0, max(0, source.height - 1))
            val y1 = min(source.height, y0 + safeTile)
            val cropH = (y1 - y0).coerceAtLeast(1)

            for (col in 0 until cols) {
                if (isCancelled() || Thread.currentThread().isInterrupted) {
                    throw kotlinx.coroutines.CancellationException("Tiled processing cancelled")
                }
                val x0 = (col * step - safeOverlap).coerceIn(0, max(0, source.width - 1))
                val x1 = min(source.width, x0 + safeTile)
                val cropW = (x1 - x0).coerceAtLeast(1)

                val tileBitmap = Bitmap.createBitmap(source, x0, y0, cropW, cropH)
                val processed = transformTile(tileBitmap)
                if (processed !== tileBitmap && tileBitmap !== source) tileBitmap.recycle()

                val pOutW = cropW * scaleFactor
                val pOutH = cropH * scaleFactor
                val aligned = if (processed.width != pOutW || processed.height != pOutH) {
                    Bitmap.createScaledBitmap(processed, pOutW, pOutH, true).also {
                        if (it !== processed && processed !== source) processed.recycle()
                    }
                } else {
                    processed
                }

                val tilePixels = IntArray(pOutW * pOutH)
                aligned.getPixels(tilePixels, 0, pOutW, 0, 0, pOutW, pOutH)
                if (aligned !== source) aligned.recycle()

                val dstX0 = x0 * scaleFactor
                val dstY0 = y0 * scaleFactor
                val feather = max(1, safeOverlap * scaleFactor)

                for (ty in 0 until pOutH) {
                    val dy = dstY0 + ty
                    if (dy >= outH) continue
                    val wyTop = if (y0 > 0 && ty < feather) (ty + 1f) / feather else 1f
                    val wyBot = if (y1 < source.height && (pOutH - 1 - ty) < feather) {
                        (pOutH - ty).toFloat() / feather
                    } else 1f
                    val wy = min(wyTop, wyBot).coerceIn(0.05f, 1f)

                    for (tx in 0 until pOutW) {
                        val dx = dstX0 + tx
                        if (dx >= outW) continue
                        val wxLeft = if (x0 > 0 && tx < feather) (tx + 1f) / feather else 1f
                        val wxRight = if (x1 < source.width && (pOutW - 1 - tx) < feather) {
                            (pOutW - tx).toFloat() / feather
                        } else 1f
                        val w = min(wxLeft, wxRight).coerceIn(0.05f, 1f) * wy

                        val c = tilePixels[ty * pOutW + tx]
                        val idx = dy * outW + dx
                        accumA[idx] += ((c ushr 24) and 0xFF) * w
                        accumR[idx] += ((c ushr 16) and 0xFF) * w
                        accumG[idx] += ((c ushr 8) and 0xFF) * w
                        accumB[idx] += (c and 0xFF) * w
                        accumWeight[idx] += w
                    }
                }

                completed++
                onTileProgress(completed.toFloat() / totalTiles.toFloat())
            }
        }

        for (i in outPixels.indices) {
            val w = accumWeight[i].takeIf { it > 0.0001f } ?: 1f
            val a = (accumA[i] / w).roundToInt().coerceIn(0, 255)
            val r = (accumR[i] / w).roundToInt().coerceIn(0, 255)
            val g = (accumG[i] / w).roundToInt().coerceIn(0, 255)
            val b = (accumB[i] / w).roundToInt().coerceIn(0, 255)
            outPixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        return Bitmap.createBitmap(outPixels, outW, outH, Bitmap.Config.ARGB_8888)
    }

    fun blendWithAlphaMask(
        foreground: Bitmap,
        background: Bitmap,
        featherMask: Bitmap? = null
    ): Bitmap {
        val w = foreground.width
        val h = foreground.height
        val bgScaled = if (background.width != w || background.height != h) {
            Bitmap.createScaledBitmap(background, w, h, true)
        } else background
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bgScaled, 0f, 0f, paint)
        canvas.drawBitmap(foreground, 0f, 0f, paint)
        if (bgScaled !== background && bgScaled !== foreground && bgScaled !== out) bgScaled.recycle()
        return out
    }
}
