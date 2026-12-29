package com.example.features.widgetstudio

import com.example.features.widgetstudio.data.WidgetDataCollector
import com.example.features.widgetstudio.data.WidgetStudioStore
import com.example.features.widgetstudio.model.WsDesignStyle
import com.example.features.widgetstudio.model.WsField
import com.example.features.widgetstudio.model.WsFontChoice
import com.example.features.widgetstudio.model.WsLiveSnapshot
import com.example.features.widgetstudio.model.WsThemeMode
import com.example.features.widgetstudio.model.WsWidgetConfig
import com.example.features.widgetstudio.model.WsWidgetKind
import com.example.features.widgetstudio.model.WsWidgetSize
import com.example.features.widgetstudio.provider.WsWidgetUpdater
import com.example.features.widgetstudio.render.WidgetCanvasRenderer
import kotlinx.coroutines.flow.firstOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WidgetStudioTest {

    @Test
    fun allTwelveDesignStylesAndSixSizesExist() {
        assertEquals(12, WsDesignStyle.entries.size)
        assertEquals(6, WsWidgetSize.entries.size)
        assertEquals(8, WsWidgetKind.entries.size)
    }

    @Test
    fun configSerializationRoundTripsAllFields() {
        val original = WsWidgetConfig(
            id = "test_cfg_1",
            title = "My Cyber Clock",
            kind = WsWidgetKind.CLOCK,
            style = WsDesignStyle.CYBERPUNK,
            size = WsWidgetSize.S_4X2,
            themeMode = WsThemeMode.AMOLED,
            font = WsFontChoice.MONOSPACE,
            fontSizeScale = 1.15f,
            alphaPercent = 84,
            cornerRadiusDp = 18,
            spacingDp = 14,
            useCustomColors = true,
            customAccentHex = 0xFF00F0FFL,
            refreshMinutes = 15,
            enabledFields = setOf(WsField.DIGITAL_CLOCK, WsField.DATE, WsField.BATTERY_TEMP),
            useAnalogClock = true,
            isFavorite = true
        )
        val json = WidgetStudioStore.encodeConfig(original)
        val decoded = WidgetStudioStore.decodeConfig(json)
        assertEquals(original.id, decoded.id)
        assertEquals(original.title, decoded.title)
        assertEquals(original.kind, decoded.kind)
        assertEquals(original.style, decoded.style)
        assertEquals(original.size, decoded.size)
        assertEquals(original.themeMode, decoded.themeMode)
        assertEquals(original.font, decoded.font)
        assertEquals(original.alphaPercent, decoded.alphaPercent)
        assertEquals(original.cornerRadiusDp, decoded.cornerRadiusDp)
        assertEquals(original.enabledFields, decoded.enabledFields)
        assertEquals(original.useAnalogClock, decoded.useAnalogClock)
        assertEquals(original.isFavorite, decoded.isFavorite)
    }

    @Test
    fun rendererBuildsBitmapsForAllEightKindsAndStyles() {
        val ctx = RuntimeEnvironment.getApplication()
        val sample = WsLiveSnapshot(
            timeText = "10:45",
            dateText = "Mon, Dec 28",
            hour = 10,
            minute = 45,
            batteryPercent = 78,
            isCharging = true,
            chargingSource = "Fast / AC Charging",
            batteryTempC = 32.5f,
            ramUsedBytes = 4L * 1024 * 1024 * 1024,
            ramTotalBytes = 8L * 1024 * 1024 * 1024,
            storageUsedBytes = 64L * 1024 * 1024 * 1024,
            storageTotalBytes = 128L * 1024 * 1024 * 1024,
            deviceModel = "Test Phone",
            manufacturer = "Acme",
            androidVersion = "16",
            sdkInt = 36,
            networkType = "Wi-Fi",
            wifiSignalDbm = -55,
            wifiSignalLevel = 4,
            internetConnected = true
        )
        WsWidgetKind.entries.forEachIndexed { idx, kind ->
            val style = WsDesignStyle.entries[idx % WsDesignStyle.entries.size]
            val cfg = WsWidgetConfig(id = "r_${kind.name}", title = kind.title, kind = kind, style = style)
            val bmp = WidgetCanvasRenderer.render(ctx, cfg, sample, 480, 260)
            assertNotNull(bmp)
            assertTrue(bmp.width == 480)
            assertTrue(bmp.height == 260)
        }
    }

    @Test
    fun providerMappingRoundTripsEveryWidgetKind() {
        WsWidgetKind.entries.forEach { kind ->
            val cls = WsWidgetUpdater.providerClassFor(kind)
            assertEquals(kind, WsWidgetUpdater.kindForProvider(cls))
        }
        assertEquals(8, WsWidgetUpdater.allProviderClasses().size)
    }

    @Test
    fun formattingHelpersProduceReadableOutputs() {
        assertEquals("2.0 GB", WidgetDataCollector.formatBytesCompact(2L * 1024 * 1024 * 1024))
        assertEquals("512 MB", WidgetDataCollector.formatBytesCompact(512L * 1024 * 1024))
        assertEquals("2h 15m", WidgetDataCollector.formatMinutes(135))
        assertEquals("Clear", WidgetDataCollector.wmoSummary(0))
    }

    @Test
    fun actionBarFieldsRoundTripAndLegacyJsonDefaultsGracefully() {
        val customActions = setOf(
            com.example.features.widgetstudio.model.WsWidgetAction.REFRESH,
            com.example.features.widgetstudio.model.WsWidgetAction.TORCH,
            com.example.features.widgetstudio.model.WsWidgetAction.WIFI
        )
        val cfg = WsWidgetConfig(
            id = "action_cfg_1",
            title = "Glass Quick Bar",
            kind = WsWidgetKind.DASHBOARD,
            style = WsDesignStyle.COLOR_OS,
            showActionBar = true,
            enabledActions = customActions
        )
        val json = WidgetStudioStore.encodeConfig(cfg)
        val decoded = WidgetStudioStore.decodeConfig(json)
        assertTrue(decoded.showActionBar)
        assertEquals(customActions, decoded.enabledActions)

        // Legacy v1 JSON without showActionBar / enabledActions
        val legacyJson = org.json.JSONObject().apply {
            put("id", "legacy_1")
            put("title", "Legacy Clock")
            put("kind", WsWidgetKind.CLOCK.name)
            put("style", WsDesignStyle.OXYGEN_OS.name)
        }
        val legacyDecoded = WidgetStudioStore.decodeConfig(legacyJson)
        assertTrue(legacyDecoded.showActionBar)
        assertEquals(com.example.features.widgetstudio.model.WsWidgetAction.ALL_DEFAULT, legacyDecoded.enabledActions)
    }

    @Test
    fun everyWidgetActionMapsToDistinctReceiverIntentAction() {
        val actions = com.example.features.widgetstudio.model.WsWidgetAction.entries
        assertEquals(6, actions.size)
        val mapped = actions.map { com.example.features.widgetstudio.provider.WsWidgetActionReceiver.intentActionFor(it) }
        assertEquals(actions.size, mapped.toSet().size)
    }

    @Test
    fun unlimitedLocalPresetsPersistRenameAndDuplicate() = kotlinx.coroutines.runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val store = WidgetStudioStore(ctx)
        val before = store.savedTemplatesFlow
        // Insert 50 distinct presets to verify the old 40-slot cap is removed
        val ids = (1..50).map { "unlimited_slot_$it" }
        ids.forEach { id ->
            store.upsertTemplate(
                WsWidgetConfig(
                    id = id,
                    title = "Preset $id",
                    kind = WsWidgetKind.DASHBOARD,
                    style = if (id.endsWith("2")) WsDesignStyle.OXYGEN_OS else WsDesignStyle.COLOR_OS
                )
            )
        }
        var current = before.firstOrNull().orEmpty()
        assertTrue("Expected at least 50 saved presets, got ${current.size}", current.size >= 50)

        store.renameTemplate("unlimited_slot_1", "My Aurora Deck")
        current = before.firstOrNull().orEmpty()
        val renamed = current.first { it.id == "unlimited_slot_1" }
        assertEquals("My Aurora Deck", renamed.title)

        val copy = store.duplicateTemplate(renamed)
        current = before.firstOrNull().orEmpty()
        assertTrue(current.any { it.id == copy.id && it.title.contains("Copy") })

        // Clean up test entries
        (ids + copy.id).forEach { store.deleteTemplate(it) }
    }

    @Test
    fun colorOsAndOxygenOsGlassStylesRenderValidBitmaps() {
        val ctx = RuntimeEnvironment.getApplication()
        val snap = WsLiveSnapshot(
            timeText = "09:30",
            dateText = "Mon, Dec 28",
            batteryPercent = 88,
            isCharging = false,
            batteryTempC = 31.2f,
            ramUsedBytes = 3L * 1024 * 1024 * 1024,
            ramTotalBytes = 8L * 1024 * 1024 * 1024,
            internetConnected = true,
            networkType = "Wi-Fi"
        )
        listOf(WsDesignStyle.COLOR_OS, WsDesignStyle.OXYGEN_OS, WsDesignStyle.GLASSMORPHISM).forEach { style ->
            val cfg = WsWidgetConfig(id = "glass_${style.name}", title = style.displayName, kind = WsWidgetKind.DASHBOARD, style = style)
            val bmp = WidgetCanvasRenderer.render(ctx, cfg, snap, 640, 480)
            assertEquals(640, bmp.width)
            assertEquals(480, bmp.height)
            assertTrue(!bmp.isRecycled)
            val pal = WidgetCanvasRenderer.resolvePalette(ctx, cfg)
            assertTrue(pal.bgTop != 0 && pal.bgBottom != 0 && pal.accent != 0)
        }
    }
}
