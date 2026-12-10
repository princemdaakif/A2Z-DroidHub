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
    fun defaultTriggerMode_defaultsToSelectAreaAndResizeBoundsKeepFast1000pxCap() {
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

        // Tiny crop (<450px wide) upscales cleanly to ~700px wide
        val tinySpec = ScreenTranslateOcrManager.computeFocusedCropResizeDimensions(width = 350, height = 140)
        assertEquals(700, tinySpec.targetWidth)
        assertEquals(280, tinySpec.targetHeight)
        assertEquals(2.0f, tinySpec.scaleFactor, 0.001f)

        // Medium crop (450..1000px) stays 1:1 without unnecessary upscaling
        val mediumSpec = ScreenTranslateOcrManager.computeFocusedCropResizeDimensions(width = 900, height = 500)
        assertEquals(900, mediumSpec.targetWidth)
        assertEquals(500, mediumSpec.targetHeight)
        assertEquals(1.0f, mediumSpec.scaleFactor, 0.001f)

        // Large poster crop (>1000px) downscales cleanly so max dimension <= 1000px (zero CPU hang)
        val largePosterSpec = ScreenTranslateOcrManager.computeFocusedCropResizeDimensions(width = 1600, height = 2000)
        assertEquals(800, largePosterSpec.targetWidth)
        assertEquals(1000, largePosterSpec.targetHeight)
        assertEquals(0.5f, largePosterSpec.scaleFactor, 0.001f)

        // Verify pack validation (>200 KB), confidence floor (25f), and core auto pack list
        assertEquals(200_000L, ScreenTranslateOcrManager.MIN_VALID_TRAINEDDATA_BYTES)
        assertEquals(25f, ScreenTranslateOcrManager.MIN_TESS_CONFIDENCE, 0.001f)
        assertEquals(listOf("tam", "hin", "urd", "ara", "eng"), ScreenTranslateOcrManager.CORE_AUTO_TESS_PACKS)
    }

    @Test
    fun geminiVisionParser_mapsNormalizedBox2dAndStripsMarkdownFence() {
        val selectedRect = com.example.feature.tools.screentranslate.ScreenRectInt(
            left = 100,
            top = 300,
            right = 900,
            bottom = 1100
        )
        val fencedJson = """
            ```json
            {
              "sourceLang": "ur",
              "blocks": [
                {
                  "box_2d": [100, 200, 350, 800],
                  "original": "لاہور میں بارش",
                  "translated": "Rain in Lahore"
                },
                {
                  "box_2d": [500, 100, 700, 900],
                  "original": "آج کا موسم خوشگوار ہے",
                  "translated": "Today's weather is pleasant"
                }
              ]
            }
            ```
        """.trimIndent()

        val parsed = ScreenTranslateEngine.parseGeminiVisionResponseJson(fencedJson, selectedRect)
        assertEquals("UR", parsed.sourceLangCode)
        assertEquals(2, parsed.blocks.size)

        val first = parsed.blocks[0]
        assertEquals(260, first.box.left)   // 100 + 0.2 * 800
        assertEquals(380, first.box.top)    // 300 + 0.1 * 800
        assertEquals(740, first.box.right)  // 100 + 0.8 * 800
        assertEquals(580, first.box.bottom) // 300 + 0.35 * 800
        assertEquals("Rain in Lahore", first.translatedText)

        // Clamping safety for out-of-range coordinates
        val clamped = ScreenTranslateEngine.mapNormalizedBox2dToScreenRect(
            ymin = -50.0,
            xmin = 0.0,
            ymax = 1200.0,
            xmax = 1000.0,
            selectedRect = selectedRect
        )
        assertEquals(selectedRect, clamped)
    }

    @Test
    fun ocrSpaceParser_scalesCoordinatesToSelectedRectAndMergesAdjacentPosterLines() {
        val selectedRect = com.example.feature.tools.screentranslate.ScreenRectInt(
            left = 40,
            top = 200,
            right = 840,
            bottom = 1000
        )
        val rawOcrSpaceJson = """
            {
              "IsErroredOnProcessing": false,
              "ParsedResults": [
                {
                  "TextOverlay": {
                    "Lines": [
                      {
                        "LineText": "சென்னை மெட்ரோ",
                        "MinTop": 50,
                        "MaxHeight": 40,
                        "Words": [
                          {"WordText": "சென்னை", "Left": 100, "Top": 50, "Width": 120, "Height": 40},
                          {"WordText": "மெட்ரோ", "Left": 230, "Top": 50, "Width": 130, "Height": 40}
                        ]
                      },
                      {
                        "LineText": "புதிய சேவை",
                        "MinTop": 102,
                        "MaxHeight": 38,
                        "Words": [
                          {"WordText": "புதிய", "Left": 110, "Top": 102, "Width": 100, "Height": 38},
                          {"WordText": "சேவை", "Left": 220, "Top": 102, "Width": 120, "Height": 38}
                        ]
                      },
                      {
                        "LineText": "12:30 PM",
                        "MinTop": 350,
                        "MaxHeight": 20,
                        "Words": [
                          {"WordText": "12:30", "Left": 20, "Top": 350, "Width": 40, "Height": 20},
                          {"WordText": "PM", "Left": 65, "Top": 350, "Width": 25, "Height": 20}
                        ]
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        // Sent bitmap was 400x400 while selectedRect is 800x800 (2x scale)
        val blocks = ScreenTranslateEngine.parseOcrSpaceJsonToScreenBlocks(
            rawJson = rawOcrSpaceJson,
            sentBitmapWidth = 400,
            sentBitmapHeight = 400,
            selectedRect = selectedRect
        )
        assertEquals(1, blocks.size)
        assertEquals("சென்னை மெட்ரோ புதிய சேவை", blocks[0].originalText)
        assertEquals(240, blocks[0].box.left)  // 40 + 100 * 2
        assertEquals(300, blocks[0].box.top)   // 200 + 50 * 2
        assertEquals(760, blocks[0].box.right) // 40 + 360 * 2
        assertEquals(480, blocks[0].box.bottom) // 200 + 140 * 2
    }

    @Test
    fun hsvFlowerColorSuppression_filtersVividPetalsAndLeavesWhileKeepingNeutralInk() {
        // Vivid rose pink petal (high saturation & value) -> suppressed
        assertTrue(ScreenTranslateOcrManager.shouldSuppressVividFlowerColor(225, 48, 96))
        // Vivid green botanical leaf -> suppressed
        assertTrue(ScreenTranslateOcrManager.shouldSuppressVividFlowerColor(36, 152, 54))

        // Crisp black ink on card -> preserved
        assertFalse(ScreenTranslateOcrManager.shouldSuppressVividFlowerColor(18, 20, 22))
        // Neutral cream/white paper -> preserved
        assertFalse(ScreenTranslateOcrManager.shouldSuppressVividFlowerColor(242, 239, 232))
        // Dark obsidian background -> preserved
        assertFalse(ScreenTranslateOcrManager.shouldSuppressVividFlowerColor(22, 25, 34))

        assertTrue(ScreenTranslateOcrManager.hasRegionalUnicodeLetters("اردو خبر"))
        assertTrue(ScreenTranslateOcrManager.hasRegionalUnicodeLetters("தமிழ்"))
        assertFalse(ScreenTranslateOcrManager.hasRegionalUnicodeLetters("Hello world"))
    }
}
