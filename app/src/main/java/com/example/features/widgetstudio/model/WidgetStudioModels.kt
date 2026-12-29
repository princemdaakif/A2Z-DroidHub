package com.example.features.widgetstudio.model

import androidx.compose.runtime.Immutable

enum class WsWidgetKind(
    val title: String,
    val subtitle: String,
    val defaultRoute: String,
    val defaultSize: WsWidgetSize,
    val defaultFields: Set<WsField>
) {
    CLOCK(
        title = "Clock & Date",
        subtitle = "Digital, analog, date & weather",
        defaultRoute = "tool/clock_tools",
        defaultSize = WsWidgetSize.S_4X2,
        defaultFields = setOf(WsField.DIGITAL_CLOCK, WsField.DATE, WsField.BATTERY_PERCENT)
    ),
    BATTERY(
        title = "Battery",
        subtitle = "Level, charging state & temp",
        defaultRoute = "tool/battery_tools",
        defaultSize = WsWidgetSize.S_2X2,
        defaultFields = setOf(WsField.BATTERY_PERCENT, WsField.CHARGING_STATUS, WsField.BATTERY_TEMP)
    ),
    TEMPERATURE(
        title = "Temperature",
        subtitle = "Battery & thermal sensor status",
        defaultRoute = "tool/thermal_log",
        defaultSize = WsWidgetSize.S_2X1,
        defaultFields = setOf(WsField.BATTERY_TEMP, WsField.DEVICE_TEMP, WsField.BATTERY_PERCENT)
    ),
    RAM(
        title = "RAM Monitor",
        subtitle = "Used & available memory",
        defaultRoute = "tool/phone_health",
        defaultSize = WsWidgetSize.S_2X2,
        defaultFields = setOf(WsField.RAM_USAGE, WsField.CPU_USAGE)
    ),
    STORAGE(
        title = "Storage",
        subtitle = "Internal space used & free",
        defaultRoute = "tool/storage_cleaner",
        defaultSize = WsWidgetSize.S_2X2,
        defaultFields = setOf(WsField.STORAGE_USAGE, WsField.RAM_USAGE)
    ),
    NETWORK(
        title = "Network",
        subtitle = "Wi-Fi, signal, mobile & data",
        defaultRoute = "tool/wifi_info",
        defaultSize = WsWidgetSize.S_4X1,
        defaultFields = setOf(WsField.NETWORK_TYPE, WsField.WIFI_SIGNAL, WsField.INTERNET_STATUS, WsField.DATA_USAGE)
    ),
    DEVICE_INFO(
        title = "Device Info",
        subtitle = "Model, maker & Android version",
        defaultRoute = "tool/phone_health",
        defaultSize = WsWidgetSize.S_2X2,
        defaultFields = setOf(WsField.DEVICE_MODEL, WsField.ANDROID_VERSION, WsField.BATTERY_PERCENT, WsField.STORAGE_USAGE)
    ),
    DASHBOARD(
        title = "All-in-One Dashboard",
        subtitle = "Clock, battery, RAM, storage & net",
        defaultRoute = "tool/widget_studio",
        defaultSize = WsWidgetSize.S_4X4,
        defaultFields = setOf(
            WsField.DIGITAL_CLOCK,
            WsField.DATE,
            WsField.BATTERY_PERCENT,
            WsField.CHARGING_STATUS,
            WsField.BATTERY_TEMP,
            WsField.RAM_USAGE,
            WsField.STORAGE_USAGE,
            WsField.NETWORK_TYPE,
            WsField.WIFI_SIGNAL,
            WsField.DEVICE_MODEL,
            WsField.ANDROID_VERSION
        )
    )
}

