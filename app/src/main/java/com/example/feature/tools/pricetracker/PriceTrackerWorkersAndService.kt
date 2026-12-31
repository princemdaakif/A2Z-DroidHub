package com.example.feature.tools.pricetracker

import android.app.Notification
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
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.local.PreferencesRepository
import com.example.data.local.PricePointEntity
import com.example.data.local.PriceTrackerDao
import com.example.data.local.TrackedProductEntity
import com.example.feature.home.widget.WidgetRefreshWorker
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@HiltWorker
class PriceTrackerWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val dao: PriceTrackerDao,
    private val prefs: PreferencesRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = prefs.settingsFlow.first()
        if (settings.offlineModeEnabled) return Result.success()
        val products = dao.getProducts().filterNot { it.isPaused }
        if (products.isEmpty()) return Result.success()

        val router = PriceProviderRouter(applicationContext)
        val notifier = PriceAlertNotificationManager(applicationContext)
        val now = System.currentTimeMillis()
        var checkedAny = false

        for (product in products) {
            if (product.nextRetryAfterMs > now) continue
            val extra = PriceProductExtrasStore.get(applicationContext, product.id)
            if (extra.customCheckMinutes > 0 && product.lastCheckedMs > 0L) {
                val minGapMs = extra.customCheckMinutes.coerceAtLeast(15) * 60_000L
                if (now - product.lastCheckedMs < minGapMs) continue
            }
            checkedAny = true
            refreshSingleProduct(
                context = applicationContext,
                dao = dao,
                router = router,
                notifier = notifier,
                product = product,
                alertsEnabled = settings.priceAlertsEnabled,
                notifyOnTarget = settings.priceNotifyOnTargetReached,
                notifyOnSignificant = settings.priceNotifyOnSignificantDrop,
                globalSignificantPct = settings.priceSignificantDropPct,
                backInStockAlertsEnabled = settings.priceBackInStockAlertsEnabled,
                quietHoursEnabled = settings.priceQuietHoursEnabled,
                quietStartHour = settings.priceQuietStartHour,
                quietEndHour = settings.priceQuietEndHour,
                allowWebViewFallback = settings.priceAutoWebViewFallback,
                forceRefresh = true
            )
        }
        if (checkedAny) {
            WidgetRefreshWorker.triggerImmediate(applicationContext)
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_PERIODIC_WORK = "droidhub_price_tracker_periodic"

        fun schedule(workManager: WorkManager, intervalMinutes: Int, wifiOnly: Boolean = false) {
            val safeInterval = intervalMinutes.coerceAtLeast(15).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<PriceTrackerWorker>(safeInterval, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun schedulePeriodic(context: Context, intervalMinutes: Int, wifiOnly: Boolean) {
            schedule(WorkManager.getInstance(context), intervalMinutes, wifiOnly)
        }

        fun cancel(workManager: WorkManager) {
            workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
        }

        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<PriceTrackerWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }

        suspend fun refreshSingleProduct(
            context: Context,
            dao: PriceTrackerDao,
            router: PriceProviderRouter,
            notifier: PriceAlertNotificationManager,
            product: TrackedProductEntity,
            alertsEnabled: Boolean,
            notifyOnTarget: Boolean = true,
            notifyOnSignificant: Boolean = true,
            globalSignificantPct: Int = 10,
            backInStockAlertsEnabled: Boolean = true,
            quietHoursEnabled: Boolean = false,
            quietStartHour: Int = 23,
            quietEndHour: Int = 7,
            allowWebViewFallback: Boolean = true,
            forceRefresh: Boolean = false
        ): TrackedProductEntity {
            val now = System.currentTimeMillis()
            val extra = PriceProductExtrasStore.get(context, product.id)
            val meta = runCatching {
                router.resolveAndFetch(
                    rawInput = product.resolvedUrl.ifBlank { product.url },
                    previousKnownPrice = product.currentPrice,
                    allowWebViewFallback = allowWebViewFallback,
                    forceRefresh = forceRefresh,
                    customCssSelector = extra.customCssSelector,
                    watchTextEnabled = extra.watchTextEnabled
                )
            }.getOrNull()

            if (meta == null || (meta.price == null && meta.observedText.isBlank() && meta.inStock == product.inStock)) {
                val failures = product.consecutiveFailures + 1
                val backoff = PriceParsingAndAlertRules.computeBackoffMs(failures)
                val failed = product.copy(
                    lastCheckedMs = now,
                    consecutiveFailures = failures,
                    nextRetryAfterMs = now + backoff,
                    statusMessage = meta?.statusMessage ?: "Price unavailable · retry later"
                )
                dao.upsertProduct(failed)
                return failed
            }

            // Smart anti-false-alarm verification guard on sharp drops (>60%) or spikes (>200%)
            val verification = if (meta.price != null) {
                SmartPriceVerifier.evaluatePriceReading(
                    previousPrice = product.currentPrice,
                    candidatePrice = meta.price,
                    pendingVerifyPrice = extra.pendingVerifyPrice,
                    smartGuardEnabled = extra.smartVerifyGuard
                )
            } else {
                PriceVerificationOutcome(
                    decision = PriceVerificationDecision.CONFIRMED,
                    nextPendingPrice = null,
                    reason = "No price update"
                )
            }

            val acceptedPrice = if (meta.price != null && verification.decision == PriceVerificationDecision.CONFIRMED) {
                meta.price
            } else {
                product.currentPrice
            }

            val textOutcome = SmartPriceVerifier.evaluateCustomTextChange(
                previousText = extra.lastObservedText,
                currentText = meta.observedText,
                watchEnabled = extra.watchTextEnabled,
                keyword = extra.watchTextContains
            )

            val newPrice = acceptedPrice
            val oldPrice = product.currentPrice
            val priceChanged = newPrice != null && (oldPrice == null || abs(oldPrice - newPrice) >= 0.5)
            val stockReturned = !product.inStock && meta.inStock
            val wentOutOfStock = product.inStock && !meta.inStock

            val evaluation = if (verification.decision == PriceVerificationDecision.NEEDS_REVERIFY) {
                PriceAlertEvaluation(shouldNotify = false, reason = verification.reason)
            } else {
                PriceParsingAndAlertRules.evaluateAlert(
                    product = product,
                    newPrice = newPrice,
                    alertsEnabled = alertsEnabled,
                    notifyOnTarget = notifyOnTarget,
                    notifyOnSignificantDrop = notifyOnSignificant,
                    globalSignificantDropPct = globalSignificantPct,
                    newInStock = meta.inStock,
                    backInStockAlertsEnabled = backInStockAlertsEnabled,
                    productBackInStockEnabled = extra.backInStockAlert,
                    productPriceIncreaseEnabled = extra.priceIncreaseAlert
                )
            }

            val updatedLow = when {
                newPrice == null -> product.lowestPrice
                product.lowestPrice == null -> newPrice
                else -> minOf(product.lowestPrice, newPrice)
            }
            val updatedHigh = when {
                newPrice == null -> product.highestPrice
                product.highestPrice == null -> newPrice
                else -> maxOf(product.highestPrice, newPrice)
            }
            val mergedOffersJson = if (meta.offers.isNotEmpty()) {
                PriceDiscountEngine.toJson(meta.offers)
            } else {
                product.offersJson
            }

            val updated = product.copy(
                resolvedUrl = meta.canonicalUrl.ifBlank { meta.resolvedUrl.ifBlank { product.resolvedUrl } },
                platform = if (meta.platform != ShoppingPlatform.OTHER) meta.platform.name else product.platform,
                title = meta.title.ifBlank { product.title },
                imageUrl = meta.imageUrl ?: product.imageUrl,
                currencySymbol = meta.currencySymbol.ifBlank { product.currencySymbol },
                previousPrice = if (priceChanged) oldPrice else product.previousPrice,
                currentPrice = newPrice,
                originalPrice = meta.originalPrice ?: product.originalPrice,
                lowestPrice = updatedLow,
                highestPrice = updatedHigh,
                lastNotifiedPrice = if (evaluation.shouldNotify && !evaluation.isBackInStock && newPrice != null) newPrice else product.lastNotifiedPrice,
                lastCheckedMs = now,
                consecutiveFailures = 0,
                nextRetryAfterMs = 0L,
                statusMessage = when {
                    verification.decision == PriceVerificationDecision.NEEDS_REVERIFY -> verification.reason
                    textOutcome.triggered -> if (textOutcome.matchedKeyword.isNotBlank()) "Text matched: \"${textOutcome.matchedKeyword}\"" else "Watched text changed"
                    evaluation.shouldNotify -> evaluation.reason
                    wentOutOfStock -> "Out of stock"
                    else -> meta.statusMessage
                },
                inStock = meta.inStock,
                detailsText = meta.detailsText.ifBlank { product.detailsText },
                offersJson = mergedOffersJson,
                lastAlertAtMs = if (evaluation.shouldNotify || textOutcome.triggered) now else product.lastAlertAtMs,
                lastAlertReason = when {
                    evaluation.shouldNotify -> evaluation.reason
                    textOutcome.triggered -> "Text watch triggered"
                    else -> product.lastAlertReason
                }
            )
            dao.upsertProduct(updated)

            PriceProductExtrasStore.update(context, product.id) { current ->
                current.copy(
                    confidenceLabel = when {
                        verification.decision == PriceVerificationDecision.NEEDS_REVERIFY -> "Awaiting Check"
                        verification.decision == PriceVerificationDecision.CONFIRMED && meta.price != null -> "Verified"
                        else -> meta.confidenceLabel
                    },
                    canonicalKey = meta.canonicalKey.ifBlank { current.canonicalKey },
                    pendingVerifyPrice = verification.nextPendingPrice,
                    lastObservedText = meta.observedText.ifBlank { current.lastObservedText }
                )
            }

            if (newPrice != null && verification.decision == PriceVerificationDecision.CONFIRMED) {
                val existing = dao.getPricePoints(product.id)
                val lastPoint = existing.lastOrNull()
                val shouldInsertPoint = lastPoint == null ||
                    abs(lastPoint.price - newPrice) >= 0.5 ||
                    (now - lastPoint.timestampMs) >= 30L * 60_000L ||
                    evaluation.shouldNotify ||
                    stockReturned ||
                    wentOutOfStock

                if (shouldInsertPoint) {
                    val eventNote = when {
                        evaluation.isBackInStock || stockReturned -> "Back in stock"
                        wentOutOfStock -> "Out of stock"
                        evaluation.shouldNotify -> evaluation.reason
                        oldPrice != null && newPrice < oldPrice - 0.5 -> "Dropped from ₹${oldPrice.toInt()} → ₹${newPrice.toInt()}"
                        oldPrice != null && newPrice > oldPrice + 0.5 -> "Increased from ₹${oldPrice.toInt()} → ₹${newPrice.toInt()}"
                        else -> "Checked (${meta.confidenceLabel})"
                    }
                    dao.insertPricePoint(
                        PricePointEntity(
                            productId = product.id,
                            price = newPrice,
                            timestampMs = now,
                            source = meta.source,
                            note = eventNote,
                            isAlertTriggered = evaluation.shouldNotify
                        )
                    )
                }
            }

            if (evaluation.shouldNotify) {
                when {
                    evaluation.isBackInStock -> notifier.notifyBackInStock(
                        product = updated,
                        currentPrice = newPrice,
                        quietHoursEnabled = quietHoursEnabled,
                        quietStartHour = quietStartHour,
                        quietEndHour = quietEndHour
                    )
                    evaluation.isPriceIncrease && oldPrice != null && newPrice != null -> notifier.notifyPriceIncrease(
                        product = updated,
                        oldPrice = oldPrice,
                        newPrice = newPrice,
                        quietHoursEnabled = quietHoursEnabled,
                        quietStartHour = quietStartHour,
                        quietEndHour = quietEndHour
                    )
                    newPrice != null -> notifier.notifyPriceDrop(
                        product = updated,
                        oldPrice = oldPrice,
                        newPrice = newPrice,
                        reason = evaluation.reason,
                        quietHoursEnabled = quietHoursEnabled,
                        quietStartHour = quietStartHour,
                        quietEndHour = quietEndHour
                    )
                }
            }

            if (alertsEnabled && textOutcome.triggered) {
                notifier.notifyCustomTextChanged(
                    product = updated,
                    matchedKeyword = textOutcome.matchedKeyword,
                    snippet = textOutcome.snippet,
                    quietHoursEnabled = quietHoursEnabled,
                    quietStartHour = quietStartHour,
                    quietEndHour = quietEndHour
                )
            }
            return updated
        }
    }
}

