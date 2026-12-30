package com.example.feature.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.annotation.Keep
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.tim.notification.VpnServiceNotification

/**
 * Foreground notification helper instantiated inside `:openvpn` process by
 * `NotificationVpnService` via reflection `(Service, NotificationManager)`.
 * Provides rich active tunnel status and direct Disconnect / Switch buttons
 * handled in `:main` without opening the app.
 */
@Keep
class DroidHubOpenVpnNotification(
    private val service: Service,
    private val notificationManager: NotificationManager
) : VpnServiceNotification {

    override fun withTimer(): Boolean = false

    override fun start() {
        ensureChannel(service, notificationManager)
        val meta = VpnPrefsStore.readMetaFromContext(service)
        val notif = buildActiveNotification(
            context = service,
            meta = meta,
            isConnected = false
        )
        ServiceCompat.startForeground(
            service,
            NOTIFICATION_ID_ACTIVE,
            notif,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        )
    }

    override fun stop() {
        ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notificationManager.cancel(NOTIFICATION_ID_ACTIVE)
        runCatching {
            service.sendBroadcast(
                Intent(service, VpnActionReceiver::class.java).apply {
                    action = VpnActionReceiver.ACTION_SERVICE_STOPPED
                    setPackage(service.packageName)
                }
            )
        }
    }

    override fun createNotification(description: String): Notification {
        ensureChannel(service, notificationManager)
        val meta = VpnPrefsStore.readMetaFromContext(service)
        return buildActiveNotification(
            context = service,
            meta = meta,
            isConnected = meta.stageName == VpnConnectionStage.CONNECTED.name
        )
    }

    override fun updateNotification(notification: Notification) {
        notificationManager.notify(NOTIFICATION_ID_ACTIVE, notification)
    }

    companion object {
        const val CHANNEL_ID = "a2z_vpn_tunnel"
        const val NOTIFICATION_ID_ACTIVE = 99995
        const val NOTIFICATION_ID_STANDBY = 99996

        fun ensureChannel(context: Context, nm: NotificationManager) {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.vpn_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "VPN connection status and 1-tap notification bar controls"
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }

        fun buildActiveNotification(
            context: Context,
            meta: VpnActiveMeta,
            isConnected: Boolean
        ): Notification {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm != null) ensureChannel(context, nm)

            val location = if (meta.countryName.isNotBlank()) {
                "${meta.flagEmoji} ${meta.countryName}"
            } else {
                "Global Tunnel"
            }

            val title = if (isConnected) {
                "VPN Protected · $location"
            } else {
                "Connecting VPN · $location…"
            }

            val speedPart = if (isConnected && (meta.rxBytesPerSec > 0 || meta.txBytesPerSec > 0)) {
                " · ↓${VpnCountryUtils.formatSpeed(meta.rxBytesPerSec)} ↑${VpnCountryUtils.formatSpeed(meta.txBytesPerSec)}"
            } else if (meta.pingMs in 1..4999) {
                " · ${meta.pingMs} ms"
            } else {
                ""
            }

            val subtitle = buildString {
                append(meta.proto.ifBlank { "TCP" })
                if (meta.ip.isNotBlank()) {
                    append(" · ")
                    append(meta.ip)
                }
                append(speedPart)
            }

            val openIntent = PendingIntent.getActivity(
                context,
                8100,
                Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_MAIN
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(MainActivity.EXTRA_START_ROUTE, "tool/vpn")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val disconnectPi = PendingIntent.getBroadcast(
                context,
                8101,
                Intent(context, VpnActionReceiver::class.java).apply {
                    action = VpnActionReceiver.ACTION_DISCONNECT
                    setPackage(context.packageName)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val switchPi = PendingIntent.getBroadcast(
                context,
                8102,
                Intent(context, VpnActionReceiver::class.java).apply {
                    action = VpnActionReceiver.ACTION_SWITCH_COUNTRY
                    setPackage(context.packageName)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qs_vpn)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setSubText(if (isConnected) "Connected" else "Handshaking")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openIntent)
                .addAction(0, "Disconnect", disconnectPi)
                .addAction(0, "Switch Country", switchPi)

            if (isConnected && meta.connectedSinceMs > 0L) {
                builder.setWhen(meta.connectedSinceMs)
                builder.setShowWhen(true)
                builder.setUsesChronometer(true)
            } else {
                builder.setShowWhen(false)
            }

            return builder.build()
        }

        fun buildStandbyToggleNotification(
            context: Context,
            readyServer: VpnServer?
        ): Notification {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm != null) ensureChannel(context, nm)

            val location = if (readyServer != null) {
                "${readyServer.flagEmoji} ${readyServer.displayCountry}"
            } else {
                "Auto Fastest Country"
            }

            val title = "A2Z VPN Ready · $location"
            val subtitle = if (readyServer != null) {
                val pingLabel = if (readyServer.effectivePingMs < 999) "${readyServer.effectivePingMs} ms" else readyServer.proto
                "Tap Connect to start in background · $pingLabel"
            } else {
                "Tap Connect for instant global protection without opening app"
            }

            val openIntent = PendingIntent.getActivity(
                context,
                8200,
                Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_MAIN
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(MainActivity.EXTRA_START_ROUTE, "tool/vpn")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val connectPi = PendingIntent.getBroadcast(
                context,
                8201,
                Intent(context, VpnActionReceiver::class.java).apply {
                    action = VpnActionReceiver.ACTION_CONNECT
                    setPackage(context.packageName)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val cyclePi = PendingIntent.getBroadcast(
                context,
                8202,
                Intent(context, VpnActionReceiver::class.java).apply {
                    action = VpnActionReceiver.ACTION_CYCLE_READY_COUNTRY
                    setPackage(context.packageName)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val hidePi = PendingIntent.getBroadcast(
                context,
                8203,
                Intent(context, VpnActionReceiver::class.java).apply {
                    action = VpnActionReceiver.ACTION_HIDE_NOTIFICATION
                    setPackage(context.packageName)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qs_vpn)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setSubText("Quick Toggle")
                .setOngoing(false)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openIntent)
                .addAction(0, "Connect", connectPi)
                .addAction(0, "Next Country", cyclePi)
                .addAction(0, "Hide", hidePi)
                .build()
        }
    }
}
