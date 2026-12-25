package com.example.feature.selfupdate

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.local.AutomationDao
import com.example.data.local.AutomationEntity
import com.example.data.local.CatalogDao
import com.example.data.local.ClipboardDao
import com.example.data.local.ClipboardEntryEntity
import com.example.data.local.DnsRuleDao
import com.example.data.local.DnsRuleEntity
import com.example.data.local.DownloadItemDao
import com.example.data.local.DownloadItemEntity
import com.example.data.local.EdgePanelDao
import com.example.data.local.FavoriteContact
import com.example.data.local.Note
import com.example.data.local.PinnedApp
import com.example.data.local.PreferencesRepository
import com.example.data.local.PriceTrackerDao
import com.example.data.local.QrHistoryDao
import com.example.data.local.QrHistoryEntity
import com.example.data.local.QuickNoteDao
import com.example.data.local.QuickNoteEntity
import com.example.data.local.SavedUserAppDao
import com.example.data.local.SavedUserAppEntity
import com.example.data.local.ScanPdfHistoryDao
import com.example.data.local.ScanPdfHistoryEntity
import com.example.data.local.TrackedProductEntity
import com.example.data.local.WallpaperDao
import com.example.feature.tools.edgepanel.EdgePanelPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class MigrationRestoreSummary(
    val restoredSettings: Boolean,
    val quickNotesCount: Int,
    val edgeNotesCount: Int,
    val dnsRulesCount: Int,
    val clipboardCount: Int,
    val savedAppsCount: Int,
    val pinnedAppsCount: Int,
    val favoriteContactsCount: Int,
    val automationsCount: Int,
    val favoritesRestoredCount: Int = 0,
    val historyRestoredCount: Int = 0
) {
    fun formatMessage(): String = buildString {
        append("Restored settings")
        val extras = buildList {
            if (quickNotesCount + edgeNotesCount > 0) add("${quickNotesCount + edgeNotesCount} notes")
            if (dnsRulesCount > 0) add("$dnsRulesCount DNS rules")
            if (clipboardCount > 0) add("$clipboardCount clips")
            if (savedAppsCount > 0) add("$savedAppsCount saved apps")
            if (favoritesRestoredCount > 0) add("$favoritesRestoredCount favorites")
            if (historyRestoredCount > 0) add("$historyRestoredCount history items")
            if (pinnedAppsCount > 0) add("$pinnedAppsCount Edge apps")
            if (favoriteContactsCount > 0) add("$favoriteContactsCount contacts")
            if (automationsCount > 0) add("$automationsCount automations")
        }
        if (extras.isNotEmpty()) append(", ${extras.joinToString(", ")}")
    }
}

/**
 * Exports and restores complete portable JSON backups for signing-key migration:
 * settings, history/clipboard, favorites, DNS/automation rules, saved apps, notes, and Edge Panel layout.
 */
