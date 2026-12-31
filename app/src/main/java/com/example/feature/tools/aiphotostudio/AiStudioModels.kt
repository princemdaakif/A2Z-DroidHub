package com.example.feature.tools.aiphotostudio

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BlurCircular
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Deblur
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.FormatColorReset
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoFilter
import androidx.compose.material.icons.rounded.PhotoSizeSelectLarge
import androidx.compose.material.icons.rounded.Portrait
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.Spellcheck
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import java.util.UUID

enum class AiStudioSection(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accentStart: Color,
    val accentEnd: Color
) {
    AI_PHOTO_SHOP(
        id = "ai_photo_shop",
        title = "AI Photo Shop",
        subtitle = "Layered multi-tool canvas, masks, text & stickers",
        icon = Icons.Rounded.Layers,
        accentStart = Color(0xFFFF2E93),
        accentEnd = Color(0xFF7B2FF7)
    ),
    AI_PHOTO_EXTENDER(
        id = "ai_photo_extender",
        title = "AI Photo Extender",
        subtitle = "Outpaint, extend borders & expand canvas ratios",
        icon = Icons.Rounded.OpenInFull,
        accentStart = Color(0xFF00C6FF),
        accentEnd = Color(0xFF0072FF)
    ),
    AI_PHOTO_ENHANCE(
        id = "ai_photo_enhance",
        title = "AI Photo Enhance",
        subtitle = "Upscale, restore, unblur, relight, filters & FX",
        icon = Icons.Rounded.AutoAwesome,
        accentStart = Color(0xFF8E2DE2),
        accentEnd = Color(0xFF4A00E0)
    ),
    BACKGROUND_TOOLS(
        id = "background_tools",
        title = "Background Tools",
        subtitle = "Cutout, swap scenes, bokeh blur & sky replace",
        icon = Icons.Rounded.ContentCut,
        accentStart = Color(0xFF00B09B),
        accentEnd = Color(0xFF96C93D)
    ),
    OBJECT_TOOLS(
        id = "object_tools",
        title = "Object Tools",
        subtitle = "Erase objects, shadows, watermarks & text",
        icon = Icons.Rounded.AutoFixHigh,
        accentStart = Color(0xFFFF512F),
        accentEnd = Color(0xFFDD2476)
    ),
    PORTRAIT_TOOLS(
        id = "portrait_tools",
        title = "Portrait Tools",
        subtitle = "Face enhance, skin retouch, colorize & studio light",
        icon = Icons.Rounded.FaceRetouchingNatural,
        accentStart = Color(0xFFF953C6),
        accentEnd = Color(0xFFB91D73)
    ),
    IMAGE_EDITING(
        id = "image_editing",
        title = "Image Editing",
        subtitle = "Smart crop, exact resize, compression & rotate",
        icon = Icons.Rounded.Crop,
        accentStart = Color(0xFF11998E),
        accentEnd = Color(0xFF38EF7D)
    ),
    CREATIVE_TOOLS(
        id = "creative_tools",
        title = "Creative Tools",
        subtitle = "Collage grids, die-cut stickers, Text2Img & Img2Img",
        icon = Icons.Rounded.DashboardCustomize,
        accentStart = Color(0xFFFF9966),
        accentEnd = Color(0xFFFF5E62)
    ),
    AI_MODEL_MANAGER(
        id = "ai_model_manager",
        title = "AI Model Manager",
        subtitle = "Offline ONNX & TFLite models, GPU/CPU & RAM guard",
        icon = Icons.Rounded.Downloading,
        accentStart = Color(0xFF4FACFE),
        accentEnd = Color(0xFF00F2FE)
    )
}

