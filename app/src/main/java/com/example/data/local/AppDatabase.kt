package com.example.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        CatalogAppEntity::class,
        BatteryHistoryEntity::class,
        ChargeSessionEntity::class,
        ClipboardEntryEntity::class,
        RecentSearchEntity::class,
        TransferHistoryEntity::class,
        ThermalLogEntity::class,
        DnsRuleEntity::class,
        QuickNoteEntity::class,
        QrHistoryEntity::class,
        AppUsageLimitEntity::class,
        FDroidAppEntity::class,
        SavedUserAppEntity::class,
        WidgetConfigEntity::class,
        AppUpdateStateEntity::class,
        AutomationEntity::class,
        AutomationHistoryEntity::class,
        ChargeGuardEventEntity::class,
        NotificationLogEntity::class,
        PerformanceSessionEntity::class,
        HapticPatternEntity::class,
        SoundProfileEntity::class,
        CloneSessionCheckpointEntity::class,
        DownloadItemEntity::class,
        TransferJournalEntity::class,
        TransferLogEntity::class,
        ChargerBenchmarkEntity::class,
        InstalledBuildRecordEntity::class,
        UpdateCheckLogEntity::class,
        MicroGPreferenceEntity::class,
        ScanPdfHistoryEntity::class,
        TrackedProductEntity::class,
        PricePointEntity::class,
        StorageScanSnapshotEntity::class,
        WallpaperEntity::class,
        WallpaperCollectionEntity::class,
        WallpaperHistoryEntity::class,
        PinnedApp::class,
        FavoriteContact::class,
        ClipItem::class,
        Note::class,
        DownloadTaskEntity::class,
        OttWatchlistEntity::class,
        OttWatchHistoryEntity::class,
        OttAddonEntity::class,
        OttPlaylistEntity::class
    ],
    version = 21,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun catalogDao(): CatalogDao
    abstract fun batteryHistoryDao(): BatteryHistoryDao
    abstract fun chargeSessionDao(): ChargeSessionDao
    abstract fun clipboardDao(): ClipboardDao
    abstract fun recentSearchDao(): RecentSearchDao
    abstract fun transferHistoryDao(): TransferHistoryDao
    abstract fun thermalLogDao(): ThermalLogDao
    abstract fun dnsRuleDao(): DnsRuleDao
    abstract fun quickNoteDao(): QuickNoteDao
    abstract fun qrHistoryDao(): QrHistoryDao
    abstract fun appUsageLimitDao(): AppUsageLimitDao
    abstract fun fdroidAppDao(): FDroidAppDao
    abstract fun savedUserAppDao(): SavedUserAppDao
    abstract fun widgetConfigDao(): WidgetConfigDao
    abstract fun appUpdateStateDao(): AppUpdateStateDao
    abstract fun automationDao(): AutomationDao
    abstract fun automationHistoryDao(): AutomationHistoryDao
    abstract fun chargeGuardDao(): ChargeGuardDao
    abstract fun notificationLogDao(): NotificationLogDao
    abstract fun performanceSessionDao(): PerformanceSessionDao
    abstract fun hapticPatternDao(): HapticPatternDao
    abstract fun soundProfileDao(): SoundProfileDao
    abstract fun cloneCheckpointDao(): CloneCheckpointDao
    abstract fun downloadItemDao(): DownloadItemDao
    abstract fun transferJournalDao(): TransferJournalDao
    abstract fun transferLogDao(): TransferLogDao
    abstract fun chargerBenchmarkDao(): ChargerBenchmarkDao
    abstract fun installedBuildRecordDao(): InstalledBuildRecordDao
    abstract fun updateCheckLogDao(): UpdateCheckLogDao
    abstract fun microGPreferenceDao(): MicroGPreferenceDao
    abstract fun scanPdfHistoryDao(): ScanPdfHistoryDao
    abstract fun priceTrackerDao(): PriceTrackerDao
    abstract fun storageScanSnapshotDao(): StorageScanSnapshotDao
    abstract fun wallpaperDao(): WallpaperDao
    abstract fun edgePanelDao(): EdgePanelDao
    abstract fun downloadTaskDao(): DownloadTaskDao
    abstract fun ottMoviesDao(): OttMoviesDao
}
