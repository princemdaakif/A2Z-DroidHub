package com.example.feature.tools.aiphotostudio

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HistorySnapshot(
    val layers: List<StudioLayer>,
    val activeLayerId: String?,
    val cropState: CropTransformState,
    val label: String
)

data class WorkspaceUiState(
    val destination: StudioDestination = StudioDestination.HUB,
    val selectedSection: AiStudioSection = AiStudioSection.AI_PHOTO_SHOP,
    val activeTool: AiToolId = AiToolId.AI_PHOTO_ENHANCE,
    val bottomTab: WorkspaceBottomTab = WorkspaceBottomTab.TOOLS,
    val originalBitmap: Bitmap? = null,
    val previewBitmap: Bitmap? = null,
    val layers: List<StudioLayer> = emptyList(),
    val activeLayerId: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val intensity: Float = AiToolId.AI_PHOTO_ENHANCE.defaultIntensity,
    val secondaryParam: Float = AiToolId.AI_PHOTO_ENHANCE.defaultSecondaryParam,
    val maskStrokes: List<BrushStroke> = emptyList(),
    val brushRadiusNorm: Float = 0.038f,
    val isEraserMode: Boolean = false,
    val promptText: String = "",
    val cropState: CropTransformState = CropTransformState(),
    val compareEnabled: Boolean = false,
    val compareSplitFraction: Float = 0.5f,
    val isProcessing: Boolean = false,
    val processingProgress: Float = 0f,
    val processingStatus: String = "",
    val activeEngineLabel: String = "Ready",
    val lastResultNote: String? = null,
    val errorMessage: String? = null,
    val exportFormat: ExportFormat = ExportFormat.JPEG,
    val exportQuality: Int = 92,
    val exportScale: Float = 1f,
    val estimatedExportKb: Long? = null,
    val savedGalleryMessage: String? = null,
    val collagePhotosCount: Int = 0
)

