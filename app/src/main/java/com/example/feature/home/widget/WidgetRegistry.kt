package com.example.feature.home.widget

import android.app.AppOpsManager
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.TrackedProductEntity
import com.example.feature.dashboard.HomeQuickToolsCatalog
import com.example.feature.dashboard.ToolRegistry
import com.example.feature.home.DeviceStatsCollector
import com.example.feature.home.formatBytes
import com.example.feature.store.PackageSignatureHelper
import com.example.feature.store.VersionComparator
import com.example.feature.store.VersionDecision
import com.example.feature.tools.battery.ChargingTelemetryFormatter
import com.example.feature.tools.system.SystemToolsPrefs
import com.example.feature.vpn.VpnConnectionStage
import com.example.feature.vpn.VpnPrefsStore
import com.example.feature.vpn.VpnQuickTileService
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class WidgetSizeTier(val label: String, val gridLabel: String, val size: DpSize) {
    SMALL("Small", "2x2", DpSize(120.dp, 110.dp)),
    MEDIUM("Medium", "4x2", DpSize(250.dp, 110.dp)),
    LARGE("Large", "4x4", DpSize(250.dp, 220.dp))
}

@Immutable
data class WidgetDefinition(
    val id: String,
    val name: String,
    val description: String,
    val targetRoute: String,
    val supportedSizes: List<WidgetSizeTier> = listOf(
        WidgetSizeTier.SMALL,
        WidgetSizeTier.MEDIUM,
        WidgetSizeTier.LARGE
    ),
    val receiverClass: Class<out GlanceAppWidgetReceiver>
)

@Immutable
data class WidgetAppUsageEntry(
    val appName: String,
    val durationLabel: String
)

@Immutable
data class WidgetShortcutItem(
    val id: String,
    val label: String,
    val route: String
)

@Immutable
data class WidgetDownloadEntry(
    val id: String,
    val title: String,
    val statusLabel: String,
    val progressFraction: Float,
    val metaLabel: String
)

@Immutable
data class WidgetSnapshot(
    val batteryPct: Int = 0,
    val batteryStatus: String = "Unknown",
    val batteryPlugType: String = "Battery",
    val batteryTempC: Float = 0f,
    val batteryHealth: String = "Good",
    val batteryTimeEstimate: String = "Estimating…",
    val recentBatteryLevels: List<Int> = emptyList(),
    val ramUsedBytes: Long = 0L,
    val ramTotalBytes: Long = 1L,
    val ramUsedPct: Float = 0f,
    val storageUsedBytes: Long = 0L,
    val storageTotalBytes: Long = 1L,
    val storageUsedPct: Float = 0f,
    val cpuCurrentFreqMhz: Int = 0,
    val cpuMaxFreqMhz: Int = 0,
    val cpuModel: String = "CPU",
    val networkType: String = "Offline",
    val localIp: String = "Unavailable",
    val privateDnsHost: String = "Automatic",
    val appUpdatesCount: Int = 0,
    val screenTimeAvailable: Boolean = false,
    val screenTimeTodayLabel: String = "Grant usage access",
    val topScreenTimeApps: List<WidgetAppUsageEntry> = emptyList(),
    val dataUsageAvailable: Boolean = false,
    val todayMobileLabel: String = "—",
    val todayWifiLabel: String = "—",
    val monthMobileLabel: String = "—",
    val monthWifiLabel: String = "—",
    // v2.0 additions for Storage Cleaner, Scan & PDF, Price Tracker widgets
    val storageFreeLabel: String = "—",
    val storageCanFreeBytes: Long = 0L,
    val storageCategoryBars: List<Pair<String, Long>> = emptyList(),
    val recentScans: List<Pair<String, String>> = emptyList(),
    val topTrackedProducts: List<TrackedProductEntity> = emptyList(),
    val biggestDropProduct: TrackedProductEntity? = null,
    val edgePanelActive: Boolean = false,
    val edgePanelSide: String = "Right",
    val edgePanelPinnedCount: Int = 0,
    val edgePanelContactsCount: Int = 0,
    val edgePanelClipsCount: Int = 0,
    // v2.1 additions for Useful Tools, Charge Guard HUD, VPN & DNS, Downloader Queue, Remote & Transfer
    val usefulTools: List<WidgetShortcutItem> = emptyList(),
    val chargeGuardEnabled: Boolean = false,
    val chargeGuardTargetPct: Int = 80,
    val chargeSpeedLabel: String = "On Battery",
    val chargeWattsLabel: String = "—",
    val chargeCurrentMaLabel: String = "—",
    val chargeEtaFullLabel: String = "—",
    val chargeEtaTargetLabel: String = "—",
    val chargeIsPlugged: Boolean = false,
    val vpnStageLabel: String = "Off",
    val vpnConnected: Boolean = false,
    val vpnCountryLabel: String = "Auto Fastest",
    val activeDownloadsCount: Int = 0,
    val recentDownloads: List<WidgetDownloadEntry> = emptyList()
)

