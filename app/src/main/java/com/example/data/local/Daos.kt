package com.example.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CatalogDao {
    @Query("SELECT * FROM catalog_apps ORDER BY name ASC")
    fun observeAll(): Flow<List<CatalogAppEntity>>

    @Query("SELECT * FROM catalog_apps")
    suspend fun getAll(): List<CatalogAppEntity>

    @Query("SELECT * FROM catalog_apps WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CatalogAppEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(apps: List<CatalogAppEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(app: CatalogAppEntity)

    @Query("UPDATE catalog_apps SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("DELETE FROM catalog_apps")
    suspend fun clearAll()
}

@Dao
interface BatteryHistoryDao {
    @Query("SELECT * FROM battery_history WHERE timestampMs >= :sinceMs ORDER BY timestampMs ASC")
    fun observeSince(sinceMs: Long): Flow<List<BatteryHistoryEntity>>

    @Query("SELECT * FROM battery_history ORDER BY timestampMs DESC LIMIT 240")
    fun observeRecent(): Flow<List<BatteryHistoryEntity>>

    @Query("SELECT MIN(temperatureC) FROM battery_history WHERE temperatureC > 0")
    fun observeMinTemp(): Flow<Float?>

    @Query("SELECT MAX(temperatureC) FROM battery_history")
    fun observeMaxTemp(): Flow<Float?>

    @Query("SELECT MAX(ABS(currentMa)) FROM battery_history WHERE isCharging = 1")
    fun observePeakChargeCurrentMa(): Flow<Int?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(sample: BatteryHistoryEntity)

    @Query("DELETE FROM battery_history WHERE timestampMs < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long)
}

@Dao
interface ChargeSessionDao {
    @Query("SELECT * FROM charge_sessions ORDER BY startTimeMs DESC LIMIT 50")
    fun observeSessions(): Flow<List<ChargeSessionEntity>>

    @Query("SELECT * FROM charge_sessions WHERE endTimeMs IS NULL ORDER BY startTimeMs DESC LIMIT 1")
    suspend fun getActiveSession(): ChargeSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: ChargeSessionEntity): Long

    @Update
    suspend fun update(session: ChargeSessionEntity)
}

@Dao
interface ClipboardDao {
    @Query("SELECT * FROM clipboard_entries ORDER BY pinned DESC, timestampMs DESC LIMIT 50")
    fun observeAll(): Flow<List<ClipboardEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ClipboardEntryEntity)

    @Query("UPDATE clipboard_entries SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("DELETE FROM clipboard_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM clipboard_entries WHERE pinned = 0")
    suspend fun clearUnpinned()
}

@Dao
interface RecentSearchDao {
    @Query("SELECT * FROM recent_searches ORDER BY timestampMs DESC LIMIT 8")
    fun observeRecent(): Flow<List<RecentSearchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: RecentSearchEntity)

    @Query("DELETE FROM recent_searches WHERE `query` = :query")
    suspend fun delete(query: String)

    @Query("DELETE FROM recent_searches")
    suspend fun clearAll()
}

@Dao
interface TransferHistoryDao {
    @Query("SELECT * FROM transfer_history ORDER BY timestampMs DESC LIMIT 50")
    fun observeAll(): Flow<List<TransferHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: TransferHistoryEntity)

    @Query("DELETE FROM transfer_history")
    suspend fun clearAll()
}

@Dao
interface ThermalLogDao {
    @Query("SELECT * FROM thermal_logs WHERE timestampMs >= :sinceMs ORDER BY timestampMs ASC")
    fun observeSince(sinceMs: Long): Flow<List<ThermalLogEntity>>

    @Query("SELECT * FROM thermal_logs ORDER BY batteryTempC DESC LIMIT 10")
    fun observeHottestMoments(): Flow<List<ThermalLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ThermalLogEntity)

    @Query("DELETE FROM thermal_logs WHERE timestampMs < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long)
}

@Dao
interface DnsRuleDao {
    @Query("SELECT * FROM dns_rules ORDER BY domain ASC")
    fun observeAll(): Flow<List<DnsRuleEntity>>

    @Query("SELECT domain FROM dns_rules WHERE ruleType = 'ALLOW'")
    suspend fun getAllowedDomains(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: DnsRuleEntity)

    @Query("DELETE FROM dns_rules WHERE domain = :domain")
    suspend fun delete(domain: String)
}

