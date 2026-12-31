package com.example.feature.tools.aiphotostudio

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun AiPhotoStudioRootScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AiPhotoStudioViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val modelsState by viewModel.modelsState.collectAsStateWithLifecycle()
    val capabilities by viewModel.hardwareCapabilities.collectAsStateWithLifecycle()
    val accelMode by viewModel.accelerationMode.collectAsStateWithLifecycle()

    var pendingToolAfterPick by remember { mutableStateOf<AiToolId?>(null) }
    var pendingModelImportTarget by remember { mutableStateOf<AiModelId?>(null) }

    val singlePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val target = pendingToolAfterPick
        pendingToolAfterPick = null
        if (uri != null) {
            viewModel.loadImageUri(uri, target)
        }
    }

    val browseImageFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        val target = pendingToolAfterPick
        pendingToolAfterPick = null
        if (uri != null) {
            viewModel.loadImageUri(uri, target)
        }
    }

    val collagePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.loadCollageUris(uris)
        }
    }

    val customBgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.loadCustomBackgroundUri(uri)
        }
    }

    val localModelFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val spec = pendingModelImportTarget
        pendingModelImportTarget = null
        if (uri != null && spec != null) {
            viewModel.importLocalModelFile(spec, uri)
        }
    }

    val legacyWritePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.exportToGallery()
        }
    }

    fun launchBrowseFiles(target: AiToolId? = null) {
        pendingToolAfterPick = target
        runCatching { browseImageFilePicker.launch("image/*") }
    }

    fun launchSinglePhoto(target: AiToolId? = null) {
        pendingToolAfterPick = target
        val launched = runCatching {
            singlePhotoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
            true
        }.getOrDefault(false)
        if (!launched) {
            launchBrowseFiles(target)
        }
    }

    fun requestExportToGallery() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                legacyWritePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        viewModel.exportToGallery()
    }

    BackHandler(enabled = state.destination != StudioDestination.HUB) {
        when (state.destination) {
            StudioDestination.MODEL_MANAGER -> viewModel.openHub()
            StudioDestination.WORKSPACE -> viewModel.openHub()
            StudioDestination.HUB -> onBack()
        }
    }

    AiPhotoStudioTheme(mode = themeMode) {
        when (state.destination) {
            StudioDestination.HUB -> {
                AiPhotoStudioHubScreen(
                    state = state,
                    modelsState = modelsState,
                    capabilities = capabilities,
                    themeMode = themeMode,
                    onBack = onBack,
                    onToggleTheme = viewModel::toggleTheme,
                    onPickPhoto = { launchSinglePhoto(null) },
                    onBrowseFiles = { launchBrowseFiles(null) },
                    onTrySample = { viewModel.loadSampleStudioPhoto() },
                    onPickCollage = {
                        collagePhotoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onOpenTool = { tool ->
                        when {
                            tool == AiToolId.AI_TEXT_TO_IMAGE -> viewModel.openToolFromHub(tool)
                            tool == AiToolId.AI_PHOTO_COLLAGE && state.previewBitmap == null -> {
                                viewModel.openToolFromHub(tool)
                                collagePhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            else -> viewModel.openToolFromHub(tool)
                        }
                    },
                    onOpenWorkspace = { viewModel.openToolFromHub(state.activeTool) },
                    onOpenModelManager = viewModel::openModelManager,
                    onClearMessages = viewModel::clearMessages,
                    modifier = modifier
                )
            }

            StudioDestination.WORKSPACE -> {
                AiPhotoStudioWorkspaceScreen(
                    state = state,
                    themeMode = themeMode,
                    onBackToHub = viewModel::openHub,
                    onToggleTheme = viewModel::toggleTheme,
                    onOpenModelManager = viewModel::openModelManager,
                    onPickPhoto = { launchSinglePhoto(state.activeTool) },
                    onBrowseFiles = { launchBrowseFiles(state.activeTool) },
                    onLoadSample = { viewModel.loadSampleStudioPhoto(state.activeTool) },
                    onPickCollage = {
                        collagePhotoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onPickCustomBackground = {
                        customBgPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onSelectSection = viewModel::selectSection,
                    onSelectTool = viewModel::selectTool,
                    onSelectBottomTab = viewModel::setBottomTab,
                    onIntensityChange = viewModel::setIntensity,
                    onSecondaryParamChange = viewModel::setSecondaryParam,
                    onPromptChange = viewModel::setPromptText,
                    onEraserModeChange = viewModel::setEraserMode,
                    onAddStroke = viewModel::addBrushStroke,
                    onClearStrokes = viewModel::clearMaskStrokes,
                    onApplyTool = viewModel::applyActiveTool,
                    onCancelProcessing = viewModel::cancelActiveProcessing,
                    onUndo = viewModel::undo,
                    onRedo = viewModel::redo,
                    onToggleCompare = viewModel::toggleCompare,
                    onCompareSplitChange = viewModel::setCompareSplit,
                    onResetOriginal = viewModel::resetToOriginal,
                    onSelectLayer = viewModel::selectLayer,
                    onAddTextLayer = viewModel::addTextLayer,
                    onAddBackdropColor = viewModel::addSolidBackdropLayer,
                    onToggleLayerVisibility = viewModel::toggleLayerVisibility,
                    onToggleLayerLock = viewModel::toggleLayerLock,
                    onUpdateLayerOpacity = viewModel::updateLayerOpacity,
                    onUpdateLayerBlendMode = viewModel::updateLayerBlendMode,
                    onMoveLayerOrder = viewModel::moveLayerOrder,
                    onDeleteLayer = viewModel::deleteLayer,
                    onCropAspect = viewModel::updateCropAspect,
                    onRotate90 = viewModel::rotate90,
                    onFlipH = viewModel::flipHorizontal,
                    onFlipV = viewModel::flipVertical,
                    onStraightenChange = viewModel::setStraightenDegrees,
                    onCommitCrop = viewModel::commitCropTransform,
                    onExportConfigChange = viewModel::setExportConfig,
                    onExportToGallery = ::requestExportToGallery,
                    onClearMessages = viewModel::clearMessages,
                    modifier = modifier
                )
            }

            StudioDestination.MODEL_MANAGER -> {
                AiModelManagerScreen(
                    modelsState = modelsState,
                    capabilities = capabilities,
                    accelerationMode = accelMode,
                    hasActivePhoto = state.previewBitmap != null,
                    onBack = viewModel::openHub,
                    onOpenHub = viewModel::openHub,
                    onOpenWorkspace = { viewModel.openToolFromHub(state.activeTool) },
                    onSetAccelerationMode = viewModel::setAccelerationMode,
                    onDownloadOrUpdate = viewModel::downloadModel,
                    onDownloadLitePack = viewModel::downloadEssentialLitePack,
                    onCancelDownload = viewModel::cancelModelDownload,
                    onDeleteModel = viewModel::deleteModel,
                    onImportLocalModel = { spec ->
                        pendingModelImportTarget = spec
                        localModelFilePicker.launch(arrayOf("application/octet-stream", "*/*"))
                    },
                    onCheckUpdates = viewModel::checkModelUpdates,
                    modifier = modifier
                )
            }
        }
    }
}
