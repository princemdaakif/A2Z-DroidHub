package com.example.feature.dashboard

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeQuickToolsCatalogTest {

    @Test
    fun defaultTop9_containsExactlyNineFlagshipToolsAndNoBasicTools() {
        val defaults = HomeQuickToolsCatalog.DEFAULT_TOP_9_IDS
        assertEquals(9, defaults.size)
        assertEquals(9, defaults.toSet().size)

        // Requested core flagship tools must be present
        assertTrue(defaults.contains("price_tracker"))
        assertTrue(defaults.contains("tv_remote"))
        assertTrue(defaults.contains("video_downloader"))
        assertTrue(defaults.contains("wallpapers_hub"))

        // Basic tools must never appear in defaults
        defaults.forEach { id ->
            assertTrue(
                "Default Useful Tool $id should not be classified as a basic tool",
                HomeQuickToolsCatalog.isAllowedInUsefulTools(id)
            )
            assertTrue(
                "Default Useful Tool $id must exist in ToolRegistry",
                ToolRegistry.findById(id) != null
            )
        }
    }

    @Test
    fun buildCandidates_excludesBasicTools() {
        val candidates = HomeQuickToolsCatalog.buildCandidates(ToolRegistry.allTools) { Color(0xFF38BDF8) }
        val ids = candidates.map { it.id }.toSet()

        assertFalse(ids.contains("flashlight"))
        assertFalse(ids.contains("unit_converter"))
        assertFalse(ids.contains("clock_tools"))
        assertFalse(ids.contains("quick_notes"))
        assertFalse(ids.contains("clipboard"))
        assertFalse(ids.contains("password_tools"))
        assertFalse(ids.contains("qr_scanner"))

        assertTrue(ids.contains("price_tracker"))
        assertTrue(ids.contains("tv_remote"))
        assertTrue(ids.contains("video_downloader"))
        assertTrue(ids.contains("wallpapers_hub"))
        assertTrue(ids.contains("vpn"))
    }

    @Test
    fun resolveActiveUsefulTools_filtersBasicIdsAndCapsAtNine() {
        val candidates = HomeQuickToolsCatalog.buildCandidates(ToolRegistry.allTools) { Color(0xFF10B981) }
        val mixedWithBasic = listOf(
            "flashlight", "quick_notes", "price_tracker", "tv_remote",
            "video_downloader", "wallpapers_hub", "vpn", "screen_translate",
            "document_scanner", "junk_cleaner", "audio_toolbox", "edge_panel"
        )
        val resolved = HomeQuickToolsCatalog.resolveActiveUsefulTools(mixedWithBasic, candidates)
        assertEquals(9, resolved.size)
        assertFalse(resolved.any { it.id == "flashlight" })
        assertFalse(resolved.any { it.id == "quick_notes" })
        assertEquals("price_tracker", resolved.first().id)

        // When saved list is empty or only has excluded basic tools, stay empty (no un-added defaults)
        val emptyResolved = HomeQuickToolsCatalog.resolveActiveUsefulTools(emptyList(), candidates)
        assertTrue(emptyResolved.isEmpty())

        val onlyBasicResolved = HomeQuickToolsCatalog.resolveActiveUsefulTools(
            listOf("flashlight", "clock_tools", "unit_converter"),
            candidates
        )
        assertTrue(onlyBasicResolved.isEmpty())
    }
}
