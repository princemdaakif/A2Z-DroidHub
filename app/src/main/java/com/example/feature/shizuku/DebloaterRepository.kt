package com.example.feature.shizuku

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

enum class DebloatGroup(val label: String) {
    GOOGLE("Google"),
    PHONE_MAKER("Phone maker"),
    CARRIER("Carrier"),
    GAMES_SOCIAL("Games & social"),
    OTHER("Other")
}

enum class DebloatRecommendation(val label: String, val riskNote: String) {
    RECOMMENDED("Recommended", "Safe to remove without affecting core features."),
    ADVANCED("Advanced", "May remove optional features you do not use."),
    EXPERT("Expert", "Can break companion hardware or important features."),
    UNSAFE("Unsafe", "High risk of system instability or boot issues.")
}

enum class DebloatPreset(val id: String, val label: String, val summary: String) {
    LIGHT_CLEAN("light", "Light clean", "Selects safe telemetry, promo & ad bloat marked Recommended"),
    DEEP_CLEAN("deep", "Deep clean", "Selects all Recommended bloatware for this device brand"),
    OEM_CLEAN("oem", "Phone maker bloat", "Selects Recommended preinstalled manufacturer apps only")
}

data class UadPackageMeta(
    val packageName: String,
    val listCategory: String,
    val description: String,
    val removal: DebloatRecommendation
)

data class DebloatAppEntry(
    val packageName: String,
    val label: String,
    val sizeBytes: Long,
    val isSystem: Boolean,
    val isEnabled: Boolean,
    val isInstalledForUser: Boolean,
    val group: DebloatGroup,
    val recommendation: DebloatRecommendation,
    val description: String,
    val fromCommunityList: Boolean,
    val protectionReason: String?
)

data class RemovedAppRecord(
    val packageName: String,
    val label: String,
    val removedAtMs: Long,
    val groupName: String,
    val recommendationName: String
)

data class DebloatBatchItemResult(
    val packageName: String,
    val label: String,
    val success: Boolean,
    val verified: Boolean,
    val message: String
)

object DebloaterCatalogHelper {
    private val socialAndGamesKeywords = listOf(
        "facebook", "meta.", "instagram", "tiktok", "musically", "ugc.trill",
        "spotify", "netflix", "linkedin", "snapchat", "candycrush", "king.",
        "ironsource", "appcloud", "aura.oobe", "dti.", "folderlauncher",
        "game", "gametools", "gamespace", "glgm", "amazon.mshop", "playgames"
    )
    private val carrierKeywords = listOf(
        "verizon", "vzw", "att.", "tmobile", "sprint", "orange.", "vodafone",
        "jio", "airtel", "carrier", "stk", "simtoolkit", "partnerbrowsercustomizations"
    )
    private val oemPrefixes = listOf(
        "com.samsung.", "com.sec.", "com.miui.", "com.xiaomi.", "com.mi.",
        "com.coloros.", "com.oplus.", "com.oppo.", "com.heytap.", "com.nearme.",
        "com.vivo.", "com.bbk.", "com.motorola.", "com.huawei.", "com.hihonor.",
        "com.asus.", "com.sonyericsson.", "com.sonymobile.", "com.lge.",
        "com.nothing.", "com.realme.", "com.glance."
    )
    private val lightCleanKeywords = listOf(
        "analytics", "telemetry", "msa", "daemon", "feedback", "partnersetup",
        "adservices", "appcloud", "aura", "dti.", "rubin", "knox.analytics",
        "glance", "tips", "demo", "facebook.system", "facebook.appmanager",
        "facebook.services", "netflix.partner", "hotwordenrollment", "location.history",
        "onetimeinitializer", "restore", "searchselector", "yellowpage", "bugreport",
        "statistics.rom", "traceur"
    )