@Singleton
class MigrationBackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val edgePanelPreferences: EdgePanelPreferences,
    private val selfUpdatePreferences: SelfUpdatePreferences,
    private val quickNoteDao: QuickNoteDao,
    private val dnsRuleDao: DnsRuleDao,
    private val clipboardDao: ClipboardDao,
    private val savedUserAppDao: SavedUserAppDao,
    private val automationDao: AutomationDao,
    private val edgePanelDao: EdgePanelDao,
    private val catalogDao: CatalogDao,
    private val wallpaperDao: WallpaperDao,
    private val downloadItemDao: DownloadItemDao,
    private val qrHistoryDao: QrHistoryDao,
    private val scanPdfHistoryDao: ScanPdfHistoryDao,
    private val priceTrackerDao: PriceTrackerDao
) {
    fun buildBackupJson(): String = kotlinx.coroutines.runBlocking { buildBackupJsonSuspend() }

    suspend fun buildBackupJsonSuspend(): String = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("backupType", "A2Z_DROIDHUB_MIGRATION")
            put("schemaVersion", 2)
            put("exportedAtMs", System.currentTimeMillis())
            put("settings", JSONObject(preferencesRepository.exportSettingsJson()))
            put("edgePanel", edgePanelPreferences.exportToJsonObject(edgePanelPreferences.getSnapshot()))

            put("quickNotes", JSONArray().apply {
                quickNoteDao.observeAll().first().forEach { n ->
                    put(JSONObject().apply {
                        put("title", n.title)
                        put("body", n.body)
                        put("updatedAtMs", n.updatedAtMs)
                        put("pinned", n.pinned)
                        put("checklistJson", n.checklistJson)
                        put("reminderAtMs", n.reminderAtMs)
                    })
                }
            })

            put("edgeNotes", JSONArray().apply {
                edgePanelDao.getNotes().forEach { n ->
                    put(JSONObject().apply {
                        put("title", n.title)
                        put("body", n.body)
                        put("pinned", n.pinned)
                        put("updatedAtMs", n.updatedAtMs)
                    })
                }
            })

            put("dnsRules", JSONArray().apply {
                dnsRuleDao.observeAll().first().forEach { r ->
                    put(JSONObject().apply {
                        put("domain", r.domain)
                        put("ruleType", r.ruleType)
                    })
                }
            })

            put("clipboard", JSONArray().apply {
                clipboardDao.observeAll().first().forEach { c ->
                    put(JSONObject().apply {
                        put("content", c.content)
                        put("timestampMs", c.timestampMs)
                        put("pinned", c.pinned)
                    })
                }
            })

            put("savedApps", JSONArray().apply {
                savedUserAppDao.getAll().forEach { a ->
                    put(JSONObject().apply {
                        put("id", a.id)
                        put("source", a.source)
                        put("name", a.name)
                        put("packageName", a.packageName)
                        put("description", a.description)
                        put("repoOrPkg", a.repoOrPkg)
                        put("iconUrl", a.iconUrl ?: "")
                    })
                }
            })

            put("catalogFavorites", JSONArray().apply {
                catalogDao.getAll().filter { it.isFavorite }.forEach { put(it.id) }
            })

            put("wallpaperFavorites", JSONArray().apply {
                wallpaperDao.getAllWallpapers().filter { it.isFavorite }.forEach { put(it.id) }
            })

            put("downloadHistory", JSONArray().apply {
                downloadItemDao.observeAll().first().take(150).forEach { d ->
                    put(JSONObject().apply {
                        put("id", d.id)
                        put("sourceUrl", d.sourceUrl)
                        put("resolvedMediaUrl", d.resolvedMediaUrl)
                        put("platform", d.platform)
                        put("title", d.title)
                        put("thumbnailUrl", d.thumbnailUrl ?: "")
                        put("mediaType", d.mediaType)
                        put("qualityLabel", d.qualityLabel)
                        put("fileName", d.fileName)
                        put("relativeFolder", d.relativeFolder)
                        put("savedPath", d.savedPath ?: "")
                        put("savedUri", d.savedUri ?: "")
                        put("totalBytes", d.totalBytes)
                        put("downloadedBytes", d.downloadedBytes)
                        put("status", d.status)
                        put("createdAtMs", d.createdAtMs)
                    })
                }
            })

            put("qrHistory", JSONArray().apply {
                qrHistoryDao.observeAll().first().forEach { q ->
                    put(JSONObject().apply {
                        put("content", q.content)
                        put("kind", q.kind)
                        put("timestampMs", q.timestampMs)
                    })
                }
            })

            put("scanPdfHistory", JSONArray().apply {
                scanPdfHistoryDao.getAll().take(100).forEach { s ->
                    put(JSONObject().apply {
                        put("name", s.name)
                        put("operationType", s.operationType)
                        put("mimeType", s.mimeType)
                        put("relativePath", s.relativePath)
                        put("savedUri", s.savedUri)
                        put("sizeBytes", s.sizeBytes)
                        put("pageCount", s.pageCount)
                        put("createdAtMs", s.createdAtMs)
                    })
                }
            })

            put("trackedProducts", JSONArray().apply {
                priceTrackerDao.getProducts().forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("url", p.url)
                        put("resolvedUrl", p.resolvedUrl)
                        put("platform", p.platform)
                        put("title", p.title)
                        put("currencySymbol", p.currencySymbol)
                        p.currentPrice?.let { put("currentPrice", it) }
                        p.targetPrice?.let { put("targetPrice", it) }
                        put("alertMode", p.alertMode)
                        put("isWatchlisted", p.isWatchlisted)
                        put("createdAtMs", p.createdAtMs)
                    })
                }
            })

            put("edgePinnedApps", JSONArray().apply {
                edgePanelDao.getPinnedApps().forEach { a ->
                    put(JSONObject().apply {
                        put("packageName", a.packageName)
                        put("label", a.label)
                        put("sortOrder", a.sortOrder)
                    })
                }
            })

            put("edgeFavoriteContacts", JSONArray().apply {
                edgePanelDao.getFavoriteContacts().forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("displayName", c.displayName)
                        put("phoneNumber", c.phoneNumber)
                        put("whatsappNumber", c.whatsappNumber)
                        put("sortOrder", c.sortOrder)
                    })
                }
            })

            put("automations", JSONArray().apply {
                automationDao.observeAll().first().forEach { a ->
                    put(JSONObject().apply {
                        put("id", a.id)
                        put("name", a.name)
                        put("enabled", a.enabled)
                        put("triggersJson", a.triggersJson)
                        put("conditionsJson", a.conditionsJson)
                        put("actionsJson", a.actionsJson)
                        put("createdAtMs", a.createdAtMs)
                    })
                }
            })
        }
        payload.toString(2)
    }

    suspend fun exportToUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val json = buildBackupJsonSuspend()
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            } ?: error("Could not open selected backup file for writing.")

            selfUpdatePreferences.markMigrationExported()
            "Full backup saved (settings, rules, favorites, notes & history)."
        }
    }

    suspend fun importFromUri(uri: Uri): Result<MigrationRestoreSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?.takeIf { it.isNotBlank() }
                ?: error("Selected backup file is empty or unreadable.")
            importFromJsonString(raw)
        }
    }

    suspend fun importFromJsonString(raw: String): MigrationRestoreSummary = withContext(Dispatchers.IO) {
        val root = JSONObject(raw)
        // Also supports importing plain settings JSON exported from Settings -> Storage & Data
        val settingsObj = root.optJSONObject("settings") ?: root
        preferencesRepository.importSettingsJson(settingsObj.toString()).getOrThrow()

        root.optJSONObject("edgePanel")?.let {
            edgePanelPreferences.importFromJsonObject(it)
        }

        var quickNotes = 0
        root.optJSONArray("quickNotes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                quickNoteDao.upsert(
                    QuickNoteEntity(
                        title = o.optString("title"),
                        body = o.optString("body"),
                        updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis()),
                        pinned = o.optBoolean("pinned", false),
                        checklistJson = o.optString("checklistJson"),
                        reminderAtMs = o.optLong("reminderAtMs", 0L)
                    )
                )
                quickNotes++
            }
        }

        var edgeNotes = 0
        root.optJSONArray("edgeNotes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                edgePanelDao.upsertNote(
                    Note(
                        title = o.optString("title"),
                        body = o.optString("body"),
                        pinned = o.optBoolean("pinned", false),
                        updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
                    )
                )
                edgeNotes++
            }
        }

        var dnsRules = 0
        root.optJSONArray("dnsRules")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val domain = o.optString("domain").trim()
                if (domain.isNotEmpty()) {
                    dnsRuleDao.upsert(DnsRuleEntity(domain, o.optString("ruleType", "BLOCK")))
                    dnsRules++
                }
            }
        }

        var clips = 0
        root.optJSONArray("clipboard")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val content = o.optString("content")
                if (content.isNotEmpty()) {
                    clipboardDao.insert(
                        ClipboardEntryEntity(
                            content = content,
                            timestampMs = o.optLong("timestampMs", System.currentTimeMillis()),
                            pinned = o.optBoolean("pinned", false)
                        )
                    )
                    clips++
                }
            }
        }

        var savedApps = 0
        root.optJSONArray("savedApps")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isNotBlank()) {
                    savedUserAppDao.upsert(
                        SavedUserAppEntity(
                            id = id,
                            source = o.optString("source", "GITHUB"),
                            name = o.optString("name"),
                            packageName = o.optString("packageName"),
                            description = o.optString("description"),
                            repoOrPkg = o.optString("repoOrPkg"),
                            iconUrl = o.optString("iconUrl").takeIf { it.isNotBlank() }
                        )
                    )
                    savedApps++
                }
            }
        }

        var favoritesRestored = 0
        root.optJSONArray("catalogFavorites")?.let { arr ->
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                if (id.isNotBlank()) {
                    catalogDao.setFavorite(id, true)
                    favoritesRestored++
                }
            }
        }
        root.optJSONArray("wallpaperFavorites")?.let { arr ->
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                if (id.isNotBlank()) {
                    wallpaperDao.setFavorite(id, true)
                    favoritesRestored++
                }
            }
        }

        var historyRestored = 0
        root.optJSONArray("downloadHistory")?.let { arr ->
            val items = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isNotBlank()) {
                        add(
                            DownloadItemEntity(
                                id = id,
                                sourceUrl = o.optString("sourceUrl"),
                                resolvedMediaUrl = o.optString("resolvedMediaUrl"),
                                platform = o.optString("platform", "WEBSITE"),
                                title = o.optString("title"),
                                thumbnailUrl = o.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                                mediaType = o.optString("mediaType", "VIDEO"),
                                qualityLabel = o.optString("qualityLabel"),
                                fileName = o.optString("fileName"),
                                relativeFolder = o.optString("relativeFolder"),
                                savedPath = o.optString("savedPath").takeIf { it.isNotBlank() },
                                savedUri = o.optString("savedUri").takeIf { it.isNotBlank() },
                                totalBytes = o.optLong("totalBytes", 0L),
                                downloadedBytes = o.optLong("downloadedBytes", 0L),
                                status = o.optString("status", "COMPLETED"),
                                createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }
            if (items.isNotEmpty()) {
                downloadItemDao.upsertAll(items)
                historyRestored += items.size
            }
        }

        root.optJSONArray("qrHistory")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val content = o.optString("content")
                if (content.isNotBlank()) {
                    qrHistoryDao.insert(
                        QrHistoryEntity(
                            content = content,
                            kind = o.optString("kind", "SCANNED"),
                            timestampMs = o.optLong("timestampMs", System.currentTimeMillis())
                        )
                    )
                    historyRestored++
                }
            }
        }

        root.optJSONArray("scanPdfHistory")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name")
                if (name.isNotBlank()) {
                    scanPdfHistoryDao.insert(
                        ScanPdfHistoryEntity(
                            name = name,
                            operationType = o.optString("operationType", "SCAN"),
                            mimeType = o.optString("mimeType", "application/pdf"),
                            relativePath = o.optString("relativePath"),
                            savedUri = o.optString("savedUri"),
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            pageCount = o.optInt("pageCount", 1),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        )
                    )
                    historyRestored++
                }
            }
        }

        root.optJSONArray("trackedProducts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val url = o.optString("url")
                if (id.isNotBlank() && url.isNotBlank()) {
                    priceTrackerDao.upsertProduct(
                        TrackedProductEntity(
                            id = id,
                            url = url,
                            resolvedUrl = o.optString("resolvedUrl", url),
                            platform = o.optString("platform", "OTHER"),
                            title = o.optString("title"),
                            currencySymbol = o.optString("currencySymbol", "₹"),
                            currentPrice = if (o.has("currentPrice")) o.optDouble("currentPrice") else null,
                            targetPrice = if (o.has("targetPrice")) o.optDouble("targetPrice") else null,
                            alertMode = o.optString("alertMode", "ANY_DROP"),
                            isWatchlisted = o.optBoolean("isWatchlisted", false),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        )
                    )
                    historyRestored++
                }
            }
        }

        var pinnedApps = 0
        root.optJSONArray("edgePinnedApps")?.let { arr ->
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val pkg = o.optString("packageName")
                    if (pkg.isNotBlank()) {
                        add(
                            PinnedApp(
                                packageName = pkg,
                                label = o.optString("label", pkg),
                                sortOrder = o.optInt("sortOrder", i)
                            )
                        )
                    }
                }
            }
            if (list.isNotEmpty()) {
                edgePanelDao.clearPinnedApps()
                edgePanelDao.upsertPinnedApps(list.take(20))
                pinnedApps = list.size.coerceAtMost(20)
            }
        }

        var contacts = 0
        root.optJSONArray("edgeFavoriteContacts")?.let { arr ->
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isNotBlank()) {
                        add(
                            FavoriteContact(
                                id = id,
                                displayName = o.optString("displayName"),
                                phoneNumber = o.optString("phoneNumber"),
                                whatsappNumber = o.optString("whatsappNumber"),
                                sortOrder = o.optInt("sortOrder", i)
                            )
                        )
                    }
                }
            }
            if (list.isNotEmpty()) {
                edgePanelDao.clearFavoriteContacts()
                edgePanelDao.upsertFavoriteContacts(list.take(8))
                contacts = list.size.coerceAtMost(8)
            }
        }

        var automations = 0
        root.optJSONArray("automations")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isNotBlank()) {
                    automationDao.upsert(
                        AutomationEntity(
                            id = id,
                            name = o.optString("name"),
                            enabled = o.optBoolean("enabled", true),
                            triggersJson = o.optString("triggersJson").ifBlank { o.optString("triggerJson") },
                            conditionsJson = o.optString("conditionsJson"),
                            actionsJson = o.optString("actionsJson"),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        )
                    )
                    automations++
                }
            }
        }

        selfUpdatePreferences.setFirstRunRestoreDismissed(true)

        MigrationRestoreSummary(
            restoredSettings = true,
            quickNotesCount = quickNotes,
            edgeNotesCount = edgeNotes,
            dnsRulesCount = dnsRules,
            clipboardCount = clips,
            savedAppsCount = savedApps,
            pinnedAppsCount = pinnedApps,
            favoriteContactsCount = contacts,
            automationsCount = automations,
            favoritesRestoredCount = favoritesRestored,
            historyRestoredCount = historyRestored
        )
    }

    fun openSystemUninstallScreen(): Boolean {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${context.packageName}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }
}
