package com.example.feature.tools.wallpapers

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.PreferencesRepository
import com.example.data.local.WallpaperDao
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

@HiltWorker
class WallpaperSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val apiProviders: WallpaperApiProviders,
    private val wallpaperDao: WallpaperDao,
    private val preferencesRepository: PreferencesRepository,
    private val wallpaperManagerHelper: WallpaperManagerHelper,
    private val notificationManager: WallpaperNotificationManager
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val settings = preferencesRepository.getSnapshot()
        if (settings.offlineModeEnabled || !settings.wallpaperDailySyncEnabled) {
            return Result.success()
        }

        val qualityFilter = when (settings.wallpaperDefaultQuality) {
            "UHD_4K" -> WallpaperQualityFilter.UHD_4K
            "QHD_2K" -> WallpaperQualityFilter.QHD_2K
            "FHD" -> WallpaperQualityFilter.FULL_HD
            else -> WallpaperQualityFilter.ALL
        }

        val outcome = apiProviders.fetchFeed(
            category = WallpaperCategory.ALL,
            feedMode = WallpaperFeedMode.DAILY_NEW,
            query = "",
            page = 1,
            qualityFilter = qualityFilter
        )

        val fetched = outcome.items
        if (fetched.isNotEmpty()) {
            val existingById = wallpaperDao.getAllWallpapers().associateBy { it.id }
            val merged = fetched.map { fresh ->
                val old = existingById[fresh.id]
                if (old != null) {
                    fresh.copy(
                        isFavorite = old.isFavorite,
                        collectionId = old.collectionId,
                        lastViewedAtMs = old.lastViewedAtMs,
                        viewCount = old.viewCount,
                        localFileUri = old.localFileUri,
                        localFileName = old.localFileName,
                        downloadedAtMs = old.downloadedAtMs,
                        appliedTarget = old.appliedTarget,
                        appliedAtMs = old.appliedAtMs
                    )
                } else fresh
            }
            wallpaperDao.upsertAll(merged)
            preferencesRepository.setWallpaperSettings(lastSyncMs = System.currentTimeMillis())

            val topSpotlight = merged.first()
            if (settings.wallpaperDailyNotifEnabled) {
                notificationManager.notifyDailyWallpaper(topSpotlight, merged.size)
            }

            when (settings.wallpaperAutoApplyTarget) {
                "HOME" -> wallpaperManagerHelper.applyWallpaper(topSpotlight, WallpaperTarget.HOME)
                "LOCK" -> wallpaperManagerHelper.applyWallpaper(topSpotlight, WallpaperTarget.LOCK)
                "BOTH" -> wallpaperManagerHelper.applyWallpaper(topSpotlight, WallpaperTarget.BOTH)
            }
        }

        return Result.success()
    }

    companion object {
        const val WORK_NAME = "droidhub_wallpapers_daily_sync"

        fun schedule(workManager: WorkManager, enabled: Boolean = true, wifiOnly: Boolean = false) {
            if (!enabled) {
                cancel(workManager)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<WallpaperSyncWorker>(24L, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun cancel(workManager: WorkManager) {
            workManager.cancelUniqueWork(WORK_NAME)
        }
    }
}
