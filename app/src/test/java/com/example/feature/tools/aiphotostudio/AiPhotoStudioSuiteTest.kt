package com.example.feature.tools.aiphotostudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.feature.dashboard.ToolRegistry
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiPhotoStudioSuiteTest {

    private lateinit var context: Context
    private lateinit var modelRepo: AiModelManagerRepository
    private lateinit var runtimeRunner: AiNeuralRuntimeRunner
    private lateinit var coordinator: AiPhotoInferenceCoordinator

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AiModelManagerRepository.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        modelRepo = AiModelManagerRepository(context)
        runtimeRunner = AiNeuralRuntimeRunner(context, modelRepo)
        coordinator = AiPhotoInferenceCoordinator(modelRepo, runtimeRunner)
    }

    @Test
    fun `all 9 sections and all 33 required tools are registered cleanly`() {
        assertEquals(9, AiStudioSection.entries.size)
        val expectedToolNames = listOf(
            "AI Photo Shop",
            "AI Photo Extender",
            "AI Photo Enhance",
            "AI Background Remover",
            "AI Background Changer",
            "AI Object Remover",
            "AI Object Eraser",
            "AI Magic Eraser",
            "AI Image Upscaler",
            "AI Image Restoration",
            "AI Photo Colorizer",
            "AI Photo Unblur",
            "AI Face Enhance",
            "AI Portrait Editor",
            "AI Image Inpainting",
            "AI Image Outpainting",
            "AI Smart Crop",
            "AI Resize",
            "AI Expand Canvas",
            "AI Photo Retouch",
            "AI Blur Background",
            "AI Photo Filters",
            "AI Effects",
            "AI Sky Replacement",
            "AI Relight",
            "AI Shadow Remover",
            "AI Watermark Remover",
            "AI Text Removal",
            "AI Image Compression",
            "AI Photo Collage",
            "AI Sticker Maker",
            "AI Text to Image",
            "AI Image to Image"
        )
        assertEquals(33, AiToolId.entries.size)
        val actualNames = AiToolId.entries.map { it.displayName }.toSet()
        expectedToolNames.forEach { expected ->
            assertTrue("Missing tool: $expected", expected in actualNames)
        }
    }

    @Test
    fun `all 10 offline AI models are cataloged and isolated in ToolRegistry`() {
        assertEquals(10, AiModelId.entries.size)
        val expectedFamilies = listOf(
            "MI-GAN", "AOT-GAN", "Real-ESRGAN", "SwinIR", "GFPGAN",
            "CodeFormer", "MODNet", "U²-Net", "LaMa", "MobileNet Segmentation"
        )
        expectedFamilies.forEach { prefix ->
            assertTrue(
                "Missing offline model matching $prefix",
                AiModelId.entries.any { it.displayName.startsWith(prefix) }
            )
        }
        assertEquals("ai_photo_studio_prefs", AiModelManagerRepository.PREFS_NAME)
        assertNotNull(ToolRegistry.findById("ai_photo_studio"))
        assertNotNull(ToolRegistry.findById("bg_remover"))
        assertNotNull(ToolRegistry.findById("game_controller_suite"))
    }

    @Test
    fun `tiled processor preserves dimensions and supports 2x scaling without OOM`() {
        val src = createSamplePhoto(300, 220)
        val out1x = TiledBitmapProcessor.processTiled(src, tileSize = 128, overlap = 16, scaleFactor = 1) { tile ->
            AiImageKernels.enhancePhoto(tile, 0.7f, 0.5f)
        }
        assertEquals(300, out1x.width)
        assertEquals(220, out1x.height)

        val out2x = TiledBitmapProcessor.processTiled(src, tileSize = 128, overlap = 16, scaleFactor = 2) { tile ->
            Bitmap.createScaledBitmap(tile, tile.width * 2, tile.height * 2, true)
        }
        assertEquals(600, out2x.width)
        assertEquals(440, out2x.height)

        src.recycle()
        out1x.recycle()
        out2x.recycle()
    }

    @Test
    fun allCoordinatorTools_produceValidOutputBitmapsOffline(): Unit = runBlocking {
        val sample = createSamplePhoto(96, 96)
        val extra = createSamplePhoto(96, 96)
        val stroke = BrushStroke(
            points = listOf(BrushPoint(0.25f, 0.25f), BrushPoint(0.65f, 0.65f)),
            radiusNorm = 0.08f
        )

        for (tool in AiToolId.entries) {
            val res = coordinator.executeTool(
                tool = tool,
                source = sample,
                intensity = tool.defaultIntensity,
                secondaryParam = tool.defaultSecondaryParam,
                maskStrokes = if (tool.requiresMaskBrush) listOf(stroke) else emptyList(),
                prompt = "Neon sunset mountains",
                extraBitmaps = listOf(extra),
                exportFormat = ExportFormat.WEBP
            )
            assertTrue("Zero width for ${tool.displayName}", res.bitmap.width > 0)
            assertTrue("Zero height for ${tool.displayName}", res.bitmap.height > 0)
            assertTrue("Missing engine label for ${tool.displayName}", res.engineUsed.isNotBlank())
            if (tool == AiToolId.AI_IMAGE_COMPRESSION) {
                assertNotNull(res.compressedBytes)
                assertTrue((res.compressedBytes ?: 0L) > 0L)
            }
            res.bitmap.recycle()
        }

        sample.recycle()
        extra.recycle()
    }

    @Test
    fun enhanceAndRestoreAndInpaint_emitProgressivePercentageUpdatesToCompletion(): Unit = runBlocking {
        val sample = createSamplePhoto(160, 120)
        val stroke = BrushStroke(
            points = listOf(BrushPoint(0.2f, 0.2f), BrushPoint(0.5f, 0.5f)),
            radiusNorm = 0.06f
        )
        val toolsToCheck = listOf(
            AiToolId.AI_PHOTO_ENHANCE,
            AiToolId.AI_IMAGE_RESTORATION,
            AiToolId.AI_OBJECT_REMOVER,
            AiToolId.AI_RELIGHT,
            AiToolId.AI_STICKER_MAKER
        )
        for (tool in toolsToCheck) {
            val updates = mutableListOf<Float>()
            val res = coordinator.executeTool(
                tool = tool,
                source = sample,
                intensity = tool.defaultIntensity,
                secondaryParam = tool.defaultSecondaryParam,
                maskStrokes = if (tool.requiresMaskBrush) listOf(stroke) else emptyList(),
                onProgress = { p, _ -> updates.add(p) }
            )
            assertTrue("${tool.displayName} should emit multiple progress steps, got ${updates.size}", updates.size >= 3)
            assertEquals("${tool.displayName} should finish at 1.0f", 1.0f, updates.last(), 0.001f)
            assertTrue("${tool.displayName} should progress past 0.12f before finishing", updates.any { it > 0.2f && it < 1.0f })
            res.bitmap.recycle()
        }
        sample.recycle()
    }

    @Test
    fun viewModel_undoRedoLayerManagementAndReset_keepOriginalIntact() {
        val vm = AiPhotoStudioViewModel(context, modelRepo, coordinator)
        val original = createSamplePhoto(120, 90)
        vm.loadBitmapIntoStudio(original, AiToolId.AI_PHOTO_ENHANCE)

        val initialState = vm.uiState.value
        assertNotNull(initialState.originalBitmap)
        assertEquals(1, initialState.layers.size)
        assertFalse(initialState.canUndo)

        vm.addTextLayer("Hello Studio", Color.WHITE)
        val afterText = vm.uiState.value
        assertEquals(2, afterText.layers.size)
        assertTrue(afterText.canUndo)

        vm.addSolidBackdropLayer(Color.BLUE)
        assertEquals(3, vm.uiState.value.layers.size)

        vm.undo()
        assertEquals(2, vm.uiState.value.layers.size)
        assertTrue(vm.uiState.value.canRedo)

        vm.redo()
        assertEquals(3, vm.uiState.value.layers.size)

        vm.resetToOriginal()
        assertEquals(1, vm.uiState.value.layers.size)
        assertFalse(vm.uiState.value.canUndo)
    }

    @Test
    fun themePreferenceAndLocalModelImportDelete_persistCleanly(): Unit = runBlocking {
        assertEquals(AiStudioThemeMode.DARK, modelRepo.themeMode.value)
        modelRepo.toggleThemeMode()
        assertEquals(AiStudioThemeMode.LIGHT, modelRepo.themeMode.value)

        val caps = modelRepo.inspectHardwareCapabilities()
        assertTrue(caps.totalRamMb >= 1024L)
        assertTrue(caps.availStorageMb >= 0L)
        assertTrue(caps.totalStorageMb >= caps.availStorageMb)
        val reqRealEsrgan = modelRepo.requiredStorageMbFor(AiModelId.REAL_ESRGAN)
        assertTrue("Expected >= 40 MB for 18.2 MB model, got $reqRealEsrgan", reqRealEsrgan >= 40L)
        assertEquals(3, modelRepo.essentialLitePackIds.size)

        // Simulate local .onnx file import via Uri
        val tmpSource = File(context.cacheDir, "fake_u2net.onnx")
        FileOutputStream(tmpSource).use { out ->
            out.write(ByteArray(32_768) { 0x42 })
        }
        val importRes = modelRepo.importLocalModel(AiModelId.U2NET, Uri.fromFile(tmpSource))
        assertTrue(importRes.isSuccess)
        assertEquals(ModelInstallStatus.INSTALLED, modelRepo.modelsState.value[AiModelId.U2NET]?.status)
        assertNotNull(modelRepo.installedModelFile(AiModelId.U2NET))

        assertTrue(modelRepo.deleteModel(AiModelId.U2NET))
        assertNull(modelRepo.installedModelFile(AiModelId.U2NET))
        assertEquals(ModelInstallStatus.NOT_INSTALLED, modelRepo.modelsState.value[AiModelId.U2NET]?.status)
        tmpSource.delete()

        // TFLite validation must reject non-TFL3 binary and HTML pages, and accept TFL3 header
        val bogusTflite = File(context.cacheDir, "bogus.tflite")
        FileOutputStream(bogusTflite).use { out ->
            out.write(ByteArray(32_768) { 0x11 })
        }
        val bogusRes = modelRepo.importLocalModel(AiModelId.MI_GAN, Uri.fromFile(bogusTflite))
        assertTrue("Bogus TFLite header should be rejected", bogusRes.isFailure)
        bogusTflite.delete()

        val validTflite = File(context.cacheDir, "valid_migan.tflite")
        val tfliteBytes = ByteArray(32_768) { 0x00 }
        "TFL3".toByteArray(Charsets.US_ASCII).copyInto(tfliteBytes, destinationOffset = 4)
        FileOutputStream(validTflite).use { out ->
            out.write(tfliteBytes)
        }
        val validRes = modelRepo.importLocalModel(AiModelId.MI_GAN, Uri.fromFile(validTflite))
        assertTrue("Valid TFL3 header should import cleanly", validRes.isSuccess)
        assertTrue(modelRepo.deleteModel(AiModelId.MI_GAN))
        validTflite.delete()
        Unit
    }

    @Test
    fun loadSampleStudioPhoto_supportsBeforeAfterCompareAndToolApplyUndo(): Unit = runBlocking {
        val vm = AiPhotoStudioViewModel(context, modelRepo, coordinator)
        vm.loadSampleStudioPhoto(AiToolId.AI_PHOTO_ENHANCE)

        val loaded = vm.uiState.value
        assertEquals(StudioDestination.WORKSPACE, loaded.destination)
        assertNotNull(loaded.originalBitmap)
        assertNotNull(loaded.previewBitmap)
        assertFalse(loaded.compareEnabled)

        vm.toggleCompare()
        vm.setCompareSplit(0.32f)
        assertTrue(vm.uiState.value.compareEnabled)
        assertEquals(0.32f, vm.uiState.value.compareSplitFraction, 0.001f)

        val res = coordinator.executeTool(
            tool = AiToolId.AI_PHOTO_ENHANCE,
            source = loaded.previewBitmap!!,
            intensity = 0.7f,
            secondaryParam = 0.5f,
            maskStrokes = emptyList(),
            prompt = "",
            extraBitmaps = emptyList(),
            exportFormat = ExportFormat.JPEG
        )
        assertNotNull(res.bitmap)
        res.bitmap.recycle()
        Unit
    }

    @Test
    fun decodeBoundedBitmap_decodesSavedPngAndJpegUrisCleanly() {
        val sample = createSamplePhoto(320, 240)
        val pngFile = File(context.cacheDir, "test_decode_sample.png")
        FileOutputStream(pngFile).use { out ->
            assertTrue(sample.compress(Bitmap.CompressFormat.PNG, 100, out))
        }
        val jpgFile = File(context.cacheDir, "test_decode_sample.jpg")
        FileOutputStream(jpgFile).use { out ->
            assertTrue(sample.compress(Bitmap.CompressFormat.JPEG, 92, out))
        }
        sample.recycle()

        val pngRes = TiledBitmapProcessor.decodeBoundedBitmap(context, Uri.fromFile(pngFile), 1440)
        assertTrue("Expected PNG decode success, got: ${pngRes.exceptionOrNull()}", pngRes.isSuccess)
        assertEquals(320, pngRes.getOrThrow().width)
        assertEquals(240, pngRes.getOrThrow().height)
        pngRes.getOrThrow().recycle()

        val jpgRes = TiledBitmapProcessor.decodeBoundedBitmap(context, Uri.fromFile(jpgFile), 160)
        assertTrue("Expected JPEG decode success, got: ${jpgRes.exceptionOrNull()}", jpgRes.isSuccess)
        assertEquals(160, jpgRes.getOrThrow().width)
        jpgRes.getOrThrow().recycle()

        pngFile.delete()
        jpgFile.delete()
    }

    @Test
    fun modelCatalog_allDownloadUrlsAreValidHttpsAndSupportedFormats() {
        AiModelId.entries.forEach { spec ->
            assertTrue("${spec.name} URL must use HTTPS", spec.downloadUrl.startsWith("https://"))
            val u = spec.downloadUrl.lowercase()
            assertTrue(
                "${spec.name} URL should end with .onnx, .tflite, or .zip",
                u.endsWith(".onnx") || u.endsWith(".tflite") || u.endsWith(".zip")
            )
            assertFalse("${spec.name} must not use broken qualcomm/ huggingface path", u.contains("huggingface.co/qualcomm/"))
        }
    }

    @Test
    fun resetAndReload_neverRecycleDisplayedOriginalOrPreviewBitmaps() {
        val vm = AiPhotoStudioViewModel(context, modelRepo, coordinator)
        val firstPhoto = createSamplePhoto(160, 120)
        vm.loadBitmapIntoStudio(firstPhoto, AiToolId.AI_PHOTO_ENHANCE)

        val shownOriginal = vm.uiState.value.originalBitmap!!
        val shownPreview = vm.uiState.value.previewBitmap!!
        assertFalse(shownOriginal.isRecycled)
        assertFalse(shownPreview.isRecycled)

        // Resetting or loading a new photo must never recycle bitmaps that Compose might still draw
        vm.resetToOriginal()
        assertFalse("Original bitmap must not be recycled on reset", shownOriginal.isRecycled)
        assertFalse("Preview bitmap must not be recycled on reset", shownPreview.isRecycled)

        val secondPhoto = createSamplePhoto(128, 128)
        vm.loadBitmapIntoStudio(secondPhoto, AiToolId.AI_PHOTO_FILTERS)
        assertFalse("Previous preview bitmap must not be recycled on reload", shownPreview.isRecycled)
        assertFalse("New preview bitmap must be valid", vm.uiState.value.previewBitmap!!.isRecycled)
    }

    @Test
    fun modelRunnerCooldown_andCapabilityCache_preventRepeatedStalls() {
        val caps1 = modelRepo.inspectHardwareCapabilities()
        val caps2 = modelRepo.inspectHardwareCapabilities()
        assertEquals(caps1, caps2)

        assertFalse(runtimeRunner.isModelCoolingDown(AiModelId.REAL_ESRGAN))
        runtimeRunner.markModelTimedOut(AiModelId.REAL_ESRGAN)
        assertTrue(runtimeRunner.isModelCoolingDown(AiModelId.REAL_ESRGAN))
        assertTrue(runtimeRunner.runOnnxImageModel(AiModelId.REAL_ESRGAN, createSamplePhoto(32, 32)).isFailure)
    }

    @Test
    fun resizeAndExtend_neverRecycleSourceBitmapOnMatchingDimensions() {
        val src = createSamplePhoto(100, 80)
        val resizedSame = AiImageKernels.resizeBitmap(src, 3f / 7f, 1.0f)
        assertFalse("Source bitmap must not be recycled by resizeBitmap", src.isRecycled)
        assertFalse("Resized bitmap must not be recycled", resizedSame.isRecycled)

        val extendedZero = AiImageKernels.extendOrExpandCanvas(src, 0.0f, 0.0f, mirrorTexture = true)
        assertFalse("Source bitmap must not be recycled by extendOrExpandCanvas", src.isRecycled)
        assertFalse("Extended bitmap must not be recycled", extendedZero.isRecycled)

        val shadowsSame = AiImageKernels.removeShadows(src, maskBitmap = src, intensity = 0.6f, highlightGuard = 0.5f)
        assertFalse("Source bitmap must not be recycled by removeShadows", src.isRecycled)
        assertFalse("Shadow-removed bitmap must not be recycled", shadowsSame.isRecycled)

        src.recycle()
    }

    @Test(expected = CancellationException::class)
    fun tiledProcessor_throwsCancellationExceptionImmediatelyWhenCancelled() {
        val src = createSamplePhoto(160, 160)
        try {
            TiledBitmapProcessor.processTiled(
                source = src,
                tileSize = 64,
                overlap = 8,
                scaleFactor = 1,
                isCancelled = { true }
            ) { tile -> tile }
        } finally {
            src.recycle()
        }
    }

    private fun createSamplePhoto(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(90, 145, 220))
        val paint = android.graphics.Paint().apply { color = Color.rgb(240, 110, 90) }
        canvas.drawCircle(w * 0.5f, h * 0.5f, w * 0.25f, paint)
        return bmp
    }
}

