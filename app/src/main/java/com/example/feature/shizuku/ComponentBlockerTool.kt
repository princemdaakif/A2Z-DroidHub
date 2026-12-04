package com.example.feature.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DsCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ComponentGroup(val title: String) {
    BOOT_AUTOSTART("Boot and auto-start"),
    BACKGROUND_SERVICES("Background services"),
    ADS_TRACKERS("Ads and trackers"),
    OTHER("Other components")
}

enum class ComponentKind(val label: String) {
    RECEIVER("Receiver"),
    SERVICE("Service"),
    ACTIVITY("Activity"),
    PROVIDER("Provider")
}

data class AppComponentEntry(
    val packageName: String,
    val className: String,
    val kind: ComponentKind,
    val group: ComponentGroup,
    val dangerLevel: String,
    val dangerNote: String,
    val enabledSetting: Int,
    val isCurrentlyEnabled: Boolean
) {
    val shortName: String get() = className.substringAfterLast('.')
}

private val AD_AND_TRACKER_PREFIXES = listOf(
    "com.google.android.gms.ads",
    "com.google.ads",
    "com.google.firebase.analytics",
    "com.google.android.datatransport",
    "com.google.android.gms.measurement",
    "com.facebook.ads",
    "com.facebook.appevents",
    "com.applovin",
    "com.unity3d.ads",
    "com.ironsource",
    "com.vungle",
    "com.chartboost",
    "com.mopub",
    "com.inmobi",
    "com.tapjoy",
    "com.adcolony",
    "com.bytedance.sdk.openadsdk",
    "com.mbridge",
    "com.adjust.sdk",
    "com.appsflyer",
    "io.branch",
    "com.mixpanel",
    "com.amplitude",
    "com.flurry",
    "com.crashlytics",
    "com.google.firebase.crashlytics",
    "com.onesignal",
    "com.braze",
    "io.sentry",
    "com.bugsnag",
    "com.yandex.metrica",
    "com.huawei.hms.ads"
)

private val BOOT_NAME_HINTS = listOf(
    "boot", "startup", "autostart", "connectivity", "alarm", "scheduler", "reschedule",
    "workmanager", "androidx.work", "installreferrer", "powerconnected"
)

object ComponentBlockerEngine {
    private const val TOOL_NAME = "Component Blocker"

