package com.example.feature.selfupdate

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.provider.Settings
import androidx.work.WorkManager
import com.example.MainActivity
import com.example.feature.home.widget.WidgetRefreshWorker
import com.example.feature.tools.battery.ChargeGuardService
import com.example.feature.tools.network.LocalAdBlockVpnService
import com.example.feature.tools.system.EdgePanelService
import com.example.feature.tools.system.SystemToolsPrefs
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Runs automatically after A2Z DroidHub updates itself (ACTION_MY_PACKAGE_REPLACED):
 * - restarts background services the user had enabled (Edge Panel, local VPN ad blocker, Charge Guard, schedules)
 * - refreshes all Glance home screen widgets
 * - posts a single "Updated to vX" notification with What's new
 * - does NOT reopen the app unless the user was actively on the update screen right before installing
 */
class SelfUpdatePackageReplacedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
        CoroutineScope(Dispatchers.IO + ceHandler).launch {
            try {
                val ep = EntryPointAccessors.fromApplication(appContext, SelfUpdateEntryPoint::class.java)
                val selfUpdateManager = ep.selfUpdateManager()
                val selfUpdatePrefs = ep.selfUpdatePreferences()
                val appPrefsRepo = ep.preferencesRepository()
                val edgePanelPrefs = ep.edgePanelPreferences()

                val (installedName, installedCode) = selfUpdateManager.getInstalledVersionInfo()
                val appPrefs = runCatching { appPrefsRepo.getSnapshot() }.getOrNull()
                val sysPrefs = SystemToolsPrefs(appContext)

                // 1. Restart services the user had enabled
                runCatching { ep.automationScheduler().syncAllSchedules() }
                runCatching {
                    val edgeCfg = edgePanelPrefs.getSnapshot()
                    if (edgeCfg.enabled && !edgeCfg.paused && Settings.canDrawOverlays(appContext)) {
                        EdgePanelService.start(appContext)
                    }
                }
                runCatching {
                    if (appPrefs?.adBlockVpnEnabled == true && VpnService.prepare(appContext) == null) {
                        LocalAdBlockVpnService.start(appContext)
                    }
                }
                runCatching {
                    if (sysPrefs.getChargeGuardSnapshot().enabled) {
                        ChargeGuardService.start(appContext)
                    }
                }
                runCatching { WidgetRefreshWorker.updateAllWidgets(appContext) }
                runCatching {
                    SelfUpdateWorker.syncSchedule(
                        WorkManager.getInstance(appContext),
                        selfUpdatePrefs.getSnapshot()
                    )
                }

                // 2. Consume post-update metadata & log completion
                val (wasInUpdateScreen, pendingVer, pendingNotes) = selfUpdatePrefs.consumePostUpdateState()
                val displayVersion = pendingVer.ifBlank { installedName }
                selfUpdatePrefs.appendLog(
                    SelfUpdateInstallLogEntry(
                        timestampMs = System.currentTimeMillis(),
                        versionName = displayVersion,
                        versionCode = installedCode,
                        status = "PACKAGE_REPLACED",
                        failureType = SelfUpdateFailureType.NONE,
                        detail = "Services restored & widgets refreshed after updating to v$displayVersion."
                    )
                )

                // 3. Post "Updated to vX" notification with What's new
                if (appPrefs?.updateNotificationsEnabled != false) {
                    SelfUpdateWorker.postUpdatedNotification(
                        context = appContext,
                        versionName = displayVersion,
                        releaseNotes = pendingNotes
                    )
                }

                // 4. Only reopen app if user was actively on the update screen right before installing
                if (wasInUpdateScreen) {
                    val launchIntent = Intent(appContext, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra(MainActivity.EXTRA_START_ROUTE, "whats_new_v2")
                    }
                    runCatching { appContext.startActivity(launchIntent) }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
