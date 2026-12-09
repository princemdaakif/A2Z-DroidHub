package com.example.feature.tools.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.net.Uri
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ScanFilter(val label: String) {
    ORIGINAL("Original"),
    ENHANCED("Enhanced"),
    GRAYSCALE("Grayscale"),
    BLACK_WHITE("B & W")
}

data class OcrPageResult(
    val pageIndex: Int,
    val fullText: String,
    val blocks: List<OcrTextBlockBox>
)

data class OcrTextBlockBox(
    val text: String,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float
)

object OfflineScannerProcessor {

    fun isPlayServicesAvailable(context: Context): Boolean {
        return runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        }.getOrDefault(false)
    }

    /**
     * Pure-Kotlin offline 4-corner document boundary detector for phones without Google Play Services.
     * Computes Sobel edge density inside a downsampled frame and finds tight inner paper quad bounds;
     * falls back gracefully to a neat 6% inset quad if no clear paper border exists.
     */
    fun detectDocumentCorners(source: Bitmap): List<PointF> {
        val targetW = 160
        val scale = targetW.toFloat() / source.width.coerceAtLeast(1)
        val targetH = (source.height * scale).roundToInt().coerceIn(80, 240)
        val small = Bitmap.createScaledBitmap(source, targetW, targetH, true)

        val pixels = IntArray(targetW * targetH)
        small.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (small !== source) small.recycle()

        val lum = FloatArray(targetW * targetH)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            lum[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }

        // Compute Sobel gradient magnitude on inner pixels
        val edge = FloatArray(targetW * targetH)
        var edgeSum = 0f
        var count = 0
        for (y in 1 until targetH - 1) {
            for (x in 1 until targetW - 1) {
                val gx = -lum[(y - 1) * targetW + x - 1] + lum[(y - 1) * targetW + x + 1] -
                    2f * lum[y * targetW + x - 1] + 2f * lum[y * targetW + x + 1] -
                    lum[(y + 1) * targetW + x - 1] + lum[(y + 1) * targetW + x + 1]
                val gy = -lum[(y - 1) * targetW + x - 1] - 2f * lum[(y - 1) * targetW + x] - lum[(y - 1) * targetW + x + 1] +
                    lum[(y + 1) * targetW + x - 1] + 2f * lum[(y + 1) * targetW + x] + lum[(y + 1) * targetW + x + 1]
                val mag = abs(gx) + abs(gy)
                edge[y * targetW + x] = mag
                edgeSum += mag
                count++
            }
        }
        val thresh = ((edgeSum / count.coerceAtLeast(1)) * 2.2f).coerceAtLeast(45f)

        var tlBest = Float.MAX_VALUE
        var trBest = Float.MAX_VALUE
        var brBest = Float.MAX_VALUE
        var blBest = Float.MAX_VALUE
        var tl = PointF(0.06f, 0.06f)
        var tr = PointF(0.94f, 0.06f)
        var br = PointF(0.94f, 0.94f)
        var bl = PointF(0.06f, 0.94f)

        val marginX = (targetW * 0.04f).toInt()
        val marginY = (targetH * 0.04f).toInt()
        for (y in marginY until targetH - marginY) {
            for (x in marginX until targetW - marginX) {
                if (edge[y * targetW + x] < thresh) continue
                val nx = x.toFloat() / targetW
                val ny = y.toFloat() / targetH
                val dTl = nx * nx + ny * ny
                val dTr = (1f - nx) * (1f - nx) + ny * ny
                val dBr = (1f - nx) * (1f - nx) + (1f - ny) * (1f - ny)
                val dBl = nx * nx + (1f - ny) * (1f - ny)
                if (dTl < tlBest && nx < 0.45f && ny < 0.45f) {
                    tlBest = dTl; tl = PointF(nx, ny)
                }
                if (dTr < trBest && nx > 0.55f && ny < 0.45f) {
                    trBest = dTr; tr = PointF(nx, ny)
                }
                if (dBr < brBest && nx > 0.55f && ny > 0.55f) {
                    brBest = dBr; br = PointF(nx, ny)
                }
                if (dBl < blBest && nx < 0.45f && ny > 0.55f) {
                    blBest = dBl; bl = PointF(nx, ny)
                }
            }
        }
        return listOf(tl, tr, br, bl)
    }

    /**
     * Applies 4-point perspective warp (TL, TR, BR, BL normalized 0..1) into a clean flat document bitmap.
     */
    fun perspectiveWarp(source: Bitmap, normCorners: List<PointF>): Bitmap {
        if (normCorners.size != 4) return source.copy(Bitmap.Config.ARGB_8888, false)
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        val src = floatArrayOf(
            normCorners[0].x * w, normCorners[0].y * h,
            normCorners[1].x * w, normCorners[1].y * h,
            normCorners[2].x * w, normCorners[2].y * h,
            normCorners[3].x * w, normCorners[3].y * h
        )
        val topW = kotlin.math.hypot((src[2] - src[0]).toDouble(), (src[3] - src[1]).toDouble())
        val botW = kotlin.math.hypot((src[4] - src[6]).toDouble(), (src[5] - src[7]).toDouble())
        val leftH = kotlin.math.hypot((src[6] - src[0]).toDouble(), (src[7] - src[1]).toDouble())
        val rightH = kotlin.math.hypot((src[4] - src[2]).toDouble(), (src[5] - src[3]).toDouble())

        val outW = max(topW, botW).roundToInt().coerceIn(300, 2600)
        val outH = max(leftH, rightH).roundToInt().coerceIn(300, 3600)

        val dst = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )
        val matrix = Matrix().apply {
            setPolyToPoly(src, 0, dst, 0, 4)
        }
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return out
    }

    fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        if (degrees % 360f == 0f) return source
        val m = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
    }

    fun applyFilter(source: Bitmap, filter: ScanFilter): Bitmap {
        if (filter == ScanFilter.ORIGINAL) return source
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        when (filter) {
            ScanFilter.ORIGINAL -> Unit
            ScanFilter.GRAYSCALE -> {
                val cm = ColorMatrix().apply { setSaturation(0f) }
                paint.colorFilter = ColorMatrixColorFilter(cm)
                canvas.drawBitmap(source, 0f, 0f, paint)
            }
            ScanFilter.ENHANCED -> {
                val contrast = 1.28f
                val translate = (-0.5f * contrast + 0.5f) * 255f + 10f
                val cm = ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                paint.colorFilter = ColorMatrixColorFilter(cm)
                canvas.drawBitmap(source, 0f, 0f, paint)
            }
            ScanFilter.BLACK_WHITE -> {
                canvas.drawBitmap(source, 0f, 0f, paint)
                val w = out.width
                val h = out.height
                val px = IntArray(w * h)
                out.getPixels(px, 0, w, 0, 0, w, h)
                for (i in px.indices) {
                    val c = px[i]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    val l = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt()
                    px[i] = if (l > 142) Color.WHITE else Color.BLACK
                }
                out.setPixels(px, 0, w, 0, 0, w, h)
            }
        }
        return out
    }

    /**
     * Composes Front and Back ID card scans onto a clean vertical A4 sheet (1240 x 1754 @ 150 DPI).
     */
    fun composeIdCardA4Page(front: Bitmap, back: Bitmap?): Bitmap {
        val a4W = 1240
        val a4H = 1754
        val page = Bitmap.createBitmap(a4W, a4H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.LTGRAY
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val maxCardW = (a4W * 0.72f)
        val maxCardH = (a4H * 0.34f)

        fun drawSlot(bmp: Bitmap, centerY: Float) {
            val ratio = min(maxCardW / bmp.width.coerceAtLeast(1), maxCardH / bmp.height.coerceAtLeast(1))
            val dw = (bmp.width * ratio).roundToInt()
            val dh = (bmp.height * ratio).roundToInt()
            val left = (a4W - dw) / 2f
            val top = centerY - dh / 2f
            val dest = android.graphics.RectF(left, top, left + dw, top + dh)
            canvas.drawBitmap(bmp, null, dest, paint)
            canvas.drawRect(dest, borderPaint)
        }

        drawSlot(front, a4H * 0.30f)
        if (back != null) {
            drawSlot(back, a4H * 0.70f)
        }
        return page
    }

    suspend fun recognizeTextFromBitmap(bitmap: Bitmap, pageIndex: Int = 0): OcrPageResult =
        withContext(Dispatchers.Default) {
            suspendCancellableCoroutine { cont ->
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val img = InputImage.fromBitmap(bitmap, 0)
                val w = bitmap.width.coerceAtLeast(1).toFloat()
                val h = bitmap.height.coerceAtLeast(1).toFloat()
                recognizer.process(img)
                    .addOnSuccessListener { result ->
                        val blocks = result.textBlocks.mapNotNull { blk ->
                            val box = blk.boundingBox ?: return@mapNotNull null
                            OcrTextBlockBox(
                                text = blk.text,
                                leftNorm = (box.left / w).coerceIn(0f, 1f),
                                topNorm = (box.top / h).coerceIn(0f, 1f),
                                rightNorm = (box.right / w).coerceIn(0f, 1f),
                                bottomNorm = (box.bottom / h).coerceIn(0f, 1f)
                            )
                        }
                        if (cont.isActive) {
                            cont.resume(OcrPageResult(pageIndex, result.text, blocks))
                        }
                    }
                    .addOnFailureListener {
                        if (cont.isActive) {
                            cont.resume(OcrPageResult(pageIndex, "", emptyList()))
                        }
                    }
            }
        }

    suspend fun loadScaledBitmap(context: Context, uri: Uri, maxDim: Int = 2048): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                val optsBounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, optsBounds)
                }
                val longest = max(optsBounds.outWidth, optsBounds.outHeight)
                var sample = 1
                while (longest / sample > maxDim) sample *= 2
                val optsDecode = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(uri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, optsDecode)
                }
            }.getOrNull()
        }
}
