package com.example.feature.shizuku

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import com.example.core.ui.DsCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ScheduledBackgroundJob(
    val jobId: Int,
    val packageName: String,
    val appLabel: String,
    val serviceName: String,
    val constraints: List<String>,
    val nextRunSummary: String,
    val mayReschedule: Boolean,
    val protectionReason: String? = null
)

object BackgroundJobEngine {
    private const val TOOL_NAME = "Background Job Manager"

    suspend fun loadJobs(context: Context): Pair<List<ScheduledBackgroundJob>, String?> =
        withContext(Dispatchers.IO) {
            if (ShizukuManager.refreshStatus(context) != ShizukuStatus.READY) {
                return@withContext emptyList<ScheduledBackgroundJob>() to "Authorize Shizuku to read scheduled background jobs."
            }
            val dumpRes = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, "dumpsys jobscheduler", timeoutSec = 25L, verified = true)
            if (!dumpRes.isSuccess) {
                return@withContext emptyList<ScheduledBackgroundJob>() to formatNotSupportedReason(dumpRes.stderr.ifBlank { dumpRes.stdout })
            }

            val pm = context.packageManager
            val protected = ProtectedAppsGuard.getProtectedPackages(context)
            val jobs = mutableListOf<ScheduledBackgroundJob>()

            var curPkg: String? = null
            var curJobId: Int? = null
            var curService = ""
            var curNextRun = "Scheduled"
            val curConstraints = mutableListOf<String>()
            var curReschedule = false

