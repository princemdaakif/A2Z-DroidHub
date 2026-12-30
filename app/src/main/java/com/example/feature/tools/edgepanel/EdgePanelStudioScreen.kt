package com.example.feature.tools.edgepanel

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsHeroCard
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import com.example.feature.tools.system.EdgePanelService

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun EdgePanelStudioScreen(
    modifier: Modifier = Modifier,
    viewModel: EdgePanelViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val pinnedApps by viewModel.pinnedApps.collectAsStateWithLifecycle()
    val favoriteContacts by viewModel.favoriteContacts.collectAsStateWithLifecycle()
    val clipItems by viewModel.clipItems.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val running by EdgePanelService.isRunning.collectAsStateWithLifecycle()
    val paused by EdgePanelService.isPaused.collectAsStateWithLifecycle()

    val hasOverlay = Settings.canDrawOverlays(context)
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showManualContactDialog by remember { mutableStateOf(false) }
    var showOverlayGuide by remember { mutableStateOf(false) }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.clearMessage()
        }
    }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri ->
        if (uri != null) viewModel.importPickedContactUri(uri)
    }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            contactPickerLauncher.launch(null)
        } else {
            showManualContactDialog = true
        }
    }

    val exportLayoutLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(viewModel::exportLayoutJson) }

    val importLayoutLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importLayoutJson) }

    val tabs = listOf("Handle", "Apps & Contacts", "Theme & Backup", "Permissions")

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("edge_panel_studio_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DsHeroCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Edge Panel", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                SubtleStatusChip("100% offline")
                            }
                            Text(
                                text = "Apps, contacts, floating tools, clipboard & Quick Settings · Zero Accessibility service",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = running,
                            onCheckedChange = { on -> viewModel.setServiceEnabled(on) },
                            modifier = Modifier.testTag("edge_panel_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!hasOverlay) {
                            Button(
                                onClick = { showOverlayGuide = true },
                                modifier = Modifier.weight(1f).testTag("edge_panel_allow_overlay_btn")
                            ) {
                                Text("Allow Display Over Apps")
                            }
                        } else if (running) {
                            FilledTonalButton(
                                onClick = { viewModel.togglePause() },
                                modifier = Modifier.weight(1f).testTag("edge_panel_pause_resume_btn")
                            ) {
                                Icon(
                                    if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (paused) "Resume Handle" else "Pause Handle")
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.testOpenFloatingTool("calculator") },
                            modifier = Modifier.weight(1f).testTag("edge_panel_preview_calc_btn")
                        ) {
                            Text("Test Calc Float")
                        }
                    }
                }
            }
        }

        item {
            PrimaryScrollableTabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label) }
                    )
                }
            }
        }

        when (selectedTab) {
            0 -> {
                item {
                    CleanCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Handle Side", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EdgeHandleSide.entries.forEach { side ->
                                    FilterChip(
                                        selected = settings.handleSide == side,
                                        onClick = { viewModel.updateSettings { it.copy(handleSide = side) } },
                                        label = { Text(side.label) }
                                    )
                                }
                            }

                            Text("Handle width: ${settings.handleWidthDp} dp", style = DsType.bodyMedium)
                            Slider(
                                value = settings.handleWidthDp.toFloat(),
                                onValueChange = { v -> viewModel.updateSettings(false) { it.copy(handleWidthDp = v.toInt()) } },
                                onValueChangeFinished = { viewModel.updateSettings(true) { it } },
                                valueRange = 4f..16f
                            )

                            Text("Handle height: ${settings.handleHeightDp} dp", style = DsType.bodyMedium)
                            Slider(
                                value = settings.handleHeightDp.toFloat(),
                                onValueChange = { v -> viewModel.updateSettings(false) { it.copy(handleHeightDp = v.toInt()) } },
                                onValueChangeFinished = { viewModel.updateSettings(true) { it } },
                                valueRange = 64f..240f
                            )

                            Text("Vertical position: ${settings.handleVerticalPct}%", style = DsType.bodyMedium)
                            Slider(
                                value = settings.handleVerticalPct.toFloat(),
                                onValueChange = { v -> viewModel.updateSettings(false) { it.copy(handleVerticalPct = v.toInt()) } },
                                onValueChangeFinished = { viewModel.updateSettings(true) { it } },
                                valueRange = 10f..85f
                            )

                            Text("Opacity: ${(settings.handleOpacity * 100).toInt()}%", style = DsType.bodyMedium)
                            Slider(
                                value = settings.handleOpacity,
                                onValueChange = { v -> viewModel.updateSettings(false) { it.copy(handleOpacity = v) } },
                                onValueChangeFinished = { viewModel.updateSettings(true) { it } },
                                valueRange = 0.25f..1.0f
                            )
                        }
                    }
                }

                item {
                    CleanCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Behavior", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Haptic feedback", style = DsType.bodyMedium)
                                    Text("Vibrate subtly when opening the panel", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = settings.hapticsEnabled,
                                    onCheckedChange = { on -> viewModel.updateSettings { it.copy(hapticsEnabled = on) } }
                                )
                            }
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Auto-hide in fullscreen", style = DsType.bodyMedium)
                                    Text("Hides handle during landscape games/videos (requires optional Usage Access)", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = settings.autoHideInFullscreen,
                                    onCheckedChange = { on -> viewModel.updateSettings { it.copy(autoHideInFullscreen = on) } }
                                )
                            }
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Start on boot", style = DsType.bodyMedium)
                                    Text("Automatically restarts Edge Panel after reboot only when Enabled is ON", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = settings.startOnBoot,
                                    onCheckedChange = { on -> viewModel.updateSettings(false) { it.copy(startOnBoot = on) } }
                                )
                            }
                        }
                    }
                }

                item {
                    CleanCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Floating Mini-Windows & Clipboard (${clipItems.size}/${EdgePanelDomain.MAX_CLIP_ITEMS})", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("calculator" to "Calc", "notes" to "Notes", "timer" to "Timer", "stopwatch" to "Stopwatch").forEach { (key, label) ->
                                    FilledTonalButton(
                                        onClick = { viewModel.testOpenFloatingTool(key) },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                    ) {
                                        Text(label, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                item {
                    CleanCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Pinned Apps (${pinnedApps.size}/${EdgePanelDomain.MAX_PINNED_APPS})", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("Use arrows to reorder; open picker to add/remove.", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Button(
                                    onClick = { showAppPicker = true },
                                    modifier = Modifier.testTag("edge_panel_pick_apps_btn")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pick Apps")
                                }
                            }
                            if (pinnedApps.isEmpty()) {
                                Text("No apps pinned yet.", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                itemsIndexed(pinnedApps, key = { _, app -> app.packageName }) { idx, app ->
                    CleanCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = DsType.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Row {
                                IconButton(enabled = idx > 0, onClick = { viewModel.movePinnedApp(idx, moveUp = true) }) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                                }
                                IconButton(enabled = idx < pinnedApps.lastIndex, onClick = { viewModel.movePinnedApp(idx, moveUp = false) }) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                                }
                                IconButton(onClick = { viewModel.removePinnedApp(app.packageName) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove app")
                                }
                            }
                        }
                    }
                }

                item {
                    CleanCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Favorite Contacts (${favoriteContacts.size}/${EdgePanelDomain.MAX_FAVORITE_CONTACTS})", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("Tap calls, long-press opens WhatsApp.", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                                            PackageManager.PERMISSION_GRANTED
                                        if (granted) contactPickerLauncher.launch(null)
                                        else contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    },
                                    modifier = Modifier.weight(1f).testTag("edge_panel_pick_contact_btn")
                                ) {
                                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pick Contact")
                                }
                                OutlinedButton(
                                    onClick = { showManualContactDialog = true },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Add Manual")
                                }
                            }
                        }
                    }
                }

                itemsIndexed(favoriteContacts, key = { _, c -> c.id }) { _, contact ->
                    CleanCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(contact.displayName, style = DsType.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(contact.phoneNumber, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { viewModel.removeFavoriteContact(contact.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove contact")
                            }
                        }
                    }
                }
            }

            2 -> {
                item {
                    CleanCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Panel Theme", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                EdgePanelTheme.entries.forEach { t ->
                                    if (t != EdgePanelTheme.MATERIAL_YOU || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        FilterChip(
                                            selected = settings.theme == t,
                                            onClick = { viewModel.updateSettings { it.copy(theme = t) } },
                                            label = { Text(t.label, maxLines = 1) }
                                        )
                                    }
                                }
                            }

                            Text("Panel width: ${settings.panelWidthDp} dp", style = DsType.bodyMedium)
                            Slider(
                                value = settings.panelWidthDp.toFloat(),
                                onValueChange = { v -> viewModel.updateSettings(false) { it.copy(panelWidthDp = v.toInt()) } },
                                valueRange = 230f..360f
                            )

                            Text("Corner radius: ${settings.cornerRadiusDp} dp", style = DsType.bodyMedium)
                            Slider(
                                value = settings.cornerRadiusDp.toFloat(),
                                onValueChange = { v -> viewModel.updateSettings(false) { it.copy(cornerRadiusDp = v.toInt()) } },
                                valueRange = 8f..32f
                            )

                            Text("App icon size: ${settings.iconSizeDp} dp", style = DsType.bodyMedium)
                            Slider(
                                value = settings.iconSizeDp.toFloat(),
                                onValueChange = { v -> viewModel.updateSettings(false) { it.copy(iconSizeDp = v.toInt()) } },
                                valueRange = 36f..56f
                            )

                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Background Blur (Android 12+)", style = DsType.bodyMedium)
                                        Text("Uses WindowManager cross-window blur behind the open panel", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = settings.blurEnabled,
                                        onCheckedChange = { on -> viewModel.updateSettings(false) { it.copy(blurEnabled = on) } }
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    CleanCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Layout JSON Backup & Restore", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Saves handle configuration, theme settings, pinned apps, and favorite contacts.",
                                style = DsType.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { exportLayoutLauncher.launch("a2z-edge-panel-layout.json") },
                                    modifier = Modifier.weight(1f).testTag("edge_panel_export_btn")
                                ) {
                                    Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Export JSON")
                                }
                                FilledTonalButton(
                                    onClick = { importLayoutLauncher.launch(arrayOf("application/json", "*/*")) },
                                    modifier = Modifier.weight(1f).testTag("edge_panel_import_btn")
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Import JSON")
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                item {
                    EdgePanelPermissionsGuide(context = context)
                }
            }
        }
    }

    if (showAppPicker) {
        AppPickerModal(
            installedApps = installedApps,
            pinnedPackageNames = pinnedApps.map { it.packageName }.toSet(),
            onToggleApp = viewModel::togglePinApp,
            onDismiss = { showAppPicker = false }
        )
    }

    if (showManualContactDialog) {
        AddManualContactDialog(
            onSave = { name, phone, wa ->
                viewModel.addManualContact(name, phone, wa)
                showManualContactDialog = false
            },
            onDismiss = { showManualContactDialog = false }
        )
    }

    if (showOverlayGuide) {
        val spec = remember {
            com.example.core.permissions.ToolPermissionHelper.specFor(
                com.example.core.permissions.ToolPermissionKind.OVERLAY,
                "Edge Panel needs Display over other apps to keep its slide-out handle and floating tools available across apps."
            )
        }
        com.example.core.permissions.PermissionGuideSheet(
            spec = spec,
            onOpenSettings = {
                com.example.core.permissions.ToolPermissionHelper.openSettings(
                    context,
                    com.example.core.permissions.ToolPermissionKind.OVERLAY
                )
            },
            onDismiss = { showOverlayGuide = false }
        )
    }
}