enum class AiModelId(
    val displayName: String,
    val familyLabel: String,
    val runtime: AiModelRuntime,
    val fileName: String,
    val estimatedSizeMb: Float,
    val version: String,
    val minFreeRamMb: Int,
    val primaryTask: String,
    val downloadUrl: String,
    val mirrorUrl: String? = null,
    val supportsGpuDelegate: Boolean = true,
    val inputSize: Int = 512
) {
    U2NET(
        displayName = "U²-Net (u2netp)",
        familyLabel = "Salient Cutout",
        runtime = AiModelRuntime.ONNX,
        fileName = "u2netp.onnx",
        estimatedSizeMb = 4.7f,
        version = "1.0.0",
        minFreeRamMb = 350,
        primaryTask = "Background removal & sticker cutout",
        downloadUrl = "https://huggingface.co/momoapps/optimix-models/resolve/main/u2netp.onnx",
        inputSize = 320
    ),
    MOBILENET_SEG(
        displayName = "MobileNet Segmentation",
        familyLabel = "DeepLabV3-MobileNet",
        runtime = AiModelRuntime.TFLITE,
        fileName = "deeplabv3_plus_mobilenet.tflite",
        estimatedSizeMb = 20.6f,
        version = "1.0.0",
        minFreeRamMb = 320,
        primaryTask = "Scene, sky & subject segmentation",
        downloadUrl = "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/deeplabv3_plus_mobilenet/releases/v0.70.0/deeplabv3_plus_mobilenet-tflite-float.zip",
        mirrorUrl = "https://huggingface.co/dejanai/chrome_models/resolve/main/selfie/selfie_segmentation.tflite",
        inputSize = 513
    ),
    REAL_ESRGAN(
        displayName = "Real-ESRGAN (x4v3)",
        familyLabel = "Super Resolution",
        runtime = AiModelRuntime.ONNX,
        fileName = "realesr-general-x4v3.onnx",
        estimatedSizeMb = 18.2f,
        version = "1.0.0",
        minFreeRamMb = 650,
        primaryTask = "Tiled 2x/4x upscaling & detail recovery",
        downloadUrl = "https://huggingface.co/momoapps/optimix-models/resolve/main/realesr-general-x4v3.onnx",
        inputSize = 256
    ),
    MODNET(
        displayName = "MODNet",
        familyLabel = "Portrait Matting",
        runtime = AiModelRuntime.ONNX,
        fileName = "modnet_photographic_portrait_matting.onnx",
        estimatedSizeMb = 25.4f,
        version = "1.0.0",
        minFreeRamMb = 500,
        primaryTask = "Hair-strand portrait matting & bokeh",
        downloadUrl = "https://huggingface.co/openpixels-app/browser-models/resolve/main/modnet_photographic_portrait_matting.onnx",
        inputSize = 512
    ),
    MI_GAN(
        displayName = "MI-GAN (Places2 FP16)",
        familyLabel = "Mobile Inpainting",
        runtime = AiModelRuntime.TFLITE,
        fileName = "migan_fp16.tflite",
        estimatedSizeMb = 28.5f,
        version = "1.0.0",
        minFreeRamMb = 550,
        primaryTask = "Fast magic eraser & object removal",
        downloadUrl = "https://huggingface.co/litert-community/MI-GAN-512-Places2-LiteRT/resolve/main/migan_fp16.tflite",
        mirrorUrl = "https://huggingface.co/anyisalin/migan-onnx/resolve/main/migan.onnx",
        inputSize = 512
    ),
    SWINIR(
        displayName = "SwinIR (Denoise / SR)",
        familyLabel = "Transformer Restore",
        runtime = AiModelRuntime.ONNX,
        fileName = "swinir_denoising_color_25.onnx",
        estimatedSizeMb = 45.6f,
        version = "1.0.0",
        minFreeRamMb = 800,
        primaryTask = "Photo restoration, unblur & denoise",
        downloadUrl = "https://huggingface.co/Heliosoph/swinir-onnx/resolve/main/swinir_denoising_color_25.onnx",
        inputSize = 128
    ),
    AOT_GAN(
        displayName = "AOT-GAN",
        familyLabel = "Contextual Inpaint",
        runtime = AiModelRuntime.TFLITE,
        fileName = "aotgan.tflite",
        estimatedSizeMb = 54.0f,
        version = "1.0.0",
        minFreeRamMb = 750,
        primaryTask = "Texture-aware inpainting & outpainting",
        downloadUrl = "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/aotgan/releases/v0.70.0/aotgan-tflite-float.zip",
        inputSize = 512
    ),
    LAMA(
        displayName = "LaMa (Dilated)",
        familyLabel = "Large Mask Inpaint",
        runtime = AiModelRuntime.ONNX,
        fileName = "LaMa-Dilated.onnx",
        estimatedSizeMb = 174.2f,
        version = "1.0.0",
        minFreeRamMb = 950,
        primaryTask = "Large object, watermark & text removal",
        downloadUrl = "https://huggingface.co/IRPC/frogforge-lama-onnx/resolve/main/onnx/LaMa-Dilated.onnx",
        mirrorUrl = "https://huggingface.co/Carve/LaMa-ONNX/resolve/main/lama_fp32.onnx",
        inputSize = 512
    ),
    CODEFORMER(
        displayName = "CodeFormer (FP16)",
        familyLabel = "Face Transformer",
        runtime = AiModelRuntime.ONNX,
        fileName = "CodeFormerFP16.onnx",
        estimatedSizeMb = 180.0f,
        version = "1.0.0",
        minFreeRamMb = 1100,
        primaryTask = "Degraded face restoration (high RAM)",
        downloadUrl = "https://huggingface.co/Oil3/faster_codeformer_onnx/resolve/main/CodeFormerFP16.onnx",
        mirrorUrl = "https://huggingface.co/facefusion/models-3.0.0/resolve/main/codeformer.onnx",
        inputSize = 512
    ),
    GFPGAN(
        displayName = "GFPGAN (v1.4)",
        familyLabel = "Blind Face GAN",
        runtime = AiModelRuntime.ONNX,
        fileName = "gfpgan-v1.4.onnx",
        estimatedSizeMb = 340.0f,
        version = "1.4.0",
        minFreeRamMb = 1400,
        primaryTask = "Studio face enhancement (large pack)",
        downloadUrl = "https://huggingface.co/momoapps/optimix-models/resolve/main/gfpgan-v1.4.onnx",
        inputSize = 512
    );

    val isUnder100Mb: Boolean get() = estimatedSizeMb < 100f
}

