package com.example.feature.tools.screentranslate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.compose.runtime.Immutable
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Source script selector for Image OCR (selectable from both the floating pill and setup UI).
 */
enum class OcrSourceScript(
    val id: String,
    val pillLabel: String,
    val displayTitle: String,
    val requiredTessCodes: List<String>
) {
    AUTO(
        id = "auto",
        pillLabel = "Auto",
        displayTitle = "Auto (Smart Context + All Installed OCR Packs)",
        requiredTessCodes = emptyList()
    ),
    ARABIC_URDU(
        id = "ara_urd",
        pillLabel = "Urdu/Arabic",
        displayTitle = "Arabic & Urdu (اردو / العربية)",
        requiredTessCodes = listOf("urd", "ara")
    ),
    TAMIL(
        id = "tam",
        pillLabel = "Tamil",
        displayTitle = "Tamil (தமிழ்)",
        requiredTessCodes = listOf("tam")
    ),
    HINDI(
        id = "hin",
        pillLabel = "Hindi",
        displayTitle = "Hindi / Devanagari (हिन्दी)",
        requiredTessCodes = listOf("hin")
    ),
    ENGLISH(
        id = "eng",
        pillLabel = "English",
        displayTitle = "English / Latin",
        requiredTessCodes = listOf("eng")
    ),
    BENGALI(
        id = "ben",
        pillLabel = "Bengali",
        displayTitle = "Bengali (বাংলা)",
        requiredTessCodes = listOf("ben")
    ),
    TELUGU(
        id = "tel",
        pillLabel = "Telugu",
        displayTitle = "Telugu (తెలుగు)",
        requiredTessCodes = listOf("tel")
    ),
    MALAYALAM(
        id = "mal",
        pillLabel = "Malayalam",
        displayTitle = "Malayalam (മലയാളം)",
        requiredTessCodes = listOf("mal")
    ),
    KANNADA(
        id = "kan",
        pillLabel = "Kannada",
        displayTitle = "Kannada (ಕನ್ನಡ)",
        requiredTessCodes = listOf("kan")
    ),
    GUJARATI(
        id = "guj",
        pillLabel = "Gujarati",
        displayTitle = "Gujarati (ગુજરાતી)",
        requiredTessCodes = listOf("guj")
    );

    fun languageCodeHint(): String? = when (this) {
        AUTO -> null
        ARABIC_URDU -> "ur"
        TAMIL -> "ta"
        HINDI -> "hi"
        ENGLISH -> "en"
        BENGALI -> "bn"
        TELUGU -> "te"
        MALAYALAM -> "ml"
        KANNADA -> "kn"
        GUJARATI -> "gu"
    }

    companion object {
        fun fromId(id: String?): OcrSourceScript {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: AUTO
        }
    }
}

@Immutable
data class OcrTessPackInfo(
    val tessCode: String,
    val name: String,
    val nativeName: String,
    val relatedLangCodes: List<String>,
    val approxSizeLabel: String
)

data class MultiScriptOcrResult(
    val blocks: List<CapturedScreenTextBlock>,
    val missingOcrPackCodes: List<String> = emptyList(),
    val missingOcrPackLabel: String? = null,
    val detectedContextScript: OcrSourceScript? = null,
    val ocrErrorStatus: String? = null
)

/**
 * Manages downloadable `tessdata_fast` `.traineddata` packs in `File(context.filesDir, "tessdata/")`
 * and executes dual-pass (light + inverted dark poster) multi-script Image OCR combining:
 * 1) ML Kit Text Recognition v2 (Latin + Devanagari)
 * 2) On-device Tesseract4Android (`TessBaseAPI`) with `PSM_SPARSE_TEXT` -> `PSM_AUTO` fallback
 *    for dark social posters, Arabic, Urdu, Tamil, Hindi, Bengali, Telugu, Malayalam, Kannada, and Gujarati.
 */
object ScreenTranslateOcrManager {

    private const val TAG = "ScreenTranslateOCR"
    private const val TESSDATA_FAST_BASE_URL =
        "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main"
    private const val MIN_VALID_TRAINEDDATA_BYTES = 50_000L
    private const val MIN_TESS_CONFIDENCE = 45f
    private const val MAX_SCALED_PIXELS = 8_000_000L

