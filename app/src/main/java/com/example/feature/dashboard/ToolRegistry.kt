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
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Keyboard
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
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Shortcut
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.feature.tools.ToolCategory

enum class ToolTier(val label: String) {
    FREE("Normal"),
    PRO("Shizuku"),
    ROOT("Root")
}

/**
 * Single central registry for all tools organized across DroidHub's 11 categories.
 * Includes plain-English descriptions, beginner search keywords, 2-word hints, and popularity flags.
 */
@Immutable
data class ToolRegistryEntry(
    val id: String,
    val name: String,
    val description: String,
    val icon: ImageVector,
    val category: ToolCategory,
    val subCategory: String,
    val route: String = "tool/$id",
    val tier: ToolTier = ToolTier.FREE,
    val isPopular: Boolean = false,
    val shortHint: String = "",
    val keywords: String = ""
) {
    fun matchesQuery(normalizedQuery: String): Boolean = searchScore(normalizedQuery) > 0

    fun searchScore(
        normalizedQuery: String,
        isPinned: Boolean = false,
        isFavorite: Boolean = false,
        recentRankIndex: Int = -1
    ): Int {
        val q = normalizedQuery.trim().lowercase()
        if (q.isBlank()) return 1
        val rawTokens = q.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (rawTokens.isEmpty()) return 1

        val nameL = name.lowercase()
        val hintL = shortHint.lowercase()
        val keywordsL = keywords.lowercase()
        val descL = description.lowercase()
        val subL = subCategory.lowercase()
        val catL = category.title.lowercase()
        val catSubL = dashboardCategorySubtitle(category).lowercase()
        val haystack = "$nameL $hintL $keywordsL $descL $subL $catL $catSubL"

        var score = 0
        for (tok in rawTokens) {
            val candidates = ToolSearchSynonyms.expand(tok)
            val matchedBest = candidates.maxOf { term ->
                when {
                    nameL == term -> 120
                    nameL.startsWith(term) -> 90
                    nameL.contains(term) -> 70
                    hintL.contains(term) -> 55
                    keywordsL.contains(term) -> 45
                    subL.contains(term) || catL.contains(term) -> 30
                    descL.contains(term) || catSubL.contains(term) -> 20
                    else -> 0
                }
            }
            if (matchedBest == 0 && !haystack.contains(tok)) return 0
            score += matchedBest
        }

        if (nameL.contains(q)) score += 60
        if (isPopular) score += 8
        if (isFavorite) score += 18
        if (isPinned) score += 26
        if (recentRankIndex in 0..9) score += (14 - recentRankIndex).coerceAtLeast(1)
        return score
    }
}

object ToolSearchSynonyms {
    private val synonymGroups: List<Set<String>> = listOf(
        setOf("share", "send", "transfer", "airdrop", "nearby", "beam", "quickshare"),
        setOf("clone", "migrate", "switch", "move", "transfer"),
        setOf("pc", "computer", "laptop", "desktop", "ftp", "browser", "web"),
        setOf("clean", "cleaner", "junk", "cache", "trash", "storage", "free", "space"),
        setOf("ad", "ads", "adblock", "blocker", "tracker", "privacy", "dns"),
        setOf("wifi", "wi-fi", "network", "lan", "router", "hotspot"),
        setOf("battery", "charge", "charger", "power", "watt", "drain", "mah"),
        setOf("temp", "thermal", "heat", "hot", "overheat", "cool"),
        setOf("apk", "app", "apps", "sideload", "install", "installer"),
        setOf("qr", "barcode", "scan", "scanner"),
        setOf("pass", "password", "lock", "pin", "vault", "hide", "secret"),
        setOf("speed", "ping", "latency", "fps", "hz", "refresh", "lag"),
        setOf("pdf", "doc", "document", "ocr", "scan"),
        setOf("pic", "photo", "image", "compress", "resize", "shrink"),
        setOf("vid", "video", "reel", "reels", "mp4", "mp3", "download", "save"),
        setOf("debloat", "bloat", "bloatware", "freeze", "hibernate", "disable"),
        setOf("wall", "wallpaper", "amoled", "theme", "dark", "color"),
        setOf("root", "magisk", "kernelsu", "lsposed", "su", "module"),
        setOf("earbuds", "headphones", "neckband", "tws", "audio", "equalizer", "eq", "bass", "codec", "ldac", "anc")
    )

    private val lookup: Map<String, Set<String>> = buildMap {
        for (group in synonymGroups) {
            for (term in group) {
                val existing = this[term]
                this[term] = if (existing == null) group else (existing + group)
            }
        }
    }

    fun expand(token: String): Set<String> {
        val clean = token.trim().lowercase()
        if (clean.isBlank()) return emptySet()
        return lookup[clean] ?: setOf(clean)
    }
}

object ToolRegistry {

