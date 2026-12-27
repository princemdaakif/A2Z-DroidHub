package com.example.feature.shizuku

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WifiPassword
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.droidHubTokens
import com.example.feature.root.RootAccessState
import com.example.feature.root.RootEnvironmentInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object ObsidianSysPalette {
    val Bg: Color @Composable get() = droidHubTokens().background
    val BgAlt: Color @Composable get() = droidHubTokens().background
    val Card: Color @Composable get() = droidHubTokens().card
    val CardElevated: Color @Composable get() = droidHubTokens().cardSub
    val PillTrack: Color @Composable get() = droidHubTokens().cardSub
    val Border: Color @Composable get() = Color.Transparent
    val BorderIndigo: Color @Composable get() = Indigo.copy(alpha = 0.25f)
    val Indigo: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF7C9BFF) else Color(0xFF2447D5)
    val IndigoSolid: Color @Composable get() = droidHubTokens().heroCard
    val Violet: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFB093FF) else Color(0xFF6D28D9)
    val Cyan: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val Emerald: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF34D399) else Color(0xFF15803D)
    val Amber: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
    val Rose: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFF87171) else Color(0xFFDC2626)
    val TextPrimary: Color @Composable get() = droidHubTokens().textPrimary
    val TextSecondary: Color @Composable get() = droidHubTokens().textSecondary
}

internal enum class SystemHubMode(val label: String, val icon: ImageVector, val testTag: String) {
    SHIZUKU("Shizuku", Icons.Rounded.Security, "sys_hub_tab_shizuku"),
    ROOT("Root", Icons.Rounded.Terminal, "sys_hub_tab_root"),
    TWEAKS("Tweaks", Icons.Rounded.AutoFixHigh, "sys_hub_tab_tweaks"),
    SAFETY("Safety", Icons.Rounded.VerifiedUser, "sys_hub_tab_safety")
}

internal data class RootQuickToolItem(
    val route: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val icon: ImageVector,
    private val accentLight: Color,
    private val accentDark: Color
) {
    val accent: Color @Composable get() = if (droidHubTokens().isDark) accentDark else accentLight
}

internal val ROOT_SUITE_TOOLS = listOf(
    RootQuickToolItem("tool/root_shell", "Root Shell Console", "Interactive su terminal & quick recovery scripts", "libsu", Icons.Rounded.Terminal, Color(0xFF15803D), Color(0xFF34D399)),
    RootQuickToolItem("tool/root_module_hub", "Module Hub", "Browse, verify & flash LSPosed / Zygisk modules", "GitHub", Icons.Rounded.Extension, Color(0xFF2447D5), Color(0xFF7C9BFF)),
    RootQuickToolItem("tool/root_build_props", "Build Props Editor", "Inspect & override system properties with backup", "resetprop", Icons.Rounded.Tune, Color(0xFF0284C7), Color(0xFF38BDF8)),
    RootQuickToolItem("tool/root_module_manager", "Module Manager", "Enable, disable & manage Magisk/KSU/APatch modules", "Modules", Icons.Rounded.Build, Color(0xFF6D28D9), Color(0xFFB093FF)),
    RootQuickToolItem("tool/root_hosts_blocker", "Hosts Ad-Blocker", "Systemless /etc/hosts ad & tracker sinkhole", "Hosts", Icons.Rounded.Shield, Color(0xFF0284C7), Color(0xFF38BDF8)),
    RootQuickToolItem("tool/root_cpu_thermal", "CPU & Thermal", "Monitor governors, frequencies & thermal zones", "Kernel", Icons.Rounded.Memory, Color(0xFFB45309), Color(0xFFFBBF24)),
    RootQuickToolItem("tool/root_app_backup", "App Data Backup", "Archive APK + private data tarball locally", "Backup", Icons.Rounded.Save, Color(0xFF15803D), Color(0xFF34D399)),
    RootQuickToolItem("tool/root_debloater", "Root Debloater", "System-level bloat cleanup with restore safety", "System", Icons.Rounded.DeleteOutline, Color(0xFFDC2626), Color(0xFFF87171)),
    RootQuickToolItem("tool/root_wifi_passwords", "Wi-Fi Passwords", "View saved Wi-Fi SSID credentials securely", "Config", Icons.Rounded.WifiPassword, Color(0xFF2447D5), Color(0xFF7C9BFF)),
    RootQuickToolItem("tool/root_power_menu", "Advanced Power Menu", "Reboot, recovery, bootloader & soft restart", "Power", Icons.Rounded.PowerSettingsNew, Color(0xFFDC2626), Color(0xFFF87171))
)