enum class WsDesignStyle(
    val displayName: String,
    val tagline: String,
    val bgTopHex: Long,
    val bgBottomHex: Long,
    val surfaceHex: Long,
    val accentHex: Long,
    val accentSecondaryHex: Long,
    val textPrimaryHex: Long,
    val textSecondaryHex: Long,
    val borderHex: Long,
    val defaultFont: WsFontChoice,
    val defaultCornerDp: Int
) {
    NOTHING_OS(
        displayName = "Nothing Dot",
        tagline = "Monochrome dot-matrix minimal",
        bgTopHex = 0xFF0A0A0A,
        bgBottomHex = 0xFF050505,
        surfaceHex = 0xFF151515,
        accentHex = 0xFFE53935,
        accentSecondaryHex = 0xFFFFFFFF,
        textPrimaryHex = 0xFFF5F5F5,
        textSecondaryHex = 0xFF9E9E9E,
        borderHex = 0xFF2B2B2B,
        defaultFont = WsFontChoice.DOT_MATRIX,
        defaultCornerDp = 24
    ),
    ONE_UI(
        displayName = "One Rounded",
        tagline = "Soft rounded cards & clean hues",
        bgTopHex = 0xFF161B26,
        bgBottomHex = 0xFF101520,
        surfaceHex = 0xFF21293A,
        accentHex = 0xFF3E82F7,
        accentSecondaryHex = 0xFF60A5FA,
        textPrimaryHex = 0xFFF8FAFC,
        textSecondaryHex = 0xFF9FB0CC,
        borderHex = 0xFF2D374D,
        defaultFont = WsFontChoice.DEFAULT,
        defaultCornerDp = 28
    ),
    COLOR_OS(
        displayName = "Vibrant Fluid",
        tagline = "ColorOS aurora glass gradients",
        bgTopHex = 0xFF1A1F5C,
        bgBottomHex = 0xFF0A6B6A,
        surfaceHex = 0x38FFFFFF,
        accentHex = 0xFF2EE6A6,
        accentSecondaryHex = 0xFF9F7AEA,
        textPrimaryHex = 0xFFFFFFFF,
        textSecondaryHex = 0xFFD1FAE5,
        borderHex = 0x55FFFFFF,
        defaultFont = WsFontChoice.DEFAULT,
        defaultCornerDp = 26
    ),
    OXYGEN_OS(
        displayName = "Clean Slate",
        tagline = "OxygenOS dark crystal glass",
        bgTopHex = 0xFF141824,
        bgBottomHex = 0xFF261321,
        surfaceHex = 0x30FFFFFF,
        accentHex = 0xFFFF2442,
        accentSecondaryHex = 0xFF38BDF8,
        textPrimaryHex = 0xFFFFFFFF,
        textSecondaryHex = 0xFFE2E8F0,
        borderHex = 0x48FFFFFF,
        defaultFont = WsFontChoice.CONDENSED,
        defaultCornerDp = 22
    ),
    PIXEL_UI(
        displayName = "Material Dynamic",
        tagline = "Dynamic Material You palette",
        bgTopHex = 0xFF1F2633,
        bgBottomHex = 0xFF1A202C,
        surfaceHex = 0xFF2B3548,
        accentHex = 0xFF93C5FD,
        accentSecondaryHex = 0xFFC4B5FD,
        textPrimaryHex = 0xFFEFF6FF,
        textSecondaryHex = 0xFFB5C7E3,
        borderHex = 0xFF3B4861,
        defaultFont = WsFontChoice.DEFAULT,
        defaultCornerDp = 30
    ),
    HYPER_OS(
        displayName = "Vivid Cards",
        tagline = "Modern colorful layered metrics",
        bgTopHex = 0xFF1B142E,
        bgBottomHex = 0xFF2E1A3B,
        surfaceHex = 0xFF2B2145,
        accentHex = 0xFFFF6B35,
        accentSecondaryHex = 0xFF38BDF8,
        textPrimaryHex = 0xFFFFF7ED,
        textSecondaryHex = 0xFFD6BCFA,
        borderHex = 0xFF433266,
        defaultFont = WsFontChoice.DEFAULT,
        defaultCornerDp = 22
    ),
    IOS_INSPIRED(
        displayName = "Frost Minimal",
        tagline = "Balanced airy cards & clarity",
        bgTopHex = 0xFF1C1C1E,
        bgBottomHex = 0xFF2C2C2E,
        surfaceHex = 0xFF3A3A3C,
        accentHex = 0xFF0A84FF,
        accentSecondaryHex = 0xFF30D158,
        textPrimaryHex = 0xFFFFFFFF,
        textSecondaryHex = 0xFFAEAEB2,
        borderHex = 0xFF48484A,
        defaultFont = WsFontChoice.DEFAULT,
        defaultCornerDp = 26
    ),
    CYBERPUNK(
        displayName = "Neon Cyber",
        tagline = "Futuristic cyan & magenta HUD",
        bgTopHex = 0xFF090418,
        bgBottomHex = 0xFF140826,
        surfaceHex = 0xFF1B0C33,
        accentHex = 0xFF00F0FF,
        accentSecondaryHex = 0xFFFF2E97,
        textPrimaryHex = 0xFFECFEFF,
        textSecondaryHex = 0xFFF472B6,
        borderHex = 0xFF00F0FF,
        defaultFont = WsFontChoice.MONOSPACE,
        defaultCornerDp = 12
    ),
    AMOLED_BLACK(
        displayName = "AMOLED Pure",
        tagline = "True #000000 power-saving ink",
        bgTopHex = 0xFF000000,
        bgBottomHex = 0xFF000000,
        surfaceHex = 0xFF0B0B0D,
        accentHex = 0xFF38BDF8,
        accentSecondaryHex = 0xFF22C55E,
        textPrimaryHex = 0xFFFFFFFF,
        textSecondaryHex = 0xFF8E9AAF,
        borderHex = 0xFF1E2229,
        defaultFont = WsFontChoice.DEFAULT,
        defaultCornerDp = 20
    ),
    GLASSMORPHISM(
        displayName = "Glass Layer",
        tagline = "Translucent frosted depth",
        bgTopHex = 0xB0182640,
        bgBottomHex = 0xB0291D4D,
        surfaceHex = 0x2EFFFFFF,
        accentHex = 0xFF7DD3FC,
        accentSecondaryHex = 0xFFD8B4FE,
        textPrimaryHex = 0xFFFFFFFF,
        textSecondaryHex = 0xFFE2E8F0,
        borderHex = 0x66FFFFFF,
        defaultFont = WsFontChoice.DEFAULT,
        defaultCornerDp = 24
    ),
    MINIMAL(
        displayName = "Ultra Minimal",
        tagline = "Pure numbers & clean spacing",
        bgTopHex = 0xFF111318,
        bgBottomHex = 0xFF111318,
        surfaceHex = 0xFF111318,
        accentHex = 0xFFE2E8F0,
        accentSecondaryHex = 0xFF94A3B8,
        textPrimaryHex = 0xFFF8FAFC,
        textSecondaryHex = 0xFF64748B,
        borderHex = 0xFF1F242E,
        defaultFont = WsFontChoice.CONDENSED,
        defaultCornerDp = 16
    ),
    CLASSIC(
        displayName = "Classic Gauge",
        tagline = "Traditional dial & meter styling",
        bgTopHex = 0xFF1E242B,
        bgBottomHex = 0xFF13171C,
        surfaceHex = 0xFF2A323B,
        accentHex = 0xFFF59E0B,
        accentSecondaryHex = 0xFF10B981,
        textPrimaryHex = 0xFFF8FAFC,
        textSecondaryHex = 0xFFCBD5E1,
        borderHex = 0xFF475569,
        defaultFont = WsFontChoice.SERIF,
        defaultCornerDp = 14
    )
}

