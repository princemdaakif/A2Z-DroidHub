package com.example.feature.shizuku

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Quick Settings tile ("Freeze now") that freezes the configured Freeze group (or all grouped non-DNF apps).
 */
class FreezeQuickTileService : TileService() {
    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    private fun refreshTileState() {
        val tile = qsTile ?: return
        val cfg = AppFreezerStore.load(this)
        val groupName = cfg.groups.firstOrNull { it.id == cfg.quickTileGroupId }?.name ?: "All grouped"
        tile.label = "Freeze now"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = groupName
        }
        tile.state = Tile.STATE_INACTIVE
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val tile = qsTile
        tile?.state = Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && tile != null) {
            tile.subtitle = "Freezing..."
        }
        tile?.updateTile()

        serviceScope.launch {
            val status = ShizukuManager.refreshStatus(applicationContext)
            if (status != ShizukuStatus.READY) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(applicationContext, "Start & authorize Shizuku in DroidHub first.", Toast.LENGTH_SHORT).show()
                    refreshTileState()
                }
                return@launch
            }
            val cfg = AppFreezerStore.load(applicationContext)
            val (_, msg) = AppFreezerEngine.freezeOrUnfreezeGroup(
                context = applicationContext,
                groupId = cfg.quickTileGroupId,
                freeze = true
            )
            withContext(Dispatchers.Main) {
                Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
                refreshTileState()
            }
        }
    }
}

/**
 * Trampoline activity invoked from a pinned home-screen Launch Shortcut.
 * Unfreezes/unhides/unsuspends the target app via Shizuku, launches it, and schedules re-freeze.
 */
class FreezeLaunchShortcutActivity : Activity() {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { pkg }
        val mode = FreezeMode.fromId(intent.getStringExtra(EXTRA_MODE))
        val delayOption = FreezeShortcutDelay.fromId(intent.getStringExtra(EXTRA_DELAY_ID))

        if (pkg.isBlank()) {
            finish()
            return
        }

        scope.launch {
            val status = ShizukuManager.refreshStatus(applicationContext)
            if (status != ShizukuStatus.READY) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(applicationContext, "Authorize Shizuku to launch frozen $label.", Toast.LENGTH_LONG).show()
                    finish()
                }
                return@launch
            }

            // Unfreeze/enable all modes just in case app was frozen/hidden/suspended
            ShizukuManager.runLoggedShellCommand(applicationContext, AppFreezerEngine.TOOL_NAME, "pm enable $pkg")
            ShizukuManager.runLoggedShellCommand(applicationContext, AppFreezerEngine.TOOL_NAME, "pm unhide $pkg")
            ShizukuManager.runLoggedShellCommand(applicationContext, AppFreezerEngine.TOOL_NAME, "pm unsuspend $pkg")

            AppFreezerStore.update(applicationContext) { cfg ->
                val cur = cfg.shortcutLaunchCounts[pkg] ?: 0
                cfg.copy(shortcutLaunchCounts = cfg.shortcutLaunchCounts + (pkg to (cur + 1)))
            }

            val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
            withContext(Dispatchers.Main) {
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launchIntent)
                    scheduleAutoRefreeze(applicationContext, pkg, label, mode, delayOption)
                } else {
                    Toast.makeText(applicationContext, "Could not find launcher activity for $label.", Toast.LENGTH_SHORT).show()
                }
                finish()
            }
        }
    }

    companion object {
        const val ACTION_LAUNCH_FROZEN = "com.example.freezer.LAUNCH_FROZEN"
        const val EXTRA_PACKAGE = "extra_pkg"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_DELAY_ID = "extra_delay_id"

        fun scheduleAutoRefreeze(
            context: Context,
            packageName: String,
            label: String,
            mode: FreezeMode,
            delayOption: FreezeShortcutDelay
        ) {
            val wm = WorkManager.getInstance(context)
            val data = workDataOf(
                FreezeAutoRefreezeWorker.KEY_PACKAGE to packageName,
                FreezeAutoRefreezeWorker.KEY_LABEL to label,
                FreezeAutoRefreezeWorker.KEY_MODE to mode.id,
                FreezeAutoRefreezeWorker.KEY_ON_LEAVE to (delayOption == FreezeShortcutDelay.ON_LEAVE)
            )
            val builder = OneTimeWorkRequestBuilder<FreezeAutoRefreezeWorker>().setInputData(data)
            if (delayOption == FreezeShortcutDelay.ON_LEAVE) {
                builder.setInitialDelay(15, TimeUnit.SECONDS)
            } else {
                builder.setInitialDelay(delayOption.minutes.toLong(), TimeUnit.MINUTES)
            }
            wm.enqueueUniqueWork(
                "refreeze_$packageName",
                ExistingWorkPolicy.REPLACE,
                builder.build()
            )
        }
    }
}

class FreezeAutoRefreezeWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val pkg = inputData.getString(KEY_PACKAGE).orEmpty()
        val label = inputData.getString(KEY_LABEL).orEmpty().ifBlank { pkg }
        val mode = FreezeMode.fromId(inputData.getString(KEY_MODE))
        val waitOnLeave = inputData.getBoolean(KEY_ON_LEAVE, false)
        if (pkg.isBlank()) return Result.success()

        if (waitOnLeave) {
            // Poll briefly while user is still inside the target app (requires Usage Stats if granted; otherwise waits up to 2 min)
            var checks = 0
            while (checks < 24 && isAppInForeground(applicationContext, pkg)) {
                delay(5_000L)
                checks++
            }
        }

        if (ShizukuManager.refreshStatus(applicationContext) == ShizukuStatus.READY) {
            AppFreezerEngine.applyStateVerified(applicationContext, pkg, label, restrict = true, mode = mode)
        }
        return Result.success()
    }

    private fun isAppInForeground(context: Context, targetPkg: String): Boolean = runCatching {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return false
        val end = System.currentTimeMillis()
        val events = usm.queryEvents(end - 20_000L, end)
        val ev = UsageEvents.Event()
        var latest: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED) latest = ev.packageName
        }
        latest == targetPkg
    }.getOrDefault(false)

    companion object {
        const val KEY_PACKAGE = "pkg"
        const val KEY_LABEL = "label"
        const val KEY_MODE = "mode"
        const val KEY_ON_LEAVE = "on_leave"
    }
}

class FreezeScreenOffWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val cfg = AppFreezerStore.load(applicationContext)
        if (cfg.autoFreezeScreenOffMinutes <= 0) return Result.success()
        if (ShizukuManager.refreshStatus(applicationContext) == ShizukuStatus.READY) {
            AppFreezerEngine.freezeOrUnfreezeGroup(applicationContext, groupId = null, freeze = true)
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "droidhub_screen_off_auto_freeze"

        fun onScreenOff(context: Context) {
            val cfg = AppFreezerStore.load(context)
            if (cfg.autoFreezeScreenOffMinutes <= 0) return
            val req = OneTimeWorkRequestBuilder<FreezeScreenOffWorker>()
                .setInitialDelay(cfg.autoFreezeScreenOffMinutes.toLong(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, req)
        }

        fun onScreenOn(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}

class FreezeScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ruleId = intent.getStringExtra(EXTRA_RULE_ID).orEmpty()
        if (ruleId.isBlank()) return
        val pending = goAsync()
        CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
        ).launch {
            try {
                val cfg = AppFreezerStore.load(context)
                val rule = cfg.schedules.firstOrNull { it.id == ruleId && it.enabled }
                if (rule != null && ShizukuManager.refreshStatus(context) == ShizukuStatus.READY) {
                    AppFreezerEngine.freezeOrUnfreezeGroup(context, rule.groupId, rule.freeze)
                }
                FreezeScheduler.syncAll(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_RULE_ID = "rule_id"
    }
}

object FreezeScheduler {
    fun syncAll(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val cfg = AppFreezerStore.load(context)
        cfg.schedules.forEach { rule ->
            val intent = Intent(context, FreezeScheduleReceiver::class.java).apply {
                putExtra(FreezeScheduleReceiver.EXTRA_RULE_ID, rule.id)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                (rule.id.hashCode() and 0x7FFF) + 41000,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (!rule.enabled) {
                am.cancel(pi)
                return@forEach
            }
            val now = Calendar.getInstance()
            val target = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, rule.hour.coerceIn(0, 23))
                set(Calendar.MINUTE, rule.minute.coerceIn(0, 59))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= now.timeInMillis + 1000L) add(Calendar.DAY_OF_YEAR, 1)
            }
            runCatching {
                val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
                if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.timeInMillis, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.timeInMillis, pi)
            }
        }
    }
}