    fun loadAppComponents(context: Context, packageName: String): List<AppComponentEntry> {
        val pm = context.packageManager
        val flags = (PackageManager.GET_RECEIVERS or
            PackageManager.GET_SERVICES or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_PROVIDERS or
            PackageManager.MATCH_DISABLED_COMPONENTS).toLong()
        val info: PackageInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags.toInt())
            }
        }.getOrNull() ?: return emptyList()

        val result = mutableListOf<AppComponentEntry>()
        info.receivers?.forEach {
            result += buildEntry(pm, packageName, it.name, ComponentKind.RECEIVER, it.enabled, it.exported)
        }
        info.services?.forEach {
            result += buildEntry(pm, packageName, it.name, ComponentKind.SERVICE, it.enabled, it.exported)
        }
        info.activities?.forEach {
            result += buildEntry(pm, packageName, it.name, ComponentKind.ACTIVITY, it.enabled, it.exported)
        }
        info.providers?.forEach {
            result += buildEntry(pm, packageName, it.name, ComponentKind.PROVIDER, it.enabled, it.exported)
        }
        return result.distinctBy { it.className }
            .sortedWith(compareBy<AppComponentEntry> { it.group.ordinal }.thenBy { it.shortName.lowercase() })
    }

    private fun buildEntry(
        pm: PackageManager,
        pkg: String,
        className: String,
        kind: ComponentKind,
        defaultEnabled: Boolean,
        exported: Boolean
    ): AppComponentEntry {
        val lower = className.lowercase()
        val isAdTracker = AD_AND_TRACKER_PREFIXES.any { lower.startsWith(it) || lower.contains(".$it.") }
        val isBootLike = kind == ComponentKind.RECEIVER || BOOT_NAME_HINTS.any { lower.contains(it) }
        val group = when {
            isAdTracker -> ComponentGroup.ADS_TRACKERS
            isBootLike -> ComponentGroup.BOOT_AUTOSTART
            kind == ComponentKind.SERVICE -> ComponentGroup.BACKGROUND_SERVICES
            else -> ComponentGroup.OTHER
        }

        val (danger, note) = when {
            isAdTracker -> "Low risk" to "Ad or telemetry component; usually safe to disable."
            kind == ComponentKind.RECEIVER -> "Medium risk" to "Stops background triggers or auto-start events."
            kind == ComponentKind.SERVICE -> "Medium risk" to "May stop background sync, media, or notifications."
            kind == ComponentKind.ACTIVITY -> "High risk" to if (exported) "User screen; disabling hides part of the app." else "Internal screen; disabling may crash navigation."
            else -> "High risk" to "Content provider; disabling can cause the app or data sharing to crash."
        }

        val setting = runCatching {
            pm.getComponentEnabledSetting(ComponentName(pkg, className))
        }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)

        val currentEnabled = when (setting) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER -> false
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> defaultEnabled
        }

        return AppComponentEntry(
            packageName = pkg,
            className = className,
            kind = kind,
            group = group,
            dangerLevel = danger,
            dangerNote = note,
            enabledSetting = setting,
            isCurrentlyEnabled = currentEnabled
        )
    }

    suspend fun setComponentEnabledVerified(
        context: Context,
        entry: AppComponentEntry,
        enable: Boolean
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val reason = ProtectedAppsGuard.protectionReason(context, entry.packageName)
        if (reason != null) {
            return@withContext false to "Protected app ($reason) can never be modified."
        }

        // Save undo snapshot before changing anything
        UndoSnapshotStore.saveSnapshot(
            context = context,
            key = "comp_${entry.packageName}",
            toolName = TOOL_NAME,
            title = "Components (${entry.packageName})",
            items = mapOf(entry.className to if (entry.isCurrentlyEnabled) "enabled" else "disabled"),
            preserveExisting = true
        )

        val safePkg = entry.packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        val safeCls = entry.className.replace(Regex("[^a-zA-Z0-9._$]"), "")
        val verb = if (enable) "enable" else "disable"
        val cmd = "pm $verb '$safePkg/$safeCls'"
        val res = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, cmd)
        if (!res.isSuccess) {
            return@withContext false to formatNotSupportedReason(res.stderr.ifBlank { res.stdout })
        }

        // Verify new state via PackageManager
        val actualSetting = runCatching {
            context.packageManager.getComponentEnabledSetting(ComponentName(entry.packageName, entry.className))
        }.getOrDefault(-1)
        val verified = if (enable) {
            actualSetting == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                actualSetting == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        } else {
            actualSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                actualSetting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
        }
        ProActionsLogStore.append(
            context,
            ProActionLogEntry(
                toolName = TOOL_NAME,
                command = "verify-component $safePkg/$safeCls",
                exitCode = if (verified) 0 else 1,
                stdout = "setting=$actualSetting",
                stderr = if (verified) "" else "Component state did not reflect change",
                verified = verified,
                supported = verified
            )
        )
        if (verified) {
            true to "${entry.shortName} ${if (enable) "enabled" else "disabled"} and verified."
        } else {
            false to "Not supported on this phone: system kept component unchanged after pm $verb."
        }
    }

    suspend fun restoreAllForApp(context: Context, packageName: String): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val snap = UndoSnapshotStore.getSnapshot(context, "comp_$packageName")
            if (snap == null || snap.items.isEmpty()) {
                return@withContext false to "No saved undo snapshot for $packageName."
            }
            var okCount = 0
            snap.items.forEach { (cls, prevState) ->
                val enable = prevState != "disabled"
                val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
                val safeCls = cls.replace(Regex("[^a-zA-Z0-9._$]"), "")
                val cmd = if (enable) "pm default-state '$safePkg/$safeCls' || pm enable '$safePkg/$safeCls'" else "pm disable '$safePkg/$safeCls'"
                val res = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, cmd, verified = true, note = "Restore from snapshot")
                if (res.isSuccess) okCount++
            }
            UndoSnapshotStore.removeSnapshot(context, "comp_$packageName")
            true to "Restored $okCount/${snap.items.size} components to original state."
        }
}

