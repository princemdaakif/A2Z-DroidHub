package com.example

import com.example.feature.tools.screentranslate.OcrSourceScript
import com.example.feature.tools.screentranslate.ScreenTranslateEngine
import com.example.feature.tools.screentranslate.ScreenTranslateOcrManager
import com.example.feature.tools.screentranslate.ScreenTranslateSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTranslateOcrTest {

    @Test
    fun normalizeLoadedSettings_preventsEnglishToEnglishAndClampsOpaqueOverlay() {
        val sameLangAndEnglishScript = ScreenTranslateSettings(
            sourceLang = "en",
            targetLang = "en",
            ocrSourceScript = OcrSourceScript.ENGLISH,
            overlayOpacity = 0.65f
        )
        val normalized = ScreenTranslateEngine.normalizeLoadedSettings(sameLangAndEnglishScript)
        assertEquals("auto", normalized.sourceLang)
        assertEquals(OcrSourceScript.AUTO, normalized.ocrSourceScript)
        assertEquals(0.92f, normalized.overlayOpacity, 0.0001f)
        assertEquals("Auto", OcrSourceScript.AUTO.pillLabel)

        val validHindiTarget = ScreenTranslateSettings(
            sourceLang = "en",
            targetLang = "hi",
            ocrSourceScript = OcrSourceScript.ENGLISH,
            overlayOpacity = 0.98f
        )
        val kept = ScreenTranslateEngine.normalizeLoadedSettings(validHindiTarget)
        assertEquals("en", kept.sourceLang)
        assertEquals(OcrSourceScript.ENGLISH, kept.ocrSourceScript)
        assertEquals(0.98f, kept.overlayOpacity, 0.0001f)
    }

    @Test
    fun detectScriptHintFromPageTexts_identifiesNonLatinScriptsAcrossSocialCaptions() {
        val tamilHint = ScreenTranslateOcrManager.detectScriptHintFromPageTexts(
            texts = listOf("@sunnews", "சென்னை: மெட்ரோ ரயில் சேவை விரிவாக்கம்"),
            targetLang = "en"
        )
        assertEquals(OcrSourceScript.TAMIL, tamilHint)

        val hindiHint = ScreenTranslateOcrManager.detectScriptHintFromPageTexts(
            texts = listOf("आज की बड़ी खबर और मौसम अपडेट"),
            targetLang = "en"
        )
        assertEquals(OcrSourceScript.HINDI, hindiHint)

        val urduArabicHint = ScreenTranslateOcrManager.detectScriptHintFromPageTexts(
            texts = listOf("لاہور میں بارش کا نیا سلسلہ شروع"),
            targetLang = "en"
        )
        assertEquals(OcrSourceScript.ARABIC_URDU, urduArabicHint)

        val teluguHint = ScreenTranslateOcrManager.detectScriptHintFromPageTexts(
            texts = listOf("హైదరాబాద్ వాతావరణ సమాచారం"),
            targetLang = "en"
        )
        assertEquals(OcrSourceScript.TELUGU, teluguHint)

        // When page caption is already in the target language, pick a secondary script or null
        val onlyTargetTamil = ScreenTranslateOcrManager.detectScriptHintFromPageTexts(
            texts = listOf("தமிழ் செய்திகள்"),
            targetLang = "ta"
        )
        assertEquals(OcrSourceScript.TAMIL, onlyTargetTamil)

        val englishOnly = ScreenTranslateOcrManager.detectScriptHintFromPageTexts(
            texts = listOf("Breaking news update LIVE"),
            targetLang = "en"
        )
        assertNull(englishOnly)
    }

    @Test
    fun tesseractLangSpecBuilders_handleInstalledAndMissingEngGracefully() {
        assertEquals(
            "tam+eng",
            ScreenTranslateOcrManager.buildTessInitLangSpec(
                primaryCodes = listOf("tam"),
                installedTess = setOf("tam", "eng")
            )
        )
        assertEquals(
            "tam",
            ScreenTranslateOcrManager.buildTessInitLangSpec(
                primaryCodes = listOf("tam"),
                installedTess = setOf("tam")
            )
        )
        assertEquals(
            "urd+ara+eng",
            ScreenTranslateOcrManager.buildTessInitLangSpec(
                primaryCodes = listOf("urd", "ara"),
                installedTess = setOf("urd", "ara", "eng")
            )
        )
        assertNull(
            ScreenTranslateOcrManager.buildTessInitLangSpec(
                primaryCodes = listOf("tam"),
                installedTess = setOf("eng")
            )
        )

        val autoSpecs = ScreenTranslateOcrManager.buildAutoTessLangSpecs(
            installedTess = setOf("tam", "hin", "urd", "eng")
        )
        assertEquals(listOf("urd+eng", "tam+eng", "hin+eng"), autoSpecs)
    }

    @Test
    fun ocrNoiseAndUiFilters_stripGarbageWhilePreservingTamilHindiUrduText() {
        assertTrue(ScreenTranslateOcrManager.isSymbolOrGarbageNoise("||| ___ ---"))
        assertTrue(ScreenTranslateOcrManager.isSymbolOrGarbageNoise("@@ // !! .."))
        assertTrue(ScreenTranslateOcrManager.isSymbolOrGarbageNoise("a"))

        assertFalse(ScreenTranslateOcrManager.isSymbolOrGarbageNoise("தமிழ் செய்தி"))
        assertFalse(ScreenTranslateOcrManager.isSymbolOrGarbageNoise("आज का समाचार"))
        assertFalse(ScreenTranslateOcrManager.isSymbolOrGarbageNoise("اہم خبر"))
        assertFalse(ScreenTranslateOcrManager.isSymbolOrGarbageNoise("Metro expansion announced"))

        assertTrue(ScreenTranslateOcrManager.hasMeaningfulLetters("சென்னை"))
        assertTrue(ScreenTranslateOcrManager.hasMeaningfulLetters("Breaking News"))
        assertFalse(ScreenTranslateOcrManager.hasMeaningfulLetters("12:45 PM"))
        assertTrue(ScreenTranslateOcrManager.isTimestampOrUiCounterOnly("Yesterday 09:42 PM"))
    }

    @Test
    fun defaultTriggerMode_defaultsToSelectAreaAndFocusedCropUpscales2xSafely() {
        val defaults = ScreenTranslateSettings()
        assertEquals(
            com.example.feature.tools.screentranslate.ScreenTranslateTriggerMode.SELECT_AREA,
            defaults.defaultTriggerMode
        )
        assertEquals(
            com.example.feature.tools.screentranslate.ScreenTranslateTriggerMode.SELECT_AREA,
            com.example.feature.tools.screentranslate.ScreenTranslateTriggerMode.fromId(null)
        )
        assertEquals(
            com.example.feature.tools.screentranslate.ScreenTranslateTriggerMode.FULL_SCREEN,
            com.example.feature.tools.screentranslate.ScreenTranslateTriggerMode.fromId("full_screen")
        )

        // Cropped region under 1200px wide upscales 2.0x for high small-font OCR legibility
        assertEquals(
            2.0f,
            ScreenTranslateOcrManager.computeSafeUpscaleFactor(width = 900, height = 500, isFocusedCrop = true),
            0.001f
        )
        assertEquals(
            2.0f,
            ScreenTranslateOcrManager.computeSafeUpscaleFactor(width = 1150, height = 400, isFocusedCrop = true),
            0.001f
        )
        // Very large crop still stays capped cleanly so total pixels <= 8M (no OOM)
        val capped = ScreenTranslateOcrManager.computeSafeUpscaleFactor(width = 1190, height = 2200, isFocusedCrop = true)
        assertTrue(capped < 2.0f && capped >= 1.0f)
    }
}
