package com.example.feature.store

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppUpdateStateDao
import com.example.data.local.AppUpdateStateEntity
import com.example.data.local.CatalogDao
import com.example.data.local.InstalledBuildRecordDao
import com.example.data.local.PreferencesRepository
import com.example.data.local.SavedUserAppDao
import com.example.data.local.UserSettings
import com.example.feature.home.widget.WidgetRefreshWorker
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

data class PendingAppUpdate(
    val appId: String,
    val packageName: String,
    val appName: String,
    val installedVersion: String,
    val latestVersion: String,
    val latestBuildTag: String? = null
)

@Singleton
class AppUpdateNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalogDao: CatalogDao,
    private val savedUserAppDao: SavedUserAppDao,
    private val appUpdateStateDao: AppUpdateStateDao,
    private val installedBuildRecordDao: InstalledBuildRecordDao,
    private val preferencesRepository: PreferencesRepository
) {
    private val notificationManager: NotificationManager
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifies when updates are available for installed apps, MicroG, or My apps"
        }
        notificationManager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun areNotificationsBlocked(): Boolean {
        if (!hasNotificationPermission()) return true
        if (!notificationManager.areNotificationsEnabled()) return true
        ensureChannel()
        val ch = notificationManager.getNotificationChannel(CHANNEL_ID)
        return ch != null && ch.importance == NotificationManager.IMPORTANCE_NONE
    }

    suspend fun collectPendingUpdates(): List<PendingAppUpdate> = withContext(Dispatchers.IO) {
        val states = appUpdateStateDao.getAll().associateBy { it.packageName }
        val builds = installedBuildRecordDao.getAll().associateBy { it.packageName }
        val seenPackages = mutableSetOf<String>()
        val pending = mutableListOf<PendingAppUpdate>()

        // 1. Catalog apps (skipping Google-signed GMS / system conflicts)
        for (app in catalogDao.getAll()) {
            if (app.hiddenFromMainList) continue
            val latest = app.latestVersion?.takeIf { it.isNotBlank() } ?: continue
            val inspection = PackageSignatureHelper.inspect(context, app.packageName)
            if (inspection.hasSystemConflict || !inspection.isInstalled || inspection.versionName == null) continue

            val buildRecord = builds[app.packageName]?.takeIf { rec ->
                val instVer = VersionComparator.normalize(inspection.versionName)
                val recVer = VersionComparator.normalize(rec.installedAppVersion)
                recVer.isBlank() || recVer.equals(instVer, ignoreCase = true) ||
                    (rec.installedVersionCode > 0L && rec.installedVersionCode == inspection.versionCode)
            }

            val eval = VersionComparator.evaluate(
                installedRaw = inspection.versionName,
                remoteRaw = latest,
                installedVersionCode = inspection.versionCode,
                remoteVersionCode = app.remoteVersionCode,
                versionSourceUsed = app.versionSourceUsed ?: app.versionSource,
                installedBuildTag = buildRecord?.buildTag,
                remoteBuildTag = app.remoteBuildTag
            )
            if (eval.decision != VersionDecision.UPDATE_AVAILABLE) continue

            val st = states[app.packageName]
            if (isSuppressed(st, latest)) continue
            if (seenPackages.add(app.packageName)) {
                pending.add(
                    PendingAppUpdate(
                        appId = app.id,
                        packageName = app.packageName,
                        appName = app.name,
                        installedVersion = inspection.versionName,
                        latestVersion = latest,
                        latestBuildTag = app.remoteBuildTag
                    )
                )
            }
        }

        // 2. "My apps" saved online apps
        for (saved in savedUserAppDao.getAll()) {
            if (saved.packageName.startsWith("github.")) continue
            val latest = saved.latestVersion?.takeIf { it.isNotBlank() } ?: continue
            val inspection = PackageSignatureHelper.inspect(context, saved.packageName)
            if (inspection.hasSystemConflict || !inspection.isInstalled || inspection.versionName == null) continue

            val eval = VersionComparator.evaluate(
                installedRaw = inspection.versionName,
                remoteRaw = latest,
                installedVersionCode = inspection.versionCode
            )
            if (eval.decision != VersionDecision.UPDATE_AVAILABLE) continue

            val st = states[saved.packageName]
            if (isSuppressed(st, latest)) continue
            if (seenPackages.add(saved.packageName)) {
                pending.add(
                    PendingAppUpdate(
                        appId = saved.id,
                        packageName = saved.packageName,
                        appName = saved.name,
                        installedVersion = inspection.versionName,
                        latestVersion = latest
                    )
                )
            }
        }

        pending.sortedBy { it.appName.lowercase() }
    }

    /**
     * Reconciles current pending updates against Room dedupe state and posts, updates, or cancels
     * the single summary notification.
     */
    suspend fun reconcilePendingUpdates(
        forceNotify: Boolean = false,
        onlyIfAlreadyActive: Boolean = false
    ): Int = withContext(Dispatchers.IO) {
        val pending = collectPendingUpdates()
        if (pending.isEmpty()) {
            cancelNotification()
            return@withContext 0
        }

        if (onlyIfAlreadyActive) {
            if (isNotificationActive()) {
                postSingleNotification(pending)
            }
            return@withContext pending.size
        }

        val settings = preferencesRepository.getSnapshot()
        if (!settings.updateNotificationsEnabled) {
            cancelNotification()
            return@withContext pending.size
        }
        if (!forceNotify && isWithinQuietHours(settings)) {
            return@withContext pending.size
        }

        val states = appUpdateStateDao.getAll().associateBy { it.packageName }
        val hasNewUnnotifiedUpdate = shouldNotifyForPending(pending, states)

        if (!forceNotify && !hasNewUnnotifiedUpdate) {
            return@withContext pending.size
        }

        postSingleNotification(pending)

        val now = System.currentTimeMillis()
        val updatedStates = pending.map { item ->
            val prev = states[item.packageName]
            AppUpdateStateEntity(
                packageName = item.packageName,
                appId = item.appId,
                appName = item.appName,
                lastNotifiedVersion = VersionComparator.normalize(item.latestVersion),
                lastNotifiedBuildTag = item.latestBuildTag?.let { VersionComparator.normalize(it) },
                ignoredVersion = prev?.ignoredVersion,
                muted = prev?.muted ?: false,
                updatedAtMs = now
            )
        }
        appUpdateStateDao.upsertAll(updatedStates)
        pending.size
    }

    suspend fun onPackageInstalledOrReplaced(packageName: String) = withContext(Dispatchers.IO) {
        if (packageName.isBlank()) return@withContext
        appUpdateStateDao.clearNotifiedVersion(packageName)
        val remaining = collectPendingUpdates()
        if (remaining.isEmpty()) {
            cancelNotification()
        } else if (isNotificationActive()) {
            postSingleNotification(remaining)
        }
        runCatching { WidgetRefreshWorker.triggerImmediate(context) }
    }

    fun cancelNotification() {
        runCatching { notificationManager.cancel(NOTIFICATION_ID) }
    }

    private fun isNotificationActive(): Boolean {
        return runCatching {
            notificationManager.activeNotifications.any { it.id == NOTIFICATION_ID }
        }.getOrDefault(false)
    }

    private fun postSingleNotification(pending: List<PendingAppUpdate>) {
        if (!hasNotificationPermission()) return
        ensureChannel()

        val count = pending.size
        val title = if (count == 1) "1 app update available" else "$count app updates available"
        val summaryLine = pending.joinToString(", ") {
            "${it.appName} ${VersionComparator.normalize(it.latestVersion)}"
        }
        val bigText = buildString {
            pending.forEachIndexed { idx, item ->
                append("• ")
                append(item.appName)
                append(" (")
                append(VersionComparator.normalize(item.installedVersion))
                append(" → ")
                append(VersionComparator.normalize(item.latestVersion))
                item.latestBuildTag?.takeIf {
                    it.isNotBlank() && VersionComparator.normalize(it) != VersionComparator.normalize(item.latestVersion)
                }?.let { tag ->
                    append(" · build ")
                    append(VersionComparator.normalize(tag))
                }
                append(")")
                if (idx < pending.lastIndex) append("\n")
            }
        }

        val viewIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_ROUTE, "apps?updateAll=false&focusUpdates=true")
        }
        val viewPendingIntent = PendingIntent.getActivity(
            context,
            REQ_VIEW,
            viewIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val updateAllIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_ROUTE, "apps?updateAll=true&focusUpdates=true")
        }
        val updateAllPendingIntent = PendingIntent.getActivity(
            context,
            REQ_UPDATE_ALL,
            updateAllIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_dns_tile)
            .setContentTitle(title)
            .setContentText(summaryLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(viewPendingIntent)
            .addAction(0, "Update all", updateAllPendingIntent)
            .addAction(0, "View", viewPendingIntent)
            .build()

        runCatching { notificationManager.notify(NOTIFICATION_ID, notification) }
    }

    companion object {
        const val CHANNEL_ID = "a2z_app_updates_channel"
        const val CHANNEL_NAME = "App updates"
        const val NOTIFICATION_ID = 5042
        private const val REQ_VIEW = 5101
        private const val REQ_UPDATE_ALL = 5102

        fun isSuppressed(state: AppUpdateStateEntity?, latestVersion: String): Boolean {
            if (state == null) return false
            if (state.muted) return true
            val ignored = state.ignoredVersion ?: return false
            return VersionComparator.normalize(ignored) == VersionComparator.normalize(latestVersion)
        }

        fun shouldNotifyForPending(
            pending: List<PendingAppUpdate>,
            statesByPackage: Map<String, AppUpdateStateEntity>
        ): Boolean {
            if (pending.isEmpty()) return false
            return pending.any { item ->
                val state = statesByPackage[item.packageName]
                val lastVersion = state?.lastNotifiedVersion
                val lastBuild = state?.lastNotifiedBuildTag
                val versionChanged = lastVersion == null ||
                    VersionComparator.normalize(lastVersion) != VersionComparator.normalize(item.latestVersion)
                val buildChanged = !item.latestBuildTag.isNullOrBlank() &&
                    VersionComparator.normalize(lastBuild) != VersionComparator.normalize(item.latestBuildTag)
                versionChanged || buildChanged
            }
        }

        fun isWithinQuietHours(settings: UserSettings, currentHour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Boolean {
            if (!settings.quietHoursEnabled) return false
            val start = settings.quietHoursStartHour
            val end = settings.quietHoursEndHour
            return if (start == end) {
                false
            } else if (start < end) {
                currentHour in start until end
            } else {
                currentHour >= start || currentHour < end
            }
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface UpdateNotificationEntryPoint {
    fun updateNotificationManager(): AppUpdateNotificationManager
    fun preferencesRepository(): PreferencesRepository
    fun apkDownloadInstallManager(): ApkDownloadInstallManager
}

class AppPackageChangedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pkg = intent.data?.schemeSpecificPart ?: return
        val isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)

        if (action != Intent.ACTION_PACKAGE_ADDED &&
            action != Intent.ACTION_PACKAGE_REPLACED &&
            action != Intent.ACTION_PACKAGE_REMOVED
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val entryPoint = EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    UpdateNotificationEntryPoint::class.java
                )
                when (action) {
                    Intent.ACTION_PACKAGE_ADDED, Intent.ACTION_PACKAGE_REPLACED -> {
                        entryPoint.apkDownloadInstallManager().onPackageAddedOrReplaced(pkg)
                        entryPoint.updateNotificationManager().onPackageInstalledOrReplaced(pkg)
                    }
                    Intent.ACTION_PACKAGE_REMOVED -> {
                        if (!isReplacing) {
                            entryPoint.apkDownloadInstallManager().onPackageRemoved(pkg)
                            entryPoint.updateNotificationManager().reconcilePendingUpdates(onlyIfAlreadyActive = true)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
