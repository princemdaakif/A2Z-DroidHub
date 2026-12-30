package com.example.feature.dashboard

import androidx.compose.runtime.Immutable
import com.example.feature.tools.ToolCategory

enum class DirectoryHubGroupId {
    PC_TOOLS,
    MY_DEVICE,
    FILES_AND_SHARE,
    INTERNET_AND_PRIVACY,
    APPS,
    MEDIA,
    GAMING_AND_AUTO,
    SHIZUKU_TOOLS,
    ROOT_TOOLS,
    MORE
}

@Immutable
data class DirectoryHubGroupSpec(
    val id: DirectoryHubGroupId,
    val badgeText: String,
    val title: String,
    val subtitle: String,
    val categories: List<ToolCategory>
)

@Immutable
data class NumberedToolSpec(
    val number: Int,
    val toolId: String,
    val title: String,
    val subtitle: String
)

enum class PcSectionTone {
    USB_DRIVE,
    CONTROL_PC,
    BOARDS
}

@Immutable
data class PcToolSectionSpec(
    val title: String,
    val tone: PcSectionTone,
    val items: List<NumberedToolSpec>
)

/**
 * Single source of truth for the 10-group "All tools" directory,
 * the curated 9-tool "PC tools" sub-screen, and the 4-tool "Shizuku tools" sub-screen.
 */
object DirectoryCatalog {

    val hubGroups: List<DirectoryHubGroupSpec> = listOf(
        DirectoryHubGroupSpec(
            id = DirectoryHubGroupId.PC_TOOLS,
            badgeText = "PC",
            title = "PC tools",
            subtitle = "USB, boot drive, serial, PC link",
            categories = listOf(ToolCategory.STORAGE_CLEANER, ToolCategory.TRANSFER_SHARE, ToolCategory.UTILITIES)
        ),
        DirectoryHubGroupSpec(
            id = DirectoryHubGroupId.MY_DEVICE,
            badgeText = "D",
            title = "My device",
            subtitle = "Health, battery, tests",
            categories = listOf(ToolCategory.DEVICE_HEALTH, ToolCategory.BATTERY_POWER)
        ),
        DirectoryHubGroupSpec(
            id = DirectoryHubGroupId.FILES_AND_SHARE,
            badgeText = "F",
            title = "Files and share",
            subtitle = "Send, clean, recover",
            categories = listOf(ToolCategory.TRANSFER_SHARE, ToolCategory.STORAGE_CLEANER)
        ),
        DirectoryHubGroupSpec(
            id = DirectoryHubGroupId.INTERNET_AND_PRIVACY,
            badgeText = "N",
            title = "Internet and privacy",
            subtitle = "Wi-Fi, DNS, ad block",
            categories = listOf(ToolCategory.NETWORK_PRIVACY)
        ),
        DirectoryHubGroupSpec(
            id = DirectoryHubGroupId.APPS,
            badgeText = "A",
            title = "Apps",
            subtitle = "Install, back up, remove",
            categories = listOf(ToolCategory.APPS_PACKAGES)
        ),
        DirectoryHubGroupSpec(
            id = DirectoryHubGroupId.MEDIA,
            badgeText = "M",
            title = "Photo, video and music",
            subtitle = "Download and edit",
            categories = listOf(ToolCategory.MEDIA_DOWNLOADER)
        ),
        DirectoryHubGroupSpec(
            id = DirectoryHubGroupId.GAMING_AND_AUTO,
            badgeText = "G",
            title = "Gaming and automation",
            subtitle = "Boost and routines",
            categories = listOf(ToolCategory.AUTOMATION_GAMING)
        ),
        DirectoryHubGroupSpec(
            id = DirectoryHubGroupId.SHIZUKU_TOOLS,
            badgeText = "S",
            title = "Shizuku tools",
            subtitle = "Extra control, no root",
            categories = listOf(ToolCategory.PRO_SHIZUKU)
        ),
        DirectoryHubGroupSpec(
            id = DirectoryHubGroupId.ROOT_TOOLS,
            badgeText = "R",
            title = "Root tools",
            subtitle = "Rooted phones only",
            categories = listOf(ToolCategory.ROOT_SUPERUSER)
        ),
        DirectoryHubGroupSpec(
            id = DirectoryHubGroupId.MORE,
            badgeText = "+",
            title = "More",
            subtitle = "Customize and utilities",
            categories = listOf(ToolCategory.CUSTOMIZE, ToolCategory.UTILITIES)
        )
    )

    val pcSections: List<PcToolSectionSpec> = listOf(
        PcToolSectionSpec(
            title = "USB drive",
            tone = PcSectionTone.USB_DRIVE,
            items = listOf(
                NumberedToolSpec(1, "multiboot_usb", "Multiboot USB", "Make a boot drive"),
                NumberedToolSpec(2, "usb_cloner", "USB cloner", "Back up or restore"),
                NumberedToolSpec(3, "fake_drive_checker", "Fake drive checker", "Test real size"),
                NumberedToolSpec(4, "partition_viewer", "Partition viewer", "See drive layout")
            )
        ),
        PcToolSectionSpec(
            title = "Control a PC",
            tone = PcSectionTone.CONTROL_PC,
            items = listOf(
                NumberedToolSpec(5, "pc_keyboard_mouse", "PC keyboard and mouse", "Over Bluetooth"),
                NumberedToolSpec(6, "pc_monitor", "PC monitor", "CPU, RAM, temperature"),
                NumberedToolSpec(7, "second_screen", "Second screen", "Extra display"),
                NumberedToolSpec(10, "game_controller_suite", "1v1 Game Controller", "PC & Smart TV gamepad")
            )
        ),
        PcToolSectionSpec(
            title = "Boards",
            tone = PcSectionTone.BOARDS,
            items = listOf(
                NumberedToolSpec(8, "serial_terminal", "Serial terminal", "Talk to a board"),
                NumberedToolSpec(9, "esp32_flasher", "ESP32 flasher", "Install firmware")
            )
        )
    )