/**
 * Central registry of every home-screen widget.
 * Adding a new widget requires one entry here and its receiver in AndroidManifest.xml.
 */
object WidgetRegistry {
    const val ID_BATTERY = "battery"
    const val ID_RAM_STORAGE = "ram_storage"
    const val ID_CPU_TEMP = "cpu_temp"
    const val ID_NETWORK = "network"
    const val ID_COMBINED = "combined_dashboard"
    const val ID_QUICK_ACTIONS = "quick_actions"
    const val ID_APP_UPDATES = "app_updates"
    const val ID_SCREEN_TIME = "screen_time"
    const val ID_DATA_USAGE = "data_usage"
    const val ID_STORAGE_CLEANER = "storage_cleaner"
    const val ID_SCAN_PDF = "scan_pdf"
    const val ID_PRICE_TRACKER = "price_tracker"
    const val ID_EDGE_PANEL = "edge_panel"
    const val ID_USEFUL_TOOLS = "useful_tools"
    const val ID_CHARGE_GUARD = "charge_guard"
    const val ID_VPN_DNS = "vpn_dns"
    const val ID_DOWNLOADER_QUEUE = "downloader_queue"
    const val ID_REMOTE_TRANSFER = "remote_transfer"

    val allWidgets: List<WidgetDefinition> = listOf(
        WidgetDefinition(
            id = ID_BATTERY,
            name = "Battery",
            description = "Percentage, charging state, temperature, health and time estimate.",
            targetRoute = "tool/battery_tools",
            receiverClass = SmallBatteryWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_RAM_STORAGE,
            name = "RAM & Storage",
            description = "Live memory and storage usage with clean progress bars.",
            targetRoute = "device_info",
            receiverClass = RamStorageWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_CPU_TEMP,
            name = "CPU & Temperature",
            description = "Current processor frequency and live battery temperature.",
            targetRoute = "device_info",
            receiverClass = CpuTempWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_NETWORK,
            name = "Network & Private DNS",
            description = "Connection type, local IP address and active Private DNS host.",
            targetRoute = "tool/private_dns",
            receiverClass = NetworkWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_COMBINED,
            name = "Combined Dashboard",
            description = "At-a-glance battery, RAM, storage and temperature summary.",
            targetRoute = "device_info",
            receiverClass = MediumStatsWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_QUICK_ACTIONS,
            name = "Quick Actions",
            description = "One-tap buttons for Flashlight, Private DNS, Phone Health and Storage Cleaner.",
            targetRoute = "dashboard",
            receiverClass = QuickActionsWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_APP_UPDATES,
            name = "App Store (Open Source)",
            description = "Count of App Store (Open Source) updates ready with quick Update all.",
            targetRoute = "apps",
            receiverClass = AppUpdatesWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_SCREEN_TIME,
            name = "Screen Time",
            description = "Today's total screen time and your top 3 most-used apps.",
            targetRoute = "tool/screen_time",
            receiverClass = ScreenTimeWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_DATA_USAGE,
            name = "Data Usage",
            description = "Today's and this month's Mobile and Wi-Fi data usage.",
            targetRoute = "tool/data_usage",
            receiverClass = DataUsageWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_STORAGE_CLEANER,
            name = "Storage Cleaner",
            description = "Free space indicator, Clean shortcut, category breakdown & reclaimable estimate.",
            targetRoute = "tool/junk_cleaner",
            receiverClass = StorageCleanerWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_SCAN_PDF,
            name = "PDF tools",
            description = "Quick launch for Merge, Split, JPG to PDF, Compress & recent offline PDF files.",
            targetRoute = "tool/document_scanner",
            receiverClass = ScanPdfWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_PRICE_TRACKER,
            name = "Price Tracker",
            description = "Tracked product prices, lowest price history, biggest drop alert & Check now.",
            targetRoute = "tool/price_tracker",
            receiverClass = PriceTrackerWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_EDGE_PANEL,
            name = "Edge Panel",
            description = "Status of your 100% offline Edge Panel handle, pinned apps, favorite contacts & floating tools.",
            targetRoute = "tool/edge_panel",
            receiverClass = EdgePanelWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_USEFUL_TOOLS,
            name = "Top Useful Tools",
            description = "Your editable Home Top 9 big tools as one-tap launcher shortcuts.",
            targetRoute = "dashboard",
            receiverClass = UsefulToolsWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_CHARGE_GUARD,
            name = "Live Charge Guard HUD",
            description = "Charging speed (W / mA), temperature, ETA to full/limit and Charge Guard status.",
            targetRoute = "tool/charge_guard",
            receiverClass = ChargeGuardWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_VPN_DNS,
            name = "VPN & Private DNS",
            description = "Real VPN connection status, selected country and active Private DNS host.",
            targetRoute = "tool/vpn",
            receiverClass = VpnDnsWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_DOWNLOADER_QUEUE,
            name = "Video Downloader Queue",
            description = "Live download progress, active queue count and one-tap floating Quick Paste.",
            targetRoute = "downloader",
            receiverClass = DownloaderQueueWidgetReceiver::class.java
        ),
        WidgetDefinition(
            id = ID_REMOTE_TRANSFER,
            name = "TV Remote & Transfer",
            description = "One-tap shortcuts for Wi-Fi TV Remote, Send, Receive and Clone Phone.",
            targetRoute = "transfer_hub",
            receiverClass = RemoteTransferWidgetReceiver::class.java
        )
    )

