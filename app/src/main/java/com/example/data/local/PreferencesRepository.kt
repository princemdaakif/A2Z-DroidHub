package com.example.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.security.TokenCipher
import com.example.ui.theme.AppAccent
import com.example.ui.theme.AppThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "a2z_droidhub_prefs"
)

@Immutable
data class UserSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = false,
    val accent: AppAccent = AppAccent.TEAL,
    val languageCode: String = "en",
    val preferredRefreshRateHz: Int = 0, // 0 = Auto, or 60 / 90 / 120 / 144
    val updateIntervalHours: Int = 6,
    val updateWifiOnly: Boolean = true,
    val updateChargingOnly: Boolean = false,
    val updateNotificationsEnabled: Boolean = true,
    val liveMonitorEnabled: Boolean = false,
    val downloadLocation: String = "APP_EXTERNAL",
    val customDnsHostname: String = "",
    val nextDnsId: String = "",
    val widgetRefreshMinutes: Int = 30,
    val widgetThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val remoteCatalogUrl: String = "",
    val lastFullChargeEpochMs: Long = 0L,
    val screenOnSinceFullMs: Long = 0L,
    // Battery alerts
    val batteryAlertLevelPct: Int = 80,
    val batteryAlertLevelEnabled: Boolean = false,
    val batteryAlertFullEnabled: Boolean = false,
    val batteryHighTempAlertEnabled: Boolean = false,
    val batteryHighTempThresholdC: Float = 42f,
    // Tools state (collapsed by default)
    val lastExpandedToolCategory: String = "",
    val recentToolIds: List<String> = emptyList(),
    val favoriteToolIds: Set<String> = emptySet(),
    val quickAccessIds: List<String> = emptyList(),
    val toolUsageCounts: Map<String, Int> = emptyMap(),
    // Cached dashboard summary for instant first-frame render
    val cachedDashboardSummaryJson: String = "",
    // Cached device snapshot summary for instant Device tab render
    val cachedDeviceSummaryJson: String = "",
    // GitHub optional token (encrypted in DataStore) + F-Droid index sync timestamp
    val hasGitHubToken: Boolean = false,
    val fdroidIndexLastSyncMs: Long = 0L,
    val izzyIndexLastSyncMs: Long = 0L,
    // Live Overlay
    val overlayEnabled: Boolean = false,
    val overlayScale: Float = 1.0f,
    val overlayAlpha: Float = 0.88f,
    // App Lock
    val appLockEnabled: Boolean = false,
    val appLockPin: String = "",
    val appLockDelaySeconds: Int = 0, // 0 = immediate, 30 = after 30s
    val lockedPackages: Set<String> = emptySet(),
    // Local VPN Ad Blocker
    val adBlockVpnEnabled: Boolean = false,
    val vpnExcludedPackages: Set<String> = emptySet(),
    val vpnBlockedCount: Long = 0L,
    // Thermal log
    val thermalMonitorEnabled: Boolean = false,
    // Screen filters (Blue light & Extra dim)
    val screenFilterEnabled: Boolean = false,
    val screenFilterWarmth: Float = 0.25f,
    val screenFilterDimAlpha: Float = 0.20f,
    // Data usage monitor
    val dataUsageCycleStartDay: Int = 1,
    val dataUsageMonthlyLimitGb: Float = 20f,
    // Updates & Notifications (Change 1)
    val lastUpdateCheckMs: Long = 0L,
    val quietHoursEnabled: Boolean = false,
    val quietHoursStartHour: Int = 22,
    val quietHoursEndHour: Int = 7,
    // Appearance, Performance & Apps/Privacy (Change 2)
    val textScaleLevel: String = "NORMAL", // SMALL, NORMAL, LARGE
    val iconStyle: String = "ROUNDED", // ROUNDED, OUTLINED
    val reduceAnimations: Boolean = false,
    val dataSaverLists: Boolean = false,
    val askBeforeInstall: Boolean = true,
    val deleteApkAfterInstall: Boolean = true,
    val favoriteDnsHostnames: Set<String> = emptySet(),
    // Easy Transfer & Automation preferences
    val deviceFriendlyName: String = "",
    val automationMasterEnabled: Boolean = true,
    val automationQuietHoursEnabled: Boolean = false,
    val automationQuietStartHour: Int = 22,
    val automationQuietEndHour: Int = 7,
    val automationBatteryGuideDismissed: Boolean = false,
    // DroidHub v2.0 & v2.1: Simple Mode, What's New, First-Run Permissions & Privacy History Default
    val simpleModeEnabled: Boolean = false,
    val lastSeenWhatsNewVersionCode: Int = 0,
    val firstRunPermissionsCompleted: Boolean = false,
    val saveRecentHistory: Boolean = false,
    val v21HistoryPurged: Boolean = false,
    // Storage Cleaner, Scanner & PDF, Price Tracker, Offline Mode
    val offlineModeEnabled: Boolean = false,
    val cleanerAgeThresholdDays: Int = 90, // 30, 90, 180
    val cleanerWeeklyNotifEnabled: Boolean = true,
    val pdfDefaultQuality: String = "MEDIUM", // LOW, MEDIUM, HIGH
    val pdfDefaultFolder: String = "Documents/DroidHub",
    val priceCheckIntervalMinutes: Int = 60, // 15, 30, 60, 360
    val priceLiveModeEnabled: Boolean = false,
    val priceAlertsEnabled: Boolean = true,
    val priceNotifyOnTargetReached: Boolean = true,
    val priceNotifyOnSignificantDrop: Boolean = true,
    val priceSignificantDropPct: Int = 10,
    val priceWifiOnly: Boolean = false,
    val priceBackInStockAlertsEnabled: Boolean = true,
    val priceQuietHoursEnabled: Boolean = false,
    val priceQuietStartHour: Int = 23,
    val priceQuietEndHour: Int = 7,
    val priceAutoWebViewFallback: Boolean = true,
    // Wallpapers Studio (completely independent — 100% keyless free APIs)
    val wallpaperDailySyncEnabled: Boolean = true,
    val wallpaperDailyNotifEnabled: Boolean = true,
    val wallpaperWifiOnly: Boolean = false,
    val wallpaperLowDataMode: Boolean = true,
    val wallpaperDefaultQuality: String = "ALL", // ALL, FHD, QHD_2K, UHD_4K
    val wallpaperAutoApplyTarget: String = "NONE", // NONE, HOME, LOCK, BOTH
    val wallpaperLastSyncMs: Long = 0L,
    val wallpaperLastDailyDate: String = "",
    val wallpaperEnabledSourcesCsv: String = "BING,NASA,WALLHAVEN,OPENVERSE,LEXICA,ARTIC,PICSUM,WIKIMEDIA,GITHUB_CURATED",
    val wallpaperRecentSearchesCsv: String = "",
    val wallpaperAutoChangeHours: Int = 24, // 1, 6, 24
    val wallpaperAutoChangeCategoriesCsv: String = "",
    val wallpaperReportedIds: Set<String> = emptySet(),
    val wallpaperGuardVersionCleaned: Int = 0,
    val wallpaperHidePeopleEnabled: Boolean = false,
    // App Store channel controls (strictly stable-only by default)
    val storeIncludeBetaDev: Boolean = false,
    val storeBetaOptInPackages: Set<String> = emptySet()
) {
    companion object {
        val DEFAULT_QUICK_ACCESS_IDS = com.example.feature.dashboard.HomeQuickToolsCatalog.DEFAULT_TOP_9_IDS
    }
}

