package com.example.feature.tools.pricetracker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.TrackedProductEntity
import java.net.URL
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

class PriceAlertNotificationManager(private val context: Context) {

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val alertChannel = NotificationChannel(
            CHANNEL_ALERTS,
            "Price Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Instant alerts when tracked product prices drop, hit target, or return in stock"
            enableVibration(true)
        }
        nm.createNotificationChannel(alertChannel)

        val liveChannel = NotificationChannel(
            CHANNEL_LIVE_MONITOR,
            "Live Price Monitor",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Ongoing notification while Live Mode checks top tracked products"
            setShowBadge(false)
        }
        nm.createNotificationChannel(liveChannel)
    }

    fun hasNotificationPermission(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
    }

    fun isWithinQuietHours(enabled: Boolean, startHour: Int, endHour: Int): Boolean {
        if (!enabled) return false
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (startHour <= endHour) {
            hour in startHour until endHour
        } else {
            hour >= startHour || hour < endHour
        }
    }

    fun notifyPriceDrop(
        product: TrackedProductEntity,
        oldPrice: Double?,
        newPrice: Double,
        reason: String,
        quietHoursEnabled: Boolean = false,
        quietStartHour: Int = 23,
        quietEndHour: Int = 7
    ) {
        if (!hasNotificationPermission()) return
        if (isWithinQuietHours(quietHoursEnabled, quietStartHour, quietEndHour)) return
        ensureChannels()

        val symbol = product.currencySymbol.ifBlank { "₹" }
        val platform = ShoppingPlatform.fromStored(product.platform)
        val newText = formatPriceCompact(newPrice, symbol)
        val oldText = oldPrice?.let { formatPriceCompact(it, symbol) }
        val diffPct = if (oldPrice != null && oldPrice > newPrice && oldPrice > 0.0) {
            " (-${(((oldPrice - newPrice) / oldPrice) * 100.0).toInt()}%)"
        } else ""

        val title = when {
            reason.contains("Target", ignoreCase = true) -> "Target Reached · ${platform.displayName}"
            reason.contains("Significant", ignoreCase = true) -> "Big Price Drop$diffPct · ${platform.displayName}"
            else -> "Price Drop$diffPct · ${platform.displayName}"
        }
        val body = buildString {
            append(product.title.take(64))
            append("\n")
            if (oldText != null) append("$oldText → ")
            append(newText)
            if (reason.isNotBlank()) append(" · $reason")
        }

        postProductNotification(
            product = product,
            title = title,
            body = body,
            notificationId = 8600 + abs(product.id.hashCode() % 1000)
        )
    }

    fun notifyBackInStock(
        product: TrackedProductEntity,
        currentPrice: Double?,
        quietHoursEnabled: Boolean = false,
        quietStartHour: Int = 23,
        quietEndHour: Int = 7
    ) {
        if (!hasNotificationPermission()) return
        if (isWithinQuietHours(quietHoursEnabled, quietStartHour, quietEndHour)) return
        ensureChannels()

        val platform = ShoppingPlatform.fromStored(product.platform)
        val priceSuffix = currentPrice?.let { " at ${formatPriceCompact(it, product.currencySymbol)}" }.orEmpty()
        postProductNotification(
            product = product,
            title = "Back in Stock · ${platform.displayName}",
            body = "${product.title.take(70)} is available again$priceSuffix.",
            notificationId = 8700 + abs(product.id.hashCode() % 1000)
        )
    }

    fun notifyPriceIncrease(
        product: TrackedProductEntity,
        oldPrice: Double,
        newPrice: Double,
        quietHoursEnabled: Boolean = false,
        quietStartHour: Int = 23,
        quietEndHour: Int = 7
    ) {
        if (!hasNotificationPermission()) return
        if (isWithinQuietHours(quietHoursEnabled, quietStartHour, quietEndHour)) return
        ensureChannels()

        val symbol = product.currencySymbol.ifBlank { "₹" }
        val platform = ShoppingPlatform.fromStored(product.platform)
        postProductNotification(
            product = product,
            title = "Price Increased · ${platform.displayName}",
            body = "${product.title.take(64)}\n${formatPriceCompact(oldPrice, symbol)} → ${formatPriceCompact(newPrice, symbol)}",
            notificationId = 8800 + abs(product.id.hashCode() % 1000)
        )
    }

    fun notifyCustomTextChanged(
        product: TrackedProductEntity,
        matchedKeyword: String,
        snippet: String,
        quietHoursEnabled: Boolean = false,
        quietStartHour: Int = 23,
        quietEndHour: Int = 7
    ) {
        if (!hasNotificationPermission()) return
        if (isWithinQuietHours(quietHoursEnabled, quietStartHour, quietEndHour)) return
        ensureChannels()

        val platform = ShoppingPlatform.fromStored(product.platform)
        val title = if (matchedKeyword.isNotBlank()) {
            "Matched \"$matchedKeyword\" · ${platform.displayName}"
        } else {
            "Page Text Changed · ${platform.displayName}"
        }
        val body = "${product.title.take(56)}\n${snippet.take(120)}"
        postProductNotification(
            product = product,
            title = title,
            body = body,
            notificationId = 8900 + abs(product.id.hashCode() % 90)
        )
    }

    fun sendTestNotification(): Boolean {
        if (!hasNotificationPermission()) return false
        ensureChannels()
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_ROUTE, "tool/price_tracker")
        }
        val pi = PendingIntent.getActivity(
            context,
            8999,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Price Tracker Alerts Active")
            .setContentText("You'll get instant alerts here for price drops, target hits, and back-in-stock updates.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Notifications are properly configured for Amazon, Flipkart, Myntra, Croma, Reliance Digital, Tata CLiQ, Ajio, Meesho & JioMart."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_PROMO)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        runCatching { NotificationManagerCompat.from(context).notify(8999, notification) }
        return true
    }

    private fun postProductNotification(
        product: TrackedProductEntity,
        title: String,
        body: String,
        notificationId: Int
    ) {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_ROUTE, "tool/price_tracker?productId=${Uri.encode(product.id)}")
        }
        val openAppPi = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val buyUrl = product.resolvedUrl.ifBlank { product.url }
        val safeBuyUri = runCatching {
            val u = Uri.parse(buyUrl)
            val s = u.scheme?.lowercase(Locale.US)
            if (s == "http" || s == "https") u else null
        }.getOrNull()
        val openStorePi = safeBuyUri?.let { uri ->
            val openStoreIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            PendingIntent.getActivity(
                context,
                notificationId + 1000,
                openStoreIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val largeIcon = product.imageUrl?.takeIf { it.startsWith("http") }?.let { imgUrl ->
            runCatching {
                val conn = URL(imgUrl).openConnection().apply {
                    connectTimeout = 3500
                    readTimeout = 3500
                }
                conn.getInputStream().use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body.replace("\n", " · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_PROMO)
            .setAutoCancel(true)
            .setContentIntent(openAppPi)
            .apply {
                if (openStorePi != null) addAction(0, "Open Store", openStorePi)
            }
            .addAction(0, "Price Chart", openAppPi)

        if (largeIcon != null) builder.setLargeIcon(largeIcon)

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        }
    }

    private fun formatPriceCompact(value: Double, symbol: String): String {
        val rounded = if (abs(value - value.toLong()) < 0.01) {
            String.format(Locale.US, "%,d", value.toLong())
        } else {
            String.format(Locale.US, "%,.2f", value)
        }
        return "$symbol$rounded"
    }

    companion object {
        const val CHANNEL_ALERTS = "price_tracker_alerts_channel"
        const val CHANNEL_LIVE_MONITOR = "price_tracker_live_channel"
    }
}
