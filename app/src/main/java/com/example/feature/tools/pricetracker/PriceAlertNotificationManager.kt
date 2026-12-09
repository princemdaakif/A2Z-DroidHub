package com.example.feature.tools.pricetracker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.TrackedProductEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PriceAlertNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val nm: NotificationManager
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Price Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "High-priority alerts when tracked product prices drop"
            }
            nm.createNotificationChannel(channel)
        }
    }

    suspend fun notifyPriceDrop(
        product: TrackedProductEntity,
        oldPrice: Double,
        newPrice: Double,
        reasonLabel: String = ""
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannel()

        val pctDrop = PriceParsingAndAlertRules.computeDropPercent(oldPrice, newPrice)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_START_ROUTE, "tool/price_tracker?productId=${product.id}")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            product.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val largeBmp: Bitmap? = product.imageUrl?.takeIf { it.startsWith("http") }?.let { url ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url(url).build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) null
                        else resp.body?.bytes()?.let { bytes ->
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }
                    }
                }.getOrNull()
            }
        }

        val cur = product.currencySymbol
        val prefix = reasonLabel.takeIf { it.isNotBlank() } ?: "${pctDrop}% Price Drop"
        val title = "$prefix · ${product.title.take(40)}"
        val text = "$cur${oldPrice.toInt()} → $cur${newPrice.toInt()} (-$pctDrop%) on ${ShoppingPlatform.fromStored(product.platform).displayName}"

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .setAutoCancel(true)

        if (largeBmp != null) {
            builder.setLargeIcon(largeBmp)
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(largeBmp)
                    .setSummaryText(text)
            )
        }

        nm.notify(NOTIF_BASE_ID + (product.id.hashCode() and 0x0FFF), builder.build())
    }

    companion object {
        const val CHANNEL_ID = "price_alerts_high"
        private const val NOTIF_BASE_ID = 5200
    }
}