    val allTools: List<ToolRegistryEntry> = listOf(
        // =========================================================================
        // 1. TRANSFER AND SHARE
        // =========================================================================
        ToolRegistryEntry(
            "transfer_hub", "Transfer Hub",
            "Send files fast or clone your old phone wirelessly over Wi-Fi",
            Icons.Rounded.SwapHoriz, ToolCategory.TRANSFER_SHARE, "Wireless & Clone",
            route = "transfer_hub", isPopular = true, shortHint = "Send files",
            keywords = "send share files transfer clone phone nearby airdrop"
        ),
        ToolRegistryEntry(
            "quick_share", "Quick Share",
            "Send photos, videos, apps & large files at full Wi-Fi speed",
            Icons.Rounded.NearMe, ToolCategory.TRANSFER_SHARE, "Wireless & Clone",
            route = "transfer?mode=send", shortHint = "Fast share",
            keywords = "send files share wifi photos videos apps nearby"
        ),
        ToolRegistryEntry(
            "phone_clone", "Phone Clone",
            "Move contacts, messages, photos & apps smoothly to a new phone",
            Icons.Rounded.Smartphone, ToolCategory.TRANSFER_SHARE, "Wireless & Clone",
            route = "transfer?mode=clone", shortHint = "Clone phone",
            keywords = "clone phone switch migrate copy old phone new phone backup"
        ),
        ToolRegistryEntry(
            "pc_link", "PC Link & FTP Server",
            "Open and transfer phone folders from your PC browser with no cable",
            Icons.Rounded.Lan, ToolCategory.TRANSFER_SHARE, "PC & Diagnostics",
            shortHint = "Phone to PC",
            keywords = "connect pc computer laptop wireless ftp browser transfer cableless"
        ),
        ToolRegistryEntry(
            "pc_keyboard_mouse", "PC Keyboard and Mouse",
            "Use your phone as a Bluetooth touchpad, full keyboard and media remote with QR pairing",
            Icons.Rounded.Keyboard, ToolCategory.TRANSFER_SHARE, "PC & Diagnostics",
            isPopular = true, shortHint = "PC remote",
            keywords = "pc keyboard mouse touchpad trackpad bluetooth hid remote media windows mac linux ctrl alt win qr pair"
        ),
        ToolRegistryEntry(
            "game_controller_suite", "1v1 Game Controller",
            "Play PC and Smart TV games solo or 1v1 over ultra-low latency Wi-Fi UDP, Bluetooth HID, or Wireless ADB",
            Icons.Rounded.SportsEsports, ToolCategory.TRANSFER_SHARE, "PC & Diagnostics",
            isPopular = true, shortHint = "1v1 Gamepad",
            keywords = "game controller gamepad 1v1 multiplayer xbox gyro turbo udp bluetooth hid wireless adb smart tv crazygames qr"
        ),
        ToolRegistryEntry(
            "pc_monitor", "PC Monitor",
            "View live Windows PC CPU, RAM, disk, network speed and available temp over an encrypted LAN helper",
            Icons.Rounded.ScreenshotMonitor, ToolCategory.TRANSFER_SHARE, "PC & Diagnostics",
            isPopular = true, shortHint = "PC stats",
            keywords = "pc monitor cpu ram temp temperature disk network windows helper pairing encrypted stats"
        ),
        ToolRegistryEntry(
            "second_screen", "Second Screen",
            "Use your phone as an extra Windows display with touch via helper and MIT Virtual Display Driver",
            Icons.Rounded.ScreenshotMonitor, ToolCategory.TRANSFER_SHARE, "PC & Diagnostics",
            isPopular = true, shortHint = "Extra display",
            keywords = "second screen extend display monitor touch windows helper virtual display driver wifi usb"
        ),
        ToolRegistryEntry(
            "apk_lan_share", "APK Share over Wi-Fi",
            "Share any installed app to another phone using a QR code or link",
            Icons.Rounded.Share, ToolCategory.TRANSFER_SHARE, "PC & Diagnostics",
            shortHint = "Share APKs",
            keywords = "send app apk wifi qr link share installed apps"
        ),
        ToolRegistryEntry(
            "transfer_diagnostics", "Transfer Diagnostics",
            "Test Wi-Fi transfer speed, check connection health & view history",
            Icons.Rounded.NetworkCheck, ToolCategory.TRANSFER_SHARE, "PC & Diagnostics",
            shortHint = "Speed test",
            keywords = "transfer speed test wifi diagnostic log history"
        ),

        // =========================================================================
        // 2. APPS & MANAGER — includes App Store, Debloater & Freezer
        // =========================================================================
        ToolRegistryEntry(
            "apps_store", "App Store",
            "Browse trusted open-source apps and update them in one tap",
            Icons.Rounded.Apps, ToolCategory.APPS_PACKAGES, "Catalog & Manage",
            route = "apps", isPopular = true, shortHint = "Open source",
            keywords = "app store foss open source github fdroid download install update apps"
        ),
        ToolRegistryEntry(
            "app_manager", "App Manager",
            "View all user & system apps, check sizes, and export APKs easily",
            Icons.Rounded.Apps, ToolCategory.APPS_PACKAGES, "Catalog & Manage",
            shortHint = "Manage apps",
            keywords = "installed apps system apps size export apk package info"
        ),
        ToolRegistryEntry(
            "shizuku_debloater", "Debloater",
            "Safely remove unwanted pre-installed bloatware with 1-tap restore",
            Icons.Rounded.DeleteSweep, ToolCategory.APPS_PACKAGES, "Pro Controls",
            tier = ToolTier.PRO, shortHint = "Cut bloat",
            keywords = "remove bloatware delete system apps preinstalled uad shizuku"
        ),
        ToolRegistryEntry(
            "shizuku_freezer", "App Freezer",
            "Freeze or pause battery-hungry apps so they stop running in background",
            Icons.Rounded.AcUnit, ToolCategory.APPS_PACKAGES, "Pro Controls",
            tier = ToolTier.PRO, shortHint = "Freeze apps",
            keywords = "freeze hibernate disable pause stop background apps shizuku"
        ),
        ToolRegistryEntry(
            "bulk_uninstaller", "Bulk Uninstaller",
            "Pick multiple unused apps by size or date and remove them together",
            Icons.Rounded.DeleteSweep, ToolCategory.APPS_PACKAGES, "Catalog & Manage",
            shortHint = "Remove apps",
            keywords = "uninstall multiple delete batch remove unused apps"
        ),
        ToolRegistryEntry(
            "apk_backup", "APK Backup",
            "Save backup copies of installed apps locally so you can reinstall anytime",
            Icons.Rounded.Backup, ToolCategory.APPS_PACKAGES, "APK Backup & Install",
            shortHint = "Back up APKs",
            keywords = "backup extract save apk split apk restore apps"
        ),
        ToolRegistryEntry(
            "split_installer", "APK / Split Installer",
            "Install downloaded .apk, .apks & .xapk app bundles effortlessly",
            Icons.Rounded.InstallMobile, ToolCategory.APPS_PACKAGES, "APK Backup & Install",
            shortHint = "Install APK",
            keywords = "install apk apks xapk bundle sideload"
        ),
        ToolRegistryEntry(
            "apk_analyzer", "APK Analyzer & Signature",
            "Check any APK file for permissions, signing certificates & safety flags",
            Icons.Rounded.VerifiedUser, ToolCategory.APPS_PACKAGES, "APK Backup & Install",
            shortHint = "Inspect APK",
            keywords = "analyze apk signature sha256 manifest virus safety check"
        ),
        ToolRegistryEntry(
            "app_timeline", "App Timeline",
            "See which apps were recently installed or updated, grouped by date",
            Icons.Rounded.History, ToolCategory.APPS_PACKAGES, "Usage & Insights",
            shortHint = "App history",
            keywords = "recent installed updated apps timeline history"
        ),
        ToolRegistryEntry(
            "disabled_apps", "Disabled & Hidden Apps",
            "Find and re-enable hidden or disabled system apps on your phone",
            Icons.Rounded.AppBlocking, ToolCategory.APPS_PACKAGES, "Catalog & Manage",
            shortHint = "Hidden apps",
            keywords = "disabled hidden system packages enable restore"
        ),
        ToolRegistryEntry(
            "screen_time", "Screen-Time Stats",
            "Track daily app usage charts and set healthy daily time limits",
            Icons.Rounded.HourglassTop, ToolCategory.APPS_PACKAGES, "Usage & Insights",
            shortHint = "Usage stats",
            keywords = "screen time usage digital wellbeing app timer limit"
        ),
        ToolRegistryEntry(
            "background_apps", "Background Monitor",
            "See which apps run in the background and adjust standby limits",
            Icons.Rounded.Memory, ToolCategory.APPS_PACKAGES, "Usage & Insights",
            shortHint = "Running apps",
            keywords = "background apps running processes ram battery standby"
        ),

        // =========================================================================
        // 3. NETWORK AND PRIVACY — includes Firewall & VPN
        // =========================================================================
        ToolRegistryEntry(
            "shizuku_firewall", "App Firewall",
            "Stop chosen apps from using background Wi-Fi or mobile data",
            Icons.Rounded.Shield, ToolCategory.NETWORK_PRIVACY, "Firewall & DNS",
            tier = ToolTier.PRO, shortHint = "Block data",
            keywords = "firewall block internet wifi mobile data per app shizuku"
        ),
        ToolRegistryEntry(
            "vpn", "Global VPN (Free)",
            "Fast no-registration VPN across all countries with flags, notification toggle & quick tile",
            Icons.Rounded.Public, ToolCategory.NETWORK_PRIVACY, "Firewall & DNS",
            isPopular = true, shortHint = "Free VPN",
            keywords = "vpn free proxy countries flag openvpn vpngate notification tile unblocker privacy bypass"
        ),
        ToolRegistryEntry(
            "local_vpn_blocker", "Local VPN & Ad Blocker",
            "Block ads and trackers on-device with custom domain rules & exclusions",
            Icons.Rounded.Shield, ToolCategory.NETWORK_PRIVACY, "Firewall & DNS",
            shortHint = "Ad blocker",
            keywords = "block ads adblock tracker blocker local vpn firewall privacy"
        ),
        ToolRegistryEntry(
            "private_dns", "Private DNS",
            "Block ads & trackers fast with 11 privacy DNS providers + speed test",
            Icons.Rounded.Dns, ToolCategory.NETWORK_PRIVACY, "Firewall & DNS",
            isPopular = true, shortHint = "Block ads",
            keywords = "block ads adguard cloudflare nextdns private dns privacy"
        ),
        ToolRegistryEntry(
            "app_lock", "App Lock",
            "Protect sensitive apps behind your fingerprint or a private PIN",
            Icons.Rounded.Lock, ToolCategory.NETWORK_PRIVACY, "Privacy & Vault",
            shortHint = "Lock apps",
            keywords = "lock apps fingerprint pin biometric protect privacy"
        ),
        ToolRegistryEntry(
            "permission_audit", "Permission Audit",
            "See which apps can access your camera, mic, location, contacts & SMS",
            Icons.Rounded.Security, ToolCategory.NETWORK_PRIVACY, "Privacy & Vault",
            shortHint = "Audit perms",
            keywords = "permissions camera mic location privacy spyware audit"
        ),
        ToolRegistryEntry(
            "permission_center", "Permission Center",
            "Check Shizuku, Install, Overlay & Play Protect setup in one place",
            Icons.Rounded.VerifiedUser, ToolCategory.NETWORK_PRIVACY, "Privacy & Vault",
            shortHint = "Setup check",
            keywords = "permissions setup shizuku overlay install play protect help"
        ),
        ToolRegistryEntry(
            "private_vault", "Private Vault",
            "Hide private photos & files inside an AES-256 encrypted locker",
            Icons.Rounded.Lock, ToolCategory.NETWORK_PRIVACY, "Privacy & Vault",
            shortHint = "Hide files",
            keywords = "vault hide photos files encrypt secret locker biometric pin"
        ),
        ToolRegistryEntry(
            "network_speed", "Network Diagnostics",
            "Live latency monitor, IP ping tester, port checker, speed test & public IP",
            Icons.Rounded.NetworkCheck, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            shortHint = "Ping & ports",
            keywords = "internet speed test ping latency monitor jitter port checker scanner bandwidth ip isp diagnostics"
        ),
        ToolRegistryEntry(
            "wifi_info", "Wi-Fi Info",
            "View Wi-Fi signal strength, 2.4/5/6 GHz band, channel & link speed",
            Icons.Rounded.Wifi, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            shortHint = "Wi-Fi stats",
            keywords = "wifi signal strength dbm router ip link speed 5ghz 6ghz"
        ),
        ToolRegistryEntry(
            "wifi_analyzer", "Wi-Fi Analyzer",
            "Scan nearby Wi-Fi networks and find the least crowded channel",
            Icons.Rounded.WifiFind, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            shortHint = "Scan Wi-Fi",
            keywords = "wifi analyzer channel graph congestion router signal"
        ),
        ToolRegistryEntry(
            "wifi_qr", "QR Code Generator",
            "Create scannable QR codes for text, URLs, or Wi-Fi credentials with save & share",
            Icons.Rounded.QrCode2, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            shortHint = "QR maker",
            keywords = "qr code generator creator text url link wifi password share save zxing"
        ),
        ToolRegistryEntry(
            "network_scanner", "Network Scanner",
            "Find every device connected to your Wi-Fi and check open ports",
            Icons.Rounded.Lan, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            shortHint = "LAN scan",
            keywords = "who is on my wifi lan scanner devices ports intruder"
        ),
        ToolRegistryEntry(
            "data_usage", "Data Usage Monitor",
            "Track mobile & Wi-Fi data usage by billing cycle with limit alerts",
            Icons.Rounded.DataUsage, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            shortHint = "Data meter",
            keywords = "data usage mobile wifi plan limit tracker graph"
        ),
        ToolRegistryEntry(
            "traceroute_dns", "Traceroute & DNS Lookup",
            "Trace network hops and look up A, AAAA, MX, TXT & NS records",
            Icons.Rounded.Route, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            shortHint = "Trace route",
            keywords = "traceroute dns lookup domain mx txt ping hops"
        ),
        ToolRegistryEntry(
            "whois_ssl", "Website Safety, SSL & WHOIS",
            "Check any link for phishing risks, SSL certificates & domain info",
            Icons.Rounded.VerifiedUser, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            shortHint = "Check links",
            keywords = "website safety phishing link checker ssl whois scam url"
        ),
        ToolRegistryEntry(
            "bluetooth_scanner", "Bluetooth Scanner",
            "Scan nearby Bluetooth & BLE devices with live signal strength graphs",
            Icons.Rounded.BluetoothSearching, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            shortHint = "BLE scan",
            keywords = "bluetooth ble scanner find earbuds tracker rssi signal"
        ),
        ToolRegistryEntry(
            "ip_dns_leak", "IP & DNS Leak Test",
            "Verify your real public IP and make sure Private DNS isn't leaking",
            Icons.Rounded.PrivacyTip, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            shortHint = "Leak test",
            keywords = "ip leak dns leak vpn check privacy resolver"
        ),
        ToolRegistryEntry(
            "wifi_freedom", "Universal WiFi Freedom",
            "Universal Router Control & Network Diagnostics",
            Icons.Rounded.Router, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            tier = ToolTier.FREE,
            shortHint = "Router & Net",
            keywords = "universal wifi freedom router openwrt mikrotik upnp diagnostics dns security audit captive portal"
        ),
        ToolRegistryEntry(
            "tv_remote", "TV Remote & Cleaner",
            "Control Google TV, Android TV, Fire TV, Xiaomi & Smart TVs over Wi-Fi (no Bluetooth) + clean ads, sideload APKs & cast",
            Icons.Rounded.SettingsRemote, ToolCategory.NETWORK_PRIVACY, "Wi-Fi & Diagnostics",
            tier = ToolTier.FREE,
            isPopular = true,
            shortHint = "Wi-Fi TV",
            keywords = "tv remote wifi adb wireless debugging google tv android tv fire tv xiaomi xgimi samsung lg roku sony debloat clean ads sideload apk cast monitor shell files tweaks"
        ),
        ToolRegistryEntry(
            "widget_studio", "WIDGET STUDIO",
            "Customizable home-screen widgets in 12 original styles with live device telemetry",
            Icons.Rounded.Widgets, ToolCategory.DEVICE_HEALTH, "Health & Specs",
            tier = ToolTier.FREE,
            isPopular = true,
            shortHint = "Live Widgets",
            keywords = "widget studio home screen clock analog battery temp ram storage network device info dashboard nothing one ui pixel amoled glass"
        ),

        // =========================================================================
        // 4. DEVICE AND HEALTH
        // =========================================================================
        ToolRegistryEntry(
            "phone_health", "Phone Health Check",
            "Run a 1-tap checkup with a clear score for battery, storage & security",
            Icons.Rounded.HealthAndSafety, ToolCategory.DEVICE_HEALTH, "Health & Specs",
            isPopular = true, shortHint = "Health check",
            keywords = "phone health checkup score diagnostic check device"
        ),
        ToolRegistryEntry(
            "used_phone_checker", "Used-Phone Checker",
            "Inspect a second-hand phone with a buyer checklist & storage benchmark",
            Icons.Rounded.VerifiedUser, ToolCategory.DEVICE_HEALTH, "Diagnostics & Display",
            shortHint = "Buyer check",
            keywords = "used phone second hand buyer inspection report test"
        ),
        ToolRegistryEntry(
            "device_accuracy_check", "Accuracy Check",
            "Cross-check real hardware specs against system labels to spot fakes",
            Icons.Rounded.VerifiedUser, ToolCategory.DEVICE_HEALTH, "Health & Specs",
            shortHint = "Verify specs",
            keywords = "fake phone check specs verify hardware accuracy"
        ),
        ToolRegistryEntry(
            "phone_specs_lookup", "Offline Phone Specs",
            "Look up CPU, RAM, battery & display specs for popular phones offline",
            Icons.Rounded.Devices, ToolCategory.DEVICE_HEALTH, "Health & Specs",
            shortHint = "Phone specs",
            keywords = "phone specs compare gsmarena offline cpu ram display"
        ),
        ToolRegistryEntry(
            "hardware_tests", "Hardware Tests",
            "Test your screen, touch, speakers, mic, vibration & proximity sensor",
            Icons.Rounded.PhonelinkSetup, ToolCategory.DEVICE_HEALTH, "Diagnostics & Display",
            shortHint = "Test phone",
            keywords = "hardware test screen touch speaker mic vibration dead pixel"
        ),
        ToolRegistryEntry(
            "hardware_diagnostics_suite", "Hardware Diagnostics",
            "Deep touch heatmap, physical button check, audio jack & burn-in test",
            Icons.Rounded.PhonelinkSetup, ToolCategory.DEVICE_HEALTH, "Diagnostics & Display",
            shortHint = "Deep diag",
            keywords = "touch heatmap burn in oled screen test buttons audio port"
        ),
        ToolRegistryEntry(
            "display_info_tests", "Display Info & Tests",
            "Check 120Hz refresh rates, color accuracy, brightness & touch Hz",
            Icons.Rounded.ScreenshotMonitor, ToolCategory.DEVICE_HEALTH, "Diagnostics & Display",
            shortHint = "Screen tests",
            keywords = "display refresh rate 120hz 144hz screen flicker color hdr"
        ),
        ToolRegistryEntry(
            "sensor_tools", "Sensor Tools",
            "Use live compass, bubble spirit level, barometer & all phone sensors",
            Icons.Rounded.Explore, ToolCategory.DEVICE_HEALTH, "Sensors & Security",
            shortHint = "Compass+",
            keywords = "sensors compass level gyroscope accelerometer barometer"
        ),
        ToolRegistryEntry(
            "signal_info", "Signal Info",
            "Inspect 4G/5G cellular band, tower strength & live signal history",
            Icons.Rounded.SignalCellularAlt, ToolCategory.DEVICE_HEALTH, "Health & Specs",
            shortHint = "5G signal",
            keywords = "cellular 5g 4g lte signal strength sim tower dbm"
        ),
        ToolRegistryEntry(
            "security_check", "Security Check",
            "Review Android security patch age, encryption, root & lock safety",
            Icons.Rounded.Shield, ToolCategory.DEVICE_HEALTH, "Sensors & Security",
            shortHint = "Safety audit",
            keywords = "security patch root check encryption adb safety"
        ),
        ToolRegistryEntry(
            "export_device", "Export Device Info",
            "Share a clean text spec sheet or high-res hardware card image",
            Icons.Rounded.Share, ToolCategory.DEVICE_HEALTH, "Health & Specs",
            shortHint = "Share specs",
            keywords = "export share device specs report image text"
        ),

        // =========================================================================
        // 5. BATTERY AND POWER
        // =========================================================================
        ToolRegistryEntry(
            "battery_tools", "Battery Tools",
            "Track battery health, charging history & set charge/heat reminders",
            Icons.Rounded.BatteryChargingFull, ToolCategory.BATTERY_POWER, "Battery & Charging",
            isPopular = true, shortHint = "Battery info",
            keywords = "battery health capacity drain charging alert stats"
        ),
        ToolRegistryEntry(
            "charger_tester", "Charger Tester",
            "Measure real charging wattage, voltage & current live every second",
            Icons.Rounded.Speed, ToolCategory.BATTERY_POWER, "Battery & Charging",
            shortHint = "Watt meter",
            keywords = "charger tester wattage watts ampere fast charge cable test"
        ),
        ToolRegistryEntry(
            "thermal_log", "Thermal Log",
            "Track phone temperature over time and spot which apps cause heat",
            Icons.Rounded.Thermostat, ToolCategory.BATTERY_POWER, "Thermal Monitor",
            shortHint = "Heat log",
            keywords = "temperature overheating thermal log cooling hot cpu battery"
        ),

        // =========================================================================
        // 6. STORAGE AND CLEANER
        // =========================================================================
        ToolRegistryEntry(
            "junk_cleaner", "Storage Cleaner",
            "Clean junk caches, WhatsApp clutter, large files & exact duplicates",
            Icons.Rounded.CleaningServices, ToolCategory.STORAGE_CLEANER, "Clean & Shred",
            isPopular = true, shortHint = "Clean junk",
            keywords = "clean junk cache free space storage cleaner duplicates whatsapp large files"
        ),
        ToolRegistryEntry(
            "file_manager", "File Manager (ZIP / 7z)",
            "Browse all folders, preview media, and create or extract ZIP/7z files",
            Icons.Rounded.Folder, ToolCategory.STORAGE_CLEANER, "Files & Archives",
            shortHint = "Browse files",
            keywords = "file manager explorer folders zip unzip 7z archive"
        ),
        ToolRegistryEntry(
            "secure_delete", "Secure Delete",
            "Permanently shred private files by overwriting data before deleting",
            Icons.Rounded.DeleteForever, ToolCategory.STORAGE_CLEANER, "Clean & Shred",
            shortHint = "Shred files",
            keywords = "secure delete shred erase permanent wipe files privacy"
        ),
        ToolRegistryEntry(
            "multiboot_usb", "Multiboot USB",
            "Set up a Ventoy bootable USB drive over OTG without root and add Windows or Linux ISOs",
            Icons.Rounded.Usb, ToolCategory.STORAGE_CLEANER, "Files & Archives",
            isPopular = true, shortHint = "Boot USB",
            keywords = "multiboot usb ventoy otg bootable iso windows linux ubuntu kali mint fedora debian exfat"
        ),
        ToolRegistryEntry(
            "fake_drive_checker", "Fake Drive Checker",
            "Test SD cards and USB pendrives for fake capacity, speed and errors without touching your files",
            Icons.Rounded.SdStorage, ToolCategory.STORAGE_CLEANER, "Files & Archives",
            isPopular = true, shortHint = "Verify drive",
            keywords = "fake drive checker sd card usb pendrive otg capacity h2testw speed test fat32 verify genuine"
        ),
        ToolRegistryEntry(
            "usb_cloner", "USB Cloner",
            "Back up a whole USB drive to a raw .img file and restore it with space check and SHA-256 verification",
            Icons.Rounded.Backup, ToolCategory.STORAGE_CLEANER, "Files & Archives",
            isPopular = true, shortHint = "Clone USB",
            keywords = "usb cloner clone backup restore image img raw sector sha256 verify otg pendrive"
        ),
        ToolRegistryEntry(
            "partition_viewer", "Partition viewer",
            "Inspect USB MBR/GPT partition layout, sizes and file systems strictly read-only over OTG",
            Icons.Rounded.Layers, ToolCategory.STORAGE_CLEANER, "Files & Archives",
            isPopular = true, shortHint = "MBR & GPT",
            keywords = "partition viewer mbr gpt efi exfat fat32 ntfs ext4 iso9660 usb otg read only"
        ),
        ToolRegistryEntry(
            "file_recovery", "File recovery",
            "Scan USB drives and card readers read-only for deleted photos, videos and documents, saving safely to another drive",
            Icons.Rounded.SdStorage, ToolCategory.STORAGE_CLEANER, "Files & Archives",
            isPopular = true, shortHint = "Recover files",
            keywords = "file recovery undelete deleted photos videos documents usb card reader otg read only carve fat32"
        ),

        // =========================================================================
        // 7. MEDIA AND DOWNLOADER
        // =========================================================================
        ToolRegistryEntry(
            "video_downloader", "Video Downloader",
            "Save online videos, reels, audio & photos in up to 4K or MP3",
            Icons.Rounded.Download, ToolCategory.MEDIA_DOWNLOADER, "Download & Edit",
            route = "downloader", isPopular = true, shortHint = "Save videos",
            keywords = "download video youtube instagram reels mp3 audio saver ytdlp"
        ),
        ToolRegistryEntry(
            "gif_video_trimmer", "GIF & Video Trimmer",
            "Cut video clips precisely or turn short moments into smooth GIFs",
            Icons.Rounded.VideoFile, ToolCategory.MEDIA_DOWNLOADER, "Download & Edit",
            shortHint = "Trim / GIF",
            keywords = "trim video cut clip gif maker converter edit"
        ),
        ToolRegistryEntry(
            "bg_remover", "Background Remover",
            "Erase photo backgrounds offline and export crisp transparent PNGs",
            Icons.Rounded.PhotoSizeSelectLarge, ToolCategory.MEDIA_DOWNLOADER, "Download & Edit",
            shortHint = "Cutout PNG",
            keywords = "remove background cutout transparent png sticker photo edit"
        ),
        ToolRegistryEntry(
            "ai_photo_studio", "AI Photo Studio",
            "33-tool offline AI photo editor with layers, upscale, inpainting, cutout, portrait & ONNX/TFLite models",
            Icons.Rounded.AutoAwesome, ToolCategory.MEDIA_DOWNLOADER, "Download & Edit",
            isPopular = true, shortHint = "33 AI tools",
            keywords = "ai photo studio shop extender enhance background object eraser upscale restoration colorize unblur face portrait inpaint outpaint crop resize retouch blur sky relight shadow watermark text compression collage sticker text2img img2img onnx tflite"
        ),
        ToolRegistryEntry(
            "image_compressor", "Image Compressor",
            "Shrink photo file sizes in batches while keeping sharp image quality",
            Icons.Rounded.PhotoSizeSelectLarge, ToolCategory.MEDIA_DOWNLOADER, "Download & Edit",
            shortHint = "Shrink pics",
            keywords = "compress resize photo image reduce mb kb batch"
        ),
        ToolRegistryEntry(
            "image_converter", "Image Converter & EXIF",
            "Convert JPEG/PNG/WEBP images and remove hidden GPS location tags",
            Icons.Rounded.PhotoSizeSelectLarge, ToolCategory.MEDIA_DOWNLOADER, "Download & Edit",
            shortHint = "Convert / EXIF",
            keywords = "convert png jpg webp exif metadata strip gps privacy"
        ),
        ToolRegistryEntry(
            "video_compressor", "Video Compressor",
            "Reduce large video sizes quickly for easy WhatsApp or email sharing",
            Icons.Rounded.VideoFile, ToolCategory.MEDIA_DOWNLOADER, "Download & Edit",
            shortHint = "Shrink video",
            keywords = "compress video shrink mp4 reduce file size"
        ),
        ToolRegistryEntry(
            "camera_info", "Camera Info",
            "View full camera sensor specs, megapixels, aperture & focal length",
            Icons.Rounded.CameraAlt, ToolCategory.MEDIA_DOWNLOADER, "Camera, Audio & Cast",
            shortHint = "Camera specs",
            keywords = "camera specs sensor mp aperture camera2 api lens"
        ),
        ToolRegistryEntry(
            "audio_toolbox", "Audio Toolbox",
            "Inspect Bluetooth earbuds/speakers, tune 5-band EQ, test L/R, mic, delay, BLE signal, dust tone & export shop PDF",
            Icons.Rounded.GraphicEq, ToolCategory.MEDIA_DOWNLOADER, "Camera, Audio & Cast",
            isPopular = true, shortHint = "Earbuds & EQ",
            keywords = "audio toolbox bluetooth earbuds headphones neckband speaker equalizer bass boost surround battery codec ldac aac mic test delay sweep dust eject find ble widget pdf report"
        ),
        ToolRegistryEntry(
            "audio_tools", "Audio Tools",
            "Test left/right speakers, check mic input & play water-eject tones",
            Icons.Rounded.VolumeUp, ToolCategory.MEDIA_DOWNLOADER, "Camera, Audio & Cast",
            shortHint = "Speaker test",
            keywords = "speaker test water eject clean speaker mic stereo sound"
        ),
        ToolRegistryEntry(
            "decibel_meter", "Decibel Meter",
            "Measure room noise levels live in dB with min, max & average chart",
            Icons.Rounded.GraphicEq, ToolCategory.MEDIA_DOWNLOADER, "Camera, Audio & Cast",
            shortHint = "Sound meter",
            keywords = "decibel db sound noise level meter microphone"
        ),
        ToolRegistryEntry(
            "color_picker", "Color Picker",
            "Pick exact HEX, RGB & HSL color codes from any photo or your camera",
            Icons.Rounded.ColorLens, ToolCategory.MEDIA_DOWNLOADER, "Camera, Audio & Cast",
            shortHint = "Pick colors",
            keywords = "color picker hex rgb hsl eyedropper palette"
        ),
        ToolRegistryEntry(
            "screen_mirror", "Screen Mirror",
            "Mirror your phone screen to a PC browser or open Wireless Cast",
            Icons.Rounded.Cast, ToolCategory.MEDIA_DOWNLOADER, "Camera, Audio & Cast",
            shortHint = "Cast screen",
            keywords = "screen mirror cast tv pc browser wireless display"
        ),

        // =========================================================================
        // 8. AUTOMATION AND GAMING
        // =========================================================================
        ToolRegistryEntry(
            "automation_hub", "Automation Hub",
            "Turn on 1-tap daily routines or build custom WHEN -> THEN rules",
            Icons.Rounded.AutoAwesome, ToolCategory.AUTOMATION_GAMING, "Automation Hub",
            isPopular = true, shortHint = "Auto rules",
            keywords = "automation routines macros rules templates tasker trigger"
        ),
        ToolRegistryEntry(
            "automation_builder", "Create Automation",
            "Build a custom 3-step WHEN -> ONLY IF -> THEN rule in seconds",
            Icons.Rounded.AddCircleOutline, ToolCategory.AUTOMATION_GAMING, "Automation Hub",
            shortHint = "New rule",
            keywords = "create automation custom rule builder trigger action"
        ),
        ToolRegistryEntry(
            "automation_history", "Automation History",
            "See when your routines ran, what triggered them & permission status",
            Icons.Rounded.History, ToolCategory.AUTOMATION_GAMING, "Automation Hub",
            shortHint = "Run logs",
            keywords = "automation log history runs triggers"
        ),
        // 12 Smart Automation Tools
        ToolRegistryEntry(
            "auto_battery_guard", "Battery & Charge Guard",
            "Get an alert at 85%/95% charge to protect long-term battery health",
            Icons.Rounded.BatteryChargingFull, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            shortHint = "Charge guard",
            keywords = "battery charge limit alarm 85 95 full charge reminder"
        ),
        ToolRegistryEntry(
            "auto_sleep_routine", "Sleep & Night Routine",
            "Automatically enable DND, dim screen & silence phone at bedtime",
            Icons.Rounded.Brightness6, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            shortHint = "Night mode",
            keywords = "sleep bedtime night routine dnd mute dim grayscale"
        ),
        ToolRegistryEntry(
            "auto_bluetooth_play", "Bluetooth & Earbuds Auto-Play",
            "Set volume and launch your music app when earbuds or car connect",
            Icons.Rounded.BluetoothSearching, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            shortHint = "Earbud play",
            keywords = "bluetooth earbuds headphones car auto play music spotify"
        ),
        ToolRegistryEntry(
            "auto_per_app_profiles", "Per-App Display & Audio",
            "Auto-adjust brightness, rotation & volume whenever chosen apps open",
            Icons.Rounded.Tune, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            shortHint = "App profiles",
            keywords = "per app brightness rotation volume auto settings"
        ),
        ToolRegistryEntry(
            "auto_notification_filter", "Notification Auto-Filter",
            "Auto-dismiss spam alerts while highlighting important OTP & bank texts",
            Icons.Rounded.Shield, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            shortHint = "Filter spam",
            keywords = "notification filter mute spam otp bank work"
        ),
        ToolRegistryEntry(
            "auto_gesture_triggers", "Gesture Triggers (Flip & Shake)",
            "Flip phone face-down to silence or shake twice for quick flashlight",
            Icons.Rounded.FlashlightOn, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            shortHint = "Flip & shake",
            keywords = "shake flashlight flip silence gesture shortcut"
        ),
        ToolRegistryEntry(
            "auto_focus_blocker", "Focus & Doom-Scroll Blocker",
            "Limit distracting social apps with daily caps & grayscale reminders",
            Icons.Rounded.HourglassTop, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            shortHint = "Focus mode",
            keywords = "focus study block social media doomscroll app timer"
        ),
        ToolRegistryEntry(
            "auto_lock_privacy_flip", "Lock-Screen Privacy Flip",
            "Turn off GPS, Bluetooth & NFC when locked and restore on unlock",
            Icons.Rounded.Lock, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            tier = ToolTier.PRO, shortHint = "Lock privacy",
            keywords = "privacy lock screen disable gps bluetooth nfc shizuku"
        ),
        ToolRegistryEntry(
            "auto_smart_network", "Smart Wi-Fi & 4G/5G Switcher",
            "Switch Private DNS or mobile data automatically on trusted Wi-Fi",
            Icons.Rounded.Wifi, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            tier = ToolTier.PRO, shortHint = "Smart net",
            keywords = "smart wifi 4g 5g switcher dns trusted network shizuku"
        ),
        ToolRegistryEntry(
            "auto_hibernate_apps", "Auto-Hibernate Background Apps",
            "Freeze or stop heavy background apps automatically after screen-off",
            Icons.Rounded.AcUnit, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            tier = ToolTier.PRO, shortHint = "Auto freeze",
            keywords = "hibernate freeze background apps screen off battery saver shizuku"
        ),
        ToolRegistryEntry(
            "auto_scheduled_cleaner", "Scheduled Junk & Cache Alert",
            "Remind or trim caches & old APKs while charging on Wi-Fi",
            Icons.Rounded.CleaningServices, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            shortHint = "Auto clean",
            keywords = "scheduled cleaner cache junk apk cleanup charging"
        ),
        ToolRegistryEntry(
            "auto_qs_tiles", "Quick Settings Automation Tiles",
            "Pin your favorite automation actions right in Android Quick Settings",
            Icons.Rounded.Widgets, ToolCategory.AUTOMATION_GAMING, "Smart Automation",
            shortHint = "QS tiles",
            keywords = "quick settings tiles notification shade shortcut"
        ),
        // 6 Gaming Tools + Live FPS Overlay
        ToolRegistryEntry(
            "gaming_mode_booster", "Auto Game Mode Booster",
            "Enable DND, lock brightness & clear background load when games open",
            Icons.Rounded.Speed, ToolCategory.AUTOMATION_GAMING, "Gaming Tools",
            shortHint = "Game boost",
            keywords = "game booster gaming mode dnd lag fix performance"
        ),
        ToolRegistryEntry(
            "gaming_refresh_locker", "Per-Game Refresh Rate Locker",
            "Lock 90/120/144Hz inside games and return to 60Hz when you exit",
            Icons.Rounded.ScreenshotMonitor, ToolCategory.AUTOMATION_GAMING, "Gaming Tools",
            tier = ToolTier.PRO, shortHint = "120Hz lock",
            keywords = "refresh rate 90hz 120hz 144hz game fps lock shizuku"
        ),
        ToolRegistryEntry(
            "gaming_ping_monitor", "Live Ping & Network Monitor",
            "Watch real-time ping ms and packet drops with a floating game badge",
            Icons.Rounded.NetworkCheck, ToolCategory.AUTOMATION_GAMING, "Gaming Tools",
            shortHint = "Live ping",
            keywords = "ping monitor ms latency packet loss gaming overlay"
        ),
        ToolRegistryEntry(
            "gaming_thermal_guard", "Thermal & Overheat Guard",
            "Get a 42°C overheat warning & auto-dim during long gaming sessions",
            Icons.Rounded.Thermostat, ToolCategory.AUTOMATION_GAMING, "Gaming Tools",
            shortHint = "Temp guard",
            keywords = "gaming overheat temperature alert thermal throttle guard"
        ),
        ToolRegistryEntry(
            "gaming_crosshair_afk", "Floating Crosshair & AFK Lock",
            "Add a custom screen crosshair plus an OLED-black AFK touch-lock shield",
            Icons.Rounded.Layers, ToolCategory.AUTOMATION_GAMING, "Gaming Tools",
            shortHint = "Crosshair+",
            keywords = "crosshair aim reticle afk touch lock oled gaming"
        ),
        ToolRegistryEntry(
            "gaming_edge_sidebar", "In-Game Edge Quick Sidebar",
            "Swipe an in-game sidebar for DND, RAM trim, live temp, ping & timer",
            Icons.Rounded.Shortcut, ToolCategory.AUTOMATION_GAMING, "Gaming Tools",
            shortHint = "Game bar",
            keywords = "game sidebar edge panel turbo overlay dnd temp ping"
        ),
        ToolRegistryEntry(
            "live_overlay", "Gaming FPS & Stats Overlay",
            "Show a draggable floating meter for live FPS, CPU, RAM & battery",
            Icons.Rounded.Layers, ToolCategory.AUTOMATION_GAMING, "Gaming Tools",
            shortHint = "FPS meter",
            keywords = "fps meter counter cpu ram battery floating overlay"
        ),

        // =========================================================================
        // 9. PRO (SHIZUKU)
        // =========================================================================
        ToolRegistryEntry(
            "shizuku_pro_tools", "Shizuku Pro Hub",
            "Unlock no-root system battery saver, charge limits & power controls",
            Icons.Rounded.Security, ToolCategory.PRO_SHIZUKU, "Shizuku Pro Tools",
            tier = ToolTier.PRO, shortHint = "Pro hub",
            keywords = "shizuku adb no root system controls battery saver"
        ),
        ToolRegistryEntry(
            "shizuku_component_blocker", "Component Blocker",
            "Disable app auto-start receivers, background services & ad trackers",
            Icons.Rounded.AppBlocking, ToolCategory.PRO_SHIZUKU, "Shizuku Pro Tools",
            tier = ToolTier.PRO, shortHint = "Stop trackers",
            keywords = "component blocker disable receivers services trackers boot shizuku"
        ),
        ToolRegistryEntry(
            "shizuku_advanced_installer", "Advanced Installer",
            "Batch-install .apk/.apks/.xapk bundles silently with custom flags",
            Icons.Rounded.InstallMobile, ToolCategory.PRO_SHIZUKU, "Shizuku Pro Tools",
            tier = ToolTier.PRO, shortHint = "Silent install",
            keywords = "silent batch apk installer xapk apks downgrade shizuku"
        ),
        ToolRegistryEntry(
            "shizuku_doze_standby", "Doze & Standby Manager",
            "Put idle apps into deep sleep standby buckets to extend battery life",
            Icons.Rounded.BatteryChargingFull, ToolCategory.PRO_SHIZUKU, "Shizuku Pro Tools",
            tier = ToolTier.PRO, shortHint = "Deep doze",
            keywords = "doze deep sleep standby buckets battery saver shizuku"
        ),
        ToolRegistryEntry(
            "shizuku_wakeup_inspector", "Wakeup Inspector",
            "See which apps wake your phone from sleep and drain idle battery",
            Icons.Rounded.Speed, ToolCategory.PRO_SHIZUKU, "Shizuku Pro Tools",
            tier = ToolTier.PRO, shortHint = "Wakelocks",
            keywords = "wakelock wakeup alarms idle battery drain inspector shizuku"
        ),
        ToolRegistryEntry(
            "shizuku_job_manager", "Background Job Manager",
            "Inspect, trigger, or cancel scheduled Android background jobs",
            Icons.Rounded.Memory, ToolCategory.PRO_SHIZUKU, "Shizuku Pro Tools",
            tier = ToolTier.PRO, shortHint = "Bg jobs",
            keywords = "background jobs scheduler cancel restrict shizuku"
        ),
        ToolRegistryEntry(
            "shizuku_display_tweaks", "Display tweaks",
            "Adjust screen size (DPI) and refresh rate via Shizuku with auto-revert safety",
            Icons.Rounded.ScreenshotMonitor, ToolCategory.PRO_SHIZUKU, "Shizuku Pro Tools",
            tier = ToolTier.PRO, shortHint = "Size & Hz",
            keywords = "display tweaks dpi screen size resolution refresh rate 120hz shizuku wm density"
        ),
        ToolRegistryEntry(
            "pro_tutorials", "Pro & Install Tutorials",
            "Easy step-by-step guides for Shizuku setup & Play Protect prompts",
            Icons.Rounded.EditNote, ToolCategory.PRO_SHIZUKU, "Guides",
            shortHint = "Setup guide",
            keywords = "tutorial guide how to shizuku play protect help beginner"
        ),

        // =========================================================================
        // 10. CUSTOMIZE (Widgets, themes, wallpapers, system look)
        // =========================================================================
        ToolRegistryEntry(
            "edge_panel", "Edge Panel",
            "Swipe-in side panel for favorite apps, contacts, calculator & clipboard",
            Icons.Rounded.Layers, ToolCategory.CUSTOMIZE, "Screen & Shortcuts",
            shortHint = "Edge drawer",
            keywords = "edge panel sidebar samsung apps contacts quick drawer"
        ),
        ToolRegistryEntry(
            "wallpapers_hub", "Wallpaper Studio",
            "Browse daily 4K & AMOLED wallpapers with live preview & collections",
            Icons.Rounded.Wallpaper, ToolCategory.CUSTOMIZE, "Screen & Shortcuts",
            isPopular = true, shortHint = "4K walls",
            keywords = "wallpaper 4k amoled dark backgrounds home screen lock screen"
        ),
        ToolRegistryEntry(
            "widgets", "Home Screen Widgets",
            "Add live Battery, RAM, CPU, Storage & Quick Action home widgets",
            Icons.Rounded.Widgets, ToolCategory.CUSTOMIZE, "Widgets & Theme",
            route = "widgets", shortHint = "Add widgets",
            keywords = "widgets home screen battery ram cpu shortcut"
        ),
        ToolRegistryEntry(
            "theme_look", "Theme & Color Studio",
            "Switch Dark, AMOLED, Light, Material You & 8 accent color themes",
            Icons.Rounded.Palette, ToolCategory.CUSTOMIZE, "Widgets & Theme",
            route = "settings?category=APPEARANCE", shortHint = "App theme",
            keywords = "theme dark mode amoled accent colors material you"
        ),
        ToolRegistryEntry(
            "display_look", "Display & Simple Mode",
            "Pick 120Hz refresh rate, Simple Mode layout & animation speed",
            Icons.Rounded.Tune, ToolCategory.CUSTOMIZE, "Widgets & Theme",
            route = "settings?category=DISPLAY_PERFORMANCE", shortHint = "120Hz & UI",
            keywords = "display refresh rate 120hz simple mode animations"
        ),
        ToolRegistryEntry(
            "screen_filters", "Screen Filters",
            "Soften night glare with a warm blue-light filter & extra-dim mode",
            Icons.Rounded.Brightness6, ToolCategory.CUSTOMIZE, "Screen & Shortcuts",
            shortHint = "Night dim",
            keywords = "blue light filter extra dim night screen eye comfort"
        ),
        ToolRegistryEntry(
            "quick_shortcuts", "System Shortcuts",
            "Jump straight into hidden Android system & developer settings pages",
            Icons.Rounded.Shortcut, ToolCategory.CUSTOMIZE, "Screen & Shortcuts",
            shortHint = "Hidden menu",
            keywords = "hidden settings shortcuts android system developer menu"
        ),

        // =========================================================================
        // 11. UTILITIES
        // =========================================================================
        ToolRegistryEntry(
            "screen_translate", "Live Screen Translate",
            "Translate any app screen live in-place from your Quick Settings tile — works offline & online",
            Icons.Rounded.TextFields, ToolCategory.UTILITIES, "Scanners & Price",
            isPopular = true, shortHint = "Screen trans",
            keywords = "translate screen live quick settings tile offline online hindi tamil urdu english ocr mlkit"
        ),
        ToolRegistryEntry(
            "document_scanner", "Scanner & PDF Tools",
            "Scan documents & IDs offline, merge/split/compress PDFs & run OCR",
            Icons.Rounded.DocumentScanner, ToolCategory.UTILITIES, "Scanners & Price",
            isPopular = true, shortHint = "Scan & PDF",
            keywords = "pdf scanner document ocr text extract merge split compress sign"
        ),
        ToolRegistryEntry(
            "price_tracker", "Price Tracker",
            "Track price drops on Amazon, Flipkart, Myntra & more with alerts",
            Icons.Rounded.ShoppingBag, ToolCategory.UTILITIES, "Scanners & Price",
            shortHint = "Price drops",
            keywords = "price tracker amazon flipkart myntra deal alert shopping drop"
        ),
        ToolRegistryEntry(
            "qr_scanner", "QR Scanner & Generator",
            "Scan any QR or barcode fast and create custom text or contact QRs",
            Icons.Rounded.QrCodeScanner, ToolCategory.UTILITIES, "Scanners & Price",
            shortHint = "QR & bar",
            keywords = "qr code scanner barcode reader generator vcard"
        ),
        ToolRegistryEntry(
            "clipboard", "Clipboard History",
            "Pin, search & copy your recently copied text snippets anytime",
            Icons.Rounded.ContentPaste, ToolCategory.UTILITIES, "Notes & Security",
            shortHint = "Saved clips",
            keywords = "clipboard history copy paste snippets pin text"
        ),
        ToolRegistryEntry(
            "quick_notes", "Quick Notes",
            "Jot down fast offline notes and search them instantly",
            Icons.Rounded.EditNote, ToolCategory.UTILITIES, "Notes & Security",
            shortHint = "Fast notes",
            keywords = "notes memo notepad offline scratchpad"
        ),
        ToolRegistryEntry(
            "text_tools", "Text & File Hash Tools",
            "Count words, change text case & verify MD5/SHA-256 file checksums",
            Icons.Rounded.TextFields, ToolCategory.UTILITIES, "Notes & Security",
            shortHint = "Text & hash",
            keywords = "word count case converter md5 sha256 checksum hash verify"
        ),
        ToolRegistryEntry(
            "password_tools", "Password Generator",
            "Create strong offline passwords and test password strength safely",
            Icons.Rounded.Password, ToolCategory.UTILITIES, "Notes & Security",
            shortHint = "Strong pass",
            keywords = "password generator random strong check security"
        ),
        ToolRegistryEntry(
            "flashlight", "Flashlight",
            "Bright torch with intensity levels, SOS signal, strobe & screen light",
            Icons.Rounded.FlashlightOn, ToolCategory.UTILITIES, "Everyday Tools",
            shortHint = "Torch & SOS",
            keywords = "flashlight torch sos strobe bright light"
        ),
        ToolRegistryEntry(
            "clock_tools", "Stopwatch, Timer & Clock",
            "Lap stopwatch, quick countdown timer & world clock in one screen",
            Icons.Rounded.Timer, ToolCategory.UTILITIES, "Everyday Tools",
            shortHint = "Timers",
            keywords = "stopwatch timer countdown lap world clock"
        ),
        ToolRegistryEntry(
            "unit_converter", "Unit Converter & Calc",
            "Convert length, weight, temp, data & speed plus a quick calculator",
            Icons.Rounded.Calculate, ToolCategory.UTILITIES, "Everyday Tools",
            shortHint = "Convert",
            keywords = "unit converter calculator length weight temperature currency data"
        ),
        ToolRegistryEntry(
            "serial_terminal", "Serial Terminal",
            "Connect CH340, CP210x, FTDI or USB CDC devices over OTG with baud selection and log saving",
            Icons.Rounded.Terminal, ToolCategory.UTILITIES, "Everyday Tools",
            isPopular = true, shortHint = "USB OTG UART",
            keywords = "serial terminal otg usb uart ch340 cp210x ftdi cdc esp32 arduino baud console log"
        ),
        ToolRegistryEntry(
            "esp32_flasher", "ESP32 Flasher",
            "Detect ESP32 boards over OTG, check .bin fit and flash firmware with verification",
            Icons.Rounded.Memory, ToolCategory.UTILITIES, "Everyday Tools",
            isPopular = true, shortHint = "Flash ESP32",
            keywords = "esp32 esp8266 esp32-s3 esp32-c3 flasher firmware bin bootloader esptool otg usb"
        ),

        // =========================================================================
        // 12. ROOT & LSPOSED
        // =========================================================================
        ToolRegistryEntry(
            "root_module_hub", "Root & LSPosed Module Hub",
            "Download & install WaEnhancer, LSPosed, AdAway, Neo Backup, Magisk & KernelSU from official GitHub releases",
            Icons.Rounded.Download, ToolCategory.ROOT_SUPERUSER, "Module Hub & Extensions",
            tier = ToolTier.ROOT, isPopular = true, shortHint = "WaEnhancer+",
            keywords = "waenhancer lsposed vector magisk kernelsu apatch adaway neo backup app manager xposed github hub root"
        ),
        ToolRegistryEntry(
            "root_shell", "Root Shell & Quick Scripts",
            "Run su commands and one-tap system presets (id, SELinux, magisk -v, fstrim) with live output",
            Icons.Rounded.Build, ToolCategory.ROOT_SUPERUSER, "Root System Tools",
            tier = ToolTier.ROOT, shortHint = "SU Terminal",
            keywords = "root shell terminal su command script fstrim getenforce magisk dumpsys"
        ),
        ToolRegistryEntry(
            "root_module_manager", "Magisk / KernelSU Module Manager",
            "Inspect /data/adb/modules, toggle enable/disable flags or queue module removal",
            Icons.Rounded.Layers, ToolCategory.ROOT_SUPERUSER, "Root System Tools",
            tier = ToolTier.ROOT, shortHint = "Modules",
            keywords = "magisk kernelsu apatch modules lsposed zygisk disable remove reboot"
        ),
        ToolRegistryEntry(
            "root_hosts_blocker", "System-Wide Hosts Ad Blocker",
            "Block ads and trackers globally at /etc/hosts with StevenBlack / OISD lists & custom rules",
            Icons.Rounded.Shield, ToolCategory.ROOT_SUPERUSER, "Root System Tools",
            tier = ToolTier.ROOT, shortHint = "Hosts AdBlock",
            keywords = "hosts adblock systemless stevenblack oisd adaway root block ads"
        ),
        ToolRegistryEntry(
            "root_app_backup", "Full App + Data Backup & Restore",
            "Back up APKs AND private app data (/data/data) as tar.gz archives with UID-safe restore",
            Icons.Rounded.Backup, ToolCategory.ROOT_SUPERUSER, "Root System Tools",
            tier = ToolTier.ROOT, shortHint = "App + Data",
            keywords = "root backup titanium neo backup data tar gz restore apk"
        ),
        ToolRegistryEntry(
            "root_debloater", "Root Debloater & System App Freezer",
            "Disable, suspend, or uninstall bloatware with protected-system guard and 1-tap restore",
            Icons.Rounded.DeleteSweep, ToolCategory.ROOT_SUPERUSER, "Root System Tools",
            tier = ToolTier.ROOT, shortHint = "Root Debloat",
            keywords = "root debloater freeze disable uninstall bloatware system apps"
        ),
        ToolRegistryEntry(
            "root_cpu_thermal", "CPU, GPU & Thermal Control",
            "Read and tune CPU governors, cluster frequencies, GPU clocks & thermal status",
            Icons.Rounded.Memory, ToolCategory.ROOT_SUPERUSER, "Performance & Hardware",
            tier = ToolTier.ROOT, shortHint = "CPU Tuning",
            keywords = "cpu governor frequency gpu thermal kernel performance powersave schedutil root"
        ),
        ToolRegistryEntry(
            "root_wifi_passwords", "Saved Wi-Fi Password Viewer",
            "Read saved Wi-Fi SSIDs & passwords from WifiConfigStore.xml with tap-to-reveal & QR share",
            Icons.Rounded.Wifi, ToolCategory.ROOT_SUPERUSER, "Performance & Hardware",
            tier = ToolTier.ROOT, shortHint = "Wi-Fi Passwords",
            keywords = "wifi password viewer saved networks qr share wificonfigstore root"
        ),
        ToolRegistryEntry(
            "root_power_menu", "Advanced Power & Reboot Menu",
            "Reboot to System, Recovery, Bootloader/Fastboot, Download/EDL, Soft Reboot, or Restart SystemUI",
            Icons.Rounded.Tune, ToolCategory.ROOT_SUPERUSER, "Performance & Hardware",
            tier = ToolTier.ROOT, shortHint = "Reboot Menu",
            keywords = "reboot recovery bootloader fastboot download edl soft reboot systemui power menu root"
        ),
        ToolRegistryEntry(
            "root_build_props", "Build Properties & System Tweaks",
            "Search all Android getprop properties and apply live runtime resetprop / setprop overrides",
            Icons.Rounded.EditNote, ToolCategory.ROOT_SUPERUSER, "Performance & Hardware",
            tier = ToolTier.ROOT, shortHint = "Build Props",
            keywords = "build.prop getprop resetprop setprop system properties tweaks root"
        )
    )

    private val byIdMap: Map<String, ToolRegistryEntry> = allTools.associateBy { it.id }

    fun findById(id: String): ToolRegistryEntry? = byIdMap[id] ?: byIdMap[id.lowercase()]

    fun byCategory(category: ToolCategory): List<ToolRegistryEntry> =
        allTools.filter { it.category == category }

    fun toolsForCategory(category: ToolCategory): List<ToolRegistryEntry> = byCategory(category)

    fun subCategoriesFor(category: ToolCategory): List<String> =
        byCategory(category).map { it.subCategory }.distinct()

    fun iconForCategory(category: ToolCategory): ImageVector = dashboardCategoryIcon(category)
}