@Dao
interface QuickNoteDao {
    @Query("SELECT * FROM quick_notes ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<QuickNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: QuickNoteEntity): Long

    @Query("DELETE FROM quick_notes WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface QrHistoryDao {
    @Query("SELECT * FROM qr_history ORDER BY timestampMs DESC LIMIT 50")
    fun observeAll(): Flow<List<QrHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: QrHistoryEntity)

    @Query("DELETE FROM qr_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM qr_history")
    suspend fun clearAll()
}

@Dao
interface AppUsageLimitDao {
    @Query("SELECT * FROM app_usage_limits ORDER BY appName ASC")
    fun observeAll(): Flow<List<AppUsageLimitEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(limit: AppUsageLimitEntity)

    @Query("DELETE FROM app_usage_limits WHERE packageName = :packageName")
    suspend fun delete(packageName: String)
}

@Dao
interface FDroidAppDao {
    @Query(
        "SELECT * FROM fdroid_index_apps WHERE name LIKE '%' || :query || '%' " +
            "OR summary LIKE '%' || :query || '%' OR packageName LIKE '%' || :query || '%' " +
            "OR categories LIKE '%' || :query || '%' " +
            "ORDER BY lastUpdatedMs DESC LIMIT :limit"
    )
    suspend fun search(query: String, limit: Int = 30): List<FDroidAppEntity>

    @Query(
        "SELECT * FROM fdroid_index_apps WHERE categories LIKE '%' || :category || '%' " +
            "ORDER BY lastUpdatedMs DESC LIMIT :limit"
    )
    suspend fun getByCategory(category: String, limit: Int = 60): List<FDroidAppEntity>

    @Query("SELECT * FROM fdroid_index_apps ORDER BY lastUpdatedMs DESC LIMIT :limit")
    suspend fun getTopApps(limit: Int = 60): List<FDroidAppEntity>

    @Query("SELECT * FROM fdroid_index_apps ORDER BY lastUpdatedMs DESC LIMIT :limit OFFSET :offset")
    suspend fun getPaged(limit: Int, offset: Int): List<FDroidAppEntity>

    @Query(
        "SELECT * FROM fdroid_index_apps WHERE name LIKE '%' || :query || '%' " +
            "OR summary LIKE '%' || :query || '%' OR packageName LIKE '%' || :query || '%' " +
            "OR categories LIKE '%' || :query || '%' " +
            "ORDER BY lastUpdatedMs DESC LIMIT :limit OFFSET :offset"
    )
    suspend fun searchPaged(query: String, limit: Int, offset: Int): List<FDroidAppEntity>

    @Query("SELECT * FROM fdroid_index_apps WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): FDroidAppEntity?

    @Query("SELECT * FROM fdroid_index_apps WHERE packageName IN (:packageNames)")
    suspend fun getByPackages(packageNames: List<String>): List<FDroidAppEntity>

    @Query("SELECT COUNT(*) FROM fdroid_index_apps")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM fdroid_index_apps WHERE sourceRepo = :sourceRepo")
    suspend fun countBySource(sourceRepo: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(apps: List<FDroidAppEntity>)

    @Query("DELETE FROM fdroid_index_apps WHERE sourceRepo = :sourceRepo")
    suspend fun clearBySource(sourceRepo: String)

    @Query("DELETE FROM fdroid_index_apps")
    suspend fun clearAll()
}

@Dao
interface DownloadTaskDao {
    @Query("SELECT * FROM store_download_tasks ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM store_download_tasks ORDER BY updatedAtMs DESC")
    suspend fun getAll(): List<DownloadTaskEntity>

    @Query("SELECT * FROM store_download_tasks WHERE appId = :appId LIMIT 1")
    suspend fun getByAppId(appId: String): DownloadTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: DownloadTaskEntity)

    @Query("DELETE FROM store_download_tasks WHERE appId = :appId")
    suspend fun deleteByAppId(appId: String)

    @Query("DELETE FROM store_download_tasks WHERE status = 'COMPLETED'")
    suspend fun clearCompleted()
}

@Dao
interface SavedUserAppDao {
    @Query("SELECT * FROM saved_user_apps ORDER BY savedAtMs DESC")
    fun observeAll(): Flow<List<SavedUserAppEntity>>

    @Query("SELECT * FROM saved_user_apps ORDER BY savedAtMs DESC")
    suspend fun getAll(): List<SavedUserAppEntity>

