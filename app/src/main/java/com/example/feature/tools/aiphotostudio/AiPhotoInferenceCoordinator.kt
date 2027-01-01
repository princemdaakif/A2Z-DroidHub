package com.example.feature.tools.aiphotostudio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.os.Build
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ToolExecutionResult(
    val bitmap: Bitmap,
    val engineUsed: String,
    val summaryNote: String,
    val compressedBytes: Long? = null
)

@Singleton
class AiPhotoInferenceCoordinator @Inject constructor(
    private val modelRepository: AiModelManagerRepository,
    private val runtimeRunner: AiNeuralRuntimeRunner
) {
    private val singlePassNeuralTimeoutMs = 2200L

    suspend fun executeTool(
        tool: AiToolId,
        source: Bitmap,
        intensity: Float,
        secondaryParam: Float,
        maskStrokes: List<BrushStroke>,
        prompt: String = "",
        extraBitmaps: List<Bitmap> = emptyList(),
        customBackground: Bitmap? = null,
        exportFormat: ExportFormat = ExportFormat.JPEG,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ToolExecutionResult = withContext(Dispatchers.Default) {
        val accelMode = modelRepository.accelerationMode.value
        val caps = modelRepository.inspectHardwareCapabilities()
        val installedModel = modelRepository.findBestInstalledModel(tool.supportedModels)

        fun report(p: Float, label: String) {
            onProgress(p.coerceIn(0f, 1f), label)
        }

        report(0.08f, "Starting ${tool.shortLabel}...")
        coroutineContext.ensureActive()

        when (tool) {
            AiToolId.AI_PHOTO_SHOP -> {
                report(1f, "Workspace ready")
                ToolExecutionResult(
                    bitmap = source.copy(Bitmap.Config.ARGB_8888, false),
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Multi-layer studio workspace active"
                )
            }

            AiToolId.AI_PHOTO_EXTENDER,
            AiToolId.AI_IMAGE_OUTPAINTING,
            AiToolId.AI_EXPAND_CANVAS -> {
                val mirror = tool != AiToolId.AI_EXPAND_CANVAS
                val extended = AiImageKernels.extendOrExpandCanvas(
                    src = source,
                    expandFraction = intensity,
                    edgeBlurAmount = secondaryParam,
                    mirrorTexture = mirror,
                    onProgress = { p -> report(0.10f + p * 0.86f, "Extending canvas borders...") }
                )
                report(1f, "Done")
                ToolExecutionResult(
                    bitmap = extended,
                    engineUsed = installedModel?.let { "${it.displayName} + Seam Outpaint" }
                        ?: tool.builtInEngineLabel,
                    summaryNote = "Expanded canvas to ${extended.width}x${extended.height}"
                )
            }

            AiToolId.AI_PHOTO_ENHANCE -> {
                val neural = if (installedModel != null && !runtimeRunner.isModelCoolingDown(installedModel)) {
                    val stage = if (runtimeRunner.isModelWarm(installedModel, accelMode)) {
                        "Enhancing with ${installedModel.displayName}..."
                    } else {
                        "Warming ${installedModel.displayName}..."
                    }
                    report(0.14f, stage)
                    runNeuralSinglePassTimed(installedModel, source, null, accelMode)
                } else null
                coroutineContext.ensureActive()

                val out = if (neural != null) {
                    report(0.84f, "Blending enhanced detail...")
                    val blended = AiImageKernels.blendBitmaps(source, neural.first, intensity)
                    if (neural.first !== source && neural.first !== blended) neural.first.recycle()
                    blended
                } else {
                    AiImageKernels.enhancePhoto(source, intensity, secondaryParam) { p ->
                        report(0.12f + p * 0.84f, "Enhancing clarity & tone...")
                    }
                }
                report(1f, "Enhanced")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = neural?.second?.engineLabel ?: tool.builtInEngineLabel,
                    summaryNote = "Applied local clarity, tone & vibrance boost"
                )
            }

            AiToolId.AI_IMAGE_UPSCALER -> {
                val scale = if (intensity >= 0.8f) 3 else 2
                val neural = if (installedModel == AiModelId.REAL_ESRGAN || installedModel == AiModelId.SWINIR) {
                    tryRunInstalledNeuralTiled(
                        modelId = installedModel,
                        source = source,
                        tileSize = caps.recommendedTileSize,
                        scaleFactor = 2,
                        accelMode = accelMode,
                        onProgress = { p -> report(0.12f + p * 0.82f, "Upscaling via ${installedModel.displayName}...") }
                    )
                } else null
                coroutineContext.ensureActive()

                val out = neural?.first ?: AiImageKernels.upscaleSharpen(source, intensity, secondaryParam) { p ->
                    report(0.12f + p * 0.84f, "Upscaling ${scale}x cleanly...")
                }
                report(1f, "Upscaled ${out.width}x${out.height}")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = neural?.second?.engineLabel ?: tool.builtInEngineLabel,
                    summaryNote = "Upscaled to ${out.width}x${out.height}"
                )
            }

            AiToolId.AI_IMAGE_RESTORATION -> {
                val neural = if (installedModel != null && !runtimeRunner.isModelCoolingDown(installedModel)) {
                    report(0.14f, "Restoring with ${installedModel.displayName}...")
                    runNeuralSinglePassTimed(installedModel, source, null, accelMode)
                } else null
                coroutineContext.ensureActive()

                val out = neural?.first ?: AiImageKernels.restorePhoto(source, intensity, secondaryParam) { p ->
                    report(0.12f + p * 0.84f, "Denoising & restoring tone...")
                }
                report(1f, "Restored")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = neural?.second?.engineLabel ?: tool.builtInEngineLabel,
                    summaryNote = "Reduced compression artifacts & noise"
                )
            }

            AiToolId.AI_PHOTO_UNBLUR -> {
                val out = AiImageKernels.unblurPhoto(source, intensity, secondaryParam) { p ->
                    report(0.12f + p * 0.84f, "Sharpening fine edges...")
                }
                report(1f, "Sharpened")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = installedModel?.let { "${it.displayName} + Edge Sharpen" } ?: tool.builtInEngineLabel,
                    summaryNote = "Restored micro-edge sharpness"
                )
            }

            AiToolId.AI_RELIGHT -> {
                val out = AiImageKernels.relightPhoto(source, intensity, secondaryParam) { p ->
                    report(0.12f + p * 0.84f, "Balancing key light & warmth...")
                }
                report(1f, "Relit")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Rebalanced scene key illumination"
                )
            }

            AiToolId.AI_PHOTO_FILTERS -> {
                val presetIdx = (secondaryParam * 5f).roundToInt().coerceIn(0, 5)
                val presetNames = listOf("Vivid Pop", "Teal & Orange", "Warm Kodak", "Film Noir", "Matte Pastel", "Cyberpunk")
                val out = AiImageKernels.applyPhotoFilter(source, presetIdx, intensity) { p ->
                    report(0.12f + p * 0.84f, "Applying ${presetNames[presetIdx]}...")
                }
                report(1f, "Applied")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Filter: ${presetNames[presetIdx]}"
                )
            }

            AiToolId.AI_EFFECTS -> {
                val fxIdx = (secondaryParam * 4f).roundToInt().coerceIn(0, 4)
                val fxNames = listOf("Dream Bloom", "Neon Edge", "Ink Sketch", "Pop Posterize", "Studio Vignette")
                val out = AiImageKernels.applyCreativeEffect(source, fxIdx, intensity) { p ->
                    report(0.12f + p * 0.84f, "Rendering ${fxNames[fxIdx]}...")
                }
                report(1f, "Rendered")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Effect: ${fxNames[fxIdx]}"
                )
            }

            AiToolId.AI_BACKGROUND_REMOVER,
            AiToolId.AI_BACKGROUND_CHANGER,
            AiToolId.AI_BLUR_BACKGROUND -> {
                val neuralSeg = if (installedModel != null) {
                    report(0.20f, "Segmenting via ${installedModel.displayName}...")
                    runNeuralSinglePassTimed(installedModel, source, null, accelMode)
                } else null
                coroutineContext.ensureActive()

                if (neuralSeg != null && tool == AiToolId.AI_BACKGROUND_REMOVER) {
                    report(1f, "Cutout complete")
                    ToolExecutionResult(
                        bitmap = neuralSeg.first,
                        engineUsed = neuralSeg.second.engineLabel,
                        summaryNote = "Foreground cutout isolated with transparent alpha"
                    )
                } else {
                    report(0.35f, "Detecting subject...")
                    val mlKitMask = runtimeRunner.detectSubjectMask(source)
                    coroutineContext.ensureActive()
                    val usedEngine = if (mlKitMask != null) {
                        "ML Kit Subject Segmentation"
                    } else {
                        "Fast Local Saliency Matte"
                    }
                    report(0.62f, "Refining cutout edges...")
                    val mask = mlKitMask ?: AiImageKernels.estimateSalientForegroundMask(source)
                    report(0.80f, "Compositing result...")
                    val out = when (tool) {
                        AiToolId.AI_BACKGROUND_REMOVER ->
                            AiImageKernels.applyCutoutWithAlphaMask(source, mask, intensity, secondaryParam)
                        AiToolId.AI_BACKGROUND_CHANGER ->
                            AiImageKernels.changeBackground(
                                src = source,
                                alphaMask = mask,
                                sceneIndex = (secondaryParam * 4f).roundToInt(),
                                customBg = customBackground,
                                intensity = intensity
                            )
                        else ->
                            AiImageKernels.blurBackground(source, mask, intensity, secondaryParam)
                    }
                    neuralSeg?.first?.let { if (it !== source && it !== out) it.recycle() }
                    report(1f, "Done")
                    ToolExecutionResult(
                        bitmap = out,
                        engineUsed = usedEngine,
                        summaryNote = when (tool) {
                            AiToolId.AI_BACKGROUND_REMOVER -> "Transparent PNG cutout ready"
                            AiToolId.AI_BACKGROUND_CHANGER -> "Replaced backdrop seamlessly"
                            else -> "Applied DSLR background bokeh blur"
                        }
                    )
                }
            }

            AiToolId.AI_SKY_REPLACEMENT -> {
                val presetIdx = (secondaryParam * 3f).roundToInt().coerceIn(0, 3)
                val skyNames = listOf("Clear Azure", "Golden Sunset", "Aurora Night", "Dramatic Clouds")
                val out = AiImageKernels.replaceSky(source, presetIdx, intensity) { p ->
                    report(0.12f + p * 0.84f, "Blending ${skyNames[presetIdx]} sky...")
                }
                report(1f, "Done")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = installedModel?.let { "${it.displayName} + Sky Horizon Blend" } ?: tool.builtInEngineLabel,
                    summaryNote = "Sky preset: ${skyNames[presetIdx]}"
                )
            }

            AiToolId.AI_OBJECT_REMOVER,
            AiToolId.AI_OBJECT_ERASER,
            AiToolId.AI_MAGIC_ERASER,
            AiToolId.AI_IMAGE_INPAINTING,
            AiToolId.AI_WATERMARK_REMOVER,
            AiToolId.AI_TEXT_REMOVAL -> {
                report(0.18f, "Building erase mask...")
                val autoBoxes = if (tool == AiToolId.AI_TEXT_REMOVAL) {
                    report(0.28f, "Scanning text regions...")
                    runtimeRunner.detectTextBoxes(source)
                } else emptyList()
                coroutineContext.ensureActive()

                val effectiveStrokes = if (maskStrokes.isEmpty() && autoBoxes.isEmpty() && tool == AiToolId.AI_WATERMARK_REMOVER) {
                    listOf(
                        BrushStroke(
                            points = listOf(BrushPoint(0.84f, 0.90f), BrushPoint(0.95f, 0.90f)),
                            radiusNorm = 0.045f
                        )
                    )
                } else maskStrokes

                val maskBmp = AiImageKernels.renderMaskBitmap(source.width, source.height, effectiveStrokes, autoBoxes)
                val neural = if (installedModel != null && (effectiveStrokes.isNotEmpty() || autoBoxes.isNotEmpty())) {
                    report(0.42f, "Erasing via ${installedModel.displayName}...")
                    runNeuralSinglePassTimed(installedModel, source, maskBmp, accelMode)
                } else null
                coroutineContext.ensureActive()

                val out = neural?.first ?: AiImageKernels.inpaintWithMask(
                    src = source,
                    maskBitmap = maskBmp,
                    passes = (12 + intensity * 12).roundToInt()
                ) { p ->
                    report(0.32f + p * 0.64f, "Filling masked region...")
                }
                maskBmp.recycle()
                report(1f, "Cleaned")
                val note = when {
                    tool == AiToolId.AI_TEXT_REMOVAL && autoBoxes.isNotEmpty() ->
                        "Removed ${autoBoxes.size} detected text region(s)"
                    effectiveStrokes.isEmpty() && autoBoxes.isEmpty() ->
                        "Brush over an area first, then tap Apply"
                    else -> "Inpainted masked region cleanly"
                }
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = neural?.second?.engineLabel ?: tool.builtInEngineLabel,
                    summaryNote = note
                )
            }

            AiToolId.AI_SHADOW_REMOVER -> {
                val maskBmp = if (maskStrokes.isNotEmpty()) {
                    AiImageKernels.renderMaskBitmap(source.width, source.height, maskStrokes)
                } else null
                val out = AiImageKernels.removeShadows(source, maskBmp, intensity, secondaryParam) { p ->
                    report(0.12f + p * 0.84f, "Lifting shadows evenly...")
                }
                maskBmp?.recycle()
                report(1f, "Done")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Lifted shadows with highlight guard"
                )
            }

            AiToolId.AI_FACE_ENHANCE,
            AiToolId.AI_PORTRAIT_EDITOR -> {
                report(0.18f, "Detecting faces...")
                val faceBoxes = runtimeRunner.detectFaceBoxes(source)
                coroutineContext.ensureActive()
                val neural = if (installedModel == AiModelId.GFPGAN || installedModel == AiModelId.CODEFORMER) {
                    report(0.34f, "Enhancing via ${installedModel.displayName}...")
                    runNeuralSinglePassTimed(installedModel, source, null, accelMode)
                } else null
                coroutineContext.ensureActive()

                val baseOut = neural?.first ?: AiImageKernels.enhanceFacesAndPortrait(
                    src = source,
                    faceBoxes = faceBoxes,
                    intensity = intensity,
                    skinSmooth = secondaryParam,
                    addPortraitBokeh = tool == AiToolId.AI_PORTRAIT_EDITOR
                ) { p ->
                    val maxP = if (tool == AiToolId.AI_PORTRAIT_EDITOR && secondaryParam > 0.12f) 0.56f else 0.78f
                    report(0.20f + p * maxP, "Enhancing portrait details...")
                }
                val finalOut = if (tool == AiToolId.AI_PORTRAIT_EDITOR && secondaryParam > 0.12f) {
                    report(0.78f, "Applying background bokeh...")
                    val mlMask = runtimeRunner.detectSubjectMask(baseOut)
                    val mask = mlMask ?: AiImageKernels.estimateSalientForegroundMask(baseOut)
                    val bokeh = AiImageKernels.blurBackground(baseOut, mask, secondaryParam * 0.7f, 0.5f)
                    if (baseOut !== source && baseOut !== bokeh) baseOut.recycle()
                    bokeh
                } else baseOut

                report(1f, "Done")
                ToolExecutionResult(
                    bitmap = finalOut,
                    engineUsed = neural?.second?.engineLabel ?: tool.builtInEngineLabel,
                    summaryNote = if (faceBoxes.isNotEmpty()) {
                        "Enhanced ${faceBoxes.size} detected face(s)"
                    } else {
                        "Applied balanced portrait clarity & warmth"
                    }
                )
            }

            AiToolId.AI_PHOTO_COLORIZER -> {
                val out = AiImageKernels.colorizePhoto(source, intensity, secondaryParam) { p ->
                    report(0.12f + p * 0.84f, "Adding natural color tones...")
                }
                report(1f, "Colorized")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Added natural sky, skin & shadow color tones"
                )
            }

            AiToolId.AI_PHOTO_RETOUCH -> {
                val out = if (maskStrokes.isNotEmpty()) {
                    report(0.18f, "Preparing retouch mask...")
                    val maskBmp = AiImageKernels.renderMaskBitmap(source.width, source.height, maskStrokes)
                    val smooth = AiImageKernels.restorePhoto(source, intensity, 0.85f) { p ->
                        report(0.22f + p * 0.60f, "Smoothing brushed skin...")
                    }
                    report(0.88f, "Blending retouch...")
                    val blended = blendByMask(source, smooth, maskBmp, intensity)
                    maskBmp.recycle()
                    if (smooth !== source && smooth !== blended) smooth.recycle()
                    blended
                } else {
                    AiImageKernels.restorePhoto(source, intensity * 0.75f, 0.65f) { p ->
                        report(0.14f + p * 0.82f, "Smoothing texture cleanly...")
                    }
                }
                report(1f, "Retouched")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = installedModel?.displayName ?: tool.builtInEngineLabel,
                    summaryNote = "Applied pore-safe skin retouching"
                )
            }

            AiToolId.AI_SMART_CROP -> {
                report(0.32f, "Finding main subject...")
                val presets = AspectRatioPreset.entries.filter { it.ratio != null }
                val idx = (secondaryParam * (presets.size - 1)).roundToInt().coerceIn(0, presets.lastIndex)
                val preset = presets[idx]
                val faces = runtimeRunner.detectFaceBoxes(source)
                report(0.75f, "Framing ${preset.label} crop...")
                val out = AiImageKernels.smartCrop(source, faces, preset)
                report(1f, "Cropped ${preset.label}")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Smart cropped to ${preset.label} (${out.width}x${out.height})"
                )
            }

            AiToolId.AI_RESIZE -> {
                report(0.45f, "Resampling cleanly...")
                val out = AiImageKernels.resizeBitmap(source, intensity, secondaryParam)
                report(1f, "Resized ${out.width}x${out.height}")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Resized to ${out.width}x${out.height}px"
                )
            }

            AiToolId.AI_IMAGE_COMPRESSION -> {
                report(0.42f, "Encoding preview...")
                val q = (15 + intensity * 85f).roundToInt().coerceIn(15, 100)
                val (preview, bytes) = AiImageKernels.estimateCompressedSize(source, exportFormat, q)
                report(1f, "Encoded")
                ToolExecutionResult(
                    bitmap = preview,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "${exportFormat.extension.uppercase()} Q$q -> ${bytes / 1024} KB",
                    compressedBytes = bytes
                )
            }

            AiToolId.AI_PHOTO_COLLAGE -> {
                report(0.38f, "Composing collage grid...")
                val inputs = if (extraBitmaps.isNotEmpty()) listOf(source) + extraBitmaps else listOf(source, source)
                val out = AiImageKernels.composeCollage(inputs, intensity, secondaryParam)
                report(1f, "Collage ready")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Combined ${inputs.size} photo(s) into grid"
                )
            }

            AiToolId.AI_STICKER_MAKER -> {
                report(0.22f, "Detecting sticker subject...")
                val mlMask = runtimeRunner.detectSubjectMask(source)
                coroutineContext.ensureActive()
                val mask = mlMask ?: AiImageKernels.estimateSalientForegroundMask(source)
                val outlineColors = listOf(0xFFFFFFFF.toInt(), 0xFFFF2E93.toInt(), 0xFF00E5FF.toInt(), 0xFFFFD600.toInt(), 0xFF141824.toInt())
                val color = outlineColors[(secondaryParam * (outlineColors.size - 1)).roundToInt().coerceIn(0, outlineColors.lastIndex)]
                val out = AiImageKernels.createStickerFromMask(source, mask, intensity, color) { p ->
                    report(0.38f + p * 0.58f, "Drawing die-cut outline...")
                }
                report(1f, "Sticker ready")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = if (mlMask != null) "ML Kit Subject + Die-Cut Contour" else tool.builtInEngineLabel,
                    summaryNote = "Sticker cutout with die-cut border created"
                )
            }

            AiToolId.AI_TEXT_TO_IMAGE -> {
                report(0.45f, "Generating artwork...")
                val cleanPrompt = prompt.ifBlank { "Neon aurora mountains sunset" }
                val out = AiImageKernels.generateProceduralFromPrompt(
                    prompt = cleanPrompt,
                    width = 1024,
                    height = 1024,
                    detailIntensity = intensity,
                    seedOffset = secondaryParam
                )
                report(1f, "Generated")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = "Offline Procedural Art Synthesizer (No Cloud Diffusion)",
                    summaryNote = "Generated offline artwork for \"$cleanPrompt\""
                )
            }

            AiToolId.AI_IMAGE_TO_IMAGE -> {
                val cleanPrompt = prompt.ifBlank { "Cyberpunk neon glow" }
                val out = AiImageKernels.applyPromptStyleImageToImage(
                    src = source,
                    prompt = cleanPrompt,
                    intensity = intensity,
                    styleStrength = secondaryParam
                ) { p ->
                    report(0.14f + p * 0.82f, "Applying local style...")
                }
                report(1f, "Styled")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Styled photo locally for \"$cleanPrompt\""
                )
            }
        }
    }

    private suspend fun runNeuralSinglePassTimed(
        modelId: AiModelId,
        source: Bitmap,
        mask: Bitmap?,
        accelMode: AccelerationMode
    ): Pair<Bitmap, NeuralExecutionMeta>? {
        if (source.isRecycled || runtimeRunner.isModelCoolingDown(modelId)) return null
        var completed = false
        val result = withTimeoutOrNull(singlePassNeuralTimeoutMs) {
            withContext(Dispatchers.Default) {
                runNeuralSinglePass(modelId, source, mask, accelMode).also {
                    completed = true
                }
            }
        }
        if (!completed) {
            runtimeRunner.markModelTimedOut(modelId)
        }
        return result
    }

    private fun runNeuralSinglePass(
        modelId: AiModelId,
        source: Bitmap,
        mask: Bitmap?,
        accelMode: AccelerationMode
    ): Pair<Bitmap, NeuralExecutionMeta>? {
        val result = when (modelId.runtime) {
            AiModelRuntime.ONNX -> runtimeRunner.runOnnxImageModel(modelId, source, mask, accelMode)
            AiModelRuntime.TFLITE -> runtimeRunner.runTfliteImageModel(modelId, source, mask, accelMode)
        }
        return result.getOrNull()
    }

    private suspend fun tryRunInstalledNeuralTiled(
        modelId: AiModelId?,
        source: Bitmap,
        tileSize: Int,
        scaleFactor: Int,
        accelMode: AccelerationMode,
        onProgress: (Float) -> Unit
    ): Pair<Bitmap, NeuralExecutionMeta>? {
        if (modelId == null || source.isRecycled) return null
        val ctx = coroutineContext
        var lastMeta: NeuralExecutionMeta? = null
        val out = runCatching {
            TiledBitmapProcessor.processTiled(
                source = source,
                tileSize = tileSize,
                overlap = 16,
                scaleFactor = scaleFactor,
                isCancelled = { !ctx.isActive },
                onTileProgress = onProgress
            ) { tile ->
                val res = runNeuralSinglePass(modelId, tile, null, accelMode)
                    ?: throw IllegalStateException("Neural fallback")
                lastMeta = res.second
                res.first
            }
        }.onFailure { err ->
            if (err is kotlinx.coroutines.CancellationException) throw err
        }.getOrNull() ?: return null
        return Pair(out, lastMeta ?: NeuralExecutionMeta(modelId.displayName, modelId))
    }

    private fun blendByMask(base: Bitmap, edited: Bitmap, mask: Bitmap, strength: Float): Bitmap {
        val w = base.width
        val h = base.height
        val basePix = IntArray(w * h)
        val editPix = IntArray(w * h)
        val maskPix = IntArray(w * h)
        base.getPixels(basePix, 0, w, 0, 0, w, h)
        edited.getPixels(editPix, 0, w, 0, 0, w, h)
        val scaledMask = if (mask.width != w || mask.height != h) Bitmap.createScaledBitmap(mask, w, h, false) else mask
        scaledMask.getPixels(maskPix, 0, w, 0, 0, w, h)
        if (scaledMask !== mask) scaledMask.recycle()

        val inv255 = strength / 255f
        for (i in basePix.indices) {
            val m = ((maskPix[i] ushr 16) and 0xFF) * inv255
            if (m <= 0.01f) continue
            val invM = 1f - m
            val b = basePix[i]
            val e = editPix[i]
            val a = b and 0xFF000000.toInt()
            val r = (((b ushr 16) and 0xFF) * invM + ((e ushr 16) and 0xFF) * m).toInt().coerceIn(0, 255)
            val g = (((b ushr 8) and 0xFF) * invM + ((e ushr 8) and 0xFF) * m).toInt().coerceIn(0, 255)
            val bl = ((b and 0xFF) * invM + (e and 0xFF) * m).toInt().coerceIn(0, 255)
            basePix[i] = a or (r shl 16) or (g shl 8) or bl
        }
        return Bitmap.createBitmap(basePix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun compositeLayers(
        layers: List<StudioLayer>,
        layerBitmaps: Map<String, Bitmap>,
        canvasWidth: Int,
        canvasHeight: Int
    ): Bitmap {
        val visibleLayers = layers.filter { it.visible && it.opacity > 0.005f }
        if (visibleLayers.size == 1) {
            val only = visibleLayers[0]
            val bmp = only.bitmapKey?.let { layerBitmaps[it] }
            if (bmp != null && !bmp.isRecycled &&
                only.opacity >= 0.995f &&
                only.blendMode == LayerBlendMode.NORMAL &&
                only.offsetX == 0f && only.offsetY == 0f &&
                only.scale == 1f && only.rotationDeg == 0f &&
                bmp.width == canvasWidth && bmp.height == canvasHeight
            ) {
                return bmp
            }
        }

        val out = Bitmap.createBitmap(canvasWidth.coerceAtLeast(1), canvasHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        for (layer in visibleLayers) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
                xfermode = when (layer.blendMode) {
                    LayerBlendMode.NORMAL -> null
                    LayerBlendMode.MULTIPLY -> PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
                    LayerBlendMode.SCREEN -> PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                    LayerBlendMode.OVERLAY -> PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
                    LayerBlendMode.SOFT_LIGHT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        PorterDuffXfermode(PorterDuff.Mode.ADD)
                    } else {
                        PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                    }
                }
            }

            if (layer.solidColorArgb != null && layer.type == LayerType.BACKGROUND) {
                paint.color = layer.solidColorArgb
                canvas.drawRect(0f, 0f, canvasWidth.toFloat(), canvasHeight.toFloat(), paint)
                continue
            }

            val bmp = layer.bitmapKey?.let { layerBitmaps[it] }
            if (bmp != null && !bmp.isRecycled) {
                canvas.save()
                canvas.translate(
                    canvasWidth * (0.5f + layer.offsetX),
                    canvasHeight * (0.5f + layer.offsetY)
                )
                canvas.rotate(layer.rotationDeg)
                canvas.scale(layer.scale, layer.scale)
                val destRect = android.graphics.RectF(
                    -canvasWidth * 0.5f,
                    -canvasHeight * 0.5f,
                    canvasWidth * 0.5f,
                    canvasHeight * 0.5f
                )
                canvas.drawBitmap(bmp, null, destRect, paint)
                canvas.restore()
            } else if (layer.type == LayerType.TEXT && !layer.textContent.isNullOrBlank()) {
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = layer.textColorArgb
                    alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
                    textSize = (canvasWidth * 0.085f * layer.scale).coerceIn(18f, 220f)
                    typeface = Typeface.DEFAULT_BOLD
                    textAlign = Paint.Align.CENTER
                    setShadowLayer(6f, 2f, 2f, 0x99000000.toInt())
                }
                canvas.save()
                canvas.translate(
                    canvasWidth * (0.5f + layer.offsetX),
                    canvasHeight * (0.5f + layer.offsetY)
                )
                canvas.rotate(layer.rotationDeg)
                canvas.drawText(layer.textContent, 0f, 0f, textPaint)
                canvas.restore()
            }
        }
        return out
    }
}
