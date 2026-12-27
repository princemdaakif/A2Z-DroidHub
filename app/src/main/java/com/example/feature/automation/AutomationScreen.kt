package com.example.feature.automation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.ui.DsIcon
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.data.local.AutomationHistoryEntity
import com.example.data.local.UserSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationScreen(
    viewModel: AutomationViewModel,
    initialSubScreen: AutomationSubScreen = AutomationSubScreen.HOME,
    onBack: () -> Unit,
    onOpenToolRoute: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val snackScope = androidx.compose.runtime.rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var importText by remember { mutableStateOf("") }

    LaunchedEffect(initialSubScreen) {
        if (initialSubScreen != AutomationSubScreen.HOME) {
            if (initialSubScreen == AutomationSubScreen.BUILDER) viewModel.openNewBuilder()
            else viewModel.openSubScreen(initialSubScreen)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME) viewModel.refreshPermissions()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val runtimePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
    }

    LaunchedEffect(state.statusSnackbar) {
        val msg = state.statusSnackbar ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissSnackbar()
    }

    if (state.subScreen != AutomationSubScreen.HOME) {
        BackHandler { viewModel.openSubScreen(AutomationSubScreen.HOME) }
    }

    val handleFixPermission: (String) -> Unit = { key ->
        when (key) {
            "NOTIFICATIONS" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runtimePermLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                } else {
                    openSystemPermissionScreen(context, key)
                }
            }
            "CALENDAR" -> runtimePermLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR))
            else -> openSystemPermissionScreen(context, key)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = AutoGlassPalette.Bg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (state.subScreen) {
                            AutomationSubScreen.HOME -> stringResource(R.string.automation_title)
                            AutomationSubScreen.BUILDER -> if (state.builder.editingRuleId.isNotBlank()) "Edit automation" else "New automation"
                            AutomationSubScreen.HISTORY -> stringResource(R.string.automation_history)
                            AutomationSubScreen.SETTINGS -> "Automation settings"
                        },
                        style = DsType.screenTitle
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (state.subScreen == AutomationSubScreen.HOME) onBack()
                            else viewModel.openSubScreen(AutomationSubScreen.HOME)
                        },
                        modifier = Modifier.testTag("automation_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                actions = {
                    if (state.subScreen == AutomationSubScreen.HOME) {
                        IconButton(
                            onClick = { viewModel.openSubScreen(AutomationSubScreen.HISTORY) },
                            modifier = Modifier.testTag("automation_history_btn")
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = stringResource(R.string.automation_history))
                        }
                        IconButton(
                            onClick = { viewModel.openSubScreen(AutomationSubScreen.SETTINGS) },
                            modifier = Modifier.testTag("automation_settings_btn")
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.automation_settings))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AutoGlassPalette.BgAlt,
                    titleContentColor = AutoGlassPalette.TextPrimary,
                    navigationIconContentColor = AutoGlassPalette.TextPrimary,
                    actionIconContentColor = AutoGlassPalette.TextPrimary
                )
            )
        },
        floatingActionButton = {
            if (state.subScreen == AutomationSubScreen.HOME && rules.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { viewModel.openNewBuilder() },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.automation_add)) },
                    containerColor = AutoGlassPalette.Indigo,
                    contentColor = Color.White,
                    modifier = Modifier.testTag("automation_add_fab")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            when (state.subScreen) {
                AutomationSubScreen.HOME -> AutomationHomeContent(
                    rules = rules,
                    masterEnabled = settings.automationMasterEnabled,
                    onToggleMaster = viewModel::setMasterEnabled,
                    onToggleTemplate = viewModel::toggleReadyMadeTemplate,
                    onToggleRule = viewModel::setRuleEnabled,
                    onEditRule = viewModel::openEditBuilder,
                    onRunRule = { r -> viewModel.runRuleNow(r, isTest = false) },
                    onTestRule = { r -> viewModel.runRuleNow(r, isTest = true) },
                    missingPermissionsFor = viewModel::missingPermissionsFor,
                    onFixPermission = handleFixPermission,
                    onAddNew = viewModel::openNewBuilder,
                    onOpenToolRoute = onOpenToolRoute,
                    onSnackbar = { msg ->
                        snackScope.launch {
                            snackbarHostState.showSnackbar(msg)
                        }
                    }
                )

                AutomationSubScreen.BUILDER -> AutomationBuilderScreen(
                    draft = state.builder,
                    installedApps = state.installedApps,
                    onSelectStep = viewModel::setBuilderStep,
                    onNameChange = viewModel::setBuilderName,
                    onAddTrigger = viewModel::addBuilderTrigger,
                    onUpdateTriggerParam = viewModel::updateBuilderTriggerParam,
                    onRemoveTrigger = viewModel::removeBuilderTrigger,
                    onAddCondition = viewModel::addBuilderCondition,
                    onUpdateConditionParam = viewModel::updateBuilderConditionParam,
                    onRemoveCondition = viewModel::removeBuilderCondition,
                    onAddAction = viewModel::addBuilderAction,
                    onUpdateActionParam = viewModel::updateBuilderActionParam,
                    onRemoveAction = viewModel::removeBuilderAction,
                    onTest = viewModel::testBuilderDraft,
                    onSave = viewModel::saveBuilderDraft,
                    onDelete = if (state.builder.editingRuleId.isNotBlank()) {
                        { viewModel.deleteRule(state.builder.editingRuleId) }
                    } else null
                )

                AutomationSubScreen.HISTORY -> AutomationHistoryContent(
                    history = history,
                    onClear = viewModel::clearHistory
                )

                AutomationSubScreen.SETTINGS -> AutomationSettingsContent(
                    settings = settings,
                    permissions = state.permissions,
                    hasWriteSecureSettings = state.hasWriteSecureSettings,
                    onToggleMaster = viewModel::setMasterEnabled,
                    onUpdateQuietHours = viewModel::setQuietHours,
                    onFixPermission = handleFixPermission,
                    onCopyAdb = viewModel::copyAdbCommand,
                    onExportJson = viewModel::exportAllRulesToClipboard,
                    onOpenImport = {
                        importText = ""
                        viewModel.toggleImportDialog(true)
                    }
                )
            }
        }
    }

    if (state.showImportDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.toggleImportDialog(false) },
            title = { Text("Import automations (JSON)") },
            text = {
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    label = { Text("Paste exported JSON") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.importRulesFromJson(importText) }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.toggleImportDialog(false) }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AutomationHomeContent(
    rules: List<AutomationRule>,
    masterEnabled: Boolean,
    onToggleMaster: (Boolean) -> Unit,
    onToggleTemplate: (ReadyMadeTemplate) -> Unit,
    onToggleRule: (AutomationRule, Boolean) -> Unit,
    onEditRule: (AutomationRule) -> Unit,
    onRunRule: (AutomationRule) -> Unit,
    onTestRule: (AutomationRule) -> Unit,
    missingPermissionsFor: (AutomationRule) -> List<String>,
    onFixPermission: (String) -> Unit,
    onAddNew: () -> Unit,
    onOpenToolRoute: (String) -> Unit,
    onSnackbar: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("automation_home_list"),
        contentPadding = PaddingValues(start = DsSpace.lg, end = DsSpace.lg, top = DsSpace.md, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(DsSpace.lg)
    ) {
        if (!masterEnabled) {
            item {
                DsSurfaceCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Automation is paused", style = DsType.sectionTitle, color = MaterialTheme.colorScheme.onErrorContainer)
                            Text("Turn the master switch on to run rules automatically.", style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                        Switch(checked = false, onCheckedChange = onToggleMaster)
                    }
                }
            }
        }

        // Ready-Made 1-Tap Templates Strip (Battery 85%, Sleep, Earbuds, Esports, Thermal, Focus)
        item(key = "one_tap_templates_strip") {
            ReadyMadeOneTapTemplatesStrip(onSnackbar = onSnackbar)
        }

        // All 18 Smart Automation & Gaming Power Tools
        item(key = "automation_gaming_18_suite") {
            AutomationAndGamingSuiteSection(onOpenToolRoute = onOpenToolRoute)
        }

        // Ready-made custom rule templates gallery
        item {
            Column(verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                DsSectionHeader(stringResource(R.string.automation_ready_made))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(DsSpace.md)) {
                    items(AutomationRegistry.readyMadeTemplates, key = { it.id }) { tpl ->
                        val installedRules = rules.filter { it.templateId == tpl.id }
                        val isAdded = installedRules.isNotEmpty()
                        val isEnabled = isAdded && installedRules.any { it.enabled }

                        Surface(
                            modifier = Modifier
                                .width(264.dp)
                                .clip(DsRadius.shapeLg),
                            shape = DsRadius.shapeLg,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(
                                modifier = Modifier.padding(DsSpace.lg),
                                verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tpl.categoryTag,
                                        style = DsType.label,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Switch(
                                        checked = isEnabled,
                                        onCheckedChange = { onToggleTemplate(tpl) },
                                        modifier = Modifier.testTag("tpl_switch_${tpl.id}")
                                    )
                                }
                                Text(
                                    text = tpl.title,
                                    style = DsType.sectionTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tpl.summary,
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            DsSectionHeader(stringResource(R.string.automation_my_rules))
        }

        if (rules.isEmpty()) {
            item {
                DsSurfaceCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = DsSpace.md),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(stringResource(R.string.automation_empty_title), style = DsType.screenTitle)
                        Text(
                            text = stringResource(R.string.automation_empty_sub),
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.sm))
                        Button(
                            onClick = onAddNew,
                            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("automation_empty_add_btn"),
                            shape = DsRadius.shapeLg
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(DsSpace.sm))
                            Text(stringResource(R.string.automation_add), style = DsType.sectionTitle)
                        }
                    }
                }
            }
        } else {
            items(rules, key = { it.id }) { rule ->
                val missing = missingPermissionsFor(rule)
                val sentence = remember(rule) { AutomationSerializer.buildPlainSentence(rule) }
                DsSurfaceCard(
                    modifier = Modifier
                        .clip(DsRadius.shapeLg)
                        .clickable { onEditRule(rule) }
                        .testTag("automation_rule_card_${rule.id}")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(rule.name, style = DsType.sectionTitle)
                            Spacer(Modifier.height(DsSpace.xs))
                            Text(
                                text = sentence,
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = { onToggleRule(rule, it) }
                        )
                    }

                    // Red missing-permission banner with 1-tap Fix button
                    if (missing.isNotEmpty()) {
                        Spacer(Modifier.height(DsSpace.sm))
                        Surface(
                            shape = DsRadius.shapeSm,
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = DsSpace.md, vertical = DsSpace.sm),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(DsSpace.sm))
                                Text(
                                    text = "Missing permission: ${friendlyPermName(missing.first())}",
                                    style = DsType.label,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { onFixPermission(missing.first()) }) {
                                    Text(stringResource(R.string.automation_fix_permission), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(DsSpace.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                    ) {
                        FilledTonalButton(
                            onClick = { onRunRule(rule) },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.automation_run_now), style = DsType.label)
                        }
                        OutlinedButton(
                            onClick = { onTestRule(rule) },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(stringResource(R.string.automation_test), style = DsType.label)
                        }
                    }
                }
            }
        }

        item {
            DsSectionHeader("Advanced Triggers & Backup")
        }

        item {
            AutomationAdvancedSection()
        }
    }
}

