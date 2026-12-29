package com.example.feature.dashboard

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.feature.tools.ToolCategory

/**
 * Compact micro-tag displayed beneath a tool's description (1–2 muted tags max per row).
 */
@Immutable
data class ToolMicroTag(
    val label: String,
    val accent: Color? = null
)

/**
 * Rich metadata surfaced in the reusable Quick Tool Info bottom sheet.
 */
@Immutable
data class ToolQuickInfo(
    val whatItDoes: String,
    val requirementBadge: String,
    val requirementAccent: Color,
    val permissionsNote: String,
    val microTags: List<ToolMicroTag>
)

/**
 * Computes 1–2 concise, meaningful micro-tags for any of the 109 tools.
 * Keeps rows calm, informative, and free of noisy badge spam.
 */
@androidx.compose.runtime.Composable
fun toolMicroTagsFor(tool: ToolRegistryEntry): List<ToolMicroTag> {
    val tags = mutableListOf<ToolMicroTag>()

    // 1) Primary capability / requirement tag
    if (tool.tier == ToolTier.ROOT) {
        tags += ToolMicroTag("Requires Root", ObsidianPalette.CatRoot)
    } else if (tool.tier == ToolTier.PRO) {
        tags += ToolMicroTag("Shizuku", ObsidianPalette.CatPro)
    } else if (tool.isPopular) {
        tags += ToolMicroTag("Popular", categoryAccentColor(tool.category))
    }

    // 2) Meaningful context tag based on the tool's real runtime mechanism
    val contextTag: String? = when (tool.id) {
        // Transfer & Share
        "transfer_hub", "quick_share", "phone_clone" -> "Wi-Fi Direct"
        "pc_link", "apk_lan_share", "screen_mirror" -> "Wi-Fi"
        "transfer_diagnostics" -> "Speed Test"

        // Apps & Manager
        "apps_store" -> "Open Source"
        "app_manager", "disabled_apps", "app_timeline" -> "Offline"
        "apk_backup" -> "Safe Backup"
        "split_installer", "apk_analyzer" -> "APK / XAPK"
        "bulk_uninstaller" -> "Batch Tool"
        "screen_time", "background_apps" -> "Live Monitor"
        "shizuku_debloater" -> "1-Tap Restore"
        "shizuku_freezer" -> "Battery Saver"

        // Network & Privacy
        "shizuku_firewall" -> "Per-App Rules"
        "vpn" -> "No Signup"
        "local_vpn_blocker" -> "On-Device VPN"
        "private_dns" -> "No Root"
        "app_lock", "private_vault" -> "Encrypted"
        "permission_audit", "permission_center" -> "Privacy Audit"
        "network_speed", "traceroute_dns", "whois_ssl", "ip_dns_leak" -> "Diagnostics"
        "wifi_info", "wifi_analyzer", "wifi_qr", "network_scanner" -> "Wi-Fi"
        "data_usage" -> "Live Monitor"
        "bluetooth_scanner" -> "BLE Radar"

        // Device & Health
        "phone_health", "used_phone_checker", "device_accuracy_check", "security_check" -> "No Root"
        "phone_specs_lookup", "export_device" -> "Offline"
        "hardware_tests", "hardware_diagnostics_suite", "display_info_tests" -> "Hardware Test"
        "sensor_tools", "signal_info" -> "Live Monitor"

        // Battery & Power
        "battery_tools", "charger_tester", "thermal_log" -> "Live Monitor"

        // Storage & Cleaner
        "junk_cleaner" -> "Safe Clean"
        "file_manager" -> "Offline"
        "secure_delete" -> "Overwrite Wipe"

        // Media & Downloader
        "video_downloader" -> "4K / MP3"
        "bg_remover", "image_compressor", "image_converter", "video_compressor", "gif_video_trimmer" -> "Offline"
        "camera_info", "audio_tools", "color_picker" -> "Hardware"
        "audio_toolbox" -> "Bluetooth & EQ"
        "decibel_meter" -> "Live Monitor"

        // Automation & Gaming
        "automation_hub", "automation_builder", "automation_history",
        "auto_battery_guard", "auto_sleep_routine", "auto_bluetooth_play",
        "auto_per_app_profiles", "auto_notification_filter", "auto_gesture_triggers",
        "auto_focus_blocker", "auto_scheduled_cleaner", "auto_qs_tiles" -> "No Root"
        "auto_lock_privacy_flip", "auto_smart_network", "auto_hibernate_apps", "gaming_refresh_locker" -> "Auto Control"
        "gaming_mode_booster", "gaming_ping_monitor", "gaming_thermal_guard",
        "gaming_crosshair_afk", "gaming_edge_sidebar", "live_overlay" -> "Live Monitor"

        // Pro (Shizuku)
        "shizuku_pro_tools", "shizuku_component_blocker", "shizuku_advanced_installer",
        "shizuku_doze_standby", "shizuku_wakeup_inspector", "shizuku_job_manager" -> "No Root"
        "pro_tutorials" -> "Step-by-Step"

        // Root & LSPosed
        "root_module_hub" -> "LSPosed / GitHub"
        "root_shell" -> "libsu"
        "root_module_manager" -> "Magisk / KSU / APatch"
        "root_hosts_blocker" -> "/etc/hosts"
        "root_app_backup" -> "APK + Data"
        "root_debloater" -> "System Apps"
        "root_cpu_thermal" -> "Governors"
        "root_wifi_passwords" -> "QR Share"
        "root_power_menu" -> "Fast Reboot"
        "root_build_props" -> "resetprop"

        // Customize
        "edge_panel", "widgets", "screen_filters", "quick_shortcuts" -> "No Root"
        "wallpapers_hub" -> "4K · AMOLED"
        "theme_look", "display_look" -> "Instant Apply"

        // Utilities
        "screen_translate" -> "Offline & Online"
        "document_scanner" -> "Offline PDF"
        "price_tracker" -> "Price Alerts"
        "qr_scanner", "clipboard", "quick_notes", "text_tools",
        "password_tools", "flashlight", "clock_tools", "unit_converter" -> "Offline"

        else -> null
    }

    if (contextTag != null && tags.none { it.label.equals(contextTag, ignoreCase = true) }) {
        tags += ToolMicroTag(contextTag)
    }

    return tags.take(2)
}

