package com.example.feature.tools.multiboot

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.LocalDroidHubColors

@Composable
fun MultibootUsbScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MultibootViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalDroidHubColors.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var menuExpanded by remember { mutableStateOf(false) }
    var showAddIsoChoiceSheet by remember { mutableStateOf(false) }

    val isoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.copyPickedIsoToUsb(uri)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Proceed regardless; foreground notification is best-effort on denied permission */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(state.errorMessage, state.infoMessage) {
        val msg = state.errorMessage ?: state.infoMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    BackHandler(enabled = state.step != MultibootStep.SETUP && state.step != MultibootStep.MY_ISOS) {
        viewModel.handleBack()
    }

    val primaryButtonBg = if (palette.isDark) palette.navSelected else palette.heroCard
    val primaryButtonText = if (palette.isDark) palette.background else Color.White

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .imePadding(),
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            MultibootTopBar(
                title = if (state.step == MultibootStep.GET_ISO) "Get ISO" else stringResource(R.string.title_multiboot_usb),
                showOverflow = state.step != MultibootStep.GET_ISO,
                menuExpanded = menuExpanded,
                onBackClick = {
                    if (!viewModel.handleBack()) onBack()
                },
                onOverflowToggle = { menuExpanded = !menuExpanded },
                onMenuDismiss = { menuExpanded = false },
                onRefreshDrive = {
                    menuExpanded = false
                    viewModel.refreshUsbDevices()
                },
                onOpenGetIso = {
                    menuExpanded = false
                    viewModel.navigateTo(MultibootStep.GET_ISO)
                },
                onOpenSetup = {
                    menuExpanded = false
                    viewModel.navigateTo(MultibootStep.SETUP)
                },
                onOpenAdvanced = {
                    menuExpanded = false
                    viewModel.setShowAdvancedSheet(true)
                },
                onOpenLogs = {
                    menuExpanded = false
                    viewModel.setShowLogsDialog(true)
                },
                onOpenCredits = {
                    menuExpanded = false
                    viewModel.setShowCreditDialog(true)
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
            ) {
                AnimatedContent(
                    targetState = state.step,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { if (forward) it / 8 else -it / 8 })
                            .togetherWith(
                                fadeOut(tween(150)) + slideOutHorizontally(tween(150)) { if (forward) -it / 8 else it / 8 }
                            )
                    },
                    label = "multiboot_step_transition"
                ) { currentStep ->
                    when (currentStep) {
                        MultibootStep.SETUP -> MultibootSetupContent(
                            state = state,
                            primaryBg = primaryButtonBg,
                            primaryFg = primaryButtonText,
                            onSetupClick = viewModel::onSetupUsbClicked,
                            onAllowPermission = viewModel::requestPermissionForCurrentDrive,
                            onRefreshDrive = viewModel::refreshUsbDevices,
                            onAdvancedClick = { viewModel.setShowAdvancedSheet(true) },
                            onManageExistingClick = { viewModel.navigateTo(MultibootStep.MY_ISOS) },
                            onCreditClick = { viewModel.setShowCreditDialog(true) },
                            onCancelOperation = { viewModel.cancelActiveOperation() }
                        )

                        MultibootStep.SPLIT -> MultibootSplitContent(
                            state = state,
                            primaryBg = primaryButtonBg,
                            primaryFg = primaryButtonText,
                            onModeSelected = { mode ->
                                viewModel.updateOptions { it.copy(layoutMode = mode) }
                            },
                            onSplitGbChanged = { gb ->
                                viewModel.updateOptions { it.copy(isoPartitionGb = gb) }
                            },
                            onContinueClick = {
                                viewModel.setShowEraseDialog(true)
                            }
                        )

                        MultibootStep.MY_ISOS -> MultibootMyIsosContent(
                            state = state,
                            primaryBg = primaryButtonBg,
                            primaryFg = primaryButtonText,
                            onAddIsoClick = { showAddIsoChoiceSheet = true },
                            onGetIsoClick = { viewModel.navigateTo(MultibootStep.GET_ISO) },
                            onDeleteIso = viewModel::deleteIso,
                            onEjectClick = viewModel::ejectSafely,
                            onCancelOperation = { viewModel.cancelActiveOperation() },
                            onRefresh = viewModel::refreshUsbDevices
                        )

                        MultibootStep.GET_ISO -> MultibootGetIsoContent(
                            state = state,
                            onCategorySelected = viewModel::setCategory,
                            onRefreshReleases = { viewModel.refreshCatalogReleasesIfNeeded(force = true) },
                            onOpenMicrosoftPage = { url -> openExternalUrl(context, url) },
                            onGetLinuxIso = viewModel::onGetLinuxIsoClicked,
                            onAddMyIso = {
                                isoPickerLauncher.launch(arrayOf("*/*"))
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAddIsoChoiceSheet) {
        AddIsoChooserSheet(
            onDismiss = { showAddIsoChoiceSheet = false },
            onPickFromPhone = {
                showAddIsoChoiceSheet = false
                isoPickerLauncher.launch(arrayOf("*/*"))
            },
            onOpenGetIso = {
                showAddIsoChoiceSheet = false
                viewModel.navigateTo(MultibootStep.GET_ISO)
            }
        )
    }

    if (state.showAdvancedSheet) {
        MultibootAdvancedSheet(
            options = state.options,
            onDismiss = { viewModel.setShowAdvancedSheet(false) },
            onPartitionStyleChange = { style ->
                viewModel.updateOptions { it.copy(partitionStyle = style) }
            },
            onFileSystemChange = { fs ->
                viewModel.updateOptions { it.copy(fileSystem = fs) }
            },
            onSecureBootChange = { enabled ->
                viewModel.updateOptions { it.copy(secureBootEnabled = enabled) }
            },
            onVerifyChange = { enabled ->
                viewModel.updateOptions { it.copy(verifyAfterWrite = enabled) }
            },
            onOpenLogs = {
                viewModel.setShowAdvancedSheet(false)
                viewModel.setShowLogsDialog(true)
            }
        )
    }

    if (state.showEraseConfirmDialog && state.drive != null) {
        EraseDriveConfirmDialog(
            drive = state.drive!!,
            options = state.options,
            onDismiss = { viewModel.setShowEraseDialog(false) },
            onConfirmErase = viewModel::startConfirmedVentoySetup
        )
    }

    if (state.showLogsDialog) {
        MultibootLogsDialog(
            logs = state.logs,
            onDismiss = { viewModel.setShowLogsDialog(false) },
            onCopyLogs = {
                val text = viewModel.exportLogsText()
                copyToClipboard(context, "Multiboot USB log", text)
            }
        )
    }

    if (state.showCreditDialog) {
        VentoyCreditDialog(
            installedVersion = state.ventoyVersion,
            onDismiss = { viewModel.setShowCreditDialog(false) },
            onOpenSource = { openExternalUrl(context, VENTOY_GITHUB_REPO_URL) },
            onOpenLicense = { openExternalUrl(context, VENTOY_LICENSE_URL) }
        )
    }
}

@Composable
private fun MultibootTopBar(
    title: String,
    showOverflow: Boolean,
    menuExpanded: Boolean,
    onBackClick: () -> Unit,
    onOverflowToggle: () -> Unit,
    onMenuDismiss: () -> Unit,
    onRefreshDrive: () -> Unit,
    onOpenGetIso: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenCredits: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    androidx.compose.foundation.layout.Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier.testTag("multiboot_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = palette.textPrimary
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = palette.textPrimary,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
        )
        if (showOverflow) {
            Box {
                IconButton(
                    onClick = onOverflowToggle,
                    modifier = Modifier.testTag("multiboot_overflow_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = palette.textPrimary
                    )
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = onMenuDismiss) {
                    DropdownMenuItem(text = { Text("Refresh USB") }, onClick = onRefreshDrive)
                    DropdownMenuItem(text = { Text("Get official ISO") }, onClick = onOpenGetIso)
                    DropdownMenuItem(text = { Text("Set up USB again") }, onClick = onOpenSetup)
                    DropdownMenuItem(text = { Text("Advanced options") }, onClick = onOpenAdvanced)
                    DropdownMenuItem(text = { Text("View log") }, onClick = onOpenLogs)
                    DropdownMenuItem(text = { Text("Ventoy license (GPL v3)") }, onClick = onOpenCredits)
                }
            }
        }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
