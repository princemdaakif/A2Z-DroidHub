package com.example.feature.tools.battery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargingTelemetryFormatterTest {

    @Test
    fun chargingSpeedLabels_matchWattageTiers() {
        assertEquals("Hyper Fast", ChargingTelemetryFormatter.computeChargingSpeedLabel(65f, 6500, "AC Fast"))
        assertEquals("Super Fast", ChargingTelemetryFormatter.computeChargingSpeedLabel(33f, 3600, "AC Fast"))
        assertEquals("Fast Charge", ChargingTelemetryFormatter.computeChargingSpeedLabel(18f, 2000, "AC Fast"))
        assertEquals("Normal Charge", ChargingTelemetryFormatter.computeChargingSpeedLabel(10f, 1100, "AC Fast"))
        assertEquals("Slow / Trickle", ChargingTelemetryFormatter.computeChargingSpeedLabel(4.5f, 500, "USB"))
        assertEquals("Fast Wireless", ChargingTelemetryFormatter.computeChargingSpeedLabel(15f, 1800, "Wireless"))
        assertEquals("Wireless", ChargingTelemetryFormatter.computeChargingSpeedLabel(7.5f, 900, "Wireless"))
    }

    @Test
    fun thermalLabels_classifyTemperaturesProperly() {
        assertEquals("Cool" to false, ChargingTelemetryFormatter.computeThermalLabel(18f))
        assertEquals("Optimal" to false, ChargingTelemetryFormatter.computeThermalLabel(32.5f))
        assertEquals("Warm" to false, ChargingTelemetryFormatter.computeThermalLabel(37f))
        assertEquals("Hot" to true, ChargingTelemetryFormatter.computeThermalLabel(40f))
        assertEquals("Overheating" to true, ChargingTelemetryFormatter.computeThermalLabel(44f))
        assertEquals("N/A" to false, ChargingTelemetryFormatter.computeThermalLabel(0f))
    }

    @Test
    fun formatEtaMinutes_handlesMinutesAndHours() {
        assertEquals("Calculating…", ChargingTelemetryFormatter.formatEtaMinutes(null))
        assertEquals("Now", ChargingTelemetryFormatter.formatEtaMinutes(0L))
        assertEquals("45m", ChargingTelemetryFormatter.formatEtaMinutes(45L))
        assertEquals("1h", ChargingTelemetryFormatter.formatEtaMinutes(60L))
        assertEquals("1h 25m", ChargingTelemetryFormatter.formatEtaMinutes(85L))
    }

    @Test
    fun estimateMinutesToLevel_returnsZeroWhenReached_andAppliesTaperAbove80() {
        assertEquals(0L, ChargingTelemetryFormatter.estimateMinutesToLevel(
            currentPct = 80,
            targetPct = 80,
            currentMa = 2000,
            designCapacityMah = 5000,
            systemEtaToFullMs = null
        ))

        val to80 = ChargingTelemetryFormatter.estimateMinutesToLevel(
            currentPct = 60,
            targetPct = 80,
            currentMa = 2000,
            designCapacityMah = 5000,
            systemEtaToFullMs = null
        )
        val to100 = ChargingTelemetryFormatter.estimateMinutesToLevel(
            currentPct = 80,
            targetPct = 100,
            currentMa = 2000,
            designCapacityMah = 5000,
            systemEtaToFullMs = null
        )
        assertNotNull(to80)
        assertNotNull(to100)
        // Same 20% jump takes longer above 80% due to CV taper.
        assertTrue("Expected taper: to100=$to100 should exceed to80=$to80", to100!! > to80!!)

        val osScaled = ChargingTelemetryFormatter.estimateMinutesToLevel(
            currentPct = 60,
            targetPct = 80,
            currentMa = 0,
            designCapacityMah = 5000,
            systemEtaToFullMs = 40L * 60_000L
        )
        assertEquals(20L, osScaled)

        assertNull(ChargingTelemetryFormatter.estimateMinutesToLevel(
            currentPct = 50,
            targetPct = 80,
            currentMa = 0,
            designCapacityMah = 5000,
            systemEtaToFullMs = null
        ))
    }

    @Test
    fun buildNotificationCopy_formatsAlarmLiveAndRootHoldStates() {
        val snap = LiveChargingSnapshot(
            levelPct = 82,
            isCharging = true,
            isPlugged = true,
            plugTypeLabel = "AC Fast",
            temperatureC = 35.2f,
            voltageMv = 8800,
            currentMa = 3800,
            powerWatts = 33.4f,
            speedLabel = "Super Fast",
            thermalLabel = "Warm",
            isHot = false,
            etaToFullMinutes = 28L,
            etaToTargetMinutes = 0L
        )

        val liveCopy = ChargingTelemetryFormatter.buildNotificationCopy(
            snap = snap,
            targetPct = 80,
            alarmEnabled = true,
            alarmActive = false,
            rootHoldActive = false
        )
        assertTrue(liveCopy.title.contains("82%"))
        assertTrue(liveCopy.title.contains("33.4 W"))
        assertTrue(liveCopy.expandedText.contains("35.2°C"))
        assertTrue(liveCopy.expandedText.contains("Reached"))
        assertFalse(liveCopy.subText.isBlank())

        val alarmCopy = ChargingTelemetryFormatter.buildNotificationCopy(
            snap = snap,
            targetPct = 80,
            alarmEnabled = true,
            alarmActive = true,
            rootHoldActive = false
        )
        assertTrue(alarmCopy.title.contains("Unplug now"))
        assertEquals("Alarm", alarmCopy.subText)

        val rootCopy = ChargingTelemetryFormatter.buildNotificationCopy(
            snap = snap,
            targetPct = 80,
            alarmEnabled = true,
            alarmActive = false,
            rootHoldActive = true
        )
        assertTrue(rootCopy.title.contains("Holding at 80%"))
        assertTrue(rootCopy.expandedText.contains("hold", ignoreCase = true))
    }
}