enum class AiModelRuntime(val label: String) {
    ONNX("ONNX Runtime"),
    TFLITE("TensorFlow Lite")
}

enum class AiToolId(
    val displayName: String,
    val shortLabel: String,
    val section: AiStudioSection,
    val icon: ImageVector,
    val accentStart: Color,
    val accentEnd: Color,
    val description: String,
    val requiresMaskBrush: Boolean = false,
    val requiresPrompt: Boolean = false,
    val hasIntensitySlider: Boolean = true,
    val defaultIntensity: Float = 0.72f,
    val secondaryParamLabel: String? = null,
    val defaultSecondaryParam: Float = 0.5f,
    val supportedModels: List<AiModelId> = emptyList(),
    val builtInEngineLabel: String
) {
    // 1. AI Photo Shop
    AI_PHOTO_SHOP(
        displayName = "AI Photo Shop",
        shortLabel = "Photo Shop",
        section = AiStudioSection.AI_PHOTO_SHOP,
        icon = Icons.Rounded.Layers,
        accentStart = Color(0xFFFF2E93),
        accentEnd = Color(0xFF7B2FF7),
        description = "Full multi-layer pro editor with blend modes, opacity, brushes, stickers & text",
        hasIntensitySlider = false,
        supportedModels = listOf(AiModelId.U2NET, AiModelId.LAMA, AiModelId.REAL_ESRGAN),
        builtInEngineLabel = "Non-Destructive Layer Engine"
    ),

    // 2. AI Photo Extender
    AI_PHOTO_EXTENDER(
        displayName = "AI Photo Extender",
        shortLabel = "Extender",
        section = AiStudioSection.AI_PHOTO_EXTENDER,
        icon = Icons.Rounded.OpenInFull,
        accentStart = Color(0xFF00C6FF),
        accentEnd = Color(0xFF0072FF),
        description = "Seamlessly extend photo edges in 4:5, 16:9, or custom margins",
        defaultIntensity = 0.45f,
        secondaryParamLabel = "Feather Blend",
        defaultSecondaryParam = 0.65f,
        supportedModels = listOf(AiModelId.AOT_GAN, AiModelId.MI_GAN),
        builtInEngineLabel = "Multi-Scale Patch Seam Extender"
    ),
    AI_IMAGE_OUTPAINTING(
        displayName = "AI Image Outpainting",
        shortLabel = "Outpaint",
        section = AiStudioSection.AI_PHOTO_EXTENDER,
        icon = Icons.Rounded.ZoomOutMap,
        accentStart = Color(0xFF36D1DC),
        accentEnd = Color(0xFF5B86E5),
        description = "Synthesize matching scenery outward from original boundaries",
        defaultIntensity = 0.55f,
        secondaryParamLabel = "Context Radius",
        defaultSecondaryParam = 0.6f,
        supportedModels = listOf(AiModelId.AOT_GAN, AiModelId.LAMA),
        builtInEngineLabel = "Contextual Texture Outpainter"
    ),
    AI_EXPAND_CANVAS(
        displayName = "AI Expand Canvas",
        shortLabel = "Expand Canvas",
        section = AiStudioSection.AI_PHOTO_EXTENDER,
        icon = Icons.Rounded.PhotoSizeSelectLarge,
        accentStart = Color(0xFF2193B0),
        accentEnd = Color(0xFF6DD5ED),
        description = "Expand canvas cleanly with blurred halo, color match, or mirrored edges",
        defaultIntensity = 0.4f,
        secondaryParamLabel = "Edge Blur",
        defaultSecondaryParam = 0.5f,
        supportedModels = listOf(AiModelId.AOT_GAN),
        builtInEngineLabel = "Adaptive Margin & Halo Canvas"
    ),

    // 3. AI Photo Enhance
    AI_PHOTO_ENHANCE(
        displayName = "AI Photo Enhance",
        shortLabel = "Enhance",
        section = AiStudioSection.AI_PHOTO_ENHANCE,
        icon = Icons.Rounded.AutoAwesome,
        accentStart = Color(0xFF8E2DE2),
        accentEnd = Color(0xFF4A00E0),
        description = "Balanced contrast, micro-clarity, vibrance & tonal dynamic range boost",
        defaultIntensity = 0.70f,
        secondaryParamLabel = "Vibrance",
        defaultSecondaryParam = 0.55f,
        supportedModels = listOf(AiModelId.SWINIR, AiModelId.REAL_ESRGAN),
        builtInEngineLabel = "Adaptive Local Tone & Clarity Engine"
    ),
    AI_IMAGE_UPSCALER(
        displayName = "AI Image Upscaler",
        shortLabel = "Upscaler",
        section = AiStudioSection.AI_PHOTO_ENHANCE,
        icon = Icons.Rounded.Hd,
        accentStart = Color(0xFF4776E6),
        accentEnd = Color(0xFF8E54E9),
        description = "Memory-safe tiled 2x/3x/4x upscaling with crisp edge reconstruction",
        defaultIntensity = 0.5f,
        secondaryParamLabel = "Detail Crispness",
        defaultSecondaryParam = 0.7f,
        supportedModels = listOf(AiModelId.REAL_ESRGAN, AiModelId.SWINIR),
        builtInEngineLabel = "Tiled Lanczos-Sharp Upscaler"
    ),
    AI_IMAGE_RESTORATION(
        displayName = "AI Image Restoration",
        shortLabel = "Restore",
        section = AiStudioSection.AI_PHOTO_ENHANCE,
        icon = Icons.Rounded.Restore,
        accentStart = Color(0xFF7F00FF),
        accentEnd = Color(0xFFE100FF),
        description = "Reduce compression noise, faded contrast & JPEG artifacts in old photos",
        defaultIntensity = 0.75f,
        secondaryParamLabel = "Denoise",
        defaultSecondaryParam = 0.65f,
        supportedModels = listOf(AiModelId.SWINIR, AiModelId.GFPGAN),
        builtInEngineLabel = "Bilateral & Spectral Restoration Filter"
    ),
    AI_PHOTO_UNBLUR(
        displayName = "AI Photo Unblur",
        shortLabel = "Unblur",
        section = AiStudioSection.AI_PHOTO_ENHANCE,
        icon = Icons.Rounded.Deblur,
        accentStart = Color(0xFF654EA3),
        accentEnd = Color(0xFFEAAFC8),
        description = "Multi-pass edge-directed sharpening & de-haze recovery",
        defaultIntensity = 0.68f,
        secondaryParamLabel = "Edge Radius",
        defaultSecondaryParam = 0.45f,
        supportedModels = listOf(AiModelId.SWINIR, AiModelId.REAL_ESRGAN),
        builtInEngineLabel = "Multi-Pass Deconvolution Sharpen"
    ),
    AI_RELIGHT(
        displayName = "AI Relight",
        shortLabel = "Relight",
        section = AiStudioSection.AI_PHOTO_ENHANCE,
        icon = Icons.Rounded.WbSunny,
        accentStart = Color(0xFFF7971E),
        accentEnd = Color(0xFFFFD200),
        description = "Rebalance subject illumination, key light angle & warm/cool fill",
        defaultIntensity = 0.65f,
        secondaryParamLabel = "Warmth Bias",
        defaultSecondaryParam = 0.55f,
        supportedModels = listOf(AiModelId.MODNET, AiModelId.U2NET),
        builtInEngineLabel = "Depth-Weighted Key Light Shaper"
    ),
    AI_PHOTO_FILTERS(
        displayName = "AI Photo Filters",
        shortLabel = "Filters",
        section = AiStudioSection.AI_PHOTO_ENHANCE,
        icon = Icons.Rounded.FilterVintage,
        accentStart = Color(0xFFFF416C),
        accentEnd = Color(0xFFFF4B2B),
        description = "Curated studio color grades: Vivid, Teal-Orange, Film Noir, Warm Kodak, Pastel",
        defaultIntensity = 0.80f,
        secondaryParamLabel = "Preset Index",
        defaultSecondaryParam = 0.0f,
        builtInEngineLabel = "3D Color Matrix Grading"
    ),
    AI_EFFECTS(
        displayName = "AI Effects",
        shortLabel = "Effects",
        section = AiStudioSection.AI_PHOTO_ENHANCE,
        icon = Icons.Rounded.PhotoFilter,
        accentStart = Color(0xFFFC466B),
        accentEnd = Color(0xFF3F5EFB),
        description = "Artistic FX: Neon Glow, Halation Bloom, Sketch, Halftone, Vignette",
        defaultIntensity = 0.72f,
        secondaryParamLabel = "Effect Style",
        defaultSecondaryParam = 0.0f,
        builtInEngineLabel = "Procedural FX Kernel Pipeline"
    ),

    // 4. Background Tools
    AI_BACKGROUND_REMOVER(
        displayName = "AI Background Remover",
        shortLabel = "BG Remove",
        section = AiStudioSection.BACKGROUND_TOOLS,
        icon = Icons.Rounded.ContentCut,
        accentStart = Color(0xFF00B09B),
        accentEnd = Color(0xFF96C93D),
        description = "Offline subject segmentation with soft alpha matte & transparent export",
        defaultIntensity = 0.85f,
        secondaryParamLabel = "Edge Feather",
        defaultSecondaryParam = 0.4f,
        supportedModels = listOf(AiModelId.U2NET, AiModelId.MODNET, AiModelId.MOBILENET_SEG),
        builtInEngineLabel = "ML Kit Subject Segmentation + Alpha Refine"
    ),
    AI_BACKGROUND_CHANGER(
        displayName = "AI Background Changer",
        shortLabel = "BG Changer",
        section = AiStudioSection.BACKGROUND_TOOLS,
        icon = Icons.Rounded.Wallpaper,
        accentStart = Color(0xFF11998E),
        accentEnd = Color(0xFF38EF7D),
        description = "Replace removed background with studio gradients, solid backdrops or custom photos",
        defaultIntensity = 0.8f,
        secondaryParamLabel = "Scene Theme",
        defaultSecondaryParam = 0.0f,
        supportedModels = listOf(AiModelId.MODNET, AiModelId.U2NET, AiModelId.MOBILENET_SEG),
        builtInEngineLabel = "Subject Matte + Scene Compositor"
    ),
    AI_BLUR_BACKGROUND(
        displayName = "AI Blur Background",
        shortLabel = "BG Blur",
        section = AiStudioSection.BACKGROUND_TOOLS,
        icon = Icons.Rounded.BlurCircular,
        accentStart = Color(0xFF1D976C),
        accentEnd = Color(0xFF93F9B9),
        description = "DSLR-style background bokeh blur while keeping the foreground razor sharp",
        defaultIntensity = 0.72f,
        secondaryParamLabel = "Aperture Feather",
        defaultSecondaryParam = 0.5f,
        supportedModels = listOf(AiModelId.MODNET, AiModelId.MOBILENET_SEG, AiModelId.U2NET),
        builtInEngineLabel = "Subject-Isolated Stack Bokeh"
    ),
    AI_SKY_REPLACEMENT(
        displayName = "AI Sky Replacement",
        shortLabel = "Sky Replace",
        section = AiStudioSection.BACKGROUND_TOOLS,
        icon = Icons.Rounded.Gradient,
        accentStart = Color(0xFF2980B9),
        accentEnd = Color(0xFF6DD5FA),
        description = "Detect sky region automatically and blend Golden Sunset, Clear Blue, Aurora or Twilight",
        defaultIntensity = 0.82f,
        secondaryParamLabel = "Sky Preset",
        defaultSecondaryParam = 0.0f,
        supportedModels = listOf(AiModelId.MOBILENET_SEG, AiModelId.U2NET),
        builtInEngineLabel = "Horizon Sky Matte + Relight Blend"
    ),

    // 5. Object Tools
    AI_OBJECT_REMOVER(
        displayName = "AI Object Remover",
        shortLabel = "Obj Remove",
        section = AiStudioSection.OBJECT_TOOLS,
        icon = Icons.Rounded.AutoFixHigh,
        accentStart = Color(0xFFFF512F),
        accentEnd = Color(0xFFDD2476),
        description = "Paint over unwanted objects and cleanly reconstruct the background behind them",
        requiresMaskBrush = true,
        defaultIntensity = 0.8f,
        secondaryParamLabel = "Brush Size",
        defaultSecondaryParam = 0.4f,
        supportedModels = listOf(AiModelId.MI_GAN, AiModelId.LAMA, AiModelId.AOT_GAN),
        builtInEngineLabel = "Fast Marching Inpaint Reconstruction"
    ),
    AI_OBJECT_ERASER(
        displayName = "AI Object Eraser",
        shortLabel = "Obj Eraser",
        section = AiStudioSection.OBJECT_TOOLS,
        icon = Icons.Rounded.CleaningServices,
        accentStart = Color(0xFFF857A6),
        accentEnd = Color(0xFFFF5858),
        description = "Quick stroke eraser for photobombers, cables & distractions",
        requiresMaskBrush = true,
        defaultIntensity = 0.78f,
        secondaryParamLabel = "Brush Size",
        defaultSecondaryParam = 0.35f,
        supportedModels = listOf(AiModelId.MI_GAN, AiModelId.AOT_GAN),
        builtInEngineLabel = "Boundary-Guided Patch Eraser"
    ),
    AI_MAGIC_ERASER(
        displayName = "AI Magic Eraser",
        shortLabel = "Magic Eraser",
        section = AiStudioSection.OBJECT_TOOLS,
        icon = Icons.Rounded.FormatColorReset,
        accentStart = Color(0xFFED213A),
        accentEnd = Color(0xFF93291E),
        description = "Smart context-aware healing brush for blemishes, poles & clutter",
        requiresMaskBrush = true,
        defaultIntensity = 0.85f,
        secondaryParamLabel = "Brush Size",
        defaultSecondaryParam = 0.3f,
        supportedModels = listOf(AiModelId.MI_GAN, AiModelId.LAMA),
        builtInEngineLabel = "Multi-Pass Diffusion Fill"
    ),
    AI_IMAGE_INPAINTING(
        displayName = "AI Image Inpainting",
        shortLabel = "Inpainting",
        section = AiStudioSection.OBJECT_TOOLS,
        icon = Icons.Rounded.Brush,
        accentStart = Color(0xFFFF4B1F),
        accentEnd = Color(0xFFFF9068),
        description = "Mask any region to fill missing pixels with texture-matched synthesis",
        requiresMaskBrush = true,
        defaultIntensity = 0.85f,
        secondaryParamLabel = "Brush Size",
        defaultSecondaryParam = 0.45f,
        supportedModels = listOf(AiModelId.AOT_GAN, AiModelId.LAMA, AiModelId.MI_GAN),
        builtInEngineLabel = "Texture Patch & Pyramid Inpainter"
    ),
    AI_SHADOW_REMOVER(
        displayName = "AI Shadow Remover",
        shortLabel = "Shadow Fix",
        section = AiStudioSection.OBJECT_TOOLS,
        icon = Icons.Rounded.Compare,
        accentStart = Color(0xFF3A7BD5),
        accentEnd = Color(0xFF3A6073),
        description = "Lift harsh cast shadows and equalize document/face illumination cleanly",
        requiresMaskBrush = true,
        defaultIntensity = 0.72f,
        secondaryParamLabel = "Highlight Guard",
        defaultSecondaryParam = 0.6f,
        supportedModels = listOf(AiModelId.LAMA, AiModelId.AOT_GAN),
        builtInEngineLabel = "Retinex Luminance Shadow Equalizer"
    ),
    AI_WATERMARK_REMOVER(
        displayName = "AI Watermark Remover",
        shortLabel = "Watermark",
        section = AiStudioSection.OBJECT_TOOLS,
        icon = Icons.Rounded.HideImage,
        accentStart = Color(0xFFD31027),
        accentEnd = Color(0xFFEA384D),
        description = "Brush or auto-target corner stamps and semi-transparent overlays",
        requiresMaskBrush = true,
        defaultIntensity = 0.82f,
        secondaryParamLabel = "Brush Size",
        defaultSecondaryParam = 0.35f,
        supportedModels = listOf(AiModelId.LAMA, AiModelId.MI_GAN),
        builtInEngineLabel = "High-Frequency Watermark Inpainter"
    ),
    AI_TEXT_REMOVAL(
        displayName = "AI Text Removal",
        shortLabel = "Text Remove",
        section = AiStudioSection.OBJECT_TOOLS,
        icon = Icons.Rounded.Spellcheck,
        accentStart = Color(0xFFEB3349),
        accentEnd = Color(0xFFF45C43),
        description = "Auto-detect printed text blocks with ML Kit OCR and erase cleanly",
        requiresMaskBrush = true,
        defaultIntensity = 0.85f,
        secondaryParamLabel = "Box Padding",
        defaultSecondaryParam = 0.3f,
        supportedModels = listOf(AiModelId.LAMA, AiModelId.MI_GAN),
        builtInEngineLabel = "ML Kit OCR Mask + Inpaint"
    ),

    // 6. Portrait Tools
    AI_FACE_ENHANCE(
        displayName = "AI Face Enhance",
        shortLabel = "Face Enhance",
        section = AiStudioSection.PORTRAIT_TOOLS,
        icon = Icons.Rounded.FaceRetouchingNatural,
        accentStart = Color(0xFFF953C6),
        accentEnd = Color(0xFFB91D73),
        description = "Detect faces with ML Kit and sharpen eyes, brows & facial clarity",
        defaultIntensity = 0.72f,
        secondaryParamLabel = "Skin Smooth",
        defaultSecondaryParam = 0.45f,
        supportedModels = listOf(AiModelId.GFPGAN, AiModelId.CODEFORMER),
        builtInEngineLabel = "ML Kit Face ROI + Frequency Clarity"
    ),
    AI_PORTRAIT_EDITOR(
        displayName = "AI Portrait Editor",
        shortLabel = "Portrait",
        section = AiStudioSection.PORTRAIT_TOOLS,
        icon = Icons.Rounded.Portrait,
        accentStart = Color(0xFFEC008C),
        accentEnd = Color(0xFFFC6767),
        description = "Studio portrait lighting, face contour warmth & subtle background separation",
        defaultIntensity = 0.70f,
        secondaryParamLabel = "Background Blur",
        defaultSecondaryParam = 0.45f,
        supportedModels = listOf(AiModelId.MODNET, AiModelId.GFPGAN, AiModelId.CODEFORMER),
        builtInEngineLabel = "Face-Aware Portrait Relight & Bokeh"
    ),
    AI_PHOTO_COLORIZER(
        displayName = "AI Photo Colorizer",
        shortLabel = "Colorizer",
        section = AiStudioSection.PORTRAIT_TOOLS,
        icon = Icons.Rounded.Palette,
        accentStart = Color(0xFFFF6E7F),
        accentEnd = Color(0xFFBFE9FF),
        description = "Add natural warm skin, sky, foliage & balanced tint tones to B&W photos",
        defaultIntensity = 0.78f,
        secondaryParamLabel = "Warmth Tint",
        defaultSecondaryParam = 0.55f,
        supportedModels = listOf(AiModelId.SWINIR),
        builtInEngineLabel = "Luminance-Guided Chroma Synthesizer"
    ),
    AI_PHOTO_RETOUCH(
        displayName = "AI Photo Retouch",
        shortLabel = "Retouch",
        section = AiStudioSection.PORTRAIT_TOOLS,
        icon = Icons.Rounded.Healing,
        accentStart = Color(0xFFDA22FF),
        accentEnd = Color(0xFF9733EE),
        description = "Brush blemishes or apply balanced bilateral skin smoothing preserving pores",
        requiresMaskBrush = true,
        defaultIntensity = 0.65f,
        secondaryParamLabel = "Brush Size",
        defaultSecondaryParam = 0.35f,
        supportedModels = listOf(AiModelId.CODEFORMER, AiModelId.GFPGAN),
        builtInEngineLabel = "Texture-Preserving Skin Retouch"
    ),

    // 7. Image Editing
    AI_SMART_CROP(
        displayName = "AI Smart Crop",
        shortLabel = "Smart Crop",
        section = AiStudioSection.IMAGE_EDITING,
        icon = Icons.Rounded.Crop,
        accentStart = Color(0xFF11998E),
        accentEnd = Color(0xFF38EF7D),
        description = "Auto-frame subjects (1:1, 4:5, 16:9, 3:4) using ML Kit face & foreground saliency",
        defaultIntensity = 0.0f,
        secondaryParamLabel = "Aspect Preset",
        defaultSecondaryParam = 0.0f,
        supportedModels = listOf(AiModelId.U2NET, AiModelId.MOBILENET_SEG),
        builtInEngineLabel = "Saliency & Face Rule-of-Thirds Cropper"
    ),
    AI_RESIZE(
        displayName = "AI Resize",
        shortLabel = "Resize",
        section = AiStudioSection.IMAGE_EDITING,
        icon = Icons.Rounded.PhotoSizeSelectLarge,
        accentStart = Color(0xFF00B4DB),
        accentEnd = Color(0xFF0083B0),
        description = "Precision pixel/percentage resize with aspect ratio lock & crisp resampling",
        defaultIntensity = 0.5f,
        secondaryParamLabel = "Sharpen Edge",
        defaultSecondaryParam = 0.35f,
        supportedModels = listOf(AiModelId.REAL_ESRGAN),
        builtInEngineLabel = "High-Quality Filtered Resampler"
    ),
    AI_IMAGE_COMPRESSION(
        displayName = "AI Image Compression",
        shortLabel = "Compress",
        section = AiStudioSection.IMAGE_EDITING,
        icon = Icons.Rounded.Compress,
        accentStart = Color(0xFF56AB2F),
        accentEnd = Color(0xFFA8E063),
        description = "Smart size-vs-detail optimizer for JPEG, WebP & PNG with live KB readout",
        defaultIntensity = 0.78f,
        secondaryParamLabel = "Detail Keep",
        defaultSecondaryParam = 0.7f,
        builtInEngineLabel = "Perceptual Quality Encoder"
    ),

    // 8. Creative Tools
    AI_PHOTO_COLLAGE(
        displayName = "AI Photo Collage",
        shortLabel = "Collage",
        section = AiStudioSection.CREATIVE_TOOLS,
        icon = Icons.Rounded.GridView,
        accentStart = Color(0xFFFF9966),
        accentEnd = Color(0xFFFF5E62),
        description = "Combine multiple gallery photos in sleek split, trio, quad & bento frames",
        defaultIntensity = 0.35f,
        secondaryParamLabel = "Corner Radius",
        defaultSecondaryParam = 0.4f,
        builtInEngineLabel = "Multi-Photo Grid Composer"
    ),
    AI_STICKER_MAKER(
        displayName = "AI Sticker Maker",
        shortLabel = "Sticker Maker",
        section = AiStudioSection.CREATIVE_TOOLS,
        icon = Icons.Rounded.Style,
        accentStart = Color(0xFFFC5C7D),
        accentEnd = Color(0xFF6A82FB),
        description = "Cut out any subject and add a crisp die-cut outline & drop shadow sticker layer",
        defaultIntensity = 0.55f,
        secondaryParamLabel = "Outline Color",
        defaultSecondaryParam = 0.0f,
        supportedModels = listOf(AiModelId.U2NET, AiModelId.MODNET),
        builtInEngineLabel = "Subject Cutout + Die-Cut Contour"
    ),
    AI_TEXT_TO_IMAGE(
        displayName = "AI Text to Image",
        shortLabel = "Text2Img",
        section = AiStudioSection.CREATIVE_TOOLS,
        icon = Icons.Rounded.ColorLens,
        accentStart = Color(0xFFF7971E),
        accentEnd = Color(0xFFFF512F),
        description = "Offline procedural art & gradient backdrop generator from keywords (no cloud AI)",
        requiresPrompt = true,
        defaultIntensity = 0.7f,
        secondaryParamLabel = "Seed Variation",
        defaultSecondaryParam = 0.25f,
        builtInEngineLabel = "Offline Procedural Backdrop Synthesizer"
    ),
    AI_IMAGE_TO_IMAGE(
        displayName = "AI Image to Image",
        shortLabel = "Img2Img",
        section = AiStudioSection.CREATIVE_TOOLS,
        icon = Icons.Rounded.SettingsSuggest,
        accentStart = Color(0xFF12C2E9),
        accentEnd = Color(0xFFC471ED),
        description = "Local style re-rendering: Cyberpunk, Watercolor, Oil Paint, Anime Cel, Noir, Sketch",
        requiresPrompt = true,
        defaultIntensity = 0.75f,
        secondaryParamLabel = "Style Strength",
        defaultSecondaryParam = 0.65f,
        supportedModels = listOf(AiModelId.SWINIR),
        builtInEngineLabel = "Local Edge & Palette Style Renderer"
    );

    companion object {
        fun forSection(section: AiStudioSection): List<AiToolId> =
            entries.filter { it.section == section }
    }
}

