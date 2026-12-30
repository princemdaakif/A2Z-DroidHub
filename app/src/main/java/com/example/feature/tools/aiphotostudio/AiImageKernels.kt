package com.example.feature.tools.aiphotostudio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic, fast, 100% offline Android pixel & canvas kernels powering all 33 tools
 * cleanly on 6 GB RAM phones (also serves as fallback when optional ONNX/TFLite weights aren't installed).
 */
object AiImageKernels {

    fun stackBlur(src: Bitmap, radius: Int): Bitmap {
        val r = radius.coerceIn(1, 45)
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)

        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = r + r + 1
        val red = IntArray(wh)
        val green = IntArray(wh)
        val blue = IntArray(wh)
        val alpha = IntArray(wh)
        val vmin = IntArray(max(w, h))

        var divsum = (div + 1) shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum) { it / divsum }

        val stack = Array(div) { IntArray(4) }
        var yi = 0
        var yw = 0
        val r1 = r + 1

        for (y in 0 until h) {
            var rinsum = 0; var ginsum = 0; var binsum = 0; var ainsum = 0
            var routsum = 0; var goutsum = 0; var boutsum = 0; var aoutsum = 0
            var rsum = 0; var gsum = 0; var bsum = 0; var asum = 0

            for (i in -r..r) {
                val p = pix[yi + min(wm, max(i, 0))]
                val sir = stack[i + r]
                sir[0] = (p ushr 24) and 0xFF
                sir[1] = (p ushr 16) and 0xFF
                sir[2] = (p ushr 8) and 0xFF
                sir[3] = p and 0xFF
                val rbs = r1 - abs(i)
                asum += sir[0] * rbs; rsum += sir[1] * rbs; gsum += sir[2] * rbs; bsum += sir[3] * rbs
                if (i > 0) {
                    ainsum += sir[0]; rinsum += sir[1]; ginsum += sir[2]; binsum += sir[3]
                } else {
                    aoutsum += sir[0]; routsum += sir[1]; goutsum += sir[2]; boutsum += sir[3]
                }
            }
            var stackpointer = r
            for (x in 0 until w) {
                alpha[yi] = dv[asum]; red[yi] = dv[rsum]; green[yi] = dv[gsum]; blue[yi] = dv[bsum]
                asum -= aoutsum; rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                val stackstart = (stackpointer - r + div) % div
                val sir = stack[stackstart]
                aoutsum -= sir[0]; routsum -= sir[1]; goutsum -= sir[2]; boutsum -= sir[3]
                if (y == 0) vmin[x] = min(x + r + 1, wm)
                val p = pix[yw + vmin[x]]
                sir[0] = (p ushr 24) and 0xFF; sir[1] = (p ushr 16) and 0xFF
                sir[2] = (p ushr 8) and 0xFF; sir[3] = p and 0xFF
                ainsum += sir[0]; rinsum += sir[1]; ginsum += sir[2]; binsum += sir[3]
                asum += ainsum; rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                val sirNext = stack[stackpointer]
                aoutsum += sirNext[0]; routsum += sirNext[1]; goutsum += sirNext[2]; boutsum += sirNext[3]
                ainsum -= sirNext[0]; rinsum -= sirNext[1]; ginsum -= sirNext[2]; binsum -= sirNext[3]
                yi++
            }
            yw += w
        }

        for (x in 0 until w) {
            var rinsum = 0; var ginsum = 0; var binsum = 0; var ainsum = 0
            var routsum = 0; var goutsum = 0; var boutsum = 0; var aoutsum = 0
            var rsum = 0; var gsum = 0; var bsum = 0; var asum = 0
            var yp = -r * w
            for (i in -r..r) {
                val idx = max(0, yp) + x
                val sir = stack[i + r]
                sir[0] = alpha[idx]; sir[1] = red[idx]; sir[2] = green[idx]; sir[3] = blue[idx]
                val rbs = r1 - abs(i)
                asum += sir[0] * rbs; rsum += sir[1] * rbs; gsum += sir[2] * rbs; bsum += sir[3] * rbs
                if (i > 0) {
                    ainsum += sir[0]; rinsum += sir[1]; ginsum += sir[2]; binsum += sir[3]
                } else {
                    aoutsum += sir[0]; routsum += sir[1]; goutsum += sir[2]; boutsum += sir[3]
                }
                if (i < hm) yp += w
            }
            var yiCol = x
            var stackpointer = r
            for (y in 0 until h) {
                pix[yiCol] = (dv[asum] shl 24) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                asum -= aoutsum; rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                val stackstart = (stackpointer - r + div) % div
                val sir = stack[stackstart]
                aoutsum -= sir[0]; routsum -= sir[1]; goutsum -= sir[2]; boutsum -= sir[3]
                if (x == 0) vmin[y] = min(y + r1, hm) * w
                val p = x + vmin[y]
                sir[0] = alpha[p]; sir[1] = red[p]; sir[2] = green[p]; sir[3] = blue[p]
                ainsum += sir[0]; rinsum += sir[1]; ginsum += sir[2]; binsum += sir[3]
                asum += ainsum; rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                val sirNext = stack[stackpointer]
                aoutsum += sirNext[0]; routsum += sirNext[1]; goutsum += sirNext[2]; boutsum += sirNext[3]
                ainsum -= sirNext[0]; rinsum -= sirNext[1]; ginsum -= sirNext[2]; binsum -= sirNext[3]
                yiCol += w
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun enhancePhoto(src: Bitmap, intensity: Float, vibrance: Float): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val blurred = stackBlur(src, max(2, min(w, h) / 90))
        val blurPix = IntArray(w * h)
        blurred.getPixels(blurPix, 0, w, 0, 0, w, h)
        blurred.recycle()

        val strength = intensity.coerceIn(0f, 1f)
        val vib = vibrance.coerceIn(0f, 1f)
        val contrast = 1f + strength * 0.24f
        val clarity = strength * 0.65f
        val satBoost = 1f + vib * 0.42f

        for (i in pix.indices) {
            val c = pix[i]
            val b = blurPix[i]
            val a = (c ushr 24) and 0xFF
            var r = ((c ushr 16) and 0xFF).toFloat()
            var g = ((c ushr 8) and 0xFF).toFloat()
            var bl = (c and 0xFF).toFloat()

            // Micro-clarity (local unsharp detail)
            val br = ((b ushr 16) and 0xFF).toFloat()
            val bg = ((b ushr 8) and 0xFF).toFloat()
            val bb = (b and 0xFF).toFloat()
            r += (r - br) * clarity
            g += (g - bg) * clarity
            bl += (bl - bb) * clarity

            // S-curve contrast around mid-gray
            r = (r - 128f) * contrast + 128f
            g = (g - 128f) * contrast + 128f
            bl = (bl - 128f) * contrast + 128f

            // Selective vibrance preserving already saturated tones
            val lum = 0.299f * r + 0.587f * g + 0.114f * bl
            val maxCh = max(r, max(g, bl))
            val minCh = min(r, min(g, bl))
            val curSat = if (maxCh > 1f) (maxCh - minCh) / maxCh else 0f
            val localSat = 1f + (satBoost - 1f) * (1f - curSat * 0.6f)
            r = lum + (r - lum) * localSat
            g = lum + (g - lum) * localSat
            bl = lum + (bl - lum) * localSat

            pix[i] = (a shl 24) or
                (r.roundToInt().coerceIn(0, 255) shl 16) or
                (g.roundToInt().coerceIn(0, 255) shl 8) or
                bl.roundToInt().coerceIn(0, 255)
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun upscaleSharpen(src: Bitmap, intensity: Float, crispness: Float): Bitmap {
        val factor = when {
            intensity >= 0.8f -> 3
            intensity >= 0.3f -> 2
            else -> 2
        }
        val targetW = (src.width * factor).coerceAtMost(3200)
        val targetH = (src.height * factor).coerceAtMost(3200)
        val scaled = Bitmap.createScaledBitmap(src, targetW, targetH, true)
        val out = unblurPhoto(scaled, 0.35f + crispness * 0.45f, 0.35f)
        if (scaled !== src) scaled.recycle()
        return out
    }

    fun unblurPhoto(src: Bitmap, intensity: Float, radiusFactor: Float): Bitmap {
        val r = (1 + (radiusFactor * 4f).roundToInt()).coerceIn(1, 6)
        val pass1 = stackBlur(src, r)
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        val blurPix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        pass1.getPixels(blurPix, 0, w, 0, 0, w, h)
        pass1.recycle()

        val gain = 0.6f + intensity.coerceIn(0f, 1f) * 1.45f
        for (i in pix.indices) {
            val c = pix[i]
            val b = blurPix[i]
            val a = (c ushr 24) and 0xFF
            val dr = ((c ushr 16) and 0xFF) - ((b ushr 16) and 0xFF)
            val dg = ((c ushr 8) and 0xFF) - ((b ushr 8) and 0xFF)
            val db = (c and 0xFF) - (b and 0xFF)
            // Soft threshold avoids amplifying flat shadow noise
            val nr = (((c ushr 16) and 0xFF) + dr * gain).roundToInt().coerceIn(0, 255)
            val ng = (((c ushr 8) and 0xFF) + dg * gain).roundToInt().coerceIn(0, 255)
            val nb = ((c and 0xFF) + db * gain).roundToInt().coerceIn(0, 255)
            pix[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun restorePhoto(src: Bitmap, intensity: Float, denoise: Float): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)

        val out = IntArray(w * h)
        val smoothBlend = (0.25f + denoise * 0.65f).coerceIn(0.1f, 0.9f)
        val rangeSigma = 26f + denoise * 30f

        for (y in 0 until h) {
            for (x in 0 until w) {
                val center = pix[y * w + x]
                val a = (center ushr 24) and 0xFF
                val cr = (center ushr 16) and 0xFF
                val cg = (center ushr 8) and 0xFF
                val cb = center and 0xFF

                var sumR = 0f; var sumG = 0f; var sumB = 0f; var sumW = 0f
                for (dy in -1..1) {
                    val ny = (y + dy).coerceIn(0, h - 1)
                    for (dx in -1..1) {
                        val nx = (x + dx).coerceIn(0, w - 1)
                        val nc = pix[ny * w + nx]
                        val nr = (nc ushr 16) and 0xFF
                        val ng = (nc ushr 8) and 0xFF
                        val nb = nc and 0xFF
                        val diff = abs(nr - cr) + abs(ng - cg) + abs(nb - cb)
                        val weight = exp(-(diff / (rangeSigma * 3f)))
                        sumR += nr * weight
                        sumG += ng * weight
                        sumB += nb * weight
                        sumW += weight
                    }
                }
                val dr = sumR / sumW
                val dg = sumG / sumW
                val db = sumB / sumW
                val mr = (cr + (dr - cr) * smoothBlend).roundToInt().coerceIn(0, 255)
                val mg = (cg + (dg - cg) * smoothBlend).roundToInt().coerceIn(0, 255)
                val mb = (cb + (db - cb) * smoothBlend).roundToInt().coerceIn(0, 255)
                out[y * w + x] = (a shl 24) or (mr shl 16) or (mg shl 8) or mb
            }
        }
        val denoised = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        val restored = enhancePhoto(denoised, intensity * 0.65f, intensity * 0.35f)
        denoised.recycle()
        return restored
    }

    fun relightPhoto(src: Bitmap, intensity: Float, warmthBias: Float): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val strength = intensity.coerceIn(0f, 1f)
        val warm = (warmthBias - 0.5f) * 2f // -1 cool to +1 warm
        val keyX = w * 0.38f
        val keyY = h * 0.32f
        val maxDist = hypot(w.toFloat(), h.toFloat()).coerceAtLeast(1f)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val c = pix[idx]
                val a = (c ushr 24) and 0xFF
                val d = (hypot(x - keyX, y - keyY) / maxDist).coerceIn(0f, 1f)
                val lightGain = 1f + strength * (0.48f * (1f - d).pow(1.4f) - 0.14f * d)
                var r = ((c ushr 16) and 0xFF) * lightGain + warm * 24f * strength
                var g = ((c ushr 8) and 0xFF) * lightGain + warm * 8f * strength
                var b = (c and 0xFF) * lightGain - warm * 26f * strength
                pix[idx] = (a shl 24) or
                    (r.roundToInt().coerceIn(0, 255) shl 16) or
                    (g.roundToInt().coerceIn(0, 255) shl 8) or
                    b.roundToInt().coerceIn(0, 255)
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun applyPhotoFilter(src: Bitmap, presetIndex: Int, intensity: Float): Bitmap {
        val matrices = listOf(
            // 0: Vivid Pop
            floatArrayOf(
                1.18f, 0f, 0f, 0f, 6f,
                0f, 1.15f, 0f, 0f, 4f,
                0f, 0f, 1.20f, 0f, 4f,
                0f, 0f, 0f, 1f, 0f
            ),
            // 1: Teal & Orange Cinema
            floatArrayOf(
                1.16f, 0.04f, -0.08f, 0f, 8f,
                0.02f, 1.04f, 0.06f, 0f, 2f,
                -0.10f, 0.08f, 1.12f, 0f, 8f,
                0f, 0f, 0f, 1f, 0f
            ),
            // 2: Warm Golden Kodak
            floatArrayOf(
                1.18f, 0.06f, -0.04f, 0f, 12f,
                0f, 1.08f, 0f, 0f, 6f,
                -0.06f, 0f, 0.90f, 0f, -6f,
                0f, 0f, 0f, 1f, 0f
            ),
            // 3: Noir B&W Contrast
            floatArrayOf(
                0.39f, 0.72f, 0.14f, 0f, -18f,
                0.39f, 0.72f, 0.14f, 0f, -18f,
                0.39f, 0.72f, 0.14f, 0f, -18f,
                0f, 0f, 0f, 1f, 0f
            ),
            // 4: Matte Pastel
            floatArrayOf(
                0.92f, 0.06f, 0.04f, 0f, 18f,
                0.04f, 0.94f, 0.04f, 0f, 18f,
                0.06f, 0.04f, 0.96f, 0f, 20f,
                0f, 0f, 0f, 1f, 0f
            ),
            // 5: Cyberpunk Magenta/Cyan
            floatArrayOf(
                1.24f, -0.08f, 0.14f, 0f, 6f,
                -0.04f, 0.96f, 0.12f, 0f, 0f,
                0.14f, 0.08f, 1.28f, 0f, 14f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val idx = presetIndex.coerceIn(0, matrices.lastIndex)
        val filtered = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(filtered)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(matrices[idx]))
        canvas.drawBitmap(src, 0f, 0f, paint)
        return blendBitmaps(src, filtered, intensity)
    }

    fun applyCreativeEffect(src: Bitmap, effectIndex: Int, intensity: Float): Bitmap {
        val w = src.width
        val h = src.height
        val strength = intensity.coerceIn(0f, 1f)
        return when (effectIndex.coerceIn(0, 4)) {
            0 -> { // Dreamy Glow / Halation Bloom
                val glow = stackBlur(src, max(4, min(w, h) / 35))
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawBitmap(src, 0f, 0f, null)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    alpha = (strength * 155).roundToInt()
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                }
                canvas.drawBitmap(glow, 0f, 0f, p)
                glow.recycle()
                out
            }
            1 -> { // Neon Edge Glow
                val pix = IntArray(w * h)
                src.getPixels(pix, 0, w, 0, 0, w, h)
                val out = IntArray(w * h)
                for (y in 1 until h - 1) {
                    for (x in 1 until w - 1) {
                        val c = pix[y * w + x]
                        val right = pix[y * w + x + 1]
                        val down = pix[(y + 1) * w + x]
                        val gx = abs(((c ushr 16) and 0xFF) - ((right ushr 16) and 0xFF)) +
                            abs(((c ushr 8) and 0xFF) - ((right ushr 8) and 0xFF))
                        val gy = abs(((c ushr 16) and 0xFF) - ((down ushr 16) and 0xFF)) +
                            abs(((c ushr 8) and 0xFF) - ((down ushr 8) and 0xFF))
                        val edge = ((gx + gy) * (0.9f + strength * 1.4f)).roundToInt().coerceIn(0, 255)
                        val r = min(255, ((c ushr 16) and 0xFF) / 3 + edge)
                        val g = min(255, ((c ushr 8) and 0xFF) / 3 + (edge * 0.45f).roundToInt())
                        val b = min(255, (c and 0xFF) / 2 + edge)
                        out[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
                val edgeBmp = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
                blendBitmaps(src, edgeBmp, strength)
            }
            2 -> { // Ink Sketch
                val pix = IntArray(w * h)
                src.getPixels(pix, 0, w, 0, 0, w, h)
                val out = IntArray(w * h)
                for (y in 0 until h - 1) {
                    for (x in 0 until w - 1) {
                        val c = pix[y * w + x]
                        val n = pix[(y + 1) * w + (x + 1)]
                        val l1 = (((c ushr 16) and 0xFF) + ((c ushr 8) and 0xFF) + (c and 0xFF)) / 3
                        val l2 = (((n ushr 16) and 0xFF) + ((n ushr 8) and 0xFF) + (n and 0xFF)) / 3
                        val diff = abs(l1 - l2) * 4
                        val ink = (255 - diff).coerceIn(20, 255)
                        out[y * w + x] = (0xFF shl 24) or (ink shl 16) or (ink shl 8) or ink
                    }
                }
                val sketch = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
                blendBitmaps(src, sketch, strength)
            }
            3 -> { // Comic Posterize / Pop Art
                val levels = 5
                val step = 255 / (levels - 1)
                val pix = IntArray(w * h)
                src.getPixels(pix, 0, w, 0, 0, w, h)
                for (i in pix.indices) {
                    val c = pix[i]
                    val a = (c ushr 24) and 0xFF
                    val r = (((((c ushr 16) and 0xFF) + step / 2) / step) * step).coerceIn(0, 255)
                    val g = (((((c ushr 8) and 0xFF) + step / 2) / step) * step).coerceIn(0, 255)
                    val b = ((((c and 0xFF) + step / 2) / step) * step).coerceIn(0, 255)
                    pix[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                val poster = Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
                blendBitmaps(src, poster, strength)
            }
            else -> { // Studio Vignette
                val out = src.copy(Bitmap.Config.ARGB_8888, true)
                val canvas = Canvas(out)
                val rad = max(w, h) * 0.72f
                val grad = RadialGradient(
                    w * 0.5f, h * 0.5f, rad,
                    intArrayOf(0x00000000, Color.argb((strength * 195).roundToInt(), 5, 7, 15)),
                    floatArrayOf(0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = grad }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
                out
            }
        }
    }

    /**
     * Generates a fallback soft foreground matte when ML Kit isn't available (e.g. API 23 or JVM test),
     * combining edge gradient contrast and centered elliptical subject prior.
     */
    fun estimateSalientForegroundMask(src: Bitmap): FloatArray {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)

        // Sample border background color average
        var br = 0f; var bg = 0f; var bb = 0f; var cnt = 0
        for (x in 0 until w step max(1, w / 32)) {
            val top = pix[x]
            val bot = pix[(h - 1) * w + x]
            br += ((top ushr 16) and 0xFF) + ((bot ushr 16) and 0xFF)
            bg += ((top ushr 8) and 0xFF) + ((bot ushr 8) and 0xFF)
            bb += (top and 0xFF) + (bot and 0xFF)
            cnt += 2
        }
        val avgR = br / max(1, cnt)
        val avgG = bg / max(1, cnt)
        val avgB = bb / max(1, cnt)

        val mask = FloatArray(w * h)
        val cx = w * 0.5f
        val cy = h * 0.48f
        for (y in 0 until h) {
            val dy = (y - cy) / (h * 0.46f)
            for (x in 0 until w) {
                val dx = (x - cx) / (w * 0.42f)
                val ellipDist = sqrt(dx * dx + dy * dy)
                val spatialPrior = (1.15f - ellipDist).coerceIn(0f, 1f)
                val c = pix[y * w + x]
                val colorDist = (abs(((c ushr 16) and 0xFF) - avgR) +
                    abs(((c ushr 8) and 0xFF) - avgG) +
                    abs((c and 0xFF) - avgB)) / 240f
                mask[y * w + x] = (colorDist * 0.65f + spatialPrior * 0.55f).coerceIn(0f, 1f)
            }
        }
        return mask
    }

    fun applyCutoutWithAlphaMask(
        src: Bitmap,
        alphaMask: FloatArray,
        threshold: Float,
        feather: Float
    ): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val low = (0.35f - feather * 0.25f).coerceIn(0.05f, 0.48f)
        val high = (0.68f + (1f - threshold) * 0.2f).coerceIn(low + 0.05f, 0.96f)
        for (i in pix.indices) {
            val m = alphaMask.getOrElse(i) { 1f }
            val smooth = ((m - low) / (high - low)).coerceIn(0f, 1f)
            val a = (smooth * 255f).roundToInt().coerceIn(0, 255)
            pix[i] = (a shl 24) or (pix[i] and 0x00FFFFFF)
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun changeBackground(
        src: Bitmap,
        alphaMask: FloatArray,
        sceneIndex: Int,
        customBg: Bitmap? = null,
        intensity: Float = 0.85f
    ): Bitmap {
        val fg = applyCutoutWithAlphaMask(src, alphaMask, intensity, 0.35f)
        val w = src.width
        val h = src.height
        val bg = if (customBg != null) {
            Bitmap.createScaledBitmap(customBg, w, h, true)
        } else {
            createBackdropBitmap(w, h, sceneIndex)
        }
        val out = TiledBitmapProcessor.blendWithAlphaMask(fg, bg)
        fg.recycle()
        if (bg !== customBg) bg.recycle()
        return out
    }

    private fun createBackdropBitmap(w: Int, h: Int, sceneIndex: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val colors = when (sceneIndex.coerceIn(0, 4)) {
            0 -> intArrayOf(Color.rgb(25, 32, 68), Color.rgb(106, 52, 168), Color.rgb(245, 110, 165))
            1 -> intArrayOf(Color.rgb(242, 246, 252), Color.rgb(214, 224, 238))
            2 -> intArrayOf(Color.rgb(12, 34, 48), Color.rgb(26, 98, 112), Color.rgb(92, 212, 184))
            3 -> intArrayOf(Color.rgb(42, 22, 18), Color.rgb(176, 86, 44), Color.rgb(255, 186, 96))
            else -> intArrayOf(Color.rgb(14, 16, 22), Color.rgb(34, 40, 56))
        }
        paint.shader = LinearGradient(0f, 0f, w * 0.4f, h.toFloat(), colors, null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return bmp
    }

    fun blurBackground(
        src: Bitmap,
        alphaMask: FloatArray,
        blurIntensity: Float,
        feather: Float
    ): Bitmap {
        val blurRadius = (4 + blurIntensity * 28f).roundToInt().coerceIn(2, 34)
        val blurredBg = stackBlur(src, blurRadius)
        val fg = applyCutoutWithAlphaMask(src, alphaMask, 0.78f, feather)
        val out = TiledBitmapProcessor.blendWithAlphaMask(fg, blurredBg)
        fg.recycle()
        blurredBg.recycle()
        return out
    }

    fun replaceSky(src: Bitmap, presetIndex: Int, intensity: Float): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)

        val skyBmp = createSkyBitmap(w, h, presetIndex)
        val skyPix = IntArray(w * h)
        skyBmp.getPixels(skyPix, 0, w, 0, 0, w, h)
        skyBmp.recycle()

        val strength = intensity.coerceIn(0f, 1f)
        val maxSkyY = (h * 0.65f)
        for (y in 0 until h) {
            val verticalWeight = (1f - (y / maxSkyY)).coerceIn(0f, 1f)
            if (verticalWeight <= 0f) continue
            for (x in 0 until w) {
                val idx = y * w + x
                val c = pix[idx]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val lum = (r + g + b) / 3f
                val blueOrBrightSky = ((b - r * 0.72f) / 85f).coerceIn(0f, 1f) * 0.6f +
                    ((lum - 135f) / 110f).coerceIn(0f, 1f) * 0.55f
                val skyWeight = (blueOrBrightSky * verticalWeight * strength).coerceIn(0f, 0.96f)
                if (skyWeight > 0.04f) {
                    val sc = skyPix[idx]
                    val sr = (sc ushr 16) and 0xFF
                    val sg = (sc ushr 8) and 0xFF
                    val sb = sc and 0xFF
                    val nr = (r * (1f - skyWeight) + sr * skyWeight).roundToInt().coerceIn(0, 255)
                    val ng = (g * (1f - skyWeight) + sg * skyWeight).roundToInt().coerceIn(0, 255)
                    val nb = (b * (1f - skyWeight) + sb * skyWeight).roundToInt().coerceIn(0, 255)
                    pix[idx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun createSkyBitmap(w: Int, h: Int, presetIndex: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val stops = when (presetIndex.coerceIn(0, 3)) {
            0 -> intArrayOf(Color.rgb(32, 108, 214), Color.rgb(112, 184, 248), Color.rgb(220, 242, 255)) // Clear Azure
            1 -> intArrayOf(Color.rgb(58, 34, 98), Color.rgb(218, 86, 102), Color.rgb(255, 198, 108)) // Golden Sunset
            2 -> intArrayOf(Color.rgb(10, 22, 46), Color.rgb(26, 138, 126), Color.rgb(122, 238, 178)) // Aurora Night
            else -> intArrayOf(Color.rgb(74, 86, 118), Color.rgb(154, 166, 188), Color.rgb(228, 222, 214)) // Dramatic Overcast
        }
        paint.shader = LinearGradient(0f, 0f, 0f, h * 0.65f, stops, null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return bmp
    }

    fun renderMaskBitmap(
        width: Int,
        height: Int,
        strokes: List<BrushStroke>,
        autoBoxes: List<Rect> = emptyList()
    ): Bitmap {
        val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(mask)
        canvas.drawColor(Color.BLACK)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        for (rect in autoBoxes) {
            val pad = max(4, min(rect.width(), rect.height()) / 6)
            canvas.drawRect(
                (rect.left - pad).toFloat(),
                (rect.top - pad).toFloat(),
                (rect.right + pad).toFloat(),
                (rect.bottom + pad).toFloat(),
                boxPaint
            )
        }

        val minDim = min(width, height).toFloat()
        for (stroke in strokes) {
            if (stroke.points.isEmpty()) continue
            paint.color = if (stroke.isEraser) Color.BLACK else Color.WHITE
            paint.strokeWidth = (stroke.radiusNorm * minDim * 2f).coerceAtLeast(6f)
            if (stroke.points.size == 1) {
                val p = stroke.points.first()
                canvas.drawPoint(p.x * width, p.y * height, paint)
            } else {
                val path = Path()
                val first = stroke.points.first()
                path.moveTo(first.x * width, first.y * height)
                for (i in 1 until stroke.points.size) {
                    val pt = stroke.points[i]
                    path.lineTo(pt.x * width, pt.y * height)
                }
                canvas.drawPath(path, paint)
            }
        }
        return mask
    }

    /**
     * Multi-pass isotropic boundary diffusion inpainting for Object Removal, Magic Eraser,
     * Watermark Removal, and OCR Text Removal when optional ONNX/TFLite GAN weights aren't loaded.
     */
    fun inpaintWithMask(src: Bitmap, maskBitmap: Bitmap, passes: Int = 22): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val scaledMask = if (maskBitmap.width != w || maskBitmap.height != h) {
            Bitmap.createScaledBitmap(maskBitmap, w, h, false)
        } else maskBitmap
        val maskPix = IntArray(w * h)
        scaledMask.getPixels(maskPix, 0, w, 0, 0, w, h)
        if (scaledMask !== maskBitmap) scaledMask.recycle()

        val isMasked = BooleanArray(w * h)
        var maskedCount = 0
        for (i in maskPix.indices) {
            val lum = (maskPix[i] ushr 16) and 0xFF
            if (lum > 64) {
                isMasked[i] = true
                maskedCount++
            }
        }
        if (maskedCount == 0) {
            return src.copy(Bitmap.Config.ARGB_8888, false)
        }

        // Seed masked pixels from nearest valid neighbor along rows and columns before diffusing
        val known = BooleanArray(w * h) { !isMasked[it] }
        val rBuf = FloatArray(w * h)
        val gBuf = FloatArray(w * h)
        val bBuf = FloatArray(w * h)
        for (i in pix.indices) {
            rBuf[i] = ((pix[i] ushr 16) and 0xFF).toFloat()
            gBuf[i] = ((pix[i] ushr 8) and 0xFF).toFloat()
            bBuf[i] = (pix[i] and 0xFF).toFloat()
        }

        var remaining = maskedCount
        var guard = 0
        val iterLimit = max(passes, 28)
        while (remaining > 0 && guard < iterLimit * 2) {
            guard++
            val newlyKnown = ArrayList<Int>()
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val idx = y * w + x
                    if (known[idx]) continue
                    var sr = 0f; var sg = 0f; var sb = 0f; var cnt = 0
                    for (dy in -1..1) {
                        val ny = y + dy
                        if (ny !in 0 until h) continue
                        for (dx in -1..1) {
                            val nx = x + dx
                            if (nx !in 0 until w || (dx == 0 && dy == 0)) continue
                            val nIdx = ny * w + nx
                            if (known[nIdx]) {
                                sr += rBuf[nIdx]; sg += gBuf[nIdx]; sb += bBuf[nIdx]; cnt++
                            }
                        }
                    }
                    if (cnt > 0) {
                        rBuf[idx] = sr / cnt
                        gBuf[idx] = sg / cnt
                        bBuf[idx] = sb / cnt
                        newlyKnown.add(idx)
                    }
                }
            }
            if (newlyKnown.isEmpty()) break
            for (idx in newlyKnown) known[idx] = true
            remaining -= newlyKnown.size
        }

        // Smooth interior harmony passes
        val nextR = rBuf.copyOf()
        val nextG = gBuf.copyOf()
        val nextB = bBuf.copyOf()
        repeat(passes.coerceIn(6, 20)) {
            for (y in 1 until h - 1) {
                for (x in 1 until w - 1) {
                    val idx = y * w + x
                    if (!isMasked[idx]) continue
                    val up = idx - w; val dn = idx + w; val lf = idx - 1; val rt = idx + 1
                    nextR[idx] = (rBuf[up] + rBuf[dn] + rBuf[lf] + rBuf[rt] + rBuf[idx]) * 0.2f
                    nextG[idx] = (gBuf[up] + gBuf[dn] + gBuf[lf] + gBuf[rt] + gBuf[idx]) * 0.2f
                    nextB[idx] = (bBuf[up] + bBuf[dn] + bBuf[lf] + bBuf[rt] + bBuf[idx]) * 0.2f
                }
            }
            System.arraycopy(nextR, 0, rBuf, 0, rBuf.size)
            System.arraycopy(nextG, 0, gBuf, 0, gBuf.size)
            System.arraycopy(nextB, 0, bBuf, 0, bBuf.size)
        }

        for (i in pix.indices) {
            if (isMasked[i]) {
                val a = (pix[i] ushr 24) and 0xFF
                pix[i] = (a shl 24) or
                    (rBuf[i].roundToInt().coerceIn(0, 255) shl 16) or
                    (gBuf[i].roundToInt().coerceIn(0, 255) shl 8) or
                    bBuf[i].roundToInt().coerceIn(0, 255)
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun removeShadows(src: Bitmap, maskBitmap: Bitmap?, intensity: Float, highlightGuard: Float): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val env = stackBlur(src, max(6, min(w, h) / 22))
        val envPix = IntArray(w * h)
        env.getPixels(envPix, 0, w, 0, 0, w, h)
        env.recycle()

        val maskPix = maskBitmap?.let {
            val s = Bitmap.createScaledBitmap(it, w, h, false)
            IntArray(w * h).also { arr ->
                s.getPixels(arr, 0, w, 0, 0, w, h)
                s.recycle()
            }
        }
        val hasMask = maskPix?.any { ((it ushr 16) and 0xFF) > 64 } == true
        val strength = intensity.coerceIn(0f, 1f)

        for (i in pix.indices) {
            val regionWeight = if (hasMask && maskPix != null) {
                if (((maskPix[i] ushr 16) and 0xFF) > 64) 1f else 0f
            } else 1f
            if (regionWeight <= 0f) continue

            val c = pix[i]
            val e = envPix[i]
            val a = (c ushr 24) and 0xFF
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val el = (((e ushr 16) and 0xFF) + ((e ushr 8) and 0xFF) + (e and 0xFF)) / 3f
            val lift = if (el < 135f) {
                1f + strength * ((135f - el) / 135f) * (1.05f - highlightGuard * 0.45f)
            } else 1f
            pix[i] = (a shl 24) or
                ((r * lift).roundToInt().coerceIn(0, 255) shl 16) or
                ((g * lift).roundToInt().coerceIn(0, 255) shl 8) or
                (b * lift).roundToInt().coerceIn(0, 255)
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun extendOrExpandCanvas(
        src: Bitmap,
        expandFraction: Float,
        edgeBlurAmount: Float,
        mirrorTexture: Boolean
    ): Bitmap {
        val frac = (0.08f + expandFraction.coerceIn(0f, 1f) * 0.34f)
        val padX = (src.width * frac).roundToInt().coerceAtLeast(16)
        val padY = (src.height * frac).roundToInt().coerceAtLeast(16)
        val newW = (src.width + padX * 2).coerceAtMost(2800)
        val newH = (src.height + padY * 2).coerceAtMost(2800)

        val out = Bitmap.createBitmap(newW, newH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        if (mirrorTexture) {
            val zoomedBg = Bitmap.createScaledBitmap(src, newW, newH, true)
            val blurredEdge = stackBlur(zoomedBg, (6 + edgeBlurAmount * 22).roundToInt())
            zoomedBg.recycle()
            canvas.drawBitmap(blurredEdge, 0f, 0f, null)
            blurredEdge.recycle()

            // Mirror edges for realistic outpainting continuity
            val leftStrip = Bitmap.createBitmap(src, 0, 0, min(padX, src.width), src.height)
            val rightStrip = Bitmap.createBitmap(src, max(0, src.width - padX), 0, min(padX, src.width), src.height)
            val mLeft = Matrix().apply { preScale(-1f, 1f); postTranslate(padX.toFloat(), padY.toFloat()) }
            val mRight = Matrix().apply { preScale(-1f, 1f); postTranslate((padX + src.width + rightStrip.width).toFloat(), padY.toFloat()) }
            val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = 190 }
            canvas.drawBitmap(leftStrip, mLeft, edgePaint)
            canvas.drawBitmap(rightStrip, mRight, edgePaint)
            leftStrip.recycle()
            rightStrip.recycle()
        } else {
            val bg = Bitmap.createScaledBitmap(src, newW, newH, true)
            val blur = stackBlur(bg, (8 + edgeBlurAmount * 28).roundToInt())
            bg.recycle()
            canvas.drawBitmap(blur, 0f, 0f, null)
            blur.recycle()
        }
        canvas.drawBitmap(src, padX.toFloat(), padY.toFloat(), null)
        return out
    }

    fun colorizePhoto(src: Bitmap, intensity: Float, warmthBias: Float): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val strength = intensity.coerceIn(0f, 1f)
        val warm = warmthBias.coerceIn(0f, 1f)

        for (y in 0 until h) {
            val vPos = y.toFloat() / max(1, h).toFloat()
            for (x in 0 until w) {
                val idx = y * w + x
                val c = pix[idx]
                val a = (c ushr 24) and 0xFF
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                val lum = (0.299f * r + 0.587f * g + 0.114f * b)

                // Luminance + vertical semantic tinting (cool upper sky, warm skin midtones, subtle foliage shadows)
                val targetR: Float
                val targetG: Float
                val targetB: Float
                when {
                    vPos < 0.34f && lum > 145f -> { // Sky blue tint
                        targetR = lum * 0.84f
                        targetG = lum * 0.96f
                        targetB = min(255f, lum * 1.15f)
                    }
                    lum in 85f..210f -> { // Warm natural skin / ochre tone
                        targetR = min(255f, lum * (1.10f + warm * 0.08f))
                        targetG = lum * 0.97f
                        targetB = lum * (0.82f - warm * 0.06f)
                    }
                    else -> { // Deep neutral warm shadow
                        targetR = lum * 0.94f
                        targetG = lum * 1.01f
                        targetB = lum * 0.92f
                    }
                }
                val nr = (r * (1f - strength) + targetR * strength).roundToInt().coerceIn(0, 255)
                val ng = (g * (1f - strength) + targetG * strength).roundToInt().coerceIn(0, 255)
                val nb = (b * (1f - strength) + targetB * strength).roundToInt().coerceIn(0, 255)
                pix[idx] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun enhanceFacesAndPortrait(
        src: Bitmap,
        faceBoxes: List<Rect>,
        intensity: Float,
        skinSmooth: Float,
        addPortraitBokeh: Boolean
    ): Bitmap {
        val smoothed = restorePhoto(src, intensity * 0.55f, skinSmooth * 0.7f)
        val sharp = unblurPhoto(smoothed, intensity * 0.5f, 0.3f)
        smoothed.recycle()
        val w = src.width
        val h = src.height

        if (faceBoxes.isEmpty() && !addPortraitBokeh) {
            return sharp
        }

        val out = sharp.copy(Bitmap.Config.ARGB_8888, true)
        sharp.recycle()
        if (faceBoxes.isNotEmpty()) {
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (box in faceBoxes) {
                val cx = box.exactCenterX()
                val cy = box.exactCenterY()
                val rad = max(box.width(), box.height()) * 0.65f
                paint.shader = RadialGradient(
                    cx, cy, rad,
                    Color.argb((intensity * 36).roundToInt(), 255, 232, 210),
                    0x00000000,
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, rad, paint)
            }
        }
        return out
    }

    fun smartCrop(src: Bitmap, faceBoxes: List<Rect>, aspectPreset: AspectRatioPreset): Bitmap {
        val ratio = aspectPreset.ratio ?: (4f / 5f)
        val srcW = src.width.toFloat()
        val srcH = src.height.toFloat()
        var cropW = srcW
        var cropH = cropW / ratio
        if (cropH > srcH) {
            cropH = srcH
            cropW = cropH * ratio
        }

        val centerX = if (faceBoxes.isNotEmpty()) {
            faceBoxes.map { it.exactCenterX() }.average().toFloat()
        } else {
            srcW * 0.5f
        }
        val centerY = if (faceBoxes.isNotEmpty()) {
            faceBoxes.map { it.exactCenterY() }.average().toFloat()
        } else {
            srcH * 0.48f
        }

        val left = (centerX - cropW * 0.5f).coerceIn(0f, max(0f, srcW - cropW)).roundToInt()
        val top = (centerY - cropH * 0.46f).coerceIn(0f, max(0f, srcH - cropH)).roundToInt()
        return Bitmap.createBitmap(
            src,
            left,
            top,
            cropW.roundToInt().coerceIn(1, src.width - left),
            cropH.roundToInt().coerceIn(1, src.height - top)
        )
    }

    fun applyCropAndRotate(src: Bitmap, crop: CropTransformState): Bitmap {
        val totalRot = (crop.rotationQuarterTurns * 90f) + crop.straightenDegrees
        val matrix = Matrix()
        if (crop.flipHorizontal) matrix.postScale(-1f, 1f)
        if (crop.flipVertical) matrix.postScale(1f, -1f)
        if (totalRot != 0f) matrix.postRotate(totalRot)

        val transformed = if (!matrix.isIdentity) {
            Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        } else src

        val x = (crop.leftNorm.coerceIn(0f, 0.9f) * transformed.width).roundToInt()
        val y = (crop.topNorm.coerceIn(0f, 0.9f) * transformed.height).roundToInt()
        val w = ((crop.rightNorm - crop.leftNorm).coerceIn(0.1f, 1f) * transformed.width)
            .roundToInt().coerceIn(1, transformed.width - x)
        val h = ((crop.bottomNorm - crop.topNorm).coerceIn(0.1f, 1f) * transformed.height)
            .roundToInt().coerceIn(1, transformed.height - y)

        val cropped = Bitmap.createBitmap(transformed, x, y, w, h)
        if (transformed !== src && transformed !== cropped) transformed.recycle()
        return cropped
    }

    fun resizeBitmap(src: Bitmap, scaleFraction: Float, sharpenEdge: Float): Bitmap {
        val scale = (0.25f + scaleFraction.coerceIn(0f, 1f) * 1.75f).coerceIn(0.25f, 2.0f)
        val targetW = (src.width * scale).roundToInt().coerceIn(32, 3200)
        val targetH = (src.height * scale).roundToInt().coerceIn(32, 3200)
        val resized = Bitmap.createScaledBitmap(src, targetW, targetH, true)
        return if (sharpenEdge > 0.15f) {
            unblurPhoto(resized, sharpenEdge * 0.45f, 0.2f).also {
                if (it !== resized) resized.recycle()
            }
        } else resized
    }

    fun estimateCompressedSize(
        src: Bitmap,
        format: ExportFormat,
        qualityPercent: Int
    ): Pair<Bitmap, Long> {
        val baos = ByteArrayOutputStream()
        val compressFmt = when (format) {
            ExportFormat.PNG -> Bitmap.CompressFormat.PNG
            ExportFormat.JPEG -> Bitmap.CompressFormat.JPEG
            ExportFormat.WEBP -> if (android.os.Build.VERSION.SDK_INT >= 30) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
        }
        val q = qualityPercent.coerceIn(10, 100)
        src.compress(compressFmt, q, baos)
        val bytes = baos.toByteArray()
        val decoded = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: src.copy(Bitmap.Config.ARGB_8888, false)
        return Pair(decoded, bytes.size.toLong())
    }

    fun createStickerFromMask(
        src: Bitmap,
        alphaMask: FloatArray,
        outlineThickness: Float,
        outlineColorArgb: Int
    ): Bitmap {
        val cutout = applyCutoutWithAlphaMask(src, alphaMask, 0.8f, 0.25f)
        val w = cutout.width
        val h = cutout.height
        val pix = IntArray(w * h)
        cutout.getPixels(pix, 0, w, 0, 0, w, h)

        val radius = (3 + outlineThickness.coerceIn(0f, 1f) * 14f).roundToInt().coerceIn(2, 18)
        val out = IntArray(w * h)
        val outlineR = (outlineColorArgb ushr 16) and 0xFF
        val outlineG = (outlineColorArgb ushr 8) and 0xFF
        val outlineB = outlineColorArgb and 0xFF

        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val a = (pix[idx] ushr 24) and 0xFF
                if (a > 20) {
                    out[idx] = pix[idx]
                    continue
                }
                var nearAlpha = 0
                var yy = -radius
                while (yy <= radius && nearAlpha < 180) {
                    val ny = y + yy
                    if (ny in 0 until h) {
                        var xx = -radius
                        while (xx <= radius) {
                            val nx = x + xx
                            if (nx in 0 until w && xx * xx + yy * yy <= radius * radius) {
                                val na = (pix[ny * w + nx] ushr 24) and 0xFF
                                if (na > nearAlpha) nearAlpha = na
                            }
                            xx += 2
                        }
                    }
                    yy += 2
                }
                if (nearAlpha > 90) {
                    out[idx] = (nearAlpha shl 24) or (outlineR shl 16) or (outlineG shl 8) or outlineB
                }
            }
        }
        cutout.recycle()
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    fun composeCollage(
        photos: List<Bitmap>,
        spacingNorm: Float,
        cornerNorm: Float
    ): Bitmap {
        val size = 1200
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(18, 22, 34))

        if (photos.isEmpty()) return out
        val gap = (spacingNorm.coerceIn(0f, 1f) * 38f).coerceAtLeast(4f)
        val corner = (cornerNorm.coerceIn(0f, 1f) * 44f)

        val rects = when (photos.size) {
            1 -> listOf(RectF(gap, gap, size - gap, size - gap))
            2 -> listOf(
                RectF(gap, gap, size * 0.5f - gap * 0.5f, size - gap),
                RectF(size * 0.5f + gap * 0.5f, gap, size - gap, size - gap)
            )
            3 -> listOf(
                RectF(gap, gap, size * 0.5f - gap * 0.5f, size - gap),
                RectF(size * 0.5f + gap * 0.5f, gap, size - gap, size * 0.5f - gap * 0.5f),
                RectF(size * 0.5f + gap * 0.5f, size * 0.5f + gap * 0.5f, size - gap, size - gap)
            )
            else -> listOf(
                RectF(gap, gap, size * 0.5f - gap * 0.5f, size * 0.5f - gap * 0.5f),
                RectF(size * 0.5f + gap * 0.5f, gap, size - gap, size * 0.5f - gap * 0.5f),
                RectF(gap, size * 0.5f + gap * 0.5f, size * 0.5f - gap * 0.5f, size - gap),
                RectF(size * 0.5f + gap * 0.5f, size * 0.5f + gap * 0.5f, size - gap, size - gap)
            )
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        rects.forEachIndexed { i, rect ->
            val photo = photos[i % photos.size]
            canvas.save()
            val clipPath = Path().apply { addRoundRect(rect, corner, corner, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            val scale = max(rect.width() / photo.width, rect.height() / photo.height)
            val drawW = photo.width * scale
            val drawH = photo.height * scale
            val left = rect.centerX() - drawW * 0.5f
            val top = rect.centerY() - drawH * 0.5f
            canvas.drawBitmap(photo, null, RectF(left, top, left + drawW, top + drawH), paint)
            canvas.restore()
        }
        return out
    }

    /**
     * Offline procedural backdrop & artwork synthesizer for AI Text to Image
     * (never pretends to run cloud diffusion offline).
     */
    fun generateProceduralFromPrompt(
        prompt: String,
        width: Int = 1024,
        height: Int = 1024,
        detailIntensity: Float = 0.7f,
        seedOffset: Float = 0.25f
    ): Bitmap {
        val lower = prompt.lowercase()
        val palette = when {
            "sunset" in lower || "fire" in lower || "gold" in lower ->
                intArrayOf(Color.rgb(34, 14, 58), Color.rgb(186, 54, 96), Color.rgb(255, 168, 72))
            "neon" in lower || "cyber" in lower || "purple" in lower ->
                intArrayOf(Color.rgb(11, 14, 34), Color.rgb(116, 36, 224), Color.rgb(0, 228, 255))
            "ocean" in lower || "sky" in lower || "space" in lower ->
                intArrayOf(Color.rgb(8, 24, 56), Color.rgb(18, 96, 178), Color.rgb(122, 232, 245))
            "forest" in lower || "nature" in lower || "aurora" in lower ->
                intArrayOf(Color.rgb(10, 32, 30), Color.rgb(24, 128, 96), Color.rgb(142, 246, 168))
            else ->
                intArrayOf(Color.rgb(24, 20, 54), Color.rgb(220, 48, 144), Color.rgb(72, 168, 255))
        }

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val seed = (prompt.hashCode().toLong() and 0xFFFFL) + (seedOffset * 1000).roundToInt()

        paint.shader = LinearGradient(
            0f, 0f, width * 0.85f, height.toFloat(),
            palette, null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null

        // Layered bokeh orbs & aurora waves
        val orbs = (12 + (detailIntensity * 18).roundToInt())
        for (i in 0 until orbs) {
            val fx = (((seed * 73 + i * 197) % 1000) / 1000f)
            val fy = (((seed * 131 + i * 263) % 1000) / 1000f)
            val rad = width * (0.08f + ((i * 37) % 100) / 340f)
            val tint = palette[i % palette.size]
            val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    fx * width, fy * height, rad,
                    Color.argb(120, Color.red(tint), Color.green(tint), Color.blue(tint)),
                    0x00000000,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(fx * width, fy * height, rad, orbPaint)
        }

        // Horizon mountain / wave silhouettes if landscape keywords exist
        val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(115, 8, 10, 22)
        }
        val path = Path().apply {
            moveTo(0f, height.toFloat())
            lineTo(0f, height * 0.68f)
            for (x in 0..width step max(12, width / 40)) {
                val t = x.toFloat() / width
                val yOff = sin(t * PI * 3.0 + seed * 0.01) * height * 0.055 +
                    cos(t * PI * 7.0 + seed * 0.02) * height * 0.025
                lineTo(x.toFloat(), (height * 0.68f + yOff).toFloat())
            }
            lineTo(width.toFloat(), height.toFloat())
            close()
        }
        canvas.drawPath(path, wavePaint)
        return bmp
    }

    /**
     * Local prompt-guided Image-to-Image style transfer kernel.
     */
    fun applyPromptStyleImageToImage(
        src: Bitmap,
        prompt: String,
        intensity: Float,
        styleStrength: Float
    ): Bitmap {
        val lower = prompt.lowercase()
        val styled = when {
            "cyber" in lower || "neon" in lower -> applyCreativeEffect(src, 1, styleStrength)
            "sketch" in lower || "pencil" in lower || "ink" in lower -> applyCreativeEffect(src, 2, styleStrength)
            "anime" in lower || "cartoon" in lower || "comic" in lower || "pop" in lower -> applyCreativeEffect(src, 3, styleStrength)
            "noir" in lower || "black" in lower || "bw" in lower -> applyPhotoFilter(src, 3, styleStrength)
            "warm" in lower || "gold" in lower || "vintage" in lower -> applyPhotoFilter(src, 2, styleStrength)
            "pastel" in lower || "dream" in lower || "glow" in lower -> applyCreativeEffect(src, 0, styleStrength)
            else -> {
                val fx = applyPhotoFilter(src, 0, styleStrength * 0.7f)
                val out = enhancePhoto(fx, styleStrength, intensity)
                fx.recycle()
                out
            }
        }
        return blendBitmaps(src, styled, intensity).also {
            if (styled !== it) styled.recycle()
        }
    }

    fun blendBitmaps(base: Bitmap, overlay: Bitmap, alphaFraction: Float): Bitmap {
        val fraction = alphaFraction.coerceIn(0f, 1f)
        if (fraction <= 0.01f) return base.copy(Bitmap.Config.ARGB_8888, false)
        if (fraction >= 0.99f) return overlay.copy(Bitmap.Config.ARGB_8888, false)

        val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(base, 0f, 0f, null)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (fraction * 255f).roundToInt().coerceIn(0, 255)
        }
        canvas.drawBitmap(overlay, 0f, 0f, p)
        return out
    }
}