/**
 * Returns plain-English Quick Info Sheet details for any tool.
 */
@androidx.compose.runtime.Composable
fun toolQuickInfoFor(tool: ToolRegistryEntry): ToolQuickInfo {
    val isRootTool = tool.tier == ToolTier.ROOT
    val isShizukuPro = tool.tier == ToolTier.PRO
    val requirementBadge = when {
        tool.id == "root_module_hub" -> "Root + LSPosed / GitHub"
        isRootTool -> "Root Required"
        isShizukuPro -> "Shizuku · No Root"
        tool.category == ToolCategory.AUTOMATION_GAMING && tool.id == "automation_hub" -> "No Root · Shizuku Optional"
        tool.id == "app_manager" || tool.id == "split_installer" || tool.id == "junk_cleaner" -> "No Root · Shizuku Optional"
        else -> "No Root Required"
    }
    val requirementAccent = when {
        isRootTool -> ObsidianPalette.CatRoot
        isShizukuPro -> ObsidianPalette.CatPro
        else -> ObsidianPalette.CatBattery
    }

    val customExplanation = beginnerGuideForTool(tool.id)?.first
    val whatItDoes = customExplanation ?: buildString {
        append(tool.description.trimEnd('.'))
        append(".")
        when (tool.category) {
            ToolCategory.TRANSFER_SHARE -> append(" Transfers stay on your local Wi-Fi network without mobile data or cloud uploads.")
            ToolCategory.APPS_PACKAGES -> append(" Runs safely on-device without modifying system partitions.")
            ToolCategory.NETWORK_PRIVACY -> append(" Helps you inspect and protect your connection privacy directly from your phone.")
            ToolCategory.DEVICE_HEALTH -> append(" Reads live Android hardware sensors and system APIs for accurate diagnostics.")
            ToolCategory.BATTERY_POWER -> append(" Monitors real battery telemetry to help extend battery lifespan.")
            ToolCategory.STORAGE_CLEANER -> append(" Keeps your personal photos and documents safe while reclaiming space.")
            ToolCategory.MEDIA_DOWNLOADER -> append(" Processes media quickly and saves output directly to your phone's storage.")
            ToolCategory.AUTOMATION_GAMING -> append(" Streamlines daily actions and gaming sessions with low battery overhead.")
            ToolCategory.PRO_SHIZUKU -> append(" Unlocks advanced Android system controls using Wireless Debugging via Shizuku.")
            ToolCategory.ROOT_SUPERUSER -> append(" Uses root privileges granted by Magisk, KernelSU, or APatch.")
            ToolCategory.CUSTOMIZE -> append(" Personalizes your device look and quick access controls immediately.")
            ToolCategory.UTILITIES -> append(" Built for everyday speed with clean offline-first reliability.")
        }
    }

    val permissionsNote = when {
        isRootTool ->
            "Requires superuser (su) permission granted in Magisk, KernelSU, or APatch. Module Hub items using LSPosed (such as WaEnhancer) also require LSPosed or Vector framework."
        isShizukuPro ->
            "Requires the free Shizuku app running via Wireless Debugging. Never requires rooting your phone."
        tool.id == "screen_translate" ->
            "Uses A2Z DroidHub's Accessibility Service to read visible screen text and overlay translated text boxes in place from the Quick Settings notification tile."
        tool.id in setOf("transfer_hub", "quick_share", "phone_clone", "pc_link", "apk_lan_share", "wifi_info", "wifi_analyzer", "network_scanner") ->
            "Uses local Wi-Fi / Nearby Devices permission for peer discovery and file transfer. Camera is optional for QR scanning."
        tool.id in setOf("document_scanner", "qr_scanner", "color_picker", "flashlight", "camera_info") ->
            "Uses Camera access only when you scan or capture. Works cleanly without root."
        tool.id in setOf("decibel_meter", "audio_tools") ->
            "Uses Microphone access only while measuring sound levels or testing audio."
        tool.id == "audio_toolbox" ->
            "Requests Bluetooth Connect, Microphone, BLE Scan, or Notification permissions only when you tap the feature that needs them."
        tool.id in setOf("screen_time", "background_apps", "auto_per_app_profiles", "auto_focus_blocker", "gaming_mode_booster") ->
            "Optional Usage Access permission lets A2Z DroidHub detect the active app cleanly without root."
        tool.id in setOf("edge_panel", "live_overlay", "gaming_ping_monitor", "gaming_crosshair_afk", "gaming_edge_sidebar", "screen_filters") ->
            "Uses 'Display over other apps' permission when the floating overlay is toggled on."
        tool.id in setOf("junk_cleaner", "file_manager", "secure_delete", "private_vault", "apk_backup", "split_installer") ->
            "Uses standard Android Storage / Install Packages access only when you choose files or install APKs."
        tool.id == "vpn" ->
            "Uses Android VpnService to create an encrypted OpenVPN tunnel to free community servers with no account or signup. Grant notification permission to use direct Notification Bar toggles."
        tool.id == "local_vpn_blocker" ->
            "Creates a local on-device VPN interface to filter trackers—zero traffic leaves to third-party VPN servers."
        else ->
            "Works out of the box on any Android phone with no root or Shizuku setup required."
    }

    return ToolQuickInfo(
        whatItDoes = whatItDoes,
        requirementBadge = requirementBadge,
        requirementAccent = requirementAccent,
        permissionsNote = permissionsNote,
        microTags = toolMicroTagsFor(tool)
    )
}