enum class ModelInstallStatus {
    NOT_INSTALLED,
    DOWNLOADING,
    INSTALLED,
    UPDATE_AVAILABLE,
    ERROR
}

data class AiModelState(
    val spec: AiModelId,
    val status: ModelInstallStatus = ModelInstallStatus.NOT_INSTALLED,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val installedVersion: String? = null,
    val actualSizeBytes: Long = 0L,
    val filePath: String? = null,
    val lastError: String? = null,
    val isCustomImported: Boolean = false
)

data class HardwareCapabilities(
    val totalRamMb: Long,
    val availRamMb: Long,
    val availStorageMb: Long = 0L,
    val totalStorageMb: Long = 0L,
    val isLowRamDevice: Boolean,
    val supportedAbis: List<String>,
    val nnapiAvailable: Boolean,
    val tfliteGpuAvailable: Boolean,
    val onnxAvailable: Boolean,
    val recommendedMaxPreviewPx: Int,
    val recommendedTileSize: Int
)

enum class AccelerationMode(val label: String) {
    AUTO("Auto (NNAPI/GPU + CPU)"),
    CPU_ONLY("CPU Safe Mode"),
    GPU_PREFERRED("GPU / NNAPI Preferred")
}

enum class LayerBlendMode(val label: String) {
    NORMAL("Normal"),
    MULTIPLY("Multiply"),
    SCREEN("Screen"),
    OVERLAY("Overlay"),
    SOFT_LIGHT("Soft Light")
}

