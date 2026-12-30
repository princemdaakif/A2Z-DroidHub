package com.example.core.permissions

import android.Manifest
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.core.ui.droidHubTokens

enum class ToolPermissionKind {
    NOTIFICATIONS,
    FULL_SCREEN_ALARM,
    OVERLAY,
    USAGE_ACCESS,
    WRITE_SETTINGS,
    DND_ACCESS,
    NOTIFICATION_LISTENER,
    ACCESSIBILITY,
    INSTALL_UNKNOWN_APPS,
    BATTERY_OPTIMIZATION,
    EXACT_ALARM,
    CAMERA,
    MICROPHONE,
    CONTACTS,
    APP_INFO
}

@Immutable
data class ToolPermissionSpec(
    val kind: ToolPermissionKind,
    val title: String,
    val whyNeeded: String,
    val settingsPathSteps: List<String>,
    val restrictedSettingsTip: String? = null,
    val actionButtonLabel: String = "Open Settings"
)

object ToolPermissionHelper {

    fun specFor(kind: ToolPermissionKind, customReason: String? = null): ToolPermissionSpec {
        val base = when (kind) {
            ToolPermissionKind.NOTIFICATIONS -> ToolPermissionSpec(
                kind = kind,
                title = "Notifications",
                whyNeeded = "Lets A2Z DroidHub show live charging speed, target battery alarms, download progress, and price drop alerts.",
                settingsPathSteps = listOf(
                    "Tap Allow or Open Settings below",
                    "Open Notifications for A2Z DroidHub",
                    "Turn ON Allow notifications and keep Charge Guard alerts enabled"
                ),
                actionButtonLabel = "Open Notification Settings"
            )
            ToolPermissionKind.FULL_SCREEN_ALARM -> ToolPermissionSpec(
                kind = kind,
                title = "Full-Screen Lock Alarm",
                whyNeeded = "Required on Android 14–17 so the live charging cockpit and target % alarm can appear directly over your lock screen.",
                settingsPathSteps = listOf(
                    "Tap Open Settings below",
                    "Go to Special app access → Full screen notifications",
                    "Find A2Z DroidHub and switch ON Allow full screen intents"
                ),
                actionButtonLabel = "Allow Full-Screen Alarm"
            )
            ToolPermissionKind.OVERLAY -> ToolPermissionSpec(
                kind = kind,
                title = "Display Over Other Apps",
                whyNeeded = "Allows floating tools like Edge Panel, Quick Download bar, Assistive Button, and Screen Filters to draw above other apps.",
                settingsPathSteps = listOf(
                    "Tap Open Settings below",
                    "Settings → Apps → Special app access → Display over other apps",
                    "Select A2Z DroidHub and toggle Allow display over other apps ON"
                ),
                actionButtonLabel = "Allow Overlay"
            )
            ToolPermissionKind.USAGE_ACCESS -> ToolPermissionSpec(
                kind = kind,
                title = "Usage Access",
                whyNeeded = "Reads per-app cache/storage stats, Screen Time, and active fullscreen game detection to auto-hide floating handles.",
                settingsPathSteps = listOf(
                    "Tap Open Settings below",
                    "Settings → Apps → Special app access → Usage access",
                    "Tap A2Z DroidHub and turn ON Permit usage access"
                ),
                actionButtonLabel = "Open Usage Access"
            )
            ToolPermissionKind.WRITE_SETTINGS -> ToolPermissionSpec(
                kind = kind,
                title = "Modify System Settings",
                whyNeeded = "Allows brightness, screen timeout, and Automation display tweaks to apply cleanly.",
                settingsPathSteps = listOf(
                    "Tap Open Settings below",
                    "Settings → Apps → Special app access → Modify system settings",
                    "Toggle Allow modifying system settings ON for A2Z DroidHub"
                ),
                actionButtonLabel = "Allow System Settings"
            )
            ToolPermissionKind.DND_ACCESS -> ToolPermissionSpec(
                kind = kind,
                title = "Do Not Disturb Access",
                whyNeeded = "Lets Focus Mode, Flip to Silence, and Bedtime routines mute and restore notification alerts automatically.",
                settingsPathSteps = listOf(
                    "Tap Open Settings below",
                    "Settings → Notifications → Do Not Disturb access",
                    "Select A2Z DroidHub and toggle Allow Do Not Disturb ON"
                ),
                actionButtonLabel = "Allow DND Access"
            )
            ToolPermissionKind.NOTIFICATION_LISTENER -> ToolPermissionSpec(
                kind = kind,
                title = "Notification Access",
                whyNeeded = "Used locally on your device to keep Notification History or filter noisy alerts. Nothing is uploaded anywhere.",
                settingsPathSteps = listOf(
                    "Tap Open Settings below",
                    "Settings → Apps → Special app access → Device & app notifications",
                    "Tap A2Z DroidHub and turn ON Allow notification access"
                ),
                restrictedSettingsTip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    "Android 13–17 tip: If the toggle is grayed out ('Restricted setting'), go to Settings → Apps → A2Z DroidHub → tap the 3-dot menu (top right) → Allow restricted settings, then return here."
                } else null,
                actionButtonLabel = "Open Notification Access"
            )
            ToolPermissionKind.ACCESSIBILITY -> ToolPermissionSpec(
                kind = kind,
                title = "Accessibility Service",
                whyNeeded = "Used only when you trigger Screen Translate, Assistive Button global actions (Back, Lock, Screenshot), or gesture shortcuts.",
                settingsPathSteps = listOf(
                    "Tap Open Settings below",
                    "Settings → Accessibility → Downloaded apps",
                    "Select A2Z DroidHub and turn ON the shortcut service you need"
                ),
                restrictedSettingsTip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    "Android 13–17 tip: If grayed out as a 'Restricted setting', first open App Info → tap the 3-dot menu (top right) → Allow restricted settings, confirm PIN/fingerprint, then turn Accessibility ON."
                } else null,
                actionButtonLabel = "Open Accessibility"
            )
            ToolPermissionKind.INSTALL_UNKNOWN_APPS -> ToolPermissionSpec(
                kind = kind,
                title = "Install Unknown Apps",
                whyNeeded = "Required for installing verified A2Z DroidHub self-updates, App Store updates, and Split APK bundles.",
                settingsPathSteps = listOf(
                    "Tap Open Settings below",
                    "Settings → Apps → Special app access → Install unknown apps",
                    "Select A2Z DroidHub and toggle Allow from this source ON"
                ),
                actionButtonLabel = "Allow App Installs"
            )
            ToolPermissionKind.BATTERY_OPTIMIZATION -> ToolPermissionSpec(
                kind = kind,
                title = "Unrestricted Battery",
                whyNeeded = "Prevents Android from pausing Charge Guard alarms, live charging HUD, Edge Panel, or scheduled checks overnight.",
                settingsPathSteps = listOf(
                    "Tap Open Settings below",
                    "Choose Allow / Unrestricted in the system battery prompt",
                    "On Xiaomi/Vivo/Realme/Samsung, also enable Auto-start in App Battery settings"
                ),
                actionButtonLabel = "Allow Unrestricted"
            )
            ToolPermissionKind.EXACT_ALARM -> ToolPermissionSpec(
                kind = kind,
                title = "Alarms & Reminders",
                whyNeeded = "Ensures scheduled automations, bedtime routines, and Charge Guard reminders fire at the exact minute.",
                settingsPathSteps = listOf(
                    "Tap Open Settings below",
                    "Settings → Apps → Special app access → Alarms & reminders",
                    "Toggle Allow setting alarms and reminders ON for A2Z DroidHub"
                ),
                actionButtonLabel = "Allow Exact Alarms"
            )
            ToolPermissionKind.CAMERA -> ToolPermissionSpec(
                kind = kind,
                title = "Camera Permission",
                whyNeeded = "Needed only while scanning QR codes, paper documents, or ID cards offline.",
                settingsPathSteps = listOf(
                    "Tap Allow Camera or Open Settings below",
                    "Settings → Apps → A2Z DroidHub → Permissions → Camera",
                    "Choose Allow only while using the app"
                ),
                actionButtonLabel = "Open Camera Permission"
            )
            ToolPermissionKind.MICROPHONE -> ToolPermissionSpec(
                kind = kind,
                title = "Microphone Permission",
                whyNeeded = "Used only when recording voice notes or running on-device audio checks.",
                settingsPathSteps = listOf(
                    "Tap Allow Microphone or Open Settings below",
                    "Settings → Apps → A2Z DroidHub → Permissions → Microphone",
                    "Choose Allow only while using the app"
                ),
                actionButtonLabel = "Open Mic Permission"
            )
            ToolPermissionKind.CONTACTS -> ToolPermissionSpec(
                kind = kind,
                title = "Contacts Permission",
                whyNeeded = "Optional permission to pick Favorite Contacts for quick dialing in Edge Panel.",
                settingsPathSteps = listOf(
                    "Tap Allow Contacts or Open Settings below",
                    "Settings → Apps → A2Z DroidHub → Permissions → Contacts",
                    "Choose Allow"
                ),
                actionButtonLabel = "Open Contacts Permission"
            )
            ToolPermissionKind.APP_INFO -> ToolPermissionSpec(
                kind = kind,
                title = "App Settings",
                whyNeeded = "Manage A2Z DroidHub permissions, notifications, battery, and restricted settings.",
                settingsPathSteps = listOf(
                    "Tap Open Settings below",
                    "Open Permissions or Notifications to adjust access",
                    "Return to A2Z DroidHub — status refreshes automatically"
                ),
                restrictedSettingsTip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    "Tip: On Android 13–17, the 3-dot menu on App Info lets you unlock 'Allow restricted settings' for Accessibility and Notification Access."
                } else null,
                actionButtonLabel = "Open App Info"
            )
        }
        return if (!customReason.isNullOrBlank()) base.copy(whyNeeded = customReason) else base
    }

    fun isRuntimePermission(kind: ToolPermissionKind): String? = when (kind) {
        ToolPermissionKind.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.POST_NOTIFICATIONS
        } else null
        ToolPermissionKind.CAMERA -> Manifest.permission.CAMERA
        ToolPermissionKind.MICROPHONE -> Manifest.permission.RECORD_AUDIO
        ToolPermissionKind.CONTACTS -> Manifest.permission.READ_CONTACTS
        else -> null
    }

    fun isGranted(context: Context, kind: ToolPermissionKind): Boolean {
        return when (kind) {
            ToolPermissionKind.NOTIFICATIONS -> {
                val runtimeOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                val systemOk = runCatching {
                    NotificationManagerCompat.from(context).areNotificationsEnabled()
                }.getOrDefault(runtimeOk)
                runtimeOk && systemOk
            }
            ToolPermissionKind.FULL_SCREEN_ALARM -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) true
                else {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    runCatching { nm?.canUseFullScreenIntent() == true }.getOrDefault(false)
                }
            }
            ToolPermissionKind.OVERLAY -> runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
            ToolPermissionKind.USAGE_ACCESS -> runCatching {
                val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return@runCatching false
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
                } else {
                    @Suppress("DEPRECATION")
                    appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
                }
                mode == AppOpsManager.MODE_ALLOWED
            }.getOrDefault(false)
            ToolPermissionKind.WRITE_SETTINGS -> runCatching { Settings.System.canWrite(context) }.getOrDefault(false)
            ToolPermissionKind.DND_ACCESS -> {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                runCatching { nm?.isNotificationPolicyAccessGranted == true }.getOrDefault(false)
            }
            ToolPermissionKind.NOTIFICATION_LISTENER -> runCatching {
                val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: ""
                flat.split(':').any { it.contains(context.packageName, ignoreCase = false) }
            }.getOrDefault(false)
            ToolPermissionKind.ACCESSIBILITY -> runCatching {
                val flat = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
                flat.split(':').any { it.contains(context.packageName, ignoreCase = false) }
            }.getOrDefault(false)
            ToolPermissionKind.INSTALL_UNKNOWN_APPS -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) true
                else runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
            }
            ToolPermissionKind.BATTERY_OPTIMIZATION -> {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                runCatching { pm?.isIgnoringBatteryOptimizations(context.packageName) == true }.getOrDefault(false)
            }
            ToolPermissionKind.EXACT_ALARM -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) true
                else {
                    val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                    runCatching { am?.canScheduleExactAlarms() == true }.getOrDefault(false)
                }
            }
            ToolPermissionKind.CAMERA -> ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            ToolPermissionKind.MICROPHONE -> ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            ToolPermissionKind.CONTACTS -> ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
            ToolPermissionKind.APP_INFO -> true
        }
    }

    fun buildTargetIntents(context: Context, kind: ToolPermissionKind): List<Intent> {
        val pkgUri = Uri.parse("package:${context.packageName}")
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
        val settingsRoot = Intent(Settings.ACTION_SETTINGS)

        val primary = when (kind) {
            ToolPermissionKind.NOTIFICATIONS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                } else {
                    Intent("android.settings.APP_NOTIFICATION_SETTINGS")
                        .putExtra("app_package", context.packageName)
                        .putExtra("app_uid", context.applicationInfo.uid)
                }
            }
            ToolPermissionKind.FULL_SCREEN_ALARM -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkgUri)
                } else {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            }
            ToolPermissionKind.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri)
            ToolPermissionKind.USAGE_ACCESS -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            ToolPermissionKind.WRITE_SETTINGS -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkgUri)
            ToolPermissionKind.DND_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            ToolPermissionKind.NOTIFICATION_LISTENER -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            ToolPermissionKind.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            ToolPermissionKind.INSTALL_UNKNOWN_APPS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri)
                } else {
                    Intent(Settings.ACTION_SECURITY_SETTINGS)
                }
            }
            ToolPermissionKind.BATTERY_OPTIMIZATION -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)
            ToolPermissionKind.EXACT_ALARM -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri)
                } else appDetails
            }
            ToolPermissionKind.CAMERA,
            ToolPermissionKind.MICROPHONE,
            ToolPermissionKind.CONTACTS,
            ToolPermissionKind.APP_INFO -> appDetails
        }

        val secondary = when (kind) {
            ToolPermissionKind.BATTERY_OPTIMIZATION -> listOf(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            else -> emptyList()
        }

        return (listOf(primary) + secondary + listOf(appDetails, settingsRoot)).map {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun openSettings(context: Context, kind: ToolPermissionKind): Boolean {
        val candidates = buildTargetIntents(context, kind)
        for (intent in candidates) {
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionGuideSheet(
    spec: ToolPermissionSpec,
    onOpenSettings: () -> Unit,
    onRequestRuntime: (() -> Unit)? = null,
    onOpenAppInfoForRestricted: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val t = droidHubTokens()
    val emerald = Color(0xFF10B981)
    val amber = Color(0xFFF59E0B)
    val sheetBg = if (t.isDark) Color(0xFF0A1429) else t.card
    val cardBg = if (t.isDark) Color(0xFF0F1C36) else t.cardSub
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = t.textPrimary,
        modifier = Modifier.testTag("permission_guide_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(emerald.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = emerald,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Permission needed",
                            style = MaterialTheme.typography.labelMedium,
                            color = emerald,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = spec.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = t.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Text(
                    text = spec.whyNeeded,
                    style = MaterialTheme.typography.bodyMedium,
                    color = t.textSecondary
                )

                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, t.divider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "How to turn it on",
                            style = MaterialTheme.typography.labelLarge,
                            color = t.textPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        spec.settingsPathSteps.forEachIndexed { idx, step ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(emerald.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = emerald,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = step,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = t.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                if (!spec.restrictedSettingsTip.isNullOrBlank()) {
                    Surface(
                        color = amber.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = amber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = spec.restrictedSettingsTip,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = t.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (onOpenAppInfoForRestricted != null) {
                                OutlinedButton(
                                    onClick = onOpenAppInfoForRestricted,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Open App Info (3-dot unlock)")
                                }
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onRequestRuntime != null) {
                    Button(
                        onClick = onRequestRuntime,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = emerald,
                            contentColor = Color(0xFF042218)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("perm_guide_allow_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Allow ${spec.title}", fontWeight = FontWeight.Bold)
                    }
                }

                Button(
                    onClick = onOpenSettings,
                    colors = if (onRequestRuntime == null) {
                        ButtonDefaults.buttonColors(
                            containerColor = emerald,
                            contentColor = Color(0xFF042218)
                        )
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = cardBg,
                            contentColor = t.textPrimary
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("perm_guide_open_btn")
                ) {
                    Text(spec.actionButtonLabel, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("perm_guide_dismiss_btn")
                ) {
                    Text("Not now")
                }
            }
        }
    }
}

@Composable
fun PermissionGuideBanner(
    kind: ToolPermissionKind,
    modifier: Modifier = Modifier,
    customReason: String? = null,
    onGrantedChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var showGuide by remember { mutableStateOf(false) }

    val granted = remember(tick, kind) { ToolPermissionHelper.isGranted(context, kind) }
    LaunchedEffect(granted) {
        onGrantedChange(granted)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        tick++
    }

    val runtimePerm = remember(kind) { ToolPermissionHelper.isRuntimePermission(kind) }
    val runtimeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        tick++
        if (ToolPermissionHelper.isGranted(context, kind)) {
            showGuide = false
        }
    }

    if (granted) return

    val spec = remember(kind, customReason) { ToolPermissionHelper.specFor(kind, customReason) }
    val t = droidHubTokens()
    val amber = Color(0xFFF59E0B)
    val emerald = Color(0xFF10B981)
    val bannerBg = if (t.isDark) Color(0xFF0F1C36) else t.cardSub

    Surface(
        color = bannerBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, amber.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .clickable { showGuide = true }
            .testTag("perm_banner_${kind.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(amber.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = amber,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${spec.title} required",
                    style = MaterialTheme.typography.titleSmall,
                    color = t.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = spec.whyNeeded,
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textSecondary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Tap for step-by-step guide",
                    style = MaterialTheme.typography.labelSmall,
                    color = emerald,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Button(
                onClick = { showGuide = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = emerald,
                    contentColor = Color(0xFF042218)
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("perm_banner_guide_btn_${kind.name.lowercase()}")
            ) {
                Text("Guide", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showGuide) {
        PermissionGuideSheet(
            spec = spec,
            onRequestRuntime = runtimePerm?.let { perm ->
                { runtimeLauncher.launch(perm) }
            },
            onOpenSettings = {
                ToolPermissionHelper.openSettings(context, kind)
            },
            onOpenAppInfoForRestricted = if (!spec.restrictedSettingsTip.isNullOrBlank()) {
                { ToolPermissionHelper.openSettings(context, ToolPermissionKind.APP_INFO) }
            } else null,
            onDismiss = { showGuide = false }
        )
    }
}