    fun parseUadJson(rawJson: String): Map<String, UadPackageMeta> {
        if (rawJson.isBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(rawJson)
            val result = linkedMapOf<String, UadPackageMeta>()
            root.keys().forEach { pkg ->
                val obj = root.optJSONObject(pkg) ?: return@forEach
                val removalStr = obj.optString("removal", "Advanced")
                val rec = when (removalStr.trim().lowercase()) {
                    "recommended" -> DebloatRecommendation.RECOMMENDED
                    "expert" -> DebloatRecommendation.EXPERT
                    "unsafe" -> DebloatRecommendation.UNSAFE
                    else -> DebloatRecommendation.ADVANCED
                }
                result[pkg] = UadPackageMeta(
                    packageName = pkg,
                    listCategory = obj.optString("list", "Aosp"),
                    description = obj.optString("description", "").trim(),
                    removal = rec
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun classifyGroup(packageName: String, uadListCategory: String?): DebloatGroup {
        val lower = packageName.lowercase()
        val uadLower = uadListCategory.orEmpty().lowercase()
        return when {
            socialAndGamesKeywords.any { lower.contains(it) } -> DebloatGroup.GAMES_SOCIAL
            uadLower == "carrier" || carrierKeywords.any { lower.contains(it) } -> DebloatGroup.CARRIER
            uadLower == "google" || lower.startsWith("com.google.") -> DebloatGroup.GOOGLE
            uadLower == "oem" || oemPrefixes.any { lower.startsWith(it) } -> DebloatGroup.PHONE_MAKER
            else -> DebloatGroup.OTHER
        }
    }

    fun selectPresetPackages(
        apps: List<DebloatAppEntry>,
        preset: DebloatPreset
    ): Set<String> {
        // Brand presets MUST only select Recommended, non-protected apps that are currently active for user 0
        val safePool = apps.filter {
            it.isSystem &&
                it.isInstalledForUser &&
                it.protectionReason == null &&
                it.recommendation == DebloatRecommendation.RECOMMENDED
        }
        return when (preset) {
            DebloatPreset.LIGHT_CLEAN -> safePool.filter { entry ->
                val lower = entry.packageName.lowercase()
                lightCleanKeywords.any { lower.contains(it) } || entry.group == DebloatGroup.CARRIER
            }.map { it.packageName }.toSet()

            DebloatPreset.OEM_CLEAN -> safePool.filter { entry ->
                entry.group == DebloatGroup.PHONE_MAKER || entry.group == DebloatGroup.CARRIER
            }.map { it.packageName }.toSet()

            DebloatPreset.DEEP_CLEAN -> safePool.map { it.packageName }.toSet()
        }
    }

    fun exportRemovedListJson(records: List<RemovedAppRecord>): String {
        val root = JSONObject().apply {
            put("schema", "droidhub_debloater_v2")
            put("exportedAtMs", System.currentTimeMillis())
            put("packages", JSONArray().apply {
                records.forEach { rec ->
                    put(JSONObject().apply {
                        put("packageName", rec.packageName)
                        put("label", rec.label)
                        put("removedAtMs", rec.removedAtMs)
                        put("group", rec.groupName)
                        put("recommendation", rec.recommendationName)
                    })
                }
            })
        }
        return root.toString(2)
    }

    fun importRemovedListJson(rawJson: String): Result<List<RemovedAppRecord>> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotBlank()) { "Empty JSON file" }
        val records = mutableListOf<RemovedAppRecord>()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                val pkg = arr.optString(i).trim()
                if (pkg.isNotBlank()) {
                    records += RemovedAppRecord(pkg, pkg, System.currentTimeMillis(), DebloatGroup.OTHER.name, DebloatRecommendation.RECOMMENDED.name)
                }
            }
        } else {
            val obj = JSONObject(trimmed)
            val arr = obj.optJSONArray("packages") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                if (item is String && item.isNotBlank()) {
                    records += RemovedAppRecord(item, item, System.currentTimeMillis(), DebloatGroup.OTHER.name, DebloatRecommendation.RECOMMENDED.name)
                } else if (item is JSONObject) {
                    val pkg = item.optString("packageName").trim()
                    if (pkg.isNotBlank()) {
                        records += RemovedAppRecord(
                            packageName = pkg,
                            label = item.optString("label", pkg),
                            removedAtMs = item.optLong("removedAtMs", System.currentTimeMillis()),
                            groupName = item.optString("group", DebloatGroup.OTHER.name),
                            recommendationName = item.optString("recommendation", DebloatRecommendation.RECOMMENDED.name)
                        )
                    }
                }
            }
        }
        records.distinctBy { it.packageName }
    }

    fun formatApkSize(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb)
        else "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    }
}

