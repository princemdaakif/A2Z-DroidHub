package com.example.feature.tools.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.data.local.NotificationLogDao
import com.example.data.local.NotificationLogEntity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Single NotificationListenerService backing:
 * - Notification History (local Room log with retention & excluded apps)
 * - Notification Summary (holds selected non-urgent apps for digest)
 * - Notification Blocker (cancels muted apps or matching keywords and logs them)
 */
@AndroidEntryPoint
class DroidHubNotificationListenerService : NotificationListenerService() {

    @Inject lateinit var notifDao: NotificationLogDao
    @Inject lateinit var prefs: SystemToolsPrefs

    private val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + ceHandler)

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        refreshActiveCount()
    }

    override fun onListenerDisconnected() {
        _isConnected.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        if (sbn.isOngoing) return

        val cfg = prefs.getToolsSnapshot()
        val extras = sbn.notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val appName = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)

        // Check Blocker + Smart Automation Auto-Filter rules
        val autoCfg = com.example.feature.automation.SmartAutomationPrefs.ensureLoaded(this)
        val keywords = cfg.notifBlockerKeywordsCsv
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val autoSpamKeywords = if (autoCfg.notifFilterEnabled) {
            autoCfg.spamKeywordsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
        } else emptyList()
        val autoHighlightKeywords = if (autoCfg.notifFilterEnabled) {
            autoCfg.highlightKeywordsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
        } else emptyList()

        val matchesHighlight = autoHighlightKeywords.any { kw ->
            title.contains(kw, ignoreCase = true) || text.contains(kw, ignoreCase = true)
        }
        val matchesKeyword = (keywords + autoSpamKeywords).any { kw ->
            title.contains(kw, ignoreCase = true) || text.contains(kw, ignoreCase = true)
        }
        val inWorkHours = if (autoCfg.notifFilterEnabled && autoCfg.workMuteEnabled) {
            val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            h in autoCfg.workStartHour until autoCfg.workEndHour
        } else false
        val workMuted = inWorkHours && sbn.packageName in autoCfg.workMutedPackages

        val shouldBlock = !matchesHighlight && (
            (cfg.notifBlockerEnabled && (sbn.packageName in cfg.notifBlockerMutedPackages || matchesKeyword)) ||
                (autoCfg.notifFilterEnabled && (matchesKeyword || workMuted))
            )

        if (matchesHighlight && autoCfg.notifFilterEnabled) {
            com.example.feature.automation.SmartAutomationExecutor.postAlertNotification(
                this,
                8490,
                "Priority Alert • $appName",
                "$title: $text".trim().take(180)
            )
        }

        // Check Summary hold rules
        val shouldHoldSummary = !shouldBlock &&
            cfg.notifSummaryEnabled &&
            sbn.packageName in cfg.notifSummaryPackages

        if (shouldBlock || shouldHoldSummary) {
            runCatching { cancelNotification(sbn.key) }
        }

        if (cfg.notifHistoryEnabled || shouldBlock || shouldHoldSummary) {
            if (sbn.packageName !in cfg.notifHistoryExcludedPackages || shouldBlock || shouldHoldSummary) {
                scope.launch {
                    val now = System.currentTimeMillis()
                    runCatching {
                        notifDao.insert(
                            NotificationLogEntity(
                                notificationKey = sbn.key,
                                packageName = sbn.packageName,
                                appName = appName,
                                title = title.ifBlank { appName },
                                text = text,
                                timestampMs = now,
                                wasBlocked = shouldBlock,
                                postponedForDigest = shouldHoldSummary
                            )
                        )
                        val cutoff = now - cfg.notifHistoryRetentionDays.coerceIn(1, 30) * 86400_000L
                        notifDao.pruneOlderThan(cutoff)
                    }
                }
            }
        }
        refreshActiveCount()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn?.key?.let { key ->
            scope.launch { runCatching { notifDao.markRemoved(key) } }
        }
        refreshActiveCount()
    }

    private fun refreshActiveCount() {
        runCatching { _activeCount.value = activeNotifications?.size ?: 0 }
    }

    override fun onDestroy() {
        _isConnected.value = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val DIGEST_CHANNEL_ID = "a2z_notif_digest_ch"
        private const val DIGEST_NOTIF_ID = 7413

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _activeCount = MutableStateFlow(0)
        val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

        suspend fun deliverSummaryDigest(context: Context, notifDao: NotificationLogDao): Int {
            val held = notifDao.getPendingDigestItems()
            if (held.isEmpty()) return 0
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    NotificationChannel(DIGEST_CHANNEL_ID, "Notification Summary", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val inbox = NotificationCompat.InboxStyle()
            held.take(8).forEach { item ->
                inbox.addLine("${item.appName}: ${item.title} ${item.text}".trim())
            }
            val notif = NotificationCompat.Builder(context, DIGEST_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_droidhub)
                .setContentTitle("Notification Summary (${held.size} items)")
                .setContentText(held.firstOrNull()?.let { "${it.appName}: ${it.title}" }.orEmpty())
                .setStyle(inbox)
                .setAutoCancel(true)
                .build()
            nm.notify(DIGEST_NOTIF_ID, notif)
            notifDao.clearPendingDigestFlags()
            return held.size
        }
    }
}