    @Query("SELECT * FROM saved_user_apps WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SavedUserAppEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(app: SavedUserAppEntity)

    @Query("DELETE FROM saved_user_apps WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface WidgetConfigDao {
    @Query("SELECT * FROM widget_configs WHERE appWidgetId = :widgetId LIMIT 1")
    suspend fun getByWidgetId(widgetId: Int): WidgetConfigEntity?

    @Query("SELECT * FROM widget_configs")
    suspend fun getAll(): List<WidgetConfigEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: WidgetConfigEntity)

    @Query("DELETE FROM widget_configs WHERE appWidgetId = :widgetId")
    suspend fun delete(widgetId: Int)
}

@Dao
interface AppUpdateStateDao {
    @Query("SELECT * FROM app_update_state")
    fun observeAll(): Flow<List<AppUpdateStateEntity>>

    @Query("SELECT * FROM app_update_state")
    suspend fun getAll(): List<AppUpdateStateEntity>

    @Query("SELECT * FROM app_update_state WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): AppUpdateStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: AppUpdateStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(states: List<AppUpdateStateEntity>)

    @Query("UPDATE app_update_state SET lastNotifiedVersion = NULL, lastNotifiedBuildTag = NULL WHERE packageName = :packageName")
    suspend fun clearNotifiedVersion(packageName: String)

    @Query("DELETE FROM app_update_state")
    suspend fun clearAll()
}

@Dao
interface InstalledBuildRecordDao {
    @Query("SELECT * FROM installed_build_records")
    fun observeAll(): Flow<List<InstalledBuildRecordEntity>>

    @Query("SELECT * FROM installed_build_records")
    suspend fun getAll(): List<InstalledBuildRecordEntity>

    @Query("SELECT * FROM installed_build_records WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): InstalledBuildRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: InstalledBuildRecordEntity)

    @Query("DELETE FROM installed_build_records WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)
}

@Dao
interface UpdateCheckLogDao {
    @Query("SELECT * FROM update_check_logs ORDER BY checkedAtMs DESC, sortOrder ASC, appName ASC")
    fun observeAll(): Flow<List<UpdateCheckLogEntity>>

    @Query("SELECT * FROM update_check_logs ORDER BY checkedAtMs DESC, sortOrder ASC, appName ASC")
    suspend fun getAll(): List<UpdateCheckLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: UpdateCheckLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<UpdateCheckLogEntity>)

    @Query("DELETE FROM update_check_logs")
    suspend fun clearAll()
}

@Dao
interface MicroGPreferenceDao {
    @Query("SELECT * FROM microg_preference WHERE id = 'default' LIMIT 1")
    fun observePreference(): Flow<MicroGPreferenceEntity?>

