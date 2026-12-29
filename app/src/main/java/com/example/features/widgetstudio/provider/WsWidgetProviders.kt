package com.example.features.widgetstudio.provider

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.features.widgetstudio.data.WidgetDataCollector
import com.example.features.widgetstudio.data.WidgetStudioStore
import com.example.features.widgetstudio.model.WsDesignStyle
import com.example.features.widgetstudio.model.WsWidgetAction
import com.example.features.widgetstudio.model.WsWidgetConfig
import com.example.features.widgetstudio.model.WsWidgetKind
import com.example.features.widgetstudio.render.WidgetCanvasRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object WsWidgetUpdater {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun providerClassFor(kind: WsWidgetKind): Class<out WsBaseWidgetProvider> = when (kind) {
        WsWidgetKind.CLOCK -> WsClockWidgetProvider::class.java
        WsWidgetKind.BATTERY -> WsBatteryWidgetProvider::class.java
        WsWidgetKind.TEMPERATURE -> WsTempWidgetProvider::class.java
        WsWidgetKind.RAM -> WsRamWidgetProvider::class.java
        WsWidgetKind.STORAGE -> WsStorageWidgetProvider::class.java
        WsWidgetKind.NETWORK -> WsNetworkWidgetProvider::class.java
        WsWidgetKind.DEVICE_INFO -> WsDeviceWidgetProvider::class.java
        WsWidgetKind.DASHBOARD -> WsDashboardWidgetProvider::class.java
    }

    fun kindForProvider(provider: Class<*>): WsWidgetKind = when (provider) {
        WsClockWidgetProvider::class.java -> WsWidgetKind.CLOCK
        WsBatteryWidgetProvider::class.java -> WsWidgetKind.BATTERY
        WsTempWidgetProvider::class.java -> WsWidgetKind.TEMPERATURE
        WsRamWidgetProvider::class.java -> WsWidgetKind.RAM
        WsStorageWidgetProvider::class.java -> WsWidgetKind.STORAGE
        WsNetworkWidgetProvider::class.java -> WsWidgetKind.NETWORK
        WsDeviceWidgetProvider::class.java -> WsWidgetKind.DEVICE_INFO
        else -> WsWidgetKind.DASHBOARD
    }

    fun allProviderClasses(): List<Class<out WsBaseWidgetProvider>> = listOf(
        WsClockWidgetProvider::class.java,
        WsBatteryWidgetProvider::class.java,
        WsTempWidgetProvider::class.java,
        WsRamWidgetProvider::class.java,
        WsStorageWidgetProvider::class.java,
        WsNetworkWidgetProvider::class.java,
        WsDeviceWidgetProvider::class.java,
        WsDashboardWidgetProvider::class.java
    )

    fun updateSingleAsync(context: Context, appWidgetId: Int, fallbackKind: WsWidgetKind) {
        scope.launch {
            updateSingleBlocking(context.applicationContext, appWidgetId, fallbackKind)
        }
    }

    suspend fun updateSingleBlocking(
        context: Context,
        appWidgetId: Int,
        fallbackKind: WsWidgetKind,
        overrideConfig: WsWidgetConfig? = null
    ) {
        val manager = AppWidgetManager.getInstance(context)
        val store = WidgetStudioStore(context)
        val config = overrideConfig ?: store.getWidgetConfig(appWidgetId) ?: WsWidgetConfig(
            id = "ws_default_$appWidgetId",
            title = fallbackKind.title,
            kind = fallbackKind,
            style = WsDesignStyle.COLOR_OS
        )
        val collector = WidgetDataCollector(context)
        val snapshot = collector.collect(includeWeather = config.enableWeatherLookup, store = store)
        val options = runCatching { manager.getAppWidgetOptions(appWidgetId) }.getOrNull()
        val effectiveWidthDp = resolveEffectiveWidthDp(options, config)
        val showBar = config.showActionBar && config.enabledActions.isNotEmpty() && effectiveWidthDp >= 140
        val (widthPx, heightPx) = resolveBitmapSizePx(context, options, config, reserveBarDp = if (showBar) 54 else 0)

        val useHybridTextClock = config.kind == WsWidgetKind.CLOCK && !config.useAnalogClock
        val bitmap = WidgetCanvasRenderer.render(
            context = context,
            config = config,
            snapshot = snapshot,
            widthPx = widthPx,
            heightPx = heightPx,
            omitLiveClockText = useHybridTextClock
        )

        val views = RemoteViews(
            context.packageName,
            if (useHybridTextClock) R.layout.ws_widget_clock_root else R.layout.ws_widget_root
        )
        views.setImageViewBitmap(R.id.ws_widget_image, bitmap)

        if (useHybridTextClock) {
            val pal = WidgetCanvasRenderer.resolvePalette(context, config)
            views.setTextColor(R.id.ws_live_clock, pal.textPrimary)
            val sp = (34f * config.fontSizeScale).coerceIn(22f, 52f)
            views.setTextViewTextSize(R.id.ws_live_clock, TypedValue.COMPLEX_UNIT_SP, sp)
        }

        // Bind interactive home-screen quick action bar (Refresh, Torch, Wi-Fi, Media)
        if (showBar) {
            val torchOn = store.loadTorchOn()
            views.setViewVisibility(R.id.ws_action_bar, View.VISIBLE)
            bindActionBar(context, views, appWidgetId, config, torchOn)
        } else {
            views.setViewVisibility(R.id.ws_action_bar, View.GONE)
        }

        // Tap action on main canvas opens the relevant existing screen in A2Z DroidHub via EXTRA_START_ROUTE
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_START_ROUTE, config.tapRoute.ifBlank { config.kind.defaultRoute })
        }
        val pi = PendingIntent.getActivity(
            context,
            appWidgetId + 40_000,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.ws_widget_container, pi)

        runCatching {
            manager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun bindActionBar(
        context: Context,
        views: RemoteViews,
        appWidgetId: Int,
        config: WsWidgetConfig,
        torchOn: Boolean
    ) {
        val mapping = listOf(
            Triple(WsWidgetAction.REFRESH, R.id.ws_btn_refresh, 60_000),
            Triple(WsWidgetAction.TORCH, R.id.ws_btn_torch, 62_000),
            Triple(WsWidgetAction.WIFI, R.id.ws_btn_wifi, 64_000),
            Triple(WsWidgetAction.MEDIA_PREV, R.id.ws_btn_prev, 66_000),
            Triple(WsWidgetAction.MEDIA_PLAY_PAUSE, R.id.ws_btn_play_pause, 68_000),
            Triple(WsWidgetAction.MEDIA_NEXT, R.id.ws_btn_next, 70_000)
        )
        mapping.forEach { (action, viewId, reqBase) ->
            val enabled = action in config.enabledActions
            views.setViewVisibility(viewId, if (enabled) View.VISIBLE else View.GONE)
            if (!enabled) return@forEach

            if (action == WsWidgetAction.TORCH) {
                views.setInt(
                    viewId,
                    "setBackgroundResource",
                    if (torchOn) R.drawable.ws_action_btn_active_bg else android.R.color.transparent
                )
            }

            val pendingIntent = if (action == WsWidgetAction.WIFI) {
                // Launch Android Wi-Fi quick panel directly to comply with background activity launch rules
                PendingIntent.getActivity(
                    context,
                    appWidgetId + reqBase,
                    WsWidgetActionReceiver.wifiPanelIntent(),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                val broadcast = Intent(context, WsWidgetActionReceiver::class.java).apply {
                    this.action = WsWidgetActionReceiver.intentActionFor(action)
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    putExtra(WsWidgetActionReceiver.EXTRA_WIDGET_KIND, config.kind.name)
                }
                PendingIntent.getBroadcast(
                    context,
                    appWidgetId + reqBase,
                    broadcast,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            views.setOnClickPendingIntent(viewId, pendingIntent)
        }
    }

    suspend fun refreshAllInstalledWidgets(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        var minInterval = 30
        val store = WidgetStudioStore(context)
        var anyInstalled = false
        allProviderClasses().forEach { cls ->
            val kind = kindForProvider(cls)
            val ids = runCatching { manager.getAppWidgetIds(ComponentName(context, cls)) }.getOrDefault(IntArray(0))
            if (ids.isNotEmpty()) anyInstalled = true
            ids.forEach { id ->
                val cfg = store.getWidgetConfig(id)
                if (cfg != null) minInterval = minOf(minInterval, cfg.refreshMinutes)
                updateSingleBlocking(context, id, kind, cfg)
            }
        }
        if (anyInstalled) {
            WsWidgetUpdateWorker.schedule(context, minInterval)
        } else {
            WsWidgetUpdateWorker.cancel(context)
        }
    }

    fun requestPin(context: Context, config: WsWidgetConfig): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(context, providerClassFor(config.kind))
        val successIntent = Intent(context, WsPinSuccessReceiver::class.java).apply {
            action = WsPinSuccessReceiver.ACTION_PIN_SUCCESS
            putExtra(WsPinSuccessReceiver.EXTRA_CONFIG_JSON, WidgetStudioStore.encodeConfig(config).toString())
        }
        val callback = PendingIntent.getBroadcast(
            context,
            (config.id.hashCode() and 0x7FFF) + 50_000,
            successIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        return runCatching {
            manager.requestPinAppWidget(provider, null, callback)
        }.getOrDefault(false)
    }

    private fun resolveEffectiveWidthDp(options: Bundle?, config: WsWidgetConfig): Int {
        val minW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        return if (minW > 40) minW else config.size.widthDp
    }

    private fun resolveBitmapSizePx(
        context: Context,
        options: Bundle?,
        config: WsWidgetConfig,
        reserveBarDp: Int = 0
    ): Pair<Int, Int> {
        val density = context.resources.displayMetrics.density.coerceAtLeast(1.5f)
        val widthDp = resolveEffectiveWidthDp(options, config)
        val maxH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
        val heightDp = ((if (maxH > 40) maxH else config.size.heightDp) - reserveBarDp).coerceAtLeast(72)
        val rawW = (widthDp * density).toInt()
        val rawH = (heightDp * density).toInt()
        // Keep bitmap memory safe under Binder RemoteViews transaction limit
        val maxEdge = 960
        val scale = minOf(1f, maxEdge.toFloat() / maxOf(rawW, rawH).coerceAtLeast(1))
        return (rawW * scale).toInt().coerceIn(220, maxEdge) to (rawH * scale).toInt().coerceIn(120, maxEdge)
    }
}

abstract class WsBaseWidgetProvider(private val kind: WsWidgetKind) : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                appWidgetIds.forEach { id ->
                    WsWidgetUpdater.updateSingleBlocking(context.applicationContext, id, kind)
                }
                WsWidgetUpdateWorker.schedule(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        WsWidgetUpdater.updateSingleAsync(context, appWidgetId, kind)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val store = WidgetStudioStore(context.applicationContext)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            appWidgetIds.forEach { store.removeWidgetConfig(it) }
        }
    }

    override fun onDisabled(context: Context) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            WsWidgetUpdater.refreshAllInstalledWidgets(context.applicationContext)
        }
    }
}

class WsClockWidgetProvider : WsBaseWidgetProvider(WsWidgetKind.CLOCK)
class WsBatteryWidgetProvider : WsBaseWidgetProvider(WsWidgetKind.BATTERY)
class WsTempWidgetProvider : WsBaseWidgetProvider(WsWidgetKind.TEMPERATURE)
class WsRamWidgetProvider : WsBaseWidgetProvider(WsWidgetKind.RAM)
class WsStorageWidgetProvider : WsBaseWidgetProvider(WsWidgetKind.STORAGE)
class WsNetworkWidgetProvider : WsBaseWidgetProvider(WsWidgetKind.NETWORK)
class WsDeviceWidgetProvider : WsBaseWidgetProvider(WsWidgetKind.DEVICE_INFO)
class WsDashboardWidgetProvider : WsBaseWidgetProvider(WsWidgetKind.DASHBOARD)