@Composable
private fun AutomationHistoryContent(
    history: List<AutomationHistoryEntity>,
    onClear: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
    ) {
        if (history.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClear) { Text("Clear history") }
                }
            }
        }
        if (history.isEmpty()) {
            item {
                DsSurfaceCard {
                    Text(
                        text = "No automations have run yet. Tap Run now or Test on any rule to see logs here.",
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(history, key = { it.id }) { item ->
                val status = runCatching { AutomationRunStatus.valueOf(item.result) }.getOrDefault(AutomationRunStatus.DONE)
                val (icon, tint) = when (status) {
                    AutomationRunStatus.DONE -> Icons.Rounded.CheckCircle to Color(0xFF1B8E3E)
                    AutomationRunStatus.NEEDS_USER_TAP -> Icons.Rounded.TouchApp to MaterialTheme.colorScheme.primary
                    AutomationRunStatus.NEEDS_PERMISSION -> Icons.Rounded.Warning to MaterialTheme.colorScheme.error
                    AutomationRunStatus.FAILED -> Icons.Rounded.ErrorOutline to MaterialTheme.colorScheme.error
                }
                DsSurfaceCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(DsSpace.md))
                        Column(Modifier.weight(1f)) {
                            Text(item.automationName, style = DsType.body.copy(fontWeight = FontWeight.SemiBold))
                            Text(item.reason, style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "${status.label} · ${fmt.format(Date(item.timestampMs))}",
                                style = DsType.label,
                                color = tint
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutomationSettingsContent(
    settings: UserSettings,
    permissions: List<AutomationPermissionItem>,
    hasWriteSecureSettings: Boolean,
    onToggleMaster: (Boolean) -> Unit,
    onUpdateQuietHours: (Boolean, Int, Int) -> Unit,
    onFixPermission: (String) -> Unit,
    onCopyAdb: () -> Unit,
    onExportJson: () -> Unit,
    onOpenImport: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.lg)
    ) {
        // Master switch & Quiet hours
        item {
            DsSurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.automation_master_switch), style = DsType.sectionTitle)
                        Text("Turn off to pause all automatic triggers at once.", style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.automationMasterEnabled, onCheckedChange = onToggleMaster)
                }
                Spacer(Modifier.height(DsSpace.md))
                HorizontalDivider()
                Spacer(Modifier.height(DsSpace.md))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Quiet hours for notifications", style = DsType.sectionTitle)
                        Text(
                            "Silence automation notifications from ${settings.automationQuietStartHour}:00 to ${settings.automationQuietEndHour}:00.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.automationQuietHoursEnabled,
                        onCheckedChange = { onUpdateQuietHours(it, settings.automationQuietStartHour, settings.automationQuietEndHour) }
                    )
                }
            }
        }

        // Permission checklist
        item {
            DsSurfaceCard {
                Text(stringResource(R.string.automation_check_permissions), style = DsType.sectionTitle)
                Spacer(Modifier.height(DsSpace.sm))
                permissions.forEachIndexed { idx, p ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = DsSpace.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.title, style = DsType.body.copy(fontWeight = FontWeight.Medium))
                            Text(p.subtitle, style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (p.granted) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Granted", tint = Color(0xFF1B8E3E))
                        } else {
                            FilledTonalButton(onClick = { onFixPermission(p.key) }) {
                                Text("Fix")
                            }
                        }
                    }
                    if (idx < permissions.lastIndex) HorizontalDivider()
                }
            }
        }

        // Advanced Mode (Battery Saver direct toggle via ADB)
        item {
            DsSurfaceCard {
                Text("Advanced mode: automatic Battery saver", style = DsType.sectionTitle)
                Spacer(Modifier.height(DsSpace.xs))
                Text(
                    text = if (hasWriteSecureSettings) {
                        "Active! Battery saver will toggle automatically without tapping a notification."
                    } else {
                        "Android normally blocks apps from toggling Battery saver directly (DroidHub posts a 1-tap notification instead). To enable automatic toggling, run this once from a computer via ADB:"
                    },
                    style = DsType.bodySecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!hasWriteSecureSettings) {
                    Spacer(Modifier.height(DsSpace.sm))
                    Surface(shape = DsRadius.shapeSm, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "adb shell pm grant com.deviceinfo.aakif android.permission.WRITE_SECURE_SETTINGS",
                            style = DsType.label,
                            modifier = Modifier.padding(DsSpace.md)
                        )
                    }
                    Spacer(Modifier.height(DsSpace.sm))
                    OutlinedButton(onClick = onCopyAdb) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                        Spacer(Modifier.width(DsSpace.sm))
                        Text("Copy ADB command")
                    }
                }
            }
        }

        // Battery optimization & OEM Auto-start guide
        item {
            DsSurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.BatteryAlert, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(DsSpace.sm))
                    Text(stringResource(R.string.automation_battery_guide), style = DsType.sectionTitle)
                }
                Spacer(Modifier.height(DsSpace.sm))
                Text(
                    text = "Some phone brands pause background apps to save battery. For reliable automations:\n" +
                        "• Xiaomi / HyperOS: App info → Battery saver → No restrictions, and turn on Autostart.\n" +
                        "• Samsung: Device care → Battery → Never sleeping apps → add A2Z DroidHub.\n" +
                        "• OnePlus / Oppo / Realme: App info → Battery usage → Allow background activity & Allow auto-launch.\n" +
                        "• Vivo: Battery → High background power consumption → enable A2Z DroidHub.\n" +
                        "• Pixel / Stock Android: App info → App battery usage → Unrestricted.",
                    style = DsType.bodySecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(DsSpace.md))
                Button(onClick = { onFixPermission("BATTERY_OPT") }, modifier = Modifier.fillMaxWidth()) {
                    Text("Allow unrestricted battery")
                }
            }
        }

        // Backup & Restore (JSON Import/Export)
        item {
            DsSurfaceCard {
                Text("Backup & transfer rules", style = DsType.sectionTitle)
                Spacer(Modifier.height(DsSpace.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                    FilledTonalButton(onClick = onExportJson, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Upload, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Export JSON")
                    }
                    OutlinedButton(onClick = onOpenImport, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Import JSON")
                    }
                }
            }
        }
    }
}

private fun friendlyPermName(key: String): String = when (key) {
    "NOTIFICATIONS" -> "Notifications"
    "DND_ACCESS" -> "Do Not Disturb access"
    "WRITE_SETTINGS" -> "Modify system settings"
    "EXACT_ALARM" -> "Alarms & reminders"
    "USAGE_STATS" -> "Usage access"
    "OVERLAY" -> "Display over other apps"
    "CALENDAR" -> "Calendar"
    "BATTERY_OPT" -> "Unrestricted battery"
    else -> key
}

private fun openSystemPermissionScreen(context: Context, key: String) {
    val pkgUri = Uri.parse("package:${context.packageName}")
    val intent = when (key) {
        "DND_ACCESS" -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        "WRITE_SETTINGS" -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkgUri)
        "EXACT_ALARM" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
        }
        "USAGE_STATS" -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        "OVERLAY" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri)
        "BATTERY_OPT" -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)
        "NOTIFICATIONS" -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    val ok = runCatching { context.startActivity(intent); true }.getOrDefault(false)
    if (!ok) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
