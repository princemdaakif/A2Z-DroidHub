package com.example.feature.tools.pricetracker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.local.PreferencesRepository
import com.example.data.local.PricePointEntity
import com.example.data.local.PriceTrackerDao
import com.example.feature.home.widget.WidgetRefreshWorker
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltWorker
class PriceTrackerWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val dao: PriceTrackerDao,
    private val preferencesRepository: PreferencesRepository,
    private val router: PriceFetcherRouter,
    private val alertManager: PriceAlertNotificationManager
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val settings = preferencesRepository.getSnapshot()
        if (settings.offlineModeEnabled) return Result.success()

        val now = System.currentTimeMillis()
        val products = dao.getProducts()
        if (products.isEmpty()) return Result.success()

        products.forEach { product ->
            if (product.isPaused || product.nextRetryAfterMs > now) return@forEach
            val res = router.resolveAndFetch(product.resolvedUrl.ifBlank { product.url })
            val meta = res.getOrNull()
            if (meta?.price != null) {
                val newPrice = meta.price
                val oldPrice = product.currentPrice
                val decision = PriceParsingAndAlertRules.evaluateAlert(
                    product = product,
                    newPrice = newPrice,
                    alertsEnabled = settings.priceAlertsEnabled,
                    notifyOnTargetReached = settings.priceNotifyOnTargetReached,
                    notifyOnSignificantDrop = settings.priceNotifyOnSignificantDrop,
                    globalSignificantPct = settings.priceSignificantDropPct
                )
                if (decision.shouldNotify && oldPrice != null) {
                    alertManager.notifyPriceDrop(product, oldPrice, newPrice, decision.reason)
                }
                val nextLow = listOfNotNull(product.lowestPrice, newPrice).minOrNull()
                val nextHigh = listOfNotNull(product.highestPrice, newPrice).maxOrNull()
                val noteText = when {
                    decision.shouldNotify -> decision.reason
                    oldPrice != null && newPrice < oldPrice -> "Dropped -${PriceParsingAndAlertRules.computeDropPercent(oldPrice, newPrice)}%"
                    oldPrice != null && newPrice > oldPrice -> "Increased"
                    else -> "Checked"
                }
                dao.upsertProduct(
                    product.copy(
                        title = meta.title.ifBlank { product.title },
                        imageUrl = meta.imageUrl ?: product.imageUrl,
                        currencySymbol = meta.currencySymbol,
                        detailsText = meta.detailsText.ifBlank { product.detailsText },
                        previousPrice = if (oldPrice != null && oldPrice != newPrice) oldPrice else product.previousPrice,
                        currentPrice = newPrice,
                        originalPrice = meta.originalPrice ?: product.originalPrice,
                        lowestPrice = nextLow,
                        highestPrice = nextHigh,
                        offersJson = if (meta.offers.isNotEmpty()) {
                            PriceDiscountEngine.serializeOffers(meta.offers)
                        } else {
                            product.offersJson
                        },
                        lastNotifiedPrice = if (decision.shouldNotify) newPrice else product.lastNotifiedPrice,
                        lastAlertAtMs = if (decision.shouldNotify) now else product.lastAlertAtMs,
                        lastAlertReason = if (decision.shouldNotify) decision.reason else product.lastAlertReason,
                        lastCheckedMs = now,
                        consecutiveFailures = 0,
                        nextRetryAfterMs = 0L,
                        statusMessage = "",
                        inStock = meta.inStock
                    )
                )
                dao.insertPricePoint(
                    PricePointEntity(
                        productId = product.id,
                        price = newPrice,
                        timestampMs = now,
                        source = meta.sourceMethod,
                        note = noteText,
                        isAlertTriggered = decision.shouldNotify
                    )
                )
            } else {
                val failures = product.consecutiveFailures + 1
                val delayMs = PriceParsingAndAlertRules.computeBackoffDelayMs(failures)
                dao.upsertProduct(
                    product.copy(
                        lastCheckedMs = now,
                        consecutiveFailures = failures,
                        nextRetryAfterMs = now + delayMs,
                        statusMessage = "Price unavailable"
                    )
                )
            }
        }
        WidgetRefreshWorker.updateAllWidgets(applicationContext)
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "droidhub_price_tracker_periodic"

        fun schedule(workManager: WorkManager, intervalMinutes: Int, wifiOnly: Boolean = false) {
            val clampedMin = intervalMinutes.coerceAtLeast(15).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<PriceTrackerWorker>(clampedMin, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun cancel(workManager: WorkManager) {
            workManager.cancelUniqueWork(WORK_NAME)
        }
    }
}