            fun flushJob() {
                val p = curPkg
                val jid = curJobId
                if (!p.isNullOrBlank() && jid != null) {
                    val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() }.getOrDefault(p)
                    jobs += ScheduledBackgroundJob(
                        jobId = jid,
                        packageName = p,
                        appLabel = label,
                        serviceName = curService.ifBlank { "ScheduledService" },
                        constraints = curConstraints.distinct(),
                        nextRunSummary = curNextRun,
                        mayReschedule = curReschedule,
                        protectionReason = protected[p]
                    )
                }
                curPkg = null
                curJobId = null
                curService = ""
                curNextRun = "Scheduled"
                curConstraints.clear()
                curReschedule = false
            }

            dumpRes.stdout.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                val jobHeader = Regex("""JOB\s+#(?:u\d+a\d+|system|\d+)/(-?\d+):""").find(line)
                if (jobHeader != null) {
                    flushJob()
                    curJobId = jobHeader.groupValues[1].toIntOrNull()
                    return@forEach
                }
                if (curJobId != null) {
                    if (line.startsWith("Service:") || line.contains("Source:")) {
                        val comp = Regex("([a-zA-Z0-9._]+)/([a-zA-Z0-9.\$_]+)").find(line)
                        if (comp != null) {
                            curPkg = comp.groupValues[1]
                            curService = comp.groupValues[2].substringAfterLast('.')
                            if (curService.contains("Work", true) || curService.contains("Sync", true) || curService.contains("Gcm", true)) {
                                curReschedule = true
                            }
                        }
                    } else if (curPkg == null && line.contains("/") && line.contains(".")) {
                        val comp = Regex("([a-zA-Z0-9._]+)/([a-zA-Z0-9.\$_]+)").find(line)
                        if (comp != null) {
                            curPkg = comp.groupValues[1]
                            curService = comp.groupValues[2].substringAfterLast('.')
                        }
                    }
                    if (line.contains("Required constraints:", true)) {
                        listOf("CHARGING", "IDLE", "CONNECTIVITY", "UNMETERED", "BATTERY_NOT_LOW", "STORAGE_NOT_LOW").forEach { c ->
                            if (line.contains(c, true)) curConstraints += c.lowercase().replace('_', ' ')
                        }
                    }
                    if (line.contains("PERSISTED", true) || line.contains("PERIODIC", true)) {
                        curReschedule = true
                        curConstraints += if (line.contains("PERIODIC", true)) "periodic" else "persisted"
                    }
                    if (line.contains("Run time:", true) || line.contains("Earliest:", true) || line.contains("Latest:", true)) {
                        curNextRun = line.take(70)
                    }
                }
            }
            flushJob()

            val distinctJobs = jobs.distinctBy { "${it.packageName}#${it.jobId}" }
                .sortedWith(compareBy<ScheduledBackgroundJob> { it.protectionReason != null }.thenBy { it.appLabel.lowercase() }.thenBy { it.jobId })
            val note = if (distinctJobs.isEmpty()) "No active jobs parsed from dumpsys jobscheduler on this device." else null
            distinctJobs to note
        }

    suspend fun cancelJobVerified(context: Context, job: ScheduledBackgroundJob): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            if (job.protectionReason != null) {
                return@withContext false to "Protected app (${job.protectionReason}) jobs cannot be cancelled."
            }
            UndoSnapshotStore.saveSnapshot(
                context = context,
                key = "job_${job.packageName}_${job.jobId}",
                toolName = TOOL_NAME,
                title = "Job #${job.jobId} (${job.packageName})",
                items = mapOf("service" to job.serviceName, "pkg" to job.packageName)
            )
            val safePkg = job.packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
            val cmd = "cmd jobscheduler cancel $safePkg ${job.jobId}"
            val res = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, cmd)
            if (!res.isSuccess) {
                return@withContext false to formatNotSupportedReason(res.stderr.ifBlank { res.stdout })
            }
            val verify = ShizukuManager.runShellCommand("cmd jobscheduler get-job-state $safePkg ${job.jobId}")
            val gone = verify.stdout.contains("unknown", true) || !verify.isSuccess
            ProActionsLogStore.append(
                context,
                ProActionLogEntry(
                    toolName = TOOL_NAME,
                    command = "verify-cancel $safePkg ${job.jobId}",
                    exitCode = verify.exitCode,
                    stdout = verify.stdout,
                    stderr = verify.stderr,
                    verified = gone,
                    supported = res.isSuccess
                )
            )
            true to if (gone) "Cancelled job #${job.jobId} (verified)." else "Cancel sent; Android or WorkManager may reschedule it unless app is restricted."
        }

    suspend fun runJobNowVerified(context: Context, job: ScheduledBackgroundJob): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val safePkg = job.packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
            val cmd = "cmd jobscheduler run -f $safePkg ${job.jobId}"
            val res = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, cmd, verified = true)
            if (!res.isSuccess) {
                return@withContext false to formatNotSupportedReason(res.stderr.ifBlank { res.stdout })
            }
            true to "Triggered job #${job.jobId} to run now."
        }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackgroundJobManagerToolScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shizukuStatus by remember { mutableStateOf(ShizukuManager.refreshStatus(context)) }
    var jobs by remember { mutableStateOf<List<ScheduledBackgroundJob>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    fun refresh() {
        scope.launch {
            busy = true
            val (list, note) = BackgroundJobEngine.loadJobs(context)
            jobs = list
            if (note != null) statusMessage = note
            busy = false
        }
    }

    LaunchedEffect(Unit) {
        shizukuStatus = ShizukuManager.refreshStatus(context)
        if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
            ShizukuManager.requestPermission()
        }
        refresh()
    }

    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedQuery = q
        }
    }

    val filtered = remember(jobs, debouncedQuery) {
        val q = debouncedQuery
        if (q.isEmpty()) jobs else jobs.filter {
            it.appLabel.lowercase().contains(q) ||
                it.packageName.lowercase().contains(q) ||
                it.serviceName.lowercase().contains(q)
        }
    }

    Column(modifier = modifier.fillMaxSize().testTag("job_manager_screen")) {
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
                    Text("Background Job Manager", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                    SubtleStatusChip("PRO")
                }
                Text("Inspect, run, cancel or restrict JobScheduler tasks", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { refresh() }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (shizukuStatus != ShizukuStatus.READY) {
                item {
                    DsCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = DsColors.Warning)
                            Text("Authorize Shizuku to manage scheduled background jobs.", style = DsType.bodySmall, modifier = Modifier.weight(1f))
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

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search jobs by app or service (${jobs.size})") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("job_search_input")
                )
            }

            item { DsSectionHeader("Scheduled Jobs (${filtered.size})") }

            items(filtered.take(80), key = { "${it.packageName}#${it.jobId}" }) { job ->
                val isProt = job.protectionReason != null
                DsCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${job.appLabel} • #${job.jobId}", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                    if (job.mayReschedule) {
                                        SubtleStatusChip("may reschedule")
                                    }
                                }
                                Text("${job.packageName} (${job.serviceName})", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "Constraints: ${job.constraints.joinToString(", ").ifBlank { "none" }}",
                                    style = DsType.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(job.nextRunSummary, style = DsType.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            if (isProt) {
                                Icon(Icons.Rounded.Lock, contentDescription = "Protected", tint = DsColors.Warning)
                            }
                        }

                        if (!isProt) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            val (_, msg) = BackgroundJobEngine.cancelJobVerified(context, job)
                                            statusMessage = msg
                                            refresh()
                                        }
                                    }
                                ) { Text("Cancel job") }

                                FilledTonalButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            val (_, msg) = BackgroundJobEngine.runJobNowVerified(context, job)
                                            statusMessage = msg
                                            busy = false
                                        }
                                    }
                                ) { Text("Run now") }

                                Button(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            val (_, msg1) = DozeStandbyEngine.setRunInBackground(context, job.packageName, false)
                                            DozeStandbyEngine.setAppStandbyBucketVerified(context, job.packageName, StandbyBucketLevel.RESTRICTED)
                                            statusMessage = msg1
                                            busy = false
                                        }
                                    }
                                ) { Text("Restrict") }
                            }
                        } else {
                            Text("Protected (${job.protectionReason}) — cannot cancel or restrict.", style = DsType.labelSmall, color = DsColors.Warning)
                        }
                    }
                }
            }
        }
    }
}
