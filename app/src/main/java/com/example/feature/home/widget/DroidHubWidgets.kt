package com.example.feature.home.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.WidgetConfigEntity
import com.example.feature.home.formatBytes
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.Locale
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetHiltEntryPoint {
    fun database(): AppDatabase
    fun preferences(): PreferencesRepository
}

/**
 * Single responsive Glance widget engine driven by WidgetRegistry.
 * Supports Small (2x2), Medium (4x2), and Large (4x4) sizes plus v2.0 styles:
 * Transparent (0-100%), Glass, Solid, Outline, and Dynamic Color.
 */
open class DroidHubResponsiveWidget(
    private val widgetTypeId: String
) : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            WidgetSizeTier.SMALL.size,
            WidgetSizeTier.MEDIUM.size,
            WidgetSizeTier.LARGE.size
        )
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, WidgetHiltEntryPoint::class.java)
        }.getOrNull()
        val db = entryPoint?.database()
        val appWidgetId = runCatching {
            GlanceAppWidgetManager(context).getAppWidgetId(id)
        }.getOrDefault(-1)

        val savedConfig = if (db != null && appWidgetId >= 0) {
            runCatching { db.widgetConfigDao().getByWidgetId(appWidgetId) }.getOrNull()
        } else null

        val prefs = context.getSharedPreferences("widget_style_defaults", Context.MODE_PRIVATE)
        val effectiveConfig = savedConfig ?: WidgetConfigEntity(
            appWidgetId = appWidgetId,
            widgetTypeId = widgetTypeId,
            refreshMinutes = prefs.getInt("refresh_$widgetTypeId", 30),
            stylePreset = prefs.getString("preset_$widgetTypeId", "SOLID") ?: "SOLID",
            transparencyPct = prefs.getInt("alpha_$widgetTypeId", 35),
            textColorMode = prefs.getString("text_$widgetTypeId", "AUTO") ?: "AUTO",
            cornerRadiusDp = prefs.getInt("radius_$widgetTypeId", 20)
        )
        val snapshot = WidgetRegistry.collectSnapshot(context, db, entryPoint?.preferences())
        val def = WidgetRegistry.findById(widgetTypeId)

        provideContent {
            GlanceTheme {
                ResponsiveWidgetHost(
                    context = context,
                    definition = def,
                    snapshot = snapshot,
                    config = effectiveConfig
                )
            }
        }
    }
}