@AndroidEntryPoint
class PriceTrackerLiveService : Service() {

    @Inject lateinit var dao: PriceTrackerDao
    @Inject lateinit var preferencesRepository: PreferencesRepository
    @Inject lateinit var router: PriceFetcherRouter
    @Inject lateinit var alertManager: PriceAlertNotificationManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForeground()
        if (loopJob == null) {
            loopJob = scope.launch {
                while (isActive) {
                    val s = preferencesRepository.getSnapshot()
                    if (!s.priceLiveModeEnabled || s.offlineModeEnabled) {
                        stopSelf()
                        break
                    }
                    runLivePass(s)
                    delay(60_000L)
                }
            }
        }
        return START_STICKY
    }

    private suspend fun runLivePass(settings: com.example.data.local.UserSettings) {
        val now = System.currentTimeMillis()
        // Enforces 5-product ceiling for battery safety in 1-minute Live Mode & skips paused items
        val products = dao.getProducts().filterNot { it.isPaused }.take(MAX_LIVE_PRODUCTS)
        products.forEach { product ->
            val meta = router.resolveAndFetch(product.resolvedUrl.ifBlank { product.url }).getOrNull() ?: return@forEach
            val newPrice = meta.price ?: return@forEach
            val oldPrice = product.currentPrice
            val decision = PriceParsingAndAlertRules.evaluateAlert(
                product = product,
                newPrice = newPrice,
                alertsEnabled = settings.priceAlertsEnabled,
                notifyOnTargetReached = settings.priceNotifyOnTargetReached,
                notifyOnSignificantDrop = settings.priceNotifyOnSignificantDrop,
                globalSignificantPct = settings.priceSignificantDropPct
            )
            if (decision.shouldNotify && oldPrice != null) {
                alertManager.notifyPriceDrop(product, oldPrice, newPrice, decision.reason)
            }
            val noteText = when {
                decision.shouldNotify -> decision.reason
                oldPrice != null && newPrice < oldPrice -> "Dropped -${PriceParsingAndAlertRules.computeDropPercent(oldPrice, newPrice)}%"
                else -> "Live check"
            }
            dao.upsertProduct(
                product.copy(
                    previousPrice = if (oldPrice != null && oldPrice != newPrice) oldPrice else product.previousPrice,
                    currentPrice = newPrice,
                    originalPrice = meta.originalPrice ?: product.originalPrice,
                    lowestPrice = listOfNotNull(product.lowestPrice, newPrice).minOrNull(),
                    highestPrice = listOfNotNull(product.highestPrice, newPrice).maxOrNull(),
                    offersJson = if (meta.offers.isNotEmpty()) {
                        PriceDiscountEngine.serializeOffers(meta.offers)
                    } else {
                        product.offersJson
                    },
                    lastNotifiedPrice = if (decision.shouldNotify) newPrice else product.lastNotifiedPrice,
                    lastAlertAtMs = if (decision.shouldNotify) now else product.lastAlertAtMs,
                    lastAlertReason = if (decision.shouldNotify) decision.reason else product.lastAlertReason,
                    lastCheckedMs = now,
                    consecutiveFailures = 0,
                    nextRetryAfterMs = 0L,
                    statusMessage = "",
                    inStock = meta.inStock
                )
            )
            dao.insertPricePoint(
                PricePointEntity(
                    productId = product.id,
                    price = newPrice,
                    timestampMs = now,
                    source = "LIVE_CHECK",
                    note = noteText,
                    isAlertTriggered = decision.shouldNotify
                )
            )
        }
        WidgetRefreshWorker.updateAllWidgets(applicationContext)
    }

    private fun startAsForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(LIVE_CHANNEL_ID, "Live Price Monitor", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val stopIntent = Intent(this, PriceTrackerLiveService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_START_ROUTE, "tool/price_tracker")
        }
        val openPi = PendingIntent.getActivity(
            this, 2, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, LIVE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Live Price Mode active (every 1 min)")
            .setContentText("Monitoring up to 5 products. Stop when finished to save battery.")
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(0, "Stop", stopPi)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(LIVE_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(LIVE_NOTIF_ID, notif)
        }
    }

    override fun onDestroy() {
        loopJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val MAX_LIVE_PRODUCTS = 5
        private const val LIVE_CHANNEL_ID = "price_tracker_live"
        private const val LIVE_NOTIF_ID = 5299
        const val ACTION_STOP = "com.example.PRICE_LIVE_STOP"

        fun start(context: Context) {
            val intent = Intent(context, PriceTrackerLiveService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PriceTrackerLiveService::class.java))
        }
    }
}