@Composable
internal fun SystemHubModeSwitcher(
    selectedMode: SystemHubMode,
    snapshotCount: Int,
    onSelect: (SystemHubMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianSysPalette.PillTrack)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        SystemHubMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            val accent = when (mode) {
                SystemHubMode.SHIZUKU -> ObsidianSysPalette.Cyan
                SystemHubMode.ROOT -> ObsidianSysPalette.Rose
                SystemHubMode.TWEAKS -> ObsidianSysPalette.Indigo
                SystemHubMode.SAFETY -> ObsidianSysPalette.Emerald
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) ObsidianSysPalette.CardElevated else Color.Transparent,
                border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.55f)) else null,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(mode) }
                    .testTag(mode.testTag)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = mode.icon,
                        contentDescription = mode.label,
                        tint = if (selected) accent else ObsidianSysPalette.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) ObsidianSysPalette.TextPrimary else ObsidianSysPalette.TextSecondary,
                        maxLines = 1
                    )
                    if (mode == SystemHubMode.SAFETY && snapshotCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(ObsidianSysPalette.Emerald.copy(alpha = 0.2f))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = snapshotCount.coerceAtMost(99).toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianSysPalette.Emerald,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DualReadinessHeaderCard(
    shizukuStatus: ShizukuStatus,
    rootEnv: RootEnvironmentInfo,
    isCheckingRoot: Boolean,
    consoleOutput: String,
    onGrantShizuku: () -> Unit,
    onRefreshShizuku: () -> Unit,
    onRecheckRoot: () -> Unit,
    onOpenRootManager: () -> Unit,
    onOpenTutorials: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var wizardExpanded by remember { mutableStateOf(shizukuStatus != ShizukuStatus.READY && !rootEnv.isGranted) }

    val shizukuColor = when (shizukuStatus) {
        ShizukuStatus.READY -> ObsidianSysPalette.Emerald
        ShizukuStatus.PERMISSION_REQUIRED -> ObsidianSysPalette.Amber
        else -> ObsidianSysPalette.Rose
    }
    val shizukuLabel = when (shizukuStatus) {
        ShizukuStatus.READY -> "Shizuku Ready"
        ShizukuStatus.PERMISSION_REQUIRED -> "Grant Needed"
        ShizukuStatus.NOT_RUNNING -> "Stopped"
        ShizukuStatus.NOT_INSTALLED -> "Not Installed"
    }
    val rootColor = when (rootEnv.accessState) {
        RootAccessState.ROOT_GRANTED -> ObsidianSysPalette.Emerald
        RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> ObsidianSysPalette.Amber
        RootAccessState.NOT_ROOTED -> ObsidianSysPalette.TextSecondary
    }
    val rootLabel = when (rootEnv.accessState) {
        RootAccessState.ROOT_GRANTED -> "Root (${rootEnv.managerName})"
        RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> "Root Grant Needed"
        RootAccessState.NOT_ROOTED -> "No Root"
    }

    val shizukuSteps = remember(shizukuStatus) { SystemTweaksPolicy.evaluateShizukuReadiness(shizukuStatus) }
    val rootSteps = remember(rootEnv) { SystemTweaksPolicy.evaluateRootReadiness(rootEnv) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ObsidianSysPalette.Card,
        border = BorderStroke(1.dp, ObsidianSysPalette.BorderIndigo),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .background(Brush.verticalGradient(listOf(ObsidianSysPalette.Indigo.copy(alpha = 0.1f), Color.Transparent)))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Privileged Engine Readiness",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ObsidianSysPalette.TextPrimary
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReadinessStatusPill(label = shizukuLabel, color = shizukuColor)
                        ReadinessStatusPill(label = rootLabel, color = rootColor)
                    }
                }
                OutlinedButton(
                    onClick = { wizardExpanded = !wizardExpanded },
                    border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("sys_hub_wizard_toggle")
                ) {
                    Icon(
                        imageVector = if (wizardExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (wizardExpanded) "Hide readiness wizard" else "Show readiness wizard",
                        tint = ObsidianSysPalette.Cyan
                    )
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                    Button(
                        onClick = onGrantShizuku,
                        colors = ButtonDefaults.buttonColors(containerColor = ObsidianSysPalette.IndigoSolid, contentColor = Color.White),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("shizuku_grant_button")
                    ) { Text("Grant Shizuku") }
                } else if (shizukuStatus == ShizukuStatus.NOT_INSTALLED) {
                    Button(
                        onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))) }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ObsidianSysPalette.IndigoSolid, contentColor = Color.White),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Get Shizuku") }
                } else if (shizukuStatus == ShizukuStatus.NOT_RUNNING) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)?.let { context.startActivity(it) }
                            }
                        },
                        border = BorderStroke(1.dp, ObsidianSysPalette.Cyan.copy(alpha = 0.5f)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Open Shizuku", color = ObsidianSysPalette.Cyan) }
                }

                OutlinedButton(
                    onClick = {
                        onRefreshShizuku()
                        onRecheckRoot()
                    },
                    border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("shizuku_refresh_button")
                ) {
                    if (isCheckingRoot) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = ObsidianSysPalette.Cyan)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh status", tint = ObsidianSysPalette.Cyan, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Recheck", color = ObsidianSysPalette.TextPrimary)
                }

                OutlinedButton(
                    onClick = onOpenTutorials,
                    border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("ADB Guide", color = ObsidianSysPalette.TextPrimary)
                }
            }

            AnimatedVisibility(visible = wizardExpanded) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianSysPalette.PillTrack,
                    border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Shizuku Wireless ADB Checklist", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.Cyan)
                        shizukuSteps.forEach { step -> ReadinessStepRow(step) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                                        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) } }
                                },
                                border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.DeveloperMode, contentDescription = null, tint = ObsidianSysPalette.Cyan, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Developer Options", color = ObsidianSysPalette.TextPrimary)
                            }
                            if (rootEnv.isDetectedOrGranted && !rootEnv.isGranted) {
                                OutlinedButton(
                                    onClick = onOpenRootManager,
                                    border = BorderStroke(1.dp, ObsidianSysPalette.Amber.copy(alpha = 0.5f)),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Open Root Manager", color = ObsidianSysPalette.Amber)
                                }
                            }
                        }
                        Text("Root Stack Checklist", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.Rose)
                        rootSteps.forEach { step -> ReadinessStepRow(step) }
                    }
                }
            }

            Text(
                text = consoleOutput,
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianSysPalette.TextSecondary
            )
        }
    }
}