@Singleton
class PreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tokenCipher: TokenCipher
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color_enabled")
        val ACCENT = stringPreferencesKey("accent")
        val LANGUAGE = stringPreferencesKey("language_code")
        val REFRESH_RATE_HZ = intPreferencesKey("preferred_refresh_rate_hz")
        val UPDATE_INTERVAL_HOURS = intPreferencesKey("update_interval_hours")
        val UPDATE_WIFI_ONLY = booleanPreferencesKey("update_wifi_only")
        val UPDATE_CHARGING_ONLY = booleanPreferencesKey("update_charging_only")
        val UPDATE_NOTIFS = booleanPreferencesKey("update_notifications")
        val LIVE_MONITOR = booleanPreferencesKey("live_monitor_enabled")
        val DOWNLOAD_LOCATION = stringPreferencesKey("download_location")
        val CUSTOM_DNS = stringPreferencesKey("custom_dns_hostname")
        val NEXTDNS_ID = stringPreferencesKey("nextdns_id")
        val WIDGET_REFRESH_MIN = intPreferencesKey("widget_refresh_min")
        val WIDGET_THEME = stringPreferencesKey("widget_theme_mode")
        val REMOTE_CATALOG_URL = stringPreferencesKey("remote_catalog_url")
        val LAST_FULL_CHARGE_MS = longPreferencesKey("last_full_charge_ms")
        val SCREEN_ON_SINCE_FULL_MS = longPreferencesKey("screen_on_since_full_ms")

        val BAT_ALERT_LEVEL = intPreferencesKey("battery_alert_level_pct")
        val BAT_ALERT_LEVEL_ON = booleanPreferencesKey("battery_alert_level_enabled")
        val BAT_ALERT_FULL_ON = booleanPreferencesKey("battery_alert_full_enabled")
        val BAT_TEMP_ALERT_ON = booleanPreferencesKey("battery_high_temp_alert_enabled")
        val BAT_TEMP_THRESHOLD = floatPreferencesKey("battery_high_temp_threshold_c")

        val LAST_TOOL_CAT = stringPreferencesKey("last_expanded_tool_category")
        val RECENT_TOOLS_CSV = stringPreferencesKey("recent_tool_ids_csv")
        val FAVORITE_TOOL_IDS = stringSetPreferencesKey("favorite_tool_ids")
        val QUICK_ACCESS_CSV = stringPreferencesKey("quick_access_top9_v2")
        val TOOL_USAGE_JSON = stringPreferencesKey("tool_usage_counts_json")
        val CACHED_DASHBOARD_SUMMARY = stringPreferencesKey("cached_dashboard_summary_json")
        val CACHED_DEVICE_SUMMARY = stringPreferencesKey("cached_device_summary_json")
        val ENCRYPTED_GH_TOKEN = stringPreferencesKey("encrypted_github_token")
        val FDROID_LAST_SYNC_MS = longPreferencesKey("fdroid_index_last_sync_ms")
        val IZZY_LAST_SYNC_MS = longPreferencesKey("izzy_index_last_sync_ms")

        val OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val OVERLAY_SCALE = floatPreferencesKey("overlay_scale")
        val OVERLAY_ALPHA = floatPreferencesKey("overlay_alpha")

        val APPLOCK_ENABLED = booleanPreferencesKey("applock_enabled")
        val APPLOCK_PIN = stringPreferencesKey("applock_pin")
        val APPLOCK_DELAY = intPreferencesKey("applock_delay_sec")
        val APPLOCK_PKGS = stringSetPreferencesKey("applock_packages")

        val VPN_ENABLED = booleanPreferencesKey("vpn_adblock_enabled")
        val VPN_EXCLUDED = stringSetPreferencesKey("vpn_excluded_packages")
        val VPN_BLOCKED_COUNT = longPreferencesKey("vpn_blocked_count")

        val THERMAL_MONITOR = booleanPreferencesKey("thermal_monitor_enabled")

        val SCREEN_FILTER_ON = booleanPreferencesKey("screen_filter_enabled")
        val SCREEN_FILTER_WARMTH = floatPreferencesKey("screen_filter_warmth")
        val SCREEN_FILTER_DIM = floatPreferencesKey("screen_filter_dim_alpha")

        val DATA_CYCLE_DAY = intPreferencesKey("data_usage_cycle_day")
        val DATA_LIMIT_GB = floatPreferencesKey("data_usage_limit_gb")

        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val QUIET_HOURS_ON = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_HOURS_START = intPreferencesKey("quiet_hours_start_hour")
        val QUIET_HOURS_END = intPreferencesKey("quiet_hours_end_hour")

        val TEXT_SCALE_LEVEL = stringPreferencesKey("text_scale_level")
        val ICON_STYLE = stringPreferencesKey("icon_style")
        val REDUCE_ANIMATIONS = booleanPreferencesKey("reduce_animations")
        val DATA_SAVER_LISTS = booleanPreferencesKey("data_saver_lists")
        val ASK_BEFORE_INSTALL = booleanPreferencesKey("ask_before_install")
        val DELETE_APK_AFTER_INSTALL = booleanPreferencesKey("delete_apk_after_install")
        val FAVORITE_DNS_HOSTNAMES = stringSetPreferencesKey("favorite_dns_hostnames")
        val DEVICE_FRIENDLY_NAME = stringPreferencesKey("device_friendly_name")
        val AUTOMATION_MASTER_ENABLED = booleanPreferencesKey("automation_master_enabled")
        val AUTOMATION_QUIET_ON = booleanPreferencesKey("automation_quiet_hours_enabled")
        val AUTOMATION_QUIET_START = intPreferencesKey("automation_quiet_start_hour")
        val AUTOMATION_QUIET_END = intPreferencesKey("automation_quiet_end_hour")
        val AUTOMATION_BATTERY_GUIDE_DISMISSED = booleanPreferencesKey("automation_battery_guide_dismissed")
        val SIMPLE_MODE_ENABLED = booleanPreferencesKey("simple_mode_enabled")
        val LAST_SEEN_WHATS_NEW_VERSION = intPreferencesKey("last_seen_whats_new_version_code")
        val FIRST_RUN_PERMS_COMPLETED = booleanPreferencesKey("first_run_permissions_completed")
        val SAVE_RECENT_HISTORY = booleanPreferencesKey("save_recent_history")
        val V21_HISTORY_PURGED = booleanPreferencesKey("v21_history_purged")
        val OFFLINE_MODE_ENABLED = booleanPreferencesKey("offline_mode_enabled")
        val CLEANER_AGE_THRESHOLD_DAYS = intPreferencesKey("cleaner_age_threshold_days")
        val CLEANER_WEEKLY_NOTIF_ENABLED = booleanPreferencesKey("cleaner_weekly_notif_enabled")
        val PDF_DEFAULT_QUALITY = stringPreferencesKey("pdf_default_quality")
        val PDF_DEFAULT_FOLDER = stringPreferencesKey("pdf_default_folder")
        val PRICE_CHECK_INTERVAL_MINUTES = intPreferencesKey("price_check_interval_minutes")
        val PRICE_LIVE_MODE_ENABLED = booleanPreferencesKey("price_live_mode_enabled")
        val PRICE_ALERTS_ENABLED = booleanPreferencesKey("price_alerts_enabled")
        val PRICE_NOTIFY_TARGET_REACHED = booleanPreferencesKey("price_notify_target_reached")
        val PRICE_NOTIFY_SIGNIFICANT_DROP = booleanPreferencesKey("price_notify_significant_drop")
        val PRICE_SIGNIFICANT_DROP_PCT = intPreferencesKey("price_significant_drop_pct")
        val PRICE_WIFI_ONLY = booleanPreferencesKey("price_wifi_only")
        val PRICE_BACK_IN_STOCK_ALERTS = booleanPreferencesKey("price_back_in_stock_alerts")
        val PRICE_QUIET_HOURS_ENABLED = booleanPreferencesKey("price_quiet_hours_enabled")
        val PRICE_QUIET_START_HOUR = intPreferencesKey("price_quiet_start_hour")
        val PRICE_QUIET_END_HOUR = intPreferencesKey("price_quiet_end_hour")
        val PRICE_AUTO_WEBVIEW_FALLBACK = booleanPreferencesKey("price_auto_webview_fallback")
        val WP_DAILY_SYNC_ENABLED = booleanPreferencesKey("wp_daily_sync_enabled")
        val WP_DAILY_NOTIF_ENABLED = booleanPreferencesKey("wp_daily_notif_enabled")
        val WP_WIFI_ONLY = booleanPreferencesKey("wp_wifi_only")
        val WP_LOW_DATA_MODE = booleanPreferencesKey("wp_low_data_mode")
        val WP_DEFAULT_QUALITY = stringPreferencesKey("wp_default_quality")
        val WP_AUTO_APPLY_TARGET = stringPreferencesKey("wp_auto_apply_target")
        val WP_LAST_SYNC_MS = longPreferencesKey("wp_last_sync_ms")
        val WP_LAST_DAILY_DATE = stringPreferencesKey("wp_last_daily_date")
        val WP_ENABLED_SOURCES_CSV = stringPreferencesKey("wp_enabled_sources_csv")
        val WP_RECENT_SEARCHES_CSV = stringPreferencesKey("wp_recent_searches_csv")
        val WP_AUTO_CHANGE_HOURS = intPreferencesKey("wp_auto_change_hours")
        val WP_AUTO_CHANGE_CATS_CSV = stringPreferencesKey("wp_auto_change_cats_csv")
        val WP_REPORTED_IDS = stringSetPreferencesKey("wp_reported_ids")
        val WP_GUARD_VERSION_CLEANED = intPreferencesKey("wp_guard_version_cleaned")
        val WP_HIDE_PEOPLE_ENABLED = booleanPreferencesKey("wp_hide_people_enabled")
        val STORE_INCLUDE_BETA_DEV = booleanPreferencesKey("store_include_beta_dev")
        val STORE_BETA_OPT_IN_PKGS = stringSetPreferencesKey("store_beta_opt_in_packages")
    }

    val settingsFlow: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.SYSTEM,
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR] ?: false,
            accent = AppAccent.fromStoredName(prefs[Keys.ACCENT]),
            languageCode = prefs[Keys.LANGUAGE] ?: "en",
            preferredRefreshRateHz = prefs[Keys.REFRESH_RATE_HZ] ?: 0,
            updateIntervalHours = prefs[Keys.UPDATE_INTERVAL_HOURS] ?: 6,
            updateWifiOnly = prefs[Keys.UPDATE_WIFI_ONLY] ?: true,
            updateChargingOnly = prefs[Keys.UPDATE_CHARGING_ONLY] ?: false,
            updateNotificationsEnabled = prefs[Keys.UPDATE_NOTIFS] ?: true,
            liveMonitorEnabled = prefs[Keys.LIVE_MONITOR] ?: false,
            downloadLocation = prefs[Keys.DOWNLOAD_LOCATION] ?: "APP_EXTERNAL",
            customDnsHostname = prefs[Keys.CUSTOM_DNS] ?: "",
            nextDnsId = prefs[Keys.NEXTDNS_ID] ?: "",
            widgetRefreshMinutes = prefs[Keys.WIDGET_REFRESH_MIN] ?: 30,
            widgetThemeMode = prefs[Keys.WIDGET_THEME]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.SYSTEM,
            remoteCatalogUrl = prefs[Keys.REMOTE_CATALOG_URL] ?: "",
            lastFullChargeEpochMs = prefs[Keys.LAST_FULL_CHARGE_MS] ?: 0L,
            screenOnSinceFullMs = prefs[Keys.SCREEN_ON_SINCE_FULL_MS] ?: 0L,
            batteryAlertLevelPct = prefs[Keys.BAT_ALERT_LEVEL] ?: 80,
            batteryAlertLevelEnabled = prefs[Keys.BAT_ALERT_LEVEL_ON] ?: false,
            batteryAlertFullEnabled = prefs[Keys.BAT_ALERT_FULL_ON] ?: false,
            batteryHighTempAlertEnabled = prefs[Keys.BAT_TEMP_ALERT_ON] ?: false,
            batteryHighTempThresholdC = prefs[Keys.BAT_TEMP_THRESHOLD] ?: 42f,
            lastExpandedToolCategory = prefs[Keys.LAST_TOOL_CAT] ?: "",
            recentToolIds = if (prefs[Keys.SAVE_RECENT_HISTORY] == true) {
                prefs[Keys.RECENT_TOOLS_CSV]
                    ?.split(",")
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?: emptyList()
            } else emptyList(),
            favoriteToolIds = prefs[Keys.FAVORITE_TOOL_IDS] ?: emptySet(),
            quickAccessIds = prefs[Keys.QUICK_ACCESS_CSV]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList(),
            toolUsageCounts = if (prefs[Keys.SAVE_RECENT_HISTORY] == true) {
                parseUsageMap(prefs[Keys.TOOL_USAGE_JSON])
            } else emptyMap(),
            cachedDashboardSummaryJson = prefs[Keys.CACHED_DASHBOARD_SUMMARY] ?: "",
            cachedDeviceSummaryJson = prefs[Keys.CACHED_DEVICE_SUMMARY] ?: "",
            hasGitHubToken = !prefs[Keys.ENCRYPTED_GH_TOKEN].isNullOrBlank(),
            fdroidIndexLastSyncMs = prefs[Keys.FDROID_LAST_SYNC_MS] ?: 0L,
            izzyIndexLastSyncMs = prefs[Keys.IZZY_LAST_SYNC_MS] ?: 0L,
            overlayEnabled = prefs[Keys.OVERLAY_ENABLED] ?: false,
            overlayScale = prefs[Keys.OVERLAY_SCALE] ?: 1.0f,
            overlayAlpha = prefs[Keys.OVERLAY_ALPHA] ?: 0.88f,
            appLockEnabled = prefs[Keys.APPLOCK_ENABLED] ?: false,
            appLockPin = prefs[Keys.APPLOCK_PIN] ?: "",
            appLockDelaySeconds = prefs[Keys.APPLOCK_DELAY] ?: 0,
            lockedPackages = prefs[Keys.APPLOCK_PKGS] ?: emptySet(),
            adBlockVpnEnabled = prefs[Keys.VPN_ENABLED] ?: false,
            vpnExcludedPackages = prefs[Keys.VPN_EXCLUDED] ?: emptySet(),
            vpnBlockedCount = prefs[Keys.VPN_BLOCKED_COUNT] ?: 0L,
            thermalMonitorEnabled = prefs[Keys.THERMAL_MONITOR] ?: false,
            screenFilterEnabled = prefs[Keys.SCREEN_FILTER_ON] ?: false,
            screenFilterWarmth = prefs[Keys.SCREEN_FILTER_WARMTH] ?: 0.25f,
            screenFilterDimAlpha = prefs[Keys.SCREEN_FILTER_DIM] ?: 0.20f,
            dataUsageCycleStartDay = prefs[Keys.DATA_CYCLE_DAY] ?: 1,
            dataUsageMonthlyLimitGb = prefs[Keys.DATA_LIMIT_GB] ?: 20f,
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            quietHoursEnabled = prefs[Keys.QUIET_HOURS_ON] ?: false,
            quietHoursStartHour = prefs[Keys.QUIET_HOURS_START] ?: 22,
            quietHoursEndHour = prefs[Keys.QUIET_HOURS_END] ?: 7,
            textScaleLevel = prefs[Keys.TEXT_SCALE_LEVEL] ?: "NORMAL",
            iconStyle = prefs[Keys.ICON_STYLE] ?: "ROUNDED",
            reduceAnimations = prefs[Keys.REDUCE_ANIMATIONS] ?: false,
            dataSaverLists = prefs[Keys.DATA_SAVER_LISTS] ?: false,
            askBeforeInstall = prefs[Keys.ASK_BEFORE_INSTALL] ?: true,
            deleteApkAfterInstall = prefs[Keys.DELETE_APK_AFTER_INSTALL] ?: true,
            favoriteDnsHostnames = prefs[Keys.FAVORITE_DNS_HOSTNAMES] ?: setOf("dns.adguard-dns.com", "one.one.one.one"),
            deviceFriendlyName = prefs[Keys.DEVICE_FRIENDLY_NAME] ?: "",
            automationMasterEnabled = prefs[Keys.AUTOMATION_MASTER_ENABLED] ?: true,
            automationQuietHoursEnabled = prefs[Keys.AUTOMATION_QUIET_ON] ?: false,
            automationQuietStartHour = prefs[Keys.AUTOMATION_QUIET_START] ?: 22,
            automationQuietEndHour = prefs[Keys.AUTOMATION_QUIET_END] ?: 7,
            automationBatteryGuideDismissed = prefs[Keys.AUTOMATION_BATTERY_GUIDE_DISMISSED] ?: false,
            simpleModeEnabled = prefs[Keys.SIMPLE_MODE_ENABLED] ?: false,
            lastSeenWhatsNewVersionCode = prefs[Keys.LAST_SEEN_WHATS_NEW_VERSION] ?: 0,
            firstRunPermissionsCompleted = prefs[Keys.FIRST_RUN_PERMS_COMPLETED] ?: false,
            saveRecentHistory = prefs[Keys.SAVE_RECENT_HISTORY] ?: false,
            v21HistoryPurged = prefs[Keys.V21_HISTORY_PURGED] ?: false,
            offlineModeEnabled = prefs[Keys.OFFLINE_MODE_ENABLED] ?: false,
            cleanerAgeThresholdDays = (prefs[Keys.CLEANER_AGE_THRESHOLD_DAYS] ?: 90).takeIf { it in setOf(30, 90, 180) } ?: 90,
            cleanerWeeklyNotifEnabled = prefs[Keys.CLEANER_WEEKLY_NOTIF_ENABLED] ?: true,
            pdfDefaultQuality = prefs[Keys.PDF_DEFAULT_QUALITY] ?: "MEDIUM",
            pdfDefaultFolder = prefs[Keys.PDF_DEFAULT_FOLDER]?.ifBlank { "Documents/DroidHub" } ?: "Documents/DroidHub",
            priceCheckIntervalMinutes = (prefs[Keys.PRICE_CHECK_INTERVAL_MINUTES] ?: 60).takeIf { it in setOf(15, 30, 60, 360) } ?: 60,
            priceLiveModeEnabled = prefs[Keys.PRICE_LIVE_MODE_ENABLED] ?: false,
            priceAlertsEnabled = prefs[Keys.PRICE_ALERTS_ENABLED] ?: true,
            priceNotifyOnTargetReached = prefs[Keys.PRICE_NOTIFY_TARGET_REACHED] ?: true,
            priceNotifyOnSignificantDrop = prefs[Keys.PRICE_NOTIFY_SIGNIFICANT_DROP] ?: true,
            priceSignificantDropPct = (prefs[Keys.PRICE_SIGNIFICANT_DROP_PCT] ?: 10).coerceIn(3, 50),
            priceWifiOnly = prefs[Keys.PRICE_WIFI_ONLY] ?: false,
            priceBackInStockAlertsEnabled = prefs[Keys.PRICE_BACK_IN_STOCK_ALERTS] ?: true,
            priceQuietHoursEnabled = prefs[Keys.PRICE_QUIET_HOURS_ENABLED] ?: false,
            priceQuietStartHour = (prefs[Keys.PRICE_QUIET_START_HOUR] ?: 23).coerceIn(0, 23),
            priceQuietEndHour = (prefs[Keys.PRICE_QUIET_END_HOUR] ?: 7).coerceIn(0, 23),
            priceAutoWebViewFallback = prefs[Keys.PRICE_AUTO_WEBVIEW_FALLBACK] ?: true,
            wallpaperDailySyncEnabled = prefs[Keys.WP_DAILY_SYNC_ENABLED] ?: true,
            wallpaperDailyNotifEnabled = prefs[Keys.WP_DAILY_NOTIF_ENABLED] ?: true,
            wallpaperWifiOnly = prefs[Keys.WP_WIFI_ONLY] ?: false,
            wallpaperLowDataMode = prefs[Keys.WP_LOW_DATA_MODE] ?: true,
            wallpaperDefaultQuality = prefs[Keys.WP_DEFAULT_QUALITY] ?: "ALL",
            wallpaperAutoApplyTarget = prefs[Keys.WP_AUTO_APPLY_TARGET] ?: "NONE",
            wallpaperLastSyncMs = prefs[Keys.WP_LAST_SYNC_MS] ?: 0L,
            wallpaperLastDailyDate = prefs[Keys.WP_LAST_DAILY_DATE] ?: "",
            wallpaperEnabledSourcesCsv = prefs[Keys.WP_ENABLED_SOURCES_CSV]
                ?.takeIf { it.isNotBlank() }
                ?: "BING,NASA,WALLHAVEN,OPENVERSE,LEXICA,ARTIC,PICSUM,WIKIMEDIA,GITHUB_CURATED",
            wallpaperRecentSearchesCsv = prefs[Keys.WP_RECENT_SEARCHES_CSV] ?: "",
            wallpaperAutoChangeHours = (prefs[Keys.WP_AUTO_CHANGE_HOURS] ?: 24).takeIf { it in setOf(1, 6, 24) } ?: 24,
            wallpaperAutoChangeCategoriesCsv = prefs[Keys.WP_AUTO_CHANGE_CATS_CSV] ?: "",
            wallpaperReportedIds = prefs[Keys.WP_REPORTED_IDS] ?: emptySet(),
            wallpaperGuardVersionCleaned = prefs[Keys.WP_GUARD_VERSION_CLEANED] ?: 0,
            wallpaperHidePeopleEnabled = prefs[Keys.WP_HIDE_PEOPLE_ENABLED] ?: false,
            storeIncludeBetaDev = prefs[Keys.STORE_INCLUDE_BETA_DEV] ?: false,
            storeBetaOptInPackages = prefs[Keys.STORE_BETA_OPT_IN_PKGS] ?: emptySet()
        )
    }

    suspend fun getSnapshot(): UserSettings = settingsFlow.first()

    suspend fun setThemeMode(mode: AppThemeMode) { context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name } }
    suspend fun setDynamicColorEnabled(enabled: Boolean) { context.settingsDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled } }
    suspend fun setAccent(accent: AppAccent) { context.settingsDataStore.edit { it[Keys.ACCENT] = accent.name } }
    suspend fun setQuickAccessIds(ids: List<String>) {
        val cleaned = ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(com.example.feature.dashboard.HomeQuickToolsCatalog.MAX_USEFUL_TOOLS)
        context.settingsDataStore.edit {
            it[Keys.QUICK_ACCESS_CSV] = cleaned.joinToString(",")
        }
    }
    suspend fun setLanguage(code: String) { context.settingsDataStore.edit { it[Keys.LANGUAGE] = code } }
    suspend fun setPreferredRefreshRateHz(hz: Int) { context.settingsDataStore.edit { it[Keys.REFRESH_RATE_HZ] = hz } }
    suspend fun setUpdateIntervalHours(hours: Int) { context.settingsDataStore.edit { it[Keys.UPDATE_INTERVAL_HOURS] = hours } }
    suspend fun setUpdateConstraints(wifiOnly: Boolean, chargingOnly: Boolean) {
        context.settingsDataStore.edit {
            it[Keys.UPDATE_WIFI_ONLY] = wifiOnly
            it[Keys.UPDATE_CHARGING_ONLY] = chargingOnly
        }
    }
    suspend fun setUpdateNotificationsEnabled(enabled: Boolean) { context.settingsDataStore.edit { it[Keys.UPDATE_NOTIFS] = enabled } }
    suspend fun setLastUpdateCheckMs(epochMs: Long) { context.settingsDataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = epochMs } }
    suspend fun setQuietHours(enabled: Boolean? = null, startHour: Int? = null, endHour: Int? = null) {
        context.settingsDataStore.edit { p ->
            enabled?.let { p[Keys.QUIET_HOURS_ON] = it }
            startHour?.let { p[Keys.QUIET_HOURS_START] = it.coerceIn(0, 23) }
            endHour?.let { p[Keys.QUIET_HOURS_END] = it.coerceIn(0, 23) }
        }
    }
    suspend fun setTextScaleLevel(level: String) { context.settingsDataStore.edit { it[Keys.TEXT_SCALE_LEVEL] = level } }
    suspend fun setIconStyle(style: String) { context.settingsDataStore.edit { it[Keys.ICON_STYLE] = style } }
    suspend fun setReduceAnimations(enabled: Boolean) { context.settingsDataStore.edit { it[Keys.REDUCE_ANIMATIONS] = enabled } }
    suspend fun setDataSaverLists(enabled: Boolean) { context.settingsDataStore.edit { it[Keys.DATA_SAVER_LISTS] = enabled } }
    suspend fun setAskBeforeInstall(enabled: Boolean) { context.settingsDataStore.edit { it[Keys.ASK_BEFORE_INSTALL] = enabled } }
    suspend fun setDeleteApkAfterInstall(enabled: Boolean) { context.settingsDataStore.edit { it[Keys.DELETE_APK_AFTER_INSTALL] = enabled } }
    suspend fun toggleFavoriteDnsHostname(hostname: String) {
        context.settingsDataStore.edit { prefs ->
            val current = (prefs[Keys.FAVORITE_DNS_HOSTNAMES] ?: setOf("dns.adguard-dns.com", "one.one.one.one")).toMutableSet()
            if (hostname in current) current.remove(hostname) else current.add(hostname)
            prefs[Keys.FAVORITE_DNS_HOSTNAMES] = current
        }
    }
    suspend fun setDeviceFriendlyName(name: String) {
        context.settingsDataStore.edit { it[Keys.DEVICE_FRIENDLY_NAME] = name.trim().take(32) }
    }
    suspend fun setAutomationMasterEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTOMATION_MASTER_ENABLED] = enabled }
    }
    suspend fun setAutomationQuietHours(enabled: Boolean? = null, startHour: Int? = null, endHour: Int? = null) {
        context.settingsDataStore.edit { p ->
            enabled?.let { p[Keys.AUTOMATION_QUIET_ON] = it }
            startHour?.let { p[Keys.AUTOMATION_QUIET_START] = it.coerceIn(0, 23) }
            endHour?.let { p[Keys.AUTOMATION_QUIET_END] = it.coerceIn(0, 23) }
        }
    }
    suspend fun setAutomationBatteryGuideDismissed(dismissed: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTOMATION_BATTERY_GUIDE_DISMISSED] = dismissed }
    }
    suspend fun setSimpleModeEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SIMPLE_MODE_ENABLED] = enabled }
    }
    suspend fun markWhatsNewSeen(versionCode: Int) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.LAST_SEEN_WHATS_NEW_VERSION] ?: 0
            if (versionCode > current) prefs[Keys.LAST_SEEN_WHATS_NEW_VERSION] = versionCode
        }
    }
    suspend fun setFirstRunPermissionsCompleted(completed: Boolean) {
        context.settingsDataStore.edit { it[Keys.FIRST_RUN_PERMS_COMPLETED] = completed }
    }
    suspend fun setSaveRecentHistory(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SAVE_RECENT_HISTORY] = enabled
            if (!enabled) {
                prefs.remove(Keys.RECENT_TOOLS_CSV)
                prefs.remove(Keys.TOOL_USAGE_JSON)
            }
        }
    }
    suspend fun purgeLegacyHistoryOnce(onClearSearchDb: suspend () -> Unit) {
        var shouldClearDb = false
        context.settingsDataStore.edit { prefs ->
            if (prefs[Keys.V21_HISTORY_PURGED] != true) {
                prefs.remove(Keys.RECENT_TOOLS_CSV)
                prefs.remove(Keys.TOOL_USAGE_JSON)
                prefs[Keys.V21_HISTORY_PURGED] = true
                shouldClearDb = true
            }
        }
        if (shouldClearDb) {
            runCatching { onClearSearchDb() }
        }
    }
    suspend fun setOfflineModeEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.OFFLINE_MODE_ENABLED] = enabled }
    }
    suspend fun setCleanerSettings(ageDays: Int? = null, weeklyNotifEnabled: Boolean? = null) {
        context.settingsDataStore.edit { p ->
            ageDays?.let { d -> p[Keys.CLEANER_AGE_THRESHOLD_DAYS] = if (d in setOf(30, 90, 180)) d else 90 }
            weeklyNotifEnabled?.let { p[Keys.CLEANER_WEEKLY_NOTIF_ENABLED] = it }
        }
    }
    suspend fun setPdfSettings(defaultQuality: String? = null, defaultFolder: String? = null) {
        context.settingsDataStore.edit { p ->
            defaultQuality?.let { q -> p[Keys.PDF_DEFAULT_QUALITY] = if (q in setOf("LOW", "MEDIUM", "HIGH")) q else "MEDIUM" }
            defaultFolder?.let { f -> p[Keys.PDF_DEFAULT_FOLDER] = f.trim().ifBlank { "Documents/DroidHub" } }
        }
    }
    suspend fun setPriceTrackerSettings(
        intervalMinutes: Int? = null,
        liveModeEnabled: Boolean? = null,
        alertsEnabled: Boolean? = null,
        notifyOnTargetReached: Boolean? = null,
        notifyOnSignificantDrop: Boolean? = null,
        significantDropPct: Int? = null,
        wifiOnly: Boolean? = null,
        backInStockAlertsEnabled: Boolean? = null,
        quietHoursEnabled: Boolean? = null,
        quietStartHour: Int? = null,
        quietEndHour: Int? = null,
        autoWebViewFallback: Boolean? = null
    ) {
        context.settingsDataStore.edit { p ->
            intervalMinutes?.let { m -> p[Keys.PRICE_CHECK_INTERVAL_MINUTES] = if (m in setOf(15, 30, 60, 360)) m else 60 }
            liveModeEnabled?.let { p[Keys.PRICE_LIVE_MODE_ENABLED] = it }
            alertsEnabled?.let { p[Keys.PRICE_ALERTS_ENABLED] = it }
            notifyOnTargetReached?.let { p[Keys.PRICE_NOTIFY_TARGET_REACHED] = it }
            notifyOnSignificantDrop?.let { p[Keys.PRICE_NOTIFY_SIGNIFICANT_DROP] = it }
            significantDropPct?.let { pct -> p[Keys.PRICE_SIGNIFICANT_DROP_PCT] = pct.coerceIn(3, 50) }
            wifiOnly?.let { p[Keys.PRICE_WIFI_ONLY] = it }
            backInStockAlertsEnabled?.let { p[Keys.PRICE_BACK_IN_STOCK_ALERTS] = it }
            quietHoursEnabled?.let { p[Keys.PRICE_QUIET_HOURS_ENABLED] = it }
            quietStartHour?.let { p[Keys.PRICE_QUIET_START_HOUR] = it.coerceIn(0, 23) }
            quietEndHour?.let { p[Keys.PRICE_QUIET_END_HOUR] = it.coerceIn(0, 23) }
            autoWebViewFallback?.let { p[Keys.PRICE_AUTO_WEBVIEW_FALLBACK] = it }
        }
    }
    suspend fun setWallpaperSettings(
        dailySyncEnabled: Boolean? = null,
        dailyNotifEnabled: Boolean? = null,
        wifiOnly: Boolean? = null,
        lowDataMode: Boolean? = null,
        defaultQuality: String? = null,
        autoApplyTarget: String? = null,
        lastSyncMs: Long? = null,
        lastDailyDate: String? = null,
        enabledSourcesCsv: String? = null,
        recentSearchesCsv: String? = null,
        autoChangeHours: Int? = null,
        autoChangeCategoriesCsv: String? = null,
        hidePeopleEnabled: Boolean? = null
    ) {
        context.settingsDataStore.edit { p ->
            dailySyncEnabled?.let { p[Keys.WP_DAILY_SYNC_ENABLED] = it }
            dailyNotifEnabled?.let { p[Keys.WP_DAILY_NOTIF_ENABLED] = it }
            wifiOnly?.let { p[Keys.WP_WIFI_ONLY] = it }
            lowDataMode?.let { p[Keys.WP_LOW_DATA_MODE] = it }
            defaultQuality?.let { q -> p[Keys.WP_DEFAULT_QUALITY] = if (q in setOf("ALL", "FHD", "QHD_2K", "UHD_4K")) q else "ALL" }
            autoApplyTarget?.let { t -> p[Keys.WP_AUTO_APPLY_TARGET] = if (t in setOf("NONE", "HOME", "LOCK", "BOTH")) t else "NONE" }
            lastSyncMs?.let { p[Keys.WP_LAST_SYNC_MS] = it }
            lastDailyDate?.let { p[Keys.WP_LAST_DAILY_DATE] = it }
            enabledSourcesCsv?.let { p[Keys.WP_ENABLED_SOURCES_CSV] = it }
            recentSearchesCsv?.let { p[Keys.WP_RECENT_SEARCHES_CSV] = it }
            autoChangeHours?.let { h -> p[Keys.WP_AUTO_CHANGE_HOURS] = if (h in setOf(1, 6, 24)) h else 24 }
            autoChangeCategoriesCsv?.let { p[Keys.WP_AUTO_CHANGE_CATS_CSV] = it }
            hidePeopleEnabled?.let { p[Keys.WP_HIDE_PEOPLE_ENABLED] = it }
        }
    }

    suspend fun reportWallpaperId(wallpaperId: String) {
        val clean = wallpaperId.trim()
        if (clean.isEmpty()) return
        context.settingsDataStore.edit { p ->
            val current = (p[Keys.WP_REPORTED_IDS] ?: emptySet()).toMutableSet()
            current += clean
            p[Keys.WP_REPORTED_IDS] = current
        }
    }

    suspend fun setWallpaperGuardVersionCleaned(version: Int) {
        context.settingsDataStore.edit { p ->
            p[Keys.WP_GUARD_VERSION_CLEANED] = version
        }
    }

    suspend fun setStoreIncludeBetaDev(enabled: Boolean) {
        context.settingsDataStore.edit { p ->
            p[Keys.STORE_INCLUDE_BETA_DEV] = enabled
        }
    }

    suspend fun setPackageBetaOptIn(packageName: String, enabled: Boolean) {
        val clean = packageName.trim()
        if (clean.isEmpty()) return
        context.settingsDataStore.edit { p ->
            val current = (p[Keys.STORE_BETA_OPT_IN_PKGS] ?: emptySet()).toMutableSet()
            if (enabled) current.add(clean) else current.remove(clean)
            p[Keys.STORE_BETA_OPT_IN_PKGS] = current
        }
    }
    suspend fun clearToolHistory() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.RECENT_TOOLS_CSV)
            prefs.remove(Keys.TOOL_USAGE_JSON)
        }
    }
    suspend fun resetAllPreferences() {
        cachedDecryptedToken = ""
        context.settingsDataStore.edit { it.clear() }
    }

    suspend fun setLiveMonitorEnabled(enabled: Boolean) { context.settingsDataStore.edit { it[Keys.LIVE_MONITOR] = enabled } }
    suspend fun setDownloadLocation(location: String) { context.settingsDataStore.edit { it[Keys.DOWNLOAD_LOCATION] = location } }
    suspend fun setCustomDnsHostname(hostname: String) { context.settingsDataStore.edit { it[Keys.CUSTOM_DNS] = hostname } }
    suspend fun setNextDnsId(id: String) { context.settingsDataStore.edit { it[Keys.NEXTDNS_ID] = id } }

    suspend fun setBatteryAlerts(
        levelPct: Int? = null,
        levelEnabled: Boolean? = null,
        fullEnabled: Boolean? = null,
        highTempEnabled: Boolean? = null,
        highTempThresholdC: Float? = null
    ) {
        context.settingsDataStore.edit { p ->
            levelPct?.let { p[Keys.BAT_ALERT_LEVEL] = it.coerceIn(50, 99) }
            levelEnabled?.let { p[Keys.BAT_ALERT_LEVEL_ON] = it }
            fullEnabled?.let { p[Keys.BAT_ALERT_FULL_ON] = it }
            highTempEnabled?.let { p[Keys.BAT_TEMP_ALERT_ON] = it }
            highTempThresholdC?.let { p[Keys.BAT_TEMP_THRESHOLD] = it.coerceIn(35f, 55f) }
        }
    }

    suspend fun setLastExpandedToolCategory(cat: String) {
        context.settingsDataStore.edit { it[Keys.LAST_TOOL_CAT] = cat }
    }

    suspend fun recordRecentTool(toolId: String) {
        context.settingsDataStore.edit { prefs ->
            if (prefs[Keys.SAVE_RECENT_HISTORY] != true) return@edit
            val current = prefs[Keys.RECENT_TOOLS_CSV]
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() && it != toolId }
                ?: emptyList()
            val updated = (listOf(toolId) + current).take(5)
            prefs[Keys.RECENT_TOOLS_CSV] = updated.joinToString(",")

            val counts = parseUsageMap(prefs[Keys.TOOL_USAGE_JSON]).toMutableMap()
            counts[toolId] = (counts[toolId] ?: 0) + 1
            val json = JSONObject()
            counts.forEach { (k, v) -> json.put(k, v) }
            prefs[Keys.TOOL_USAGE_JSON] = json.toString()
        }
    }

    suspend fun toggleFavoriteTool(toolId: String) {
        context.settingsDataStore.edit { prefs ->
            val current = (prefs[Keys.FAVORITE_TOOL_IDS] ?: emptySet()).toMutableSet()
            if (toolId in current) current.remove(toolId) else current.add(toolId)
            prefs[Keys.FAVORITE_TOOL_IDS] = current
        }
    }

    suspend fun setCachedDashboardSummary(json: String) {
        context.settingsDataStore.edit { it[Keys.CACHED_DASHBOARD_SUMMARY] = json }
    }

    suspend fun setCachedDeviceSummary(json: String) {
        context.settingsDataStore.edit { it[Keys.CACHED_DEVICE_SUMMARY] = json }
    }

    suspend fun setFdroidIndexLastSyncMs(epochMs: Long) {
        context.settingsDataStore.edit { it[Keys.FDROID_LAST_SYNC_MS] = epochMs }
    }

    suspend fun setIzzyIndexLastSyncMs(epochMs: Long) {
        context.settingsDataStore.edit { it[Keys.IZZY_LAST_SYNC_MS] = epochMs }
    }

    @Volatile
    private var cachedDecryptedToken: String? = null

    suspend fun setGitHubToken(rawToken: String) {
        val trimmed = rawToken.trim()
        val encrypted = if (trimmed.isEmpty()) "" else tokenCipher.encrypt(trimmed)
        cachedDecryptedToken = trimmed
        context.settingsDataStore.edit { prefs ->
            if (encrypted.isEmpty()) prefs.remove(Keys.ENCRYPTED_GH_TOKEN)
            else prefs[Keys.ENCRYPTED_GH_TOKEN] = encrypted
        }
    }

    suspend fun getDecryptedGitHubToken(): String {
        cachedDecryptedToken?.let { return it }
        val enc = context.settingsDataStore.data.first()[Keys.ENCRYPTED_GH_TOKEN].orEmpty()
        val dec = if (enc.isBlank()) "" else tokenCipher.decrypt(enc)
        cachedDecryptedToken = dec
        return dec
    }

    fun getCachedGitHubTokenSync(): String = cachedDecryptedToken.orEmpty()

    private fun parseUsageMap(raw: String?): Map<String, Int> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                result[k] = obj.optInt(k, 0)
            }
            result
        }.getOrDefault(emptyMap())
    }

    suspend fun setOverlayConfig(enabled: Boolean? = null, scale: Float? = null, alpha: Float? = null) {
        context.settingsDataStore.edit { p ->
            enabled?.let { p[Keys.OVERLAY_ENABLED] = it }
            scale?.let { p[Keys.OVERLAY_SCALE] = it.coerceIn(0.75f, 1.4f) }
            alpha?.let { p[Keys.OVERLAY_ALPHA] = it.coerceIn(0.4f, 1.0f) }
        }
    }

    suspend fun setAppLockConfig(
        enabled: Boolean? = null,
        pin: String? = null,
        delaySeconds: Int? = null,
        lockedPackages: Set<String>? = null
    ) {
        context.settingsDataStore.edit { p ->
            enabled?.let { p[Keys.APPLOCK_ENABLED] = it }
            pin?.let { raw ->
                val clean = raw.trim()
                p[Keys.APPLOCK_PIN] = when {
                    clean.isBlank() -> ""
                    com.example.core.security.SecurityPinHasher.isHashed(clean) -> clean
                    else -> com.example.core.security.SecurityPinHasher.hashPin(clean)
                }
            }
            delaySeconds?.let { p[Keys.APPLOCK_DELAY] = it }
            lockedPackages?.let { p[Keys.APPLOCK_PKGS] = it }
        }
    }

    suspend fun setVpnConfig(enabled: Boolean? = null, excludedPackages: Set<String>? = null) {
        context.settingsDataStore.edit { p ->
            enabled?.let { p[Keys.VPN_ENABLED] = it }
            excludedPackages?.let { p[Keys.VPN_EXCLUDED] = it }
        }
    }

    suspend fun incrementVpnBlockedCount(delta: Long = 1L) {
        context.settingsDataStore.edit { p ->
            p[Keys.VPN_BLOCKED_COUNT] = (p[Keys.VPN_BLOCKED_COUNT] ?: 0L) + delta
        }
    }

    suspend fun setThermalMonitorEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.THERMAL_MONITOR] = enabled }
    }

    suspend fun setScreenFilterConfig(enabled: Boolean? = null, warmth: Float? = null, dimAlpha: Float? = null) {
        context.settingsDataStore.edit { p ->
            enabled?.let { p[Keys.SCREEN_FILTER_ON] = it }
            warmth?.let { p[Keys.SCREEN_FILTER_WARMTH] = it.coerceIn(0f, 0.7f) }
            dimAlpha?.let { p[Keys.SCREEN_FILTER_DIM] = it.coerceIn(0f, 0.75f) }
        }
    }

    suspend fun setDataUsageConfig(cycleStartDay: Int? = null, monthlyLimitGb: Float? = null) {
        context.settingsDataStore.edit { p ->
            cycleStartDay?.let { p[Keys.DATA_CYCLE_DAY] = it.coerceIn(1, 28) }
            monthlyLimitGb?.let { p[Keys.DATA_LIMIT_GB] = it.coerceIn(1f, 500f) }
        }
    }

    suspend fun setWidgetConfig(refreshMinutes: Int, themeMode: AppThemeMode) {
        context.settingsDataStore.edit {
            it[Keys.WIDGET_REFRESH_MIN] = refreshMinutes
            it[Keys.WIDGET_THEME] = themeMode.name
        }
    }

    suspend fun recordFullCharge(epochMs: Long) {
        context.settingsDataStore.edit {
            it[Keys.LAST_FULL_CHARGE_MS] = epochMs
            it[Keys.SCREEN_ON_SINCE_FULL_MS] = 0L
        }
    }

    suspend fun addScreenOnTime(deltaMs: Long) {
        if (deltaMs <= 0L) return
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.SCREEN_ON_SINCE_FULL_MS] ?: 0L
            prefs[Keys.SCREEN_ON_SINCE_FULL_MS] = current + deltaMs
        }
    }

    suspend fun exportSettingsJson(): String {
        val s = getSnapshot()
        return JSONObject().apply {
            put("app", "A2Z DroidHub")
            put("version", 4)
            put("themeMode", s.themeMode.name)
            put("dynamicColorEnabled", s.dynamicColorEnabled)
            put("accent", s.accent.name)
            put("textScaleLevel", s.textScaleLevel)
            put("iconStyle", s.iconStyle)
            put("languageCode", s.languageCode)
            put("preferredRefreshRateHz", s.preferredRefreshRateHz)
            put("reduceAnimations", s.reduceAnimations)
            put("dataSaverLists", s.dataSaverLists)
            put("updateIntervalHours", s.updateIntervalHours)
            put("updateWifiOnly", s.updateWifiOnly)
            put("updateChargingOnly", s.updateChargingOnly)
            put("updateNotificationsEnabled", s.updateNotificationsEnabled)
            put("quietHoursEnabled", s.quietHoursEnabled)
            put("quietHoursStartHour", s.quietHoursStartHour)
            put("quietHoursEndHour", s.quietHoursEndHour)
            put("askBeforeInstall", s.askBeforeInstall)
            put("deleteApkAfterInstall", s.deleteApkAfterInstall)
            put("liveMonitorEnabled", s.liveMonitorEnabled)
            put("downloadLocation", s.downloadLocation)
            put("customDnsHostname", s.customDnsHostname)
            put("nextDnsId", s.nextDnsId)
            put("batteryAlertLevelPct", s.batteryAlertLevelPct)
            put("batteryAlertLevelEnabled", s.batteryAlertLevelEnabled)
            put("batteryAlertFullEnabled", s.batteryAlertFullEnabled)
            put("batteryHighTempAlertEnabled", s.batteryHighTempAlertEnabled)
            put("batteryHighTempThresholdC", s.batteryHighTempThresholdC.toDouble())
            put("widgetRefreshMinutes", s.widgetRefreshMinutes)
            put("widgetThemeMode", s.widgetThemeMode.name)
            put("simpleModeEnabled", s.simpleModeEnabled)
            put("saveRecentHistory", s.saveRecentHistory)
            put("offlineModeEnabled", s.offlineModeEnabled)
            put("cleanerAgeThresholdDays", s.cleanerAgeThresholdDays)
            put("cleanerWeeklyNotifEnabled", s.cleanerWeeklyNotifEnabled)
            put("pdfDefaultQuality", s.pdfDefaultQuality)
            put("pdfDefaultFolder", s.pdfDefaultFolder)
            put("priceCheckIntervalMinutes", s.priceCheckIntervalMinutes)
            put("priceLiveModeEnabled", s.priceLiveModeEnabled)
            put("priceAlertsEnabled", s.priceAlertsEnabled)
            put("priceNotifyOnTargetReached", s.priceNotifyOnTargetReached)
            put("priceNotifyOnSignificantDrop", s.priceNotifyOnSignificantDrop)
            put("priceSignificantDropPct", s.priceSignificantDropPct)
            put("priceWifiOnly", s.priceWifiOnly)
            put("wallpaperDailySyncEnabled", s.wallpaperDailySyncEnabled)
            put("wallpaperDailyNotifEnabled", s.wallpaperDailyNotifEnabled)
            put("wallpaperWifiOnly", s.wallpaperWifiOnly)
            put("wallpaperDefaultQuality", s.wallpaperDefaultQuality)
            put("wallpaperAutoApplyTarget", s.wallpaperAutoApplyTarget)
        }.toString(2)
    }

    suspend fun importSettingsJson(json: String): Result<Unit> = runCatching {
        val obj = JSONObject(json)
        context.settingsDataStore.edit { prefs ->
            obj.optString("themeMode").takeIf { it.isNotBlank() }?.let {
                AppThemeMode.valueOf(it); prefs[Keys.THEME_MODE] = it
            }
            if (obj.has("dynamicColorEnabled")) prefs[Keys.DYNAMIC_COLOR] = obj.getBoolean("dynamicColorEnabled")
            obj.optString("accent").takeIf { it.isNotBlank() }?.let {
                prefs[Keys.ACCENT] = AppAccent.fromStoredName(it).name
            }
            obj.optString("textScaleLevel").takeIf { it.isNotBlank() }?.let { prefs[Keys.TEXT_SCALE_LEVEL] = it }
            obj.optString("iconStyle").takeIf { it.isNotBlank() }?.let { prefs[Keys.ICON_STYLE] = it }
            obj.optString("languageCode").takeIf { it.isNotBlank() }?.let { prefs[Keys.LANGUAGE] = it }
            if (obj.has("preferredRefreshRateHz")) prefs[Keys.REFRESH_RATE_HZ] = obj.getInt("preferredRefreshRateHz")
            if (obj.has("reduceAnimations")) prefs[Keys.REDUCE_ANIMATIONS] = obj.getBoolean("reduceAnimations")
            if (obj.has("dataSaverLists")) prefs[Keys.DATA_SAVER_LISTS] = obj.getBoolean("dataSaverLists")
            if (obj.has("updateIntervalHours")) prefs[Keys.UPDATE_INTERVAL_HOURS] = obj.getInt("updateIntervalHours")
            if (obj.has("updateWifiOnly")) prefs[Keys.UPDATE_WIFI_ONLY] = obj.getBoolean("updateWifiOnly")
            if (obj.has("updateChargingOnly")) prefs[Keys.UPDATE_CHARGING_ONLY] = obj.getBoolean("updateChargingOnly")
            if (obj.has("updateNotificationsEnabled")) prefs[Keys.UPDATE_NOTIFS] = obj.getBoolean("updateNotificationsEnabled")
            if (obj.has("quietHoursEnabled")) prefs[Keys.QUIET_HOURS_ON] = obj.getBoolean("quietHoursEnabled")
            if (obj.has("quietHoursStartHour")) prefs[Keys.QUIET_HOURS_START] = obj.getInt("quietHoursStartHour")
            if (obj.has("quietHoursEndHour")) prefs[Keys.QUIET_HOURS_END] = obj.getInt("quietHoursEndHour")
            if (obj.has("askBeforeInstall")) prefs[Keys.ASK_BEFORE_INSTALL] = obj.getBoolean("askBeforeInstall")
            if (obj.has("deleteApkAfterInstall")) prefs[Keys.DELETE_APK_AFTER_INSTALL] = obj.getBoolean("deleteApkAfterInstall")
            if (obj.has("liveMonitorEnabled")) prefs[Keys.LIVE_MONITOR] = obj.getBoolean("liveMonitorEnabled")
            obj.optString("downloadLocation").takeIf { it.isNotBlank() }?.let { prefs[Keys.DOWNLOAD_LOCATION] = it }
            if (obj.has("customDnsHostname")) prefs[Keys.CUSTOM_DNS] = obj.optString("customDnsHostname")
            if (obj.has("nextDnsId")) prefs[Keys.NEXTDNS_ID] = obj.optString("nextDnsId")
            if (obj.has("batteryAlertLevelPct")) prefs[Keys.BAT_ALERT_LEVEL] = obj.getInt("batteryAlertLevelPct")
            if (obj.has("batteryAlertLevelEnabled")) prefs[Keys.BAT_ALERT_LEVEL_ON] = obj.getBoolean("batteryAlertLevelEnabled")
            if (obj.has("batteryAlertFullEnabled")) prefs[Keys.BAT_ALERT_FULL_ON] = obj.getBoolean("batteryAlertFullEnabled")
            if (obj.has("batteryHighTempAlertEnabled")) prefs[Keys.BAT_TEMP_ALERT_ON] = obj.getBoolean("batteryHighTempAlertEnabled")
            if (obj.has("batteryHighTempThresholdC")) prefs[Keys.BAT_TEMP_THRESHOLD] = obj.getDouble("batteryHighTempThresholdC").toFloat()
            if (obj.has("widgetRefreshMinutes")) prefs[Keys.WIDGET_REFRESH_MIN] = obj.getInt("widgetRefreshMinutes")
            obj.optString("widgetThemeMode").takeIf { it.isNotBlank() }?.let {
                AppThemeMode.valueOf(it); prefs[Keys.WIDGET_THEME] = it
            }
            if (obj.has("simpleModeEnabled")) prefs[Keys.SIMPLE_MODE_ENABLED] = obj.getBoolean("simpleModeEnabled")
            if (obj.has("saveRecentHistory")) prefs[Keys.SAVE_RECENT_HISTORY] = obj.getBoolean("saveRecentHistory")
            if (obj.has("offlineModeEnabled")) prefs[Keys.OFFLINE_MODE_ENABLED] = obj.getBoolean("offlineModeEnabled")
            if (obj.has("cleanerAgeThresholdDays")) prefs[Keys.CLEANER_AGE_THRESHOLD_DAYS] = obj.getInt("cleanerAgeThresholdDays")
            if (obj.has("cleanerWeeklyNotifEnabled")) prefs[Keys.CLEANER_WEEKLY_NOTIF_ENABLED] = obj.getBoolean("cleanerWeeklyNotifEnabled")
            obj.optString("pdfDefaultQuality").takeIf { it.isNotBlank() }?.let { prefs[Keys.PDF_DEFAULT_QUALITY] = it }
            obj.optString("pdfDefaultFolder").takeIf { it.isNotBlank() }?.let { prefs[Keys.PDF_DEFAULT_FOLDER] = it }
            if (obj.has("priceCheckIntervalMinutes")) prefs[Keys.PRICE_CHECK_INTERVAL_MINUTES] = obj.getInt("priceCheckIntervalMinutes")
            if (obj.has("priceLiveModeEnabled")) prefs[Keys.PRICE_LIVE_MODE_ENABLED] = obj.getBoolean("priceLiveModeEnabled")
            if (obj.has("priceAlertsEnabled")) prefs[Keys.PRICE_ALERTS_ENABLED] = obj.getBoolean("priceAlertsEnabled")
            if (obj.has("priceNotifyOnTargetReached")) prefs[Keys.PRICE_NOTIFY_TARGET_REACHED] = obj.getBoolean("priceNotifyOnTargetReached")
            if (obj.has("priceNotifyOnSignificantDrop")) prefs[Keys.PRICE_NOTIFY_SIGNIFICANT_DROP] = obj.getBoolean("priceNotifyOnSignificantDrop")
            if (obj.has("priceSignificantDropPct")) prefs[Keys.PRICE_SIGNIFICANT_DROP_PCT] = obj.getInt("priceSignificantDropPct")
            if (obj.has("priceWifiOnly")) prefs[Keys.PRICE_WIFI_ONLY] = obj.getBoolean("priceWifiOnly")
            if (obj.has("wallpaperDailySyncEnabled")) prefs[Keys.WP_DAILY_SYNC_ENABLED] = obj.getBoolean("wallpaperDailySyncEnabled")
            if (obj.has("wallpaperDailyNotifEnabled")) prefs[Keys.WP_DAILY_NOTIF_ENABLED] = obj.getBoolean("wallpaperDailyNotifEnabled")
            if (obj.has("wallpaperWifiOnly")) prefs[Keys.WP_WIFI_ONLY] = obj.getBoolean("wallpaperWifiOnly")
            obj.optString("wallpaperDefaultQuality").takeIf { it.isNotBlank() }?.let { prefs[Keys.WP_DEFAULT_QUALITY] = it }
            obj.optString("wallpaperAutoApplyTarget").takeIf { it.isNotBlank() }?.let { prefs[Keys.WP_AUTO_APPLY_TARGET] = it }
        }
    }
}
