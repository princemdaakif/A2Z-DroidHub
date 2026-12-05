package com.example.feature.dashboard

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AppBlocking
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderDelete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.PhotoSizeSelectLarge
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Shortcut
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.feature.tools.ToolCategory

enum class ToolTier(val label: String) {
    FREE("Free"),
    PRO("Pro")
}

/**
 * Single central registry for all tools organized across DroidHub v2.0's 11 categories.
 */
@Immutable
data class ToolRegistryEntry(
    val id: String,
    val name: String,
    val description: String,
    val icon: ImageVector,
    val category: ToolCategory,
    val route: String = "tool/$id",
    val tier: ToolTier = ToolTier.FREE
)

object ToolRegistry {

    val allTools: List<ToolRegistryEntry> = listOf(
        // =========================================================================
        // 1. TRANSFER AND SHARE (Hero)
        // =========================================================================
        ToolRegistryEntry("transfer_hub", "Transfer Hub", "Send files or clone your old phone wirelessly", Icons.Rounded.SwapHoriz, ToolCategory.TRANSFER_SHARE, route = "transfer_hub"),
        ToolRegistryEntry("quick_share", "Quick Share", "High-speed Wi-Fi & Nearby transfer for files, media & apps", Icons.Rounded.NearMe, ToolCategory.TRANSFER_SHARE, route = "transfer?mode=share"),
        ToolRegistryEntry("phone_clone", "Phone Clone", "Copy contacts, messages, photos, apps & setup to a new phone", Icons.Rounded.Smartphone, ToolCategory.TRANSFER_SHARE, route = "transfer?mode=clone"),
        ToolRegistryEntry("pc_link", "PC Link & FTP Server", "Browse, upload & download storage from PC browser or FTP", Icons.Rounded.Lan, ToolCategory.TRANSFER_SHARE),
        ToolRegistryEntry("apk_lan_share", "APK share over Wi-Fi", "Serve any installed app APK with QR code & local URL", Icons.Rounded.Share, ToolCategory.TRANSFER_SHARE),
        ToolRegistryEntry("transfer_diagnostics", "Transfer Diagnostics", "8-point connection test, 5 MB speed check & transfer log", Icons.Rounded.NetworkCheck, ToolCategory.TRANSFER_SHARE),

        // =========================================================================
        // 2. APPS AND PACKAGES (Hero — includes Debloater & Freezer)
        // =========================================================================
        ToolRegistryEntry("apps_store", "App Catalog & Updates", "Open-source apps, patched builds & smart update tracking", Icons.Rounded.Apps, ToolCategory.APPS_PACKAGES, route = "apps"),
        ToolRegistryEntry("app_manager", "App Manager", "User & system apps, size, target SDK & APK export", Icons.Rounded.Apps, ToolCategory.APPS_PACKAGES),
        ToolRegistryEntry("shizuku_debloater", "Debloater", "UAD catalog, brand presets & User 0 removal with restore", Icons.Rounded.DeleteSweep, ToolCategory.APPS_PACKAGES, tier = ToolTier.PRO),
        ToolRegistryEntry("shizuku_freezer", "App Freezer", "Freeze, Hide, Suspend, colored groups, shortcuts & QS tile", Icons.Rounded.AcUnit, ToolCategory.APPS_PACKAGES, tier = ToolTier.PRO),
        ToolRegistryEntry("bulk_uninstaller", "Bulk uninstaller", "Multi-select apps by size or date & uninstall sequentially", Icons.Rounded.DeleteSweep, ToolCategory.APPS_PACKAGES),
        ToolRegistryEntry("apk_backup", "APK backup", "Back up base + split APKs locally & restore anytime", Icons.Rounded.Backup, ToolCategory.APPS_PACKAGES),
        ToolRegistryEntry("split_installer", "APK / Split Installer", "Install local .apk, .apks & .xapk bundles", Icons.Rounded.InstallMobile, ToolCategory.APPS_PACKAGES),
        ToolRegistryEntry("app_timeline", "App timeline", "Recently installed and updated apps grouped by date", Icons.Rounded.History, ToolCategory.APPS_PACKAGES),
        ToolRegistryEntry("disabled_apps", "Disabled & hidden apps", "Inspect disabled system and hidden packages", Icons.Rounded.AppBlocking, ToolCategory.APPS_PACKAGES),
        ToolRegistryEntry("screen_time", "Screen-time stats", "Per-app daily bar chart & custom daily usage limits", Icons.Rounded.HourglassTop, ToolCategory.APPS_PACKAGES),
        ToolRegistryEntry("background_apps", "Background monitor", "Usage stats, standby buckets & quick App Info", Icons.Rounded.Memory, ToolCategory.APPS_PACKAGES),

        // =========================================================================
        // 3. NETWORK AND PRIVACY (Hero — includes Firewall & VPN)
        // =========================================================================
        ToolRegistryEntry("shizuku_firewall", "App Firewall", "Block per-app background Wi-Fi & mobile data via netpolicy", Icons.Rounded.Shield, ToolCategory.NETWORK_PRIVACY, tier = ToolTier.PRO),
        ToolRegistryEntry("local_vpn_blocker", "Local VPN & Ad Blocker", "On-device DNS VPN firewall with domain rules & app exclusions", Icons.Rounded.Shield, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("private_dns", "Private DNS", "11 ad-blocking & privacy DNS providers + speed test", Icons.Rounded.Dns, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("app_lock", "App lock", "Fingerprint & PIN protection for chosen apps", Icons.Rounded.Lock, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("permission_audit", "Permission audit", "Audit camera, mic, location, contacts & SMS access", Icons.Rounded.Security, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("permission_center", "Permission Center", "Central view for Shizuku, Install, Overlay & Play Protect help", Icons.Rounded.VerifiedUser, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("private_vault", "Private vault", "AES-256 Keystore encrypted vault with biometric/PIN lock", Icons.Rounded.Lock, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("network_speed", "Speed test, Ping & IP", "TCP ping, download speed & public IP/ISP info", Icons.Rounded.NetworkCheck, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("wifi_info", "Wi-Fi info", "Signal dBm, 2.4/5/6 GHz band, channel, link speed & IP", Icons.Rounded.Wifi, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("wifi_analyzer", "Wi-Fi analyzer", "Nearby networks, 2.4/5 GHz channel graph & best channel", Icons.Rounded.WifiFind, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("wifi_qr", "Wi-Fi QR share", "Generate scannable Wi-Fi QR or open system Wi-Fi share", Icons.Rounded.QrCode2, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("network_scanner", "Network scanner", "Discover local subnet devices & check open TCP ports", Icons.Rounded.Lan, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("data_usage", "Data usage monitor", "Mobile & Wi-Fi usage graphs, billing cycle & limit alert", Icons.Rounded.DataUsage, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("traceroute_dns", "Traceroute & DNS lookup", "Host hop latency & A, AAAA, MX, TXT, NS lookup", Icons.Rounded.Route, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("whois_ssl", "Whois & SSL checker", "Domain WHOIS details & X.509 SSL certificate chain", Icons.Rounded.VerifiedUser, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("bluetooth_scanner", "Bluetooth scanner", "Nearby BLE & classic devices with RSSI history graph", Icons.Rounded.BluetoothSearching, ToolCategory.NETWORK_PRIVACY),
        ToolRegistryEntry("ip_dns_leak", "IP & DNS leak test", "Public IP, active resolver & Private DNS match check", Icons.Rounded.PrivacyTip, ToolCategory.NETWORK_PRIVACY),

        // =========================================================================
        // 4. DEVICE AND HEALTH
        // =========================================================================
        ToolRegistryEntry("phone_health", "Phone health check", "One-tap score with pass, warning & fail breakdown", Icons.Rounded.HealthAndSafety, ToolCategory.DEVICE_HEALTH),
        ToolRegistryEntry("used_phone_checker", "Used-phone checker", "Buyer inspection report & storage speed check", Icons.Rounded.VerifiedUser, ToolCategory.DEVICE_HEALTH),
        ToolRegistryEntry("device_accuracy_check", "Accuracy check", "Two-source cross-check of specs with variance alerts", Icons.Rounded.VerifiedUser, ToolCategory.DEVICE_HEALTH),
        ToolRegistryEntry("phone_specs_lookup", "Offline Phone Specs", "Search RAM, CPU, battery & display specs offline", Icons.Rounded.Devices, ToolCategory.DEVICE_HEALTH),
        ToolRegistryEntry("hardware_tests", "Hardware tests", "Display, touch, speaker, mic, vibration & proximity", Icons.Rounded.PhonelinkSetup, ToolCategory.DEVICE_HEALTH),
        ToolRegistryEntry("hardware_diagnostics_suite", "Hardware Diagnostics", "Touch heatmap, hardware buttons, audio port & burn-in", Icons.Rounded.PhonelinkSetup, ToolCategory.DEVICE_HEALTH),
        ToolRegistryEntry("display_info_tests", "Display info & tests", "Refresh rates, colors, brightness, touch Hz & flicker", Icons.Rounded.ScreenshotMonitor, ToolCategory.DEVICE_HEALTH),
        ToolRegistryEntry("sensor_tools", "Sensor tools", "Live sensors, compass, spirit level & barometer", Icons.Rounded.Explore, ToolCategory.DEVICE_HEALTH),
        ToolRegistryEntry("signal_info", "Signal info", "Network type, cell info, 5G band & signal history", Icons.Rounded.SignalCellularAlt, ToolCategory.DEVICE_HEALTH),
        ToolRegistryEntry("security_check", "Security check", "Patch age, root, encryption, ADB & lock audit", Icons.Rounded.Shield, ToolCategory.DEVICE_HEALTH),
        ToolRegistryEntry("export_device", "Export device info", "Share clean text report or high-res spec image", Icons.Rounded.Share, ToolCategory.DEVICE_HEALTH),

        // =========================================================================
        // 5. BATTERY AND POWER
        // =========================================================================
        ToolRegistryEntry("battery_tools", "Battery tools", "Usage stats, charging history & health estimate", Icons.Rounded.BatteryChargingFull, ToolCategory.BATTERY_POWER),
        ToolRegistryEntry("charger_tester", "Charger tester", "Live 1s voltage, current, wattage graph & rating", Icons.Rounded.Speed, ToolCategory.BATTERY_POWER),
        ToolRegistryEntry("thermal_log", "Thermal log", "Minute-by-minute temperature timeline & hottest apps", Icons.Rounded.Thermostat, ToolCategory.BATTERY_POWER),

        // =========================================================================
        // 6. STORAGE AND CLEANER (includes Cleaner tools)
        // =========================================================================
        ToolRegistryEntry("junk_cleaner", "Junk cleaner", "Brush clean cache, empty folders, temp files & logs", Icons.Rounded.CleaningServices, ToolCategory.STORAGE_CLEANER),
        ToolRegistryEntry("leftover_cleaner", "Leftover cleaner", "Find empty folders & leftover uninstalled app folders", Icons.Rounded.FolderDelete, ToolCategory.STORAGE_CLEANER),
        ToolRegistryEntry("storage_analyzer", "Storage analyzer", "Category breakdown & read/write storage speed test", Icons.Rounded.Storage, ToolCategory.STORAGE_CLEANER),
        ToolRegistryEntry("large_files", "Large files finder", "Locate, sort, filter, share or delete large files", Icons.Rounded.Folder, ToolCategory.STORAGE_CLEANER),
        ToolRegistryEntry("duplicate_files", "Duplicate finder", "SHA-256 verified duplicates — keeps newest by default", Icons.Rounded.ContentCopy, ToolCategory.STORAGE_CLEANER),
        ToolRegistryEntry("file_manager", "File manager (zip / 7z)", "Browse storage, zip, extract zip/7z & media preview", Icons.Rounded.Folder, ToolCategory.STORAGE_CLEANER),
        ToolRegistryEntry("secure_delete", "Secure delete", "Overwrite files with random bytes before deleting", Icons.Rounded.DeleteForever, ToolCategory.STORAGE_CLEANER),

        // =========================================================================
        // 7. MEDIA AND DOWNLOADER
        // =========================================================================
        ToolRegistryEntry("video_downloader", "Video Downloader", "yt-dlp, FFmpeg & aria2c video, audio & photo downloader", Icons.Rounded.Download, ToolCategory.MEDIA_DOWNLOADER, route = "downloader"),
        ToolRegistryEntry("gif_video_trimmer", "GIF & Video Trimmer", "FFmpeg trim clips & convert short videos into GIFs", Icons.Rounded.VideoFile, ToolCategory.MEDIA_DOWNLOADER),
        ToolRegistryEntry("bg_remover", "Background Remover", "ML Kit Subject Segmentation transparent PNG cutout", Icons.Rounded.PhotoSizeSelectLarge, ToolCategory.MEDIA_DOWNLOADER),
        ToolRegistryEntry("image_compressor", "Image compressor", "Batch resize & compress images with size saved preview", Icons.Rounded.PhotoSizeSelectLarge, ToolCategory.MEDIA_DOWNLOADER),
        ToolRegistryEntry("video_compressor", "Video compressor", "Media3 Transformer video compression with progress", Icons.Rounded.VideoFile, ToolCategory.MEDIA_DOWNLOADER),
        ToolRegistryEntry("camera_info", "Camera info", "Every sensor, MP, focal length, aperture & Camera2", Icons.Rounded.CameraAlt, ToolCategory.MEDIA_DOWNLOADER),
        ToolRegistryEntry("audio_tools", "Audio tools", "Left/right speaker test, mic meter & water eject tone", Icons.Rounded.VolumeUp, ToolCategory.MEDIA_DOWNLOADER),
        ToolRegistryEntry("decibel_meter", "Decibel meter", "Live dB graph with min, max, average & background mode", Icons.Rounded.GraphicEq, ToolCategory.MEDIA_DOWNLOADER),
        ToolRegistryEntry("color_picker", "Color picker", "Sample HEX, RGB & HSL colors from an image or camera", Icons.Rounded.ColorLens, ToolCategory.MEDIA_DOWNLOADER),
        ToolRegistryEntry("screen_mirror", "Screen mirror", "Stream screen over Wi-Fi browser or open Cast settings", Icons.Rounded.Cast, ToolCategory.MEDIA_DOWNLOADER),

        // =========================================================================
        // 8. AUTOMATION AND GAMING
        // =========================================================================
        ToolRegistryEntry("automation_hub", "Automation", "Ready-made rules & custom triggers for sound, battery & cache", Icons.Rounded.AutoAwesome, ToolCategory.AUTOMATION_GAMING),
        ToolRegistryEntry("automation_builder", "Create automation", "Build a 3-step WHEN -> ONLY IF -> THEN rule", Icons.Rounded.AddCircleOutline, ToolCategory.AUTOMATION_GAMING),
        ToolRegistryEntry("automation_history", "Automation history", "View recent automation runs, results & permissions", Icons.Rounded.History, ToolCategory.AUTOMATION_GAMING),
        ToolRegistryEntry("live_overlay", "Gaming FPS & Stats Overlay", "Draggable CPU, RAM, battery & live FPS floating overlay", Icons.Rounded.Layers, ToolCategory.AUTOMATION_GAMING),

        // =========================================================================
        // 9. PRO (SHIZUKU)
        // =========================================================================
        ToolRegistryEntry("shizuku_pro_tools", "Shizuku Pro Hub", "Battery saver, auto charge limit, freeze & dev shortcuts", Icons.Rounded.Security, ToolCategory.PRO_SHIZUKU, tier = ToolTier.PRO),
        ToolRegistryEntry("shizuku_component_blocker", "Component Blocker", "Disable boot receivers, background services & ad trackers", Icons.Rounded.AppBlocking, ToolCategory.PRO_SHIZUKU, tier = ToolTier.PRO),
        ToolRegistryEntry("shizuku_advanced_installer", "Advanced Installer", "Batch .apk/.apks/.xapk/.apkm install, flags & scan skip", Icons.Rounded.InstallMobile, ToolCategory.PRO_SHIZUKU, tier = ToolTier.PRO),
        ToolRegistryEntry("shizuku_doze_standby", "Doze & Standby Manager", "Standby buckets, whitelist, presets & deep sleep test", Icons.Rounded.BatteryChargingFull, ToolCategory.PRO_SHIZUKU, tier = ToolTier.PRO),
        ToolRegistryEntry("shizuku_wakeup_inspector", "Wakeup Inspector", "Top idle CPU wakeups, alarms & wakelock drain report", Icons.Rounded.Speed, ToolCategory.PRO_SHIZUKU, tier = ToolTier.PRO),
        ToolRegistryEntry("shizuku_job_manager", "Background Job Manager", "Inspect, run now, restrict or cancel scheduled jobs", Icons.Rounded.Memory, ToolCategory.PRO_SHIZUKU, tier = ToolTier.PRO),
        ToolRegistryEntry("pro_tutorials", "Pro & Install Tutorials", "Step-by-step guides for Pro tools & Play Protect blocks", Icons.Rounded.EditNote, ToolCategory.PRO_SHIZUKU),

        // =========================================================================
        // 10. CUSTOMIZE (Widgets, themes, system look)
        // =========================================================================
        ToolRegistryEntry("widgets", "Home screen widgets", "Preview & place Battery, RAM, CPU, Network & Action widgets", Icons.Rounded.Widgets, ToolCategory.CUSTOMIZE, route = "widgets"),
        ToolRegistryEntry("theme_look", "Theme & color studio", "Light, Dark, AMOLED, Material You & 8 theme palettes", Icons.Rounded.Palette, ToolCategory.CUSTOMIZE, route = "settings?category=APPEARANCE"),
        ToolRegistryEntry("display_look", "Display & Simple Mode", "Refresh rate Hz, Simple Mode & motion controls", Icons.Rounded.Tune, ToolCategory.CUSTOMIZE, route = "settings?category=DISPLAY_PERFORMANCE"),
        ToolRegistryEntry("screen_filters", "Screen filters", "Blue light warm filter & extra dim overlay toggle", Icons.Rounded.Brightness6, ToolCategory.CUSTOMIZE),
        ToolRegistryEntry("quick_shortcuts", "System shortcuts", "Jump straight to hidden Android system & UI settings", Icons.Rounded.Shortcut, ToolCategory.CUSTOMIZE),

        // =========================================================================
        // 11. UTILITIES
        // =========================================================================
        ToolRegistryEntry("qr_scanner", "QR scanner & generator", "ML Kit scanner, Room history, Text & vCard QR creator", Icons.Rounded.QrCodeScanner, ToolCategory.UTILITIES),
        ToolRegistryEntry("ocr_scanner", "Text scanner (OCR)", "ML Kit text recognition from camera or gallery image", Icons.Rounded.DocumentScanner, ToolCategory.UTILITIES),
        ToolRegistryEntry("document_scanner", "Document Scanner", "CameraX capture & crop saved cleanly as JPEG", Icons.Rounded.DocumentScanner, ToolCategory.UTILITIES),
        ToolRegistryEntry("clipboard", "Clipboard history", "Pin, search, copy & manage saved text snippets", Icons.Rounded.ContentPaste, ToolCategory.UTILITIES),
        ToolRegistryEntry("quick_notes", "Quick notes", "Simple offline Room-backed notes with instant search", Icons.Rounded.EditNote, ToolCategory.UTILITIES),
        ToolRegistryEntry("text_tools", "Text tools", "Word/char counter, case changer & MD5/SHA-1/SHA-256", Icons.Rounded.TextFields, ToolCategory.UTILITIES),
        ToolRegistryEntry("password_tools", "Password generator", "Offline secure generator & password strength checker", Icons.Rounded.Password, ToolCategory.UTILITIES),
        ToolRegistryEntry("flashlight", "Flashlight", "Torch, brightness levels, SOS, strobe & screen light", Icons.Rounded.FlashlightOn, ToolCategory.UTILITIES),
        ToolRegistryEntry("clock_tools", "Stopwatch, timer & clock", "Lap stopwatch, countdown timer & world clock", Icons.Rounded.Timer, ToolCategory.UTILITIES),
        ToolRegistryEntry("unit_converter", "Unit converter & calc", "Length, weight, temp, data, speed & quick calculator", Icons.Rounded.Calculate, ToolCategory.UTILITIES)
    )

    private val byIdMap: Map<String, ToolRegistryEntry> = allTools.associateBy { it.id }

    fun findById(id: String): ToolRegistryEntry? = byIdMap[id] ?: byIdMap[id.lowercase()]

    fun byCategory(category: ToolCategory): List<ToolRegistryEntry> =
        allTools.filter { it.category == category }

    fun toolsForCategory(category: ToolCategory): List<ToolRegistryEntry> = byCategory(category)

    fun iconForCategory(category: ToolCategory): ImageVector = when (category) {
        ToolCategory.TRANSFER_SHARE -> Icons.Rounded.SwapHoriz
        ToolCategory.APPS_PACKAGES -> Icons.Rounded.Apps
        ToolCategory.NETWORK_PRIVACY -> Icons.Rounded.Shield
        ToolCategory.DEVICE_HEALTH -> Icons.Rounded.Devices
        ToolCategory.BATTERY_POWER -> Icons.Rounded.BatteryChargingFull
        ToolCategory.STORAGE_CLEANER -> Icons.Rounded.CleaningServices
        ToolCategory.MEDIA_DOWNLOADER -> Icons.Rounded.Download
        ToolCategory.AUTOMATION_GAMING -> Icons.Rounded.AutoAwesome
        ToolCategory.PRO_SHIZUKU -> Icons.Rounded.Security
        ToolCategory.CUSTOMIZE -> Icons.Rounded.Palette
        ToolCategory.UTILITIES -> Icons.Rounded.Build
    }
}