@HiltViewModel
class AiPhotoStudioViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelRepository: AiModelManagerRepository,
    private val coordinator: AiPhotoInferenceCoordinator
) : ViewModel() {

    val themeMode: StateFlow<AiStudioThemeMode> = modelRepository.themeMode
    val modelsState: StateFlow<Map<AiModelId, AiModelState>> = modelRepository.modelsState
    val hardwareCapabilities: StateFlow<HardwareCapabilities> = modelRepository.hardwareCapabilities
    val accelerationMode: StateFlow<AccelerationMode> = modelRepository.accelerationMode

    private val _uiState = MutableStateFlow(WorkspaceUiState())
    val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

    private val bitmapStore = ConcurrentHashMap<String, Bitmap>()
    private val extraCollageBitmaps = mutableListOf<Bitmap>()
    private var customBgBitmap: Bitmap? = null

    private val undoStack = ArrayDeque<HistorySnapshot>()
    private val redoStack = ArrayDeque<HistorySnapshot>()
    private val maxHistoryDepth = 12

    private var activeJob: Job? = null
    private var recompositeJob: Job? = null
    private var estimateJob: Job? = null
    private var customBgJob: Job? = null
    private var exportJob: Job? = null

    fun toggleTheme() {
        modelRepository.toggleThemeMode()
    }

    fun setAccelerationMode(mode: AccelerationMode) {
        modelRepository.setAccelerationMode(mode)
    }

    fun openHub() {
        _uiState.update { it.copy(destination = StudioDestination.HUB) }
    }

    fun openModelManager() {
        _uiState.update { it.copy(destination = StudioDestination.MODEL_MANAGER) }
        viewModelScope.launch(Dispatchers.IO) {
            modelRepository.refreshInstalledModels()
        }
    }

    fun openToolFromHub(tool: AiToolId) {
        selectTool(tool)
        _uiState.update {
            it.copy(
                destination = StudioDestination.WORKSPACE,
                selectedSection = tool.section,
                bottomTab = WorkspaceBottomTab.TOOLS
            )
        }
    }

    fun selectSection(section: AiStudioSection) {
        if (section == AiStudioSection.AI_MODEL_MANAGER) {
            openModelManager()
            return
        }
        val firstTool = AiToolId.forSection(section).firstOrNull() ?: AiToolId.AI_PHOTO_ENHANCE
        _uiState.update { it.copy(selectedSection = section) }
        selectTool(firstTool)
    }

    fun selectTool(tool: AiToolId) {
        val brushFrac = if (tool.requiresMaskBrush && tool.secondaryParamLabel == "Brush Size") {
            (0.015f + tool.defaultSecondaryParam * 0.06f).coerceIn(0.012f, 0.085f)
        } else _uiState.value.brushRadiusNorm

        _uiState.update {
            it.copy(
                activeTool = tool,
                selectedSection = tool.section,
                intensity = tool.defaultIntensity,
                secondaryParam = tool.defaultSecondaryParam,
                brushRadiusNorm = brushFrac,
                maskStrokes = if (tool.requiresMaskBrush) it.maskStrokes else emptyList(),
                bottomTab = WorkspaceBottomTab.TOOLS,
                errorMessage = null
            )
        }
    }

    fun setBottomTab(tab: WorkspaceBottomTab) {
        _uiState.update {
            it.copy(
                bottomTab = tab,
                compareEnabled = tab == WorkspaceBottomTab.COMPARE || (it.compareEnabled && tab == WorkspaceBottomTab.TOOLS)
            )
        }
        if (tab == WorkspaceBottomTab.EXPORT) {
            refreshExportSizeEstimate()
        }
    }

    fun setIntensity(value: Float) {
        _uiState.update { it.copy(intensity = value.coerceIn(0f, 1f)) }
    }

    fun setSecondaryParam(value: Float) {
        val v = value.coerceIn(0f, 1f)
        val cur = _uiState.value
        val nextBrush = if (cur.activeTool.requiresMaskBrush && cur.activeTool.secondaryParamLabel == "Brush Size") {
            (0.012f + v * 0.07f).coerceIn(0.012f, 0.085f)
        } else cur.brushRadiusNorm
        _uiState.update { it.copy(secondaryParam = v, brushRadiusNorm = nextBrush) }
    }

    fun setEraserMode(enabled: Boolean) {
        _uiState.update { it.copy(isEraserMode = enabled) }
    }

    fun setPromptText(text: String) {
        _uiState.update { it.copy(promptText = text) }
    }

    fun toggleCompare() {
        _uiState.update { it.copy(compareEnabled = !it.compareEnabled) }
    }

    fun setCompareSplit(fraction: Float) {
        _uiState.update { it.copy(compareSplitFraction = fraction.coerceIn(0.05f, 0.95f)) }
    }

    fun addBrushStroke(stroke: BrushStroke) {
        if (stroke.points.isEmpty()) return
        _uiState.update { it.copy(maskStrokes = it.maskStrokes + stroke) }
    }

    fun clearMaskStrokes() {
        _uiState.update { it.copy(maskStrokes = emptyList()) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, savedGalleryMessage = null) }
    }

    fun loadImageUri(uri: Uri, targetTool: AiToolId? = null) {
        activeJob?.cancel()
        recompositeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessing = true,
                    processingProgress = 0.12f,
                    processingStatus = "Opening photo...",
                    errorMessage = null
                )
            }
            val decodedRes = withContext(Dispatchers.IO) {
                val caps = modelRepository.inspectHardwareCapabilities()
                ensureActive()
                withContext(Dispatchers.Main.immediate) {
                    _uiState.update {
                        it.copy(
                            processingProgress = 0.45f,
                            processingStatus = "Decoding & optimizing size..."
                        )
                    }
                }
                TiledBitmapProcessor.decodeBoundedBitmap(context, uri, caps.recommendedMaxPreviewPx)
            }
            ensureActive()
            decodedRes.onSuccess { bmp ->
                _uiState.update {
                    it.copy(
                        processingProgress = 0.85f,
                        processingStatus = "Preparing studio canvas..."
                    )
                }
                loadBitmapIntoStudio(bmp, targetTool)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = 0f,
                        processingStatus = "",
                        errorMessage = err.message ?: "Unable to open selected image"
                    )
                }
            }
        }
    }

    fun loadBitmapIntoStudio(bitmap: Bitmap, targetTool: AiToolId? = null) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        activeJob?.cancel()
        recompositeJob?.cancel()
        estimateJob?.cancel()
        exportJob?.cancel()
        clearAllStoredBitmaps()
        undoStack.clear()
        redoStack.clear()

        // Ensure original and base layer are immutable ARGB_8888 bitmaps never recycled while referenced by Compose.
        val origCopy = if (bitmap.config == Bitmap.Config.ARGB_8888 && !bitmap.isMutable) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return
        }
        val baseKey = newKey()
        bitmapStore[baseKey] = origCopy

        val baseLayer = StudioLayer(
            name = "Photo Base",
            type = LayerType.IMAGE,
            bitmapKey = baseKey
        )
        val chosenTool = targetTool ?: _uiState.value.activeTool
        _uiState.update {
            it.copy(
                destination = StudioDestination.WORKSPACE,
                activeTool = chosenTool,
                selectedSection = chosenTool.section,
                originalBitmap = origCopy,
                previewBitmap = origCopy,
                layers = listOf(baseLayer),
                activeLayerId = baseLayer.id,
                canUndo = false,
                canRedo = false,
                maskStrokes = emptyList(),
                cropState = CropTransformState(),
                isProcessing = false,
                processingProgress = 0f,
                processingStatus = "",
                activeEngineLabel = "Original Photo (${origCopy.width}x${origCopy.height})",
                lastResultNote = "Non-destructive editing active"
            )
        }
    }

    fun loadSampleStudioPhoto(targetTool: AiToolId? = null) {
        val sample = AiImageKernels.generateProceduralFromPrompt(
            prompt = "Neon sunset mountains portrait",
            width = 960,
            height = 720,
            detailIntensity = 0.8f,
            seedOffset = 0.35f
        )
        // Overlay a clean studio portrait/emblem silhouette in center foreground for cutout & enhance tools
        val mutableSample = sample.copy(Bitmap.Config.ARGB_8888, true)
        sample.recycle()
        val canvas = android.graphics.Canvas(mutableSample)
        val haloPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 255, 224, 178)
        }
        canvas.drawCircle(480f, 340f, 155f, haloPaint)
        val fgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(38, 44, 72)
        }
        canvas.drawCircle(480f, 275f, 76f, fgPaint)
        canvas.drawOval(345f, 365f, 615f, 670f, fgPaint)
        val accentPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 64, 129)
        }
        canvas.drawCircle(480f, 275f, 24f, accentPaint)

        loadBitmapIntoStudio(mutableSample, targetTool)
        if (mutableSample !== _uiState.value.originalBitmap && !mutableSample.isRecycled) {
            mutableSample.recycle()
        }
        _uiState.update { it.copy(lastResultNote = "Sample studio canvas loaded") }
    }

    fun loadCollageUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        activeJob?.cancel()
        recompositeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isProcessing = true, processingProgress = 0.15f, processingStatus = "Loading collage photos...")
            }
            val limited = uris.take(4)
            val loaded = withContext(Dispatchers.IO) {
                limited.mapIndexedNotNull { idx, u ->
                    ensureActive()
                    val bmp = TiledBitmapProcessor.decodeBoundedBitmap(context, u, 960).getOrNull()
                    ensureActive()
                    val pct = 0.20f + ((idx + 1).toFloat() / limited.size.toFloat()) * 0.60f
                    withContext(Dispatchers.Main.immediate) {
                        _uiState.update { s ->
                            s.copy(
                                processingProgress = pct,
                                processingStatus = "Decoded ${idx + 1}/${limited.size} photos..."
                            )
                        }
                    }
                    bmp
                }
            }
            ensureActive()
            if (loaded.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = 0f,
                        processingStatus = "",
                        errorMessage = "Failed to decode collage images"
                    )
                }
                return@launch
            }
            extraCollageBitmaps.clear()
            if (loaded.size > 1) extraCollageBitmaps.addAll(loaded.drop(1))
            loadBitmapIntoStudio(loaded.first(), AiToolId.AI_PHOTO_COLLAGE)
            _uiState.update { it.copy(collagePhotosCount = loaded.size) }
            applyActiveTool()
        }
    }

    fun loadCustomBackgroundUri(uri: Uri) {
        customBgJob?.cancel()
        customBgJob = viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                TiledBitmapProcessor.decodeBoundedBitmap(context, uri, 1280).getOrNull()
            }
            ensureActive()
            if (bmp == null || bmp.isRecycled) {
                _uiState.update { it.copy(errorMessage = "Could not load custom background image") }
                return@launch
            }
            customBgBitmap = bmp
            applyActiveTool()
        }
    }

    fun applyActiveTool() {
        val state = _uiState.value
        val tool = state.activeTool
        val baseInput = (state.previewBitmap ?: state.originalBitmap)?.takeUnless { it.isRecycled }

        if (baseInput == null && tool != AiToolId.AI_TEXT_TO_IMAGE) {
            _uiState.update { it.copy(errorMessage = "Pick a photo first or use AI Text to Image") }
            return
        }

        val collageSnapshot = extraCollageBitmaps.filterNot { it.isRecycled }
        val customBgSnapshot = customBgBitmap?.takeUnless { it.isRecycled }

        activeJob?.cancel()
        recompositeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessing = true,
                    processingProgress = 0.05f,
                    processingStatus = "Running ${tool.displayName}...",
                    errorMessage = null
                )
            }
            val tempInput = if (baseInput == null) Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888) else null
            try {
                val safeInput = baseInput ?: tempInput!!
                val progressLock = Any()
                var lastReportedPct = -1
                var lastReportedMsg = ""
                val result = coordinator.executeTool(
                    tool = tool,
                    source = safeInput,
                    intensity = state.intensity,
                    secondaryParam = state.secondaryParam,
                    maskStrokes = state.maskStrokes,
                    prompt = state.promptText,
                    extraBitmaps = collageSnapshot,
                    customBackground = customBgSnapshot,
                    exportFormat = state.exportFormat,
                    onProgress = { prog, msg ->
                        if (!isActive) return@executeTool
                        val clamped = prog.coerceIn(0f, 1f)
                        val pct = (clamped * 100f).roundToInt()
                        val shouldEmit = synchronized(progressLock) {
                            if (pct >= lastReportedPct + 2 || pct == 100 || msg != lastReportedMsg) {
                                lastReportedPct = maxOf(lastReportedPct, pct)
                                lastReportedMsg = msg
                                true
                            } else false
                        }
                        if (shouldEmit) {
                            _uiState.update { s ->
                                s.copy(processingProgress = maxOf(s.processingProgress, clamped), processingStatus = msg)
                            }
                        }
                    }
                )

                ensureActive()

                pushUndoSnapshot("${tool.shortLabel}")
                val newKey = newKey()
                bitmapStore[newKey] = result.bitmap

                val curState = _uiState.value
                val newLayers = if (tool == AiToolId.AI_STICKER_MAKER) {
                    curState.layers + StudioLayer(
                        name = "Sticker Cutout",
                        type = LayerType.STICKER,
                        bitmapKey = newKey,
                        scale = 0.85f
                    )
                } else {
                    val activeId = curState.activeLayerId
                    val target = curState.layers.indexOfFirst { it.id == activeId && it.type == LayerType.IMAGE && !it.locked }
                    if (target >= 0) {
                        curState.layers.toMutableList().apply {
                            this[target] = this[target].copy(bitmapKey = newKey, name = "${tool.shortLabel}")
                        }
                    } else {
                        curState.layers + StudioLayer(
                            name = tool.shortLabel,
                            type = LayerType.IMAGE,
                            bitmapKey = newKey
                        )
                    }
                }

                val singleDirectLayer = newLayers.size == 1 &&
                    newLayers[0].visible &&
                    newLayers[0].type == LayerType.IMAGE &&
                    newLayers[0].opacity >= 0.995f &&
                    newLayers[0].blendMode == LayerBlendMode.NORMAL &&
                    newLayers[0].offsetX == 0f && newLayers[0].offsetY == 0f &&
                    newLayers[0].scale == 1f && newLayers[0].rotationDeg == 0f &&
                    newLayers[0].bitmapKey == newKey

                val composite = if (singleDirectLayer) {
                    result.bitmap
                } else {
                    val storeSnapshot = HashMap(bitmapStore)
                    withContext(Dispatchers.Default) {
                        coordinator.compositeLayers(
                            layers = newLayers,
                            layerBitmaps = storeSnapshot,
                            canvasWidth = result.bitmap.width,
                            canvasHeight = result.bitmap.height
                        )
                    }
                }

                ensureActive()
                pruneUnreferencedBitmaps(newLayers)

                _uiState.update {
                    it.copy(
                        originalBitmap = it.originalBitmap?.takeUnless { b -> b.isRecycled } ?: result.bitmap,
                        previewBitmap = composite,
                        layers = newLayers,
                        activeLayerId = newLayers.lastOrNull()?.id,
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = redoStack.isNotEmpty(),
                        maskStrokes = emptyList(),
                        isProcessing = false,
                        processingProgress = 1f,
                        processingStatus = "",
                        activeEngineLabel = result.engineUsed,
                        lastResultNote = result.summaryNote,
                        estimatedExportKb = result.compressedBytes?.div(1024L) ?: it.estimatedExportKb
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = 0f,
                        processingStatus = "",
                        lastResultNote = "Processing cancelled"
                    )
                }
            } catch (oom: OutOfMemoryError) {
                System.gc()
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = 0f,
                        processingStatus = "",
                        errorMessage = "Device memory low — switch to CPU Safe Mode or lower output scale"
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = 0f,
                        processingStatus = "",
                        errorMessage = t.message ?: "Processing failed"
                    )
                }
            } finally {
                if (tempInput != null && !tempInput.isRecycled) {
                    val displayedOrig = _uiState.value.originalBitmap
                    val displayedPrev = _uiState.value.previewBitmap
                    if (tempInput !== displayedOrig && tempInput !== displayedPrev) {
                        tempInput.recycle()
                    }
                }
            }
        }
    }

    fun cancelActiveProcessing() {
        activeJob?.cancel()
        recompositeJob?.cancel()
        _uiState.update {
            it.copy(isProcessing = false, processingProgress = 0f, processingStatus = "", lastResultNote = "Cancelled")
        }
    }

    // --- Crop & Rotate ---
    fun updateCropAspect(preset: AspectRatioPreset) {
        val ratio = preset.ratio
        if (ratio == null) {
            _uiState.update { it.copy(cropState = it.cropState.copy(aspectPreset = preset, leftNorm = 0f, topNorm = 0f, rightNorm = 1f, bottomNorm = 1f)) }
            return
        }
        val bmp = _uiState.value.previewBitmap?.takeUnless { it.isRecycled || it.width <= 0 || it.height <= 0 } ?: return
        val curRatio = bmp.width.toFloat() / bmp.height.toFloat()
        val (wFrac, hFrac) = if (ratio > curRatio) {
            1f to (curRatio / ratio).coerceIn(0.15f, 1f)
        } else {
            (ratio / curRatio).coerceIn(0.15f, 1f) to 1f
        }
        val l = (1f - wFrac) * 0.5f
        val t = (1f - hFrac) * 0.5f
        _uiState.update {
            it.copy(
                cropState = it.cropState.copy(
                    aspectPreset = preset,
                    leftNorm = l,
                    topNorm = t,
                    rightNorm = l + wFrac,
                    bottomNorm = t + hFrac
                )
            )
        }
    }

    fun rotate90() {
        _uiState.update {
            val next = (it.cropState.rotationQuarterTurns + 1) % 4
            it.copy(cropState = it.cropState.copy(rotationQuarterTurns = next))
        }
    }

    fun flipHorizontal() {
        _uiState.update { it.copy(cropState = it.cropState.copy(flipHorizontal = !it.cropState.flipHorizontal)) }
    }

    fun flipVertical() {
        _uiState.update { it.copy(cropState = it.cropState.copy(flipVertical = !it.cropState.flipVertical)) }
    }

    fun setStraightenDegrees(deg: Float) {
        _uiState.update { it.copy(cropState = it.cropState.copy(straightenDegrees = deg.coerceIn(-45f, 45f))) }
    }

    fun commitCropTransform() {
        val cur = _uiState.value
        val src = cur.previewBitmap?.takeUnless { it.isRecycled } ?: return
        activeJob?.cancel()
        recompositeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessing = true,
                    processingProgress = 0.25f,
                    processingStatus = "Applying crop & rotation..."
                )
            }
            try {
                val cropped = withContext(Dispatchers.Default) {
                    if (src.isRecycled) return@withContext null
                    AiImageKernels.applyCropAndRotate(src, cur.cropState)
                }
                ensureActive()
                if (cropped == null || cropped.isRecycled) {
                    _uiState.update {
                        it.copy(
                            isProcessing = false,
                            processingProgress = 0f,
                            processingStatus = "",
                            errorMessage = "Source image was unavailable for crop"
                        )
                    }
                    return@launch
                }
                pushUndoSnapshot("Crop & Rotate")
                val newKey = newKey()
                bitmapStore[newKey] = cropped
                val nextLayers = listOf(StudioLayer(name = "Cropped Canvas", type = LayerType.IMAGE, bitmapKey = newKey))
                pruneUnreferencedBitmaps(nextLayers)
                _uiState.update {
                    it.copy(
                        previewBitmap = cropped,
                        layers = nextLayers,
                        activeLayerId = nextLayers.first().id,
                        cropState = CropTransformState(),
                        canUndo = undoStack.isNotEmpty(),
                        canRedo = redoStack.isNotEmpty(),
                        isProcessing = false,
                        processingProgress = 1f,
                        processingStatus = "",
                        lastResultNote = "Cropped to ${cropped.width}x${cropped.height}",
                        bottomTab = WorkspaceBottomTab.TOOLS
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = 0f,
                        processingStatus = "",
                        lastResultNote = "Crop cancelled"
                    )
                }
            }
        }
    }

    // --- Layer Management ---
    fun selectLayer(layerId: String) {
        _uiState.update { it.copy(activeLayerId = layerId) }
    }

    fun addTextLayer(text: String, colorArgb: Int = 0xFFFFFFFF.toInt()) {
        if (text.isBlank()) return
        pushUndoSnapshot("Add Text Layer")
        val layer = StudioLayer(
            name = "Text: ${text.take(14)}",
            type = LayerType.TEXT,
            textContent = text,
            textColorArgb = colorArgb
        )
        updateLayersAndRecomposite(_uiState.value.layers + layer, layer.id)
    }

    fun addSolidBackdropLayer(colorArgb: Int) {
        pushUndoSnapshot("Backdrop Layer")
        val layer = StudioLayer(
            name = "Backdrop Color",
            type = LayerType.BACKGROUND,
            solidColorArgb = colorArgb
        )
        updateLayersAndRecomposite(listOf(layer) + _uiState.value.layers, layer.id)
    }

    fun toggleLayerVisibility(layerId: String) {
        pushUndoSnapshot("Layer Visibility")
        val next = _uiState.value.layers.map { if (it.id == layerId) it.copy(visible = !it.visible) else it }
        updateLayersAndRecomposite(next)
    }

    fun toggleLayerLock(layerId: String) {
        val next = _uiState.value.layers.map { if (it.id == layerId) it.copy(locked = !it.locked) else it }
        _uiState.update { it.copy(layers = next) }
    }

    fun updateLayerOpacity(layerId: String, opacity: Float) {
        val next = _uiState.value.layers.map { if (it.id == layerId) it.copy(opacity = opacity.coerceIn(0f, 1f)) else it }
        updateLayersAndRecomposite(next)
    }

    fun updateLayerBlendMode(layerId: String, blendMode: LayerBlendMode) {
        pushUndoSnapshot("Blend Mode")
        val next = _uiState.value.layers.map { if (it.id == layerId) it.copy(blendMode = blendMode) else it }
        updateLayersAndRecomposite(next)
    }

    fun moveLayerOrder(layerId: String, delta: Int) {
        val list = _uiState.value.layers.toMutableList()
        val idx = list.indexOfFirst { it.id == layerId }
        val target = idx + delta
        if (idx < 0 || target !in list.indices) return
        pushUndoSnapshot("Reorder Layer")
        val item = list.removeAt(idx)
        list.add(target, item)
        updateLayersAndRecomposite(list)
    }

    fun deleteLayer(layerId: String) {
        val list = _uiState.value.layers
        if (list.size <= 1) return
        pushUndoSnapshot("Delete Layer")
        val next = list.filterNot { it.id == layerId }
        updateLayersAndRecomposite(next, next.lastOrNull()?.id)
    }

    private fun updateLayersAndRecomposite(nextLayers: List<StudioLayer>, newActiveId: String? = null) {
        val cur = _uiState.value
        val baseW = cur.previewBitmap?.takeUnless { it.isRecycled }?.width
            ?: cur.originalBitmap?.takeUnless { it.isRecycled }?.width ?: 1024
        val baseH = cur.previewBitmap?.takeUnless { it.isRecycled }?.height
            ?: cur.originalBitmap?.takeUnless { it.isRecycled }?.height ?: 1024
        _uiState.update {
            it.copy(
                layers = nextLayers,
                activeLayerId = newActiveId ?: it.activeLayerId,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty()
            )
        }
        val storeSnapshot = HashMap(bitmapStore)
        recompositeJob?.cancel()
        recompositeJob = viewModelScope.launch {
            val composite = withContext(Dispatchers.Default) {
                ensureActive()
                coordinator.compositeLayers(nextLayers, storeSnapshot, baseW, baseH)
            }
            ensureActive()
            _uiState.update { it.copy(previewBitmap = composite) }
        }
    }

    // --- Non-Destructive Undo / Redo / Reset ---
    private fun pushUndoSnapshot(label: String) {
        val s = _uiState.value
        undoStack.addLast(
            HistorySnapshot(
                layers = s.layers,
                activeLayerId = s.activeLayerId,
                cropState = s.cropState,
                label = label
            )
        )
        while (undoStack.size > maxHistoryDepth) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo() {
        val snap = undoStack.removeLastOrNull() ?: return
        val cur = _uiState.value
        redoStack.addLast(
            HistorySnapshot(cur.layers, cur.activeLayerId, cur.cropState, "Redo")
        )
        val firstBmp = snap.layers.firstNotNullOfOrNull { it.bitmapKey?.let(bitmapStore::get)?.takeUnless(Bitmap::isRecycled) }
        val w = firstBmp?.width ?: cur.originalBitmap?.takeUnless { it.isRecycled }?.width ?: 1024
        val h = firstBmp?.height ?: cur.originalBitmap?.takeUnless { it.isRecycled }?.height ?: 1024
        _uiState.update {
            it.copy(
                layers = snap.layers,
                activeLayerId = snap.activeLayerId,
                cropState = snap.cropState,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                lastResultNote = "Undid ${snap.label}"
            )
        }
        val storeSnapshot = HashMap(bitmapStore)
        recompositeJob?.cancel()
        recompositeJob = viewModelScope.launch {
            val composite = withContext(Dispatchers.Default) {
                ensureActive()
                coordinator.compositeLayers(snap.layers, storeSnapshot, w, h)
            }
            ensureActive()
            _uiState.update { it.copy(previewBitmap = composite) }
        }
    }

    fun redo() {
        val snap = redoStack.removeLastOrNull() ?: return
        val cur = _uiState.value
        undoStack.addLast(
            HistorySnapshot(cur.layers, cur.activeLayerId, cur.cropState, "Undo")
        )
        val firstBmp = snap.layers.firstNotNullOfOrNull { it.bitmapKey?.let(bitmapStore::get)?.takeUnless(Bitmap::isRecycled) }
        val w = firstBmp?.width ?: cur.originalBitmap?.takeUnless { it.isRecycled }?.width ?: 1024
        val h = firstBmp?.height ?: cur.originalBitmap?.takeUnless { it.isRecycled }?.height ?: 1024
        _uiState.update {
            it.copy(
                layers = snap.layers,
                activeLayerId = snap.activeLayerId,
                cropState = snap.cropState,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                lastResultNote = "Redid edit"
            )
        }
        val storeSnapshot = HashMap(bitmapStore)
        recompositeJob?.cancel()
        recompositeJob = viewModelScope.launch {
            val composite = withContext(Dispatchers.Default) {
                ensureActive()
                coordinator.compositeLayers(snap.layers, storeSnapshot, w, h)
            }
            ensureActive()
            _uiState.update { it.copy(previewBitmap = composite) }
        }
    }

    fun resetToOriginal() {
        val orig = _uiState.value.originalBitmap?.takeUnless { it.isRecycled } ?: return
        loadBitmapIntoStudio(orig, _uiState.value.activeTool)
    }

    // --- Export & Gallery Save (PNG, JPG, WebP) ---
    fun setExportConfig(format: ExportFormat? = null, quality: Int? = null, scale: Float? = null) {
        _uiState.update {
            it.copy(
                exportFormat = format ?: it.exportFormat,
                exportQuality = (quality ?: it.exportQuality).coerceIn(20, 100),
                exportScale = (scale ?: it.exportScale).coerceIn(0.5f, 2.0f)
            )
        }
        refreshExportSizeEstimate()
    }

    fun refreshExportSizeEstimate() {
        val bmp = _uiState.value.previewBitmap?.takeUnless { it.isRecycled } ?: return
        val fmt = _uiState.value.exportFormat
        val q = _uiState.value.exportQuality
        estimateJob?.cancel()
        estimateJob = viewModelScope.launch(Dispatchers.Default) {
            val sizeKb = runCatching {
                if (bmp.isRecycled) return@launch
                ensureActive()
                val baos = ByteArrayOutputStream()
                bmp.compress(toCompressFormat(fmt), q, baos)
                (baos.size() / 1024L).coerceAtLeast(1L)
            }.getOrNull() ?: return@launch
            ensureActive()
            _uiState.update { it.copy(estimatedExportKb = sizeKb) }
        }
    }

    fun exportToGallery() {
        val cur = _uiState.value
        val src = cur.previewBitmap?.takeUnless { it.isRecycled } ?: return
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessing = true,
                    processingProgress = 0.25f,
                    processingStatus = "Exporting ${cur.exportFormat.extension.uppercase()}..."
                )
            }
            val result = withContext(Dispatchers.IO) {
                var outBmp: Bitmap? = null
                try {
                    ensureActive()
                    if (src.isRecycled) throw IllegalStateException("Source image unavailable")
                    outBmp = if (cur.exportScale != 1f) {
                        val tw = (src.width * cur.exportScale).roundToInt().coerceIn(64, 4096)
                        val th = (src.height * cur.exportScale).roundToInt().coerceIn(64, 4096)
                        Bitmap.createScaledBitmap(src, tw, th, true)
                    } else src

                    val fileName = "AIPS_${System.currentTimeMillis()}.${cur.exportFormat.extension}"
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, cur.exportFormat.mimeType)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            put(
                                MediaStore.Images.Media.RELATIVE_PATH,
                                "${Environment.DIRECTORY_PICTURES}/AI Photo Studio"
                            )
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                    }

                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: throw IllegalStateException("MediaStore failed to allocate image entry")

                    ensureActive()
                    resolver.openOutputStream(uri)?.use { outStream ->
                        val ok = outBmp.compress(toCompressFormat(cur.exportFormat), cur.exportQuality, outStream)
                        if (!ok) throw IllegalStateException("Bitmap compression failed")
                    } ?: throw IllegalStateException("Cannot write exported image")

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    }

                    Result.success(fileName)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Result.failure(t)
                } finally {
                    val temp = outBmp
                    if (temp != null && temp !== src && !temp.isRecycled) {
                        temp.recycle()
                    }
                }
            }
            ensureActive()
            result.onSuccess { name ->
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = 1f,
                        processingStatus = "",
                        savedGalleryMessage = "Saved $name to Pictures/AI Photo Studio"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = 0f,
                        processingStatus = "",
                        errorMessage = err.message ?: "Export failed"
                    )
                }
            }
        }
    }

    // --- Model Manager actions ---
    fun downloadModel(spec: AiModelId) = modelRepository.downloadOrUpdateModel(spec)
    fun downloadEssentialLitePack() = modelRepository.downloadEssentialLitePack()
    fun cancelModelDownload(spec: AiModelId) = modelRepository.cancelDownload(spec)
    fun deleteModel(spec: AiModelId) { modelRepository.deleteModel(spec) }
    fun checkModelUpdates() {
        viewModelScope.launch {
            val res = modelRepository.checkForModelUpdates()
            res.onSuccess { count ->
                _uiState.update {
                    it.copy(
                        savedGalleryMessage = if (count > 0) "$count model update(s) available" else "All installed models are up to date"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Update check failed") }
            }
        }
    }

    fun importLocalModelFile(spec: AiModelId, uri: Uri) {
        viewModelScope.launch {
            val res = modelRepository.importLocalModel(spec, uri)
            res.onSuccess {
                _uiState.update { it.copy(savedGalleryMessage = "Imported ${spec.displayName} locally") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Model import failed") }
            }
        }
    }

    private fun toCompressFormat(fmt: ExportFormat): Bitmap.CompressFormat = when (fmt) {
        ExportFormat.PNG -> Bitmap.CompressFormat.PNG
        ExportFormat.JPEG -> Bitmap.CompressFormat.JPEG
        ExportFormat.WEBP -> if (Build.VERSION.SDK_INT >= 30) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
    }

    private fun newKey(): String = UUID.randomUUID().toString()

    private fun pruneUnreferencedBitmaps(currentLayers: List<StudioLayer>) {
        val keep = HashSet<String>()
        currentLayers.forEach { l -> l.bitmapKey?.let(keep::add) }
        undoStack.forEach { snap -> snap.layers.forEach { l -> l.bitmapKey?.let(keep::add) } }
        redoStack.forEach { snap -> snap.layers.forEach { l -> l.bitmapKey?.let(keep::add) } }
        bitmapStore.keys.toList().forEach { key ->
            if (key !in keep) {
                bitmapStore.remove(key)
            }
        }
    }

    private fun clearAllStoredBitmaps() {
        // Drop references without calling recycle(): Android 8+ native GC frees pixel buffers safely
        // with zero risk of "Canvas: trying to use a recycled bitmap" during Compose transitions.
        bitmapStore.clear()
    }

    override fun onCleared() {
        activeJob?.cancel()
        recompositeJob?.cancel()
        estimateJob?.cancel()
        customBgJob?.cancel()
        exportJob?.cancel()
        clearAllStoredBitmaps()
        extraCollageBitmaps.clear()
        customBgBitmap = null
        super.onCleared()
    }
}
