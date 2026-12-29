package com.example.features.widgetstudio.provider

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import com.example.features.widgetstudio.data.WidgetStudioStore
import com.example.features.widgetstudio.model.WsWidgetAction
import com.example.features.widgetstudio.model.WsWidgetKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Handles real interactive taps from Widget Studio home-screen widget buttons:
 * - Refresh live device stats immediately
 * - Toggle real camera flashlight via CameraManager (no CAMERA permission required for setTorchMode)
 * - Open Android Wi-Fi quick panel / Wi-Fi settings
 * - Dispatch system media transport keys (Prev / Play-Pause / Next)
 */
class WsWidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val appContext = context.applicationContext
        val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val kindName = intent.getStringExtra(EXTRA_WIDGET_KIND)
        val fallbackKind = runCatching {
            if (kindName != null) WsWidgetKind.valueOf(kindName) else WsWidgetKind.DASHBOARD
        }.getOrDefault(WsWidgetKind.DASHBOARD)

        when (action) {
            ACTION_WIFI -> openWifiPanel(appContext)
            ACTION_MEDIA_PREV -> dispatchMediaKey(appContext, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            ACTION_MEDIA_PLAY_PAUSE -> dispatchMediaKey(appContext, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            ACTION_MEDIA_NEXT -> dispatchMediaKey(appContext, KeyEvent.KEYCODE_MEDIA_NEXT)
            ACTION_REFRESH -> {
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                            WsWidgetUpdater.updateSingleBlocking(appContext, appWidgetId, fallbackKind)
                        } else {
                            WsWidgetUpdater.refreshAllInstalledWidgets(appContext)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
            ACTION_TOGGLE_TORCH -> {
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val store = WidgetStudioStore(appContext)
                        val currentlyOn = store.loadTorchOn()
                        val targetState = !currentlyOn
                        val ok = setTorch(appContext, targetState)
                        if (ok) {
                            store.saveTorchOn(targetState)
                            WsWidgetUpdater.refreshAllInstalledWidgets(appContext)
                        } else {
                            withContext(Dispatchers.Main) {
                                Toast.makeText(appContext, "Flashlight unavailable on this device", Toast.LENGTH_SHORT).show()
                            }
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.example.features.widgetstudio.ACTION_REFRESH"
        const val ACTION_TOGGLE_TORCH = "com.example.features.widgetstudio.ACTION_TOGGLE_TORCH"
        const val ACTION_WIFI = "com.example.features.widgetstudio.ACTION_OPEN_WIFI"
        const val ACTION_MEDIA_PREV = "com.example.features.widgetstudio.ACTION_MEDIA_PREV"
        const val ACTION_MEDIA_PLAY_PAUSE = "com.example.features.widgetstudio.ACTION_MEDIA_PLAY_PAUSE"
        const val ACTION_MEDIA_NEXT = "com.example.features.widgetstudio.ACTION_MEDIA_NEXT"
        const val EXTRA_WIDGET_KIND = "ws_extra_widget_kind"

        fun intentActionFor(action: WsWidgetAction): String = when (action) {
            WsWidgetAction.REFRESH -> ACTION_REFRESH
            WsWidgetAction.TORCH -> ACTION_TOGGLE_TORCH
            WsWidgetAction.WIFI -> ACTION_WIFI
            WsWidgetAction.MEDIA_PREV -> ACTION_MEDIA_PREV
            WsWidgetAction.MEDIA_PLAY_PAUSE -> ACTION_MEDIA_PLAY_PAUSE
            WsWidgetAction.MEDIA_NEXT -> ACTION_MEDIA_NEXT
        }

        fun wifiPanelIntent(): Intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        fun openWifiPanel(context: Context) {
            runCatching {
                context.startActivity(wifiPanelIntent())
            }.onFailure {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            }
        }

        fun dispatchMediaKey(context: Context, keyCode: Int) {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val eventTime = SystemClock.uptimeMillis()
            runCatching {
                audio.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
                audio.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
            }
        }

        fun setTorch(context: Context, enabled: Boolean): Boolean {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
            return runCatching {
                val cameraId = cm.cameraIdList.firstOrNull { id ->
                    val chars = cm.getCameraCharacteristics(id)
                    val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                    val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                    hasFlash && isBack
                } ?: cm.cameraIdList.firstOrNull { id ->
                    cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                } ?: return@runCatching false
                cm.setTorchMode(cameraId, enabled)
                true
            }.getOrDefault(false)
        }
    }
}