    private val tessMutex = Mutex()

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .build()
    }

    val supportedOcrPacks: List<OcrTessPackInfo> = listOf(
        OcrTessPackInfo(
            tessCode = "urd",
            name = "Urdu Image OCR",
            nativeName = "اردو",
            relatedLangCodes = listOf("ur"),
            approxSizeLabel = "~1.4 MB"
        ),
        OcrTessPackInfo(
            tessCode = "ara",
            name = "Arabic Image OCR",
            nativeName = "العربية",
            relatedLangCodes = listOf("ar", "fa"),
            approxSizeLabel = "~1.4 MB"
        ),
        OcrTessPackInfo(
            tessCode = "tam",
            name = "Tamil Image OCR",
            nativeName = "தமிழ்",
            relatedLangCodes = listOf("ta"),
            approxSizeLabel = "~1.8 MB"
        ),
        OcrTessPackInfo(
            tessCode = "hin",
            name = "Hindi / Devanagari OCR",
            nativeName = "हिन्दी",
            relatedLangCodes = listOf("hi", "mr", "ne", "sa"),
            approxSizeLabel = "~1.7 MB"
        ),
        OcrTessPackInfo(
            tessCode = "eng",
            name = "English / Latin OCR",
            nativeName = "English",
            relatedLangCodes = listOf("en"),
            approxSizeLabel = "~4.1 MB"
        ),
        OcrTessPackInfo(
            tessCode = "ben",
            name = "Bengali Image OCR",
            nativeName = "বাংলা",
            relatedLangCodes = listOf("bn", "as"),
            approxSizeLabel = "~1.5 MB"
        ),
        OcrTessPackInfo(
            tessCode = "tel",
            name = "Telugu Image OCR",
            nativeName = "తెలుగు",
            relatedLangCodes = listOf("te"),
            approxSizeLabel = "~2.1 MB"
        ),
        OcrTessPackInfo(
            tessCode = "mal",
            name = "Malayalam Image OCR",
            nativeName = "മലയാളം",
            relatedLangCodes = listOf("ml"),
            approxSizeLabel = "~2.0 MB"
        ),
        OcrTessPackInfo(
            tessCode = "kan",
            name = "Kannada Image OCR",
            nativeName = "ಕನ್ನಡ",
            relatedLangCodes = listOf("kn"),
            approxSizeLabel = "~2.1 MB"
        ),
        OcrTessPackInfo(
            tessCode = "guj",
            name = "Gujarati Image OCR",
            nativeName = "ગુજરાતી",
            relatedLangCodes = listOf("gu"),
            approxSizeLabel = "~1.6 MB"
        )
    )

    private val _installedTessPacksFlow = MutableStateFlow<Set<String>>(emptySet())
    val installedTessPacksFlow: StateFlow<Set<String>> = _installedTessPacksFlow.asStateFlow()

    private val _downloadingTessPacksFlow = MutableStateFlow<Set<String>>(emptySet())
    val downloadingTessPacksFlow: StateFlow<Set<String>> = _downloadingTessPacksFlow.asStateFlow()

    fun getTessDataDir(context: Context): File {
        val dir = File(context.filesDir, "tessdata")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun isTessPackInstalled(context: Context, tessCode: String): Boolean {
        val file = File(getTessDataDir(context), "$tessCode.traineddata")
        return file.exists() && file.length() >= MIN_VALID_TRAINEDDATA_BYTES
    }

    fun refreshInstalledTessPacks(context: Context): Set<String> {
        val dir = getTessDataDir(context)
        val installed = supportedOcrPacks
            .map { it.tessCode }
            .filter { code ->
                val f = File(dir, "$code.traineddata")
                f.exists() && f.length() >= MIN_VALID_TRAINEDDATA_BYTES
            }
            .toSet()
        _installedTessPacksFlow.value = installed
        return installed
    }

    fun isNetworkAvailable(context: Context): Boolean {
        return runCatching {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching false
            val net = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(false)
    }

    fun tessCodesForLanguage(langCode: String): List<String> {
        return when (langCode.lowercase()) {
            "ur" -> listOf("urd", "ara")
            "ar", "fa" -> listOf("ara", "urd")
            "ta" -> listOf("tam")
            "hi", "mr", "ne", "sa" -> listOf("hin")
            "bn", "as" -> listOf("ben")
            "te" -> listOf("tel")
            "ml" -> listOf("mal")
            "kn" -> listOf("kan")
            "gu" -> listOf("guj")
            "en" -> listOf("eng")
            else -> emptyList()
        }
    }

    /**
     * Inspects Accessibility text blocks already on the screen (e.g., Instagram Tamil caption right below a
     * Tamil news graphic, or a Hindi/Urdu WhatsApp chat) and returns the strongest non-Latin [OcrSourceScript]
     * so image OCR prioritizes that exact Tesseract script automatically.
     */
    fun detectScriptHintFromPageTexts(
        texts: List<String>,
        targetLang: String = "en"
    ): OcrSourceScript? {
        if (texts.isEmpty()) return null
        var tamil = 0
        var devanagari = 0
        var arabicUrdu = 0
        var telugu = 0
        var malayalam = 0
        var kannada = 0
        var bengali = 0
        var gujarati = 0

        for (raw in texts) {
            for (ch in raw) {
                when (ch.code) {
                    in 0x0B80..0x0BFF -> tamil++
                    in 0x0900..0x097F -> devanagari++
                    in 0x0600..0x06FF, in 0x0750..0x077F, in 0xFB50..0xFDFF, in 0xFE70..0xFEFF -> arabicUrdu++
                    in 0x0C00..0x0C7F -> telugu++
                    in 0x0D00..0x0D7F -> malayalam++
                    in 0x0C80..0x0CFF -> kannada++
                    in 0x0980..0x09FF -> bengali++
                    in 0x0A80..0x0AFF -> gujarati++
                }
            }
        }

        val candidates = listOf(
            OcrSourceScript.TAMIL to tamil,
            OcrSourceScript.ARABIC_URDU to arabicUrdu,
            OcrSourceScript.HINDI to devanagari,
            OcrSourceScript.TELUGU to telugu,
            OcrSourceScript.MALAYALAM to malayalam,
            OcrSourceScript.KANNADA to kannada,
            OcrSourceScript.BENGALI to bengali,
            OcrSourceScript.GUJARATI to gujarati
        ).filter { it.second >= 2 }

        if (candidates.isEmpty()) return null

        val tgt = targetLang.lowercase()
        val nonTarget = candidates.filter { (script, _) ->
            val hint = script.languageCodeHint()
            hint == null || !hint.equals(tgt, ignoreCase = true)
        }
        return (nonTarget.ifEmpty { candidates }).maxByOrNull { it.second }?.first
    }

    suspend fun detectPageContextScript(
        texts: List<String>,
        targetLang: String
    ): OcrSourceScript? {
        val unicodeDetected = detectScriptHintFromPageTexts(texts, targetLang)
        if (unicodeDetected != null) return unicodeDetected

        val joined = texts.joinToString(" ").trim().take(240)
        if (joined.length < 6) return null
        val mlLang = ScreenTranslateEngine.identifyLanguageOnDeviceRaw(joined)
        if (mlLang == "und" || mlLang.equals("en", ignoreCase = true) || mlLang.equals(targetLang, ignoreCase = true)) {
            return null
        }
        return resolveEffectiveOcrScript(OcrSourceScript.AUTO, mlLang)
            .takeIf { it != OcrSourceScript.AUTO && it != OcrSourceScript.ENGLISH }
    }

    /**
     * Builds a valid `TessBaseAPI.init(parentPath, langSpec)` spec from [primaryCodes] that actually exist
     * in [installedTess], automatically appending `+eng` when English tessdata is also installed.
     */
    fun buildTessInitLangSpec(
        primaryCodes: List<String>,
        installedTess: Set<String>
    ): String? {
        val available = primaryCodes.map { it.trim().lowercase() }.filter { it in installedTess }.distinct()
        if (available.isEmpty()) return null
        val withEng = if ("eng" in installedTess && "eng" !in available) {
            available + "eng"
        } else {
            available
        }
        return withEng.joinToString("+")
    }

    /**
     * Builds distinct script passes for Auto mode from all user-downloaded non-Latin `tessdata` packs
     * (keeping `urd`/`ara` paired together and other scripts clean with `+eng` when present).
     */
    fun buildAutoTessLangSpecs(installedTess: Set<String>): List<String> {
        val specs = mutableListOf<String>()
        val arabicPair = listOf("urd", "ara").filter { it in installedTess }
        if (arabicPair.isNotEmpty()) {
            buildTessInitLangSpec(arabicPair, installedTess)?.let { specs += it }
        }
        val indicOrder = listOf("tam", "hin", "ben", "tel", "mal", "kan", "guj")
        for (code in indicOrder) {
            if (code in installedTess) {
                buildTessInitLangSpec(listOf(code), installedTess)?.let { specs += it }
            }
        }
        if (specs.isEmpty() && "eng" in installedTess) {
            specs += "eng"
        }
        return specs
    }

    suspend fun downloadTessPack(
        context: Context,
        tessCode: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanCode = tessCode.trim().lowercase()
        val destDir = getTessDataDir(context)
        val finalFile = File(destDir, "$cleanCode.traineddata")
        if (finalFile.exists() && finalFile.length() >= MIN_VALID_TRAINEDDATA_BYTES) {
            refreshInstalledTessPacks(context)
            return@withContext Result.success(Unit)
        }

        _downloadingTessPacksFlow.value = _downloadingTessPacksFlow.value + cleanCode
        val tempFile = File(destDir, "$cleanCode.traineddata.tmp")
        try {
            val url = "$TESSDATA_FAST_BASE_URL/$cleanCode.traineddata"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "A2Z-DroidHub/1.0")
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("HTTP ${resp.code} downloading $cleanCode.traineddata")
                    )
                }
                val body = resp.body ?: return@withContext Result.failure(
                    IllegalStateException("Empty response for $cleanCode.traineddata")
                )
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
            }

            if (!tempFile.exists() || tempFile.length() < MIN_VALID_TRAINEDDATA_BYTES) {
                tempFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("Downloaded OCR model for $cleanCode was incomplete")
                )
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            refreshInstalledTessPacks(context)
            Result.success(Unit)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed downloading $cleanCode.traineddata", t)
            runCatching { tempFile.delete() }
            Result.failure(t)
        } finally {
            _downloadingTessPacksFlow.value = _downloadingTessPacksFlow.value - cleanCode
        }
    }

    suspend fun downloadTessPacksBatch(
        context: Context,
        tessCodes: List<String>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        var anySuccess = false
        for (code in tessCodes.distinct()) {
            val res = downloadTessPack(context, code)
            if (res.isSuccess) {
                anySuccess = true
            } else {
                lastError = res.exceptionOrNull()
            }
        }
        if (anySuccess) Result.success(Unit)
        else Result.failure(lastError ?: IllegalStateException("Failed to download OCR packs"))
    }

    suspend fun deleteTessPack(context: Context, tessCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanCode = tessCode.trim().lowercase()
        val file = File(getTessDataDir(context), "$cleanCode.traineddata")
        if (file.exists()) {
            file.delete()
        }
        refreshInstalledTessPacks(context)
        Result.success(Unit)
    }

    fun computeSafeUpscaleFactor(
        width: Int,
        height: Int,
        isFocusedCrop: Boolean
    ): Float {
        if (width <= 0 || height <= 0) return 1.0f
        val rawScale = if (isFocusedCrop) {
            when {
                width < 1200 -> 2.0f
                width < 1500 -> 1.5f
                else -> 1.0f
            }
        } else {
            when {
                width < 720 -> 2.0f
                width < 1050 -> 1.75f
                width < 1400 -> 1.5f
                else -> 1.0f
            }
        }
        val rawPixels = (width.toDouble() * rawScale) * (height.toDouble() * rawScale)
        return if (rawPixels > MAX_SCALED_PIXELS.toDouble()) {
            val safeRatio = kotlin.math.sqrt(MAX_SCALED_PIXELS.toDouble() / (width.toDouble() * height.toDouble()))
            safeRatio.toFloat().coerceIn(1.0f, rawScale)
        } else {
            rawScale
        }
    }

    /**
     * Runs smart multi-script OCR on [croppedBitmap] (cropped to `safeContentRect` or user `selectedRect`):
     * 1) Inspects [pageScriptHint] from screen Accessibility text nodes to prioritize the right script in Auto mode.
     * 2) Safely upscales focused crops (`2.0x` when width < 1200px, capped cleanly against OOM) for both ML Kit & Tesseract.
     * 3) Runs dual-pass (light + inverted dark-poster preprocessing) Tesseract4Android (`TessBaseAPI`)
     *    on `Dispatchers.IO` for non-Latin scripts and dark news posters, or whenever ML Kit finds `< 3` non-English lines.
     */
    suspend fun runMultiScriptImageOcr(
        context: Context,
        croppedBitmap: Bitmap,
        cropLeft: Int,
        cropTop: Int,
        safeContentRect: Rect,
        ocrScript: OcrSourceScript,
        sourceLang: String,
        pageScriptHint: OcrSourceScript? = null,
        isFocusedCrop: Boolean = false,
        onStageStatus: (suspend (String) -> Unit)? = null
    ): MultiScriptOcrResult = withContext(Dispatchers.IO) {
        var installedTess = refreshInstalledTessPacks(context)
        val effectiveScript = when {
            ocrScript != OcrSourceScript.AUTO -> ocrScript
            pageScriptHint != null && pageScriptHint != OcrSourceScript.AUTO && pageScriptHint != OcrSourceScript.ENGLISH ->
                pageScriptHint
            else -> resolveEffectiveOcrScript(ocrScript, sourceLang)
        }

        // For focused crops (< 1200px wide), create a single 2.0x upscaled ARGB_8888 bitmap shared cleanly
        // across ML Kit and Tesseract, then recycle it in finally (never touching caller's cached bitmap).
        val targetScale = computeSafeUpscaleFactor(croppedBitmap.width, croppedBitmap.height, isFocusedCrop)
        val workingScale = if (isFocusedCrop && targetScale > 1.02f) targetScale else 1.0f
        var workingBitmap: Bitmap? = null
        val ocrInputBitmap: Bitmap = if (workingScale > 1.02f) {
            val w = (croppedBitmap.width * workingScale).roundToInt().coerceAtLeast(1)
            val h = (croppedBitmap.height * workingScale).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(croppedBitmap, w, h, true)
            val argb = if (scaled.config == Bitmap.Config.ARGB_8888) scaled
            else scaled.copy(Bitmap.Config.ARGB_8888, false).also { scaled.recycle() }
            workingBitmap = argb
            argb
        } else {
            croppedBitmap
        }

        try {
            val collected = mutableListOf<CapturedScreenTextBlock>()

            // 1. Fast ML Kit path for AUTO, ENGLISH, or HINDI
            val shouldRunMlKit = effectiveScript == OcrSourceScript.AUTO ||
                effectiveScript == OcrSourceScript.ENGLISH ||
                effectiveScript == OcrSourceScript.HINDI

            if (shouldRunMlKit) {
                val image = InputImage.fromBitmap(ocrInputBitmap, 0)
                if (effectiveScript != OcrSourceScript.HINDI) {
                    collected += runMlKitLatinOcr(image, cropLeft, cropTop, safeContentRect, workingScale)
                }
                if (effectiveScript == OcrSourceScript.AUTO || effectiveScript == OcrSourceScript.HINDI) {
                    val devBlocks = runMlKitDevanagariOcr(image, cropLeft, cropTop, safeContentRect, workingScale)
                    mergeBlocksPreferHigherConfidence(collected, devBlocks)
                }
            }

            // Count genuinely non-English lines found by ML Kit so English watermarks/handles on dark posters
            // (e.g., "@sunnews", "LIVE", "09/12") never suppress non-Latin Tesseract OCR!
            val mlKitNonEnglishLines = countNonEnglishLines(collected)

            // 2. If a non-English script was selected or detected by Smart Context and its tessdata is missing,
            // auto-download the compact tessdata_fast file (~1–4 MB) immediately when online.
            var ocrErrorStatus: String? = null
            if (effectiveScript != OcrSourceScript.AUTO && effectiveScript != OcrSourceScript.ENGLISH) {
                val neededCodes = effectiveScript.requiredTessCodes
                val hasRequiredPack = neededCodes.any { it in installedTess }
                if (!hasRequiredPack && neededCodes.isNotEmpty() && isNetworkAvailable(context)) {
                    onStageStatus?.invoke("Downloading ${effectiveScript.pillLabel} OCR…")
                    val dlResult = downloadTessPacksBatch(context, neededCodes)
                    installedTess = refreshInstalledTessPacks(context)
                    if (dlResult.isFailure && neededCodes.none { it in installedTess }) {
                        ocrErrorStatus = "Download failed (${effectiveScript.pillLabel} OCR)"
                    }
                }
            }

            // 3. Determine Tesseract pass specs
            val tessSpecsToRun: List<String> = when {
                effectiveScript != OcrSourceScript.AUTO && effectiveScript != OcrSourceScript.ENGLISH -> {
                    listOfNotNull(buildTessInitLangSpec(effectiveScript.requiredTessCodes, installedTess))
                }
                effectiveScript == OcrSourceScript.ENGLISH -> {
                    listOfNotNull(buildTessInitLangSpec(listOf("eng"), installedTess))
                }
                mlKitNonEnglishLines < 3 || collected.size < 3 -> {
                    // Auto mode: run all user-downloaded non-Latin tessdata packs (each cleanly paired with +eng if installed)
                    buildAutoTessLangSpecs(installedTess)
                }
                else -> emptyList()
            }

            if (tessSpecsToRun.isNotEmpty()) {
                val statusLabel = if (effectiveScript != OcrSourceScript.AUTO) {
                    "OCR (${effectiveScript.pillLabel})…"
                } else {
                    "OCR (Dark/Multi-Script)…"
                }
                onStageStatus?.invoke(statusLabel)

                // If workingBitmap was already upscaled 2x for focused crop, prepareDualPassBitmaps keeps scale 1.0 relative to ocrInputBitmap,
                // while we divide coordinates back by totalScale (= workingScale * passScale) inside runTesseractDualPass.
                val dualPass = prepareDualPassBitmaps(
                    source = ocrInputBitmap,
                    isFocusedCrop = isFocusedCrop,
                    alreadyAppliedScale = workingScale
                )
                try {
                    for (langSpec in tessSpecsToRun) {
                        val passResult = runTesseractDualPass(
                            context = context,
                            dualPass = dualPass,
                            tessLangSpec = langSpec,
                            cropLeft = cropLeft,
                            cropTop = cropTop,
                            safeContentRect = safeContentRect
                        )
                        if (passResult.errorMessage != null && ocrErrorStatus == null) {
                            ocrErrorStatus = passResult.errorMessage
                        }
                        if (passResult.blocks.isNotEmpty()) {
                            mergeBlocksPreferHigherConfidence(collected, passResult.blocks)
                        }
                    }
                } finally {
                    dualPass.recycleAll(exclude = ocrInputBitmap)
                }
            }

            // 4. Report missing OCR packs only if still empty and required packs aren't installed
            if (collected.isEmpty()) {
                val missingCodes = when {
                    effectiveScript != OcrSourceScript.AUTO &&
                        effectiveScript != OcrSourceScript.ENGLISH &&
                        effectiveScript.requiredTessCodes.none { it in installedTess } ->
                        effectiveScript.requiredTessCodes
                    effectiveScript == OcrSourceScript.AUTO &&
                        installedTess.intersect(setOf("urd", "ara", "tam", "hin")).isEmpty() ->
                        listOf("tam", "urd", "ara", "hin")
                    else -> emptyList()
                }
                if (missingCodes.isNotEmpty()) {
                    val label = when (effectiveScript) {
                        OcrSourceScript.ARABIC_URDU -> "Download Urdu/Arabic OCR (~2.8 MB)"
                        OcrSourceScript.TAMIL -> "Download Tamil OCR (~1.8 MB)"
                        OcrSourceScript.HINDI -> "Download Hindi OCR (~1.7 MB)"
                        OcrSourceScript.AUTO -> "Get Tamil/Urdu/Hindi OCR packs"
                        else -> "Download ${effectiveScript.pillLabel} OCR"
                    }
                    return@withContext MultiScriptOcrResult(
                        blocks = emptyList(),
                        missingOcrPackCodes = missingCodes,
                        missingOcrPackLabel = label,
                        detectedContextScript = pageScriptHint,
                        ocrErrorStatus = ocrErrorStatus
                    )
                }
            }

            MultiScriptOcrResult(
                blocks = collected
                    .sortedWith(compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }.thenBy { it.boundsInScreen.left })
                    .take(45),
                detectedContextScript = pageScriptHint,
                ocrErrorStatus = ocrErrorStatus
            )
        } finally {
            runCatching {
                if (workingBitmap != null && workingBitmap !== croppedBitmap && !workingBitmap!!.isRecycled) {
                    workingBitmap!!.recycle()
                }
            }
        }
    }

    private suspend fun countNonEnglishLines(blocks: List<CapturedScreenTextBlock>): Int {
        var count = 0
        for (block in blocks) {
            val txt = block.originalText.trim()
            if (txt.length < 3) continue
            val scripts = analyzeUnicodeScripts(txt)
            if (scripts.nonLatin >= 2) {
                count++
                continue
            }
            val detected = ScreenTranslateEngine.identifyLanguageOnDeviceRaw(txt)
            if (detected != "en" && detected != "und") {
                count++
            }
        }
        return count
    }

    fun resolveEffectiveOcrScript(
        selectedScript: OcrSourceScript,
        sourceLang: String
    ): OcrSourceScript {
        if (selectedScript != OcrSourceScript.AUTO) return selectedScript
        return when (sourceLang.lowercase()) {
            "ar", "ur", "fa" -> OcrSourceScript.ARABIC_URDU
            "ta" -> OcrSourceScript.TAMIL
            "hi", "mr", "ne", "sa" -> OcrSourceScript.HINDI
            "bn", "as" -> OcrSourceScript.BENGALI
            "te" -> OcrSourceScript.TELUGU
            "ml" -> OcrSourceScript.MALAYALAM
            "kn" -> OcrSourceScript.KANNADA
            "gu" -> OcrSourceScript.GUJARATI
            else -> OcrSourceScript.AUTO
        }
    }

    private suspend fun runMlKitLatinOcr(
        image: InputImage,
        cropLeft: Int,
        cropTop: Int,
        safeContentRect: Rect,
        coordScale: Float = 1.0f
    ): List<CapturedScreenTextBlock> = suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val invScale = if (coordScale > 0f) 1f / coordScale else 1f
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                recognizer.close()
                val list = mutableListOf<CapturedScreenTextBlock>()
                for (tb in visionText.textBlocks) {
                    val lines = tb.lines
                    if (lines.size > 4) {
                        for (line in lines) {
                            val localBox = line.boundingBox ?: continue
                            val txt = line.text.trim().replace(Regex("\\s+"), " ")
                            if (txt.length >= 2 && hasMeaningfulLetters(txt)) {
                                val screenBox = Rect(
                                    (localBox.left * invScale).roundToInt() + cropLeft,
                                    (localBox.top * invScale).roundToInt() + cropTop,
                                    (localBox.right * invScale).roundToInt() + cropLeft,
                                    (localBox.bottom * invScale).roundToInt() + cropTop
                                )
                                if (Rect.intersects(safeContentRect, screenBox)) {
                                    screenBox.intersect(safeContentRect)
                                    list += CapturedScreenTextBlock(
                                        originalText = txt,
                                        boundsInScreen = screenBox,
                                        confidence = 92f
                                    )
                                }
                            }
                        }
                    } else {
                        val localBox = tb.boundingBox ?: continue
                        val txt = tb.text.trim().replace(Regex("\\s+"), " ")
                        if (txt.length >= 2 && hasMeaningfulLetters(txt)) {
                            val screenBox = Rect(
                                (localBox.left * invScale).roundToInt() + cropLeft,
                                (localBox.top * invScale).roundToInt() + cropTop,
                                (localBox.right * invScale).roundToInt() + cropLeft,
                                (localBox.bottom * invScale).roundToInt() + cropTop
                            )
                            if (Rect.intersects(safeContentRect, screenBox)) {
                                screenBox.intersect(safeContentRect)
                                list += CapturedScreenTextBlock(
                                    originalText = txt,
                                    boundsInScreen = screenBox,
                                    confidence = 92f
                                )
                            }
                        }
                    }
                }
                if (cont.isActive) cont.resume(list)
            }
            .addOnFailureListener {
                recognizer.close()
                if (cont.isActive) cont.resume(emptyList())
            }
    }

    private suspend fun runMlKitDevanagariOcr(
        image: InputImage,
        cropLeft: Int,
        cropTop: Int,
        safeContentRect: Rect,
        coordScale: Float = 1.0f
    ): List<CapturedScreenTextBlock> = suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        val invScale = if (coordScale > 0f) 1f / coordScale else 1f
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                recognizer.close()
                val list = visionText.textBlocks.mapNotNull { tb ->
                    val localBox = tb.boundingBox ?: return@mapNotNull null
                    val txt = tb.text.trim().replace(Regex("\\s+"), " ")
                    if (txt.length >= 2 && hasMeaningfulLetters(txt)) {
                        val screenBox = Rect(
                            (localBox.left * invScale).roundToInt() + cropLeft,
                            (localBox.top * invScale).roundToInt() + cropTop,
                            (localBox.right * invScale).roundToInt() + cropLeft,
                            (localBox.bottom * invScale).roundToInt() + cropTop
                        )
                        if (Rect.intersects(safeContentRect, screenBox)) {
                            screenBox.intersect(safeContentRect)
                            CapturedScreenTextBlock(
                                originalText = txt,
                                boundsInScreen = screenBox,
                                confidence = 94f
                            )
                        } else null
                    } else null
                }
                if (cont.isActive) cont.resume(list)
            }
            .addOnFailureListener {
                recognizer.close()
                if (cont.isActive) cont.resume(emptyList())
            }
    }

    private data class DualPassBitmaps(
        val passABitmap: Bitmap,
        val passBBitmap: Bitmap,
        val scaleFactor: Float,
        val meanLuminance: Float
    ) {
        fun recycleAll(exclude: Bitmap? = null) {
            runCatching {
                if (passABitmap !== exclude && !passABitmap.isRecycled) passABitmap.recycle()
            }
            runCatching {
                if (passBBitmap !== exclude && !passBBitmap.isRecycled) passBBitmap.recycle()
            }
        }
    }

    private data class TesseractPassOutcome(
        val blocks: List<CapturedScreenTextBlock>,
        val errorMessage: String? = null
    )

    /**
     * Prepares upscaled (`1.5x–2.0x` when width < 1400px, capped cleanly for memory safety) dual-pass
     * `ARGB_8888` bitmaps:
     * - **Pass A:** Contrast-stretched grayscale (crisp black text on white/light backgrounds).
     * - **Pass B:** Inverted bright-foreground extraction + adaptive background suppression (turns white/gold/cyan
     *   headlines on dark/black news posters like Sun News & memes into crisp black text on pure white paper).
     */
    private fun prepareDualPassBitmaps(
        source: Bitmap,
        isFocusedCrop: Boolean = false,
        alreadyAppliedScale: Float = 1.0f
    ): DualPassBitmaps {
        val localScale = if (alreadyAppliedScale > 1.02f) {
            1.0f
        } else {
            computeSafeUpscaleFactor(source.width, source.height, isFocusedCrop)
        }
        val totalScaleFactor = alreadyAppliedScale * localScale

        val targetW = (source.width * localScale).roundToInt().coerceAtLeast(1)
        val targetH = (source.height * localScale).roundToInt().coerceAtLeast(1)
        val total = targetW * targetH

        val scaledBitmap = if (localScale > 1.02f || source.config != Bitmap.Config.ARGB_8888) {
            val tmp = Bitmap.createScaledBitmap(source, targetW, targetH, true)
            if (tmp.config == Bitmap.Config.ARGB_8888) tmp
            else tmp.copy(Bitmap.Config.ARGB_8888, false).also { tmp.recycle() }
        } else {
            source
        }

        val pixels = IntArray(total)
        scaledBitmap.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (scaledBitmap !== source && !scaledBitmap.isRecycled) {
            scaledBitmap.recycle()
        }

        val lumArr = IntArray(total)
        val brightArr = IntArray(total)
        val lumHist = IntArray(256)
        val brightHist = IntArray(256)
        var lumSum = 0L

        for (i in 0 until total) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val lum = ((299 * r + 587 * g + 114 * b) / 1000).coerceIn(0, 255)
            // Keep bright colored headlines (gold/yellow/cyan/red on black posters) bright
            val maxCh = max(r, max(g, b))
            val bright = max(lum, (maxCh * 88) / 100).coerceIn(0, 255)
            lumArr[i] = lum
            brightArr[i] = bright
            lumHist[lum]++
            brightHist[bright]++
            lumSum += lum
        }

        val meanLum = lumSum.toFloat() / total.coerceAtLeast(1)
        val (lowClipA, highClipA) = computePercentileBounds(lumHist, total, 0.02f, 0.98f)
        val spanA = (highClipA - lowClipA).coerceAtLeast(24)

        val (_, highClipB) = computePercentileBounds(brightHist, total, 0.05f, 0.99f)
        val darkBgFloor = min(135, (meanLum.toInt() + 22).coerceIn(48, 125))
        val spanB = (highClipB - darkBgFloor).coerceAtLeast(36)

        // Build integral image of brightArr for 33x33 local adaptive threshold on dark/gradient posters
        val integral = LongArray(total)
        for (y in 0 until targetH) {
            var rowSum = 0L
            val rowOffset = y * targetW
            for (x in 0 until targetW) {
                rowSum += brightArr[rowOffset + x]
                val above = if (y > 0) integral[rowOffset - targetW + x] else 0L
                integral[rowOffset + x] = above + rowSum
            }
        }

        val passAPixels = IntArray(total)
        val passBPixels = IntArray(total)
        val radius = 16

        for (y in 0 until targetH) {
            val y0 = (y - radius).coerceAtLeast(0)
            val y1 = (y + radius).coerceAtMost(targetH - 1)
            val rowOffset = y * targetW
            for (x in 0 until targetW) {
                val idx = rowOffset + x
                // Pass A: contrast-stretched standard grayscale
                val gA = (((lumArr[idx] - lowClipA) * 255) / spanA).coerceIn(0, 255)
                passAPixels[idx] = Color.rgb(gA, gA, gA)

                // Pass B: global dark-poster inversion + local adaptive foreground sharpening
                val x0 = (x - radius).coerceAtLeast(0)
                val x1 = (x + radius).coerceAtMost(targetW - 1)
                val boxArea = ((x1 - x0 + 1) * (y1 - y0 + 1)).coerceAtLeast(1)

                val br = integral[y1 * targetW + x1]
                val tl = if (x0 > 0 && y0 > 0) integral[(y0 - 1) * targetW + (x0 - 1)] else 0L
                val tr = if (y0 > 0) integral[(y0 - 1) * targetW + x1] else 0L
                val bl = if (x0 > 0) integral[y1 * targetW + (x0 - 1)] else 0L
                val localMean = ((br - tr - bl + tl) / boxArea).toInt()

                val bVal = brightArr[idx]
                val globalInv = if (bVal <= darkBgFloor) {
                    255
                } else {
                    (255 - (((bVal - darkBgFloor) * 255) / spanB)).coerceIn(0, 255)
                }

                val localDiff = bVal - localMean
                val localInv = if (localDiff <= 14) {
                    255
                } else {
                    (255 - ((localDiff - 14) * 5)).coerceIn(0, 255)
                }

                val gB = min(globalInv, localInv).coerceIn(0, 255)
                passBPixels[idx] = Color.rgb(gB, gB, gB)
            }
        }

        val passABitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).apply {
            setPixels(passAPixels, 0, targetW, 0, 0, targetW, targetH)
        }
        val passBBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).apply {
            setPixels(passBPixels, 0, targetW, 0, 0, targetW, targetH)
        }

        return DualPassBitmaps(
            passABitmap = passABitmap,
            passBBitmap = passBBitmap,
            scaleFactor = totalScaleFactor,
            meanLuminance = meanLum
        )
    }

    private fun computePercentileBounds(
        hist: IntArray,
        total: Int,
        lowPct: Float,
        highPct: Float
    ): Pair<Int, Int> {
        val lowTarget = (total * lowPct).toInt()
        val highTarget = (total * highPct).toInt()
        var acc = 0
        var low = 0
        var high = 255
        var foundLow = false
        for (i in 0..255) {
            acc += hist[i]
            if (!foundLow && acc >= lowTarget) {
                low = i
                foundLow = true
            }
            if (acc >= highTarget) {
                high = i
                break
            }
        }
        return low to high
    }

    /**
     * Executes both Pass A (Standard) and Pass B (Inverted Dark Poster) using a single initialized
     * [TessBaseAPI] instance, prioritizing Pass B first when the screen luminance is dark.
     * Merges results by keeping the higher-confidence detection on overlapping rects (>50% IoU).
     */
    private suspend fun runTesseractDualPass(
        context: Context,
        dualPass: DualPassBitmaps,
        tessLangSpec: String,
        cropLeft: Int,
        cropTop: Int,
        safeContentRect: Rect
    ): TesseractPassOutcome = tessMutex.withLock {
        withContext(Dispatchers.IO) {
            val tess = TessBaseAPI()
            try {
                getTessDataDir(context)
                val dataPath = context.filesDir.absolutePath
                val initialized = runCatching {
                    tess.init(dataPath, tessLangSpec)
                }.onFailure { err ->
                    Log.w(TAG, "TessBaseAPI.init threw for $tessLangSpec at $dataPath", err)
                }.getOrDefault(false)

                if (!initialized) {
                    val primary = tessLangSpec.substringBefore('+').uppercase()
                    Log.w(TAG, "TessBaseAPI.init returned false for $tessLangSpec at $dataPath")
                    return@withContext TesseractPassOutcome(
                        blocks = emptyList(),
                        errorMessage = "OCR init failed ($primary)"
                    )
                }

                val isDarkScreen = dualPass.meanLuminance < 120f
                val firstBmp = if (isDarkScreen) dualPass.passBBitmap else dualPass.passABitmap
                val secondBmp = if (isDarkScreen) dualPass.passABitmap else dualPass.passBBitmap

                val firstLines = extractLinesWithSparseAndAutoFallback(
                    tess = tess,
                    bitmap = firstBmp,
                    scaleFactor = dualPass.scaleFactor,
                    cropLeft = cropLeft,
                    cropTop = cropTop,
                    safeContentRect = safeContentRect
                )

                val secondLines = extractLinesWithSparseAndAutoFallback(
                    tess = tess,
                    bitmap = secondBmp,
                    scaleFactor = dualPass.scaleFactor,
                    cropLeft = cropLeft,
                    cropTop = cropTop,
                    safeContentRect = safeContentRect
                )

                val mergedLines = firstLines.toMutableList()
                mergeBlocksPreferHigherConfidence(mergedLines, secondLines)

                val grouped = mergeAdjacentOcrLinesIntoParagraphs(mergedLines)
                TesseractPassOutcome(blocks = grouped)
            } catch (t: Throwable) {
                Log.w(TAG, "Tesseract dual-pass OCR failed for $tessLangSpec", t)
                TesseractPassOutcome(
                    blocks = emptyList(),
                    errorMessage = "OCR scan error"
                )
            } finally {
                runCatching { tess.stop() }
                runCatching { tess.recycle() }
            }
        }
    }

    /**
     * Runs Tesseract with `PageSegMode.PSM_SPARSE_TEXT`, automatically falling back to `PSM_AUTO`
     * if sparse mode returns fewer than 2 valid lines, and keeping whichever pass finds more clean lines.
     */
    private fun extractLinesWithSparseAndAutoFallback(
        tess: TessBaseAPI,
        bitmap: Bitmap,
        scaleFactor: Float,
        cropLeft: Int,
        cropTop: Int,
        safeContentRect: Rect
    ): List<CapturedScreenTextBlock> {
        val sparseLines = executeSingleSegModePass(
            tess = tess,
            bitmap = bitmap,
            pageSegMode = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT,
            scaleFactor = scaleFactor,
            cropLeft = cropLeft,
            cropTop = cropTop,
            safeContentRect = safeContentRect
        )
        if (sparseLines.size >= 2) {
            return sparseLines
        }

        val autoLines = executeSingleSegModePass(
            tess = tess,
            bitmap = bitmap,
            pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO,
            scaleFactor = scaleFactor,
            cropLeft = cropLeft,
            cropTop = cropTop,
            safeContentRect = safeContentRect
        )
        return if (autoLines.size > sparseLines.size) autoLines else sparseLines
    }

    private fun executeSingleSegModePass(
        tess: TessBaseAPI,
        bitmap: Bitmap,
        pageSegMode: Int,
        scaleFactor: Float,
        cropLeft: Int,
        cropTop: Int,
        safeContentRect: Rect
    ): List<CapturedScreenTextBlock> {
        tess.clear()
        tess.pageSegMode = pageSegMode
        tess.setImage(bitmap)

        val recognizedFull = runCatching { tess.utF8Text }.getOrNull().orEmpty()
        if (recognizedFull.isBlank()) return emptyList()

        val rawLineBlocks = mutableListOf<CapturedScreenTextBlock>()
        val iterator = runCatching { tess.resultIterator }.getOrNull() ?: return emptyList()
        try {
            iterator.begin()
            do {
                val lineText = runCatching {
                    iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                }.getOrNull()
                    ?.trim()
                    ?.replace(Regex("\\s+"), " ")
                    .orEmpty()

                val confidence = runCatching {
                    iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                }.getOrDefault(0f)

                val scaledRect = runCatching {
                    iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                }.getOrNull()

                if (lineText.length >= 2 &&
                    confidence >= MIN_TESS_CONFIDENCE &&
                    scaledRect != null &&
                    !scaledRect.isEmpty &&
                    hasMeaningfulLetters(lineText) &&
                    !isSymbolOrGarbageNoise(lineText)
                ) {
                    val unscaledLeft = (scaledRect.left / scaleFactor).toInt()
                    val unscaledTop = (scaledRect.top / scaleFactor).toInt()
                    val unscaledRight = (scaledRect.right / scaleFactor).toInt()
                    val unscaledBottom = (scaledRect.bottom / scaleFactor).toInt()

                    val screenRect = Rect(
                        (unscaledLeft + cropLeft).coerceIn(safeContentRect.left, safeContentRect.right),
                        (unscaledTop + cropTop).coerceIn(safeContentRect.top, safeContentRect.bottom),
                        (unscaledRight + cropLeft).coerceIn(safeContentRect.left, safeContentRect.right),
                        (unscaledBottom + cropTop).coerceIn(safeContentRect.top, safeContentRect.bottom)
                    )
                    if (screenRect.width() >= 22 && screenRect.height() >= 12) {
                        rawLineBlocks += CapturedScreenTextBlock(
                            originalText = lineText,
                            boundsInScreen = screenRect,
                            confidence = confidence
                        )
                    }
                }
            } while (runCatching { iterator.next(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE) }.getOrDefault(false))
        } finally {
            runCatching { iterator.delete() }
        }
        return rawLineBlocks
    }

    /**
     * Merges [candidates] into [target], deduplicating overlapping boxes (>50% IoU) by keeping the
     * block with higher [CapturedScreenTextBlock.confidence].
     */
    fun mergeBlocksPreferHigherConfidence(
        target: MutableList<CapturedScreenTextBlock>,
        candidates: List<CapturedScreenTextBlock>
    ) {
        for (cand in candidates) {
            val overlapIdx = target.indexOfFirst { existing ->
                computeIoU(existing.boundsInScreen, cand.boundsInScreen) > 0.50f
            }
            if (overlapIdx >= 0) {
                if (cand.confidence > target[overlapIdx].confidence) {
                    target[overlapIdx] = cand
                }
            } else {
                target += cand
            }
        }
    }

    /**
     * Groups vertically adjacent OCR lines that belong to the same poster headline/block
     * when tightly spaced, preserving combined bounding rects and average confidence.
     */
    fun mergeAdjacentOcrLinesIntoParagraphs(
        lines: List<CapturedScreenTextBlock>
    ): List<CapturedScreenTextBlock> {
        if (lines.size <= 1) return lines
        val sorted = lines.sortedWith(
            compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }
                .thenBy { it.boundsInScreen.left }
        )
        val merged = mutableListOf<CapturedScreenTextBlock>()
        var current = sorted[0]

        for (i in 1 until sorted.size) {
            val next = sorted[i]
            val curBox = current.boundsInScreen
            val nextBox = next.boundsInScreen
            val curH = curBox.height().coerceAtLeast(12)
            val nextH = nextBox.height().coerceAtLeast(12)
            val lineH = max(curH, nextH)
            val minH = min(curH, nextH)
            val heightRatio = lineH.toFloat() / minH.toFloat()
            val verticalGap = nextBox.top - curBox.bottom
            val horizOverlap = min(curBox.right, nextBox.right) - max(curBox.left, nextBox.left)
            val minWidth = min(curBox.width(), nextBox.width()).coerceAtLeast(1)

            val centeredClose = abs(curBox.centerX() - nextBox.centerX()) <= max(lineH * 3, minWidth / 2)
            val alignedLeft = abs(curBox.left - nextBox.left) <= lineH * 2
            val shouldCombine = verticalGap in -(lineH / 2)..(lineH * 4 / 5) &&
                heightRatio <= 2.2f &&
                (horizOverlap > minWidth * 0.30f || centeredClose || alignedLeft) &&
                (current.originalText.length + next.originalText.length) <= 320

            if (shouldCombine) {
                val combinedRect = Rect(
                    min(curBox.left, nextBox.left),
                    min(curBox.top, nextBox.top),
                    max(curBox.right, nextBox.right),
                    max(curBox.bottom, nextBox.bottom)
                )
                current = CapturedScreenTextBlock(
                    originalText = "${current.originalText} ${next.originalText}",
                    boundsInScreen = combinedRect,
                    confidence = (current.confidence + next.confidence) / 2f
                )
            } else {
                merged += current
                current = next
            }
        }
        merged += current
        return merged
    }

    fun computeIoU(a: Rect, b: Rect): Float {
        val left = max(a.left, b.left)
        val top = max(a.top, b.top)
        val right = min(a.right, b.right)
        val bottom = min(a.bottom, b.bottom)
        if (right <= left || bottom <= top) return 0f

        val intersection = (right - left).toFloat() * (bottom - top).toFloat()
        val areaA = (a.width().toFloat() * a.height().toFloat()).coerceAtLeast(1f)
        val areaB = (b.width().toFloat() * b.height().toFloat()).coerceAtLeast(1f)
        val union = (areaA + areaB - intersection).coerceAtLeast(1f)
        val iou = intersection / union
        val containment = intersection / min(areaA, areaB)
        return max(iou, if (containment > 0.72f) 0.55f else iou)
    }

    fun hasMeaningfulLetters(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 2) return false
        if (isTimestampOrUiCounterOnly(trimmed)) return false
        var letterCount = 0
        for (ch in trimmed) {
            if (Character.isLetter(ch)) {
                letterCount++
                if (letterCount >= 2) return true
            }
        }
        return false
    }

    /**
     * Rejects pure symbol/OCR hallucination garbage (e.g. `||| __ --`, `.. // @@`) where punctuation
     * & symbols outweigh real letters on dark graphics/borders.
     */
    fun isSymbolOrGarbageNoise(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 2) return true
        var letters = 0
        var symbols = 0
        for (ch in trimmed) {
            when {
                Character.isLetter(ch) -> letters++
                ch.isWhitespace() || Character.isDigit(ch) -> Unit
                else -> symbols++
            }
        }
        if (letters < 2) return true
        return symbols > letters * 2
    }

    fun isTimestampOrUiCounterOnly(text: String): Boolean {
        val cleaned = text.trim().lowercase()
        if (cleaned.matches(Regex("^(today|yesterday|tomorrow)?[,\\s•·-]*\\d{1,2}:\\d{2}(\\s*[ap]\\.?m\\.?)?$"))) {
            return true
        }
        if (cleaned.matches(Regex("^\\d+([.,:/-]\\d+)*(\\s*(kb|mb|gb|%|s|ms|fps|hz))?$"))) {
            return true
        }
        return false
    }

    suspend fun isTextAlreadyInTargetLanguage(
        text: String,
        targetLang: String
    ): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || isTimestampOrUiCounterOnly(trimmed)) return true

        val tgt = targetLang.lowercase()
        val scriptCounts = analyzeUnicodeScripts(trimmed)
        val totalLetters = scriptCounts.totalLetters
        if (totalLetters == 0) return true

        when (tgt) {
            "hi", "mr", "ne", "sa" -> if (scriptCounts.devanagari >= totalLetters * 0.65f) return true
            "ta" -> if (scriptCounts.tamil >= totalLetters * 0.65f) return true
            "bn", "as" -> if (scriptCounts.bengali >= totalLetters * 0.65f) return true
            "te" -> if (scriptCounts.telugu >= totalLetters * 0.65f) return true
            "ml" -> if (scriptCounts.malayalam >= totalLetters * 0.65f) return true
            "kn" -> if (scriptCounts.kannada >= totalLetters * 0.65f) return true
            "gu" -> if (scriptCounts.gujarati >= totalLetters * 0.65f) return true
        }

        if (tgt == "en") {
            if (scriptCounts.nonLatin > 0 && scriptCounts.latin < totalLetters * 0.5f) {
                return false
            }
            if (scriptCounts.latin == totalLetters) {
                val detected = ScreenTranslateEngine.identifyLanguageOnDeviceRaw(trimmed)
                if (detected == "en" || detected == "und") {
                    return true
                }
            }
        }

        val detected = ScreenTranslateEngine.identifyLanguageOnDeviceRaw(trimmed)
        if (detected != "und" && detected.equals(tgt, ignoreCase = true)) {
            return true
        }

        return false
    }

    private data class ScriptBreakdown(
        val latin: Int,
        val arabicUrdu: Int,
        val devanagari: Int,
        val tamil: Int,
        val bengali: Int,
        val telugu: Int,
        val malayalam: Int,
        val kannada: Int,
        val gujarati: Int,
        val otherLetters: Int
    ) {
        val nonLatin: Int
            get() = arabicUrdu + devanagari + tamil + bengali + telugu + malayalam + kannada + gujarati + otherLetters
        val totalLetters: Int
            get() = latin + nonLatin
    }

    private fun analyzeUnicodeScripts(text: String): ScriptBreakdown {
        var latin = 0
        var arabicUrdu = 0
        var devanagari = 0
        var tamil = 0
        var bengali = 0
        var telugu = 0
        var malayalam = 0
        var kannada = 0
        var gujarati = 0
        var other = 0

        for (ch in text) {
            if (!Character.isLetter(ch)) continue
            when (Character.UnicodeBlock.of(ch)) {
                Character.UnicodeBlock.BASIC_LATIN,
                Character.UnicodeBlock.LATIN_1_SUPPLEMENT,
                Character.UnicodeBlock.LATIN_EXTENDED_A,
                Character.UnicodeBlock.LATIN_EXTENDED_B -> latin++

                Character.UnicodeBlock.ARABIC,
                Character.UnicodeBlock.ARABIC_SUPPLEMENT,
                Character.UnicodeBlock.ARABIC_EXTENDED_A,
                Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A,
                Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B -> arabicUrdu++

                Character.UnicodeBlock.DEVANAGARI,
                Character.UnicodeBlock.DEVANAGARI_EXTENDED -> devanagari++

                Character.UnicodeBlock.TAMIL -> tamil++
                Character.UnicodeBlock.BENGALI -> bengali++
                Character.UnicodeBlock.TELUGU -> telugu++
                Character.UnicodeBlock.MALAYALAM -> malayalam++
                Character.UnicodeBlock.KANNADA -> kannada++
                Character.UnicodeBlock.GUJARATI -> gujarati++
                else -> other++
            }
        }

        return ScriptBreakdown(
            latin = latin,
            arabicUrdu = arabicUrdu,
            devanagari = devanagari,
            tamil = tamil,
            bengali = bengali,
            telugu = telugu,
            malayalam = malayalam,
            kannada = kannada,
            gujarati = gujarati,
            otherLetters = other
        )
    }
}
