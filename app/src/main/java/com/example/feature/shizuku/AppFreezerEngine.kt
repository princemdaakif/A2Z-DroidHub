package com.example.feature.shizuku

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.os.Build
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FreezerAppRow(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val isEnabled: Boolean,
    val isHidden: Boolean,
    val isSuspended: Boolean,
    val preferredMode: FreezeMode,
    val groupId: String?,
    val isDoNotFreeze: Boolean,
    val protectionReason: String?,
    val usageCount: Int
) {
    val isRestrictedNow: Boolean
        get() = !isEnabled || isHidden || isSuspended

    val realStateLabel: String
        get() = when {
            isHidden -> "Hidden"
            !isEnabled -> "Frozen"
            isSuspended -> "Suspended"
            else -> "Active"
        }
}

object AppFreezerEngine {
    const val TOOL_NAME = "App Freezer"
    private const val SNAPSHOT_KEY = "freezer_apps"

    suspend fun loadApps(context: Context): List<FreezerAppRow> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val config = AppFreezerStore.load(context)
        val protected = ProtectedAppsGuard.getProtectedPackages(context)
        val usageCounts = queryWeeklyLaunchCounts(context)

        val flags = (PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS).toLong()
        val packages = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(flags.toInt())
            }
        }.getOrDefault(emptyList())

        packages.mapNotNull { pkg ->
            val appInfo = pkg.applicationInfo ?: return@mapNotNull null
            val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isInstalled = (appInfo.flags and ApplicationInfo.FLAG_INSTALLED) != 0
            val isSuspended = (appInfo.flags and ApplicationInfo.FLAG_SUSPENDED) != 0
            // Keep all user apps, any disabled/hidden/suspended apps, or user-grouped apps
            if (isSys && appInfo.enabled && isInstalled && !isSuspended && pkg.packageName !in config.appGroups) {
                return@mapNotNull null
            }

            val shortcutCount = config.shortcutLaunchCounts[pkg.packageName] ?: 0
            val totalCount = (usageCounts[pkg.packageName] ?: 0) + shortcutCount

            FreezerAppRow(
                packageName = pkg.packageName,
                label = runCatching { appInfo.loadLabel(pm).toString() }.getOrDefault(pkg.packageName),
                isSystem = isSys,
                isEnabled = appInfo.enabled,
                isHidden = !isInstalled,
                isSuspended = isSuspended,
                preferredMode = config.appModes[pkg.packageName] ?: FreezeMode.FREEZE,
                groupId = config.appGroups[pkg.packageName],
                isDoNotFreeze = pkg.packageName in config.doNotFreeze,
                protectionReason = protected[pkg.packageName],
                usageCount = totalCount
            )
        }.sortedWith(
            compareBy<FreezerAppRow> { it.protectionReason != null }
                .thenByDescending { it.isRestrictedNow }
                .thenBy { it.groupId == null }
                .thenBy { it.label.lowercase() }
        )
    }

    private fun queryWeeklyLaunchCounts(context: Context): Map<String, Int> = runCatching {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyMap()
        val end = System.currentTimeMillis()
        val start = end - 7L * 24L * 3600L * 1000L
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_WEEKLY, start, end).orEmpty()
        stats.associate { stat ->
            val minutes = (stat.totalTimeInForeground / 60_000L).toInt()
            val launches = runCatching {
                val field = stat.javaClass.getField("mLaunchCount")
                field.getInt(stat)
            }.getOrDefault(if (minutes > 0) 1 else 0)
            stat.packageName to launches.coerceAtLeast(0)
        }
    }.getOrDefault(emptyMap())

    suspend fun applyStateVerified(
        context: Context,
        packageName: String,
        label: String,
        restrict: Boolean,
        mode: FreezeMode
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val config = AppFreezerStore.load(context)
        if (restrict) {
            val prot = ProtectedAppsGuard.protectionReason(context, packageName)
            if (prot != null) return@withContext false to "Protected ($prot) cannot be frozen."
            if (packageName in config.doNotFreeze) {
                return@withContext false to "$label is in your 'Do not freeze' list."
            }
        }

        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._]"), "")
        UndoSnapshotStore.saveSnapshot(
            context = context,
            key = SNAPSHOT_KEY,
            toolName = TOOL_NAME,
            title = "App Freezer state",
            items = mapOf(safePkg to "${if (restrict) "ACTIVE" else mode.id}:${mode.id}"),
            preserveExisting = true
        )

        val cmd = when (mode) {
            FreezeMode.FREEZE -> if (restrict) "pm disable-user --user 0 $safePkg" else "pm enable $safePkg"
            FreezeMode.HIDE -> if (restrict) "pm hide $safePkg" else "pm unhide $safePkg"
            FreezeMode.SUSPEND -> if (restrict) "pm suspend $safePkg" else "pm unsuspend $safePkg"
        }

        val res = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, cmd)
        if (!res.isSuccess) {
            return@withContext false to formatNotSupportedReason(res.stderr.ifBlank { res.stdout })
        }

        // Verify real state after change
        val verified = verifyPackageState(context, safePkg, restrict, mode)
        ProActionsLogStore.append(
            context,
            ProActionLogEntry(
                toolName = TOOL_NAME,
                command = "verify:${mode.id} $safePkg",
                exitCode = 0,
                stdout = if (verified) "Verified ${if (restrict) mode.shortVerb else "Active"}" else "Mismatch",
                stderr = "",
                verified = verified,
                supported = verified,
                note = if (verified) "${label}: ${if (restrict) mode.shortVerb else "Active"}" else "Could not verify state"
            )
        )

        if (verified) {
            true to "${if (restrict) mode.shortVerb else "Unfrozen"} & verified: $label"
        } else {
            false to "Not supported on this phone: system kept $label in previous state for ${mode.label}."
        }
    }

    private suspend fun verifyPackageState(
        context: Context,
        safePkg: String,
        expectRestricted: Boolean,
        mode: FreezeMode
    ): Boolean {
        return when (mode) {
            FreezeMode.FREEZE -> {
                val res = ShizukuManager.runShellCommand("pm list packages -d $safePkg")
                val disabled = res.isSuccess && res.stdout.lineSequence().any { it.trim() == "package:$safePkg" }
                if (expectRestricted) disabled else !disabled
            }
            FreezeMode.HIDE -> {
                val res = ShizukuManager.runShellCommand("pm list packages --user 0 $safePkg")
                val visible = res.isSuccess && res.stdout.lineSequence().any { it.trim() == "package:$safePkg" }
                if (expectRestricted) !visible else visible
            }
            FreezeMode.SUSPEND -> {
                val pm = context.packageManager
                val suspendedViaPm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching { pm.isPackageSuspended(safePkg) }.getOrNull()
                } else {
                    null
                }
                if (suspendedViaPm != null) {
                    if (expectRestricted) suspendedViaPm else !suspendedViaPm
                } else {
                    val dump = ShizukuManager.runShellCommand("dumpsys package $safePkg")
                    val suspended = dump.stdout.contains("suspended=true", ignoreCase = true)
                    if (expectRestricted) suspended else !suspended
                }
            }
        }
    }

    suspend fun wakeAllModesIfRestricted(context: Context, row: FreezerAppRow): Pair<Boolean, String> {
        var lastMsg = "Restored ${row.label}"
        var anySuccess = false
        if (!row.isEnabled) {
            val (ok, msg) = applyStateVerified(context, row.packageName, row.label, restrict = false, mode = FreezeMode.FREEZE)
            if (ok) anySuccess = true
            lastMsg = msg
        }
        if (row.isHidden) {
            val (ok, msg) = applyStateVerified(context, row.packageName, row.label, restrict = false, mode = FreezeMode.HIDE)
            if (ok) anySuccess = true
            lastMsg = msg
        }
        if (row.isSuspended) {
            val (ok, msg) = applyStateVerified(context, row.packageName, row.label, restrict = false, mode = FreezeMode.SUSPEND)
            if (ok) anySuccess = true
            lastMsg = msg
        }
        return anySuccess to lastMsg
    }

    suspend fun freezeOrUnfreezeGroup(
        context: Context,
        groupId: String?,
        freeze: Boolean
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val config = AppFreezerStore.load(context)
        val apps = loadApps(context)
        val targets = apps.filter { row ->
            val inGroup = if (groupId == null) row.groupId != null else row.groupId == groupId
            inGroup && row.protectionReason == null && !(freeze && row.isDoNotFreeze)
        }
        if (targets.isEmpty()) return@withContext 0 to "No eligible apps in that group."

        var okCount = 0
        targets.forEach { row ->
            val mode = config.appModes[row.packageName] ?: FreezeMode.FREEZE
            val (ok, _) = if (freeze) {
                applyStateVerified(context, row.packageName, row.label, restrict = true, mode = mode)
            } else {
                wakeAllModesIfRestricted(context, row)
            }
            if (ok) okCount++
        }
        val groupLabel = config.groups.firstOrNull { it.id == groupId }?.name ?: "All grouped"
        okCount to "${if (freeze) "Froze" else "Unfroze"} $okCount/${targets.size} apps in $groupLabel."
    }

    suspend fun unfreezeAllRestricted(context: Context): Pair<Int, String> = withContext(Dispatchers.IO) {
        val apps = loadApps(context).filter { it.isRestrictedNow }
        if (apps.isEmpty()) return@withContext 0 to "No frozen, hidden, or suspended apps found."
        var okCount = 0
        apps.forEach { row ->
            val (ok, _) = wakeAllModesIfRestricted(context, row)
            if (ok) okCount++
        }
        UndoSnapshotStore.removeSnapshot(context, SNAPSHOT_KEY)
        okCount to "Unfroze $okCount/${apps.size} apps."
    }

    fun pinLaunchShortcut(
        context: Context,
        app: FreezerAppRow,
        delay: FreezeShortcutDelay
    ): Pair<Boolean, String> {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            return false to "Your launcher does not support pinning home-screen shortcuts."
        }
        val iconCompat = runCatching {
            val drawable = context.packageManager.getApplicationIcon(app.packageName)
            val size = 128
            val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            IconCompat.createWithAdaptiveBitmap(bitmap)
        }.getOrElse {
            IconCompat.createWithResource(context, android.R.drawable.sym_def_app_icon)
        }

        val launchIntent = Intent(context, FreezeLaunchShortcutActivity::class.java).apply {
            action = FreezeLaunchShortcutActivity.ACTION_LAUNCH_FROZEN
            putExtra(FreezeLaunchShortcutActivity.EXTRA_PACKAGE, app.packageName)
            putExtra(FreezeLaunchShortcutActivity.EXTRA_LABEL, app.label)
            putExtra(FreezeLaunchShortcutActivity.EXTRA_MODE, app.preferredMode.id)
            putExtra(FreezeLaunchShortcutActivity.EXTRA_DELAY_ID, delay.id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val shortcut = ShortcutInfoCompat.Builder(context, "freeze_launch_${app.packageName}")
            .setShortLabel("${app.label} ❄")
            .setLongLabel("Unfreeze & Open ${app.label}")
            .setIcon(iconCompat)
            .setIntent(launchIntent)
            .build()

        val pinned = ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        return pinned to if (pinned) {
            "Requested home-screen shortcut for ${app.label} (${delay.label})."
        } else {
            "Could not pin shortcut for ${app.label}."
        }
    }
}
