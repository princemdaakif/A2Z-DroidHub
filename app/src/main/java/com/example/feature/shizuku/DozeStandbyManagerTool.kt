package com.example.feature.shizuku

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.ui.DsCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

enum class StandbyBucketLevel(val shellArg: String, val label: String) {
    ACTIVE("active", "Active"),
    WORKING_SET("working_set", "Working set"),
    FREQUENT("frequent", "Frequent"),
    RARE("rare", "Rare"),
    RESTRICTED("restricted", "Restricted"),
    EXEMPT("exempt", "Exempt")
}

enum class DozePreset(val id: String, val label: String, val summary: String) {
    AGGRESSIVE("AGGRESSIVE", "Aggressive", "User apps -> Rare & Run-in-Background ignored"),
    BALANCED("BALANCED", "Balanced", "User apps -> Frequent & Run-in-Background allowed"),
    RELAXED("RELAXED", "Relaxed", "User apps -> Active & Run-in-Background allowed")
}

data class DozeAppState(
    val packageName: String,
    val label: String,
    val bucket: StandbyBucketLevel,
    val isWhitelisted: Boolean,
    val protectionReason: String? = null
)

object DozeStandbyEngine {
    private const val TOOL_NAME = "Doze & Standby Manager"
    private const val PREFS = "doze_standby_schedule_prefs"
    private const val WORK_NAME = "doze_standby_scheduled_preset"

