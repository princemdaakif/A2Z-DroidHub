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
import com.example.data.local.MicroGPreferenceDao
import com.example.data.local.MicroGPreferenceEntity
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
    val latestBuildTag: String? = null,
    val isCatalogApp: Boolean = true
)

@Singleton
class AppUpdateNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalogDao: CatalogDao,
    private val savedUserAppDao: SavedUserAppDao,
    private val appUpdateStateDao: AppUpdateStateDao,
    private val installedBuildRecordDao: InstalledBuildRecordDao,
    private val microGPreferenceDao: MicroGPreferenceDao,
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

    fun areNotificationsEnabledInSystem(): Boolean =
        runCatching { notificationManager.areNotificationsEnabled() }.getOrDefault(false)

    fun getChannelImportance(): Int {
        ensureChannel()
        return notificationManager.getNotificationChannel(CHANNEL_ID)?.importance
            ?: NotificationManager.IMPORTANCE_NONE
    }

    fun areNotificationsBlocked(): Boolean {
        if (!hasNotificationPermission()) return true
        if (!areNotificationsEnabledInSystem()) return true
        val imp = getChannelImportance()
        return imp == NotificationManager.IMPORTANCE_NONE
    }

    suspend fun collectPendingUpdates(): List<PendingAppUpdate> = withContext(Dispatchers.IO) {
        val settings = preferencesRepository.getSnapshot()
        val states = appUpdateStateDao.getAll().associateBy { it.packageName }
        val builds = installedBuildRecordDao.getAll().associateBy { it.packageName }
        val gmsPresent = PackageSignatureHelper.isGooglePlayServicesPresent(context)
        val allCatalog = catalogDao.getAll()
        val microGPref = microGPreferenceDao.getPreference() ?: MicroGPreferenceEntity()
        val gmsInspection = PackageSignatureHelper.inspect(context, "app.revanced.android.gms")
        val gmsMajor = gmsInspection.versionName?.let {
            VersionComparator.normalize(it).substringBefore(".").toIntOrNull()
        }
        val morpheYtInstalled = allCatalog.any {
            (it.id == "morphe-youtube" || it.id == "morphe-youtube-music") &&
                PackageSignatureHelper.inspect(context, it.packageName).isInstalled
        }
        val revancedYtInstalled = allCatalog.any {
            it.id == "revanced-youtube" &&
                PackageSignatureHelper.inspect(context, it.packageName).isInstalled
        }
        val activeMicroGId = if (microGPref.selectionMode == "MANUAL") {
            if (microGPref.selectedMicroGId == "morphe-microg-re") "morphe-microg-re" else "revanced-gmscore"
        } else {
            when {
                gmsMajor != null && gmsMajor >= 5 -> "morphe-microg-re"
                gmsMajor != null && gmsMajor == 0 -> "revanced-gmscore"
                morpheYtInstalled && !revancedYtInstalled -> "morphe-microg-re"
                else -> "revanced-gmscore"
            }
        }

        val seenPackages = mutableSetOf<String>()
        val pending = mutableListOf<PendingAppUpdate>()

        // 1. Catalog apps (hiding standalone microG Services when Google Play Services is installed)
        for (app in allCatalog) {
            if (app.hiddenFromMainList) continue
            if (app.id == "microg-gmscore" && gmsPresent) continue
            if ((app.id == "revanced-gmscore" || app.id == "morphe-microg-re") && app.id != activeMicroGId) continue
            val latest = app.latestVersion?.takeIf { it.isNotBlank() } ?: continue
            val inspection = PackageSignatureHelper.inspect(context, app.packageName)
            if (inspection.hasSystemConflict || !inspection.isInstalled || inspection.versionName == null) continue

            val allowBeta = settings.storeIncludeBetaDev || app.packageName in settings.storeBetaOptInPackages
            if (!ReleaseChannelFilter.isSafeUpdateCandidate(
                    packageName = app.packageName,
                    installedVersion = inspection.versionName,
                    remoteVersion = latest,
                    remoteBuildTag = app.remoteBuildTag,
                    assetName = app.apkFileName,
                    isPrerelease = app.isPrerelease,
                    allowBetaDev = allowBeta
                )
            ) {
                continue
            }

            val buildRecord = builds[app.packageName]?.takeIf { rec ->
                val sameAppIfSharedPkg = app.group != "MICROG" || rec.appId == app.id
                val instVer = VersionComparator.normalize(inspection.versionName)
                val recVer = VersionComparator.normalize(rec.installedAppVersion)
                sameAppIfSharedPkg && (
                    recVer.isBlank() || recVer.equals(instVer, ignoreCase = true) ||
                        (rec.installedVersionCode > 0L && rec.installedVersionCode == inspection.versionCode)
                    )
            }

            val eval = VersionComparator.evaluate(
                installedRaw = inspection.versionName,
                remoteRaw = latest,
                installedVersionCode = inspection.versionCode,
                remoteVersionCode = app.remoteVersionCode,
                versionSourceUsed = app.versionSourceUsed ?: app.versionSource,
                installedBuildTag = buildRecord?.buildTag,
                remoteBuildTag = app.remoteBuildTag,
                packageName = app.packageName,
                assetName = app.apkFileName,
                allowBetaDev = allowBeta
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
                        latestBuildTag = app.remoteBuildTag,
                        isCatalogApp = true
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

            val allowBeta = settings.storeIncludeBetaDev || saved.packageName in settings.storeBetaOptInPackages
            if (!ReleaseChannelFilter.isSafeUpdateCandidate(
                    packageName = saved.packageName,
                    installedVersion = inspection.versionName,
                    remoteVersion = latest,
                    remoteBuildTag = null,
                    assetName = saved.apkFileName,
                    isPrerelease = false,
                    allowBetaDev = allowBeta
                )
            ) {
                continue
            }

            val eval = VersionComparator.evaluate(
                installedRaw = inspection.versionName,
                remoteRaw = latest,
                installedVersionCode = inspection.versionCode,
                packageName = saved.packageName,
                assetName = saved.apkFileName,
                allowBetaDev = allowBeta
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
                        latestVersion = latest,
                        isCatalogApp = false
                    )
                )
            }
        }

        pending.sortedBy { it.appName.lowercase() }
    }

    /**
     * Reconciles current pending updates against Room dedupe state and posts, updates, or cancels
     * grouped update notifications.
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
                postGroupedNotifications(pending, silentUpdate = true)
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

        postGroupedNotifications(pending, silentUpdate = !forceNotify && isNotificationActive())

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
        runCatching { notificationManager.cancel(notificationIdForPackage(packageName)) }
        val remaining = collectPendingUpdates()
        if (remaining.isEmpty()) {
            cancelNotification()
        } else if (isNotificationActive()) {
            postGroupedNotifications(remaining, silentUpdate = true)
        }
        runCatching { WidgetRefreshWorker.triggerImmediate(context) }
    }

    fun sendTestNotification(): Result<String> {
        if (!hasNotificationPermission()) {
            return Result.failure(IllegalStateException("Notification permission is denied. Grant notifications permission first."))
        }
        if (!areNotificationsEnabledInSystem()) {
            return Result.failure(IllegalStateException("App notifications are disabled in Android settings."))
        }
        if (getChannelImportance() == NotificationManager.IMPORTANCE_NONE) {
            return Result.failure(IllegalStateException("The 'App updates' notification channel is muted or disabled."))
        }
        ensureChannel()

        val viewIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_ROUTE, "apps?updateAll=false&focusUpdates=true")
        }
        val viewPendingIntent = PendingIntent.getActivity(
            context,
            REQ_TEST,
            viewIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("A2Z DroidHub notifications working")
            .setContentText("You will receive grouped update alerts here when new app versions arrive.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(viewPendingIntent)
            .build()

        return runCatching {
            notificationManager.notify(TEST_NOTIFICATION_ID, notif)
            "Test notification sent"
        }
    }

    fun cancelNotification() {
        runCatching {
            notificationManager.activeNotifications
                .filter { it.id == NOTIFICATION_ID || it.notification.group == GROUP_KEY_APP_UPDATES }
                .forEach { notificationManager.cancel(it.id) }
            notificationManager.cancel(NOTIFICATION_ID)
        }
    }

    private fun isNotificationActive(): Boolean {
        return runCatching {
            notificationManager.activeNotifications.any {
                it.id == NOTIFICATION_ID || it.notification.group == GROUP_KEY_APP_UPDATES
            }
        }.getOrDefault(false)
    }

    private fun postGroupedNotifications(
        pending: List<PendingAppUpdate>,
        silentUpdate: Boolean
    ) {
        if (!hasNotificationPermission()) return
        if (!areNotificationsEnabledInSystem()) return
        if (getChannelImportance() == NotificationManager.IMPORTANCE_NONE) return
        ensureChannel()

        val activeChildIds = pending.map { notificationIdForPackage(it.packageName) }.toSet()
        // Cancel stale child notifications for apps that are no longer pending
        runCatching {
            notificationManager.activeNotifications
                .filter {
                    it.id != NOTIFICATION_ID &&
                        it.id != TEST_NOTIFICATION_ID &&
                        it.notification.group == GROUP_KEY_APP_UPDATES &&
                        it.id !in activeChildIds
                }
                .forEach { notificationManager.cancel(it.id) }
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

        // Post individual child notifications in the updates group
        pending.forEach { item ->
            val childId = notificationIdForPackage(item.packageName)
            val route = if (item.isCatalogApp) {
                "apps/detail/${item.appId}"
            } else {
                "apps?updateAll=false&focusUpdates=true"
            }
            val childIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_START_ROUTE, route)
            }
            val childPendingIntent = PendingIntent.getActivity(
                context,
                childId,
                childIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val installedNorm = VersionComparator.normalize(item.installedVersion)
            val latestNorm = VersionComparator.normalize(item.latestVersion)
            val versionLine = buildString {
                append("$installedNorm → $latestNorm")
                item.latestBuildTag?.takeIf {
                    it.isNotBlank() && VersionComparator.normalize(it) != latestNorm
                }?.let { tag ->
                    append(" · Build ${VersionComparator.normalize(tag)}")
                }
            }

            val childNotif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_droidhub)
                .setContentTitle("${item.appName} update available")
                .setContentText(versionLine)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setGroup(GROUP_KEY_APP_UPDATES)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(childPendingIntent)
                .addAction(0, "View", childPendingIntent)
                .build()

            runCatching { notificationManager.notify(childId, childNotif) }
        }

        // Post the group summary notification with Update all & View actions
        val count = pending.size
        val title = if (count == 1) "1 app update available" else "$count app updates available"
        val summaryLine = pending.joinToString(", ") {
            "${it.appName} ${VersionComparator.normalize(it.latestVersion)}"
        }
        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle(title)
            .setSummaryText(summaryLine)
        pending.take(6).forEach { item ->
            inboxStyle.addLine(
                "${item.appName}: ${VersionComparator.normalize(item.installedVersion)} → ${VersionComparator.normalize(item.latestVersion)}"
            )
        }
        if (pending.size > 6) {
            inboxStyle.addLine("+${pending.size - 6} more")
        }

        val summaryNotification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(title)
            .setContentText(summaryLine)
            .setStyle(inboxStyle)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setGroup(GROUP_KEY_APP_UPDATES)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .setAutoCancel(true)
            .setOnlyAlertOnce(silentUpdate)
            .setContentIntent(viewPendingIntent)
            .addAction(0, "Update all", updateAllPendingIntent)
            .addAction(0, "View", viewPendingIntent)
            .build()

        runCatching { notificationManager.notify(NOTIFICATION_ID, summaryNotification) }
    }

    companion object {
        const val CHANNEL_ID = "a2z_app_updates_channel"
        const val CHANNEL_NAME = "App updates"
        const val GROUP_KEY_APP_UPDATES = "com.example.APP_UPDATES_GROUP"
        const val NOTIFICATION_ID = 5042
        private const val TEST_NOTIFICATION_ID = 5099
        private const val CHILD_NOTIFICATION_BASE_ID = 60000
        private const val REQ_VIEW = 5101
        private const val REQ_UPDATE_ALL = 5102
        private const val REQ_TEST = 5103

        fun notificationIdForPackage(packageName: String): Int =
            CHILD_NOTIFICATION_BASE_ID + (packageName.hashCode() and 0x0FFFFFFF)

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
        CoroutineScope(
            SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
        ).launch {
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
