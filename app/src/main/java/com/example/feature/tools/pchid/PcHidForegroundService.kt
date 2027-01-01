package com.example.feature.tools.pchid

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import java.lang.ref.WeakReference

/**
 * Foreground service keeping Bluetooth HID and Wi-Fi Ultra PC Input connections alive
 * while the phone is locked or in the background until the user explicitly disconnects.
 */
class PcHidForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                val callback = disconnectCallbackRef?.get()
                releaseLocks()
                stopForegroundCompat()
                stopSelf()
                callback?.invoke()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                releaseLocks()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val pcName = intent?.getStringExtra(EXTRA_PC_NAME).orEmpty().ifBlank { "PC" }
        val transportLabel = intent?.getStringExtra(EXTRA_TRANSPORT).orEmpty().ifBlank { "Connected" }
        val isWifi = intent?.getBooleanExtra(EXTRA_IS_WIFI, false) ?: false

        val notif = buildNotification(pcName, transportLabel)
        val started = runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    startForeground(
                        NOTIF_ID,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                    )
                }
                else -> startForeground(NOTIF_ID, notif)
            }
        }

        if (started.isFailure) {
            releaseLocks()
            stopSelf()
            return START_NOT_STICKY
        }

        acquireLocks(isWifi)
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val callback = disconnectCallbackRef?.get()
        releaseLocks()
        stopForegroundCompat()
        stopSelf()
        callback?.invoke()
    }

    override fun onDestroy() {
        releaseLocks()
        super.onDestroy()
    }

    private fun acquireLocks(isWifi: Boolean) {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                // Keep alive while connected; automatically released on Disconnect/Destroy.
                wakeLock?.acquire(MAX_LOCK_DURATION_MS)
            }
        }

        if (isWifi) {
            runCatching {
                if (wifiLock == null) {
                    val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        @Suppress("DEPRECATION")
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    wifiLock = wm?.createWifiLock(mode, WIFI_LOCK_TAG)?.apply {
                        setReferenceCounted(false)
                    }
                }
                if (wifiLock?.isHeld == false) {
                    wifiLock?.acquire()
                }
            }
        } else {
            runCatching {
                if (wifiLock?.isHeld == true) wifiLock?.release()
            }
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
    }

    private fun buildNotification(pcName: String, transportLabel: String): Notification {
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ID,
            name = "PC Keyboard & Mouse Connection",
            importance = NotificationManager.IMPORTANCE_LOW,
            description = "Keeps your phone connected to your PC while locked until you tap Disconnect"
        )

        val openPi = PendingIntent.getActivity(
            this,
            721,
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_ROUTE, "tool/pc_keyboard_mouse")
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val disconnectPi = PendingIntent.getService(
            this,
            722,
            Intent(this, PcHidForegroundService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val summary = "$transportLabel • Stays active while locked"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Connected to $pcName")
            .setContentText(summary)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPi)
            .addAction(R.drawable.ic_stat_droidhub, "Disconnect", disconnectPi)
            .build()
    }

    private fun stopForegroundCompat() {
        AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
    }

    companion object {
        private const val CHANNEL_ID = "a2z_pc_hid_keepalive_channel"
        private const val NOTIF_ID = 7210
        private const val ACTION_START_OR_UPDATE = "com.example.pchid.START_OR_UPDATE"
        private const val ACTION_STOP = "com.example.pchid.STOP"
        private const val ACTION_DISCONNECT = "com.example.pchid.DISCONNECT"
        private const val EXTRA_PC_NAME = "pc_name"
        private const val EXTRA_TRANSPORT = "transport"
        private const val EXTRA_IS_WIFI = "is_wifi"
        private const val WAKE_LOCK_TAG = "A2ZDroidHub:PcHidKeepAlive"
        private const val WIFI_LOCK_TAG = "A2ZDroidHub:PcHidWifiLowLatency"
        private const val MAX_LOCK_DURATION_MS = 12L * 60L * 60L * 1000L

        @Volatile
        private var disconnectCallbackRef: WeakReference<() -> Unit>? = null

        fun setDisconnectHandler(handler: (() -> Unit)?) {
            disconnectCallbackRef = handler?.let { WeakReference(it) }
        }

        fun startOrUpdate(
            context: Context,
            pcName: String,
            transportLabel: String,
            isWifi: Boolean
        ) {
            runCatching {
                val appCtx = context.applicationContext
                val intent = Intent(appCtx, PcHidForegroundService::class.java).apply {
                    action = ACTION_START_OR_UPDATE
                    putExtra(EXTRA_PC_NAME, pcName.take(40))
                    putExtra(EXTRA_TRANSPORT, transportLabel.take(40))
                    putExtra(EXTRA_IS_WIFI, isWifi)
                }
                ContextCompat.startForegroundService(appCtx, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                appCtx.stopService(Intent(appCtx, PcHidForegroundService::class.java))
            }
        }
    }
}
