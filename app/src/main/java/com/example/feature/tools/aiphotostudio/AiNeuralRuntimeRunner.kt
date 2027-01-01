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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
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
    private data class CachedOnnx(
        val session: OrtSession,
        val fileLength: Long,
        val fileLastMod: Long,
        val accelLabel: String
    )

    private data class CachedTflite(
        val interpreter: Interpreter,
        val gpuDelegate: GpuDelegate?,
        val fileLength: Long,
        val fileLastMod: Long,
        val accelLabel: String
    )

    private val onnxCache = ConcurrentHashMap<String, CachedOnnx>()
    private val tfliteCache = ConcurrentHashMap<String, CachedTflite>()
    private val inFlightModels = ConcurrentHashMap.newKeySet<AiModelId>()
    private val modelCooldownUntilMs = ConcurrentHashMap<AiModelId, Long>()
    private val modelCooldownDurationMs = 60_000L
    private val mlKitTimeoutMs = 2000L
    private val mlKitMaxDimPx = 640

    fun isModelCoolingDown(modelId: AiModelId): Boolean {
        val until = modelCooldownUntilMs[modelId] ?: return false
        return android.os.SystemClock.elapsedRealtime() < until
    }

    fun markModelTimedOut(modelId: AiModelId) {
        modelCooldownUntilMs[modelId] = android.os.SystemClock.elapsedRealtime() + modelCooldownDurationMs
    }

    fun isModelWarm(modelId: AiModelId, accelerationMode: AccelerationMode): Boolean {
        val caps = modelRepository.inspectHardwareCapabilities()
        return when (modelId.runtime) {
            AiModelRuntime.ONNX -> {
                val useNnapi = accelerationMode == AccelerationMode.GPU_PREFERRED && caps.nnapiAvailable && !caps.isLowRamDevice
                onnxCache.containsKey("${modelId.name}_${if (useNnapi) "nnapi" else "cpu"}")
            }
            AiModelRuntime.TFLITE -> {
                val tryGpu = accelerationMode == AccelerationMode.GPU_PREFERRED && modelId.supportsGpuDelegate && !caps.isLowRamDevice
                tfliteCache.containsKey("${modelId.name}_${if (tryGpu) "gpu" else "cpu"}")
            }
        }
    }

    /**
     * Releases any cached ONNX/TFLite sessions to reclaim native memory when leaving Studio.
     */
    fun releaseCachedSessions() {
        onnxCache.values.forEach { runCatching { it.session.close() } }
        onnxCache.clear()
        tfliteCache.values.forEach {
            runCatching { it.interpreter.close() }
            runCatching { it.gpuDelegate?.close() }
        }
        tfliteCache.clear()
    }

    /**
     * Executes an installed ONNX image-to-image/mask model with cached sessions so tiled
     * processing does NOT reload/re-optimize the model file for every tile.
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
        if (inputBitmap.isRecycled) {
            throw IllegalStateException("Source image unavailable")
        }
        if (isModelCoolingDown(modelId)) {
            throw IllegalStateException("${modelId.displayName} cooling down after slow run")
        }
        if (!inFlightModels.add(modelId)) {
            throw IllegalStateException("${modelId.displayName} is already busy")
        }
        try {
        val modelFile = modelRepository.installedModelFile(modelId)
            ?: throw IllegalStateException("${modelId.displayName} is not downloaded")
        val caps = modelRepository.inspectHardwareCapabilities()
        if (caps.availRamMb < (modelId.minFreeRamMb / 2)) {
            throw IllegalStateException("Low free RAM (${caps.availRamMb} MB) for ${modelId.displayName}")
        }

        val env = OrtEnvironment.getEnvironment()
        val useNnapi = accelerationMode == AccelerationMode.GPU_PREFERRED && caps.nnapiAvailable && !caps.isLowRamDevice
        val cacheKey = "${modelId.name}_${if (useNnapi) "nnapi" else "cpu"}"

        val cached = getOrCreateOnnxSession(
            env = env,
            cacheKey = cacheKey,
            modelPath = modelFile.absolutePath,
            fileLength = modelFile.length(),
            fileLastMod = modelFile.lastModified(),
            useNnapi = useNnapi,
            isLowRam = caps.isLowRamDevice
        )

        val session = cached.session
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

            synchronized(session) {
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
                                if (it !== outBitmap && outBitmap !== inputBitmap) outBitmap.recycle()
                            }
                        }
                    } else {
                        outBitmap
                    }
                    if (resized !== inputBitmap && resized !== finalBmp) resized.recycle()
                    Pair(
                        finalBmp,
                        NeuralExecutionMeta(
                            engineLabel = "${modelId.displayName} (${cached.accelLabel})",
                            usedInstalledModel = modelId
                        )
                    )
                }
            }
        } finally {
            feed.values.forEach { runCatching { it.close() } }
        }
        } finally {
            inFlightModels.remove(modelId)
        }
    }.onFailure { markModelTimedOut(modelId) }

    private fun getOrCreateOnnxSession(
        env: OrtEnvironment,
        cacheKey: String,
        modelPath: String,
        fileLength: Long,
        fileLastMod: Long,
        useNnapi: Boolean,
        isLowRam: Boolean
    ): CachedOnnx {
        val existing = onnxCache[cacheKey]
        if (existing != null && existing.fileLength == fileLength && existing.fileLastMod == fileLastMod) {
            return existing
        }
        existing?.let { runCatching { it.session.close() } }

        val threads = if (isLowRam) 2 else Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads)
            setInterOpNumThreads(1)
            // BASIC_OPT starts up ~10x faster than ALL_OPT on mobile CPUs while keeping fast SIMD kernels.
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            if (useNnapi) {
                runCatching { addNnapi() }
            }
        }
        val session = opts.use { env.createSession(modelPath, it) }
        val accelLabel = if (useNnapi) "ONNX NNAPI/CPU" else "ONNX CPU"
        return CachedOnnx(session, fileLength, fileLastMod, accelLabel).also {
            onnxCache[cacheKey] = it
        }
    }

    /**
     * Executes an installed TensorFlow Lite model (.tflite) using a cached Interpreter
     * so repeated edits & tiles execute instantaneously.
     */
    fun runTfliteImageModel(
        modelId: AiModelId,
        inputBitmap: Bitmap,
        maskBitmap: Bitmap? = null,
        accelerationMode: AccelerationMode = AccelerationMode.AUTO
    ): Result<Pair<Bitmap, NeuralExecutionMeta>> = runCatching {
        if (inputBitmap.isRecycled) {
            throw IllegalStateException("Source image unavailable")
        }
        if (isModelCoolingDown(modelId)) {
            throw IllegalStateException("${modelId.displayName} cooling down after slow run")
        }
        if (!inFlightModels.add(modelId)) {
            throw IllegalStateException("${modelId.displayName} is already busy")
        }
        try {
        val modelFile = modelRepository.installedModelFile(modelId)
            ?: throw IllegalStateException("${modelId.displayName} is not downloaded")
        val caps = modelRepository.inspectHardwareCapabilities()
        if (caps.availRamMb < (modelId.minFreeRamMb / 2)) {
            throw IllegalStateException("Low free RAM (${caps.availRamMb} MB) for ${modelId.displayName}")
        }

        val tryGpu = accelerationMode == AccelerationMode.GPU_PREFERRED &&
            modelId.supportsGpuDelegate &&
            !caps.isLowRamDevice
        val cacheKey = "${modelId.name}_${if (tryGpu) "gpu" else "cpu"}"

        val cached = getOrCreateTfliteInterpreter(
            cacheKey = cacheKey,
            modelFile = modelFile,
            tryGpu = tryGpu,
            isLowRam = caps.isLowRamDevice
        )

        val interpreter = cached.interpreter
        synchronized(interpreter) {
            val inTensor = interpreter.getInputTensor(0)
            val inShape = inTensor.shape() // [1, H, W, C]
            val modelH = inShape.getOrNull(1)?.takeIf { it > 0 } ?: modelId.inputSize
            val modelW = inShape.getOrNull(2)?.takeIf { it > 0 } ?: modelId.inputSize
            val inChannels = inShape.getOrNull(3)?.takeIf { it > 0 } ?: 3
            val inType = inTensor.dataType()

            val resized = if (inputBitmap.width != modelW || inputBitmap.height != modelH) {
                Bitmap.createScaledBitmap(inputBitmap, modelW, modelH, true)
            } else {
                inputBitmap
            }
            val resizedMask = maskBitmap?.let {
                if (it.width != modelW || it.height != modelH) Bitmap.createScaledBitmap(it, modelW, modelH, true) else it
            }
            val inputBuffer = bitmapToTfliteByteBuffer(
                bitmap = resized,
                mask = resizedMask,
                channels = inChannels,
                dataType = inType
            )
            if (resizedMask != null && resizedMask !== maskBitmap) resizedMask.recycle()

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
                    if (it !== outBitmap && outBitmap !== inputBitmap) outBitmap.recycle()
                }
            } else outBitmap
            if (resized !== inputBitmap && resized !== finalBmp) resized.recycle()

            Pair(
                finalBmp,
                NeuralExecutionMeta(
                    engineLabel = "${modelId.displayName} (${cached.accelLabel})",
                    usedInstalledModel = modelId
                )
            )
        }
        } finally {
            inFlightModels.remove(modelId)
        }
    }.onFailure { markModelTimedOut(modelId) }

    private fun getOrCreateTfliteInterpreter(
        cacheKey: String,
        modelFile: java.io.File,
        tryGpu: Boolean,
        isLowRam: Boolean
    ): CachedTflite {
        val len = modelFile.length()
        val mod = modelFile.lastModified()
        val existing = tfliteCache[cacheKey]
        if (existing != null && existing.fileLength == len && existing.fileLastMod == mod) {
            return existing
        }
        existing?.let {
            runCatching { it.interpreter.close() }
            runCatching { it.gpuDelegate?.close() }
        }

        val threads = if (isLowRam) 2 else Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        var gpuDelegate: GpuDelegate? = null
        val options = Interpreter.Options().apply {
            setNumThreads(threads)
            setUseXNNPACK(true)
            if (tryGpu) {
                runCatching {
                    if (CompatibilityList().isDelegateSupportedOnThisDevice) {
                        gpuDelegate = GpuDelegate()
                        addDelegate(gpuDelegate)
                    }
                }
            }
        }
        val accelLabel = if (gpuDelegate != null) "TFLite GPU" else "TFLite XNNPACK"
        val interpreter = try {
            Interpreter(modelFile, options)
        } catch (_: Throwable) {
            gpuDelegate?.close()
            gpuDelegate = null
            Interpreter(modelFile, Interpreter.Options().setNumThreads(threads).setUseXNNPACK(true))
        }
        return CachedTflite(interpreter, gpuDelegate, len, mod, accelLabel).also {
            tfliteCache[cacheKey] = it
        }
    }

    /**
     * Runs ML Kit Subject Segmentation on a fast downscaled proxy with a strict 2.5s timeout
     * so offline devices without Play Services modules never hang forever.
     */
    suspend fun detectSubjectMask(bitmap: Bitmap): FloatArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return null
        val proxy = createFastProxy(bitmap, 512)
        val shouldRecycle = proxy !== bitmap
        return try {
            withTimeoutOrNull(mlKitTimeoutMs) {
                runCatching {
                    val opts = SubjectSegmenterOptions.Builder()
                        .enableForegroundConfidenceMask()
                        .build()
                    val segmenter = SubjectSegmentation.getClient(opts)
                    try {
                        val result = segmenter.process(InputImage.fromBitmap(proxy, 0)).awaitResult()
                        val maskBuf = result.foregroundConfidenceMask ?: return@runCatching null
                        val pw = proxy.width
                        val ph = proxy.height
                        val pLen = pw * ph
                        val small = FloatArray(pLen)
                        maskBuf.rewind()
                        for (i in 0 until minOf(pLen, maskBuf.remaining())) {
                            small[i] = maskBuf.get().coerceIn(0f, 1f)
                        }
                        if (pw == bitmap.width && ph == bitmap.height) {
                            small
                        } else {
                            upscaleFloatMaskBilinear(small, pw, ph, bitmap.width, bitmap.height)
                        }
                    } finally {
                        runCatching { segmenter.close() }
                    }
                }.getOrNull()
            }
        } finally {
            if (shouldRecycle) proxy.recycle()
        }
    }

    suspend fun detectFaceBoxes(bitmap: Bitmap): List<Rect> {
        val proxy = createFastProxy(bitmap, mlKitMaxDimPx)
        val shouldRecycle = proxy !== bitmap
        val sx = bitmap.width.toFloat() / max(1, proxy.width)
        val sy = bitmap.height.toFloat() / max(1, proxy.height)
        return try {
            withTimeoutOrNull(mlKitTimeoutMs) {
                runCatching {
                    val opts = FaceDetectorOptions.Builder()
                        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                        .build()
                    val detector = FaceDetection.getClient(opts)
                    try {
                        val faces = detector.process(InputImage.fromBitmap(proxy, 0)).awaitResult()
                        faces.map { face ->
                            val b = face.boundingBox
                            Rect(
                                (b.left * sx).roundToInt().coerceIn(0, bitmap.width),
                                (b.top * sy).roundToInt().coerceIn(0, bitmap.height),
                                (b.right * sx).roundToInt().coerceIn(0, bitmap.width),
                                (b.bottom * sy).roundToInt().coerceIn(0, bitmap.height)
                            )
                        }
                    } finally {
                        runCatching { detector.close() }
                    }
                }.getOrDefault(emptyList())
            }.orEmpty()
        } finally {
            if (shouldRecycle) proxy.recycle()
        }
    }

    suspend fun detectTextBoxes(bitmap: Bitmap): List<Rect> {
        val proxy = createFastProxy(bitmap, 960)
        val shouldRecycle = proxy !== bitmap
        val sx = bitmap.width.toFloat() / max(1, proxy.width)
        val sy = bitmap.height.toFloat() / max(1, proxy.height)
        return try {
            withTimeoutOrNull(mlKitTimeoutMs) {
                runCatching {
                    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    try {
                        val text = recognizer.process(InputImage.fromBitmap(proxy, 0)).awaitResult()
                        text.textBlocks.flatMap { block ->
                            block.lines.mapNotNull { line ->
                                line.boundingBox?.let { b ->
                                    Rect(
                                        (b.left * sx).roundToInt().coerceIn(0, bitmap.width),
                                        (b.top * sy).roundToInt().coerceIn(0, bitmap.height),
                                        (b.right * sx).roundToInt().coerceIn(0, bitmap.width),
                                        (b.bottom * sy).roundToInt().coerceIn(0, bitmap.height)
                                    )
                                }
                            }
                        }
                    } finally {
                        runCatching { recognizer.close() }
                    }
                }.getOrDefault(emptyList())
            }.orEmpty()
        } finally {
            if (shouldRecycle) proxy.recycle()
        }
    }

    private fun createFastProxy(src: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxEdge) return src
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val w = (src.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (src.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun upscaleFloatMaskBilinear(
        small: FloatArray,
        sw: Int,
        sh: Int,
        dw: Int,
        dh: Int
    ): FloatArray {
        val out = FloatArray(dw * dh)
        val xRatio = (sw - 1).toFloat() / max(1, dw - 1)
        val yRatio = (sh - 1).toFloat() / max(1, dh - 1)
        for (y in 0 until dh) {
            val fy = y * yRatio
            val y0 = fy.toInt().coerceIn(0, sh - 1)
            val y1 = (y0 + 1).coerceAtMost(sh - 1)
            val wy = fy - y0
            val wyInv = 1f - wy
            val row0 = y0 * sw
            val row1 = y1 * sw
            val dstRow = y * dw
            for (x in 0 until dw) {
                val fx = x * xRatio
                val x0 = fx.toInt().coerceIn(0, sw - 1)
                val x1 = (x0 + 1).coerceAtMost(sw - 1)
                val wx = fx - x0
                val top = small[row0 + x0] * (1f - wx) + small[row0 + x1] * wx
                val bot = small[row1 + x0] * (1f - wx) + small[row1 + x1] * wx
                out[dstRow + x] = top * wyInv + bot * wy
            }
        }
        return out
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
        val inv255 = 1f / 255f
        for (i in 0 until plane) {
            val c = pixels[i]
            val r = ((c ushr 16) and 0xFF) * inv255
            val g = ((c ushr 8) and 0xFF) * inv255
            val b = (c and 0xFF) * inv255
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
            if (((pixels[i] ushr 16) and 0xFF) > 64) 1f else 0f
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
                val mRow = matte[y]
                val rowOff = y * w
                for (x in 0 until w) {
                    val alpha = (mRow[x].coerceIn(0f, 1f) * 255f).toInt()
                    val idx = rowOff + x
                    pixels[idx] = (alpha shl 24) or (pixels[idx] and 0x00FFFFFF)
                }
            }
            if (scaledSrc !== sourceForAlpha) scaledSrc.recycle()
        } else {
            val rPlane = nchw[0]
            val gPlane = nchw[minOf(1, channels - 1)]
            val bPlane = nchw[minOf(2, channels - 1)]
            for (y in 0 until h) {
                val rRow = rPlane[y]
                val gRow = gPlane[y]
                val bRow = bPlane[y]
                val rowOff = y * w
                for (x in 0 until w) {
                    val rv = if (minusOneToOne) (rRow[x] + 1f) * 0.5f else rRow[x]
                    val gv = if (minusOneToOne) (gRow[x] + 1f) * 0.5f else gRow[x]
                    val bv = if (minusOneToOne) (bRow[x] + 1f) * 0.5f else bRow[x]
                    val r = (rv.coerceIn(0f, 1f) * 255f).toInt()
                    val g = (gv.coerceIn(0f, 1f) * 255f).toInt()
                    val b = (bv.coerceIn(0f, 1f) * 255f).toInt()
                    pixels[rowOff + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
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
        val inv255 = 1f / 255f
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
                buf.putFloat(r * inv255)
                if (channels >= 2) buf.putFloat(g * inv255)
                if (channels >= 3) buf.putFloat(b * inv255)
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
                val a = (fgScore.coerceIn(0f, 1f) * 255f).toInt()
                pixels[i] = (a shl 24) or (pixels[i] and 0x00FFFFFF)
            }
            if (src !== sourceForSeg) src.recycle()
        } else if (channels > 4) {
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
                    r = (buffer.float.coerceIn(0f, 1f) * 255f).toInt()
                    g = (buffer.float.coerceIn(0f, 1f) * 255f).toInt()
                    b = (buffer.float.coerceIn(0f, 1f) * 255f).toInt()
                    if (channels == 4) buffer.float
                }
                pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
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
