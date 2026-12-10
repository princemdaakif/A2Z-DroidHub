package com.example.feature.tools.screentranslate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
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
        pillLabel = "Auto OCR",
        displayTitle = "Auto (ML Kit + Installed OCR Packs)",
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
    val missingOcrPackLabel: String? = null
)

/**
 * Manages downloadable `tessdata_fast` `.traineddata` packs in `File(context.filesDir, "tessdata/")`
 * and executes multi-script Image OCR combining:
 * 1) ML Kit Text Recognition v2 (Latin + Devanagari)
 * 2) On-device Tesseract4Android (`TessBaseAPI`) for Arabic, Urdu, Tamil, Bengali, Telugu, Malayalam, Kannada, Gujarati, etc.
 */
object ScreenTranslateOcrManager {

    private const val TESSDATA_FAST_BASE_URL =
        "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main"
    private const val MIN_VALID_TRAINEDDATA_BYTES = 50_000L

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

    /**
     * Maps a 2-letter translation language code (e.g., "ur", "ar", "ta") to the corresponding
     * Tesseract `.traineddata` code(s) so downloading a language pack can auto-fetch its OCR pack.
     */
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
     * Downloads a `tessdata_fast` `.traineddata` model on demand into `File(context.filesDir, "tessdata/")`.
     */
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
            runCatching { tempFile.delete() }
            Result.failure(t)
        } finally {
            _downloadingTessPacksFlow.value = _downloadingTessPacksFlow.value - cleanCode
        }
    }

    /**
     * Downloads multiple `tessdata_fast` packs sequentially (e.g., `urd` + `ara` + `tam`).
     */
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

    /**
     * Runs multi-script OCR on [croppedBitmap] (which was cropped from `safeContentRect` at `(cropLeft, cropTop)`):
     * 1) Runs ML Kit Latin & Devanagari when appropriate (`AUTO`, `ENGLISH`, `HINDI`).
     * 2) Runs Tesseract4Android (`TessBaseAPI`) for Arabic, Urdu, Tamil, Bengali, Telugu, Malayalam, Kannada, Gujarati
     *    (or whenever ML Kit finds no substantial text inside an image).
     * 3) Returns detected blocks mapped back to full-screen coordinates + any missing OCR pack hint if a non-Latin
     *    pack is needed but not yet downloaded.
     */
    suspend fun runMultiScriptImageOcr(
        context: Context,
        croppedBitmap: Bitmap,
        cropLeft: Int,
        cropTop: Int,
        safeContentRect: Rect,
        ocrScript: OcrSourceScript,
        sourceLang: String
    ): MultiScriptOcrResult = withContext(Dispatchers.Default) {
        val installedTess = refreshInstalledTessPacks(context)
        val effectiveScript = resolveEffectiveOcrScript(ocrScript, sourceLang)

        val collected = mutableListOf<CapturedScreenTextBlock>()

        // 1. Fast ML Kit path for AUTO, ENGLISH, or HINDI
        val shouldRunMlKit = effectiveScript == OcrSourceScript.AUTO ||
            effectiveScript == OcrSourceScript.ENGLISH ||
            effectiveScript == OcrSourceScript.HINDI

        if (shouldRunMlKit) {
            val image = InputImage.fromBitmap(croppedBitmap, 0)
            if (effectiveScript != OcrSourceScript.HINDI) {
                val latinBlocks = runMlKitLatinOcr(image, cropLeft, cropTop, safeContentRect)
                collected += latinBlocks
            }
            if (effectiveScript == OcrSourceScript.AUTO || effectiveScript == OcrSourceScript.HINDI) {
                val devBlocks = runMlKitDevanagariOcr(image, cropLeft, cropTop, safeContentRect)
                collected.addAll(devBlocks.filter { cand ->
                    collected.none { computeIoU(it.boundsInScreen, cand.boundsInScreen) > 0.45f }
                })
            }
        }

        // 2. Determine whether to run Tesseract4Android
        val desiredTessCodes: List<String> = when (effectiveScript) {
            OcrSourceScript.AUTO -> {
                // Priority order for non-Latin scripts in Auto mode
                listOf("urd", "ara", "tam", "ben", "tel", "mal", "kan", "guj", "hin", "eng")
                    .filter { it in installedTess }
                    .take(3)
            }
            else -> effectiveScript.requiredTessCodes
        }

        val availableTessCodes = desiredTessCodes.filter { it in installedTess }
        val shouldRunTesseract = when {
            effectiveScript != OcrSourceScript.AUTO &&
                effectiveScript != OcrSourceScript.ENGLISH -> true
            // In AUTO mode, if non-Latin tessdata packs (urd/ara/tam/etc.) are installed AND ML Kit found < 2 blocks
            // (or even if ML Kit found 1-2 short labels inside an Arabic/Urdu/Tamil image), run Tesseract!
            availableTessCodes.any { it != "eng" && it != "hin" } && collected.size < 4 -> true
            collected.isEmpty() && availableTessCodes.isNotEmpty() -> true
            else -> false
        }

        if (shouldRunTesseract && availableTessCodes.isNotEmpty()) {
            val tessBlocks = runTesseractOcr(
                context = context,
                croppedBitmap = croppedBitmap,
                tessLangSpec = availableTessCodes.joinToString("+"),
                cropLeft = cropLeft,
                cropTop = cropTop,
                safeContentRect = safeContentRect
            )
            for (cand in tessBlocks) {
                val overlapsExisting = collected.any { existing ->
                    computeIoU(existing.boundsInScreen, cand.boundsInScreen) > 0.45f
                }
                if (!overlapsExisting) {
                    collected += cand
                }
            }
        }

        // 3. Check if no text was found and relevant OCR packs are missing
        if (collected.isEmpty()) {
            val missingCodes = when {
                effectiveScript != OcrSourceScript.AUTO && availableTessCodes.isEmpty() ->
                    effectiveScript.requiredTessCodes
                effectiveScript == OcrSourceScript.AUTO &&
                    installedTess.intersect(setOf("urd", "ara", "tam")).isEmpty() ->
                    listOf("urd", "ara", "tam")
                else -> emptyList()
            }
            if (missingCodes.isNotEmpty()) {
                val label = when (effectiveScript) {
                    OcrSourceScript.ARABIC_URDU -> "Download Arabic/Urdu OCR pack (~2.8 MB)"
                    OcrSourceScript.TAMIL -> "Download Tamil OCR pack (~1.8 MB)"
                    OcrSourceScript.AUTO -> "Add Urdu/Arabic/Tamil OCR pack for photo text"
                    else -> "Download ${effectiveScript.pillLabel} OCR pack"
                }
                return@withContext MultiScriptOcrResult(
                    blocks = emptyList(),
                    missingOcrPackCodes = missingCodes,
                    missingOcrPackLabel = label
                )
            }
        }

        MultiScriptOcrResult(
            blocks = collected
                .sortedWith(compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }.thenBy { it.boundsInScreen.left })
                .take(45)
        )
    }

    private fun resolveEffectiveOcrScript(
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
        safeContentRect: Rect
    ): List<CapturedScreenTextBlock> = suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                recognizer.close()
                val list = mutableListOf<CapturedScreenTextBlock>()
                for (tb in visionText.textBlocks) {
                    // Use lines or compact paragraphs so multi-line image captions align accurately
                    val lines = tb.lines
                    if (lines.size > 4) {
                        for (line in lines) {
                            val localBox = line.boundingBox ?: continue
                            val txt = line.text.trim().replace(Regex("\\s+"), " ")
                            if (txt.length >= 2 && hasMeaningfulLetters(txt)) {
                                val screenBox = Rect(
                                    localBox.left + cropLeft,
                                    localBox.top + cropTop,
                                    localBox.right + cropLeft,
                                    localBox.bottom + cropTop
                                )
                                if (safeContentRect.contains(screenBox)) {
                                    list += CapturedScreenTextBlock(originalText = txt, boundsInScreen = screenBox)
                                }
                            }
                        }
                    } else {
                        val localBox = tb.boundingBox ?: continue
                        val txt = tb.text.trim().replace(Regex("\\s+"), " ")
                        if (txt.length >= 2 && hasMeaningfulLetters(txt)) {
                            val screenBox = Rect(
                                localBox.left + cropLeft,
                                localBox.top + cropTop,
                                localBox.right + cropLeft,
                                localBox.bottom + cropTop
                            )
                            if (safeContentRect.contains(screenBox)) {
                                list += CapturedScreenTextBlock(originalText = txt, boundsInScreen = screenBox)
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
        safeContentRect: Rect
    ): List<CapturedScreenTextBlock> = suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                recognizer.close()
                val list = visionText.textBlocks.mapNotNull { tb ->
                    val localBox = tb.boundingBox ?: return@mapNotNull null
                    val txt = tb.text.trim().replace(Regex("\\s+"), " ")
                    if (txt.length >= 2 && hasMeaningfulLetters(txt)) {
                        val screenBox = Rect(
                            localBox.left + cropLeft,
                            localBox.top + cropTop,
                            localBox.right + cropLeft,
                            localBox.bottom + cropTop
                        )
                        if (safeContentRect.contains(screenBox)) {
                            CapturedScreenTextBlock(originalText = txt, boundsInScreen = screenBox)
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

    /**
     * Runs on-device Tesseract4Android (`TessBaseAPI`) with high-contrast preprocessing
     * and extracts line/paragraph bounding boxes using `ResultIterator`.
     */
    private suspend fun runTesseractOcr(
        context: Context,
        croppedBitmap: Bitmap,
        tessLangSpec: String,
        cropLeft: Int,
        cropTop: Int,
        safeContentRect: Rect
    ): List<CapturedScreenTextBlock> = tessMutex.withLock {
        withContext(Dispatchers.Default) {
            var processedBitmap: Bitmap? = null
            val tess = TessBaseAPI()
            try {
                getTessDataDir(context)
                val initialized = runCatching {
                    tess.init(context.filesDir.absolutePath, tessLangSpec)
                }.getOrDefault(false)
                if (!initialized) return@withContext emptyList()

                val (preBmp, scaleFactor) = preprocessBitmapForTesseract(croppedBitmap)
                processedBitmap = preBmp

                tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
                tess.setImage(preBmp)

                // Calling utF8Text executes the LSTM recognition pass and populates resultIterator
                val recognizedFull = runCatching { tess.utF8Text }.getOrNull().orEmpty()
                if (recognizedFull.isBlank()) return@withContext emptyList()

                val rawLineBlocks = mutableListOf<CapturedScreenTextBlock>()
                val iterator = runCatching { tess.resultIterator }.getOrNull()
                if (iterator != null) {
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
                                confidence >= 28f &&
                                scaledRect != null &&
                                !scaledRect.isEmpty &&
                                hasMeaningfulLetters(lineText)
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
                                if (screenRect.width() >= 24 && screenRect.height() >= 12) {
                                    rawLineBlocks += CapturedScreenTextBlock(
                                        originalText = lineText,
                                        boundsInScreen = screenRect
                                    )
                                }
                            }
                        } while (runCatching { iterator.next(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE) }.getOrDefault(false))
                    } finally {
                        runCatching { iterator.delete() }
                    }
                }

                mergeAdjacentOcrLinesIntoParagraphs(rawLineBlocks)
            } catch (_: Throwable) {
                emptyList()
            } finally {
                runCatching { tess.stop() }
                runCatching { tess.recycle() }
                runCatching {
                    if (processedBitmap != null && processedBitmap !== croppedBitmap) {
                        processedBitmap.recycle()
                    }
                }
            }
        }
    }

    /**
     * Preprocesses the cropped image for Tesseract LSTM recognition:
     * - Gently upscales small images so Arabic/Urdu/Tamil diacritics and ligatures are crisp.
     * - Enhances contrast in grayscale.
     */
    private fun preprocessBitmapForTesseract(source: Bitmap): Pair<Bitmap, Float> {
        val scaleFactor = when {
            source.width < 720 -> 1.5f
            source.width < 960 -> 1.25f
            else -> 1.0f
        }
        val targetW = (source.width * scaleFactor).toInt().coerceAtLeast(1)
        val targetH = (source.height * scaleFactor).toInt().coerceAtLeast(1)

        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Contrast-boosted grayscale matrix (1.35x contrast boost)
        val contrast = 1.35f
        val translate = (-0.5f * contrast + 0.5f) * 255f
        val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        grayMatrix.postConcat(contrastMatrix)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(grayMatrix)
        }
        val dstRect = Rect(0, 0, targetW, targetH)
        canvas.drawBitmap(source, null, dstRect, paint)
        return out to scaleFactor
    }

    /**
     * Groups vertically adjacent OCR lines that form a single multi-line caption inside an image/meme
     * so translation engines translate full sentences rather than fragmented half-lines.
     */
    private fun mergeAdjacentOcrLinesIntoParagraphs(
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
            val lineH = max(curBox.height(), nextBox.height()).coerceAtLeast(16)
            val verticalGap = nextBox.top - curBox.bottom
            val horizOverlap = min(curBox.right, nextBox.right) - max(curBox.left, nextBox.left)
            val minWidth = min(curBox.width(), nextBox.width()).coerceAtLeast(1)

            val shouldCombine = verticalGap in -(lineH / 2)..(lineH * 3 / 4) &&
                (horizOverlap > minWidth * 0.35f || abs(curBox.centerX() - nextBox.centerX()) < lineH * 2) &&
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
                    boundsInScreen = combinedRect
                )
            } else {
                merged += current
                current = next
            }
        }
        merged += current
        return merged
    }

    /**
     * Computes Intersection-over-Union (IoU) between two screen rectangles.
     */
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
     * Rejects pure timestamps/clock strings like "Today, 6:44 am", "Yesterday, 11:20 PM", "10:45 am".
     */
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

    /**
     * Detects whether [text] is ALREADY written in [targetLang] using Unicode script inspection
     * and on-device ML Kit Language ID, so we never cover text that is already in the user's target language.
     */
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

        // 1. Direct non-Latin target script match (e.g. Target is Hindi and text is already Devanagari)
        when (tgt) {
            "hi", "mr", "ne", "sa" -> if (scriptCounts.devanagari >= totalLetters * 0.65f) return true
            "ta" -> if (scriptCounts.tamil >= totalLetters * 0.65f) return true
            "bn", "as" -> if (scriptCounts.bengali >= totalLetters * 0.65f) return true
            "te" -> if (scriptCounts.telugu >= totalLetters * 0.65f) return true
            "ml" -> if (scriptCounts.malayalam >= totalLetters * 0.65f) return true
            "kn" -> if (scriptCounts.kannada >= totalLetters * 0.65f) return true
            "gu" -> if (scriptCounts.gujarati >= totalLetters * 0.65f) return true
        }

        // 2. If Target is English ("en"):
        if (tgt == "en") {
            // If the text has Arabic/Urdu, Tamil, Devanagari, etc., it is definitely NOT English -> must translate!
            if (scriptCounts.nonLatin > 0 && scriptCounts.latin < totalLetters * 0.5f) {
                return false
            }
            // If text is 100% pure ASCII/Latin characters (no non-English diacritics):
            if (scriptCounts.latin == totalLetters) {
                val detected = ScreenTranslateEngine.identifyLanguageOnDeviceRaw(trimmed)
                // ML Kit returns "en" for English phrases, or "und" for short proper nouns / UI chrome like
                // "Rafeeque Uncle", "Reply", "Forward", "Online". Both should be skipped when target is English!
                if (detected == "en" || detected == "und") {
                    return true
                }
            }
        }

        // 3. General ML Kit Language ID check for all languages (including "ur", "ar", "es", "fr", etc.)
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
