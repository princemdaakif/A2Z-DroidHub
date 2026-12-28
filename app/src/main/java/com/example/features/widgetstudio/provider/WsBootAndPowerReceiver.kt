package com.example.features.widgetstudio.provider

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.features.widgetstudio.data.WidgetStudioStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Handles reboot persistence, app upgrades, power state changes, and time/timezone changes
 * so Widget Studio home-screen widgets recover and update reliably across Android 12–16.
 */
class WsBootAndPowerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val allowed = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_POWER_CONNECTED,
            Intent.ACTION_POWER_DISCONNECTED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
        if (action !in allowed) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                WsWidgetUpdater.refreshAllInstalledWidgets(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Receives the newly assigned appWidgetId when the user confirms "Add to Home Screen"
 * from inside Widget Studio, saving the exact customized design to that widget ID.
 */
class WsPinSuccessReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_PIN_SUCCESS) return
        val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val rawJson = intent.getStringExtra(EXTRA_CONFIG_JSON) ?: return
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val cfg = WidgetStudioStore.decodeConfig(JSONObject(rawJson))
                val store = WidgetStudioStore(context.applicationContext)
                store.saveWidgetConfig(appWidgetId, cfg)
                WsWidgetUpdater.updateSingleBlocking(context.applicationContext, appWidgetId, cfg.kind, cfg)
                WsWidgetUpdateWorker.schedule(context.applicationContext, cfg.refreshMinutes)
            } catch (_: Throwable) {
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_PIN_SUCCESS = "com.example.features.widgetstudio.ACTION_PIN_SUCCESS"
        const val EXTRA_CONFIG_JSON = "extra_ws_config_json"
    }
}
