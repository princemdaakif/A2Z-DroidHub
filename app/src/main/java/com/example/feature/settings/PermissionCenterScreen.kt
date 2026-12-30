package com.example.feature.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.core.flavor.FlavorFeatures
import com.example.core.ui.DsCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import com.example.feature.store.PlayProtectBlockedSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import com.example.core.permissions.PermissionGuideSheet
import com.example.core.permissions.ToolPermissionHelper
import com.example.core.permissions.ToolPermissionKind

@Immutable
private data class PermissionCenterItem(
    val title: String,
    val description: String,
    val isGranted: Boolean,
    val badge: String? = null,
    val actionLabel: String = "Open settings",
    val guideKind: ToolPermissionKind? = null,
    val onAction: () -> Unit
)

@Immutable
private data class PermissionCenterSnapshot(
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    val canInstall: Boolean = false,
    val canOverlay: Boolean = false,
    val canWriteSettings: Boolean = false,
    val notifGranted: Boolean = false,
    val fullScreenAlarmGranted: Boolean = true,
    val dndGranted: Boolean = false,
    val notifListenerGranted: Boolean = false,
    val a11yGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val exactAlarmGranted: Boolean = true,
    val cameraGranted: Boolean = false,
    val contactsGranted: Boolean = false,
    val mediaGranted: Boolean = false,
    val usageGranted: Boolean = false
)

private fun readPermissionCenterSnapshot(context: android.content.Context): PermissionCenterSnapshot {
    val shizukuStatus = ShizukuManager.refreshStatus(context)
    val mediaGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
    return PermissionCenterSnapshot(
        shizukuStatus = shizukuStatus,
        canInstall = ToolPermissionHelper.isGranted(context, ToolPermissionKind.INSTALL_UNKNOWN_APPS),
        canOverlay = ToolPermissionHelper.isGranted(context, ToolPermissionKind.OVERLAY),
        canWriteSettings = ToolPermissionHelper.isGranted(context, ToolPermissionKind.WRITE_SETTINGS),
        notifGranted = ToolPermissionHelper.isGranted(context, ToolPermissionKind.NOTIFICATIONS),
        fullScreenAlarmGranted = ToolPermissionHelper.isGranted(context, ToolPermissionKind.FULL_SCREEN_ALARM),
        dndGranted = ToolPermissionHelper.isGranted(context, ToolPermissionKind.DND_ACCESS),
        notifListenerGranted = ToolPermissionHelper.isGranted(context, ToolPermissionKind.NOTIFICATION_LISTENER),
        a11yGranted = ToolPermissionHelper.isGranted(context, ToolPermissionKind.ACCESSIBILITY),
        batteryUnrestricted = ToolPermissionHelper.isGranted(context, ToolPermissionKind.BATTERY_OPTIMIZATION),
        exactAlarmGranted = ToolPermissionHelper.isGranted(context, ToolPermissionKind.EXACT_ALARM),
        cameraGranted = ToolPermissionHelper.isGranted(context, ToolPermissionKind.CAMERA),
        contactsGranted = ToolPermissionHelper.isGranted(context, ToolPermissionKind.CONTACTS),
        mediaGranted = mediaGranted,
        usageGranted = ToolPermissionHelper.isGranted(context, ToolPermissionKind.USAGE_ACCESS)
    )
}

