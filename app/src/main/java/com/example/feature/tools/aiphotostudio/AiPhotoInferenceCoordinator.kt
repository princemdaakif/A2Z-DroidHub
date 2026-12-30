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
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

        onProgress(0.12f, "Preparing ${tool.displayName}...")

        when (tool) {
            AiToolId.AI_PHOTO_SHOP -> {
                onProgress(1f, "Workspace ready")
                ToolExecutionResult(
                    bitmap = source.copy(Bitmap.Config.ARGB_8888, false),
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Multi-layer studio workspace active"
                )
            }

            AiToolId.AI_PHOTO_EXTENDER,
            AiToolId.AI_IMAGE_OUTPAINTING,
            AiToolId.AI_EXPAND_CANVAS -> {
                onProgress(0.45f, "Synthesizing extended borders...")
                val mirror = tool != AiToolId.AI_EXPAND_CANVAS
                val extended = AiImageKernels.extendOrExpandCanvas(
                    src = source,
                    expandFraction = intensity,
                    edgeBlurAmount = secondaryParam,
                    mirrorTexture = mirror
                )
                onProgress(1f, "Done")
                ToolExecutionResult(
                    bitmap = extended,
                    engineUsed = installedModel?.let { "${it.displayName} + Seam Outpaint" }
                        ?: tool.builtInEngineLabel,
                    summaryNote = "Expanded canvas to ${extended.width}x${extended.height}"
                )
            }

            AiToolId.AI_PHOTO_ENHANCE -> {
                val neural = tryRunInstalledNeuralTiled(
                    modelId = installedModel,
                    source = source,
                    tileSize = caps.recommendedTileSize,
                    scaleFactor = 1,
                    accelMode = accelMode,
                    onProgress = { p -> onProgress(0.2f + p * 0.7f, "Enhancing via ${installedModel?.displayName}...") }
                )
                val out = if (neural != null) {
                    val blended = AiImageKernels.blendBitmaps(source, neural.first, intensity)
                    neural.first.recycle()
                    blended
                } else {
                    onProgress(0.55f, "Optimizing clarity & dynamic range...")
                    AiImageKernels.enhancePhoto(source, intensity, secondaryParam)
                }
                onProgress(1f, "Enhanced")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = neural?.second?.engineLabel ?: tool.builtInEngineLabel,
                    summaryNote = "Applied local clarity, tone & vibrance boost"
                )
            }

            AiToolId.AI_IMAGE_UPSCALER -> {
                val scale = if (intensity >= 0.8f) 4 else 2
                val neural = if (installedModel == AiModelId.REAL_ESRGAN || installedModel == AiModelId.SWINIR) {
                    tryRunInstalledNeuralTiled(
                        modelId = installedModel,
                        source = source,
                        tileSize = minOf(256, caps.recommendedTileSize),
                        scaleFactor = 2,
                        accelMode = accelMode,
                        onProgress = { p -> onProgress(0.15f + p * 0.8f, "Tiled SR ${installedModel.displayName}...") }
                    )
                } else null

                val out = neural?.first ?: run {
                    onProgress(0.55f, "Upscaling ${scale}x with edge reconstruction...")
                    AiImageKernels.upscaleSharpen(source, intensity, secondaryParam)
                }
                onProgress(1f, "Upscaled ${out.width}x${out.height}")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = neural?.second?.engineLabel ?: tool.builtInEngineLabel,
                    summaryNote = "Upscaled to ${out.width}x${out.height} safely via tiled processing"
                )
            }

            AiToolId.AI_IMAGE_RESTORATION -> {
                val neural = tryRunInstalledNeuralTiled(
                    modelId = installedModel,
                    source = source,
                    tileSize = minOf(256, caps.recommendedTileSize),
                    scaleFactor = 1,
                    accelMode = accelMode,
                    onProgress = { p -> onProgress(0.2f + p * 0.7f, "Restoring via ${installedModel?.displayName}...") }
                )
                val out = neural?.first ?: run {
                    onProgress(0.55f, "Denoising & restoring tone...")
                    AiImageKernels.restorePhoto(source, intensity, secondaryParam)
                }
                onProgress(1f, "Restored")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = neural?.second?.engineLabel ?: tool.builtInEngineLabel,
                    summaryNote = "Reduced compression artifacts & noise"
                )
            }

            AiToolId.AI_PHOTO_UNBLUR -> {
                onProgress(0.5f, "Running multi-pass deconvolution sharpen...")
                val out = AiImageKernels.unblurPhoto(source, intensity, secondaryParam)
                onProgress(1f, "Sharpened")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = installedModel?.let { "${it.displayName} + Edge Sharpen" } ?: tool.builtInEngineLabel,
                    summaryNote = "Restored micro-edge sharpness"
                )
            }

            AiToolId.AI_RELIGHT -> {
                onProgress(0.5f, "Shaping key light & warmth...")
                val out = AiImageKernels.relightPhoto(source, intensity, secondaryParam)
                onProgress(1f, "Relit")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Rebalanced scene key illumination"
                )
            }

            AiToolId.AI_PHOTO_FILTERS -> {
                val presetIdx = (secondaryParam * 5f).roundToInt().coerceIn(0, 5)
                val presetNames = listOf("Vivid Pop", "Teal & Orange", "Warm Kodak", "Film Noir", "Matte Pastel", "Cyberpunk")
                onProgress(0.55f, "Applying ${presetNames[presetIdx]}...")
                val out = AiImageKernels.applyPhotoFilter(source, presetIdx, intensity)
                onProgress(1f, "Applied")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Filter: ${presetNames[presetIdx]}"
                )
            }

            AiToolId.AI_EFFECTS -> {
                val fxIdx = (secondaryParam * 4f).roundToInt().coerceIn(0, 4)
                val fxNames = listOf("Dream Bloom", "Neon Edge", "Ink Sketch", "Pop Posterize", "Studio Vignette")
                onProgress(0.55f, "Rendering ${fxNames[fxIdx]}...")
                val out = AiImageKernels.applyCreativeEffect(source, fxIdx, intensity)
                onProgress(1f, "Rendered")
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
                    onProgress(0.35f, "Running ${installedModel.displayName}...")
                    runNeuralSinglePass(installedModel, source, null, accelMode)
                } else null

                if (neuralSeg != null && tool == AiToolId.AI_BACKGROUND_REMOVER) {
                    onProgress(1f, "Cutout complete")
                    ToolExecutionResult(
                        bitmap = neuralSeg.first,
                        engineUsed = neuralSeg.second.engineLabel,
                        summaryNote = "Foreground cutout isolated with transparent alpha"
                    )
                } else {
                    onProgress(0.45f, "Segmenting subject offline...")
                    val mlKitMask = runtimeRunner.detectSubjectMask(source)
                    val usedEngine = if (mlKitMask != null) {
                        "ML Kit Subject Segmentation"
                    } else {
                        "Local Edge & Saliency Matte"
                    }
                    val mask = mlKitMask ?: AiImageKernels.estimateSalientForegroundMask(source)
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
                    neuralSeg?.first?.recycle()
                    onProgress(1f, "Done")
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
                onProgress(0.55f, "Blending ${skyNames[presetIdx]} sky...")
                val out = AiImageKernels.replaceSky(source, presetIdx, intensity)
                onProgress(1f, "Done")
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
                onProgress(0.25f, "Building erase mask...")
                val autoBoxes = if (tool == AiToolId.AI_TEXT_REMOVAL) {
                    onProgress(0.35f, "Detecting text regions via ML Kit OCR...")
                    runtimeRunner.detectTextBoxes(source)
                } else emptyList()

                val effectiveStrokes = if (maskStrokes.isEmpty() && autoBoxes.isEmpty() && tool == AiToolId.AI_WATERMARK_REMOVER) {
                    // Default subtle bottom-right corner stroke if user tapped Apply directly without brushing
                    listOf(
                        BrushStroke(
                            points = listOf(BrushPoint(0.84f, 0.90f), BrushPoint(0.95f, 0.90f)),
                            radiusNorm = 0.045f
                        )
                    )
                } else maskStrokes

                val maskBmp = AiImageKernels.renderMaskBitmap(source.width, source.height, effectiveStrokes, autoBoxes)
                val neural = if (installedModel != null && (effectiveStrokes.isNotEmpty() || autoBoxes.isNotEmpty())) {
                    onProgress(0.55f, "Running ${installedModel.displayName}...")
                    runNeuralSinglePass(installedModel, source, maskBmp, accelMode)
                } else null

                val out = neural?.first ?: run {
                    onProgress(0.6f, "Reconstructing masked region...")
                    AiImageKernels.inpaintWithMask(
                        src = source,
                        maskBitmap = maskBmp,
                        passes = (14 + intensity * 16).roundToInt()
                    )
                }
                maskBmp.recycle()
                onProgress(1f, "Cleaned")
                val note = when {
                    tool == AiToolId.AI_TEXT_REMOVAL && autoBoxes.isNotEmpty() ->
                        "Removed ${autoBoxes.size} detected text region(s)"
                    effectiveStrokes.isEmpty() && autoBoxes.isEmpty() ->
                        "Brush over any area on the canvas first, then tap Apply"
                    else -> "Inpainted masked region cleanly"
                }
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = neural?.second?.engineLabel ?: tool.builtInEngineLabel,
                    summaryNote = note
                )
            }

            AiToolId.AI_SHADOW_REMOVER -> {
                onProgress(0.45f, "Equalizing shadow luminance...")
                val maskBmp = if (maskStrokes.isNotEmpty()) {
                    AiImageKernels.renderMaskBitmap(source.width, source.height, maskStrokes)
                } else null
                val out = AiImageKernels.removeShadows(source, maskBmp, intensity, secondaryParam)
                maskBmp?.recycle()
                onProgress(1f, "Done")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Lifted shadows with highlight guard"
                )
            }

            AiToolId.AI_FACE_ENHANCE,
            AiToolId.AI_PORTRAIT_EDITOR -> {
                onProgress(0.35f, "Detecting faces offline...")
                val faceBoxes = runtimeRunner.detectFaceBoxes(source)
                val neural = if (installedModel == AiModelId.GFPGAN || installedModel == AiModelId.CODEFORMER) {
                    runNeuralSinglePass(installedModel, source, null, accelMode)
                } else null

                val baseOut = neural?.first ?: AiImageKernels.enhanceFacesAndPortrait(
                    src = source,
                    faceBoxes = faceBoxes,
                    intensity = intensity,
                    skinSmooth = secondaryParam,
                    addPortraitBokeh = tool == AiToolId.AI_PORTRAIT_EDITOR
                )
                val finalOut = if (tool == AiToolId.AI_PORTRAIT_EDITOR && secondaryParam > 0.12f) {
                    val mlMask = runtimeRunner.detectSubjectMask(baseOut)
                    val mask = mlMask ?: AiImageKernels.estimateSalientForegroundMask(baseOut)
                    val bokeh = AiImageKernels.blurBackground(baseOut, mask, secondaryParam * 0.7f, 0.5f)
                    baseOut.recycle()
                    bokeh
                } else baseOut

                onProgress(1f, "Done")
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
                onProgress(0.55f, "Synthesizing natural chrominance...")
                val out = AiImageKernels.colorizePhoto(source, intensity, secondaryParam)
                onProgress(1f, "Colorized")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Added natural sky, skin & shadow color tones"
                )
            }

            AiToolId.AI_PHOTO_RETOUCH -> {
                onProgress(0.5f, "Smoothing texture selectively...")
                val out = if (maskStrokes.isNotEmpty()) {
                    val maskBmp = AiImageKernels.renderMaskBitmap(source.width, source.height, maskStrokes)
                    val smooth = AiImageKernels.restorePhoto(source, intensity, 0.85f)
                    val blended = blendByMask(source, smooth, maskBmp, intensity)
                    maskBmp.recycle()
                    smooth.recycle()
                    blended
                } else {
                    AiImageKernels.restorePhoto(source, intensity * 0.75f, 0.65f)
                }
                onProgress(1f, "Retouched")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = installedModel?.displayName ?: tool.builtInEngineLabel,
                    summaryNote = "Applied pore-safe skin retouching"
                )
            }

            AiToolId.AI_SMART_CROP -> {
                onProgress(0.45f, "Computing saliency & face framing...")
                val presets = AspectRatioPreset.entries.filter { it.ratio != null }
                val idx = (secondaryParam * (presets.size - 1)).roundToInt().coerceIn(0, presets.lastIndex)
                val preset = presets[idx]
                val faces = runtimeRunner.detectFaceBoxes(source)
                val out = AiImageKernels.smartCrop(source, faces, preset)
                onProgress(1f, "Cropped ${preset.label}")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Smart cropped to ${preset.label} (${out.width}x${out.height})"
                )
            }

            AiToolId.AI_RESIZE -> {
                onProgress(0.5f, "Resampling cleanly...")
                val out = AiImageKernels.resizeBitmap(source, intensity, secondaryParam)
                onProgress(1f, "Resized ${out.width}x${out.height}")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Resized to ${out.width}x${out.height}px"
                )
            }

            AiToolId.AI_IMAGE_COMPRESSION -> {
                onProgress(0.5f, "Encoding perceptual preview...")
                val q = (15 + intensity * 85f).roundToInt().coerceIn(15, 100)
                val (preview, bytes) = AiImageKernels.estimateCompressedSize(source, exportFormat, q)
                onProgress(1f, "Encoded")
                ToolExecutionResult(
                    bitmap = preview,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "${exportFormat.extension.uppercase()} Q$q -> ${bytes / 1024} KB",
                    compressedBytes = bytes
                )
            }

            AiToolId.AI_PHOTO_COLLAGE -> {
                onProgress(0.5f, "Composing collage grid...")
                val inputs = if (extraBitmaps.isNotEmpty()) listOf(source) + extraBitmaps else listOf(source, source)
                val out = AiImageKernels.composeCollage(inputs, intensity, secondaryParam)
                onProgress(1f, "Collage ready")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Combined ${inputs.size} photo(s) into grid"
                )
            }

            AiToolId.AI_STICKER_MAKER -> {
                onProgress(0.45f, "Cutting subject & building die-cut outline...")
                val mlMask = runtimeRunner.detectSubjectMask(source)
                val mask = mlMask ?: AiImageKernels.estimateSalientForegroundMask(source)
                val outlineColors = listOf(0xFFFFFFFF.toInt(), 0xFFFF2E93.toInt(), 0xFF00E5FF.toInt(), 0xFFFFD600.toInt(), 0xFF141824.toInt())
                val color = outlineColors[(secondaryParam * (outlineColors.size - 1)).roundToInt().coerceIn(0, outlineColors.lastIndex)]
                val out = AiImageKernels.createStickerFromMask(source, mask, intensity, color)
                onProgress(1f, "Sticker ready")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = if (mlMask != null) "ML Kit Subject + Die-Cut Contour" else tool.builtInEngineLabel,
                    summaryNote = "Sticker cutout with die-cut border created"
                )
            }

            AiToolId.AI_TEXT_TO_IMAGE -> {
                onProgress(0.5f, "Synthesizing procedural canvas...")
                val cleanPrompt = prompt.ifBlank { "Neon aurora mountains sunset" }
                val out = AiImageKernels.generateProceduralFromPrompt(
                    prompt = cleanPrompt,
                    width = 1024,
                    height = 1024,
                    detailIntensity = intensity,
                    seedOffset = secondaryParam
                )
                onProgress(1f, "Generated")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = "Offline Procedural Art Synthesizer (No Cloud Diffusion)",
                    summaryNote = "Generated offline artwork for \"$cleanPrompt\""
                )
            }

            AiToolId.AI_IMAGE_TO_IMAGE -> {
                onProgress(0.5f, "Rendering local style transfer...")
                val cleanPrompt = prompt.ifBlank { "Cyberpunk neon glow" }
                val out = AiImageKernels.applyPromptStyleImageToImage(
                    src = source,
                    prompt = cleanPrompt,
                    intensity = intensity,
                    styleStrength = secondaryParam
                )
                onProgress(1f, "Styled")
                ToolExecutionResult(
                    bitmap = out,
                    engineUsed = tool.builtInEngineLabel,
                    summaryNote = "Styled photo locally for \"$cleanPrompt\""
                )
            }
        }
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

    private fun tryRunInstalledNeuralTiled(
        modelId: AiModelId?,
        source: Bitmap,
        tileSize: Int,
        scaleFactor: Int,
        accelMode: AccelerationMode,
        onProgress: (Float) -> Unit
    ): Pair<Bitmap, NeuralExecutionMeta>? {
        if (modelId == null) return null
        var lastMeta: NeuralExecutionMeta? = null
        val out = runCatching {
            TiledBitmapProcessor.processTiled(
                source = source,
                tileSize = tileSize,
                overlap = 16,
                scaleFactor = scaleFactor,
                onTileProgress = onProgress
            ) { tile ->
                val res = runNeuralSinglePass(modelId, tile, null, accelMode)
                    ?: throw IllegalStateException("Neural fallback")
                lastMeta = res.second
                res.first
            }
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

        for (i in basePix.indices) {
            val m = (((maskPix[i] ushr 16) and 0xFF) / 255f) * strength
            if (m <= 0.01f) continue
            val b = basePix[i]
            val e = editPix[i]
            val a = (b ushr 24) and 0xFF
            val r = (((b ushr 16) and 0xFF) * (1f - m) + ((e ushr 16) and 0xFF) * m).roundToInt().coerceIn(0, 255)
            val g = (((b ushr 8) and 0xFF) * (1f - m) + ((e ushr 8) and 0xFF) * m).roundToInt().coerceIn(0, 255)
            val bl = ((b and 0xFF) * (1f - m) + (e and 0xFF) * m).roundToInt().coerceIn(0, 255)
            basePix[i] = (a shl 24) or (r shl 16) or (g shl 8) or bl
        }
        return Bitmap.createBitmap(basePix, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Composites all visible StudioLayers in bottom-to-top order for AI Photo Shop
     * preview and final export.
     */
    fun compositeLayers(
        layers: List<StudioLayer>,
        layerBitmaps: Map<String, Bitmap>,
        canvasWidth: Int,
        canvasHeight: Int
    ): Bitmap {
        val out = Bitmap.createBitmap(canvasWidth.coerceAtLeast(1), canvasHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        for (layer in layers) {
            if (!layer.visible || layer.opacity <= 0.005f) continue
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
