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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
    val ocrErrorStatus: String? = null,
    val detectedLangCode: String? = null
)

data class FocusedResizeSpec(
    val targetWidth: Int,
    val targetHeight: Int,
    val scaleFactor: Float
)

/**
 * Manages downloadable `tessdata_fast` `.traineddata` packs in `File(context.filesDir, "tessdata/")`
 * and executes fast brightness-guided multi-script Image OCR combining:
 * 1) Parallel ML Kit Text Recognition v2 (Latin + Devanagari)
 * 2) On-device Tesseract4Android (`TessBaseAPI`) with brightness-guided single-pass `PSM_AUTO`
 *    (inverted dark posters vs contrast-stretched light posters, max dimension <= 1000px).
 */
object ScreenTranslateOcrManager {

    private const val TAG = "ScreenTranslateOCR"
    private const val TESSDATA_FAST_BASE_URL =
        "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main"
    internal const val MIN_VALID_TRAINEDDATA_BYTES = 200_000L
    internal const val MIN_TESS_CONFIDENCE = 25f
    private const val MAX_OCR_DIMENSION_PX = 1000
    private const val TINY_CROP_THRESHOLD_PX = 450
    private const val TINY_CROP_TARGET_WIDTH_PX = 700
    private const val DARK_BG_LUMINANCE_THRESHOLD = 130f

    val CORE_AUTO_TESS_PACKS = listOf("tam", "hin", "urd", "ara", "eng")