    fun findById(id: String): WidgetDefinition =
        allWidgets.firstOrNull { it.id == id } ?: allWidgets.first()

    fun findIdByReceiverName(className: String?): String {
        if (className.isNullOrBlank()) return ID_BATTERY
        return allWidgets.firstOrNull { it.receiverClass.name == className }?.id ?: ID_BATTERY
    }

    /**
     * Collects a complete, crash-safe snapshot of live system stats for Glance rendering or in-app previews.
     */
    suspend fun collectSnapshot(
        context: Context,
        db: AppDatabase? = null,
        prefs: PreferencesRepository? = null
    ): WidgetSnapshot {
        val collector = DeviceStatsCollector(context)
        val snap = runCatching { collector.collectSnapshot() }.getOrNull()
        val battery = snap?.battery
        val ram = snap?.ram
        val storage = snap?.storage
        val cpu = snap?.cpu
        val net = snap?.network

        val currentFreqMhz = cpu?.coreFrequenciesMhz?.maxOrNull()?.takeIf { it > 0 } ?: 0
        val maxFreqMhz = currentFreqMhz

        val timeEst = when {
            battery == null -> "Unavailable"
            battery.isCharging -> {
                val remainPct = (100 - battery.percentage).coerceAtLeast(0)
                val ma = abs(battery.currentMa)
                if (remainPct == 0) "Fully charged"
                else if (ma > 100) {
                    val estMin = (remainPct * 40 / (ma / 100f)).toInt().coerceIn(5, 360)
                    "~${estMin / 60}h ${estMin % 60}m to full"
                } else "Charging (${battery.plugTypeText})"
            }
            else -> {
                val ma = abs(battery.currentMa)
                if (ma > 80) {
                    val hrs = (battery.percentage * 40f / ma).coerceIn(0.5f, 48f)
                    String.format(Locale.US, "~%.1fh left", hrs)
                } else "On battery"
            }
        }

        val privateDnsMode = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_mode")
        }.getOrNull()
        val privateDnsSpec = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_specifier")
        }.getOrNull()
        val privateDnsLabel = when (privateDnsMode) {
            "hostname" -> privateDnsSpec?.takeIf { it.isNotBlank() } ?: "Custom hostname"
            "off" -> "Off"
            else -> "Automatic"
        }

        val updatesCount = if (db != null) {
            runCatching {
                val builds = db.installedBuildRecordDao().getAll().associateBy { it.packageName }
                val catalogCount = db.catalogDao().getAll()
                    .filterNot { it.hiddenFromMainList }
                    .count { entity ->
                        val inspection = PackageSignatureHelper.inspect(context, entity.packageName)
                        if (inspection.hasSystemConflict || !inspection.isInstalled || inspection.versionName == null) {
                            false
                        } else {
                            val buildRec = builds[entity.packageName]
                            VersionComparator.evaluate(
                                installedRaw = inspection.versionName,
                                remoteRaw = entity.latestVersion,
                                installedVersionCode = inspection.versionCode,
                                remoteVersionCode = entity.remoteVersionCode,
                                versionSourceUsed = entity.versionSourceUsed ?: entity.versionSource,
                                installedBuildTag = buildRec?.buildTag,
                                remoteBuildTag = entity.remoteBuildTag
                            ).decision == VersionDecision.UPDATE_AVAILABLE
                        }
                    }
                val savedCount = db.savedUserAppDao().getAll().count { entity ->
                    if (entity.packageName.startsWith("github.")) false
                    else {
                        val inspection = PackageSignatureHelper.inspect(context, entity.packageName)
                        !inspection.hasSystemConflict && inspection.isInstalled && inspection.versionName != null &&
                            VersionComparator.evaluate(
                                installedRaw = inspection.versionName,
                                remoteRaw = entity.latestVersion,
                                installedVersionCode = inspection.versionCode
                            ).decision == VersionDecision.UPDATE_AVAILABLE
                        }
                }
                catalogCount + savedCount
            }.getOrDefault(0)
        } else 0

        val hasUsageAccess = hasUsageStatsPermission(context)
        val (screenTotalLabel, topApps) = if (hasUsageAccess) {
            readTodayScreenTime(context)
        } else {
            "Grant Usage Access" to emptyList()
        }

        val dataStats = if (hasUsageAccess) {
            readDataUsageSummary(context)
        } else {
            null
        }

        // Storage Cleaner snapshot (with live StatFs fallback)
        val storageTotal = (storage?.internalTotalBytes ?: readStatFsTotal()).coerceAtLeast(1L)
        val storageUsed = storage?.internalUsedBytes ?: (storageTotal - readStatFsFree()).coerceAtLeast(0L)
        val storageFree = (storageTotal - storageUsed).coerceAtLeast(0L)
        val storagePct = (storageUsed.toFloat() / storageTotal.toFloat() * 100f).coerceIn(0f, 100f)

        val scanSnap = if (db != null) {
            runCatching { db.storageScanSnapshotDao().getLatest() }.getOrNull()
        } else null

        val storageBars = if (scanSnap != null) {
            listOf(
                "Images" to scanSnap.imagesBytes,
                "Videos" to scanSnap.videosBytes,
                "Apps" to scanSnap.appsBytes,
                "Docs" to scanSnap.documentsBytes,
                "APKs" to scanSnap.apksBytes
            ).filter { it.second > 0L }.sortedByDescending { it.second }
        } else {
            emptyList()
        }

        // Scan & PDF history (last 3)
        val dateFmt = SimpleDateFormat("MMM d", Locale.US)
        val recentScans = if (db != null) {
            runCatching {
                db.scanPdfHistoryDao().getRecent(3).map { item ->
                    val meta = "${item.pageCount}p · ${dateFmt.format(Date(item.createdAtMs))}"
                    item.name to meta
                }
            }.getOrDefault(emptyList())
        } else emptyList()

        // Price Tracker products
        val tracked = if (db != null) {
            runCatching { db.priceTrackerDao().getProducts() }.getOrDefault(emptyList())
        } else emptyList()

        val biggestDrop = tracked
            .filter { it.previousPrice != null && it.currentPrice != null && it.currentPrice < it.previousPrice }
            .maxByOrNull { (it.previousPrice!! - it.currentPrice!!) / it.previousPrice }

        val epSnap = runCatching {
            com.example.feature.tools.edgepanel.EdgePanelPreferences(context.applicationContext).getSnapshot()
        }.getOrNull()
        val epActive = com.example.feature.tools.system.EdgePanelService.isRunning.value &&
            !com.example.feature.tools.system.EdgePanelService.isPaused.value
        val epPinned = if (db != null) runCatching { db.edgePanelDao().getPinnedApps().size }.getOrDefault(0) else 0
        val epContacts = if (db != null) runCatching { db.edgePanelDao().getFavoriteContacts().size }.getOrDefault(0) else 0
        val epClips = if (db != null) runCatching { db.edgePanelDao().getClipItems().size }.getOrDefault(0) else 0

        // v2.1: Editable Home Top 9 Useful Tools
        val quickIds = runCatching {
            prefs?.settingsFlow?.first()?.quickAccessIds
        }.getOrNull().takeUnless { it.isNullOrEmpty() } ?: HomeQuickToolsCatalog.DEFAULT_TOP_9_IDS
        val usefulToolEntries = quickIds
            .mapNotNull { id ->
                val tool = ToolRegistry.allTools.firstOrNull { it.id == id } ?: return@mapNotNull null
                WidgetShortcutItem(
                    id = tool.id,
                    label = tool.name.substringBefore(" &").take(14),
                    route = tool.route
                )
            }
            .take(HomeQuickToolsCatalog.MAX_USEFUL_TOOLS)

        // v2.1: Charge Guard Live HUD snapshot
        val guardCfg = runCatching { SystemToolsPrefs(context.applicationContext).getChargeGuardSnapshot() }.getOrNull()
        val guardTarget = guardCfg?.targetPct ?: 80
        val guardEnabled = guardCfg?.enabled == true
        val liveCharge = runCatching {
            ChargingTelemetryFormatter.readLiveSnapshot(context.applicationContext, guardTarget)
        }.getOrNull()

        // v2.1: VPN status snapshot
        val vpnStage = runCatching {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                VpnQuickTileService.VpnTileEntryPoint::class.java
            ).vpnController().stage.value
        }.getOrDefault(VpnConnectionStage.DISCONNECTED)
        val vpnMeta = runCatching { VpnPrefsStore.readMetaFromContext(context.applicationContext) }.getOrNull()
        val vpnCountry = if (vpnMeta != null && vpnMeta.countryName.isNotBlank()) {
            "${vpnMeta.flagEmoji} ${vpnMeta.countryName}".trim()
        } else {
            "Auto Fastest"
        }
        val vpnStageLabel = when (vpnStage) {
            VpnConnectionStage.CONNECTED -> "Connected"
            VpnConnectionStage.PREPARING, VpnConnectionStage.CONNECTING -> "Connecting"
            VpnConnectionStage.DISCONNECTING -> "Stopping"
            VpnConnectionStage.ERROR -> "Error"
            VpnConnectionStage.DISCONNECTED -> "Off"
        }

        // v2.1: Video Downloader queue snapshot
        val allDownloads = if (db != null) {
            runCatching { db.downloadItemDao().observeAll().first() }.getOrDefault(emptyList())
        } else emptyList()
        val activeDownloadsCount = allDownloads.count { it.status == "QUEUED" || it.status == "DOWNLOADING" }
        val recentDownloads = allDownloads.take(4).map { item ->
            val progress = if (item.totalBytes > 0L) {
                (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
            } else 0f
            val statusLabel = when (item.status) {
                "DOWNLOADING" -> if (progress > 0f) "${(progress * 100).toInt()}%" else "Active"
                "QUEUED" -> "Queued"
                "PAUSED" -> "Paused"
                "COMPLETED" -> "Done"
                "FAILED" -> "Failed"
                "CANCELLED" -> "Cancelled"
                else -> item.status
            }
            WidgetDownloadEntry(
                id = item.id,
                title = item.title.ifBlank { item.fileName }.take(28),
                statusLabel = statusLabel,
                progressFraction = progress,
                metaLabel = formatDownloadMeta(item.downloadedBytes, item.totalBytes, item.speedBytesPerSec)
            )
        }

        return WidgetSnapshot(
            batteryPct = liveCharge?.levelPct ?: battery?.percentage ?: 0,
            batteryStatus = battery?.statusText ?: "Unknown",
            batteryPlugType = liveCharge?.plugTypeLabel ?: battery?.plugTypeText ?: "Battery",
            batteryTempC = liveCharge?.temperatureC?.takeIf { it > 0f } ?: battery?.temperatureC ?: 0f,
            batteryHealth = liveCharge?.healthLabel ?: battery?.healthText ?: "Unknown",
            batteryTimeEstimate = timeEst,
            recentBatteryLevels = emptyList(),
            ramUsedBytes = ram?.usedBytes ?: 0L,
            ramTotalBytes = (ram?.totalBytes ?: 1L).coerceAtLeast(1L),
            ramUsedPct = (ram?.usedFraction ?: 0f) * 100f,
            storageUsedBytes = storageUsed,
            storageTotalBytes = storageTotal,
            storageUsedPct = storagePct,
            cpuCurrentFreqMhz = currentFreqMhz,
            cpuMaxFreqMhz = maxFreqMhz,
            cpuModel = cpu?.socName?.ifBlank { "CPU" }?.take(22) ?: "CPU",
            networkType = net?.transportType ?: "Offline",
            localIp = net?.localIpAddress ?: "Not connected",
            privateDnsHost = privateDnsLabel,
            appUpdatesCount = updatesCount,
            screenTimeAvailable = hasUsageAccess,
            screenTimeTodayLabel = screenTotalLabel,
            topScreenTimeApps = topApps,
            dataUsageAvailable = dataStats != null,
            todayMobileLabel = dataStats?.todayMobile ?: "Grant access",
            todayWifiLabel = dataStats?.todayWifi ?: "—",
            monthMobileLabel = dataStats?.monthMobile ?: "Grant access",
            monthWifiLabel = dataStats?.monthWifi ?: "—",
            storageFreeLabel = formatBytes(storageFree),
            storageCanFreeBytes = scanSnap?.reclaimableBytes ?: 0L,
            storageCategoryBars = storageBars,
            recentScans = recentScans,
            topTrackedProducts = tracked.take(5),
            biggestDropProduct = biggestDrop,
            edgePanelActive = epActive,
            edgePanelSide = epSnap?.handleSide?.label ?: "Right",
            edgePanelPinnedCount = epPinned,
            edgePanelContactsCount = epContacts,
            edgePanelClipsCount = epClips,
            usefulTools = usefulToolEntries,
            chargeGuardEnabled = guardEnabled,
            chargeGuardTargetPct = guardTarget,
            chargeSpeedLabel = liveCharge?.speedLabel ?: "On Battery",
            chargeWattsLabel = liveCharge?.let { ChargingTelemetryFormatter.formatWatts(it.powerWatts) } ?: "—",
            chargeCurrentMaLabel = liveCharge?.let { ChargingTelemetryFormatter.formatCurrentMa(it.currentMa) } ?: "—",
            chargeEtaFullLabel = liveCharge?.let { ChargingTelemetryFormatter.formatEtaMinutes(it.etaToFullMinutes) } ?: "—",
            chargeEtaTargetLabel = liveCharge?.let { ChargingTelemetryFormatter.formatEtaMinutes(it.etaToTargetMinutes) } ?: "—",
            chargeIsPlugged = liveCharge?.isPlugged ?: (battery?.isCharging == true),
            vpnStageLabel = vpnStageLabel,
            vpnConnected = vpnStage == VpnConnectionStage.CONNECTED,
            vpnCountryLabel = vpnCountry,
            activeDownloadsCount = activeDownloadsCount,
            recentDownloads = recentDownloads
        )
    }

    private fun readStatFsTotal(): Long = runCatching {
        StatFs(Environment.getDataDirectory().path).totalBytes
    }.getOrDefault(1L)

    private fun readStatFsFree(): Long = runCatching {
        StatFs(Environment.getDataDirectory().path).availableBytes
    }.getOrDefault(0L)

    private fun hasUsageStatsPermission(context: Context): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    private fun readTodayScreenTime(context: Context): Pair<String, List<WidgetAppUsageEntry>> {
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, cal.timeInMillis, System.currentTimeMillis())
                .orEmpty()
                .groupBy { it.packageName }
                .mapValues { (_, list) -> list.sumOf { it.totalTimeInForeground } }
                .filterValues { it > 60_000L }

            val totalMs = stats.values.sum()
            val pm = context.packageManager
            val top3 = stats.entries
                .sortedByDescending { it.value }
                .take(3)
                .map { (pkg, ms) ->
                    val label = runCatching {
                        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                    }.getOrDefault(pkg.substringAfterLast('.'))
                    WidgetAppUsageEntry(label, formatDurationShort(ms))
                }
            formatDurationShort(totalMs) to top3
        }.getOrDefault("Unavailable" to emptyList())
    }

    private data class DataUsageQuad(
        val todayMobile: String,
        val todayWifi: String,
        val monthMobile: String,
        val monthWifi: String
    )

    private fun readDataUsageSummary(context: Context): DataUsageQuad? {
        return runCatching {
            val nsm = context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
            val now = System.currentTimeMillis()
            val startOfDay = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val startOfMonth = Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            fun queryBytes(type: Int, from: Long): Long? = runCatching {
                val bucket = nsm.querySummaryForDevice(type, null, from, now)
                (bucket.rxBytes + bucket.txBytes).coerceAtLeast(0L)
            }.getOrNull()

            @Suppress("DEPRECATION")
            val mobileType = ConnectivityManager.TYPE_MOBILE
            @Suppress("DEPRECATION")
            val wifiType = ConnectivityManager.TYPE_WIFI

            val todayMob = queryBytes(mobileType, startOfDay)
            val todayWifi = queryBytes(wifiType, startOfDay)
            val monthMob = queryBytes(mobileType, startOfMonth)
            val monthWifi = queryBytes(wifiType, startOfMonth)

            // On API 23-28, mobile data query requires READ_PHONE_STATE; gracefully show N/A instead of crashing
            DataUsageQuad(
                todayMobile = todayMob?.let(::formatBytes) ?: "N/A",
                todayWifi = todayWifi?.let(::formatBytes) ?: "N/A",
                monthMobile = monthMob?.let(::formatBytes) ?: "N/A",
                monthWifi = monthWifi?.let(::formatBytes) ?: "N/A"
            )
        }.getOrNull()
    }

    private fun formatDurationShort(ms: Long): String {
        val totalMin = (ms / 60_000L).toInt()
        val hrs = totalMin / 60
        val mins = totalMin % 60
        return when {
            hrs > 0 -> "${hrs}h ${mins}m"
            mins > 0 -> "${mins}m"
            else -> "0m"
        }
    }
}