    @Query("SELECT * FROM microg_preference WHERE id = 'default' LIMIT 1")
    suspend fun getPreference(): MicroGPreferenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pref: MicroGPreferenceEntity)
}

@Dao
interface AutomationDao {
    @Query("SELECT * FROM automations ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<AutomationEntity>>

    @Query("SELECT * FROM automations ORDER BY updatedAtMs DESC")
    suspend fun getAll(): List<AutomationEntity>

    @Query("SELECT * FROM automations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AutomationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AutomationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<AutomationEntity>)

    @Query("UPDATE automations SET enabled = :enabled, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis())

    @Query("UPDATE automations SET lastRunAtMs = :runAtMs, lastRunStatus = :status, lastRunReason = :reason WHERE id = :id")
    suspend fun updateLastRun(id: String, runAtMs: Long, status: String, reason: String)

    @Query("DELETE FROM automations WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM automations")
    suspend fun clearAll()
}

@Dao
interface AutomationHistoryDao {
    @Query("SELECT * FROM automation_history ORDER BY timestampMs DESC LIMIT 200")
    fun observeRecent(): Flow<List<AutomationHistoryEntity>>

    @Insert
    suspend fun insert(entry: AutomationHistoryEntity)

    @Query("DELETE FROM automation_history")
    suspend fun clearAll()
}

@Dao
interface ChargeGuardDao {
    @Query("SELECT * FROM charge_guard_events ORDER BY timestampMs DESC LIMIT 200")
    fun observeHistory(): Flow<List<ChargeGuardEventEntity>>

    @Query("SELECT COUNT(*) FROM charge_guard_events WHERE action = 'ALERT_TRIGGERED'")
    fun observeAlertCount(): Flow<Int>

    @Query("SELECT AVG(timeAboveTargetMs) FROM charge_guard_events WHERE action = 'UNPLUGGED' AND timeAboveTargetMs > 0")
    fun observeAvgTimeAboveTargetMs(): Flow<Long?>

    @Query("SELECT COUNT(*) FROM charge_guard_events WHERE action = 'UNPLUGGED' AND endedAtOrBelowTarget = 1")
    fun observeSessionsAtOrBelowTargetCount(): Flow<Int>

    @Insert
    suspend fun insert(event: ChargeGuardEventEntity)

    @Query("DELETE FROM charge_guard_events")
    suspend fun clearAll()
}

@Dao
interface NotificationLogDao {
    @Query("SELECT * FROM notification_logs ORDER BY timestampMs DESC LIMIT 500")
    fun observeAll(): Flow<List<NotificationLogEntity>>

    @Query("SELECT * FROM notification_logs WHERE postponedForDigest = 1 ORDER BY timestampMs DESC LIMIT 100")
    suspend fun getPendingDigestItems(): List<NotificationLogEntity>

    @Query("UPDATE notification_logs SET postponedForDigest = 0 WHERE postponedForDigest = 1")
    suspend fun clearPendingDigestFlags()

    @Query("UPDATE notification_logs SET wasRemoved = 1 WHERE notificationKey = :key")
    suspend fun markRemoved(key: String)

    @Query("SELECT COUNT(*) FROM notification_logs WHERE wasBlocked = 1")
    fun observeBlockedCount(): Flow<Int>

    @Insert
    suspend fun insert(entry: NotificationLogEntity)

    @Query("DELETE FROM notification_logs WHERE timestampMs < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long)

    @Query("DELETE FROM notification_logs")
    suspend fun clearAll()
}

@Dao
interface PerformanceSessionDao {
    @Query("SELECT * FROM performance_sessions ORDER BY startTimeMs DESC LIMIT 50")
    fun observeRecent(): Flow<List<PerformanceSessionEntity>>

    @Insert
    suspend fun insert(session: PerformanceSessionEntity)

    @Query("DELETE FROM performance_sessions")
    suspend fun clearAll()
}

@Dao
interface HapticPatternDao {
    @Query("SELECT * FROM haptic_patterns ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<HapticPatternEntity>>

    @Query("SELECT * FROM haptic_patterns WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): HapticPatternEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pattern: HapticPatternEntity)

    @Query("DELETE FROM haptic_patterns WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SoundProfileDao {
    @Query("SELECT * FROM sound_profiles ORDER BY name ASC")
    fun observeAll(): Flow<List<SoundProfileEntity>>

    @Query("SELECT * FROM sound_profiles WHERE id = :id OR LOWER(name) = LOWER(:id) LIMIT 1")
    suspend fun findByIdOrName(id: String): SoundProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: SoundProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(profiles: List<SoundProfileEntity>)

    @Query("DELETE FROM sound_profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CloneCheckpointDao {
    @Query("SELECT * FROM clone_session_checkpoints WHERE status != 'COMPLETED' ORDER BY updatedAtMs DESC LIMIT 1")
    fun observeLatestResumable(): Flow<CloneSessionCheckpointEntity?>

    @Query("SELECT * FROM clone_session_checkpoints WHERE status != 'COMPLETED' ORDER BY updatedAtMs DESC LIMIT 1")
    suspend fun getLatestResumable(): CloneSessionCheckpointEntity?

    @Query("SELECT * FROM clone_session_checkpoints WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getById(sessionId: String): CloneSessionCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(checkpoint: CloneSessionCheckpointEntity)

    @Query("UPDATE clone_session_checkpoints SET status = :status, updatedAtMs = :updatedAtMs WHERE sessionId = :sessionId")
    suspend fun updateStatus(sessionId: String, status: String, updatedAtMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM clone_session_checkpoints WHERE sessionId = :sessionId")
    suspend fun delete(sessionId: String)

    @Query("DELETE FROM clone_session_checkpoints")
    suspend fun clearAll()
}

@Dao
interface DownloadItemDao {
    @Query("SELECT * FROM download_items ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<DownloadItemEntity>>

    @Query("SELECT * FROM download_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DownloadItemEntity?

    @Query("SELECT * FROM download_items WHERE status IN ('QUEUED', 'DOWNLOADING') ORDER BY createdAtMs ASC")
    suspend fun getActiveDownloads(): List<DownloadItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DownloadItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<DownloadItemEntity>)

    @Query(
        "UPDATE download_items SET downloadedBytes = :downloaded, totalBytes = :total, " +
            "speedBytesPerSec = :speed, status = :status, updatedAtMs = :updatedAtMs WHERE id = :id"
    )
    suspend fun updateProgress(
        id: String,
        downloaded: Long,
        total: Long,
        speed: Long,
        status: String,
        updatedAtMs: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE download_items SET status = :status, errorMessage = :errorMessage, " +
            "speedBytesPerSec = 0, updatedAtMs = :updatedAtMs WHERE id = :id"
    )
    suspend fun updateStatus(
        id: String,
        status: String,
        errorMessage: String? = null,
        updatedAtMs: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE download_items SET status = 'COMPLETED', savedPath = :savedPath, savedUri = :savedUri, " +
            "downloadedBytes = :finalBytes, totalBytes = :finalBytes, speedBytesPerSec = 0, " +
            "errorMessage = NULL, updatedAtMs = :updatedAtMs WHERE id = :id"
    )
    suspend fun markCompleted(
        id: String,
        savedPath: String?,
        savedUri: String?,
        finalBytes: Long,
        updatedAtMs: Long = System.currentTimeMillis()
    )

    @Query("UPDATE download_items SET title = :title, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateTitle(id: String, title: String, updatedAtMs: Long = System.currentTimeMillis())

    @Query("SELECT * FROM download_items WHERE status IN ('DOWNLOADING', 'QUEUED') ORDER BY createdAtMs ASC")
    suspend fun getInterruptedDownloads(): List<DownloadItemEntity>

    @Query("DELETE FROM download_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM download_items WHERE status IN ('COMPLETED', 'FAILED', 'CANCELLED')")
    suspend fun clearFinished()

    @Query("DELETE FROM download_items WHERE status IN ('COMPLETED', 'FAILED', 'CANCELLED', 'PAUSED')")
    suspend fun clearStoppedAndDone()

    @Query("SELECT * FROM download_items WHERE status IN ('WAITING_NETWORK', 'WAITING_WIFI', 'PAUSED') ORDER BY createdAtMs ASC")
    suspend fun getRetryableItems(): List<DownloadItemEntity>
}

@Dao
interface TransferJournalDao {
    @Query("SELECT * FROM transfer_journal WHERE sessionId = :sessionId")
    suspend fun getForSession(sessionId: String): List<TransferJournalEntity>

    @Query("SELECT * FROM transfer_journal WHERE sessionId = :sessionId AND status = 'VERIFIED'")
    suspend fun getVerifiedForSession(sessionId: String): List<TransferJournalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: TransferJournalEntity)

    @Query("DELETE FROM transfer_journal WHERE sessionId = :sessionId")
    suspend fun clearSession(sessionId: String)

    @Query("DELETE FROM transfer_journal")
    suspend fun clearAll()
}

@Dao
interface TransferLogDao {
    @Query("SELECT * FROM transfer_logs ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<TransferLogEntity>>

    @Query("SELECT * FROM transfer_logs ORDER BY timestampMs DESC LIMIT 300")
    suspend fun getRecent(): List<TransferLogEntity>

    @Insert
    suspend fun insert(entry: TransferLogEntity)

    @Query("DELETE FROM transfer_logs")
    suspend fun clearAll()
}

@Dao
interface ChargerBenchmarkDao {
    @Query("SELECT * FROM charger_benchmarks ORDER BY peakWatts DESC, avgWatts DESC")
    fun observeRanked(): Flow<List<ChargerBenchmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ChargerBenchmarkEntity)

    @Query("DELETE FROM charger_benchmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM charger_benchmarks")
    suspend fun clearAll()
}

@Dao
interface ScanPdfHistoryDao {
    @Query("SELECT * FROM scan_pdf_history ORDER BY createdAtMs DESC LIMIT 200")
    fun observeAll(): Flow<List<ScanPdfHistoryEntity>>

    @Query("SELECT * FROM scan_pdf_history ORDER BY createdAtMs DESC LIMIT 200")
    suspend fun getAll(): List<ScanPdfHistoryEntity>

    @Query("SELECT * FROM scan_pdf_history ORDER BY createdAtMs DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 3): List<ScanPdfHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ScanPdfHistoryEntity): Long

    @Query("UPDATE scan_pdf_history SET name = :newName WHERE id = :id")
    suspend fun rename(id: Long, newName: String)

    @Query("DELETE FROM scan_pdf_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM scan_pdf_history")
    suspend fun clearAll()
}

data class PriceHistoryEventRow(
    val pointId: Long,
    val productId: String,
    val productTitle: String,
    val platform: String,
    val currencySymbol: String,
    val imageUrl: String?,
    val price: Double,
    val timestampMs: Long,
    val source: String,
    val note: String,
    val isAlertTriggered: Boolean
)

data class TrackedProductWithPricePoints(
    @Embedded val product: TrackedProductEntity,
    @Relation(parentColumn = "id", entityColumn = "productId")
    val pricePoints: List<PricePointEntity>
)

@Dao
interface PriceTrackerDao {
    @Query("SELECT * FROM tracked_products ORDER BY createdAtMs DESC")
    fun observeProducts(): Flow<List<TrackedProductEntity>>

    @Transaction
    @Query("SELECT * FROM tracked_products ORDER BY createdAtMs DESC")
    fun observeProductsWithPricePoints(): Flow<List<TrackedProductWithPricePoints>>

    @Query("SELECT * FROM tracked_products ORDER BY createdAtMs DESC")
    suspend fun getProducts(): List<TrackedProductEntity>

    @Query("SELECT * FROM tracked_products WHERE id = :id LIMIT 1")
    fun observeProduct(id: String): Flow<TrackedProductEntity?>

    @Query("SELECT * FROM tracked_products WHERE id = :id LIMIT 1")
    suspend fun getProduct(id: String): TrackedProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(product: TrackedProductEntity)

    @Query("UPDATE tracked_products SET isWatchlisted = :watchlisted WHERE id = :id")
    suspend fun setWatchlisted(id: String, watchlisted: Boolean)

    @Query("UPDATE tracked_products SET isPaused = :paused WHERE id = :id")
    suspend fun setPaused(id: String, paused: Boolean)

    @Query("UPDATE tracked_products SET alertEnabled = :enabled WHERE id = :id")
    suspend fun setAlertEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM tracked_products WHERE id = :id")
    suspend fun deleteProduct(id: String)

    @Query("SELECT * FROM price_points WHERE productId = :productId ORDER BY timestampMs ASC")
    fun observePricePoints(productId: String): Flow<List<PricePointEntity>>

    @Query("SELECT * FROM price_points ORDER BY timestampMs ASC")
    fun observeAllPricePoints(): Flow<List<PricePointEntity>>

    @Query("SELECT * FROM price_points WHERE productId = :productId ORDER BY timestampMs ASC")
    suspend fun getPricePoints(productId: String): List<PricePointEntity>

    @Insert
    suspend fun insertPricePoint(point: PricePointEntity)

    @Query(
        """
        SELECT pp.id AS pointId,
               pp.productId AS productId,
               tp.title AS productTitle,
               tp.platform AS platform,
               tp.currencySymbol AS currencySymbol,
               tp.imageUrl AS imageUrl,
               pp.price AS price,
               pp.timestampMs AS timestampMs,
               pp.source AS source,
               pp.note AS note,
               pp.isAlertTriggered AS isAlertTriggered
        FROM price_points pp
        INNER JOIN tracked_products tp ON tp.id = pp.productId
        ORDER BY pp.timestampMs DESC
        LIMIT :limit
        """
    )
    fun observeRecentPriceEvents(limit: Int = 200): Flow<List<PriceHistoryEventRow>>

    @Query("DELETE FROM price_points WHERE productId = :productId")
    suspend fun clearPricePointsForProduct(productId: String)
}

@Dao
interface StorageScanSnapshotDao {
    @Query("SELECT * FROM storage_scan_snapshot WHERE id = 'latest' LIMIT 1")
    fun observeLatest(): Flow<StorageScanSnapshotEntity?>

    @Query("SELECT * FROM storage_scan_snapshot WHERE id = 'latest' LIMIT 1")
    suspend fun getLatest(): StorageScanSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(snapshot: StorageScanSnapshotEntity)
}

@Dao
interface WallpaperDao {
    @Query("SELECT * FROM wallpapers ORDER BY isDailyNew DESC, popularityScore DESC, cachedAtMs DESC")
    fun observeAllWallpapers(): Flow<List<WallpaperEntity>>

    @Query("SELECT * FROM wallpapers ORDER BY cachedAtMs DESC")
    suspend fun getAllWallpapers(): List<WallpaperEntity>

    @Query("SELECT * FROM wallpapers ORDER BY isDailyNew DESC, popularityScore DESC, cachedAtMs DESC LIMIT :limit OFFSET :offset")
    suspend fun getPaged(limit: Int, offset: Int): List<WallpaperEntity>

    @Query("SELECT * FROM wallpapers WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<WallpaperEntity?>

    @Query("SELECT * FROM wallpapers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WallpaperEntity?

    @Query("SELECT * FROM wallpapers WHERE isFavorite = 1 ORDER BY cachedAtMs DESC")
    fun observeFavorites(): Flow<List<WallpaperEntity>>

    @Query("SELECT * FROM wallpapers WHERE lastViewedAtMs > 0 ORDER BY lastViewedAtMs DESC LIMIT :limit")
    fun observeRecentlyViewed(limit: Int = 50): Flow<List<WallpaperEntity>>

    @Query("SELECT * FROM wallpapers WHERE localFileUri IS NOT NULL AND localFileUri != '' ORDER BY downloadedAtMs DESC")
    fun observeDownloaded(): Flow<List<WallpaperEntity>>

    @Query("SELECT COUNT(*) FROM wallpapers")
    fun observeCachedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM wallpapers WHERE isFavorite = 1")
    fun observeFavoriteCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM wallpapers WHERE localFileUri IS NOT NULL AND localFileUri != ''")
    fun observeDownloadedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM wallpapers WHERE isDailyNew = 1")
    fun observeDailyNewCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<WallpaperEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: WallpaperEntity)

    @Query("UPDATE wallpapers SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("UPDATE wallpapers SET collectionId = :collectionId, isFavorite = 1 WHERE id = :id")
    suspend fun assignToCollection(id: String, collectionId: String)

    @Query("UPDATE wallpapers SET lastViewedAtMs = :ts, viewCount = viewCount + 1 WHERE id = :id")
    suspend fun recordViewed(id: String, ts: Long = System.currentTimeMillis())

    @Query("UPDATE wallpapers SET localFileUri = :uri, localFileName = :fileName, downloadedAtMs = :ts WHERE id = :id")
    suspend fun recordDownloaded(id: String, uri: String, fileName: String, ts: Long = System.currentTimeMillis())

    @Query("UPDATE wallpapers SET localFileUri = NULL, localFileName = NULL, downloadedAtMs = 0 WHERE id = :id")
    suspend fun clearDownloadRecord(id: String)

    @Query("UPDATE wallpapers SET appliedTarget = :target, appliedAtMs = :ts WHERE id = :id")
    suspend fun recordApplied(id: String, target: String, ts: Long = System.currentTimeMillis())

    @Query("DELETE FROM wallpapers WHERE isFavorite = 0 AND (localFileUri IS NULL OR localFileUri = '') AND lastViewedAtMs = 0")
    suspend fun clearTransientCache()

    @Query("DELETE FROM wallpapers WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("SELECT * FROM wallpaper_collections ORDER BY createdAtMs ASC")
    fun observeCollections(): Flow<List<WallpaperCollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCollection(collection: WallpaperCollectionEntity)

    @Query("DELETE FROM wallpaper_collections WHERE id = :collectionId")
    suspend fun deleteCollection(collectionId: String)

    @Query("UPDATE wallpapers SET collectionId = '' WHERE collectionId = :collectionId")
    suspend fun detachCollection(collectionId: String)

    @Query("SELECT * FROM wallpaper_history ORDER BY timestampMs DESC LIMIT :limit")
    fun observeHistory(limit: Int = 120): Flow<List<WallpaperHistoryEntity>>

    @Insert
    suspend fun insertHistory(entry: WallpaperHistoryEntity)

    @Query("DELETE FROM wallpaper_history")
    suspend fun clearHistory()
}

@Dao
interface EdgePanelDao {
    @Query("SELECT * FROM edge_pinned_apps ORDER BY sortOrder ASC, addedAtMs ASC")
    fun observePinnedApps(): Flow<List<PinnedApp>>

    @Query("SELECT * FROM edge_pinned_apps ORDER BY sortOrder ASC, addedAtMs ASC")
    suspend fun getPinnedApps(): List<PinnedApp>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPinnedApp(app: PinnedApp)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPinnedApps(apps: List<PinnedApp>)

    @Query("DELETE FROM edge_pinned_apps WHERE packageName = :packageName")
    suspend fun deletePinnedApp(packageName: String)

    @Query("DELETE FROM edge_pinned_apps")
    suspend fun clearPinnedApps()

    @Query("SELECT * FROM edge_favorite_contacts ORDER BY sortOrder ASC, addedAtMs ASC")
    fun observeFavoriteContacts(): Flow<List<FavoriteContact>>

    @Query("SELECT * FROM edge_favorite_contacts ORDER BY sortOrder ASC, addedAtMs ASC")
    suspend fun getFavoriteContacts(): List<FavoriteContact>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFavoriteContact(contact: FavoriteContact)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFavoriteContacts(contacts: List<FavoriteContact>)

    @Query("DELETE FROM edge_favorite_contacts WHERE id = :id")
    suspend fun deleteFavoriteContact(id: String)

    @Query("DELETE FROM edge_favorite_contacts")
    suspend fun clearFavoriteContacts()

    @Query("SELECT * FROM edge_clip_items ORDER BY pinned DESC, timestampMs DESC LIMIT 30")
    fun observeClipItems(): Flow<List<ClipItem>>

    @Query("SELECT * FROM edge_clip_items ORDER BY pinned DESC, timestampMs DESC LIMIT 30")
    suspend fun getClipItems(): List<ClipItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClipItem(item: ClipItem): Long

    @Query("UPDATE edge_clip_items SET pinned = :pinned WHERE id = :id")
    suspend fun setClipPinned(id: Long, pinned: Boolean)

    @Query("DELETE FROM edge_clip_items WHERE id = :id")
    suspend fun deleteClipItem(id: Long)

    @Query("DELETE FROM edge_clip_items WHERE content = :content")
    suspend fun deleteClipByContent(content: String)

    @Query("DELETE FROM edge_clip_items WHERE pinned = 0 AND id NOT IN (SELECT id FROM edge_clip_items ORDER BY pinned DESC, timestampMs DESC LIMIT 30)")
    suspend fun trimClipItemsTo30()

    @Query("DELETE FROM edge_clip_items WHERE pinned = 0")
    suspend fun clearUnpinnedClips()

    @Query("SELECT * FROM edge_notes ORDER BY pinned DESC, updatedAtMs DESC")
    fun observeNotes(): Flow<List<Note>>

    @Query("SELECT * FROM edge_notes ORDER BY pinned DESC, updatedAtMs DESC")
    suspend fun getNotes(): List<Note>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: Note): Long

    @Query("DELETE FROM edge_notes WHERE id = :id")
    suspend fun deleteNote(id: Long)
}

@Dao
interface OttMoviesDao {
    @Query("SELECT * FROM ott_watchlist ORDER BY addedAtMs DESC")
    fun observeWatchlist(): Flow<List<OttWatchlistEntity>>

    @Query("SELECT COUNT(*) FROM ott_watchlist")
    fun observeWatchlistCount(): Flow<Int>

    @Query("SELECT * FROM ott_watchlist WHERE id = :id LIMIT 1")
    suspend fun getWatchlistItem(id: String): OttWatchlistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchlistItem(item: OttWatchlistEntity)

    @Query("DELETE FROM ott_watchlist WHERE id = :id")
    suspend fun removeWatchlistItem(id: String)

    @Query("SELECT * FROM ott_watch_history ORDER BY lastWatchedAtMs DESC LIMIT 50")
    fun observeHistory(): Flow<List<OttWatchHistoryEntity>>

    @Query("SELECT * FROM ott_watch_history WHERE mediaId = :mediaId ORDER BY lastWatchedAtMs DESC LIMIT 1")
    suspend fun getLatestHistoryForMedia(mediaId: String): OttWatchHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(item: OttWatchHistoryEntity)

    @Query("DELETE FROM ott_watch_history WHERE `key` = :key")
    suspend fun deleteHistoryItem(key: String)

    @Query("DELETE FROM ott_watch_history")
    suspend fun clearHistory()

    @Query("SELECT * FROM ott_addons ORDER BY addedAtMs ASC")
    fun observeAddons(): Flow<List<OttAddonEntity>>

    @Query("SELECT * FROM ott_addons WHERE enabled = 1 ORDER BY addedAtMs ASC")
    suspend fun getEnabledAddons(): List<OttAddonEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAddon(addon: OttAddonEntity)

    @Query("UPDATE ott_addons SET enabled = :enabled WHERE id = :id")
    suspend fun setAddonEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM ott_addons WHERE id = :id")
    suspend fun deleteAddon(id: String)

    @Query("SELECT * FROM ott_playlists ORDER BY addedAtMs ASC")
    fun observePlaylists(): Flow<List<OttPlaylistEntity>>

    @Query("SELECT * FROM ott_playlists WHERE enabled = 1 ORDER BY addedAtMs ASC")
    suspend fun getEnabledPlaylists(): List<OttPlaylistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: OttPlaylistEntity)

    @Query("UPDATE ott_playlists SET enabled = :enabled WHERE id = :id")
    suspend fun setPlaylistEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM ott_playlists WHERE id = :id")
    suspend fun deletePlaylist(id: String)
}




