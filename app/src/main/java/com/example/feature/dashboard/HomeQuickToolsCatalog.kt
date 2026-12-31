package com.example.feature.dashboard

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.feature.tools.ToolCategory

@Immutable
data class QuickAccessCandidate(
    val id: String,
    val label: String,
    val shortHint: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val accentSecondary: Color,
    val groupLabel: String,
    val testTag: String
)

/**
 * Curated flagship "Big Tools" metadata for the Home screen's editable Top 9 Useful Tools grid.
 * Basic/everyday utilities (flashlight, calculator, quick notes, stopwatch, QR, clipboard, etc.)
 * are intentionally excluded from the Useful Tools section so Home stays clean and high-signal.
 */
object HomeQuickToolsCatalog {

    const val MAX_USEFUL_TOOLS = 9

    val DEFAULT_TOP_9_IDS: List<String> = listOf(
        "price_tracker",
        "tv_remote",
        "video_downloader",
        "wallpapers_hub",
        "vpn",
        "screen_translate",
        "document_scanner",
        "junk_cleaner",
        "audio_toolbox"
    )

    /**
     * Basic / everyday mini-tools excluded from the Home Useful Tools grid & editor picker.
     * They remain fully accessible via Search and the All Tools tab.
     */
    val EXCLUDED_BASIC_TOOL_IDS: Set<String> = setOf(
        "flashlight",
        "unit_converter",
        "clock_tools",
        "quick_notes",
        "clipboard",
        "password_tools",
        "text_tools",
        "qr_scanner",
        "wifi_qr",
        "transfer",
        "transfer_hub",
        "phone_health",
        "device_info",
        "device_export",
        "private_dns",
        "apps",
        "apps_store",
        "transfer_diagnostics",
        "wifi_info",
        "compass",
        "bubble_level",
        "ruler",
        "mirror",
        "magnifier",
        "sound_meter",
        "unit_calc",
        "calculator",
        "tip_calc",
        "age_calc",
        "stopwatch",
        "countdown",
        "world_clock",
        "counter",
        "dice_roller",
        "coin_flip",
        "random_picker",
        "screen_ruler",
        "protractor"
    )

    private data class FlagshipVisual(
        val label: String,
        val shortHint: String,
        val icon: ImageVector,
        val accent: Color,
        val accentSecondary: Color,
        val groupLabel: String,
        val priority: Int
    )