enum class WsWidgetSize(val label: String, val cols: Int, val rows: Int, val widthDp: Int, val heightDp: Int) {
    S_1X1("1×1", 1, 1, 110, 110),
    S_2X1("2×1", 2, 1, 190, 96),
    S_2X2("2×2", 2, 2, 190, 190),
    S_4X1("4×1", 4, 1, 320, 96),
    S_4X2("4×2", 4, 2, 320, 190),
    S_4X4("4×4", 4, 4, 320, 320)
}

enum class WsThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    AMOLED("AMOLED"),
    SYSTEM("System")
}

enum class WsFontChoice(val label: String) {
    DEFAULT("Clean Sans"),
    CONDENSED("Condensed"),
    MONOSPACE("Monospace"),
    SERIF("Classic Serif"),
    DOT_MATRIX("Dot Matrix")
}

enum class WsIconStyle(val label: String) {
    ROUNDED("Rounded"),
    OUTLINE("Outline"),
    MINIMAL("Minimal Dot"),
    NONE("Hidden")
}

enum class WsField(val label: String, val requiresNote: String = "") {
    DIGITAL_CLOCK("Digital Clock"),
    DATE("Date"),
    ANALOG_CLOCK("Analog Clock"),
    BATTERY_PERCENT("Battery %"),
    CHARGING_STATUS("Charging Status"),
    BATTERY_TEMP("Battery Temp"),
    DEVICE_TEMP("Device Thermal"),
    CPU_USAGE("CPU Usage", "May be restricted by Android SELinux"),
    RAM_USAGE("RAM Usage"),
    STORAGE_USAGE("Storage Used/Free"),
    DEVICE_MODEL("Model & Maker"),
    ANDROID_VERSION("Android Version"),
    NETWORK_TYPE("Network Type"),
    WIFI_SIGNAL("Wi-Fi Signal"),
    MOBILE_INFO("Mobile Carrier", "Needs Phone permission on some devices"),
    INTERNET_STATUS("Internet Status"),
    DATA_USAGE("Data Usage"),
    SCREEN_TIME("Screen Time", "Needs Usage Access permission"),
    STEP_COUNTER("Steps Today", "Needs Activity Recognition & sensor"),
    WEATHER("Weather", "Optional internet lookup (Open-Meteo)"),
    CALENDAR_NEXT("Next Event", "Needs Calendar permission")
}

