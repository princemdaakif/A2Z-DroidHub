package com.example.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Non-destructive Room migrations from v1 through v12 (DroidHub v2.0).
 * Every migration uses additive CREATE TABLE IF NOT EXISTS / PRAGMA column checks
 * and never drops user-authored tables, ensuring zero user data loss across upgrades.
 */
object AppDatabaseMigrations {

    private fun addColumnIfMissing(
        db: SupportSQLiteDatabase,
        table: String,
        column: String,
        sqlTypeAndDefault: String
    ) {
        val cursor = db.query("PRAGMA table_info(`$table`)")
        var exists = false
        cursor.use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (nameIdx >= 0 && c.getString(nameIdx) == column) {
                    exists = true
                    break
                }
            }
        }
        if (!exists) {
            db.execSQL("ALTER TABLE `$table` ADD COLUMN `$column` $sqlTypeAndDefault")
        }
    }

    private fun tableExists(db: SupportSQLiteDatabase, table: String): Boolean {
        val cursor = db.query(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(table)
        )
        return cursor.use { it.moveToFirst() }
    }

    private fun ensureV11BaseTablesAndColumns(db: SupportSQLiteDatabase) {
        if (tableExists(db, "catalog_apps")) {
            addColumnIfMissing(db, "catalog_apps", "repo", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "catalog_apps", "channel", "TEXT NOT NULL DEFAULT 'stable'")
            addColumnIfMissing(db, "catalog_apps", "versionSource", "TEXT NOT NULL DEFAULT 'release_tag'")
            addColumnIfMissing(db, "catalog_apps", "versionRegex", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "catalog_apps", "remoteBuildTag", "TEXT")
            addColumnIfMissing(db, "catalog_apps", "remoteVersionCode", "INTEGER")
            addColumnIfMissing(db, "catalog_apps", "isPrerelease", "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, "catalog_apps", "versionSourceUsed", "TEXT")
        }
        if (tableExists(db, "quick_notes")) {
            addColumnIfMissing(db, "quick_notes", "checklistJson", "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, "quick_notes", "reminderAtMs", "INTEGER NOT NULL DEFAULT 0")
        }
        if (tableExists(db, "app_update_state")) {
            addColumnIfMissing(db, "app_update_state", "lastNotifiedBuildTag", "TEXT")
        }

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `installed_build_records` (
                `packageName` TEXT NOT NULL,
                `appId` TEXT NOT NULL,
                `installedAppVersion` TEXT NOT NULL,
                `installedVersionCode` INTEGER NOT NULL,
                `buildTag` TEXT NOT NULL,
                `buildDate` TEXT NOT NULL,
                `installedAtMs` INTEGER NOT NULL,
                PRIMARY KEY(`packageName`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `update_check_logs` (
                `appId` TEXT NOT NULL,
                `appName` TEXT NOT NULL,
                `packageName` TEXT NOT NULL,
                `installedVersion` TEXT NOT NULL,
                `remoteVersion` TEXT NOT NULL,
                `parsedValues` TEXT NOT NULL,
                `sourceUsed` TEXT NOT NULL,
                `channel` TEXT NOT NULL,
                `decision` TEXT NOT NULL,
                `reason` TEXT NOT NULL,
                `checkedAtMs` INTEGER NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                PRIMARY KEY(`appId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `clone_session_checkpoints` (
                `sessionId` TEXT NOT NULL,
                `role` TEXT NOT NULL,
                `mode` TEXT NOT NULL,
                `peerName` TEXT NOT NULL,
                `totalFiles` INTEGER NOT NULL,
                `completedFiles` INTEGER NOT NULL,
                `totalBytes` INTEGER NOT NULL,
                `completedBytes` INTEGER NOT NULL,
                `completedRelativePathsJson` TEXT NOT NULL,
                `pendingManifestJson` TEXT NOT NULL,
                `saveDirPath` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `updatedAtMs` INTEGER NOT NULL,
                PRIMARY KEY(`sessionId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `download_items` (
                `id` TEXT NOT NULL,
                `sourceUrl` TEXT NOT NULL,
                `resolvedMediaUrl` TEXT NOT NULL,
                `platform` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `thumbnailUrl` TEXT,
                `mediaType` TEXT NOT NULL,
                `qualityLabel` TEXT NOT NULL,
                `fileName` TEXT NOT NULL,
                `relativeFolder` TEXT NOT NULL,
                `savedPath` TEXT,
                `savedUri` TEXT,
                `totalBytes` INTEGER NOT NULL,
                `downloadedBytes` INTEGER NOT NULL,
                `speedBytesPerSec` INTEGER NOT NULL,
                `status` TEXT NOT NULL,
                `errorMessage` TEXT,
                `supportsRange` INTEGER NOT NULL,
                `createdAtMs` INTEGER NOT NULL,
                `updatedAtMs` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `transfer_journal` (
                `key` TEXT NOT NULL,
                `sessionId` TEXT NOT NULL,
                `relativePath` TEXT NOT NULL,
                `fileSize` INTEGER NOT NULL,
                `expectedSha256` TEXT NOT NULL,
                `bytesTransferred` INTEGER NOT NULL,
                `chunkSize` INTEGER NOT NULL,
                `partFilePath` TEXT NOT NULL,
                `status` TEXT NOT NULL,
                `updatedAtMs` INTEGER NOT NULL,
                PRIMARY KEY(`key`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `transfer_logs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sessionId` TEXT NOT NULL,
                `timestampMs` INTEGER NOT NULL,
                `state` TEXT NOT NULL,
                `transport` TEXT NOT NULL,
                `errorCode` TEXT NOT NULL,
                `message` TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `charger_benchmarks` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `testName` TEXT NOT NULL,
                `peakWatts` REAL NOT NULL,
                `avgWatts` REAL NOT NULL,
                `peakCurrentMa` INTEGER NOT NULL,
                `voltageMv` INTEGER NOT NULL,
                `chargeSource` TEXT NOT NULL,
                `timestampMs` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `automations` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `enabled` INTEGER NOT NULL,
                `templateId` TEXT,
                `schemaVersion` INTEGER NOT NULL,
                `triggersJson` TEXT NOT NULL,
                `conditionsJson` TEXT NOT NULL,
                `actionsJson` TEXT NOT NULL,
                `createdAtMs` INTEGER NOT NULL,
                `updatedAtMs` INTEGER NOT NULL,
                `lastRunAtMs` INTEGER NOT NULL,
                `lastRunStatus` TEXT,
                `lastRunReason` TEXT,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `automation_history` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `automationId` TEXT NOT NULL,
                `automationName` TEXT NOT NULL,
                `timestampMs` INTEGER NOT NULL,
                `result` TEXT NOT NULL,
                `reason` TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    val MIGRATION_1_11 = object : Migration(1, 11) {
        override fun migrate(db: SupportSQLiteDatabase) = ensureV11BaseTablesAndColumns(db)
    }
    val MIGRATION_2_11 = object : Migration(2, 11) {
        override fun migrate(db: SupportSQLiteDatabase) = ensureV11BaseTablesAndColumns(db)
    }
    val MIGRATION_3_11 = object : Migration(3, 11) {
        override fun migrate(db: SupportSQLiteDatabase) = ensureV11BaseTablesAndColumns(db)
    }
    val MIGRATION_4_11 = object : Migration(4, 11) {
        override fun migrate(db: SupportSQLiteDatabase) = ensureV11BaseTablesAndColumns(db)
    }
    val MIGRATION_5_11 = object : Migration(5, 11) {
        override fun migrate(db: SupportSQLiteDatabase) = ensureV11BaseTablesAndColumns(db)
    }
    val MIGRATION_6_11 = object : Migration(6, 11) {
        override fun migrate(db: SupportSQLiteDatabase) = ensureV11BaseTablesAndColumns(db)
    }
    val MIGRATION_7_11 = object : Migration(7, 11) {
        override fun migrate(db: SupportSQLiteDatabase) = ensureV11BaseTablesAndColumns(db)
    }
    val MIGRATION_8_11 = object : Migration(8, 11) {
        override fun migrate(db: SupportSQLiteDatabase) = ensureV11BaseTablesAndColumns(db)
    }
    val MIGRATION_9_11 = object : Migration(9, 11) {
        override fun migrate(db: SupportSQLiteDatabase) = ensureV11BaseTablesAndColumns(db)
    }
    val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) = ensureV11BaseTablesAndColumns(db)
    }

    /**
     * DroidHub v2.0 (schema v12): preserves all v11 user data (notes, DNS rules,
     * saved apps, clipboard history, automations, update states, benchmarks, downloads).
     */
    val MIGRATION_11_12 = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            ensureV11BaseTablesAndColumns(db)
        }
    }

    /**
     * Schema v13: adds assetNameRegex/appVersionRegex/featured/latestFiveDiagnostics,
     * enhanced update_check_logs fields, and microg_preference table without dropping user data.
     */
    val MIGRATION_12_13 = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            ensureV11BaseTablesAndColumns(db)
            if (tableExists(db, "catalog_apps")) {
                addColumnIfMissing(db, "catalog_apps", "assetNameRegex", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "catalog_apps", "appVersionRegex", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "catalog_apps", "featured", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "catalog_apps", "latestFiveDiagnostics", "TEXT NOT NULL DEFAULT ''")
            }
            if (tableExists(db, "update_check_logs")) {
                addColumnIfMissing(db, "update_check_logs", "assetName", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "update_check_logs", "regexUsed", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "update_check_logs", "latestFiveDiagnostics", "TEXT NOT NULL DEFAULT ''")
            }
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `microg_preference` (
                    `id` TEXT NOT NULL,
                    `selectionMode` TEXT NOT NULL,
                    `selectedMicroGId` TEXT NOT NULL,
                    `updatedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
        }
    }

    /**
     * Schema v14: extends widget_configs for v2.0 styles and adds non-destructive tables
     * for Scanner & PDF history, Price Tracker products/history, and Storage Cleaner widget snapshot.
     */
    val MIGRATION_13_14 = object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            if (tableExists(db, "widget_configs")) {
                addColumnIfMissing(db, "widget_configs", "stylePreset", "TEXT NOT NULL DEFAULT 'SOLID'")
                addColumnIfMissing(db, "widget_configs", "transparencyPct", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "widget_configs", "textColorMode", "TEXT NOT NULL DEFAULT 'AUTO'")
                addColumnIfMissing(db, "widget_configs", "cornerRadiusDp", "INTEGER NOT NULL DEFAULT 20")
                addColumnIfMissing(db, "widget_configs", "sizeTier", "TEXT NOT NULL DEFAULT 'MEDIUM'")
            }
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `scan_pdf_history` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `operationType` TEXT NOT NULL,
                    `mimeType` TEXT NOT NULL,
                    `relativePath` TEXT NOT NULL,
                    `savedUri` TEXT NOT NULL,
                    `thumbnailPath` TEXT NOT NULL,
                    `sizeBytes` INTEGER NOT NULL,
                    `pageCount` INTEGER NOT NULL,
                    `createdAtMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `tracked_products` (
                    `id` TEXT NOT NULL,
                    `url` TEXT NOT NULL,
                    `resolvedUrl` TEXT NOT NULL,
                    `platform` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `imageUrl` TEXT,
                    `currencySymbol` TEXT NOT NULL,
                    `currentPrice` REAL,
                    `previousPrice` REAL,
                    `lowestPrice` REAL,
                    `highestPrice` REAL,
                    `targetPrice` REAL,
                    `alertMode` TEXT NOT NULL,
                    `lastNotifiedPrice` REAL,
                    `lastCheckedMs` INTEGER NOT NULL,
                    `consecutiveFailures` INTEGER NOT NULL,
                    `nextRetryAfterMs` INTEGER NOT NULL,
                    `statusMessage` TEXT NOT NULL,
                    `inStock` INTEGER NOT NULL,
                    `createdAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `price_points` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `productId` TEXT NOT NULL,
                    `price` REAL NOT NULL,
                    `timestampMs` INTEGER NOT NULL,
                    FOREIGN KEY(`productId`) REFERENCES `tracked_products`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_price_points_productId_timestampMs` ON `price_points` (`productId`, `timestampMs`)"
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `storage_scan_snapshot` (
                    `id` TEXT NOT NULL,
                    `totalBytes` INTEGER NOT NULL,
                    `usedBytes` INTEGER NOT NULL,
                    `freeBytes` INTEGER NOT NULL,
                    `reclaimableBytes` INTEGER NOT NULL,
                    `imagesBytes` INTEGER NOT NULL,
                    `videosBytes` INTEGER NOT NULL,
                    `audioBytes` INTEGER NOT NULL,
                    `documentsBytes` INTEGER NOT NULL,
                    `downloadsBytes` INTEGER NOT NULL,
                    `apksBytes` INTEGER NOT NULL,
                    `appsBytes` INTEGER NOT NULL,
                    `updatedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
        }
    }

    val MIGRATION_14_15 = object : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            if (tableExists(db, "tracked_products")) {
                addColumnIfMissing(db, "tracked_products", "isWatchlisted", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "tracked_products", "isPaused", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "tracked_products", "alertEnabled", "INTEGER NOT NULL DEFAULT 1")
                addColumnIfMissing(db, "tracked_products", "significantDropPct", "INTEGER NOT NULL DEFAULT 10")
                addColumnIfMissing(db, "tracked_products", "detailsText", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "tracked_products", "notes", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "tracked_products", "lastAlertAtMs", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "tracked_products", "lastAlertReason", "TEXT NOT NULL DEFAULT ''")
            }
            if (tableExists(db, "price_points")) {
                addColumnIfMissing(db, "price_points", "source", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "price_points", "note", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "price_points", "isAlertTriggered", "INTEGER NOT NULL DEFAULT 0")
            }
        }
    }

    val MIGRATION_15_16 = object : Migration(15, 16) {
        override fun migrate(db: SupportSQLiteDatabase) {
            if (tableExists(db, "tracked_products")) {
                addColumnIfMissing(db, "tracked_products", "originalPrice", "REAL")
                addColumnIfMissing(db, "tracked_products", "offersJson", "TEXT NOT NULL DEFAULT ''")
            }
        }
    }

    val MIGRATION_16_17 = object : Migration(16, 17) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `wallpapers` (
                    `id` TEXT NOT NULL,
                    `sourceProvider` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `author` TEXT NOT NULL,
                    `authorUrl` TEXT NOT NULL,
                    `sourcePageUrl` TEXT NOT NULL,
                    `downloadCallbackUrl` TEXT NOT NULL,
                    `licenseName` TEXT NOT NULL,
                    `licenseUrl` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `tagsCsv` TEXT NOT NULL,
                    `dominantColorHex` TEXT NOT NULL,
                    `thumbUrl` TEXT NOT NULL,
                    `previewUrl` TEXT NOT NULL,
                    `fullUrl` TEXT NOT NULL,
                    `width` INTEGER NOT NULL,
                    `height` INTEGER NOT NULL,
                    `fileSizeBytes` INTEGER NOT NULL,
                    `mimeType` TEXT NOT NULL,
                    `qualityTier` TEXT NOT NULL,
                    `feedTag` TEXT NOT NULL,
                    `popularityScore` INTEGER NOT NULL,
                    `isDailyNew` INTEGER NOT NULL,
                    `isTrending` INTEGER NOT NULL,
                    `isLatest` INTEGER NOT NULL,
                    `isFavorite` INTEGER NOT NULL,
                    `collectionId` TEXT NOT NULL,
                    `lastViewedAtMs` INTEGER NOT NULL,
                    `viewCount` INTEGER NOT NULL,
                    `localFileUri` TEXT,
                    `localFileName` TEXT,
                    `downloadedAtMs` INTEGER NOT NULL,
                    `appliedTarget` TEXT NOT NULL,
                    `appliedAtMs` INTEGER NOT NULL,
                    `validatedAtMs` INTEGER NOT NULL,
                    `cachedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `wallpaper_collections` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `createdAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `wallpaper_history` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `wallpaperId` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `thumbUrl` TEXT NOT NULL,
                    `category` TEXT NOT NULL,
                    `sourceProvider` TEXT NOT NULL,
                    `eventType` TEXT NOT NULL,
                    `timestampMs` INTEGER NOT NULL,
                    `detail` TEXT NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_wallpaper_history_wallpaperId_timestampMs` ON `wallpaper_history` (`wallpaperId`, `timestampMs`)"
            )
        }
    }

    val MIGRATION_17_18 = object : Migration(17, 18) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `edge_pinned_apps` (
                    `packageName` TEXT NOT NULL,
                    `label` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `addedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`packageName`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `edge_favorite_contacts` (
                    `id` TEXT NOT NULL,
                    `displayName` TEXT NOT NULL,
                    `phoneNumber` TEXT NOT NULL,
                    `whatsappNumber` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `addedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `edge_clip_items` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `content` TEXT NOT NULL,
                    `pinned` INTEGER NOT NULL,
                    `timestampMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_edge_clip_items_pinned_timestampMs` ON `edge_clip_items` (`pinned`, `timestampMs`)"
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `edge_notes` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `title` TEXT NOT NULL,
                    `body` TEXT NOT NULL,
                    `pinned` INTEGER NOT NULL,
                    `updatedAtMs` INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }
    }

    val MIGRATION_18_19 = object : Migration(18, 19) {
        override fun migrate(db: SupportSQLiteDatabase) {
            if (tableExists(db, "fdroid_index_apps")) {
                addColumnIfMissing(db, "fdroid_index_apps", "sourceRepo", "TEXT NOT NULL DEFAULT 'FDROID'")
                addColumnIfMissing(db, "fdroid_index_apps", "categories", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "fdroid_index_apps", "license", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "fdroid_index_apps", "sourceUrl", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "fdroid_index_apps", "screenshotsJson", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "fdroid_index_apps", "description", "TEXT NOT NULL DEFAULT ''")
            }
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `store_download_tasks` (
                    `appId` TEXT NOT NULL,
                    `appName` TEXT NOT NULL,
                    `packageName` TEXT NOT NULL,
                    `versionName` TEXT NOT NULL,
                    `versionCode` INTEGER NOT NULL,
                    `apkUrl` TEXT NOT NULL,
                    `apkFileName` TEXT NOT NULL,
                    `expectedSha256` TEXT,
                    `partFilePath` TEXT NOT NULL,
                    `finalFilePath` TEXT NOT NULL,
                    `downloadedBytes` INTEGER NOT NULL,
                    `totalBytes` INTEGER NOT NULL,
                    `status` TEXT NOT NULL,
                    `errorMessage` TEXT,
                    `updatedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`appId`)
                )
                """.trimIndent()
            )
        }
    }

    val MIGRATION_19_20 = object : Migration(19, 20) {
        override fun migrate(db: SupportSQLiteDatabase) {
            if (tableExists(db, "catalog_apps")) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_catalog_apps_group_hiddenFromMainList` ON `catalog_apps` (`group`, `hiddenFromMainList`)"
                )
            }
            if (tableExists(db, "fdroid_index_apps")) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_fdroid_index_apps_name_sourceRepo` ON `fdroid_index_apps` (`name`, `sourceRepo`)"
                )
            }
            if (tableExists(db, "download_items")) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_download_items_status_createdAtMs` ON `download_items` (`status`, `createdAtMs`)"
                )
            }
            if (tableExists(db, "tracked_products")) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_tracked_products_isPaused_createdAtMs` ON `tracked_products` (`isPaused`, `createdAtMs`)"
                )
            }
            if (tableExists(db, "wallpapers")) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_wallpapers_category_isFavorite_popularityScore` ON `wallpapers` (`category`, `isFavorite`, `popularityScore`)"
                )
            }
        }
    }

    val MIGRATION_20_21 = object : Migration(20, 21) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `ott_watchlist` (
                    `id` TEXT NOT NULL,
                    `mediaType` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `posterUrl` TEXT NOT NULL,
                    `backdropUrl` TEXT NOT NULL,
                    `year` TEXT NOT NULL,
                    `rating` TEXT NOT NULL,
                    `genresCsv` TEXT NOT NULL,
                    `provider` TEXT NOT NULL,
                    `directStreamUrl` TEXT NOT NULL,
                    `addedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `ott_watch_history` (
                    `key` TEXT NOT NULL,
                    `mediaId` TEXT NOT NULL,
                    `mediaType` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `episodeTitle` TEXT NOT NULL,
                    `season` INTEGER NOT NULL,
                    `episode` INTEGER NOT NULL,
                    `posterUrl` TEXT NOT NULL,
                    `backdropUrl` TEXT NOT NULL,
                    `streamUrl` TEXT NOT NULL,
                    `streamHeadersJson` TEXT NOT NULL,
                    `provider` TEXT NOT NULL,
                    `positionMs` INTEGER NOT NULL,
                    `durationMs` INTEGER NOT NULL,
                    `lastWatchedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`key`)
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_ott_watch_history_lastWatchedAtMs` ON `ott_watch_history` (`lastWatchedAtMs`)"
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `ott_addons` (
                    `id` TEXT NOT NULL,
                    `manifestUrl` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `version` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `resourcesCsv` TEXT NOT NULL,
                    `typesCsv` TEXT NOT NULL,
                    `enabled` INTEGER NOT NULL,
                    `addedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `ott_playlists` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `url` TEXT NOT NULL,
                    `cachedM3uContent` TEXT NOT NULL,
                    `channelCount` INTEGER NOT NULL,
                    `enabled` INTEGER NOT NULL,
                    `lastSyncedAtMs` INTEGER NOT NULL,
                    `addedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
        }
    }

    val MIGRATION_21_22 = object : Migration(21, 22) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("DROP TABLE IF EXISTS `ott_watchlist`")
            db.execSQL("DROP TABLE IF EXISTS `ott_watch_history`")
            db.execSQL("DROP TABLE IF EXISTS `ott_addons`")
            db.execSQL("DROP TABLE IF EXISTS `ott_playlists`")
        }
    }

    val ALL: Array<Migration> = arrayOf(
        MIGRATION_1_11,
        MIGRATION_2_11,
        MIGRATION_3_11,
        MIGRATION_4_11,
        MIGRATION_5_11,
        MIGRATION_6_11,
        MIGRATION_7_11,
        MIGRATION_8_11,
        MIGRATION_9_11,
        MIGRATION_10_11,
        MIGRATION_11_12,
        MIGRATION_12_13,
        MIGRATION_13_14,
        MIGRATION_14_15,
        MIGRATION_15_16,
        MIGRATION_16_17,
        MIGRATION_17_18,
        MIGRATION_18_19,
        MIGRATION_19_20,
        MIGRATION_20_21,
        MIGRATION_21_22
    )
}