@Composable
private fun ReadinessStatusPill(label: String, color: Color) {
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
        }
    }
}

@Composable
private fun ReadinessStepRow(step: ReadinessStep) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = if (step.completed) ObsidianSysPalette.Emerald else ObsidianSysPalette.TextSecondary.copy(alpha = 0.45f),
            modifier = Modifier.size(16.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(step.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ObsidianSysPalette.TextPrimary)
            Text(step.detail, style = MaterialTheme.typography.labelSmall, color = ObsidianSysPalette.TextSecondary)
        }
    }
}

@Composable
internal fun RootSuiteCardList(
    rootEnv: RootEnvironmentInfo,
    isCheckingRoot: Boolean,
    onRecheckRoot: () -> Unit,
    onOpenRootManager: () -> Unit,
    onOpenToolRoute: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianSysPalette.Card,
            border = BorderStroke(1.dp, if (rootEnv.isGranted) ObsidianSysPalette.Emerald.copy(alpha = 0.4f) else ObsidianSysPalette.Rose.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(rootEnv.summaryLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary)
                Text(
                    text = "SELinux: ${rootEnv.selinuxMode} · Zygisk: ${when (rootEnv.zygiskEnabled) { true -> "On"; false -> "Off"; null -> "Unknown" }} · ${rootEnv.lsposedVariant}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianSysPalette.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRecheckRoot,
                        enabled = !isCheckingRoot,
                        colors = ButtonDefaults.buttonColors(containerColor = ObsidianSysPalette.IndigoSolid, contentColor = Color.White),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("root_suite_recheck_btn")
                    ) { Text(if (isCheckingRoot) "Checking…" else "Verify Root") }
                    OutlinedButton(
                        onClick = onOpenRootManager,
                        border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Manager App", color = ObsidianSysPalette.TextPrimary) }
                }
            }
        }

        ROOT_SUITE_TOOLS.forEach { tool ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianSysPalette.Card,
                border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onOpenToolRoute(tool.route) }
                    .testTag("root_hub_card_${tool.route.substringAfter('/')}")
            ) {
                Row(
                    modifier = Modifier
                        .background(Brush.horizontalGradient(listOf(tool.accent.copy(alpha = 0.1f), Color.Transparent)))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(tool.accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(tool.icon, contentDescription = tool.title, tint = tool.accent, modifier = Modifier.size(22.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(tool.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary)
                            Surface(shape = CircleShape, color = tool.accent.copy(alpha = 0.16f)) {
                                Text(tool.badge, style = MaterialTheme.typography.labelSmall, color = tool.accent, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                            }
                        }
                        Text(tool.subtitle, style = MaterialTheme.typography.bodySmall, color = ObsidianSysPalette.TextSecondary)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = ObsidianSysPalette.TextSecondary)
                }
            }
        }
    }
}

