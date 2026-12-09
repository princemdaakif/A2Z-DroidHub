package com.example.feature.tools.wallpapers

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
import com.example.data.local.WallpaperEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WallpaperNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val nm: NotificationManager
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Daily Wallpapers",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Daily new 4K & AMOLED wallpaper highlights from Wallpaper Studio"
            }
            nm.createNotificationChannel(channel)
        }
    }

    suspend fun notifyDailyWallpaper(wallpaper: WallpaperEntity, totalNewCount: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        ensureChannel()

        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_START_ROUTE, "tool/wallpapers_hub?wallpaperId=${wallpaper.id}")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            NOTIF_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val previewBmp: Bitmap? = withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url(wallpaper.thumbUrl)
                    .header("User-Agent", "A2Z-DroidHub/2.0")
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null
                    else resp.body?.bytes()?.let { bytes ->
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                }
            }.getOrNull()
        }

        val qualityLabel = WallpaperParsingAndValidation.qualityBadgeLabel(wallpaper.qualityTier)
        val title = "Daily Wallpaper · $qualityLabel ${wallpaper.category}"
        val text = if (totalNewCount > 1) {
            "${wallpaper.title} + ${totalNewCount - 1} more new backgrounds ready"
        } else {
            wallpaper.title
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)

        if (previewBmp != null) {
            builder.setLargeIcon(previewBmp)
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(previewBmp)
                    .setSummaryText(text)
            )
        }

        nm.notify(NOTIF_ID, builder.build())
    }

    companion object {
        const val CHANNEL_ID = "wallpapers_daily_channel"
        private const val NOTIF_ID = 6401
    }
}