    suspend fun loadAppsAndBuckets(context: Context): Pair<List<DozeAppState>, String?> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val protected = ProtectedAppsGuard.getProtectedPackages(context)
            val apps = pm.getInstalledApplications(0)
                .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || it.packageName in protected }
                .take(120)

            var errorNote: String? = null
            val bucketMap = mutableMapOf<String, StandbyBucketLevel>()
            val whitelistSet = mutableSetOf<String>()

            if (ShizukuManager.refreshStatus(context) == ShizukuStatus.READY) {
                val allBucketsRes = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, "am get-standby-bucket", timeoutSec = 20L, verified = true)
                if (allBucketsRes.isSuccess) {
                    allBucketsRes.stdout.lineSequence().forEach { line ->
                        // Format examples: "com.pkg: 10" or "com.pkg active"
                        val parts = line.trim().split(Regex("[:\\s]+"))
                        if (parts.size >= 2) {
                            bucketMap[parts[0]] = parseBucket(parts[1])
                        }
                    }
                } else {
                    errorNote = formatNotSupportedReason(allBucketsRes.stderr, "Standby buckets unavailable on this Android version.")
                }

                val wlRes = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, "dumpsys deviceidle whitelist", timeoutSec = 15L, verified = true)
                if (wlRes.isSuccess) {
                    wlRes.stdout.lineSequence().forEach { line ->
                        // e.g. "system,com.example,10123" or "user,com.example,10123"
                        val tokens = line.trim().split(",")
                        if (tokens.size >= 2 && tokens[1].contains(".")) {
                            whitelistSet += tokens[1].trim()
                        }
                    }
                }
            }

            val rows = apps.map { ai ->
                DozeAppState(
                    packageName = ai.packageName,
                    label = ai.loadLabel(pm).toString(),
                    bucket = bucketMap[ai.packageName] ?: StandbyBucketLevel.WORKING_SET,
                    isWhitelisted = ai.packageName in whitelistSet,
                    protectionReason = protected[ai.packageName]
                )
            }.sortedWith(compareBy<DozeAppState> { it.protectionReason != null }.thenBy { it.label.lowercase() })

            rows to errorNote
        }

    private fun parseBucket(token: String): StandbyBucketLevel {
        val t = token.trim().lowercase()
        return when (t) {
            "5", "exempt", "exempted" -> StandbyBucketLevel.EXEMPT
            "10", "active" -> StandbyBucketLevel.ACTIVE
            "20", "working_set", "working" -> StandbyBucketLevel.WORKING_SET
            "30", "frequent" -> StandbyBucketLevel.FREQUENT
            "40", "rare" -> StandbyBucketLevel.RARE
            "45", "restricted" -> StandbyBucketLevel.RESTRICTED
            else -> StandbyBucketLevel.WORKING_SET
        }
    }

    suspend fun setAppStandbyBucketVerified(
        context: Context,
        pkg: String,
        target: StandbyBucketLevel
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val reason = ProtectedAppsGuard.protectionReason(context, pkg)
        if (reason != null) return@withContext false to "Protected app ($reason) cannot be restricted."

        if (target == StandbyBucketLevel.RESTRICTED && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return@withContext false to "Not supported on this phone: Restricted bucket needs Android 9+."
        }

        val safePkg = pkg.replace(Regex("[^a-zA-Z0-9._]"), "")
        val prevRes = ShizukuManager.runShellCommand("am get-standby-bucket $safePkg")
        val prevBucket = prevRes.stdout.trim().ifBlank { "working_set" }
        UndoSnapshotStore.saveSnapshot(
            context = context,
            key = "doze_buckets",
            toolName = TOOL_NAME,
            title = "Standby buckets",
            items = mapOf(safePkg to prevBucket),
            preserveExisting = true
        )

        val setRes = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, "am set-standby-bucket $safePkg ${target.shellArg}")
        if (!setRes.isSuccess) {
            return@withContext false to formatNotSupportedReason(setRes.stderr.ifBlank { setRes.stdout })
        }

        val afterRes = ShizukuManager.runShellCommand("am get-standby-bucket $safePkg")
        val afterParsed = parseBucket(afterRes.stdout.lineSequence().firstOrNull().orEmpty())
        val verified = afterRes.isSuccess && (afterParsed == target || afterRes.stdout.contains(target.shellArg, true))
        ProActionsLogStore.append(
            context,
            ProActionLogEntry(
                toolName = TOOL_NAME,
                command = "am get-standby-bucket $safePkg",
                exitCode = afterRes.exitCode,
                stdout = afterRes.stdout,
                stderr = afterRes.stderr,
                verified = verified,
                supported = setRes.isSuccess
            )
        )
        if (verified) true to "Set $safePkg to ${target.label} (verified)."
        else false to "Not supported on this phone: Android kept bucket as ${afterParsed.label}."
    }

    suspend fun setDeviceIdleWhitelist(
        context: Context,
        pkg: String,
        add: Boolean
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val safePkg = pkg.replace(Regex("[^a-zA-Z0-9._]"), "")
        if (!add) {
            val reason = ProtectedAppsGuard.protectionReason(context, pkg)
            if (reason != null) return@withContext false to "Protected app ($reason) cannot be removed from whitelist."
        }
        val sign = if (add) "+" else "-"
        val cmd = "dumpsys deviceidle whitelist $sign$safePkg"
        val res = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, cmd, verified = true)
        if (!res.isSuccess) {
            return@withContext false to formatNotSupportedReason(res.stderr.ifBlank { res.stdout })
        }
        val wlCheck = ShizukuManager.runShellCommand("dumpsys deviceidle whitelist")
        val present = wlCheck.stdout.contains(",$safePkg,") || wlCheck.stdout.contains("$safePkg\n")
        val ok = if (add) present else !present
        if (ok) true to "${if (add) "Added" else "Removed"} $safePkg ${if (add) "to" else "from"} deep-sleep whitelist."
        else false to "Not supported on this phone: whitelist state did not change."
    }

    suspend fun setRunInBackground(
        context: Context,
        pkg: String,
        allow: Boolean
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val reason = ProtectedAppsGuard.protectionReason(context, pkg)
        if (!allow && reason != null) return@withContext false to "Protected app ($reason) cannot be blocked."

        val safePkg = pkg.replace(Regex("[^a-zA-Z0-9._]"), "")
        val prev = ShizukuManager.runShellCommand("cmd appops get $safePkg RUN_IN_BACKGROUND").stdout
        val prevMode = if (prev.contains("ignore", true)) "ignore" else "allow"
        UndoSnapshotStore.saveSnapshot(
            context = context,
            key = "doze_appops_bg",
            toolName = TOOL_NAME,
            title = "RUN_IN_BACKGROUND ops",
            items = mapOf(safePkg to prevMode),
            preserveExisting = true
        )

        val mode = if (allow) "allow" else "ignore"
        val res = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, "cmd appops set $safePkg RUN_IN_BACKGROUND $mode")
        if (!res.isSuccess) {
            return@withContext false to formatNotSupportedReason(res.stderr.ifBlank { res.stdout })
        }
        val verify = ShizukuManager.runShellCommand("cmd appops get $safePkg RUN_IN_BACKGROUND")
        val verified = verify.stdout.contains(mode, true)
        if (verified) true to "Run-in-background set to $mode for $safePkg."
        else false to "Not supported on this phone: appops did not report $mode."
    }

    suspend fun forceDeepSleepTest(context: Context, enable: Boolean): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val cmd = if (enable) "dumpsys deviceidle force-idle" else "dumpsys deviceidle unforce"
            val res = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, cmd, verified = true)
            if (!res.isSuccess) {
                return@withContext false to formatNotSupportedReason(res.stderr.ifBlank { res.stdout })
            }
            val check = ShizukuManager.runShellCommand("dumpsys deviceidle get deep")
            val state = check.stdout.trim()
            true to if (enable) "Forced deep sleep (state: ${state.ifBlank { "IDLE" }}). Tap Undo to exit test." else "Exited deep sleep test (state: ${state.ifBlank { "ACTIVE" }})."
        }

    suspend fun applyPreset(context: Context, preset: DozePreset, packages: List<String>? = null): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            if (ShizukuManager.refreshStatus(context) != ShizukuStatus.READY) {
                return@withContext false to "Shizuku is not active or permission was not granted."
            }
            val pm = context.packageManager
            val targets = (packages ?: pm.getInstalledApplications(0)
                .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
                .map { it.packageName }
                .take(40))
                .filter { !ProtectedAppsGuard.isProtected(context, it) }

            val targetBucket = when (preset) {
                DozePreset.AGGRESSIVE -> StandbyBucketLevel.RARE
                DozePreset.BALANCED -> StandbyBucketLevel.FREQUENT
                DozePreset.RELAXED -> StandbyBucketLevel.ACTIVE
            }
            val allowBg = preset != DozePreset.AGGRESSIVE

            var updated = 0
            targets.forEach { pkg ->
                val (ok, _) = setAppStandbyBucketVerified(context, pkg, targetBucket)
                setRunInBackground(context, pkg, allowBg)
                if (ok) updated++
            }
            true to "Applied ${preset.label} preset to $updated/${targets.size} non-protected apps."
        }

    suspend fun undoSnapshots(context: Context): String = withContext(Dispatchers.IO) {
        var count = 0
        UndoSnapshotStore.getSnapshot(context, "doze_buckets")?.items?.forEach { (pkg, prev) ->
            val target = parseBucket(prev)
            val res = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, "am set-standby-bucket $pkg ${target.shellArg}", verified = true)
            if (res.isSuccess) count++
        }
        UndoSnapshotStore.getSnapshot(context, "doze_appops_bg")?.items?.forEach { (pkg, prev) ->
            ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, "cmd appops set $pkg RUN_IN_BACKGROUND $prev", verified = true)
        }
        UndoSnapshotStore.removeSnapshot(context, "doze_buckets")
        UndoSnapshotStore.removeSnapshot(context, "doze_appops_bg")
        "Restored $count standby bucket entries from snapshot."
    }

    fun isScheduleEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("sched_on", false)

    fun getScheduledPreset(context: Context): DozePreset {
        val id = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("sched_preset", DozePreset.BALANCED.id)
        return DozePreset.entries.firstOrNull { it.id == id } ?: DozePreset.BALANCED
    }

    fun setSchedule(context: Context, enabled: Boolean, preset: DozePreset) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("sched_on", enabled)
            .putString("sched_preset", preset.id)
            .apply()
        val wm = WorkManager.getInstance(context.applicationContext)
        if (enabled) {
            val req = PeriodicWorkRequestBuilder<DozeStandbyScheduleWorker>(6, TimeUnit.HOURS).build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        } else {
            wm.cancelUniqueWork(WORK_NAME)
        }
    }
}

class DozeStandbyScheduleWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        if (!DozeStandbyEngine.isScheduleEnabled(applicationContext)) return Result.success()
        val preset = DozeStandbyEngine.getScheduledPreset(applicationContext)
        DozeStandbyEngine.applyPreset(applicationContext, preset)
        return Result.success()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DozeStandbyManagerToolScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shizukuStatus by remember { mutableStateOf(ShizukuManager.refreshStatus(context)) }
    var apps by remember { mutableStateOf<List<DozeAppState>>(emptyList()) }
    var selectedPkgs by remember { mutableStateOf<Set<String>>(emptySet()) }
    var searchQuery by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var deepSleepActive by remember { mutableStateOf(false) }
    var scheduleEnabled by remember { mutableStateOf(DozeStandbyEngine.isScheduleEnabled(context)) }
    var schedulePreset by remember { mutableStateOf(DozeStandbyEngine.getScheduledPreset(context)) }
    val snapshots by UndoSnapshotStore.snapshots.collectAsStateWithLifecycle()

    BackHandler(onBack = onBack)

    fun refreshList() {
        scope.launch {
            busy = true
            val (rows, err) = DozeStandbyEngine.loadAppsAndBuckets(context)
            apps = rows
            if (err != null) statusMessage = err
            busy = false
        }
    }

    LaunchedEffect(Unit) {
        shizukuStatus = ShizukuManager.refreshStatus(context)
        if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
            ShizukuManager.requestPermission()
        }
        refreshList()
    }

    val debouncedQueryState = remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            debouncedQueryState.value = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedQueryState.value = q
        }
    }
    val q = debouncedQueryState.value
    val filtered = remember(apps, q) {
        apps.filter {
            q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }.take(60)
    }

    Column(modifier = modifier.fillMaxSize().testTag("doze_standby_screen")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Doze & Standby Manager", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                    SubtleStatusChip("PRO")
                }
                Text(
                    "App standby buckets, deep-sleep whitelist & background limits",
                    style = DsType.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (shizukuStatus != ShizukuStatus.READY) {
                item {
                    DsCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = DsColors.Warning)
                            Text("Authorize Shizuku to manage Doze buckets and whitelist.", style = DsType.bodySmall, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = {
                                ShizukuManager.requestPermission()
                                shizukuStatus = ShizukuManager.refreshStatus(context)
                            }) { Text("Authorize") }
                        }
                    }
                }
            }

            statusMessage?.let { msg ->
                item {
                    Surface(
                        color = if (msg.startsWith("Not supported", true) || msg.contains("Protected", true))
                            MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(msg, style = DsType.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            // Presets + Deep Sleep Test + Undo
            item {
                DsCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("One-tap Battery Presets", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DozePreset.entries.forEach { preset ->
                                FilledTonalButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            val (_, msg) = DozeStandbyEngine.applyPreset(context, preset)
                                            statusMessage = msg
                                            refreshList()
                                        }
                                    }
                                ) { Text(preset.label) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                enabled = !busy,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        val next = !deepSleepActive
                                        val (ok, msg) = DozeStandbyEngine.forceDeepSleepTest(context, next)
                                        if (ok) deepSleepActive = next
                                        statusMessage = msg
                                        busy = false
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Bedtime, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text(if (deepSleepActive) "Undo deep sleep" else "Force deep sleep test")
                            }
                            if (snapshots.containsKey("doze_buckets") || snapshots.containsKey("doze_appops_bg")) {
                                Button(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            statusMessage = DozeStandbyEngine.undoSnapshots(context)
                                            refreshList()
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Undo all")
                                }
                            }
                        }
                    }
                }
            }

            // Schedule card
            item {
                DsCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text("Periodic Standby Schedule", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("Re-apply chosen preset every 6 hours (also usable in Automation).", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Switch(
                                checked = scheduleEnabled,
                                onCheckedChange = { on ->
                                    scheduleEnabled = on
                                    DozeStandbyEngine.setSchedule(context, on, schedulePreset)
                                }
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DozePreset.entries.forEach { p ->
                                FilterChip(
                                    selected = schedulePreset == p,
                                    onClick = {
                                        schedulePreset = p
                                        if (scheduleEnabled) DozeStandbyEngine.setSchedule(context, true, p)
                                    },
                                    label = { Text(p.label) }
                                )
                            }
                        }
                    }
                }
            }

            if (selectedPkgs.isNotEmpty()) {
                item {
                    DsCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Bulk action for ${selectedPkgs.size} selected app(s)", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    StandbyBucketLevel.ACTIVE,
                                    StandbyBucketLevel.WORKING_SET,
                                    StandbyBucketLevel.FREQUENT,
                                    StandbyBucketLevel.RARE,
                                    StandbyBucketLevel.RESTRICTED
                                ).forEach { b ->
                                    FilledTonalButton(
                                        enabled = !busy,
                                        onClick = {
                                            scope.launch {
                                                busy = true
                                                var okCount = 0
                                                selectedPkgs.forEach { pkg ->
                                                    val (ok, _) = DozeStandbyEngine.setAppStandbyBucketVerified(context, pkg, b)
                                                    if (ok) okCount++
                                                }
                                                statusMessage = "Bulk set $okCount/${selectedPkgs.size} apps to ${b.label}."
                                                selectedPkgs = emptySet()
                                                refreshList()
                                            }
                                        }
                                    ) { Text(b.label) }
                                }
                            }
                        }
                    }
                }
            }

            item {
                DsSectionHeader("Apps (${apps.size})")
            }
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            items(filtered, key = { it.packageName }) { app ->
                val isProtected = app.protectionReason != null
                DsCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!isProtected) {
                                Checkbox(
                                    checked = app.packageName in selectedPkgs,
                                    onCheckedChange = { chk ->
                                        selectedPkgs = if (chk) selectedPkgs + app.packageName else selectedPkgs - app.packageName
                                    }
                                )
                            } else {
                                Icon(Icons.Rounded.Lock, contentDescription = "Protected", tint = DsColors.Warning, modifier = Modifier.size(20.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${app.packageName} • Bucket: ${app.bucket.label}${if (app.isWhitelisted) " • Whitelisted" else ""}",
                                    style = DsType.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (isProtected) {
                                    Text("Protected (${app.protectionReason})", style = DsType.labelSmall, color = DsColors.Warning)
                                }
                            }
                        }
                        if (!isProtected) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    StandbyBucketLevel.ACTIVE,
                                    StandbyBucketLevel.WORKING_SET,
                                    StandbyBucketLevel.FREQUENT,
                                    StandbyBucketLevel.RARE,
                                    StandbyBucketLevel.RESTRICTED
                                ).forEach { b ->
                                    FilterChip(
                                        selected = app.bucket == b,
                                        enabled = !busy,
                                        onClick = {
                                            scope.launch {
                                                busy = true
                                                val (_, msg) = DozeStandbyEngine.setAppStandbyBucketVerified(context, app.packageName, b)
                                                statusMessage = msg
                                                refreshList()
                                            }
                                        },
                                        label = { Text(b.label) }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            val (_, msg) = DozeStandbyEngine.setDeviceIdleWhitelist(context, app.packageName, !app.isWhitelisted)
                                            statusMessage = msg
                                            refreshList()
                                        }
                                    }
                                ) {
                                    Text(if (app.isWhitelisted) "Remove Whitelist" else "Add Whitelist")
                                }
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            val (_, msg) = DozeStandbyEngine.setRunInBackground(context, app.packageName, false)
                                            statusMessage = msg
                                            busy = false
                                        }
                                    }
                                ) { Text("Block BG") }
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            val (_, msg) = DozeStandbyEngine.setRunInBackground(context, app.packageName, true)
                                            statusMessage = msg
                                            busy = false
                                        }
                                    }
                                ) { Text("Allow BG") }
                            }
                        }
                    }
                }
            }
        }
    }
}
