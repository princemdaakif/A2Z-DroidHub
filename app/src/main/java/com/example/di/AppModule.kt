package com.example.di

import android.content.Context
import androidx.room.Room
import androidx.work.WorkManager
import com.example.data.local.AppDatabase
import com.example.data.local.AppUsageLimitDao
import com.example.data.local.BatteryHistoryDao
import com.example.data.local.CatalogDao
import com.example.data.local.ChargeSessionDao
import com.example.data.local.ClipboardDao
import com.example.data.local.DnsRuleDao
import com.example.data.local.FDroidAppDao
import com.example.data.local.PreferencesRepository
import com.example.data.local.QrHistoryDao
import com.example.data.local.QuickNoteDao
import com.example.data.local.RecentSearchDao
import com.example.data.local.SavedUserAppDao
import com.example.data.local.ThermalLogDao
import com.example.data.local.TransferHistoryDao
import com.example.data.local.WidgetConfigDao
import com.example.data.remote.GitHubApiService
import com.example.data.remote.NetworkInfoApiService
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideMoshi(): Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    @Provides
    @Singleton
    fun provideOkHttpClient(
        @ApplicationContext context: Context,
        preferencesRepository: PreferencesRepository
    ): OkHttpClient {
        val gitHubAuthInterceptor = Interceptor { chain ->
            val request = chain.request()
            if (request.url.host.equals("api.github.com", ignoreCase = true) &&
                request.header("Authorization") == null
            ) {
                val token = runCatching { preferencesRepository.getCachedGitHubTokenSync() }.getOrDefault("")
                if (token.isNotBlank()) {
                    val authenticated = request.newBuilder()
                        .header("Authorization", "Bearer $token")
                        .build()
                    return@Interceptor chain.proceed(authenticated)
                }
            }
            chain.proceed(request)
        }
        val httpCacheDir = java.io.File(context.cacheDir, "okhttp_http_cache")
        val httpCache = okhttp3.Cache(httpCacheDir, 25L * 1024L * 1024L)
        return OkHttpClient.Builder()
            .cache(httpCache)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor(gitHubAuthInterceptor)
            .addNetworkInterceptor(com.example.core.network.LocalTracingInterceptor())
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient, moshi: Moshi): Retrofit =
        Retrofit.Builder()
            .baseUrl("https://api.github.com/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()

    @Provides
    @Singleton
    fun provideGitHubApi(retrofit: Retrofit): GitHubApiService =
        retrofit.create(GitHubApiService::class.java)

    @Provides
    @Singleton
    fun provideNetworkInfoApi(retrofit: Retrofit): NetworkInfoApiService =
        retrofit.create(NetworkInfoApiService::class.java)

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "a2z_droidhub.db")
            .addMigrations(*com.example.data.local.AppDatabaseMigrations.ALL)
            .build()

    @Provides fun provideCatalogDao(db: AppDatabase): CatalogDao = db.catalogDao()
    @Provides fun provideBatteryHistoryDao(db: AppDatabase): BatteryHistoryDao = db.batteryHistoryDao()
    @Provides fun provideChargeSessionDao(db: AppDatabase): ChargeSessionDao = db.chargeSessionDao()
    @Provides fun provideClipboardDao(db: AppDatabase): ClipboardDao = db.clipboardDao()
    @Provides fun provideRecentSearchDao(db: AppDatabase): RecentSearchDao = db.recentSearchDao()
    @Provides fun provideTransferHistoryDao(db: AppDatabase): TransferHistoryDao = db.transferHistoryDao()
    @Provides fun provideThermalLogDao(db: AppDatabase): ThermalLogDao = db.thermalLogDao()
    @Provides fun provideDnsRuleDao(db: AppDatabase): DnsRuleDao = db.dnsRuleDao()
    @Provides fun provideQuickNoteDao(db: AppDatabase): QuickNoteDao = db.quickNoteDao()
    @Provides fun provideQrHistoryDao(db: AppDatabase): QrHistoryDao = db.qrHistoryDao()
    @Provides fun provideAppUsageLimitDao(db: AppDatabase): AppUsageLimitDao = db.appUsageLimitDao()
    @Provides fun provideFDroidAppDao(db: AppDatabase): FDroidAppDao = db.fdroidAppDao()
    @Provides fun provideSavedUserAppDao(db: AppDatabase): SavedUserAppDao = db.savedUserAppDao()
    @Provides fun provideWidgetConfigDao(db: AppDatabase): WidgetConfigDao = db.widgetConfigDao()
    @Provides fun provideAppUpdateStateDao(db: AppDatabase): com.example.data.local.AppUpdateStateDao = db.appUpdateStateDao()
    @Provides fun provideAutomationDao(db: AppDatabase): com.example.data.local.AutomationDao = db.automationDao()
    @Provides fun provideAutomationHistoryDao(db: AppDatabase): com.example.data.local.AutomationHistoryDao = db.automationHistoryDao()
    @Provides fun provideChargeGuardDao(db: AppDatabase): com.example.data.local.ChargeGuardDao = db.chargeGuardDao()
    @Provides fun provideNotificationLogDao(db: AppDatabase): com.example.data.local.NotificationLogDao = db.notificationLogDao()
    @Provides fun providePerformanceSessionDao(db: AppDatabase): com.example.data.local.PerformanceSessionDao = db.performanceSessionDao()
    @Provides fun provideHapticPatternDao(db: AppDatabase): com.example.data.local.HapticPatternDao = db.hapticPatternDao()
    @Provides fun provideSoundProfileDao(db: AppDatabase): com.example.data.local.SoundProfileDao = db.soundProfileDao()
    @Provides fun provideCloneCheckpointDao(db: AppDatabase): com.example.data.local.CloneCheckpointDao = db.cloneCheckpointDao()
    @Provides fun provideDownloadItemDao(db: AppDatabase): com.example.data.local.DownloadItemDao = db.downloadItemDao()
    @Provides fun provideTransferJournalDao(db: AppDatabase): com.example.data.local.TransferJournalDao = db.transferJournalDao()
    @Provides fun provideTransferLogDao(db: AppDatabase): com.example.data.local.TransferLogDao = db.transferLogDao()
    @Provides fun provideChargerBenchmarkDao(db: AppDatabase): com.example.data.local.ChargerBenchmarkDao = db.chargerBenchmarkDao()
    @Provides fun provideInstalledBuildRecordDao(db: AppDatabase): com.example.data.local.InstalledBuildRecordDao = db.installedBuildRecordDao()
    @Provides fun provideUpdateCheckLogDao(db: AppDatabase): com.example.data.local.UpdateCheckLogDao = db.updateCheckLogDao()
    @Provides fun provideMicroGPreferenceDao(db: AppDatabase): com.example.data.local.MicroGPreferenceDao = db.microGPreferenceDao()
    @Provides fun provideScanPdfHistoryDao(db: AppDatabase): com.example.data.local.ScanPdfHistoryDao = db.scanPdfHistoryDao()
    @Provides fun providePriceTrackerDao(db: AppDatabase): com.example.data.local.PriceTrackerDao = db.priceTrackerDao()
    @Provides fun provideStorageScanSnapshotDao(db: AppDatabase): com.example.data.local.StorageScanSnapshotDao = db.storageScanSnapshotDao()
    @Provides fun provideWallpaperDao(db: AppDatabase): com.example.data.local.WallpaperDao = db.wallpaperDao()
    @Provides fun provideEdgePanelDao(db: AppDatabase): com.example.data.local.EdgePanelDao = db.edgePanelDao()
    @Provides fun provideDownloadTaskDao(db: AppDatabase): com.example.data.local.DownloadTaskDao = db.downloadTaskDao()
    @Provides fun provideOttMoviesDao(db: AppDatabase): com.example.data.local.OttMoviesDao = db.ottMoviesDao()

    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager =
        WorkManager.getInstance(context)
}
