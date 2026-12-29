package com.example.feature.dashboard

import com.example.data.local.UserSettings
import com.example.feature.shizuku.DisplayTweaksCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolsDirectoryStructureTest {

    @Test
    fun hubGroups_matchExactTenCategoriesAndOrder() {
        val groups = DirectoryCatalog.hubGroups
        assertEquals(10, groups.size)
        assertEquals(
            listOf("PC", "D", "F", "N", "A", "M", "G", "S", "R", "+"),
            groups.map { it.badgeText }
        )
        assertEquals(
            listOf(
                "PC tools",
                "My device",
                "Files and share",
                "Internet and privacy",
                "Apps",
                "Photo, video and music",
                "Gaming and automation",
                "Shizuku tools",
                "Root tools",
                "More"
            ),
            groups.map { it.title }
        )
    }

    @Test
    fun pcTools_containsExactNineNumberedToolsAndValidRegistryEntries() {
        val pcItems = DirectoryCatalog.pcSections.flatMap { it.items }
        assertEquals(9, pcItems.size)
        assertEquals((1..9).toList(), pcItems.map { it.number })
        assertEquals(
            listOf(
                "multiboot_usb",
                "usb_cloner",
                "fake_drive_checker",
                "partition_viewer",
                "pc_keyboard_mouse",
                "pc_monitor",
                "second_screen",
                "serial_terminal",
                "esp32_flasher"
            ),
            pcItems.map { it.toolId }
        )
        pcItems.forEach { item ->
            assertNotNull("Missing ToolRegistry entry for ${item.toolId}", ToolRegistry.findById(item.toolId))
        }
        assertNotNull(ToolRegistry.findById("pc_link"))
    }

    @Test
    fun shizukuTools_containsExactFourNumberedToolsAndExtraTools() {
        val featured = DirectoryCatalog.shizukuFeaturedTools
        assertEquals(4, featured.size)
        assertEquals(listOf(1, 2, 3, 4), featured.map { it.number })
        assertEquals(
            listOf(
                "shizuku_debloater",
                "shizuku_firewall",
                "shizuku_advanced_installer",
                "shizuku_display_tweaks"
            ),
            featured.map { it.toolId }
        )
        featured.forEach { spec ->
            assertNotNull("Missing Shizuku entry for ${spec.toolId}", ToolRegistry.findById(spec.toolId))
        }
        DirectoryCatalog.shizukuMoreToolIds.forEach { id ->
            assertNotNull("Missing extra Shizuku entry for $id", ToolRegistry.findById(id))
        }
    }

    @Test
    fun allRegisteredTools_areReachableInAtLeastOneHubGroupAndHaveUniqueIds() {
        val allIds = ToolRegistry.allTools.map { it.id }
        assertEquals(allIds.size, allIds.toSet().size)
        assertEquals(135, ToolRegistry.allTools.size)
        assertNotNull(ToolRegistry.findById("vpn"))

        val coveredIds = DirectoryCatalog.hubGroups
            .flatMap { DirectoryCatalog.toolsForGroup(it.id) }
            .map { it.id }
            .toSet()

        val uncovered = allIds.filterNot { it in coveredIds }
        assertTrue("Uncovered tools in DirectoryCatalog: $uncovered", uncovered.isEmpty())
    }

    @Test
    fun homeDefaultUsefulTools_areValidRegistryOrBuiltInRoutes() {
        val builtIn = setOf("transfer", "apps")
        UserSettings.DEFAULT_QUICK_ACCESS_IDS.forEach { id ->
            assertTrue(
                "Home default tool $id must resolve cleanly",
                id in builtIn || ToolRegistry.findById(id) != null
            )
        }
    }

    @Test
    fun displayTweaksCommands_clampDpiAndParseOutputs() {
        assertEquals(DisplayTweaksCommands.MIN_SAFE_DPI, DisplayTweaksCommands.clampDpi(80))
        assertEquals(DisplayTweaksCommands.MAX_SAFE_DPI, DisplayTweaksCommands.clampDpi(1200))
        assertEquals("wm density 440", DisplayTweaksCommands.buildDensityCommand(440))
        assertEquals("wm density reset", DisplayTweaksCommands.buildResetDensityCommand())
        assertTrue(DisplayTweaksCommands.buildRefreshRateCommand(120).contains("120.0"))
        assertTrue(DisplayTweaksCommands.buildRefreshRateCommand(0).contains("delete system min_refresh_rate"))

        val (pDpi, oDpi) = DisplayTweaksCommands.parseWmDensityOutput(
            "Physical density: 440\nOverride density: 400"
        )
        assertEquals(440, pDpi)
        assertEquals(400, oDpi)

        val (pSize, oSize) = DisplayTweaksCommands.parseWmSizeOutput(
            "Physical size: 1080x2400"
        )
        assertEquals("1080x2400", pSize)
        assertEquals(null, oSize)
    }
}