@Composable
private fun ResponsiveWidgetHost(
    context: Context,
    definition: WidgetDefinition,
    snapshot: WidgetSnapshot,
    config: WidgetConfigEntity
) {
    val size = LocalSize.current
    val tier = when {
        size.height >= 180.dp -> WidgetSizeTier.LARGE
        size.width >= 200.dp -> WidgetSizeTier.MEDIUM
        else -> WidgetSizeTier.SMALL
    }

    val radius: Dp = if (config.cornerRadiusDp in 4..32) {
        config.cornerRadiusDp.dp
    } else {
        when (config.cornerStyle) {
            "COMPACT" -> 10.dp
            "PILL" -> 26.dp
            else -> 20.dp
        }
    }

    val effectivePreset = when {
        config.themeMode == "TRANSPARENT" && config.stylePreset == "SOLID" -> "TRANSPARENT"
        else -> config.stylePreset
    }

    val alphaFraction = ((100 - config.transparencyPct.coerceIn(0, 100)) / 100f).coerceIn(0.05f, 1f)
    val baseDarkSurface = Color(0xFF14181E)
    val baseLightSurface = Color(0xFFF6F8FC)

    val isDarkStyle = when (effectivePreset) {
        "DYNAMIC" -> config.themeMode == "DARK"
        else -> config.themeMode != "LIGHT"
    }

    val surfaceBg: ColorProvider = when (effectivePreset) {
        "TRANSPARENT" -> ColorProvider(
            (if (config.themeMode == "LIGHT") baseLightSurface else baseDarkSurface).copy(alpha = alphaFraction)
        )
        "GLASS" -> ColorProvider(
            (if (config.themeMode == "LIGHT") Color(0xCCFFFFFF) else Color(0xB8182230))
        )
        "OUTLINE" -> ColorProvider(
            (if (config.themeMode == "LIGHT") Color(0x22FFFFFF) else Color(0x330F172A))
        )
        "DYNAMIC" -> GlanceTheme.colors.widgetBackground
        else -> when (config.themeMode) {
            "LIGHT" -> ColorProvider(baseLightSurface)
            "DARK" -> ColorProvider(baseDarkSurface)
            else -> GlanceTheme.colors.widgetBackground
        }
    }

    val useDarkText = when (config.textColorMode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> effectivePreset != "DYNAMIC" && !isDarkStyle
    }

    val primaryText: ColorProvider = if (effectivePreset == "DYNAMIC" && config.textColorMode == "AUTO") {
        GlanceTheme.colors.onSurface
    } else if (useDarkText) {
        ColorProvider(Color(0xFF111827))
    } else {
        ColorProvider(Color(0xFFF8FAFC))
    }

    val secondaryText: ColorProvider = if (effectivePreset == "DYNAMIC" && config.textColorMode == "AUTO") {
        GlanceTheme.colors.onSurfaceVariant
    } else if (useDarkText) {
        ColorProvider(Color(0xFF4B5563))
    } else {
        ColorProvider(Color(0xFFCBD5E1))
    }

    val accentText: ColorProvider = if (effectivePreset == "DYNAMIC" && config.textColorMode == "AUTO") {
        GlanceTheme.colors.primary
    } else if (useDarkText) {
        ColorProvider(Color(0xFF0E7490))
    } else {
        ColorProvider(Color(0xFF5EEAD4))
    }

    val chipBg: ColorProvider = if (effectivePreset == "DYNAMIC" && config.textColorMode == "AUTO") {
        GlanceTheme.colors.secondaryContainer
    } else if (useDarkText) {
        ColorProvider(Color(0xFFE0F2FE))
    } else {
        ColorProvider(Color(0xCC1E293B))
    }

    val openTargetAction = routeAction(context, definition.targetRoute)

    val outerModifier = if (effectivePreset == "OUTLINE") {
        GlanceModifier
            .fillMaxSize()
            .cornerRadius(radius)
            .background(if (useDarkText) ColorProvider(Color(0xFF94A3B8)) else ColorProvider(Color(0xFF475569)))
            .padding(1.5.dp)
    } else {
        GlanceModifier.fillMaxSize()
    }

    Box(modifier = outerModifier) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(if (effectivePreset == "OUTLINE") (radius - 1.5.dp).coerceAtLeast(4.dp) else radius)
                .background(surfaceBg)
                .clickable(openTargetAction)
                .padding(14.dp)
        ) {
            when (definition.id) {
                WidgetRegistry.ID_BATTERY -> BatteryWidgetBody(tier, snapshot, primaryText, secondaryText, accentText)
                WidgetRegistry.ID_RAM_STORAGE -> RamStorageWidgetBody(tier, snapshot, primaryText, secondaryText, accentText, chipBg)
                WidgetRegistry.ID_CPU_TEMP -> CpuTempWidgetBody(tier, snapshot, primaryText, secondaryText, accentText)
                WidgetRegistry.ID_NETWORK -> NetworkWidgetBody(tier, snapshot, primaryText, secondaryText, accentText)
                WidgetRegistry.ID_COMBINED -> CombinedWidgetBody(tier, snapshot, primaryText, secondaryText, accentText)
                WidgetRegistry.ID_QUICK_ACTIONS -> QuickActionsWidgetBody(context, tier, primaryText, secondaryText, accentText, chipBg)
                WidgetRegistry.ID_APP_UPDATES -> AppUpdatesWidgetBody(context, tier, snapshot, primaryText, secondaryText, accentText, chipBg)
                WidgetRegistry.ID_SCREEN_TIME -> ScreenTimeWidgetBody(tier, snapshot, primaryText, secondaryText, accentText)
                WidgetRegistry.ID_DATA_USAGE -> DataUsageWidgetBody(tier, snapshot, primaryText, secondaryText, accentText)
                WidgetRegistry.ID_STORAGE_CLEANER -> StorageCleanerWidgetBody(context, tier, snapshot, primaryText, secondaryText, accentText, chipBg)
                WidgetRegistry.ID_SCAN_PDF -> ScanPdfWidgetBody(context, tier, snapshot, primaryText, secondaryText, accentText, chipBg)
                WidgetRegistry.ID_PRICE_TRACKER -> PriceTrackerWidgetBody(context, tier, snapshot, primaryText, secondaryText, accentText, chipBg)
                WidgetRegistry.ID_EDGE_PANEL -> EdgePanelWidgetBody(context, tier, snapshot, primaryText, secondaryText, accentText, chipBg)
                WidgetRegistry.ID_USEFUL_TOOLS -> UsefulToolsWidgetBody(context, tier, snapshot, primaryText, secondaryText, accentText, chipBg)
                WidgetRegistry.ID_CHARGE_GUARD -> ChargeGuardWidgetBody(context, tier, snapshot, primaryText, secondaryText, accentText, chipBg)
                WidgetRegistry.ID_VPN_DNS -> VpnDnsWidgetBody(context, tier, snapshot, primaryText, secondaryText, accentText, chipBg)
                WidgetRegistry.ID_DOWNLOADER_QUEUE -> DownloaderQueueWidgetBody(context, tier, snapshot, primaryText, secondaryText, accentText, chipBg)
                WidgetRegistry.ID_REMOTE_TRANSFER -> RemoteTransferWidgetBody(context, tier, primaryText, secondaryText, accentText, chipBg)
                else -> BatteryWidgetBody(tier, snapshot, primaryText, secondaryText, accentText)
            }
        }
    }
}