    val pcFeaturedIds: Set<String> = pcSections
        .flatMap { it.items }
        .map { it.toolId }
        .toSet()

    val pcSearchPoolIds: List<String> = pcSections.flatMap { it.items }.map { it.toolId } + "pc_link"

    val shizukuFeaturedTools: List<NumberedToolSpec> = listOf(
        NumberedToolSpec(1, "shizuku_debloater", "App remover", "Disable unwanted apps"),
        NumberedToolSpec(2, "shizuku_firewall", "App internet control", "Block chosen apps"),
        NumberedToolSpec(3, "shizuku_advanced_installer", "Silent installer", "Install without prompts"),
        NumberedToolSpec(4, "shizuku_display_tweaks", "Display tweaks", "Size and refresh rate")
    )

    val shizukuFeaturedIds: Set<String> = shizukuFeaturedTools.map { it.toolId }.toSet()

    val shizukuMoreToolIds: List<String> = listOf(
        "shizuku_freezer",
        "shizuku_component_blocker",
        "shizuku_doze_standby",
        "shizuku_wakeup_inspector",
        "shizuku_job_manager",
        "shizuku_pro_tools",
        "pro_tutorials"
    )

    fun toolsForGroup(groupId: DirectoryHubGroupId): List<ToolRegistryEntry> = when (groupId) {
        DirectoryHubGroupId.PC_TOOLS -> pcSearchPoolIds.mapNotNull { ToolRegistry.findById(it) }
        DirectoryHubGroupId.MY_DEVICE -> ToolRegistry.allTools.filter {
            it.category == ToolCategory.DEVICE_HEALTH || it.category == ToolCategory.BATTERY_POWER
        }
        DirectoryHubGroupId.FILES_AND_SHARE -> ToolRegistry.allTools.filter {
            (it.category == ToolCategory.TRANSFER_SHARE || it.category == ToolCategory.STORAGE_CLEANER) &&
                it.id !in pcFeaturedIds
        }
        DirectoryHubGroupId.INTERNET_AND_PRIVACY -> ToolRegistry.byCategory(ToolCategory.NETWORK_PRIVACY)
        DirectoryHubGroupId.APPS -> ToolRegistry.byCategory(ToolCategory.APPS_PACKAGES)
        DirectoryHubGroupId.MEDIA -> ToolRegistry.byCategory(ToolCategory.MEDIA_DOWNLOADER)
        DirectoryHubGroupId.GAMING_AND_AUTO -> ToolRegistry.byCategory(ToolCategory.AUTOMATION_GAMING)
        DirectoryHubGroupId.SHIZUKU_TOOLS -> {
            (shizukuFeaturedTools.map { it.toolId } + shizukuMoreToolIds)
                .distinct()
                .mapNotNull { ToolRegistry.findById(it) }
        }
        DirectoryHubGroupId.ROOT_TOOLS -> ToolRegistry.byCategory(ToolCategory.ROOT_SUPERUSER)
        DirectoryHubGroupId.MORE -> ToolRegistry.allTools.filter {
            (it.category == ToolCategory.CUSTOMIZE || it.category == ToolCategory.UTILITIES) &&
                it.id !in pcFeaturedIds
        }
    }

    fun groupForInitialFilterKey(rawKey: String?): DirectoryHubGroupId? {
        if (rawKey.isNullOrBlank()) return null
        return when (rawKey.uppercase()) {
            "PC", "PC_TOOLS" -> DirectoryHubGroupId.PC_TOOLS
            "SHIZUKU", "PRO_SHIZUKU", "SHIZUKU_TOOLS" -> DirectoryHubGroupId.SHIZUKU_TOOLS
            "ROOT", "ROOT_SUPERUSER", "ROOT_TOOLS" -> DirectoryHubGroupId.ROOT_TOOLS
            "DEVICE_HEALTH", "BATTERY_POWER", "MY_DEVICE" -> DirectoryHubGroupId.MY_DEVICE
            "TRANSFER_SHARE", "STORAGE_CLEANER", "FILES_AND_SHARE" -> DirectoryHubGroupId.FILES_AND_SHARE
            "NETWORK_PRIVACY", "INTERNET_AND_PRIVACY" -> DirectoryHubGroupId.INTERNET_AND_PRIVACY
            "APPS_PACKAGES", "APPS" -> DirectoryHubGroupId.APPS
            "MEDIA_DOWNLOADER", "MEDIA" -> DirectoryHubGroupId.MEDIA
            "AUTOMATION_GAMING", "GAMING_AND_AUTO" -> DirectoryHubGroupId.GAMING_AND_AUTO
            "CUSTOMIZE", "UTILITIES", "MORE" -> DirectoryHubGroupId.MORE
            else -> null
        }
    }
}
