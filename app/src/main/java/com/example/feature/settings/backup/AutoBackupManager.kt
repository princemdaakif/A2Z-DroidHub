package com.example.feature.settings.backup

import android.content.Context
import androidx.compose.runtime.Immutable
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class AutoBackupFrequency(val label: String, val shortLabel: String, val intervalHours: Long) {
    OFF("Off", "Off", 0L),
    DAILY("Daily", "Daily", 24L),
    WEEKLY("Weekly", "Weekly", 168L),
    BIWEEKLY("Every 2 weeks", "2 wks", 336L);

    companion object {
        fun fromName(raw: String?): AutoBackupFrequency =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OFF
    }
}

@Immutable
data class AutoBackupSnapshot(
    val fileName: String,
    val absolutePath: String,
    val createdAtMs: Long,
    val sizeBytes: Long
)

@Immutable
data class AutoBackupConfig(
    val frequency: AutoBackupFrequency = AutoBackupFrequency.OFF,
    val retentionCount: Int = 5,
    val onlyWhileCharging: Boolean = true,
    val lastBackupAtMs: Long = 0L,
    val lastError: String? = null
) {
    val enabled: Boolean get() = frequency != AutoBackupFrequency.OFF
}

@Immutable
data class AutoBackupUiState(
    val config: AutoBackupConfig = AutoBackupConfig(),
    val snapshots: List<AutoBackupSnapshot> = emptyList(),
    val isBusy: Boolean = false
)

/**
 * Manages scheduled local JSON backup snapshots stored in app-private storage (`filesDir/auto_backups`).
 * Zero runtime storage permissions required across Android 6-17 (API 23-37).
 */
@Singleton
class AutoBackupManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getBackupDir(): File = File(context.filesDir, BACKUP_DIR_NAME).apply {
        if (!exists()) mkdirs()
    }

    fun getConfig(): AutoBackupConfig {
        return AutoBackupConfig(
            frequency = AutoBackupFrequency.fromName(prefs.getString(KEY_FREQUENCY, AutoBackupFrequency.OFF.name)),
            retentionCount = prefs.getInt(KEY_RETENTION, DEFAULT_RETENTION).coerceIn(MIN_RETENTION, MAX_RETENTION),
            onlyWhileCharging = prefs.getBoolean(KEY_CHARGING_ONLY, true),
            lastBackupAtMs = prefs.getLong(KEY_LAST_BACKUP_MS, 0L),
            lastError = prefs.getString(KEY_LAST_ERROR, null)?.takeIf { it.isNotBlank() }
        )
    }

    fun saveConfig(transform: (AutoBackupConfig) -> AutoBackupConfig): AutoBackupConfig {
        val updated = transform(getConfig()).let {
            it.copy(retentionCount = it.retentionCount.coerceIn(MIN_RETENTION, MAX_RETENTION))
        }
        prefs.edit()
            .putString(KEY_FREQUENCY, updated.frequency.name)
            .putInt(KEY_RETENTION, updated.retentionCount)
            .putBoolean(KEY_CHARGING_ONLY, updated.onlyWhileCharging)
            .putLong(KEY_LAST_BACKUP_MS, updated.lastBackupAtMs)
            .putString(KEY_LAST_ERROR, updated.lastError)
            .apply()
        return updated
    }

    fun saveBackupJson(json: String, retentionCount: Int = getConfig().retentionCount): Result<AutoBackupSnapshot> {
        return runCatching {
            val dir = getBackupDir()
            val fileName = buildSnapshotFileName(System.currentTimeMillis())
            val tmpFile = File(dir, "$fileName.tmp")
            val finalFile = File(dir, fileName)
            tmpFile.writeText(json, Charsets.UTF_8)
            if (finalFile.exists()) finalFile.delete()
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
            pruneOldSnapshots(dir, retentionCount)
            val now = finalFile.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
            saveConfig { it.copy(lastBackupAtMs = now, lastError = null) }
            AutoBackupSnapshot(
                fileName = finalFile.name,
                absolutePath = finalFile.absolutePath,
                createdAtMs = now,
                sizeBytes = finalFile.length()
            )
        }.onFailure { err ->
            saveConfig { it.copy(lastError = err.localizedMessage ?: "Backup failed") }
        }
    }

    fun listSnapshots(): List<AutoBackupSnapshot> {
        val dir = getBackupDir()
        return dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith(FILE_PREFIX) && it.name.endsWith(FILE_SUFFIX) }
            ?.sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
            ?.map { f ->
                AutoBackupSnapshot(
                    fileName = f.name,
                    absolutePath = f.absolutePath,
                    createdAtMs = f.lastModified(),
                    sizeBytes = f.length()
                )
            }
            .orEmpty()
    }

    fun readSnapshotJson(fileName: String): Result<String> {
        return runCatching {
            val target = resolveSafeSnapshotFile(fileName)
                ?: throw IllegalArgumentException("Invalid backup file name")
            if (!target.exists() || !target.isFile) {
                throw IllegalStateException("Backup snapshot no longer exists")
            }
            target.readText(Charsets.UTF_8)
        }
    }

    fun deleteSnapshot(fileName: String): Boolean {
        val target = resolveSafeSnapshotFile(fileName) ?: return false
        return if (target.exists()) target.delete() else false
    }

    fun enforceRetention(retentionCount: Int = getConfig().retentionCount): Int {
        return pruneOldSnapshots(getBackupDir(), retentionCount)
    }

    private fun resolveSafeSnapshotFile(fileName: String): File? {
        if (fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) return null
        if (!fileName.startsWith(FILE_PREFIX) || !fileName.endsWith(FILE_SUFFIX)) return null
        val dir = getBackupDir().canonicalFile
        val candidate = File(dir, fileName).canonicalFile
        return if (candidate.parentFile == dir) candidate else null
    }

    companion object {
        private const val PREFS_NAME = "a2z_auto_backup_prefs"
        private const val BACKUP_DIR_NAME = "auto_backups"
        private const val FILE_PREFIX = "a2z_auto_backup_"
        private const val FILE_SUFFIX = ".json"
        private const val KEY_FREQUENCY = "frequency"
        private const val KEY_RETENTION = "retention_count"
        private const val KEY_CHARGING_ONLY = "charging_only"
        private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
        private const val KEY_LAST_ERROR = "last_error"

        const val MIN_RETENTION = 1
        const val MAX_RETENTION = 20
        const val DEFAULT_RETENTION = 5
        val RETENTION_OPTIONS = listOf(3, 5, 7, 10)

        fun buildSnapshotFileName(timestampMs: Long): String {
            val fmt = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
            return "$FILE_PREFIX${fmt.format(Date(timestampMs))}$FILE_SUFFIX"
        }

        /**
         * Returns the files that should be deleted to keep only the newest [maxKeep] snapshots.
         */
        fun selectExpiredSnapshots(files: List<File>, maxKeep: Int): List<File> {
            val keep = maxKeep.coerceIn(MIN_RETENTION, MAX_RETENTION)
            val sorted = files
                .filter { it.isFile && it.name.startsWith(FILE_PREFIX) && it.name.endsWith(FILE_SUFFIX) }
                .sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
            return if (sorted.size <= keep) emptyList() else sorted.drop(keep)
        }

        fun pruneOldSnapshots(dir: File, maxKeep: Int): Int {
            val existing = dir.listFiles()?.toList().orEmpty()
            var removed = 0
            selectExpiredSnapshots(existing, maxKeep).forEach { file ->
                if (runCatching { file.delete() }.getOrDefault(false)) removed++
            }
            return removed
        }
    }
}