    private val flagshipOverrides: Map<String, FlagshipVisual> = mapOf(
        "price_tracker" to FlagshipVisual(
            label = "Price Tracker",
            shortHint = "Deal alerts",
            icon = Icons.Rounded.ShoppingBag,
            accent = Color(0xFF10B981),
            accentSecondary = Color(0xFF059669),
            groupLabel = "Featured",
            priority = 1
        ),
        "tv_remote" to FlagshipVisual(
            label = "TV Remote",
            shortHint = "Smart TV",
            icon = Icons.Rounded.Tv,
            accent = Color(0xFF38BDF8),
            accentSecondary = Color(0xFF0284C7),
            groupLabel = "Featured",
            priority = 2
        ),
        "video_downloader" to FlagshipVisual(
            label = "Video Saver",
            shortHint = "HD & audio",
            icon = Icons.Rounded.CloudDownload,
            accent = Color(0xFFF43F5E),
            accentSecondary = Color(0xFFE11D48),
            groupLabel = "Media",
            priority = 3
        ),
        "wallpapers_hub" to FlagshipVisual(
            label = "Wallpapers",
            shortHint = "4K AMOLED",
            icon = Icons.Rounded.Wallpaper,
            accent = Color(0xFF8B5CF6),
            accentSecondary = Color(0xFF6D28D9),
            groupLabel = "Media",
            priority = 4
        ),
        "vpn" to FlagshipVisual(
            label = "Global VPN",
            shortHint = "Free servers",
            icon = Icons.Rounded.Shield,
            accent = Color(0xFF3B82F6),
            accentSecondary = Color(0xFF1D4ED8),
            groupLabel = "Network",
            priority = 5
        ),
        "screen_translate" to FlagshipVisual(
            label = "Translate",
            shortHint = "Live screen",
            icon = Icons.Rounded.Translate,
            accent = Color(0xFF14B8A6),
            accentSecondary = Color(0xFF0D9488),
            groupLabel = "Featured",
            priority = 6
        ),
        "document_scanner" to FlagshipVisual(
            label = "PDF Studio",
            shortHint = "Scan & OCR",
            icon = Icons.Rounded.DocumentScanner,
            accent = Color(0xFFF59E0B),
            accentSecondary = Color(0xFFD97706),
            groupLabel = "Featured",
            priority = 7
        ),
        "junk_cleaner" to FlagshipVisual(
            label = "Cleaner",
            shortHint = "Free space",
            icon = Icons.Rounded.CleaningServices,
            accent = Color(0xFF22C55E),
            accentSecondary = Color(0xFF15803D),
            groupLabel = "Device",
            priority = 8
        ),
        "audio_toolbox" to FlagshipVisual(
            label = "Audio Lab",
            shortHint = "EQ & buds",
            icon = Icons.Rounded.Headphones,
            accent = Color(0xFF6366F1),
            accentSecondary = Color(0xFF4338CA),
            groupLabel = "Media",
            priority = 9
        ),
        "edge_panel" to FlagshipVisual(
            label = "Edge Panel",
            shortHint = "Side bar",
            icon = Icons.Rounded.ViewSidebar,
            accent = Color(0xFFA855F7),
            accentSecondary = Color(0xFF7E22CE),
            groupLabel = "Device",
            priority = 10
        ),
        "pc_link" to FlagshipVisual(
            label = "PC Link",
            shortHint = "HTTP & FTP",
            icon = Icons.Rounded.Lan,
            accent = Color(0xFF0EA5E9),
            accentSecondary = Color(0xFF0369A1),
            groupLabel = "Network",
            priority = 11
        ),
        "pc_keyboard_mouse" to FlagshipVisual(
            label = "PC Input",
            shortHint = "Touchpad",
            icon = Icons.Rounded.Computer,
            accent = Color(0xFF2563EB),
            accentSecondary = Color(0xFF1E40AF),
            groupLabel = "Network",
            priority = 12
        ),
        "wifi_freedom" to FlagshipVisual(
            label = "Wi-Fi Lab",
            shortHint = "Router tool",
            icon = Icons.Rounded.Router,
            accent = Color(0xFF06B6D4),
            accentSecondary = Color(0xFF0E7490),
            groupLabel = "Network",
            priority = 13
        ),
        "video_compressor" to FlagshipVisual(
            label = "Compressor",
            shortHint = "Shrink MP4",
            icon = Icons.Rounded.Videocam,
            accent = Color(0xFFEC4899),
            accentSecondary = Color(0xFFBE185D),
            groupLabel = "Media",
            priority = 14
        ),
        "shizuku_debloater" to FlagshipVisual(
            label = "Debloater",
            shortHint = "No root",
            icon = Icons.Rounded.AutoFixHigh,
            accent = Color(0xFF10B981),
            accentSecondary = Color(0xFF047857),
            groupLabel = "Device",
            priority = 15
        ),
        "shizuku_freezer" to FlagshipVisual(
            label = "App Freezer",
            shortHint = "Hibernate",
            icon = Icons.Rounded.BatteryChargingFull,
            accent = Color(0xFF38BDF8),
            accentSecondary = Color(0xFF0369A1),
            groupLabel = "Device",
            priority = 16
        ),
        "charger_tester" to FlagshipVisual(
            label = "Watt Meter",
            shortHint = "Live speed",
            icon = Icons.Rounded.Speed,
            accent = Color(0xFFF59E0B),
            accentSecondary = Color(0xFFB45309),
            groupLabel = "Device",
            priority = 17
        ),
        "esp32_flasher" to FlagshipVisual(
            label = "ESP32 Flash",
            shortHint = "USB OTG",
            icon = Icons.Rounded.Memory,
            accent = Color(0xFF6366F1),
            accentSecondary = Color(0xFF3730A3),
            groupLabel = "Device",
            priority = 18
        ),
        "serial_terminal" to FlagshipVisual(
            label = "Serial Port",
            shortHint = "OTG UART",
            icon = Icons.Rounded.Terminal,
            accent = Color(0xFF14B8A6),
            accentSecondary = Color(0xFF0F766E),
            groupLabel = "Device",
            priority = 19
        ),
        "game_controller_suite" to FlagshipVisual(
            label = "1v1 Gamepad",
            shortHint = "PC & TV QR",
            icon = Icons.Rounded.SportsEsports,
            accent = Color(0xFF6C7BFF),
            accentSecondary = Color(0xFF4338CA),
            groupLabel = "Featured",
            priority = 10
        ),
        "ai_photo_studio" to FlagshipVisual(
            label = "AI Studio",
            shortHint = "33 AI tools",
            icon = Icons.Rounded.AutoAwesome,
            accent = Color(0xFFFF2E93),
            accentSecondary = Color(0xFF7B2FF7),
            groupLabel = "Media",
            priority = 11
        )
    )