private fun routeAction(context: Context, route: String): Action {
    val intent = Intent(context, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_START_ROUTE, route)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    return actionStartActivity(intent)
}

@Composable
private fun BatteryWidgetBody(
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Text("Battery", style = TextStyle(color = secondary, fontSize = 11.sp))
        Text(
            "${s.batteryPct}%",
            style = TextStyle(color = accent, fontSize = if (tier == WidgetSizeTier.SMALL) 28.sp else 32.sp, fontWeight = FontWeight.Bold)
        )
        Text(
            "${s.batteryStatus} · ${String.format(Locale.US, "%.1f°C", s.batteryTempC)}",
            style = TextStyle(color = primary, fontSize = 12.sp),
            maxLines = 1
        )
        if (tier != WidgetSizeTier.SMALL) {
            Spacer(GlanceModifier.height(6.dp))
            Text(
                "Health: ${s.batteryHealth} · ${s.batteryTimeEstimate}",
                style = TextStyle(color = secondary, fontSize = 12.sp),
                maxLines = 1
            )
        }
        if (tier == WidgetSizeTier.LARGE) {
            Spacer(GlanceModifier.height(10.dp))
            Text("Source: ${s.batteryPlugType}", style = TextStyle(color = primary, fontSize = 12.sp))
            Spacer(GlanceModifier.height(6.dp))
            GlanceProgressTrack(fraction = s.batteryPct / 100f, fillColor = accent, trackColor = secondary)
        }
    }
}

@Composable
private fun RamStorageWidgetBody(
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Text("RAM & Storage", style = TextStyle(color = secondary, fontSize = 11.sp))
        Spacer(GlanceModifier.height(4.dp))
        Text(
            "RAM ${s.ramUsedPct.toInt()}% · ${formatBytes(s.ramUsedBytes)}/${formatBytes(s.ramTotalBytes)}",
            style = TextStyle(color = primary, fontSize = 12.sp, fontWeight = FontWeight.Bold),
            maxLines = 1
        )
        Spacer(GlanceModifier.height(4.dp))
        GlanceProgressTrack(fraction = s.ramUsedPct / 100f, fillColor = accent, trackColor = chipBg)
        Spacer(GlanceModifier.height(8.dp))
        Text(
            "Storage ${s.storageUsedPct.toInt()}% · ${formatBytes(s.storageUsedBytes)}/${formatBytes(s.storageTotalBytes)}",
            style = TextStyle(color = primary, fontSize = 12.sp, fontWeight = FontWeight.Bold),
            maxLines = 1
        )
        Spacer(GlanceModifier.height(4.dp))
        GlanceProgressTrack(fraction = s.storageUsedPct / 100f, fillColor = accent, trackColor = chipBg)
        if (tier == WidgetSizeTier.LARGE) {
            Spacer(GlanceModifier.height(8.dp))
            val freeStorage = (s.storageTotalBytes - s.storageUsedBytes).coerceAtLeast(0L)
            Text(
                "Free storage: ${formatBytes(freeStorage)}",
                style = TextStyle(color = secondary, fontSize = 12.sp)
            )
        }
    }
}