enum class WsWidgetAction(val label: String) {
    REFRESH("Refresh"),
    TORCH("Torch"),
    WIFI("Wi-Fi"),
    MEDIA_PREV("Prev"),
    MEDIA_PLAY_PAUSE("Play/Pause"),
    MEDIA_NEXT("Next");

    companion object {
        val ALL_DEFAULT: Set<WsWidgetAction> = entries.toSet()

        fun defaultBarEnabledFor(kind: WsWidgetKind): Boolean = kind in setOf(
            WsWidgetKind.DASHBOARD,
            WsWidgetKind.NETWORK,
            WsWidgetKind.BATTERY,
            WsWidgetKind.CLOCK
        )
    }
}

@Immutable
data class WsWidgetConfig(
    val id: String,
    val title: String,
    val kind: WsWidgetKind,
    val style: WsDesignStyle = WsDesignStyle.COLOR_OS,
    val size: WsWidgetSize = kind.defaultSize,
    val themeMode: WsThemeMode = WsThemeMode.DARK,
    val font: WsFontChoice = style.defaultFont,
    val fontSizeScale: Float = 1.0f,
    val iconStyle: WsIconStyle = WsIconStyle.ROUNDED,
    val alphaPercent: Int = 94,
    val cornerRadiusDp: Int = style.defaultCornerDp,
    val spacingDp: Int = 12,
    val useCustomColors: Boolean = false,
    val customBgTopHex: Long = style.bgTopHex,
    val customBgBottomHex: Long = style.bgBottomHex,
    val customAccentHex: Long = style.accentHex,
    val refreshMinutes: Int = 30,
    val enabledFields: Set<WsField> = kind.defaultFields,
    val useAnalogClock: Boolean = false,
    val enableWeatherLookup: Boolean = false,
    val showActionBar: Boolean = WsWidgetAction.defaultBarEnabledFor(kind),
    val enabledActions: Set<WsWidgetAction> = WsWidgetAction.ALL_DEFAULT,
    val tapRoute: String = kind.defaultRoute,
    val isFavorite: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Immutable
data class WsLiveSnapshot(
    val timestampMs: Long = System.currentTimeMillis(),
    val timeText: String = "--:--",
    val dateText: String = "",
    val hour: Int = 0,
    val minute: Int = 0,
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false,
    val chargingSource: String = "Discharging",
    val batteryTempC: Float? = null,
    val deviceTempC: Float? = null,
    val thermalLabel: String? = null,
    val cpuUsagePercent: Int? = null,
    val ramUsedBytes: Long? = null,
    val ramTotalBytes: Long? = null,
    val storageUsedBytes: Long? = null,
    val storageTotalBytes: Long? = null,
    val deviceModel: String = "",
    val manufacturer: String = "",
    val androidVersion: String = "",
    val sdkInt: Int = 0,
    val networkType: String = "Offline",
    val wifiSignalDbm: Int? = null,
    val wifiSignalLevel: Int? = null,
    val mobileCarrier: String? = null,
    val internetConnected: Boolean = false,
    val dataUsageBytes: Long? = null,
    val screenTimeMinutes: Long? = null,
    val screenTimePermissionMissing: Boolean = false,
    val stepsToday: Int? = null,
    val stepsUnavailableReason: String? = null,
    val weatherTempC: Float? = null,
    val weatherSummary: String? = null,
    val nextCalendarEvent: String? = null,
    val calendarPermissionMissing: Boolean = false
)

@Immutable
data class WsStudioUiState(
    val selectedCategory: WsWidgetKind? = null,
    val editorConfig: WsWidgetConfig = WsWidgetConfig(
        id = "draft_default",
        title = "My Dashboard",
        kind = WsWidgetKind.DASHBOARD,
        style = WsDesignStyle.COLOR_OS
    ),
    val savedDesigns: List<WsWidgetConfig> = emptyList(),
    val pinnedWidgetIds: Map<Int, WsWidgetConfig> = emptyMap(),
    val liveSnapshot: WsLiveSnapshot = WsLiveSnapshot(),
    val activeTab: Int = 0, // 0 = Gallery, 1 = Editor, 2 = My Widgets, 3 = Favorites
    val isRefreshing: Boolean = false,
    val torchOn: Boolean = false,
    val feedbackMessage: String? = null,
    val pinSupported: Boolean = true
)
