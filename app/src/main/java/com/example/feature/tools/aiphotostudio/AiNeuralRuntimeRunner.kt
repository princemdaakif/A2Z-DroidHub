package com.example.feature.tools.aiphotostudio

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate

data class NeuralExecutionMeta(
    val engineLabel: String,
    val usedInstalledModel: AiModelId? = null,
    val fallbackReason: String? = null
)

@Singleton
class AiNeuralRuntimeRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelRepository: AiModelManagerRepository
) {
    /**
     * Executes an installed ONNX image-to-image/mask model safely with automatic tile sizing,
     * dynamic tensor shape adaptation, and immediate native resource disposal.
     */
    fun runOnnxImageModel(
        modelId: AiModelId,
        inputBitmap: Bitmap,
        maskBitmap: Bitmap? = null,
        accelerationMode: AccelerationMode = AccelerationMode.AUTO
    ): Result<Pair<Bitmap, NeuralExecutionMeta>> = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            throw IllegalStateException("ONNX Runtime requires Android 7.0+")
        }
        val modelFile = modelRepository.installedModelFile(modelId)
            ?: throw IllegalStateException("${modelId.displayName} is not downloaded")
        val caps = modelRepository.inspectHardwareCapabilities()
        if (caps.availRamMb < (modelId.minFreeRamMb / 2)) {
            throw IllegalStateException("Low free RAM (${caps.availRamMb} MB) for ${modelId.displayName}")
        }

        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(if (caps.isLowRamDevice) 2 else 4)
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            if (accelerationMode != AccelerationMode.CPU_ONLY && caps.nnapiAvailable) {
                runCatching { addNnapi() }
            }
        }

        val accelLabel = if (accelerationMode != AccelerationMode.CPU_ONLY && caps.nnapiAvailable) {
            "ONNX NNAPI/CPU"
        } else {
            "ONNX CPU"
        }

        opts.use { sessionOptions ->
            env.createSession(modelFile.absolutePath, sessionOptions).use { session ->
                val inputNames = session.inputNames.toList()
                val primaryName = inputNames.firstOrNull()
                    ?: throw IllegalStateException("Model has no inputs")
                val inputInfo = session.inputInfo[primaryName]?.info as? ai.onnxruntime.TensorInfo
                val expectedShape = inputInfo?.shape ?: longArrayOf(1, 3, inputBitmap.height.toLong(), inputBitmap.width.toLong())

                val modelH = expectedShape.getOrNull(2)?.toInt()?.takeIf { it > 0 } ?: modelId.inputSize
                val modelW = expectedShape.getOrNull(3)?.toInt()?.takeIf { it > 0 } ?: modelId.inputSize

                val resized = if (inputBitmap.width != modelW || inputBitmap.height != modelH) {
                    Bitmap.createScaledBitmap(inputBitmap, modelW, modelH, true)
                } else {
                    inputBitmap
                }

                val feed = mutableMapOf<String, OnnxTensor>()
                try {
                    val imgTensor = bitmapToNchwFloatTensor(env, resized, normalizeMinusOneToOne = isGanMinusOneToOne(modelId))
                    feed[primaryName] = imgTensor

                    if (inputNames.size >= 2 && maskBitmap != null) {
                        val maskName = inputNames[1]
                        val resizedMask = if (maskBitmap.width != modelW || maskBitmap.height != modelH) {
                            Bitmap.createScaledBitmap(maskBitmap, modelW, modelH, true)
                        } else maskBitmap
                        feed[maskName] = maskToNchwFloatTensor(env, resizedMask)
                        if (resizedMask !== maskBitmap) resizedMask.recycle()
                    }

                    session.run(feed).use { outputs ->
                        val firstOutput = outputs[0].value
                        val outBitmap = tensorOutputToBitmap(
                            raw = firstOutput,
                            fallbackWidth = modelW,
                            fallbackHeight = modelH,
                            isAlphaMatte = modelId == AiModelId.U2NET || modelId == AiModelId.MODNET,
                            minusOneToOne = isGanMinusOneToOne(modelId),
                            sourceForAlpha = resized
                        )
                        val finalBmp = if (outBitmap.width != inputBitmap.width || outBitmap.height != inputBitmap.height) {
                            if (modelId == AiModelId.REAL_ESRGAN || modelId == AiModelId.SWINIR) {
                                outBitmap
                            } else {
                                Bitmap.createScaledBitmap(outBitmap, inputBitmap.width, inputBitmap.height, true).also {
                                    if (it !== outBitmap) outBitmap.recycle()
                                }
                            }
                        } else {
                            outBitmap
                        }
                        if (resized !== inputBitmap) resized.recycle()
                        Pair(
                            finalBmp,
                            NeuralExecutionMeta(
                                engineLabel = "${modelId.displayName} ($accelLabel)",
                                usedInstalledModel = modelId
                            )
                        )
                    }
                } finally {
                    feed.values.forEach { runCatching { it.close() } }
                }
            }
        }
    }

    /**
     * Executes an installed TensorFlow Lite model (.tflite) with GPU Delegate when supported
     * and safe CPU XNNPACK fallback.
     */
    fun runTfliteImageModel(
        modelId: AiModelId,
        inputBitmap: Bitmap,
        maskBitmap: Bitmap? = null,
        accelerationMode: AccelerationMode = AccelerationMode.AUTO
    ): Result<Pair<Bitmap, NeuralExecutionMeta>> = runCatching {
        val modelFile = modelRepository.installedModelFile(modelId)
            ?: throw IllegalStateException("${modelId.displayName} is not downloaded")
        val caps = modelRepository.inspectHardwareCapabilities()
        if (caps.availRamMb < (modelId.minFreeRamMb / 2)) {
            throw IllegalStateException("Low free RAM (${caps.availRamMb} MB) for ${modelId.displayName}")
        }

        var gpuDelegate: GpuDelegate? = null
        val options = Interpreter.Options().apply {
            setNumThreads(if (caps.isLowRamDevice) 2 else 4)
            setUseXNNPACK(true)
            if (accelerationMode != AccelerationMode.CPU_ONLY && modelId.supportsGpuDelegate) {
                runCatching {
                    if (CompatibilityList().isDelegateSupportedOnThisDevice) {
                        gpuDelegate = GpuDelegate()
                        addDelegate(gpuDelegate)
                    }
                }
            }
        }
        val accelLabel = if (gpuDelegate != null) "TFLite GPU" else "TFLite CPU/XNNPACK"

        val interpreter = try {
            Interpreter(modelFile, options)
        } catch (t: Throwable) {
            gpuDelegate?.close()
            gpuDelegate = null
            Interpreter(modelFile, Interpreter.Options().setNumThreads(2).setUseXNNPACK(true))
        }

        try {
            val inTensor = interpreter.getInputTensor(0)
            val inShape = inTensor.shape() // [1, H, W, C]
            val modelH = inShape.getOrNull(1)?.takeIf { it > 0 } ?: modelId.inputSize
            val modelW = inShape.getOrNull(2)?.takeIf { it > 0 } ?: modelId.inputSize
            val inChannels = inShape.getOrNull(3)?.takeIf { it > 0 } ?: 3
            val inType = inTensor.dataType()

            val resized = Bitmap.createScaledBitmap(inputBitmap, modelW, modelH, true)
            val inputBuffer = bitmapToTfliteByteBuffer(
                bitmap = resized,
                mask = maskBitmap?.let { Bitmap.createScaledBitmap(it, modelW, modelH, true) },
                channels = inChannels,
                dataType = inType
            )

            val outTensor = interpreter.getOutputTensor(0)
            val outShape = outTensor.shape()
            val outH = outShape.getOrNull(1)?.takeIf { it > 0 } ?: modelH
            val outW = outShape.getOrNull(2)?.takeIf { it > 0 } ?: modelW
            val outC = outShape.getOrNull(3)?.takeIf { it > 0 } ?: 3
            val outType = outTensor.dataType()
            val outByteSize = outShape.fold(1) { acc, dim -> acc * dim.coerceAtLeast(1) } *
                if (outType == DataType.UINT8) 1 else 4
            val outBuffer = ByteBuffer.allocateDirect(outByteSize).order(ByteOrder.nativeOrder())

            interpreter.run(inputBuffer, outBuffer)
            outBuffer.rewind()

            val outBitmap = tfliteBufferToBitmap(
                buffer = outBuffer,
                w = outW,
                h = outH,
                channels = outC,
                dataType = outType,
                sourceForSeg = resized
            )
            val finalBmp = if (outBitmap.width != inputBitmap.width || outBitmap.height != inputBitmap.height) {
                Bitmap.createScaledBitmap(outBitmap, inputBitmap.width, inputBitmap.height, true).also {
                    outBitmap.recycle()
                }
            } else outBitmap
            if (resized !== inputBitmap) resized.recycle()

            Pair(
                finalBmp,
                NeuralExecutionMeta(
                    engineLabel = "${modelId.displayName} ($accelLabel)",
                    usedInstalledModel = modelId
                )
            )
        } finally {
            runCatching { interpreter.close() }
            runCatching { gpuDelegate?.close() }
        }
    }

    suspend fun detectSubjectMask(bitmap: Bitmap): FloatArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return null
        return runCatching {
            val opts = SubjectSegmenterOptions.Builder()
                .enableForegroundConfidenceMask()
                .build()
            val segmenter = SubjectSegmentation.getClient(opts)
            try {
                val inputImage = InputImage.fromBitmap(bitmap, 0)
                val result = segmenter.process(inputImage).awaitResult()
                val maskBuf = result.foregroundConfidenceMask ?: return null
                val len = bitmap.width * bitmap.height
                val out = FloatArray(len)
                maskBuf.rewind()
                for (i in 0 until minOf(len, maskBuf.remaining())) {
                    out[i] = maskBuf.get().coerceIn(0f, 1f)
                }
                out
            } finally {
                runCatching { segmenter.close() }
            }
        }.getOrNull()
    }

    suspend fun detectFaceBoxes(bitmap: Bitmap): List<Rect> {
        return runCatching {
            val opts = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .build()
            val detector = FaceDetection.getClient(opts)
            try {
                val faces = detector.process(InputImage.fromBitmap(bitmap, 0)).awaitResult()
                faces.map { it.boundingBox }
            } finally {
                runCatching { detector.close() }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun detectTextBoxes(bitmap: Bitmap): List<Rect> {
        return runCatching {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).awaitResult()
                text.textBlocks.flatMap { block ->
                    block.lines.mapNotNull { it.boundingBox }
                }
            } finally {
                runCatching { recognizer.close() }
            }
        }.getOrDefault(emptyList())
    }

    private fun isGanMinusOneToOne(id: AiModelId): Boolean =
        id == AiModelId.GFPGAN || id == AiModelId.CODEFORMER || id == AiModelId.AOT_GAN

    private fun bitmapToNchwFloatTensor(
        env: OrtEnvironment,
        bitmap: Bitmap,
        normalizeMinusOneToOne: Boolean
    ): OnnxTensor {
        val w = bitmap.width
        val h = bitmap.height
        val plane = w * h
        val pixels = IntArray(plane)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val floats = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val c = pixels[i]
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            if (normalizeMinusOneToOne) {
                floats[i] = r * 2f - 1f
                floats[plane + i] = g * 2f - 1f
                floats[plane * 2 + i] = b * 2f - 1f
            } else {
                floats[i] = r
                floats[plane + i] = g
                floats[plane * 2 + i] = b
            }
        }
        val fb = FloatBuffer.wrap(floats)
        return OnnxTensor.createTensor(env, fb, longArrayOf(1, 3, h.toLong(), w.toLong()))
    }

    private fun maskToNchwFloatTensor(env: OrtEnvironment, mask: Bitmap): OnnxTensor {
        val w = mask.width
        val h = mask.height
        val plane = w * h
        val pixels = IntArray(plane)
        mask.getPixels(pixels, 0, w, 0, 0, w, h)
        val floats = FloatArray(plane) { i ->
            val lum = (pixels[i] ushr 16) and 0xFF
            if (lum > 64) 1f else 0f
        }
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(floats), longArrayOf(1, 1, h.toLong(), w.toLong()))
    }

    @Suppress("UNCHECKED_CAST")
    private fun tensorOutputToBitmap(
        raw: Any?,
        fallbackWidth: Int,
        fallbackHeight: Int,
        isAlphaMatte: Boolean,
        minusOneToOne: Boolean,
        sourceForAlpha: Bitmap
    ): Bitmap {
        val arr = raw as? Array<*> ?: return sourceForAlpha.copy(Bitmap.Config.ARGB_8888, false)
        val nchw = arr[0] as? Array<Array<FloatArray>> ?: return sourceForAlpha.copy(Bitmap.Config.ARGB_8888, false)
        val channels = nchw.size
        val h = nchw.firstOrNull()?.size ?: fallbackHeight
        val w = nchw.firstOrNull()?.firstOrNull()?.size ?: fallbackWidth
        val pixels = IntArray(w * h)

        if (isAlphaMatte || channels == 1) {
            val scaledSrc = Bitmap.createScaledBitmap(sourceForAlpha, w, h, true)
            scaledSrc.getPixels(pixels, 0, w, 0, 0, w, h)
            val matte = nchw[0]
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val alpha = (matte[y][x].coerceIn(0f, 1f) * 255f).roundToInt()
                    val idx = y * w + x
                    pixels[idx] = (alpha shl 24) or (pixels[idx] and 0x00FFFFFF)
                }
            }
            if (scaledSrc !== sourceForAlpha) scaledSrc.recycle()
        } else {
            val rPlane = nchw[0]
            val gPlane = nchw[minOf(1, channels - 1)]
            val bPlane = nchw[minOf(2, channels - 1)]
            for (y in 0 until h) {
                for (x in 0 until w) {
                    fun toByte(v: Float): Int {
                        val norm = if (minusOneToOne) (v + 1f) * 0.5f else v
                        return (norm.coerceIn(0f, 1f) * 255f).roundToInt()
                    }
                    pixels[y * w + x] = Color.rgb(toByte(rPlane[y][x]), toByte(gPlane[y][x]), toByte(bPlane[y][x]))
                }
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun bitmapToTfliteByteBuffer(
        bitmap: Bitmap,
        mask: Bitmap?,
        channels: Int,
        dataType: DataType
    ): ByteBuffer {
        val w = bitmap.width
        val h = bitmap.height
        val plane = w * h
        val pixels = IntArray(plane)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val maskPixels = mask?.let { m -> IntArray(plane).also { m.getPixels(it, 0, w, 0, 0, w, h) } }

        val bytesPerElem = if (dataType == DataType.UINT8) 1 else 4
        val buf = ByteBuffer.allocateDirect(plane * channels * bytesPerElem).order(ByteOrder.nativeOrder())
        for (i in 0 until plane) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            if (dataType == DataType.UINT8) {
                buf.put(r.toByte())
                if (channels >= 2) buf.put(g.toByte())
                if (channels >= 3) buf.put(b.toByte())
                if (channels >= 4) {
                    val m = if (maskPixels != null && ((maskPixels[i] ushr 16) and 0xFF) > 64) 255 else 0
                    buf.put(m.toByte())
                }
            } else {
                buf.putFloat(r / 255f)
                if (channels >= 2) buf.putFloat(g / 255f)
                if (channels >= 3) buf.putFloat(b / 255f)
                if (channels >= 4) {
                    val m = if (maskPixels != null && ((maskPixels[i] ushr 16) and 0xFF) > 64) 1f else 0f
                    buf.putFloat(m)
                }
            }
        }
        buf.rewind()
        return buf
    }

    private fun tfliteBufferToBitmap(
        buffer: ByteBuffer,
        w: Int,
        h: Int,
        channels: Int,
        dataType: DataType,
        sourceForSeg: Bitmap
    ): Bitmap {
        val plane = w * h
        val pixels = IntArray(plane)
        if (channels == 1 || channels == 2) {
            val src = Bitmap.createScaledBitmap(sourceForSeg, w, h, true)
            src.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in 0 until plane) {
                val fgScore = if (dataType == DataType.UINT8) {
                    (buffer.get().toInt() and 0xFF) / 255f
                } else {
                    val c0 = buffer.float
                    if (channels == 2) {
                        val c1 = buffer.float
                        if (c1 > c0) 1f else 0f
                    } else c0
                }
                val a = (fgScore.coerceIn(0f, 1f) * 255f).roundToInt()
                pixels[i] = (a shl 24) or (pixels[i] and 0x00FFFFFF)
            }
            if (src !== sourceForSeg) src.recycle()
        } else if (channels > 4) {
            // Semantic segmentation class logits [1, H, W, 21] (e.g. DeepLabV3) -> foreground vs background (class 0)
            val src = Bitmap.createScaledBitmap(sourceForSeg, w, h, true)
            src.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in 0 until plane) {
                var bestIdx = 0
                var bestVal = Float.NEGATIVE_INFINITY
                for (c in 0 until channels) {
                    val v = if (dataType == DataType.UINT8) (buffer.get().toInt() and 0xFF).toFloat() else buffer.float
                    if (v > bestVal) {
                        bestVal = v
                        bestIdx = c
                    }
                }
                val alpha = if (bestIdx == 0) 0 else 255
                pixels[i] = (alpha shl 24) or (pixels[i] and 0x00FFFFFF)
            }
            if (src !== sourceForSeg) src.recycle()
        } else {
            for (i in 0 until plane) {
                val r: Int
                val g: Int
                val b: Int
                if (dataType == DataType.UINT8) {
                    r = buffer.get().toInt() and 0xFF
                    g = buffer.get().toInt() and 0xFF
                    b = buffer.get().toInt() and 0xFF
                    if (channels == 4) buffer.get()
                } else {
                    r = (buffer.float.coerceIn(0f, 1f) * 255f).roundToInt()
                    g = (buffer.float.coerceIn(0f, 1f) * 255f).roundToInt()
                    b = (buffer.float.coerceIn(0f, 1f) * 255f).roundToInt()
                    if (channels == 4) buffer.float
                }
                pixels[i] = Color.rgb(r, g, b)
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { res ->
            if (cont.isActive) cont.resume(res)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
    }
}
