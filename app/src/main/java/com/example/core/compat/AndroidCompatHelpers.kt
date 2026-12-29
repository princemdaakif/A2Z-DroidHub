package com.example.core.compat

import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.Process
import androidx.core.app.ServiceCompat
import java.io.File

/**
 * Shared Android 6 to 17 (API 23 to 37) compatibility helpers.
 * Centralizes version guards so foreground services, crash isolation,
 * and battery-saver throttling behave safely across all supported OS versions.
 */
object AndroidCompatHelpers {

    fun getCurrentProcessName(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return runCatching { android.app.Application.getProcessName().orEmpty() }.getOrDefault("")
        }
        val pid = Process.myPid()
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val fromAm = runCatching {
            am?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName.orEmpty()
        }.getOrDefault("")
        if (fromAm.isNotBlank()) return fromAm
        return runCatching {
            File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n', '\r')
        }.getOrDefault("")
    }

    fun isBatterySaverActive(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isPowerSaveMode }.getOrDefault(false)
    }

    fun stopForegroundCompat(service: Service, removeNotification: Boolean = true) {
        val flag = if (removeNotification) {
            ServiceCompat.STOP_FOREGROUND_REMOVE
        } else {
            ServiceCompat.STOP_FOREGROUND_DETACH
        }
        runCatching { ServiceCompat.stopForeground(service, flag) }
    }

    fun ensureNotificationChannelCompat(
        context: Context,
        channelId: String,
        name: String,
        importance: Int = NotificationManager.IMPORTANCE_LOW,
        description: String? = null,
        showBadge: Boolean = false
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            val channel = NotificationChannel(channelId, name, importance).apply {
                if (!description.isNullOrBlank()) this.description = description
                setShowBadge(showBadge)
            }
            nm.createNotificationChannel(channel)
        }
    }

    @Suppress("DEPRECATION")
    fun overlayWindowType(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        android.view.WindowManager.LayoutParams.TYPE_PHONE
    }
}