@Composable
fun ComponentBlockerToolScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shizukuStatus by remember { mutableStateOf(ShizukuManager.refreshStatus(context)) }
    var appQuery by remember { mutableStateOf("") }
    var compQuery by remember { mutableStateOf("") }
    var selectedPkg by remember { mutableStateOf<Pair<String, String>?>(null) } // pkg to label
    var installedApps by remember { mutableStateOf<List<Triple<String, String, String?>>>(emptyList()) }
    var components by remember { mutableStateOf<List<AppComponentEntry>>(emptyList()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val snapshots by UndoSnapshotStore.snapshots.collectAsStateWithLifecycle()

    BackHandler {
        if (selectedPkg != null) selectedPkg = null else onBack()
    }

    LaunchedEffect(Unit) {
        shizukuStatus = ShizukuManager.refreshStatus(context)
        if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
            ShizukuManager.requestPermission()
        }
        installedApps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val protected = ProtectedAppsGuard.getProtectedPackages(context)
            pm.getInstalledApplications(0).map { ai ->
                Triple(ai.packageName, ai.loadLabel(pm).toString(), protected[ai.packageName])
            }.sortedWith(compareBy<Triple<String, String, String?>> { it.third != null }.thenBy { it.second.lowercase() })
        }
    }

    LaunchedEffect(selectedPkg) {
        val pkg = selectedPkg?.first ?: return@LaunchedEffect
        busy = true
        components = withContext(Dispatchers.IO) {
            ComponentBlockerEngine.loadAppComponents(context, pkg)
        }
        busy = false
    }

    Column(modifier = modifier.fillMaxSize().testTag("component_blocker_screen")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = { if (selectedPkg != null) selectedPkg = null else onBack() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(selectedPkg?.second ?: "Component Blocker", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                    SubtleStatusChip("PRO")
                }
                Text(
                    selectedPkg?.first ?: "Pick an app to inspect receivers, services & ad/tracker SDKs",
                    style = DsType.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (shizukuStatus != ShizukuStatus.READY) {
            DsCard(modifier = Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = DsColors.Warning)
                    Text("Shizuku permission is required to enable/disable app components.", style = DsType.bodySmall, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        ShizukuManager.requestPermission()
                        shizukuStatus = ShizukuManager.refreshStatus(context)
                    }) { Text("Authorize") }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        statusMessage?.let { msg ->
            Surface(
                color = if (msg.startsWith("Not supported", true) || msg.contains("Protected", true))
                    MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text(msg, style = DsType.bodySmall, modifier = Modifier.padding(12.dp))
            }
        }

        if (selectedPkg == null) {
            OutlinedTextField(
                value = appQuery,
                onValueChange = { appQuery = it },
                label = { Text("Search apps") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            )
            val filtered = remember(installedApps, appQuery) {
                val q = appQuery.trim().lowercase()
                if (q.isEmpty()) installedApps.take(80)
                else installedApps.filter { it.second.lowercase().contains(q) || it.first.lowercase().contains(q) }.take(80)
            }
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.first }) { (pkg, label, protReason) ->
                    DsCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = protReason == null) { selectedPkg = pkg to label }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(label, style = DsType.titleSmall, fontWeight = FontWeight.Medium)
                                Text(pkg, style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (protReason != null) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Rounded.Lock, contentDescription = "Protected", modifier = Modifier.size(16.dp), tint = DsColors.Warning)
                                    Text("Protected", style = DsType.labelSmall, color = DsColors.Warning)
                                }
                            } else {
                                Text("Inspect", style = DsType.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        } else {
            val pkg = selectedPkg!!.first
            val hasSnapshot = snapshots.containsKey("comp_$pkg")
            val filteredComps = remember(components, compQuery) {
                val q = compQuery.trim().lowercase()
                if (q.isEmpty()) components else components.filter {
                    it.className.lowercase().contains(q) || it.group.title.lowercase().contains(q)
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    DsCard(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Text(
                                "Warning: Blocking internal services, activities, or providers can stop notifications or break the app. Undo snapshots are saved automatically before any change.",
                                style = DsType.bodySmall
                            )
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            enabled = !busy,
                            onClick = {
                                val targets = components.filter { it.group == ComponentGroup.BOOT_AUTOSTART && it.isCurrentlyEnabled }
                                scope.launch {
                                    busy = true
                                    var ok = 0
                                    var lastErr: String? = null
                                    targets.forEach { entry ->
                                        val (s, m) = ComponentBlockerEngine.setComponentEnabledVerified(context, entry, false)
                                        if (s) ok++ else lastErr = m
                                    }
                                    components = withContext(Dispatchers.IO) { ComponentBlockerEngine.loadAppComponents(context, pkg) }
                                    statusMessage = if (ok > 0) "Stopped $ok/${targets.size} auto-start components." else lastErr ?: "No active auto-start receivers found."
                                    busy = false
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Stop auto-start") }

                        FilledTonalButton(
                            enabled = !busy,
                            onClick = {
                                val targets = components.filter { it.group == ComponentGroup.ADS_TRACKERS && it.isCurrentlyEnabled }
                                scope.launch {
                                    busy = true
                                    var ok = 0
                                    var lastErr: String? = null
                                    targets.forEach { entry ->
                                        val (s, m) = ComponentBlockerEngine.setComponentEnabledVerified(context, entry, false)
                                        if (s) ok++ else lastErr = m
                                    }
                                    components = withContext(Dispatchers.IO) { ComponentBlockerEngine.loadAppComponents(context, pkg) }
                                    statusMessage = if (ok > 0) "Blocked $ok/${targets.size} ad/tracker components." else lastErr ?: "No matching ad/tracker components active."
                                    busy = false
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Block ads & trackers") }
                    }
                }
                if (hasSnapshot) {
                    item {
                        Button(
                            enabled = !busy,
                            onClick = {
                                scope.launch {
                                    busy = true
                                    val (_, msg) = ComponentBlockerEngine.restoreAllForApp(context, pkg)
                                    components = withContext(Dispatchers.IO) { ComponentBlockerEngine.loadAppComponents(context, pkg) }
                                    statusMessage = msg
                                    busy = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("component_restore_all_btn")
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Restore all for this app")
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = compQuery,
                        onValueChange = { compQuery = it },
                        label = { Text("Search components (${components.size})") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("component_search_input")
                    )
                }

                ComponentGroup.entries.forEach { group ->
                    val groupItems = filteredComps.filter { it.group == group }
                    if (groupItems.isNotEmpty()) {
                        item(key = "hdr_${group.name}") {
                            DsSectionHeader("${group.title} (${groupItems.size})")
                        }
                        items(groupItems.take(60), key = { "${group.name}_${it.className}" }) { comp ->
                            DsCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(comp.shortName, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(comp.className, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${comp.kind.label} • ${if (comp.isCurrentlyEnabled) "Enabled" else "Blocked"} • ${comp.dangerLevel}",
                                            style = DsType.labelSmall,
                                            color = if (comp.isCurrentlyEnabled) MaterialTheme.colorScheme.primary else DsColors.Warning
                                        )
                                        Text(comp.dangerNote, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = comp.isCurrentlyEnabled,
                                        enabled = !busy,
                                        onCheckedChange = { enable ->
                                            scope.launch {
                                                busy = true
                                                val (_, msg) = ComponentBlockerEngine.setComponentEnabledVerified(context, comp, enable)
                                                statusMessage = msg
                                                components = withContext(Dispatchers.IO) { ComponentBlockerEngine.loadAppComponents(context, pkg) }
                                                busy = false
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