class LivePriceMonitorService : Service() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface LivePriceEntryPoint {
        fun priceTrackerDao(): PriceTrackerDao
        fun preferencesRepository(): PreferencesRepository
    }

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private var monitorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
            }
            stopSelf()
            return START_NOT_STICKY
        }
        val notifier = PriceAlertNotificationManager(applicationContext)
        notifier.ensureChannels()
        val notif = buildNotification("Monitoring top 5 tracked items (every 1 min)")
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            true
        }.getOrDefault(false)
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        startMonitorLoop()
        return START_STICKY
    }

    private fun startMonitorLoop() {
        if (monitorJob?.isActive == true) return
        monitorJob = scope.launch {
            val ep = EntryPointAccessors.fromApplication(applicationContext, LivePriceEntryPoint::class.java)
            val dao = ep.priceTrackerDao()
            val prefs = ep.preferencesRepository()
            val router = PriceProviderRouter(applicationContext)
            val notifier = PriceAlertNotificationManager(applicationContext)

            while (isActive) {
                val settings = prefs.settingsFlow.first()
                if (!settings.priceLiveModeEnabled || settings.offlineModeEnabled) {
                    stopSelf()
                    break
                }
                val topProducts = dao.getProducts()
                    .filterNot { it.isPaused }
                    .sortedWith(
                        compareByDescending<TrackedProductEntity> { it.isWatchlisted }
                            .thenBy { it.lastCheckedMs }
                    )
                    .take(5)
                if (topProducts.isNotEmpty()) {
                    topProducts.forEach { product ->
                        runCatching {
                            PriceTrackerWorker.refreshSingleProduct(
                                context = applicationContext,
                                dao = dao,
                                router = router,
                                notifier = notifier,
                                product = product,
                                alertsEnabled = settings.priceAlertsEnabled,
                                notifyOnTarget = settings.priceNotifyOnTargetReached,
                                notifyOnSignificant = settings.priceNotifyOnSignificantDrop,
                                globalSignificantPct = settings.priceSignificantDropPct,
                                backInStockAlertsEnabled = settings.priceBackInStockAlertsEnabled,
                                quietHoursEnabled = settings.priceQuietHoursEnabled,
                                quietStartHour = settings.priceQuietStartHour,
                                quietEndHour = settings.priceQuietEndHour,
                                allowWebViewFallback = settings.priceAutoWebViewFallback,
                                forceRefresh = true
                            )
                        }
                    }
                    WidgetRefreshWorker.triggerImmediate(applicationContext)
                }
                delay(60_000L)
            }
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_ROUTE, "tool/price_tracker")
        }
        val openPi = PendingIntent.getActivity(
            this, 8701, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, LivePriceMonitorService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this, 8702, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, PriceAlertNotificationManager.CHANNEL_LIVE_MONITOR)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("A2Z Price Tracker · Live Mode")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(0, "Stop", stopPi)
            .build()
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIF_ID = 8700
        private const val ACTION_STOP = "com.example.pricetracker.STOP_LIVE"

        fun start(context: Context) {
            val intent = Intent(context, LivePriceMonitorService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, LivePriceMonitorService::class.java))
            }
        }
    }
}