@Composable
fun PermissionCenterScreen(
    onOpenToolRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showPlayProtectHelp by remember { mutableStateOf(false) }
    var activeGuideKind by remember { mutableStateOf<ToolPermissionKind?>(null) }
    var permSnap by remember { mutableStateOf(PermissionCenterSnapshot()) }
    var refreshTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(refreshTrigger) {
        permSnap = withContext(Dispatchers.Default) { readPermissionCenterSnapshot(context) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refreshTrigger++
    }

    val shizukuStatus = permSnap.shizukuStatus
    val canInstall = permSnap.canInstall
    val canOverlay = permSnap.canOverlay
    val canWriteSettings = permSnap.canWriteSettings
    val notifGranted = permSnap.notifGranted
    val cameraGranted = permSnap.cameraGranted

    val coreItems = remember(permSnap) {
        buildList {
            add(
                PermissionCenterItem(
                    title = "Shizuku (Pro Tools Engine)",
                    description = "Needed only when opening Pro tools (Component Blocker, Advanced Installer, Doze & Standby, Wakeup Inspector, Background Job Manager, Auto Charge Turn-off).",
                    isGranted = shizukuStatus == ShizukuStatus.READY,
                    badge = "PRO",
                    actionLabel = when (shizukuStatus) {
                        ShizukuStatus.READY -> "Ready"
                        ShizukuStatus.PERMISSION_REQUIRED -> "Authorize"
                        else -> "Setup Shizuku"
                    },
                    onAction = {
                        if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                            ShizukuManager.requestPermission()
                            refreshTrigger++
                        } else {
                            onOpenToolRoute("tool/shizuku_pro_tools")
                        }
                    }
                )
            )
            add(
                PermissionCenterItem(
                    title = "Notifications",
                    description = "Used for live charging speed & temp HUD, Charge Guard alarms, download progress, and price alerts.",
                    isGranted = notifGranted,
                    actionLabel = if (notifGranted) "Allowed" else "Guide",
                    guideKind = ToolPermissionKind.NOTIFICATIONS,
                    onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.NOTIFICATIONS) }
                )
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                add(
                    PermissionCenterItem(
                        title = "Full-Screen Lock Alarm (Charge Guard)",
                        description = "Shows the live charging gauge and target % alarm directly over your lock screen on Android 14–17.",
                        isGranted = permSnap.fullScreenAlarmGranted,
                        actionLabel = if (permSnap.fullScreenAlarmGranted) "Allowed" else "Guide",
                        guideKind = ToolPermissionKind.FULL_SCREEN_ALARM,
                        onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.FULL_SCREEN_ALARM) }
                    )
                )
            }
            add(
                PermissionCenterItem(
                    title = "Unrestricted Battery",
                    description = "Keeps Charge Guard alarms, live charging HUD, Edge Panel, and scheduled checks running reliably.",
                    isGranted = permSnap.batteryUnrestricted,
                    actionLabel = if (permSnap.batteryUnrestricted) "Allowed" else "Guide",
                    guideKind = ToolPermissionKind.BATTERY_OPTIMIZATION,
                    onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.BATTERY_OPTIMIZATION) }
                )
            )
            add(
                PermissionCenterItem(
                    title = "Install Unknown Apps (Self-Updater & App Store)",
                    description = "Required for A2Z DroidHub self-updates, App Catalog updates, and Split APK Installer.",
                    isGranted = canInstall,
                    actionLabel = if (canInstall) "Allowed" else "Guide",
                    guideKind = ToolPermissionKind.INSTALL_UNKNOWN_APPS,
                    onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.INSTALL_UNKNOWN_APPS) }
                )
            )
            add(
                PermissionCenterItem(
                    title = "Display Over Other Apps (Edge Panel & Floating Tools)",
                    description = "Used only when you enable Edge Panel, floating calculators/notes, Quick Download window, or Assistive Button.",
                    isGranted = canOverlay,
                    badge = "Offline",
                    actionLabel = if (canOverlay) "Open Edge Panel" else "Guide",
                    guideKind = if (canOverlay) null else ToolPermissionKind.OVERLAY,
                    onAction = {
                        if (canOverlay) {
                            onOpenToolRoute("tool/edge_panel")
                        } else {
                            ToolPermissionHelper.openSettings(context, ToolPermissionKind.OVERLAY)
                        }
                    }
                )
            )
            add(
                PermissionCenterItem(
                    title = "Do Not Disturb Access (Focus Mode & Flip to Silence)",
                    description = "Lets Focus Mode, Flip to Silence, and Bedtime routines mute alerts automatically.",
                    isGranted = permSnap.dndGranted,
                    actionLabel = if (permSnap.dndGranted) "Allowed" else "Guide",
                    guideKind = ToolPermissionKind.DND_ACCESS,
                    onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.DND_ACCESS) }
                )
            )
            add(
                PermissionCenterItem(
                    title = "Notification Access (History & Filters)",
                    description = "Optional local-only access for Notification History and alert filters. Includes Android 13–17 Restricted Settings unlock guide.",
                    isGranted = permSnap.notifListenerGranted,
                    actionLabel = if (permSnap.notifListenerGranted) "Allowed" else "Guide",
                    guideKind = ToolPermissionKind.NOTIFICATION_LISTENER,
                    onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.NOTIFICATION_LISTENER) }
                )
            )
            add(
                PermissionCenterItem(
                    title = "Accessibility Service (Optional · Translate & Shortcuts)",
                    description = "Optional for Screen Translate and Assistive Button global actions. Includes Android 13–17 Restricted Settings unlock guide.",
                    isGranted = permSnap.a11yGranted,
                    actionLabel = if (permSnap.a11yGranted) "Allowed" else "Guide",
                    guideKind = ToolPermissionKind.ACCESSIBILITY,
                    onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.ACCESSIBILITY) }
                )
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(
                    PermissionCenterItem(
                        title = "Alarms & Reminders (Exact Alarms)",
                        description = "Lets scheduled automations and Charge Guard reminders fire at the exact minute.",
                        isGranted = permSnap.exactAlarmGranted,
                        actionLabel = if (permSnap.exactAlarmGranted) "Allowed" else "Guide",
                        guideKind = ToolPermissionKind.EXACT_ALARM,
                        onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.EXACT_ALARM) }
                    )
                )
            }
            add(
                PermissionCenterItem(
                    title = "Contacts & Phone (Optional · Edge Panel Favorites)",
                    description = "Optional only when picking up to 8 Favorite Contacts in Edge Panel.",
                    isGranted = permSnap.contactsGranted,
                    actionLabel = if (permSnap.contactsGranted) "Allowed" else "Guide",
                    guideKind = ToolPermissionKind.CONTACTS,
                    onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.CONTACTS) }
                )
            )
            add(
                PermissionCenterItem(
                    title = "Modify System Settings",
                    description = "Used by Automation brightness and Display refresh/timeout tweaks.",
                    isGranted = canWriteSettings,
                    actionLabel = if (canWriteSettings) "Allowed" else "Guide",
                    guideKind = ToolPermissionKind.WRITE_SETTINGS,
                    onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.WRITE_SETTINGS) }
                )
            )
            add(
                PermissionCenterItem(
                    title = "Camera (Scanner & PDF Tools)",
                    description = "Used only when scanning paper documents, ID cards, or QR codes offline.",
                    isGranted = cameraGranted,
                    actionLabel = if (cameraGranted) "Allowed" else "Guide",
                    guideKind = ToolPermissionKind.CAMERA,
                    onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.CAMERA) }
                )
            )
            add(
                PermissionCenterItem(
                    title = "Media Permissions & Photo Picker (Storage Cleaner & PDF)",
                    description = "Storage Cleaner requests media permissions only after rationale to scan large/duplicate files. Scanner uses the zero-permission Photo Picker.",
                    isGranted = permSnap.mediaGranted,
                    badge = "Private",
                    actionLabel = "Open Cleaner",
                    onAction = { onOpenToolRoute("tool/junk_cleaner") }
                )
            )
            add(
                PermissionCenterItem(
                    title = "Usage Access (Cleaner Apps Size & Edge Panel Auto-Hide)",
                    description = "Optional permission to inspect per-app cache sizes, Screen Time, or auto-hide floating handles inside fullscreen games.",
                    isGranted = permSnap.usageGranted,
                    actionLabel = if (permSnap.usageGranted) "Allowed" else "Guide",
                    guideKind = ToolPermissionKind.USAGE_ACCESS,
                    onAction = { ToolPermissionHelper.openSettings(context, ToolPermissionKind.USAGE_ACCESS) }
                )
            )
        }
    }

    val proToolsRegistryList = listOf(
        Triple("Debloater", "Community UAD list, presets & user-0 removal with JSON restore", "tool/shizuku_debloater"),
        Triple("App Freezer", "Freeze/Hide/Suspend, colored groups, launch shortcuts & QS tile", "tool/shizuku_freezer"),
        Triple("App Firewall", "Blocks background Wi-Fi & mobile data via system netpolicy", "tool/shizuku_firewall"),
        Triple("Component Blocker", "Blocks receivers, services & trackers (Protected apps locked)", "tool/shizuku_component_blocker"),
        Triple("Advanced Installer", "Batch installs APKs/split bundles & temporary scan skip", "tool/shizuku_advanced_installer"),
        Triple("Doze & Standby Manager", "Standby buckets, whitelist, presets & deep sleep test", "tool/shizuku_doze_standby"),
        Triple("Wakeup Inspector", "Reads alarm & power reports for top idle drainers", "tool/shizuku_wakeup_inspector"),
        Triple("Background Job Manager", "Inspects, cancels, runs or restricts JobScheduler jobs", "tool/shizuku_job_manager")
    )

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("permission_center_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DsCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Permission Center", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                        SubtleStatusChip(if (FlavorFeatures.isFullVersion) "Full Edition" else "Lite Edition")
                    }
                    Text(
                        "Permissions are requested only when you open a tool that needs them. Essential apps (Phone, Messages, Settings, Keyboard, Launcher, DroidHub) stay protected automatically.",
                        style = DsType.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { DsSectionHeader("Core & Special Permissions") }
        itemsIndexed(
            items = coreItems,
            key = { idx, item -> "core_${idx}_${item.title}" }
        ) { _, item ->
            DsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(item.title, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            item.badge?.let { SubtleStatusChip(it) }
                        }
                        Text(item.description, style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            if (item.isGranted) "Granted" else "Not granted",
                            style = DsType.labelSmall,
                            color = if (item.isGranted) DsColors.Success else DsColors.Warning
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = {
                            if (item.guideKind != null && !item.isGranted) {
                                activeGuideKind = item.guideKind
                            } else {
                                item.onAction()
                            }
                        },
                        modifier = Modifier.testTag("perm_center_action_${item.title.lowercase().replace(Regex("[^a-z0-9]+"), "_")}")
                    ) { Text(item.actionLabel) }
                }
            }
        }

        item { DsSectionHeader("Install Help") }
        item {
            DsCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showPlayProtectHelp = true }
                    .testTag("permission_center_play_protect_row")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Play Protect blocked this install", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Step-by-step fix to finish installing blocked APKs or use Pro temporary scan bypass.",
                            style = DsType.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(onClick = { showPlayProtectHelp = true }) { Text("Open guide") }
                }
            }
        }

        item { DsSectionHeader("Shizuku Pro Tools Registry") }
        itemsIndexed(
            items = proToolsRegistryList,
            key = { idx, item -> "pro_${idx}_${item.third}" }
        ) { _, (name, desc, route) ->
            DsCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenToolRoute(route) }
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(name, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            SubtleStatusChip("PRO")
                        }
                        Text(desc, style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { onOpenToolRoute(route) }) { Text("Open") }
                }
            }
        }
    }

    if (showPlayProtectHelp) {
        PlayProtectBlockedSheet(
            onDismiss = { showPlayProtectHelp = false }
        )
    }

    val guideKind = activeGuideKind
    if (guideKind != null) {
        val spec = remember(guideKind) { ToolPermissionHelper.specFor(guideKind) }
        val runtimePerm = remember(guideKind) { ToolPermissionHelper.isRuntimePermission(guideKind) }
        val runtimeLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
        ) {
            refreshTrigger++
            if (ToolPermissionHelper.isGranted(context, guideKind)) {
                activeGuideKind = null
            }
        }
        PermissionGuideSheet(
            spec = spec,
            onRequestRuntime = runtimePerm?.let { perm -> { runtimeLauncher.launch(perm) } },
            onOpenSettings = {
                ToolPermissionHelper.openSettings(context, guideKind)
            },
            onOpenAppInfoForRestricted = if (!spec.restrictedSettingsTip.isNullOrBlank()) {
                { ToolPermissionHelper.openSettings(context, ToolPermissionKind.APP_INFO) }
            } else null,
            onDismiss = { activeGuideKind = null }
        )
    }
}