@Composable
private fun EdgePanelPermissionsGuide(context: Context) {
    val canOverlay = Settings.canDrawOverlays(context)
    val notifGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val contactsGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    val usageGranted = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)
    val ignoringBattery = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
        ?.isIgnoringBatteryOptimizations(context.packageName) ?: false

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CleanCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Required & Optional Permissions", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                PermRow(
                    title = "Display over other apps (Required)",
                    granted = canOverlay,
                    actionLabel = if (canOverlay) "Allowed" else "Grant"
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                HorizontalDivider()
                PermRow(
                    title = "Notifications (Foreground Pause/Resume)",
                    granted = notifGranted,
                    actionLabel = if (notifGranted) "Allowed" else "Allow"
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                HorizontalDivider()
                PermRow(
                    title = "Contacts (Optional · Pick favorite contacts)",
                    granted = contactsGranted,
                    actionLabel = "App Info"
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                HorizontalDivider()
                PermRow(
                    title = "Usage Access (Optional · Fullscreen Auto-Hide)",
                    granted = usageGranted,
                    actionLabel = if (usageGranted) "Allowed" else "Grant"
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                HorizontalDivider()
                PermRow(
                    title = "Unrestricted Battery (Recommended)",
                    granted = ignoringBattery,
                    actionLabel = if (ignoringBattery) "Unrestricted" else "Battery Settings"
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }
        }

        CleanCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("OEM Auto-Start & Popup Guides", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Text("• Xiaomi / HyperOS: App info -> Other permissions -> allow 'Display pop-up windows while running in the background' + Autostart.", style = DsType.bodySmall)
                Text("• Samsung One UI: App info -> Battery -> Unrestricted + Appear on top -> ON.", style = DsType.bodySmall)
                Text("• Oppo / Realme / OnePlus: App info -> Battery usage -> Allow background activity + Allow Auto-launch + Display over other apps.", style = DsType.bodySmall)
                Text("• Vivo / iQOO: iManager -> App manager -> Floating window + Autostart -> ON.", style = DsType.bodySmall)
            }
        }
    }
}

@Composable
private fun PermRow(
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = DsType.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = if (granted) "Granted" else "Not granted",
                style = DsType.labelSmall,
                color = if (granted) DsColors.Success else DsColors.Warning
            )
        }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(onClick = onAction) { Text(actionLabel) }
    }
}

@Composable
private fun AppPickerModal(
    installedApps: List<InstalledLaunchableApp>,
    pinnedPackageNames: Set<String>,
    onToggleApp: (InstalledLaunchableApp) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(installedApps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) installedApps else installedApps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pick Edge Apps (${pinnedPackageNames.size}/${EdgePanelDomain.MAX_PINNED_APPS})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search installed apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    filtered.forEach { app ->
                        val checked = app.packageName in pinnedPackageNames
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleApp(app) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggleApp(app) })
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = DsType.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun AddManualContactDialog(
    onSave: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var whatsapp by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Favorite Contact") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = whatsapp, onValueChange = { whatsapp = it }, label = { Text("WhatsApp number (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(onClick = { onSave(name, phone, whatsapp) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
