package com.example

import com.example.feature.tools.drivechecker.CheckMode
import com.example.feature.tools.drivechecker.DriveCheckOutcome
import com.example.feature.tools.drivechecker.DriveCheckReport
import com.example.feature.tools.drivechecker.DriveFormatters
import com.example.feature.tools.drivechecker.DrivePatternCodec
import com.example.feature.tools.pchid.FavoriteApp
import com.example.feature.tools.pchid.HidReportDescriptor
import com.example.feature.tools.pchid.HidSupportStatus
import com.example.feature.tools.pchid.PairedPcInfo
import com.example.feature.tools.pchid.PcHidUiState
import com.example.feature.tools.pchid.PcQuickLaunchHelper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveCheckerAndPcHidTest {

    // =========================================================================
    // Tool 1: Fake Drive Checker tests
    // =========================================================================

    @Test
    fun patternCodec_roundTripAndCorruptionDetection() {
        val buf = ByteArray(4096)
        val seed = 0x5A17_BEEF_1234_9876L
        DrivePatternCodec.fillBlock(buf, buf.size, seed, chunkIndex = 0, blockOffsetBytes = 0L)

        // Exact match passes
        assertEquals(-1, DrivePatternCodec.verifyBlock(buf, buf.size, seed, chunkIndex = 0, blockOffsetBytes = 0L))

        // Different chunkIndex produces different data (catches wrap-around / mirroring)
        assertNotEquals(-1, DrivePatternCodec.verifyBlock(buf, buf.size, seed, chunkIndex = 1, blockOffsetBytes = 0L))

        // Single flipped bit is caught at the exact byte offset
        buf[1234] = (buf[1234].toInt() xor 0x01).toByte()
        assertEquals(1234, DrivePatternCodec.verifyBlock(buf, buf.size, seed, chunkIndex = 0, blockOffsetBytes = 0L))
    }

    @Test
    fun planChunks_respectsFat32LimitForLargeDrives() {
        val oneTwentyEightGb = 128L * 1024L * 1024L * 1024L
        val fullPlans = DrivePatternCodec.planChunks(oneTwentyEightGb, CheckMode.FULL)
        assertTrue(fullPlans.isNotEmpty())
        assertTrue(fullPlans.all { it.sizeBytes <= DrivePatternCodec.MAX_CHUNK_BYTES })
        assertTrue(fullPlans.all { it.sizeBytes < DrivePatternCodec.FAT32_MAX_FILE_BYTES })
        val expectedUsable = oneTwentyEightGb - DrivePatternCodec.DEFAULT_SAFETY_RESERVE_BYTES
        assertEquals(expectedUsable, fullPlans.sumOf { it.sizeBytes })

        val quickPlans = DrivePatternCodec.planChunks(oneTwentyEightGb, CheckMode.QUICK)
        assertEquals(DrivePatternCodec.QUICK_CHECK_TARGET_BYTES, quickPlans.sumOf { it.sizeBytes })
        assertTrue(quickPlans.all { it.sizeBytes <= DrivePatternCodec.QUICK_CHUNK_BYTES })
    }

    @Test
    fun resolveOutcome_quickCheckNeverClaimsDefinitelyGenuine() {
        val quickClean = DrivePatternCodec.resolveOutcome(
            mode = CheckMode.QUICK,
            mismatchFound = false,
            completedAllChunks = true,
            cancelled = false,
            hadError = false
        )
        assertEquals(DriveCheckOutcome.QUICK_NO_ISSUE, quickClean)
        assertNotEquals(DriveCheckOutcome.PASSED, quickClean)

        val fullClean = DrivePatternCodec.resolveOutcome(
            mode = CheckMode.FULL,
            mismatchFound = false,
            completedAllChunks = true,
            cancelled = false,
            hadError = false
        )
        assertEquals(DriveCheckOutcome.PASSED, fullClean)

        val fake = DrivePatternCodec.resolveOutcome(
            mode = CheckMode.QUICK,
            mismatchFound = true,
            completedAllChunks = false,
            cancelled = false,
            hadError = false
        )
        assertEquals(DriveCheckOutcome.FAKE_OR_FAULTY, fake)

        val cancelled = DrivePatternCodec.resolveOutcome(
            mode = CheckMode.FULL,
            mismatchFound = false,
            completedAllChunks = false,
            cancelled = true,
            hadError = false
        )
        assertEquals(DriveCheckOutcome.INCOMPLETE, cancelled)
    }

    @Test
    fun cacheCertainty_flagsUncertainWhenQuickOrSmallerThanRamOrNoFadvise() {
        val quick = DrivePatternCodec.isReadCacheUncertain(
            mode = CheckMode.QUICK,
            testedBytes = 256L * 1024L * 1024L,
            deviceRamBytes = 8L * 1024L * 1024L * 1024L,
            fadviseSucceeded = true
        )
        assertTrue(quick.first)

        val noFadvise = DrivePatternCodec.isReadCacheUncertain(
            mode = CheckMode.FULL,
            testedBytes = 32L * 1024L * 1024L * 1024L,
            deviceRamBytes = 8L * 1024L * 1024L * 1024L,
            fadviseSucceeded = false
        )
        assertTrue(noFadvise.first)

        val smallDrive = DrivePatternCodec.isReadCacheUncertain(
            mode = CheckMode.FULL,
            testedBytes = 2L * 1024L * 1024L * 1024L,
            deviceRamBytes = 8L * 1024L * 1024L * 1024L,
            fadviseSucceeded = true
        )
        assertTrue(smallDrive.first)

        val bigDriveConfirmed = DrivePatternCodec.isReadCacheUncertain(
            mode = CheckMode.FULL,
            testedBytes = 32L * 1024L * 1024L * 1024L,
            deviceRamBytes = 8L * 1024L * 1024L * 1024L,
            fadviseSucceeded = true
        )
        assertFalse(bigDriveConfirmed.first)
    }

    @Test
    fun shareReport_containsKeyFactsAndFormattersWork() {
        val report = DriveCheckReport(
            mode = CheckMode.FULL,
            outcome = DriveCheckOutcome.FAKE_OR_FAULTY,
            driveName = "USB Drive",
            claimedBytes = 128L * 1024L * 1024L * 1024L,
            testedBytes = 8L * 1024L * 1024L * 1024L,
            verifiedBytes = 7_900L * 1024L * 1024L,
            estimatedRealBytes = 8L * 1024L * 1024L * 1024L,
            writeSpeedMBps = 6.2,
            readSpeedMBps = 18.4,
            elapsedMillis = 95_000L,
            isCacheUncertain = false,
            cacheNote = null,
            detailMessage = "Data changed after writing.",
            cleanupComplete = true,
            chunkCount = 64,
            maxChunkBytes = DrivePatternCodec.MAX_CHUNK_BYTES
        )
        val text = report.toShareText()
        assertTrue(text.contains("Fake capacity"))
        assertTrue(text.contains("Claims 128 GB. Real space about 8.0 GB."))
        assertTrue(text.contains("FAT32 safe"))
        assertEquals("1m 35s left", DriveFormatters.formatEta(95_000L))
    }

    // =========================================================================
    // Tool 2: PC Keyboard and Mouse (Bluetooth HID) tests
    // =========================================================================

    @Test
    fun hidDescriptor_containsAllThreeReportIds() {
        val desc = HidReportDescriptor.DESCRIPTOR
        assertTrue(desc.size > 60)
        // Verify Report ID markers 0x85 0x01, 0x85 0x02, 0x85 0x03 exist
        fun containsPair(a: Int, b: Int): Boolean {
            for (i in 0 until desc.size - 1) {
                if ((desc[i].toInt() and 0xFF) == a && (desc[i + 1].toInt() and 0xFF) == b) return true
            }
            return false
        }
        assertTrue(containsPair(0x85, HidReportDescriptor.REPORT_ID_KEYBOARD))
        assertTrue(containsPair(0x85, HidReportDescriptor.REPORT_ID_MOUSE))
        assertTrue(containsPair(0x85, HidReportDescriptor.REPORT_ID_CONSUMER))
    }

    @Test
    fun keyboardReport_encodesModifiersAndUpToSixKeys() {
        val mods = HidReportDescriptor.MOD_LEFT_CTRL or HidReportDescriptor.MOD_LEFT_GUI
        val report = HidReportDescriptor.buildKeyboardReport(
            modifiers = mods,
            keyUsages = listOf(
                HidReportDescriptor.usageForLetter('A'),
                HidReportDescriptor.KEY_F5,
                HidReportDescriptor.KEY_ENTER,
                HidReportDescriptor.KEY_ESCAPE,
                HidReportDescriptor.usageForDigit('1'),
                HidReportDescriptor.KEY_SPACE,
                HidReportDescriptor.usageForLetter('Z') // 7th key truncated cleanly
            )
        )
        assertEquals(8, report.size)
        assertEquals(mods.toByte(), report[0])
        assertEquals(0.toByte(), report[1])
        assertEquals(0x04.toByte(), report[2]) // 'A'
        assertEquals(HidReportDescriptor.KEY_F5.toByte(), report[3])
        assertEquals(HidReportDescriptor.KEY_ENTER.toByte(), report[4])
        assertEquals(HidReportDescriptor.KEY_ESCAPE.toByte(), report[5])
        assertEquals(0x1E.toByte(), report[6]) // '1'
        assertEquals(HidReportDescriptor.KEY_SPACE.toByte(), report[7])
    }

    @Test
    fun mouseAndMediaReports_clampDeltasAndClearOnRelease() {
        val mouse = HidReportDescriptor.buildMouseReport(
            buttons = HidReportDescriptor.MOUSE_LEFT or HidReportDescriptor.MOUSE_RIGHT,
            dx = 500,
            dy = -300,
            wheel = -200
        )
        assertArrayEquals(byteArrayOf(0x03, 127, -127, -127), mouse)

        val playPause = HidReportDescriptor.buildConsumerReport(HidReportDescriptor.MEDIA_PLAY_PAUSE)
        assertArrayEquals(byteArrayOf(0xCD.toByte(), 0x00), playPause)

        val volUp = HidReportDescriptor.buildConsumerReport(HidReportDescriptor.MEDIA_VOLUME_UP)
        assertArrayEquals(byteArrayOf(0xE9.toByte(), 0x00), volUp)

        assertArrayEquals(ByteArray(8), HidReportDescriptor.emptyKeyboardReport())
        assertArrayEquals(ByteArray(4), HidReportDescriptor.emptyMouseReport())
        assertArrayEquals(ByteArray(2), HidReportDescriptor.emptyConsumerReport())
    }

    @Test
    fun uiState_separatesComputersAndTracksModifiers() {
        val pc = PairedPcInfo(name = "DESKTOP-3C270IA", address = "00:11:22:33:44:55", isComputerClass = true)
        val buds = PairedPcInfo(name = "AirPods Pro", address = "AA:BB:CC:DD:EE:FF", isComputerClass = false)
        val state = PcHidUiState(
            supportStatus = HidSupportStatus.SUPPORTED,
            pairedComputers = listOf(pc),
            otherPairedDevices = listOf(buds),
            showRepairHelp = true,
            activeModifiers = HidReportDescriptor.MOD_LEFT_CTRL or HidReportDescriptor.MOD_LEFT_ALT
        )
        assertTrue(state.isHidReady)
        assertFalse(state.isConnected)
        assertTrue(state.hasModifier(HidReportDescriptor.MOD_LEFT_CTRL))
        assertTrue(state.hasModifier(HidReportDescriptor.MOD_LEFT_ALT))
        assertFalse(state.hasModifier(HidReportDescriptor.MOD_LEFT_SHIFT))
        assertEquals(1, state.pairedComputers.size)
        assertEquals(1, state.otherPairedDevices.size)
        assertTrue(state.pairedComputers.first().isComputerClass)
        assertFalse(state.otherPairedDevices.first().isComputerClass)
    }

    @Test
    fun quickLaunch_resolvesYouTubeAndWhatsAppWithNativeOrChromeFallback() {
        val yt = FavoriteApp(id = "1", name = "Youtube", command = "youtube", iconKey = "app")
        val ytPlan = PcQuickLaunchHelper.resolveLaunchPlan(yt)
        assertTrue(ytPlan.usesNativeFallback)
        assertEquals("youtube", ytPlan.resolvedIconKey)
        assertTrue(ytPlan.command.contains("Get-StartApps"))
        assertTrue(ytPlan.command.contains("YouTube*"))
        assertTrue(ytPlan.command.contains("Music"))
        assertTrue(ytPlan.command.contains("saps chrome 'https://www.youtube.com'"))
        assertTrue(ytPlan.command.contains("catch{saps 'https://www.youtube.com'}"))
        assertTrue(ytPlan.command.length <= PcQuickLaunchHelper.MAX_WIN_R_COMMAND_LENGTH)
        assertTrue(HidReportDescriptor.findUnsupportedUsChars(ytPlan.command).isEmpty())

        val wa = FavoriteApp(id = "2", name = "WhatsApp", command = "whatsapp", iconKey = "app")
        val waPlan = PcQuickLaunchHelper.resolveLaunchPlan(wa)
        assertTrue(waPlan.usesNativeFallback)
        assertEquals("whatsapp", waPlan.resolvedIconKey)
        assertTrue(waPlan.command.contains("*WhatsApp*"))
        assertTrue(waPlan.command.contains("saps chrome 'https://web.whatsapp.com'"))
        assertTrue(waPlan.command.length <= PcQuickLaunchHelper.MAX_WIN_R_COMMAND_LENGTH)
        assertTrue(HidReportDescriptor.findUnsupportedUsChars(waPlan.command).isEmpty())
    }

    @Test
    fun quickLaunch_handlesDesktopAppsCustomUrlsAndSanitization() {
        val chrome = FavoriteApp(id = "3", name = "Chrome", command = "chrome", iconKey = "chrome")
        val chromePlan = PcQuickLaunchHelper.resolveLaunchPlan(chrome)
        assertFalse(chromePlan.usesNativeFallback)
        assertEquals("chrome", chromePlan.command)

        val url = FavoriteApp(id = "4", name = "Docs", command = "www.example.com/guide", iconKey = "app")
        val urlPlan = PcQuickLaunchHelper.resolveLaunchPlan(url)
        assertTrue(urlPlan.usesNativeFallback)
        assertTrue(urlPlan.command.contains("saps chrome 'https://www.example.com/guide'"))
        assertTrue(HidReportDescriptor.findUnsupportedUsChars(urlPlan.command).isEmpty())

        val injected = PcQuickLaunchHelper.buildNativeOrChromeCommand(
            startAppPattern = "*App'`;whoami*",
            webUrl = "https://example.com/';calc"
        )
        assertFalse(injected.contains("`"))
        assertFalse(injected.contains("';"))
        assertTrue(injected.contains("Get-StartApps '*Appwhoami*'"))
        assertTrue(injected.contains("saps chrome 'https://example.com/calc'"))
    }

    @Test
    fun quickLaunch_infersMissingIconKeys() {
        assertEquals("youtube", PcQuickLaunchHelper.inferIconKey("Youtube", "https://youtube.com", "app"))
        assertEquals("whatsapp", PcQuickLaunchHelper.inferIconKey("WA", "whatsapp:", "app"))
        assertEquals("instagram", PcQuickLaunchHelper.inferIconKey("Instagram", "ig", "app"))
        assertEquals("telegram", PcQuickLaunchHelper.inferIconKey("Telegram", "tg", "app"))
        assertEquals("vscode", PcQuickLaunchHelper.inferIconKey("VS Code", "code", "app"))
        assertEquals("spotify", PcQuickLaunchHelper.inferIconKey("Music", "spotify", "spotify"))
    }
}