@Composable
internal fun TweakPresetCard(
    preset: TweakPresetSpec,
    isRunning: Boolean,
    onRequestApply: (TweakPresetSpec) -> Unit
) {
    val accent = when (preset.category) {
        TweakCategory.BATTERY -> ObsidianSysPalette.Emerald
        TweakCategory.PERFORMANCE -> ObsidianSysPalette.Cyan
        TweakCategory.PRIVACY -> ObsidianSysPalette.Violet
        TweakCategory.RESTORE -> ObsidianSysPalette.Indigo
    }
    val icon = when (preset.category) {
        TweakCategory.BATTERY -> Icons.Rounded.BatterySaver
        TweakCategory.PERFORMANCE -> Icons.Rounded.Speed
        TweakCategory.PRIVACY -> Icons.Rounded.Shield
        TweakCategory.RESTORE -> Icons.Rounded.Restore
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianSysPalette.Card,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().testTag("tweak_preset_${preset.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = preset.title, tint = accent, modifier = Modifier.size(22.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(preset.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary)
                        Surface(shape = CircleShape, color = accent.copy(alpha = 0.16f)) {
                            Text(preset.riskLevel.label, style = MaterialTheme.typography.labelSmall, color = accent, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                        }
                    }
                    Text(preset.subtitle, style = MaterialTheme.typography.bodySmall, color = ObsidianSysPalette.TextSecondary)
                }
            }
            Surface(shape = RoundedCornerShape(10.dp), color = ObsidianSysPalette.PillTrack, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = preset.commands.joinToString("\n"),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = ObsidianSysPalette.TextSecondary,
                    modifier = Modifier.padding(10.dp)
                )
            }
            Button(
                onClick = { onRequestApply(preset) },
                enabled = !isRunning,
                colors = ButtonDefaults.buttonColors(containerColor = ObsidianSysPalette.IndigoSolid, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("apply_${preset.id}")
            ) {
                Text("Backup Snapshot & Apply")
            }
        }
    }
}

@Composable
internal fun SafetySnapshotsAndLogSection(
    snapshots: Map<String, UndoSnapshot>,
    logs: List<ProActionLogEntry>,
    onRestoreSnapshot: (UndoSnapshot) -> Unit,
    onClearLogs: () -> Unit
) {
    val context = LocalContext.current
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianSysPalette.Card,
            border = BorderStroke(1.dp, ObsidianSysPalette.BorderIndigo),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Undo Snapshots (${snapshots.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary)
                if (snapshots.isEmpty()) {
                    Text(
                        "Snapshots are automatically captured right before you run tweaks or debloat actions so you can restore anytime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianSysPalette.TextSecondary
                    )
                } else {
                    snapshots.values.forEach { snap ->
                        Surface(shape = RoundedCornerShape(12.dp), color = ObsidianSysPalette.PillTrack, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(snap.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = ObsidianSysPalette.TextPrimary)
                                    Text("${snap.toolName} · ${snap.items.size} saved settings · ${fmt.format(Date(snap.timestampMs))}", style = MaterialTheme.typography.labelSmall, color = ObsidianSysPalette.TextSecondary)
                                }
                                OutlinedButton(
                                    onClick = { onRestoreSnapshot(snap) },
                                    border = BorderStroke(1.dp, ObsidianSysPalette.Emerald.copy(alpha = 0.6f)),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("restore_snap_${snap.key}")
                                ) {
                                    Icon(Icons.Rounded.Restore, contentDescription = null, tint = ObsidianSysPalette.Emerald, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Restore", color = ObsidianSysPalette.Emerald)
                                }
                            }
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianSysPalette.Card,
            border = BorderStroke(1.dp, ObsidianSysPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Shell Audit Log (${logs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary)
                    Row {
                        TextButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Pro Actions Log", ProActionsLogStore.exportText(context)))
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy log", tint = ObsidianSysPalette.Cyan, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy", color = ObsidianSysPalette.Cyan)
                        }
                        TextButton(onClick = onClearLogs) {
                            Text("Clear", color = ObsidianSysPalette.Rose)
                        }
                    }
                }
                if (logs.isEmpty()) {
                    Text("No privileged actions logged yet.", style = MaterialTheme.typography.bodySmall, color = ObsidianSysPalette.TextSecondary)
                } else {
                    logs.take(20).forEach { e ->
                        Text(
                            text = "[${fmt.format(Date(e.timestampMs))}] ${e.toolName}: ${e.command} (exit=${e.exitCode})",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = if (e.supported) ObsidianSysPalette.TextSecondary else ObsidianSysPalette.Rose,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun QuickConfirmTweakDialog(
    preset: TweakPresetSpec,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSysPalette.Card,
        title = { Text("Apply ${preset.title}?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "A pre-change Undo Snapshot will be saved first so you can restore stock values in one tap inside the Safety tab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianSysPalette.Emerald
                )
                Surface(shape = RoundedCornerShape(10.dp), color = ObsidianSysPalette.PillTrack, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = preset.commands.joinToString("\n"),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = ObsidianSysPalette.TextSecondary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = ObsidianSysPalette.IndigoSolid, contentColor = Color.White),
                modifier = Modifier.testTag("confirm_apply_tweak_btn")
            ) { Text("Backup & Run") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = ObsidianSysPalette.TextSecondary) }
        }
    )
}
