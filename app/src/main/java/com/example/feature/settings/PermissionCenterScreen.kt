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

@Immutable
private data class PermissionCenterItem(
    val title: String,
    val description: String,
    val isGranted: Boolean,
    val badge: String? = null,
    val actionLabel: String = "Open settings",
    val onAction: () -> Unit
)

@Immutable
private data class PermissionCenterSnapshot(
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    val canInstall: Boolean = false,
    val canOverlay: Boolean = false,
    val canWriteSettings: Boolean = false,
    val notifGranted: Boolean = false,
    val cameraGranted: Boolean = false,
    val contactsGranted: Boolean = false,
    val mediaGranted: Boolean = false,
    val usageGranted: Boolean = false
)

private fun readPermissionCenterSnapshot(context: android.content.Context): PermissionCenterSnapshot {
    val shizukuStatus = ShizukuManager.refreshStatus(context)
    val canInstall = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    val canOverlay = Settings.canDrawOverlays(context)
    val canWriteSettings = Settings.System.canWrite(context)
    val notifGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val contactsGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    val mediaGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
    val usageGranted = runCatching {
        val appOps = context.getSystemService(android.content.Context.APP_OPS_SERVICE) as android.app.AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName)
        }
        mode == android.app.AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)
    return PermissionCenterSnapshot(
        shizukuStatus = shizukuStatus,
        canInstall = canInstall,
        canOverlay = canOverlay,
        canWriteSettings = canWriteSettings,
        notifGranted = notifGranted,
        cameraGranted = cameraGranted,
        contactsGranted = contactsGranted,
        mediaGranted = mediaGranted,
        usageGranted = usageGranted
    )
}

@Composable
fun PermissionCenterScreen(
    onOpenToolRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showPlayProtectHelp by remember { mutableStateOf(false) }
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
        listOf(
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
            ),
            PermissionCenterItem(
                title = "Install Unknown Apps (Self-Updater & App Store)",
                description = "Required for A2Z DroidHub self-updates, App Catalog updates, and Split APK Installer.",
                isGranted = canInstall,
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            ),
            PermissionCenterItem(
                title = "Notifications",
                description = "Used for Download progress, daily Self-Update & Price alerts, Edge Panel controls, and 10-minute Play Protect restore reminders.",
                isGranted = notifGranted,
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            ),
            PermissionCenterItem(
                title = "Display Over Other Apps (Edge Panel & Floating Tools)",
                description = "Used only when you enable the Edge Panel sidebar, Floating Calculator/Notes/Timer, Live Overlay, or Screen Filters. No Accessibility service is ever used.",
                isGranted = canOverlay,
                badge = "Offline",
                actionLabel = if (canOverlay) "Open Edge Panel" else "Allow overlay",
                onAction = {
                    if (canOverlay) {
                        onOpenToolRoute("tool/edge_panel")
                    } else {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                }
            ),
            PermissionCenterItem(
                title = "Contacts & Phone (Optional · Edge Panel Favorites)",
                description = "Optional only when picking up to 8 Favorite Contacts in Edge Panel. Without Call permission, tapping dials via system dialer.",
                isGranted = permSnap.contactsGranted,
                actionLabel = "App info",
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            ),
            PermissionCenterItem(
                title = "Modify System Settings",
                description = "Used by Automation brightness and Display refresh/timeout tweaks.",
                isGranted = canWriteSettings,
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            ),
            PermissionCenterItem(
                title = "Camera (Scanner & PDF Tools)",
                description = "Used only when scanning paper documents, ID cards, or QR codes offline.",
                isGranted = cameraGranted,
                actionLabel = if (cameraGranted) "Allowed" else "App info",
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            ),
            PermissionCenterItem(
                title = "Media Permissions & Photo Picker (Storage Cleaner & PDF)",
                description = "Storage Cleaner requests normal media permissions only after rationale to scan large/duplicate/WhatsApp files, and uses MediaStore Trash (7 days). Scanner uses the zero-permission Photo Picker for image import.",
                isGranted = permSnap.mediaGranted,
                badge = "Private",
                actionLabel = "Open Cleaner",
                onAction = { onOpenToolRoute("tool/junk_cleaner") }
            ),
            PermissionCenterItem(
                title = "Usage Access (Cleaner Apps Size & Edge Panel Auto-Hide)",
                description = "Optional permission to inspect per-app cache sizes in Storage Cleaner, view Screen Time, or auto-hide the Edge Panel handle inside fullscreen games.",
                isGranted = permSnap.usageGranted,
                actionLabel = "Grant Usage",
                onAction = {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            ),
            PermissionCenterItem(
                title = "Price Alerts & Battery Optimization",
                description = "Notifications allow Price Drop & daily Self-Update alerts; disabling battery optimization keeps Edge Panel and background checks reliable on Xiaomi/Vivo/Realme/Samsung.",
                isGranted = notifGranted,
                actionLabel = "Open Edge Guide",
                onAction = { onOpenToolRoute("tool/edge_panel") }
            )
        )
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
                    OutlinedButton(onClick = item.onAction) { Text(item.actionLabel) }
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
}
