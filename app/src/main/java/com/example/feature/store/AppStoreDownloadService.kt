package com.example.feature.store

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Dedicated Foreground Service for live Android notification bar download & install progress.
 * Displays real-time progress bars, speed (MB/s), downloaded/total MB, working Pause/Resume/Cancel/Retry
 * notification actions, and smooth transitions from Downloading -> Installing -> Installed.
 */
class AppStoreDownloadService : Service() {

    private val ceHandler = CoroutineExceptionHandler { _, _ -> }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + ceHandler)
    private var collectJob: Job? = null

    private val lastProgressUpdateMs = ConcurrentHashMap<String, Long>()
    private val lastPhaseByApp = ConcurrentHashMap<String, DownloadPhase>()
    private val activeIndividualNotificationIds = ConcurrentHashMap.newKeySet<Int>()
    private val pausedNotificationIds = ConcurrentHashMap.newKeySet<Int>()
    private var isForegroundStarted = false

    private val notificationManager: NotificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    private val downloadManager: ApkDownloadInstallManager? by lazy {
        runCatching {
            EntryPointAccessors.fromApplication(
                applicationContext,
                UpdateNotificationEntryPoint::class.java
            ).apkDownloadInstallManager()
        }.getOrNull()
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
        startObservingDownloads()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels()
        val action = intent?.action
        val targetAppId = intent?.getStringExtra(EXTRA_APP_ID)

        when (action) {
            ACTION_PAUSE_DOWNLOAD -> {
                if (!targetAppId.isNullOrBlank()) {
                    downloadManager?.pauseDownload(targetAppId)
                }
            }
            ACTION_RESUME_DOWNLOAD -> {
                if (!targetAppId.isNullOrBlank()) {
                    cancelPausedNotification(targetAppId)
                    notificationManager.cancel(completionNotificationIdForApp(targetAppId))
                    downloadManager?.resumeDownloadById(targetAppId)
                }
            }
            ACTION_CANCEL_DOWNLOAD -> {
                if (!targetAppId.isNullOrBlank()) {
                    lastPhaseByApp.remove(targetAppId)
                    lastProgressUpdateMs.remove(targetAppId)
                    cancelIndividualNotification(targetAppId)
                    cancelPausedNotification(targetAppId)
                    downloadManager?.cancelDownload(targetAppId)
                }
            }
            ACTION_RETRY_DOWNLOAD -> {
                if (!targetAppId.isNullOrBlank()) {
                    cancelPausedNotification(targetAppId)
                    notificationManager.cancel(completionNotificationIdForApp(targetAppId))
                    downloadManager?.retryInstall(targetAppId)
                }
            }
            ACTION_CONFIRM_INSTALL -> {
                if (!targetAppId.isNullOrBlank()) {
                    downloadManager?.relaunchConfirmationPrompt(targetAppId)
                }
            }
        }

        val currentMap = downloadManager?.downloads?.value.orEmpty()
        val activeTasks = currentMap.values.filter { it.isActivePhase() }

        if (activeTasks.isNotEmpty()) {
            promoteToForeground(buildPrimaryForegroundNotification(activeTasks))
            syncNotifications(currentMap, forceProgressUpdate = true)
        } else {
            // Briefly satisfy startForeground contract before stopping if invoked as foreground service
            if (!isForegroundStarted) {
                promoteToForeground(buildIdleForegroundNotification())
            }
            syncNotifications(currentMap, forceProgressUpdate = true)
            stopForegroundCleanly()
        }

        return START_NOT_STICKY
    }

    private fun startObservingDownloads() {
        if (collectJob?.isActive == true) return
        val manager = downloadManager ?: return
        collectJob = serviceScope.launch {
            manager.downloads.collectLatest { downloadsMap ->
                syncNotifications(downloadsMap, forceProgressUpdate = false)
            }
        }
    }

    private fun syncNotifications(
        downloadsMap: Map<String, DownloadTaskState>,
        forceProgressUpdate: Boolean
    ) {
        val now = System.currentTimeMillis()

        // 1. Handle transitions (PAUSED / COMPLETED / ERROR) and removed tasks
        val knownAppIds = (lastPhaseByApp.keys + downloadsMap.keys).toSet()
        for (appId in knownAppIds) {
            val previousPhase = lastPhaseByApp[appId]
            val currentTask = downloadsMap[appId]

            if (currentTask == null) {
                lastPhaseByApp.remove(appId)
                lastProgressUpdateMs.remove(appId)
                cancelIndividualNotification(appId)
                cancelPausedNotification(appId)
                continue
            }

            val phaseChanged = previousPhase != currentTask.phase
            if (phaseChanged) {
                lastPhaseByApp[appId] = currentTask.phase
            }

            if (currentTask.phase != DownloadPhase.PAUSED) {
                cancelPausedNotification(appId)
            }

            if (currentTask.phase == DownloadPhase.PAUSED && (phaseChanged || forceProgressUpdate)) {
                cancelIndividualNotification(appId)
                postPausedNotification(currentTask)
            } else if (phaseChanged && previousPhase != null && (previousPhase.isActivePhase() || previousPhase == DownloadPhase.PAUSED)) {
                when (currentTask.phase) {
                    DownloadPhase.COMPLETED -> {
                        cancelIndividualNotification(appId)
                        cancelPausedNotification(appId)
                        lastProgressUpdateMs.remove(appId)
                        postCompletionNotification(currentTask)
                    }
                    DownloadPhase.ERROR -> {
                        cancelIndividualNotification(appId)
                        cancelPausedNotification(appId)
                        lastProgressUpdateMs.remove(appId)
                        postErrorNotification(currentTask)
                    }
                    else -> Unit
                }
            }
        }

        // 2. Render active tasks (DOWNLOADING, VERIFYING, INSTALLING)
        val activeTasks = downloadsMap.values.filter { it.isActivePhase() }
        if (activeTasks.isEmpty()) {
            clearAllActiveIndividualNotifications()
            stopForegroundCleanly()
            return
        }

        if (activeTasks.size == 1) {
            // Single active download: use FOREGROUND_NOTIFICATION_ID directly so there's only 1 clean notification
            clearAllActiveIndividualNotifications()
            val single = activeTasks.first()
            val lastMs = lastProgressUpdateMs[single.appId] ?: 0L
            val phaseChanged = lastPhaseByApp[single.appId] != single.phase || lastMs == 0L
            val shouldEmit = forceProgressUpdate ||
                phaseChanged ||
                single.phase != DownloadPhase.DOWNLOADING ||
                (now - lastMs >= PROGRESS_THROTTLE_MS)

            if (shouldEmit) {
                lastProgressUpdateMs[single.appId] = now
                val notification = buildTaskProgressNotification(single)
                promoteToForeground(notification)
            }
        } else {
            // Multiple active downloads (e.g. "Update all"): summary on FOREGROUND_NOTIFICATION_ID + individual cards
            val activeIds = activeTasks.map { progressNotificationIdForApp(it.appId) }.toSet()
            val staleIds = activeIndividualNotificationIds.filter { it !in activeIds }
            staleIds.forEach { id ->
                notificationManager.cancel(id)
                activeIndividualNotificationIds.remove(id)
            }

            var anyUpdated = forceProgressUpdate
            for (task in activeTasks) {
                val lastMs = lastProgressUpdateMs[task.appId] ?: 0L
                val shouldEmit = forceProgressUpdate ||
                    lastMs == 0L ||
                    task.phase != DownloadPhase.DOWNLOADING ||
                    (now - lastMs >= PROGRESS_THROTTLE_MS)

                if (shouldEmit) {
                    lastProgressUpdateMs[task.appId] = now
                    anyUpdated = true
                    val notifId = progressNotificationIdForApp(task.appId)
                    activeIndividualNotificationIds.add(notifId)
                    if (canPostNotifications()) {
                        notificationManager.notify(notifId, buildTaskProgressNotification(task))
                    }
                }
            }

            if (anyUpdated || !isForegroundStarted) {
                promoteToForeground(buildMultiDownloadSummaryNotification(activeTasks))
            }
        }
    }

    private fun buildPrimaryForegroundNotification(activeTasks: List<DownloadTaskState>): Notification {
        return if (activeTasks.size == 1) {
            buildTaskProgressNotification(activeTasks.first())
        } else {
            buildMultiDownloadSummaryNotification(activeTasks)
        }
    }

    private fun buildTaskProgressNotification(task: DownloadTaskState): Notification {
        val displayTitle = task.appName.ifBlank { task.appId }
        val openStoreIntent = createOpenStorePendingIntent(task.appId)

        return when (task.phase) {
            DownloadPhase.VERIFYING, DownloadPhase.INSTALLING -> {
                val subtitle = when {
                    task.confirmIntent != null -> "Tap to confirm installation"
                    task.phase == DownloadPhase.VERIFYING -> "Verifying package signature & integrity..."
                    else -> "Installing ${displayTitle}..."
                }
                val builder = NotificationCompat.Builder(this, CHANNEL_DOWNLOADS)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle("Installing $displayTitle...")
                    .setContentText(subtitle)
                    .setSubText("App Store")
                    .setProgress(100, 0, true)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setSilent(true)
                    .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setGroup(GROUP_DOWNLOADS)
                    .setContentIntent(
                        if (task.confirmIntent != null) {
                            createConfirmInstallPendingIntent(task.appId)
                        } else {
                            openStoreIntent
                        }
                    )

                if (task.confirmIntent != null) {
                    builder.addAction(
                        android.R.drawable.ic_input_add,
                        "Confirm Install",
                        createConfirmInstallPendingIntent(task.appId)
                    )
                }
                builder.build()
            }

            else -> {
                val pct = (task.progress * 100f).toInt().coerceIn(0, 100)
                val indeterminate = task.isConnecting || task.totalBytes <= 0L
                val statusLine = buildString {
                    if (indeterminate) {
                        if (task.downloadedBytes > 0L) {
                            append(formatBytes(task.downloadedBytes))
                            append(" • Connecting...")
                        } else {
                            append("Starting download...")
                        }
                    } else {
                        append("$pct% • ")
                        append("${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}")
                        if (task.speedBytesPerSec > 0L) {
                            append(" • ${formatBytes(task.speedBytesPerSec)}/s")
                        }
                    }
                }

                NotificationCompat.Builder(this, CHANNEL_DOWNLOADS)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle("Downloading $displayTitle")
                    .setContentText(statusLine)
                    .setSubText("$pct%")
                    .setProgress(100, pct, indeterminate)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setSilent(true)
                    .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setGroup(GROUP_DOWNLOADS)
                    .setContentIntent(openStoreIntent)
                    .addAction(
                        android.R.drawable.ic_media_pause,
                        "Pause",
                        createPausePendingIntent(task.appId)
                    )
                    .addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        "Cancel",
                        createCancelPendingIntent(task.appId)
                    )
                    .build()
            }
        }
    }

    private fun buildMultiDownloadSummaryNotification(activeTasks: List<DownloadTaskState>): Notification {
        val avgProgress = activeTasks
            .map { (it.progress * 100f).toInt().coerceIn(0, 100) }
            .average()
            .toInt()
            .coerceIn(0, 100)
        val totalSpeed = activeTasks.sumOf { it.speedBytesPerSec }
        val names = activeTasks.joinToString(", ") { it.appName.ifBlank { it.appId } }
        val subtitle = if (totalSpeed > 0L) {
            "$avgProgress% • ${formatBytes(totalSpeed)}/s • $names"
        } else {
            "$avgProgress% • $names"
        }

        return NotificationCompat.Builder(this, CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading ${activeTasks.size} apps")
            .setContentText(subtitle)
            .setProgress(100, avgProgress, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setGroup(GROUP_DOWNLOADS)
            .setGroupSummary(true)
            .setContentIntent(createOpenStorePendingIntent(null))
            .build()
    }

    private fun buildIdleForegroundNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("App Store")
            .setContentText("Finishing download tasks...")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun postCompletionNotification(task: DownloadTaskState) {
        if (!canPostNotifications()) return
        val displayTitle = task.appName.ifBlank { task.appId }
        val launchIntent = task.packageName
            .takeIf { it.isNotBlank() && !it.startsWith("github.") }
            ?.let { pkg -> packageManager.getLaunchIntentForPackage(pkg) }
            ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP) }

        val contentPendingIntent = if (launchIntent != null) {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            PendingIntent.getActivity(
                this,
                completionNotificationIdForApp(task.appId),
                launchIntent,
                flags
            )
        } else {
            createOpenStorePendingIntent(task.appId)
        }

        val notif = NotificationCompat.Builder(this, CHANNEL_INSTALLS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("$displayTitle installed")
            .setContentText(if (launchIntent != null) "Tap to open $displayTitle" else "Successfully installed")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(contentPendingIntent)
            .build()

        notificationManager.notify(completionNotificationIdForApp(task.appId), notif)
    }

    private fun postErrorNotification(task: DownloadTaskState) {
        if (!canPostNotifications()) return
        val displayTitle = task.appName.ifBlank { task.appId }
        val errorMsg = task.message?.takeIf { it.isNotBlank() } ?: "Download or install failed. Tap Retry."

        val notif = NotificationCompat.Builder(this, CHANNEL_INSTALLS)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Download failed — $displayTitle")
            .setContentText(errorMsg)
            .setStyle(NotificationCompat.BigTextStyle().bigText(errorMsg))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(createOpenStorePendingIntent(task.appId))
            .addAction(
                android.R.drawable.ic_popup_sync,
                "Retry",
                createRetryPendingIntent(task.appId)
            )
            .build()

        notificationManager.notify(completionNotificationIdForApp(task.appId), notif)
    }

    private fun postPausedNotification(task: DownloadTaskState) {
        if (!canPostNotifications()) return
        val displayTitle = task.appName.ifBlank { task.appId }
        val pct = (task.progress * 100f).toInt().coerceIn(0, 100)
        val totalStr = if (task.totalBytes > 0L) {
            "${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}"
        } else {
            formatBytes(task.downloadedBytes)
        }
        val subtitle = "Paused • $pct% • $totalStr"
        val notif = NotificationCompat.Builder(this, CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.ic_media_pause)
            .setContentTitle("Paused: $displayTitle")
            .setContentText(subtitle)
            .setSubText("$pct%")
            .setProgress(100, pct, false)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setAutoCancel(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(createOpenStorePendingIntent(task.appId))
            .addAction(
                android.R.drawable.ic_media_play,
                "Resume",
                createResumePendingIntent(task.appId)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                createCancelPendingIntent(task.appId)
            )
            .build()

        val id = pausedNotificationIdForApp(task.appId)
        pausedNotificationIds.add(id)
        notificationManager.notify(id, notif)
    }

    private fun cancelPausedNotification(appId: String) {
        val id = pausedNotificationIdForApp(appId)
        pausedNotificationIds.remove(id)
        notificationManager.cancel(id)
    }

    private fun cancelIndividualNotification(appId: String) {
        val id = progressNotificationIdForApp(appId)
        activeIndividualNotificationIds.remove(id)
        notificationManager.cancel(id)
    }

    private fun clearAllActiveIndividualNotifications() {
        val ids = activeIndividualNotificationIds.toList()
        activeIndividualNotificationIds.clear()
        ids.forEach { notificationManager.cancel(it) }
    }

    private fun promoteToForeground(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    FOREGROUND_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(FOREGROUND_NOTIFICATION_ID, notification)
            }
            isForegroundStarted = true
        }.onFailure {
            if (canPostNotifications()) {
                notificationManager.notify(FOREGROUND_NOTIFICATION_ID, notification)
            }
        }
    }

    private fun stopForegroundCleanly() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        notificationManager.cancel(FOREGROUND_NOTIFICATION_ID)
        isForegroundStarted = false
        stopSelf()
    }

    private fun createPausePendingIntent(appId: String): PendingIntent {
        val intent = Intent(this, AppStoreDownloadService::class.java).apply {
            action = ACTION_PAUSE_DOWNLOAD
            putExtra(EXTRA_APP_ID, appId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getService(this, ("pause_$appId").hashCode(), intent, flags)
    }

    private fun createResumePendingIntent(appId: String): PendingIntent {
        val intent = Intent(this, AppStoreDownloadService::class.java).apply {
            action = ACTION_RESUME_DOWNLOAD
            putExtra(EXTRA_APP_ID, appId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getService(this, ("resume_$appId").hashCode(), intent, flags)
    }

    private fun createCancelPendingIntent(appId: String): PendingIntent {
        val intent = Intent(this, AppStoreDownloadService::class.java).apply {
            action = ACTION_CANCEL_DOWNLOAD
            putExtra(EXTRA_APP_ID, appId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getService(this, ("cancel_$appId").hashCode(), intent, flags)
    }

    private fun createRetryPendingIntent(appId: String): PendingIntent {
        val intent = Intent(this, AppStoreDownloadService::class.java).apply {
            action = ACTION_RETRY_DOWNLOAD
            putExtra(EXTRA_APP_ID, appId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getService(this, ("retry_$appId").hashCode(), intent, flags)
    }

    private fun createConfirmInstallPendingIntent(appId: String): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(
                MainActivity.EXTRA_START_ROUTE,
                "apps?updateAll=false&focusUpdates=true&confirmAppId=${Uri.encode(appId)}"
            )
            putExtra(EXTRA_APP_ID, appId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(this, ("confirm_$appId").hashCode(), intent, flags)
    }

    private fun createOpenStorePendingIntent(appId: String?): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!appId.isNullOrBlank()) {
                putExtra(EXTRA_APP_ID, appId)
            }
        }
        val pFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(this, ("open_${appId.orEmpty()}").hashCode(), intent, pFlags)
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val downloadsChannel = NotificationChannel(
                CHANNEL_DOWNLOADS,
                "App Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live download and installation progress from the Open-Source App Store"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }

            val installsChannel = NotificationChannel(
                CHANNEL_INSTALLS,
                "App Installs & Status",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications when open-source apps finish installing or need attention"
                setShowBadge(true)
            }

            notificationManager.createNotificationChannel(downloadsChannel)
            notificationManager.createNotificationChannel(installsChannel)
        }
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    override fun onDestroy() {
        collectJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun DownloadTaskState.isActivePhase(): Boolean =
        phase == DownloadPhase.DOWNLOADING ||
            phase == DownloadPhase.VERIFYING ||
            phase == DownloadPhase.INSTALLING

    private fun DownloadPhase.isActivePhase(): Boolean =
        this == DownloadPhase.DOWNLOADING ||
            this == DownloadPhase.VERIFYING ||
            this == DownloadPhase.INSTALLING

    private fun progressNotificationIdForApp(appId: String): Int =
        31000 + (abs(appId.hashCode()) % 4000)

    private fun pausedNotificationIdForApp(appId: String): Int =
        35000 + (abs(appId.hashCode()) % 4000)

    private fun completionNotificationIdForApp(appId: String): Int =
        41000 + (abs(appId.hashCode()) % 8000)

    companion object {
        const val CHANNEL_DOWNLOADS = "app_store_downloads_v1"
        const val CHANNEL_INSTALLS = "app_store_installs_v1"
        private const val GROUP_DOWNLOADS = "com.a2zdroidhub.APP_STORE_DOWNLOADS"

        private const val FOREGROUND_NOTIFICATION_ID = 30999
        private const val PROGRESS_THROTTLE_MS = 500L

        const val ACTION_SYNC_PROGRESS = "com.a2zdroidhub.action.SYNC_DOWNLOAD_PROGRESS"
        const val ACTION_PAUSE_DOWNLOAD = "com.a2zdroidhub.action.PAUSE_STORE_DOWNLOAD"
        const val ACTION_RESUME_DOWNLOAD = "com.a2zdroidhub.action.RESUME_STORE_DOWNLOAD"
        const val ACTION_CANCEL_DOWNLOAD = "com.a2zdroidhub.action.CANCEL_STORE_DOWNLOAD"
        const val ACTION_RETRY_DOWNLOAD = "com.a2zdroidhub.action.RETRY_STORE_DOWNLOAD"
        const val ACTION_CONFIRM_INSTALL = "com.a2zdroidhub.action.CONFIRM_STORE_INSTALL"
        const val EXTRA_APP_ID = "extra_store_app_id"

        fun notifyDownloadStarted(context: Context, appId: String) {
            runCatching {
                val intent = Intent(context, AppStoreDownloadService::class.java).apply {
                    action = ACTION_SYNC_PROGRESS
                    putExtra(EXTRA_APP_ID, appId)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            return when {
                mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
                kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
                else -> "$bytes B"
            }
        }
    }
}