object DebloaterEngine {
    const val TOOL_NAME = "Debloater"
    private const val SNAPSHOT_KEY = "debloater_apps"
    private const val PREFS = "droidhub_debloater_prefs"
    private const val KEY_REMOVED_JSON = "removed_records_json"
    private const val KEY_UAD_UPDATED_AT = "uad_updated_at_ms"
    private const val CACHE_UAD_FILE = "uad_lists_cache.json"
    private const val BACKUP_FILE = "debloater_pre_remove_backup.json"
    const val UAD_RAW_URL =
        "https://raw.githubusercontent.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation/main/resources/assets/uad_lists.json"

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    fun loadUadCatalog(context: Context): Pair<Map<String, UadPackageMeta>, Long> {
        val cacheFile = File(context.filesDir, CACHE_UAD_FILE)
        val cachedUpdatedAt = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_UAD_UPDATED_AT, 0L)
        if (cacheFile.exists() && cacheFile.length() > 500L) {
            val parsed = DebloaterCatalogHelper.parseUadJson(runCatching { cacheFile.readText() }.getOrDefault(""))
            if (parsed.isNotEmpty()) return parsed to cachedUpdatedAt
        }
        val bundledJson = runCatching {
            context.assets.open("uad_lists.json").bufferedReader().use { it.readText() }
        }.getOrDefault("{}")
        return DebloaterCatalogHelper.parseUadJson(bundledJson) to 0L
    }

    suspend fun updateUadCatalogFromGitHub(context: Context): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(UAD_RAW_URL).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext false to "GitHub returned HTTP ${resp.code}."
                val body = resp.body?.string().orEmpty()
                val parsed = DebloaterCatalogHelper.parseUadJson(body)
                if (parsed.size < 50) return@withContext false to "Downloaded catalog looked incomplete."
                File(context.filesDir, CACHE_UAD_FILE).writeText(body)
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putLong(KEY_UAD_UPDATED_AT, System.currentTimeMillis())
                    .apply()
                true to "Updated community UAD catalog (${parsed.size} packages)."
            }
        }.getOrElse {
            false to "Couldn't reach GitHub (${it.localizedMessage ?: "offline"}). Using bundled UAD catalog."
        }
    }

    suspend fun loadSystemApps(context: Context): Pair<List<DebloatAppEntry>, Long> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val protected = ProtectedAppsGuard.getProtectedPackages(context)
        val (uadCatalog, updatedAtMs) = loadUadCatalog(context)

        val flags = (PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS).toLong()
        val packages = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(flags.toInt())
            }
        }.getOrDefault(emptyList())

        val entries = packages.mapNotNull { pkg ->
            val info = pkg.applicationInfo ?: return@mapNotNull null
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (!isSystem) return@mapNotNull null

            val isInstalled = (info.flags and ApplicationInfo.FLAG_INSTALLED) != 0
            val prot = protected[pkg.packageName]
            val uad = uadCatalog[pkg.packageName]
            val group = DebloaterCatalogHelper.classifyGroup(pkg.packageName, uad?.listCategory)
            val recommendation = when {
                prot != null -> DebloatRecommendation.UNSAFE
                uad != null -> uad.removal
                group == DebloatGroup.GAMES_SOCIAL || group == DebloatGroup.CARRIER -> DebloatRecommendation.RECOMMENDED
                else -> DebloatRecommendation.ADVANCED
            }
            val desc = when {
                prot != null -> "Protected core app ($prot). Locked against accidental removal."
                uad != null && uad.description.isNotBlank() -> uad.description
                group == DebloatGroup.GOOGLE -> "Google system package (${pkg.packageName}). Verify dependencies before removing."
                group == DebloatGroup.PHONE_MAKER -> "Phone maker (${Build.MANUFACTURER}) system package."
                group == DebloatGroup.CARRIER -> "Carrier-installed system service or promo app."
                group == DebloatGroup.GAMES_SOCIAL -> "Preloaded game, social or promotional system package."
                else -> "System component. Inspect carefully before removing for user 0."
            }

            DebloatAppEntry(
                packageName = pkg.packageName,
                label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg.packageName),
                sizeBytes = computePackageApkBytes(info),
                isSystem = true,
                isEnabled = info.enabled,
                isInstalledForUser = isInstalled,
                group = group,
                recommendation = recommendation,
                description = desc,
                fromCommunityList = uad != null,
                protectionReason = prot
            )
        }.sortedWith(
            compareBy<DebloatAppEntry> { it.protectionReason != null }
                .thenBy { it.recommendation.ordinal }
                .thenBy { !it.isInstalledForUser }
                .thenBy { it.label.lowercase() }
        )

        entries to updatedAtMs
    }

    private fun computePackageApkBytes(info: ApplicationInfo): Long {
        var total = runCatching { info.sourceDir?.let { File(it).length() } ?: 0L }.getOrDefault(0L)
        info.splitSourceDirs?.forEach { splitPath ->
            total += runCatching { File(splitPath).length() }.getOrDefault(0L)
        }
        return total
    }

    fun getRemovedRecords(context: Context): List<RemovedAppRecord> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_REMOVED_JSON, null)
            .orEmpty()
        if (raw.isBlank()) return emptyList()
        return DebloaterCatalogHelper.importRemovedListJson(raw).getOrDefault(emptyList())
    }

    fun saveRemovedRecords(context: Context, records: List<RemovedAppRecord>) {
        val json = DebloaterCatalogHelper.exportRemovedListJson(records.distinctBy { it.packageName })
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REMOVED_JSON, json)
            .apply()
    }

    suspend fun removeSelectedForUserVerified(
        context: Context,
        apps: List<DebloatAppEntry>
    ): List<DebloatBatchItemResult> = withContext(Dispatchers.IO) {
        if (apps.isEmpty()) return@withContext emptyList()

        // 1. Automatic backup snapshot before removal
        val snapItems = apps.associate { it.packageName to "INSTALLED" }
        UndoSnapshotStore.saveSnapshot(
            context = context,
            key = SNAPSHOT_KEY,
            toolName = TOOL_NAME,
            title = "Debloater pre-removal backup",
            items = snapItems,
            preserveExisting = true
        )
        runCatching {
            val backupJson = DebloaterCatalogHelper.exportRemovedListJson(
                apps.map {
                    RemovedAppRecord(
                        packageName = it.packageName,
                        label = it.label,
                        removedAtMs = System.currentTimeMillis(),
                        groupName = it.group.label,
                        recommendationName = it.recommendation.label
                    )
                }
            )
            File(context.filesDir, BACKUP_FILE).writeText(backupJson)
        }

        val currentRemoved = getRemovedRecords(context).toMutableList()
        val results = mutableListOf<DebloatBatchItemResult>()

        for (app in apps) {
            val prot = ProtectedAppsGuard.protectionReason(context, app.packageName)
            if (prot != null) {
                results += DebloatBatchItemResult(app.packageName, app.label, false, false, "Protected ($prot) — skipped.")
                continue
            }

            val safePkg = app.packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
            val res = ShizukuManager.runLoggedShellCommand(
                context = context,
                toolName = TOOL_NAME,
                command = "pm uninstall -k --user 0 $safePkg"
            )
            if (!res.isSuccess) {
                results += DebloatBatchItemResult(
                    packageName = safePkg,
                    label = app.label,
                    success = false,
                    verified = false,
                    message = formatNotSupportedReason(res.stderr.ifBlank { res.stdout })
                )
                continue
            }

            val verify = ShizukuManager.runShellCommand("pm list packages --user 0 $safePkg")
            val goneForUser = verify.isSuccess && !verify.stdout.lineSequence().any { it.trim() == "package:$safePkg" }
            ProActionsLogStore.append(
                context,
                ProActionLogEntry(
                    toolName = TOOL_NAME,
                    command = "pm list packages --user 0 $safePkg",
                    exitCode = verify.exitCode,
                    stdout = verify.stdout,
                    stderr = verify.stderr,
                    verified = goneForUser,
                    supported = goneForUser,
                    note = if (goneForUser) "Verified gone for user 0" else "Package still present for user 0"
                )
            )

            if (goneForUser) {
                currentRemoved.removeAll { it.packageName == safePkg }
                currentRemoved.add(
                    0,
                    RemovedAppRecord(
                        packageName = safePkg,
                        label = app.label,
                        removedAtMs = System.currentTimeMillis(),
                        groupName = app.group.label,
                        recommendationName = app.recommendation.label
                    )
                )
            }

            results += DebloatBatchItemResult(
                packageName = safePkg,
                label = app.label,
                success = goneForUser,
                verified = goneForUser,
                message = if (goneForUser) "Removed & verified gone for user 0"
                else "Not supported on this phone: system kept $safePkg for user 0."
            )
        }

        saveRemovedRecords(context, currentRemoved)
        results
    }

    suspend fun restorePackageVerified(
        context: Context,
        packageName: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        val res1 = ShizukuManager.runLoggedShellCommand(
            context = context,
            toolName = TOOL_NAME,
            command = "pm install-existing --user 0 $safePkg"
        )
        val installRes = if (res1.isSuccess) res1 else ShizukuManager.runLoggedShellCommand(
            context = context,
            toolName = TOOL_NAME,
            command = "cmd package install-existing $safePkg"
        )
        val enableRes = ShizukuManager.runLoggedShellCommand(
            context = context,
            toolName = TOOL_NAME,
            command = "pm enable $safePkg"
        )
        val ok = installRes.isSuccess || enableRes.isSuccess
        if (!ok) {
            return@withContext false to formatNotSupportedReason(enableRes.stderr.ifBlank { installRes.stderr.ifBlank { installRes.stdout } })
        }

        val verify = ShizukuManager.runShellCommand("pm list packages --user 0 $safePkg")
        val present = verify.isSuccess && verify.stdout.lineSequence().any { it.trim() == "package:$safePkg" }
        ProActionsLogStore.append(
            context,
            ProActionLogEntry(
                toolName = TOOL_NAME,
                command = "pm list packages --user 0 $safePkg",
                exitCode = verify.exitCode,
                stdout = verify.stdout,
                stderr = verify.stderr,
                verified = present,
                supported = present,
                note = if (present) "Verified restored for user 0" else "Package not found after restore"
            )
        )
        if (present) {
            val remaining = getRemovedRecords(context).filterNot { it.packageName == safePkg }
            saveRemovedRecords(context, remaining)
        }
        present to if (present) "Restored & verified: $safePkg" else "Not supported on this phone: system APK image unavailable for $safePkg."
    }

    suspend fun restoreAllPackages(context: Context, packages: List<String>): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            var restored = 0
            packages.distinct().forEach { pkg ->
                val (ok, _) = restorePackageVerified(context, pkg)
                if (ok) restored++
            }
            if (restored == packages.distinct().size) {
                UndoSnapshotStore.removeSnapshot(context, SNAPSHOT_KEY)
            }
            restored to "Restored $restored of ${packages.distinct().size} packages."
        }
}