    fun isAllowedInUsefulTools(toolId: String): Boolean {
        return toolId !in EXCLUDED_BASIC_TOOL_IDS
    }

    fun buildCandidates(
        allTools: List<ToolRegistryEntry>,
        categoryAccentResolver: (ToolCategory) -> Color
    ): List<QuickAccessCandidate> {
        return allTools
            .asSequence()
            .filter { isAllowedInUsefulTools(it.id) }
            .filterNot { it.id == "device_info" || it.id == "transfer_hub" || it.id == "apps_store" }
            .map { tool ->
                val override = flagshipOverrides[tool.id]
                val baseAccent = override?.accent ?: categoryAccentResolver(tool.category)
                val secondAccent = override?.accentSecondary ?: baseAccent.copy(
                    red = (baseAccent.red * 0.72f).coerceIn(0f, 1f),
                    green = (baseAccent.green * 0.72f).coerceIn(0f, 1f),
                    blue = (baseAccent.blue * 0.72f).coerceIn(0f, 1f)
                )
                val group = override?.groupLabel ?: when (tool.category) {
                    ToolCategory.MEDIA_DOWNLOADER, ToolCategory.CUSTOMIZE -> "Media"
                    ToolCategory.NETWORK_PRIVACY, ToolCategory.TRANSFER_SHARE -> "Network"
                    ToolCategory.BATTERY_POWER, ToolCategory.STORAGE_CLEANER,
                    ToolCategory.PRO_SHIZUKU, ToolCategory.ROOT_SUPERUSER,
                    ToolCategory.DEVICE_HEALTH, ToolCategory.APPS_PACKAGES -> "Device"
                    else -> "Featured"
                }
                val candidate = QuickAccessCandidate(
                    id = tool.id,
                    label = override?.label ?: tool.name,
                    shortHint = override?.shortHint ?: tool.shortHint.ifBlank { shortCategoryLabel(tool.category) },
                    subtitle = tool.description,
                    icon = override?.icon ?: tool.icon,
                    accent = baseAccent,
                    accentSecondary = secondAccent,
                    groupLabel = group,
                    testTag = "quick_action_${tool.id}"
                )
                val rank = override?.priority ?: if (tool.isPopular) 50 else 100
                rank to candidate
            }
            .sortedWith(compareBy({ it.first }, { it.second.label }))
            .map { it.second }
            .toList()
    }

    /**
     * Resolves the active Useful Tools list (up to 9), filtering out basic tools and
     * ensuring the user always sees flagship tools when empty or reset.
     */
    fun resolveActiveUsefulTools(
        savedIds: List<String>,
        candidates: List<QuickAccessCandidate>
    ): List<QuickAccessCandidate> {
        val byId = candidates.associateBy { it.id }
        val filtered = savedIds
            .asSequence()
            .filter { isAllowedInUsefulTools(it) }
            .mapNotNull { byId[it] }
            .distinctBy { it.id }
            .take(MAX_USEFUL_TOOLS)
            .toList()
        if (filtered.isNotEmpty()) return filtered
        return DEFAULT_TOP_9_IDS.mapNotNull { byId[it] }.take(MAX_USEFUL_TOOLS)
    }
}