    private val tessMutex = Mutex()
    private val preDownloadMutex = Mutex()
    @Volatile private var corePacksPreloadAttempted = false

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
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
        val partFile = File(destDir, "$cleanCode.traineddata.part")
        if (partFile.exists()) {
            runCatching { partFile.delete() }
        }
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
                    FileOutputStream(partFile).use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
            }

            if (!partFile.exists() || partFile.length() < MIN_VALID_TRAINEDDATA_BYTES) {
                runCatching { partFile.delete() }
                return@withContext Result.failure(
                    IllegalStateException("Downloaded OCR model for $cleanCode was incomplete")
                )
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }

            refreshInstalledTessPacks(context)
            Result.success(Unit)
        } catch (t: Throwable) {
            if (com.example.BuildConfig.DEBUG) Log.w(TAG, "Failed downloading $cleanCode.traineddata", t)
            runCatching { partFile.delete() }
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

    /**
     * Quietly pre-downloads compact core `tessdata_fast` packs (`tam`, `hin`, `urd`, `ara`, `eng`)
     * in the background when internet is available so zero-tap Auto script detection works instantly.
     */
    suspend fun preDownloadCoreTessPacks(context: Context, forceRetry: Boolean = false) = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable(context)) return@withContext
        preDownloadMutex.withLock {
            if (corePacksPreloadAttempted && !forceRetry) {
                val installed = refreshInstalledTessPacks(context)
                if (CORE_AUTO_TESS_PACKS.all { it in installed }) return@withLock
            }
            corePacksPreloadAttempted = true
            val installed = refreshInstalledTessPacks(context)
            val missing = CORE_AUTO_TESS_PACKS.filterNot { it in installed }
            if (missing.isEmpty()) return@withLock
            for (code in missing) {
                runCatching { downloadTessPack(context, code) }
            }
        }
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

    /**
     * Computes optimal OCR dimensions:
     * - Downscales large posters/crops so `max(width, height) <= 1000px` (eliminates multi-MP CPU hangs).
     * - ONLY upscales tiny crops (`width < 450px`) to `~700px` wide (still clamped so max dimension <= 1000px).
     */
    fun computeFocusedCropResizeDimensions(
        width: Int,
        height: Int
    ): FocusedResizeSpec {
        if (width <= 0 || height <= 0) {
            return FocusedResizeSpec(targetWidth = 1, targetHeight = 1, scaleFactor = 1.0f)
        }
        val maxDim = max(width, height)
        val scale = when {
            maxDim > MAX_OCR_DIMENSION_PX -> MAX_OCR_DIMENSION_PX.toFloat() / maxDim.toFloat()
            width < TINY_CROP_THRESHOLD_PX -> {
                val upScale = TINY_CROP_TARGET_WIDTH_PX.toFloat() / width.toFloat()
                val cappedScale = MAX_OCR_DIMENSION_PX.toFloat() / maxDim.toFloat()
                min(upScale, cappedScale)
            }
            else -> 1.0f
        }
        val targetW = (width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (height * scale).roundToInt().coerceAtLeast(1)
        return FocusedResizeSpec(
            targetWidth = targetW,
            targetHeight = targetH,
            scaleFactor = scale
        )
    }

    fun computeSafeUpscaleFactor(
        width: Int,
        height: Int,
        isFocusedCrop: Boolean = true
    ): Float {
        return computeFocusedCropResizeDimensions(width, height).scaleFactor
    }

    /**
     * Runs fast zero-tap multi-script OCR on [croppedBitmap]:
     * 1) Optimizes dimensions (`<450px` tiny crops -> `~700px` wide; large posters downscaled `maxDim <= 1000px`, `ARGB_8888`).
     * 2) Runs ML Kit Latin + Devanagari in parallel (~150ms) when in Auto/English/Hindi mode.
     * 3) Whenever ML Kit returns empty/numbers/non-native noise (or non-Latin script is expected),
     *    runs fast brightness-guided single-pass Tesseract (`PSM_AUTO`, opposite polarity only if `< 3` readable chars)
     *    using [pageScriptHint] or downloaded `tessdata` scripts and selects the highest-confidence valid result.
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

        val resizeSpec = computeFocusedCropResizeDimensions(croppedBitmap.width, croppedBitmap.height)
        var ownedWorkingBitmap: Bitmap? = null
        val workingBitmap: Bitmap = if (abs(resizeSpec.scaleFactor - 1.0f) > 0.02f || croppedBitmap.config != Bitmap.Config.ARGB_8888) {
            val scaled = if (resizeSpec.targetWidth != croppedBitmap.width || resizeSpec.targetHeight != croppedBitmap.height) {
                Bitmap.createScaledBitmap(croppedBitmap, resizeSpec.targetWidth, resizeSpec.targetHeight, true)
            } else {
                croppedBitmap
            }
            val argb = if (scaled.config == Bitmap.Config.ARGB_8888 && scaled !== croppedBitmap) {
                scaled
            } else {
                scaled.copy(Bitmap.Config.ARGB_8888, false).also {
                    if (scaled !== croppedBitmap && !scaled.isRecycled) scaled.recycle()
                }
            }
            ownedWorkingBitmap = argb
            argb
        } else {
            croppedBitmap
        }
        val workingScale = resizeSpec.scaleFactor

        try {
            val mlKitBlocks = mutableListOf<CapturedScreenTextBlock>()

            // 1. Run ML Kit Latin + Devanagari in parallel (~150ms)
            val shouldRunMlKit = effectiveScript == OcrSourceScript.AUTO ||
                effectiveScript == OcrSourceScript.ENGLISH ||
                effectiveScript == OcrSourceScript.HINDI

            if (shouldRunMlKit) {
                val image = InputImage.fromBitmap(workingBitmap, 0)
                coroutineScope {
                    val latinDeferred = if (effectiveScript != OcrSourceScript.HINDI) {
                        async { runMlKitLatinOcr(image, cropLeft, cropTop, safeContentRect, workingScale) }
                    } else null
                    val devanagariDeferred = if (effectiveScript == OcrSourceScript.AUTO || effectiveScript == OcrSourceScript.HINDI) {
                        async { runMlKitDevanagariOcr(image, cropLeft, cropTop, safeContentRect, workingScale) }
                    } else null

                    latinDeferred?.await()?.let { mlKitBlocks += it }
                    devanagariDeferred?.await()?.let { devBlocks ->
                        mergeBlocksPreferHigherConfidence(mlKitBlocks, devBlocks)
                    }
                }
            }

            val mlKitReadableChars = countReadableChars(mlKitBlocks)
            val mlKitNonEnglishLines = countNonEnglishLines(mlKitBlocks)
            val mlKitHasStrongNonLatin = mlKitBlocks.any { analyzeUnicodeScripts(it.originalText).nonLatin >= 3 }

            // 2. If a specific non-Latin script was detected or chosen and its tessdata pack is missing,
            //    download the compact tessdata_fast file (.part -> atomic rename, >200KB) on demand when online.
            var ocrErrorStatus: String? = null
            if (effectiveScript != OcrSourceScript.AUTO && effectiveScript != OcrSourceScript.ENGLISH) {
                val neededCodes = effectiveScript.requiredTessCodes
                val hasRequiredPack = neededCodes.any { it in installedTess }
                if (!hasRequiredPack && neededCodes.isNotEmpty()) {
                    if (isNetworkAvailable(context)) {
                        onStageStatus?.invoke("Downloading ${effectiveScript.pillLabel} OCR…")
                        val dlResult = downloadTessPacksBatch(context, neededCodes)
                        installedTess = refreshInstalledTessPacks(context)
                        if (dlResult.isFailure && neededCodes.none { it in installedTess }) {
                            ocrErrorStatus = "Downloading ${effectiveScript.pillLabel} OCR failed — check internet"
                        }
                    } else {
                        ocrErrorStatus = "Downloading ${effectiveScript.pillLabel} OCR failed — check internet"
                    }
                }
            }

            // 3. Determine whether Tesseract needs to run (empty/garbage/numbers from ML Kit, or non-Latin poster script)
            val needsTesseract = when {
                effectiveScript != OcrSourceScript.AUTO && effectiveScript != OcrSourceScript.ENGLISH ->
                    !(effectiveScript == OcrSourceScript.HINDI && mlKitHasStrongNonLatin && mlKitReadableChars >= 6)
                effectiveScript == OcrSourceScript.ENGLISH ->
                    mlKitReadableChars < 4
                else ->
                    !mlKitHasStrongNonLatin && (mlKitReadableChars < 6 || mlKitNonEnglishLines < 2)
            }

            val tessSpecsToRun: List<String> = if (!needsTesseract) {
                emptyList()
            } else {
                when {
                    effectiveScript != OcrSourceScript.AUTO && effectiveScript != OcrSourceScript.ENGLISH ->
                        listOfNotNull(buildTessInitLangSpec(effectiveScript.requiredTessCodes, installedTess))
                    effectiveScript == OcrSourceScript.ENGLISH ->
                        listOfNotNull(buildTessInitLangSpec(listOf("eng"), installedTess))
                    else -> buildAutoTessLangSpecs(installedTess)
                }
            }

            val collected = mlKitBlocks.toMutableList()
            var detectedLangCode: String? = if (mlKitHasStrongNonLatin) {
                detectScriptHintFromPageTexts(mlKitBlocks.map { it.originalText }, "auto")?.languageCodeHint()
            } else null

            if (tessSpecsToRun.isNotEmpty()) {
                val statusLabel = if (effectiveScript != OcrSourceScript.AUTO) {
                    "Reading ${effectiveScript.pillLabel}…"
                } else {
                    "Detecting script…"
                }
                onStageStatus?.invoke(statusLabel)

                val prepared = prepareBrightnessGuidedBitmaps(
                    source = workingBitmap,
                    totalScaleFactor = workingScale
                )
                try {
                    var bestTessBlocks: List<CapturedScreenTextBlock> = emptyList()
                    var bestTessScore = -1f
                    var bestTessSpec: String? = null

                    for (langSpec in tessSpecsToRun) {
                        val passResult = runTesseractBrightnessGuided(
                            context = context,
                            prepared = prepared,
                            tessLangSpec = langSpec,
                            cropLeft = cropLeft,
                            cropTop = cropTop,
                            safeContentRect = safeContentRect
                        )
                        if (passResult.errorMessage != null && ocrErrorStatus == null) {
                            ocrErrorStatus = passResult.errorMessage
                        }
                        if (passResult.blocks.isNotEmpty()) {
                            val score = scoreOcrCandidateResult(passResult.blocks, langSpec)
                            if (score > bestTessScore) {
                                bestTessScore = score
                                bestTessBlocks = passResult.blocks
                                bestTessSpec = langSpec
                            }
                            // Stop scanning extra scripts early if a strong, high-confidence match was found
                            val avgConf = passResult.blocks.map { it.confidence }.average().toFloat()
                            val readableChars = countReadableChars(passResult.blocks)
                            val hasNonLatinMatch = passResult.blocks.any { analyzeUnicodeScripts(it.originalText).nonLatin >= 3 }
                            if (hasNonLatinMatch && avgConf >= 72f && readableChars >= 8) {
                                break
                            }
                        }
                    }

                    if (bestTessBlocks.isNotEmpty()) {
                        val tessChars = countReadableChars(bestTessBlocks)
                        val tessHasNonLatin = bestTessBlocks.any { analyzeUnicodeScripts(it.originalText).nonLatin >= 2 }
                        if (collected.isEmpty() || tessHasNonLatin || tessChars > mlKitReadableChars) {
                            mergeBlocksPreferHigherConfidence(collected, bestTessBlocks)
                            if (detectedLangCode == null && bestTessSpec != null) {
                                detectedLangCode = langCodeFromTessSpec(bestTessSpec, bestTessBlocks)
                            }
                        }
                    }
                } finally {
                    prepared.recycleAll(exclude = workingBitmap)
                }
            }

            if (detectedLangCode == null && collected.isNotEmpty()) {
                val hint = detectScriptHintFromPageTexts(collected.map { it.originalText }, "auto")
                detectedLangCode = hint?.languageCodeHint()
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
                        ocrErrorStatus = ocrErrorStatus,
                        detectedLangCode = detectedLangCode
                    )
                }
            }

            MultiScriptOcrResult(
                blocks = collected
                    .sortedWith(compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }.thenBy { it.boundsInScreen.left })
                    .take(45),
                detectedContextScript = pageScriptHint,
                ocrErrorStatus = ocrErrorStatus,
                detectedLangCode = detectedLangCode
            )
        } finally {
            runCatching {
                if (ownedWorkingBitmap != null && ownedWorkingBitmap !== croppedBitmap && !ownedWorkingBitmap!!.isRecycled) {
                    ownedWorkingBitmap!!.recycle()
                }
            }
        }
    }

    private fun countReadableChars(blocks: List<CapturedScreenTextBlock>): Int {
        var count = 0
        for (block in blocks) {
            for (ch in block.originalText) {
                if (Character.isLetter(ch)) count++
            }
        }
        return count
    }

    private fun scoreOcrCandidateResult(blocks: List<CapturedScreenTextBlock>, tessLangSpec: String): Float {
        if (blocks.isEmpty()) return 0f
        val avgConf = blocks.map { it.confidence }.average().toFloat()
        val readableLetters = countReadableChars(blocks)
        val nonLatinBonus = if (blocks.any { analyzeUnicodeScripts(it.originalText).nonLatin >= 3 } && !tessLangSpec.startsWith("eng")) {
            25f
        } else {
            0f
        }
        return avgConf + nonLatinBonus + min(readableLetters, 40) * 0.6f
    }

    private fun langCodeFromTessSpec(tessLangSpec: String, blocks: List<CapturedScreenTextBlock>): String? {
        val sampleText = blocks.joinToString(" ") { it.originalText }
        val scriptHint = detectScriptHintFromPageTexts(listOf(sampleText), "auto")
        if (scriptHint != null) return scriptHint.languageCodeHint()
        val primary = tessLangSpec.substringBefore('+').lowercase()
        return when (primary) {
            "tam" -> "ta"
            "hin" -> "hi"
            "urd" -> "ur"
            "ara" -> "ar"
            "ben" -> "bn"
            "tel" -> "te"
            "mal" -> "ml"
            "kan" -> "kn"
            "guj" -> "gu"
            "eng" -> "en"
            else -> null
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

    private class BrightnessGuidedBitmaps(
        val lightContrastBitmap: Bitmap,
        val invertedOtsuBitmap: Bitmap,
        val scaleFactor: Float,
        val meanLuminance: Float
    ) {
        fun recycleAll(exclude: Bitmap? = null) {
            runCatching {
                if (lightContrastBitmap !== exclude && !lightContrastBitmap.isRecycled) lightContrastBitmap.recycle()
            }
            runCatching {
                if (invertedOtsuBitmap !== exclude && !invertedOtsuBitmap.isRecycled) invertedOtsuBitmap.recycle()
            }
        }
    }

    private data class TesseractPassOutcome(
        val blocks: List<CapturedScreenTextBlock>,
        val errorMessage: String? = null
    )

    /**
     * Fast O(W*H) brightness-guided preprocessing (zero expensive nested kernel loops):
     * - Samples mean luminance across the resized bitmap (`maxDim <= 1000px`).
     * - **Light bitmap:** linear contrast stretch (`2%..98%`) keeping dark text black on white.
     * - **Dark bitmap:** bright-foreground extraction (`max(lum, maxCh * 0.88)`) inverted + Otsu binarized
     *   (`255 - gray`) so white/gold/cyan headlines on black/dark social posters become crisp black text on pure white.
     */
    private fun prepareBrightnessGuidedBitmaps(
        source: Bitmap,
        totalScaleFactor: Float
    ): BrightnessGuidedBitmaps {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val total = w * h

        val argbSource = if (source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val pixels = IntArray(total)
        argbSource.getPixels(pixels, 0, w, 0, 0, w, h)
        if (argbSource !== source && !argbSource.isRecycled) {
            argbSource.recycle()
        }

        val lumArr = IntArray(total)
        val invBrightArr = IntArray(total)
        val isFlowerColor = BooleanArray(total)
        val lumHist = IntArray(256)
        val invHist = IntArray(256)
        var lumSum = 0L
        var neutralLumSum = 0L
        var neutralCount = 0

        for (i in 0 until total) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val lum = ((299 * r + 587 * g + 114 * b) / 1000).coerceIn(0, 255)
            val maxCh = max(r, max(g, b))
            val flowerFlag = shouldSuppressVividFlowerColor(r, g, b)
            isFlowerColor[i] = flowerFlag

            if (!flowerFlag) {
                neutralLumSum += lum
                neutralCount++
            }
            lumArr[i] = lum
            lumSum += lum
        }

        val neutralBgLum = if (neutralCount > 0) {
            (neutralLumSum / neutralCount).toInt().coerceIn(0, 255)
        } else {
            (lumSum / total.coerceAtLeast(1)).toInt().coerceIn(0, 255)
        }

        for (i in 0 until total) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val lum = lumArr[i]
            val maxCh = max(r, max(g, b))

            // Neutralize vivid saturated petals/leaves toward surrounding neutral luminance so Tesseract ignores flowers
            val filteredLum = if (isFlowerColor[i]) {
                ((lum + neutralBgLum * 3) / 4).coerceIn(0, 255)
            } else {
                lum
            }
            lumArr[i] = filteredLum

            val bright = if (isFlowerColor[i] && maxCh < 215) {
                // Darken mid-bright red/green botanicals in the dark-poster channel unless ultra-bright gold/yellow headline
                min(filteredLum, neutralBgLum).coerceIn(0, 255)
            } else {
                max(lum, (maxCh * 88) / 100).coerceIn(0, 255)
            }
            val inv = 255 - bright

            invBrightArr[i] = inv
            lumHist[filteredLum]++
            invHist[inv]++
        }

        val meanLum = lumSum.toFloat() / total.coerceAtLeast(1)
        val (lowClipLight, highClipLight) = computePercentileBounds(lumHist, total, 0.02f, 0.98f)
        val spanLight = (highClipLight - lowClipLight).coerceAtLeast(24)

        val (lowClipInv, highClipInv) = computePercentileBounds(invHist, total, 0.02f, 0.98f)
        val spanInv = (highClipInv - lowClipInv).coerceAtLeast(24)
        val otsuThreshold = computeOtsuThreshold(invHist, total)

        val lightPixels = IntArray(total)
        val darkInvPixels = IntArray(total)

        for (i in 0 until total) {
            val gLight = (((lumArr[i] - lowClipLight) * 255) / spanLight).coerceIn(0, 255)
            lightPixels[i] = Color.rgb(gLight, gLight, gLight)

            val stretchedInv = (((invBrightArr[i] - lowClipInv) * 255) / spanInv).coerceIn(0, 255)
            val binVal = if (invBrightArr[i] <= otsuThreshold) {
                (stretchedInv * 35) / 100 // crisp black foreground strokes
            } else {
                255 // clean white paper background
            }
            darkInvPixels[i] = Color.rgb(binVal, binVal, binVal)
        }

        val lightBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(lightPixels, 0, w, 0, 0, w, h)
        }
        val invertedBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(darkInvPixels, 0, w, 0, 0, w, h)
        }

        return BrightnessGuidedBitmaps(
            lightContrastBitmap = lightBitmap,
            invertedOtsuBitmap = invertedBitmap,
            scaleFactor = totalScaleFactor,
            meanLuminance = meanLum
        )
    }

    private fun computeOtsuThreshold(hist: IntArray, total: Int): Int {
        if (total <= 0) return 128
        var sumAll = 0.0
        for (i in 0..255) {
            sumAll += i * hist[i].toDouble()
        }
        var sumB = 0.0
        var wB = 0
        var maxVar = -1.0
        var threshold = 128
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t * hist[t].toDouble()
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val betweenVar = wB.toDouble() * wF.toDouble() * (mB - mF) * (mB - mF)
            if (betweenVar > maxVar) {
                maxVar = betweenVar
                threshold = t
            }
        }
        return threshold.coerceIn(48, 210)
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
     * Runs ONE fast brightness-guided `PageSegMode.PSM_AUTO` pass (`meanLuminance < 130 -> inverted Otsu`,
     * `>= 130 -> light contrast`). Falls back to the opposite polarity ONLY if fewer than 3 readable chars
     * were found. Always cleans up `TessBaseAPI` in `finally`.
     */
    private suspend fun runTesseractBrightnessGuided(
        context: Context,
        prepared: BrightnessGuidedBitmaps,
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
                    if (com.example.BuildConfig.DEBUG) Log.w(TAG, "TessBaseAPI.init threw for $tessLangSpec at $dataPath", err)
                }.getOrDefault(false)

                if (!initialized) {
                    val primary = tessLangSpec.substringBefore('+').uppercase()
                    if (com.example.BuildConfig.DEBUG) Log.w(TAG, "TessBaseAPI.init returned false for $tessLangSpec at $dataPath")
                    return@withContext TesseractPassOutcome(
                        blocks = emptyList(),
                        errorMessage = "OCR init failed ($primary)"
                    )
                }

                val isDarkBackground = prepared.meanLuminance < DARK_BG_LUMINANCE_THRESHOLD
                val primaryBitmap = if (isDarkBackground) prepared.invertedOtsuBitmap else prepared.lightContrastBitmap
                val fallbackBitmap = if (isDarkBackground) prepared.lightContrastBitmap else prepared.invertedOtsuBitmap

                val primaryLines = executeSingleSegModePass(
                    tess = tess,
                    bitmap = primaryBitmap,
                    pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO,
                    scaleFactor = prepared.scaleFactor,
                    cropLeft = cropLeft,
                    cropTop = cropTop,
                    safeContentRect = safeContentRect
                )

                val selectedLines = if (countReadableChars(primaryLines) < 3) {
                    val fallbackLines = executeSingleSegModePass(
                        tess = tess,
                        bitmap = fallbackBitmap,
                        pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO,
                        scaleFactor = prepared.scaleFactor,
                        cropLeft = cropLeft,
                        cropTop = cropTop,
                        safeContentRect = safeContentRect
                    )
                    if (countReadableChars(fallbackLines) > countReadableChars(primaryLines)) fallbackLines else primaryLines
                } else {
                    primaryLines
                }

                val grouped = mergeAdjacentOcrLinesIntoParagraphs(selectedLines)
                TesseractPassOutcome(blocks = grouped)
            } catch (t: Throwable) {
                if (com.example.BuildConfig.DEBUG) Log.w(TAG, "Tesseract OCR failed for $tessLangSpec", t)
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

                val minAcceptedConfidence = if (hasRegionalUnicodeLetters(lineText)) {
                    MIN_TESS_CONFIDENCE
                } else {
                    34f
                }

                if (lineText.length >= 2 &&
                    confidence >= minAcceptedConfidence &&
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

    /**
     * Pure-Kotlin HSV check: vivid high-saturation botanical/decorative pixels (`saturation > 0.42f && value > 0.22f`)
     * that frequently cause floral borders/roses to confuse local OCR.
     */
    fun computeRgbSaturationAndValue(r: Int, g: Int, b: Int): Pair<Float, Float> {
        val rc = r.coerceIn(0, 255)
        val gc = g.coerceIn(0, 255)
        val bc = b.coerceIn(0, 255)
        val maxC = max(rc, max(gc, bc))
        val minC = min(rc, min(gc, bc))
        val v = maxC / 255f
        val s = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC.toFloat()
        return s to v
    }

    fun shouldSuppressVividFlowerColor(r: Int, g: Int, b: Int): Boolean {
        val (s, v) = computeRgbSaturationAndValue(r, g, b)
        return s > 0.42f && v > 0.22f
    }

    fun hasRegionalUnicodeLetters(text: String): Boolean {
        val breakdown = analyzeUnicodeScripts(text)
        return breakdown.nonLatin >= 2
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