enum class LayerType {
    IMAGE,
    BACKGROUND,
    STICKER,
    TEXT,
    MASK_RETOUCH
}

data class StudioLayer(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: LayerType,
    val bitmapKey: String? = null,
    val textContent: String? = null,
    val textColorArgb: Int = 0xFFFFFFFF.toInt(),
    val solidColorArgb: Int? = null,
    val opacity: Float = 1f,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f
)

data class BrushPoint(
    val x: Float,
    val y: Float
)

data class BrushStroke(
    val points: List<BrushPoint>,
    val radiusNorm: Float,
    val isEraser: Boolean = false
)

enum class AspectRatioPreset(val label: String, val ratio: Float?) {
    FREE("Free", null),
    SQUARE("1:1", 1f),
    PORTRAIT_4_5("4:5", 4f / 5f),
    PORTRAIT_3_4("3:4", 3f / 4f),
    LANDSCAPE_4_3("4:3", 4f / 3f),
    WIDE_16_9("16:9", 16f / 9f),
    STORY_9_16("9:16", 9f / 16f)
}

data class CropTransformState(
    val aspectPreset: AspectRatioPreset = AspectRatioPreset.FREE,
    val rotationQuarterTurns: Int = 0,
    val straightenDegrees: Float = 0f,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val leftNorm: Float = 0f,
    val topNorm: Float = 0f,
    val rightNorm: Float = 1f,
    val bottomNorm: Float = 1f
)

enum class ExportFormat(val extension: String, val mimeType: String, val label: String) {
    PNG("png", "image/png", "PNG (Lossless)"),
    JPEG("jpg", "image/jpeg", "JPG (Photo)"),
    WEBP("webp", "image/webp", "WebP (Compact)")
}

enum class AiStudioThemeMode {
    DARK,
    LIGHT
}

enum class StudioDestination {
    HUB,
    WORKSPACE,
    MODEL_MANAGER
}

enum class WorkspaceBottomTab(val label: String) {
    TOOLS("Tools"),
    LAYERS("Layers"),
    CROP("Crop"),
    COMPARE("Compare"),
    EXPORT("Export")
}