@Composable
private fun CpuTempWidgetBody(
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider
) {
    val freqText = if (s.cpuCurrentFreqMhz > 0) "${s.cpuCurrentFreqMhz} MHz" else "Restricted"
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Text("CPU & Thermal", style = TextStyle(color = secondary, fontSize = 11.sp))
        Spacer(GlanceModifier.height(4.dp))
        Text(
            String.format(Locale.US, "%.1f°C", s.batteryTempC),
            style = TextStyle(color = accent, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        )
        Text(freqText, style = TextStyle(color = primary, fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        if (tier != WidgetSizeTier.SMALL) {
            Spacer(GlanceModifier.height(4.dp))
            val maxStr = if (s.cpuMaxFreqMhz > 0) "Max ${s.cpuMaxFreqMhz} MHz" else "Frequency scaling active"
            Text("${s.cpuModel} · $maxStr", style = TextStyle(color = secondary, fontSize = 11.sp), maxLines = 1)
        }
    }
}

@Composable
private fun NetworkWidgetBody(
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Text("Network", style = TextStyle(color = secondary, fontSize = 11.sp))
        Spacer(GlanceModifier.height(4.dp))
        Text(s.networkType, style = TextStyle(color = accent, fontSize = 20.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        Text("IP: ${s.localIp}", style = TextStyle(color = primary, fontSize = 12.sp), maxLines = 1)
        if (tier != WidgetSizeTier.SMALL) {
            Spacer(GlanceModifier.height(4.dp))
            Text("Private DNS: ${s.privateDnsHost}", style = TextStyle(color = secondary, fontSize = 12.sp), maxLines = 1)
        }
        if (tier == WidgetSizeTier.LARGE) {
            Spacer(GlanceModifier.height(8.dp))
            Text("Tap to configure Private DNS", style = TextStyle(color = accent, fontSize = 11.sp))
        }
    }
}

@Composable
private fun CombinedWidgetBody(
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Text("A2Z DroidHub", style = TextStyle(color = secondary, fontSize = 11.sp))
        Spacer(GlanceModifier.height(4.dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text("${s.batteryPct}%", style = TextStyle(color = accent, fontSize = 22.sp, fontWeight = FontWeight.Bold))
                Text(String.format(Locale.US, "%.1f°C", s.batteryTempC), style = TextStyle(color = secondary, fontSize = 11.sp))
            }
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text("RAM ${s.ramUsedPct.toInt()}%", style = TextStyle(color = primary, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                Text("Storage ${s.storageUsedPct.toInt()}%", style = TextStyle(color = secondary, fontSize = 12.sp))
            }
        }
        if (tier == WidgetSizeTier.LARGE) {
            Spacer(GlanceModifier.height(8.dp))
            Text("Network: ${s.networkType} · DNS: ${s.privateDnsHost}", style = TextStyle(color = secondary, fontSize = 11.sp), maxLines = 1)
            Text("Updates ready: ${s.appUpdatesCount}", style = TextStyle(color = primary, fontSize = 12.sp))
        }
    }
}

@Composable
private fun QuickActionsWidgetBody(
    context: Context,
    tier: WidgetSizeTier,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Text("Quick Actions", style = TextStyle(color = secondary, fontSize = 11.sp))
        Spacer(GlanceModifier.height(6.dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            WidgetActionChip("Flashlight", chipBg, primary, routeAction(context, "tool/flashlight"), GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(6.dp))
            WidgetActionChip("Private DNS", chipBg, primary, routeAction(context, "tool/private_dns"), GlanceModifier.defaultWeight())
        }
        if (tier != WidgetSizeTier.SMALL) {
            Spacer(GlanceModifier.height(6.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                WidgetActionChip("Phone Health", chipBg, accent, routeAction(context, "tool/phone_health"), GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.width(6.dp))
                WidgetActionChip("Cleaner", chipBg, accent, routeAction(context, "tool/junk_cleaner"), GlanceModifier.defaultWeight())
            }
        }
    }
}

@Composable
private fun AppUpdatesWidgetBody(
    context: Context,
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Text("App Store (Open Source)", style = TextStyle(color = secondary, fontSize = 11.sp), maxLines = 1)
        Spacer(GlanceModifier.height(4.dp))
        Text(
            if (s.appUpdatesCount == 0) "Up to date" else "${s.appUpdatesCount} ready",
            style = TextStyle(color = accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        )
        if (tier != WidgetSizeTier.SMALL) {
            Spacer(GlanceModifier.height(6.dp))
            WidgetActionChip(
                label = if (s.appUpdatesCount > 0) "Update all" else "Open App Store",
                bg = chipBg,
                fg = primary,
                action = routeAction(context, "apps"),
                modifier = GlanceModifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ScreenTimeWidgetBody(
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Text("Screen Time Today", style = TextStyle(color = secondary, fontSize = 11.sp))
        Text(s.screenTimeTodayLabel, style = TextStyle(color = accent, fontSize = 22.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        if (tier != WidgetSizeTier.SMALL) {
            Spacer(GlanceModifier.height(6.dp))
            if (!s.screenTimeAvailable) {
                Text("Tap to grant Usage Access", style = TextStyle(color = secondary, fontSize = 11.sp))
            } else if (s.topScreenTimeApps.isEmpty()) {
                Text("No usage recorded yet today", style = TextStyle(color = secondary, fontSize = 11.sp))
            } else {
                val limit = if (tier == WidgetSizeTier.LARGE) 3 else 2
                s.topScreenTimeApps.take(limit).forEach { entry ->
                    Text("${entry.appName} · ${entry.durationLabel}", style = TextStyle(color = primary, fontSize = 11.sp), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DataUsageWidgetBody(
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Text("Data Usage", style = TextStyle(color = secondary, fontSize = 11.sp))
        Spacer(GlanceModifier.height(4.dp))
        if (!s.dataUsageAvailable) {
            Text("Tap to grant access", style = TextStyle(color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold))
        } else {
            Text("Today: ${s.todayMobileLabel} Mob · ${s.todayWifiLabel} Wi-Fi", style = TextStyle(color = primary, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            if (tier != WidgetSizeTier.SMALL) {
                Spacer(GlanceModifier.height(4.dp))
                Text("Month: ${s.monthMobileLabel} Mob · ${s.monthWifiLabel} Wi-Fi", style = TextStyle(color = secondary, fontSize = 12.sp), maxLines = 1)
            }
        }
    }
}

// =========================================================================
// NEW v2.0 WIDGETS: STORAGE CLEANER, SCAN & PDF, PRICE TRACKER
// =========================================================================

@Composable
private fun StorageCleanerWidgetBody(
    context: Context,
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Text("Storage Cleaner", style = TextStyle(color = secondary, fontSize = 11.sp))
        Spacer(GlanceModifier.height(2.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    "${s.storageFreeLabel} free",
                    style = TextStyle(color = accent, fontSize = if (tier == WidgetSizeTier.SMALL) 18.sp else 20.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text("${s.storageUsedPct.toInt()}% used", style = TextStyle(color = primary, fontSize = 11.sp), maxLines = 1)
            }
            if (tier == WidgetSizeTier.MEDIUM || tier == WidgetSizeTier.LARGE) {
                WidgetActionChip(
                    label = "Clean",
                    bg = chipBg,
                    fg = accent,
                    action = routeAction(context, "tool/junk_cleaner")
                )
            }
        }
        Spacer(GlanceModifier.height(4.dp))
        GlanceProgressTrack(fraction = s.storageUsedPct / 100f, fillColor = accent, trackColor = chipBg)
        if (tier == WidgetSizeTier.LARGE) {
            Spacer(GlanceModifier.height(8.dp))
            val canFreeLabel = if (s.storageCanFreeBytes > 0L) "Can free ${formatBytes(s.storageCanFreeBytes)}" else "Tap Clean to scan junk"
            Text(canFreeLabel, style = TextStyle(color = primary, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Spacer(GlanceModifier.height(4.dp))
            val bars = s.storageCategoryBars.take(3)
            if (bars.isEmpty()) {
                Text("Used: ${formatBytes(s.storageUsedBytes)} / ${formatBytes(s.storageTotalBytes)}", style = TextStyle(color = secondary, fontSize = 11.sp), maxLines = 1)
            } else {
                bars.forEach { (cat, bytes) ->
                    Text("$cat · ${formatBytes(bytes)}", style = TextStyle(color = secondary, fontSize = 11.sp), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ScanPdfWidgetBody(
    context: Context,
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Text("PDF tools", style = TextStyle(color = secondary, fontSize = 11.sp))
        Spacer(GlanceModifier.height(6.dp))
        if (tier == WidgetSizeTier.SMALL) {
            WidgetActionChip(
                label = "Merge",
                bg = chipBg,
                fg = accent,
                action = routeAction(context, "tool/document_scanner?pdfTool=merge_pdf"),
                modifier = GlanceModifier.fillMaxWidth()
            )
            Spacer(GlanceModifier.height(6.dp))
            Text(
                if (s.recentScans.isEmpty()) "Offline PDF Toolkit" else s.recentScans.first().first,
                style = TextStyle(color = primary, fontSize = 11.sp),
                maxLines = 1
            )
        } else {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                WidgetActionChip("Merge", chipBg, accent, routeAction(context, "tool/document_scanner?pdfTool=merge_pdf"), GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.width(6.dp))
                WidgetActionChip("Split", chipBg, primary, routeAction(context, "tool/document_scanner?pdfTool=split_pdf"), GlanceModifier.defaultWeight())
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                WidgetActionChip("JPG to PDF", chipBg, primary, routeAction(context, "tool/document_scanner?pdfTool=jpg_to_pdf"), GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.width(6.dp))
                WidgetActionChip("Compress", chipBg, primary, routeAction(context, "tool/document_scanner?pdfTool=compress_pdf"), GlanceModifier.defaultWeight())
            }
            if (tier == WidgetSizeTier.LARGE) {
                Spacer(GlanceModifier.height(8.dp))
                Text("Recent files", style = TextStyle(color = secondary, fontSize = 11.sp))
                if (s.recentScans.isEmpty()) {
                    Text("No scans or PDFs saved yet", style = TextStyle(color = primary, fontSize = 11.sp))
                } else {
                    s.recentScans.take(3).forEach { (name, meta) ->
                        Text("$name · $meta", style = TextStyle(color = primary, fontSize = 11.sp), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun PriceTrackerWidgetBody(
    context: Context,
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Price Tracker", style = TextStyle(color = secondary, fontSize = 11.sp), modifier = GlanceModifier.defaultWeight())
            if (tier == WidgetSizeTier.LARGE) {
                WidgetActionChip(
                    label = "Check now",
                    bg = chipBg,
                    fg = accent,
                    action = routeAction(context, "tool/price_tracker?refresh=1")
                )
            }
        }
        Spacer(GlanceModifier.height(4.dp))
        if (s.topTrackedProducts.isEmpty()) {
            Text("No tracked links", style = TextStyle(color = primary, fontSize = 13.sp, fontWeight = FontWeight.Bold))
            Text("Share or paste a product URL", style = TextStyle(color = secondary, fontSize = 11.sp), maxLines = 1)
        } else if (tier == WidgetSizeTier.SMALL) {
            val top = s.topTrackedProducts.first()
            val priceStr = top.currentPrice?.let { "${top.currencySymbol}${it.toInt()}" } ?: "—"
            val arrow = when {
                top.currentPrice != null && top.previousPrice != null && top.currentPrice < top.previousPrice -> "↓"
                top.currentPrice != null && top.previousPrice != null && top.currentPrice > top.previousPrice -> "↑"
                else -> "•"
            }
            val arrowColor = when (arrow) {
                "↓" -> ColorProvider(Color(0xFF4ADE80))
                "↑" -> ColorProvider(Color(0xFFF87171))
                else -> accent
            }
            Text(top.title.take(18), style = TextStyle(color = primary, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(priceStr, style = TextStyle(color = accent, fontSize = 20.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.width(4.dp))
                Text(arrow, style = TextStyle(color = arrowColor, fontSize = 18.sp, fontWeight = FontWeight.Bold))
            }
        } else {
            val limit = if (tier == WidgetSizeTier.LARGE) 5 else 3
            if (tier == WidgetSizeTier.LARGE && s.biggestDropProduct != null) {
                val drop = s.biggestDropProduct
                val cur = drop.currentPrice?.toInt() ?: 0
                Text(
                    "Drop: ${drop.title.take(20)} → ${drop.currencySymbol}$cur",
                    style = TextStyle(color = ColorProvider(Color(0xFF4ADE80)), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Spacer(GlanceModifier.height(4.dp))
            }
            s.topTrackedProducts.take(limit).forEach { p ->
                val curStr = p.currentPrice?.let { "${p.currencySymbol}${it.toInt()}" } ?: "—"
                val lowStr = p.lowestPrice?.let { "Low ${p.currencySymbol}${it.toInt()}" } ?: ""
                val arrow = when {
                    p.currentPrice != null && p.previousPrice != null && p.currentPrice < p.previousPrice -> "↓"
                    p.currentPrice != null && p.previousPrice != null && p.currentPrice > p.previousPrice -> "↑"
                    else -> ""
                }
                Text(
                    "${p.title.take(18)} · $curStr $arrow $lowStr",
                    style = TextStyle(color = primary, fontSize = 11.sp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun EdgePanelWidgetBody(
    context: Context,
    tier: WidgetSizeTier,
    s: WidgetSnapshot,
    primary: ColorProvider,
    secondary: ColorProvider,
    accent: ColorProvider,
    chipBg: ColorProvider
) {
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Edge Panel", style = TextStyle(color = secondary, fontSize = 11.sp))
            Spacer(GlanceModifier.defaultWeight())
            Text(
                if (s.edgePanelActive) "ACTIVE" else "OFF",
                style = TextStyle(
                    color = if (s.edgePanelActive) ColorProvider(Color(0xFF4ADE80)) else secondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            )
        }
        Spacer(GlanceModifier.height(4.dp))
        Text(
            "${s.edgePanelSide} Edge · ${s.edgePanelPinnedCount} Apps",
            style = TextStyle(color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            maxLines = 1
        )
        if (tier != WidgetSizeTier.SMALL) {
            Spacer(GlanceModifier.height(6.dp))
            Text(
                "${s.edgePanelContactsCount} Contacts · ${s.edgePanelClipsCount} Clips · Offline",
                style = TextStyle(color = primary, fontSize = 11.sp),
                maxLines = 1
            )
            if (tier == WidgetSizeTier.LARGE) {
                Spacer(GlanceModifier.height(8.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    WidgetActionChip("Studio", chipBg, primary, routeAction(context, "tool/edge_panel"), GlanceModifier.defaultWeight())
                    Spacer(GlanceModifier.width(6.dp))
                    WidgetActionChip("Clipboard", chipBg, primary, routeAction(context, "tool/clipboard"), GlanceModifier.defaultWeight())
                }
            }
        }
    }
}

@Composable
private fun WidgetActionChip(
    label: String,
    bg: ColorProvider,
    fg: ColorProvider,
    action: Action,
    modifier: GlanceModifier = GlanceModifier
) {
    Box(
        modifier = modifier
            .cornerRadius(12.dp)
            .background(bg)
            .clickable(action)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = TextStyle(color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
    }
}

@Composable
private fun GlanceProgressTrack(
    fraction: Float,
    fillColor: ColorProvider,
    trackColor: ColorProvider
) {
    val steps = 10
    val filled = (fraction.coerceIn(0f, 1f) * steps).toInt().coerceIn(0, steps)
    Row(modifier = GlanceModifier.fillMaxWidth().height(6.dp)) {
        for (i in 0 until steps) {
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .height(6.dp)
                    .cornerRadius(3.dp)
                    .background(if (i < filled) fillColor else trackColor)
            ) {}
            if (i < steps - 1) Spacer(GlanceModifier.width(2.dp))
        }
    }
}

// 12 GlanceAppWidget & Receiver implementations backed by DroidHubResponsiveWidget
class BatteryResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_BATTERY)
class RamStorageResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_RAM_STORAGE)
class CpuTempResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_CPU_TEMP)
class NetworkResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_NETWORK)
class CombinedResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_COMBINED)
class QuickActionsResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_QUICK_ACTIONS)
class AppUpdatesResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_APP_UPDATES)
class ScreenTimeResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_SCREEN_TIME)
class DataUsageResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_DATA_USAGE)
class StorageCleanerResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_STORAGE_CLEANER)
class ScanPdfResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_SCAN_PDF)
class PriceTrackerResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_PRICE_TRACKER)
class EdgePanelResponsiveWidget : DroidHubResponsiveWidget(WidgetRegistry.ID_EDGE_PANEL)

class SmallBatteryWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BatteryResponsiveWidget()
}
class MediumStatsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CombinedResponsiveWidget()
}
class RamStorageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RamStorageResponsiveWidget()
}
class CpuTempWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CpuTempResponsiveWidget()
}
class NetworkWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NetworkResponsiveWidget()
}
class QuickActionsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickActionsResponsiveWidget()
}
class AppUpdatesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AppUpdatesResponsiveWidget()
}
class ScreenTimeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScreenTimeResponsiveWidget()
}
class DataUsageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DataUsageResponsiveWidget()
}
class StorageCleanerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StorageCleanerResponsiveWidget()
}
class ScanPdfWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScanPdfResponsiveWidget()
}
class PriceTrackerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PriceTrackerResponsiveWidget()
}
class EdgePanelWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = EdgePanelResponsiveWidget()
}

@HiltWorker
class WidgetRefreshWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        updateAllWidgets(applicationContext)
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "a2z_droidhub_widget_refresh"

        suspend fun updateAllWidgets(context: Context) {
            val all = listOf(
                BatteryResponsiveWidget(),
                RamStorageResponsiveWidget(),
                CpuTempResponsiveWidget(),
                NetworkResponsiveWidget(),
                CombinedResponsiveWidget(),
                QuickActionsResponsiveWidget(),
                AppUpdatesResponsiveWidget(),
                ScreenTimeResponsiveWidget(),
                DataUsageResponsiveWidget(),
                StorageCleanerResponsiveWidget(),
                ScanPdfResponsiveWidget(),
                PriceTrackerResponsiveWidget(),
                EdgePanelResponsiveWidget(),
                UsefulToolsResponsiveWidget(),
                ChargeGuardResponsiveWidget(),
                VpnDnsResponsiveWidget(),
                DownloaderQueueResponsiveWidget(),
                RemoteTransferResponsiveWidget()
            )
            all.forEach { widget ->
                runCatching { widget.updateAll(context) }
            }
        }

        fun schedule(workManager: WorkManager, intervalMinutes: Int) {
            val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
            val req = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(safeMinutes, TimeUnit.MINUTES).build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun triggerImmediate(context: Context) {
            runCatching {
                val req = OneTimeWorkRequestBuilder<WidgetRefreshWorker>().build()
                WorkManager.getInstance(context).enqueue(req)
            }
        }
    }
}
