package com.example.feature.tools.screentranslate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Base64
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ScreenTranslateMode(
    val title: String,
    val subtitle: String,
    val shortBadge: String
) {
    AUTO(
        title = "Auto (Offline first, Online fallback)",
        subtitle = "Uses downloaded offline ML Kit packs instantly; falls back to online for other languages",
        shortBadge = "Auto"
    ),
    OFFLINE_ONLY(
        title = "Offline Only",
        subtitle = "100% on-device translation using downloaded ML Kit language models (zero data used)",
        shortBadge = "Offline"
    ),
    ONLINE_ONLY(
        title = "Online (All 100+ Languages)",
        subtitle = "Fast keyless cloud translation with zero pack downloads required",
        shortBadge = "Online"
    )
}

enum class OfflinePackState {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DOWNLOADED,
    ONLINE_ONLY
}

@Immutable
data class ScreenTranslateLanguage(
    val code: String,
    val name: String,
    val nativeName: String,
    val supportsOffline: Boolean,
    val isPinnedFavorite: Boolean = false,
    val regionGroup: String = "Global"
) {
    val displayLabel: String
        get() = if (nativeName.isNotBlank() && !nativeName.equals(name, ignoreCase = true)) {
            "$name ($nativeName)"
        } else {
            name
        }
}

enum class ScreenTranslateTriggerMode(
    val id: String,
    val title: String,
    val shortLabel: String,
    val subtitle: String
) {
    SELECT_AREA(
        id = "select_area",
        title = "Select Area (Recommended)",
        shortLabel = "Select Area",
        subtitle = "Opens an interactive crop box like Google Lens to translate only the selected message or poster"
    ),
    FULL_SCREEN(
        id = "full_screen",
        title = "Instant Full Screen",
        shortLabel = "Full Screen",
        subtitle = "Immediately scans and translates the entire active app screen"
    );

    companion object {
        fun fromId(id: String?): ScreenTranslateTriggerMode {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SELECT_AREA
        }
    }
}

@Immutable
data class ScreenTranslateSettings(
    val sourceLang: String = "auto",
    val targetLang: String = "hi",
    val mode: ScreenTranslateMode = ScreenTranslateMode.AUTO,
    val ocrSourceScript: OcrSourceScript = OcrSourceScript.AUTO,
    val defaultTriggerMode: ScreenTranslateTriggerMode = ScreenTranslateTriggerMode.SELECT_AREA,
    val floatingBubbleEnabled: Boolean = false,
    val wifiOnlyPackDownload: Boolean = false,
    val overlayOpacity: Float = 0.98f
)

@Immutable
data class LensAiSettings(
    val geminiApiKey: String = "",
    val ocrSpaceApiKey: String = ""
) {
    val hasGeminiKey: Boolean get() = geminiApiKey.trim().length >= 20
}

/**
 * Pure-Kotlin pixel rectangle so coordinate mappers and parsers can be unit-tested cleanly on JVM.
 */
data class ScreenRectInt(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

data class ParsedVisionBlock(
    val box: ScreenRectInt,
    val originalText: String,
    val translatedText: String = originalText
)

data class LensAiVisionParseResult(
    val sourceLangCode: String?,
    val blocks: List<ParsedVisionBlock>
)

data class LensAiVisionRunOutcome(
    val blocks: List<CapturedScreenTextBlock>,
    val detectedSourceLangCode: String?,
    val errorMessage: String? = null
)

data class OcrSpaceRunOutcome(
    val blocks: List<CapturedScreenTextBlock>,
    val errorMessage: String? = null
)

private val Context.screenTranslateVaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "a2z_screen_translate_vault"
)

/**
 * Shared singleton preferences, private key DataStore, and 3-tier Google Lens-grade engine
 * (Local A11y / Lens AI Gemini Vision / OCR.space Engine 3 + Offline ML Kit & Tess Fallback)
 * used by [ScreenTranslateScreen], [ScreenTranslateTileService], and [DroidHubAccessibilityService].
 */
object ScreenTranslateEngine {

    private val DS_GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
    private val DS_OCR_SPACE_KEY = stringPreferencesKey("ocr_space_api_key")
    private const val DEFAULT_OCR_SPACE_KEY = "helloworld"
    private const val GEMINI_FLASH_ENDPOINT =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
    private const val OCR_SPACE_ENDPOINT = "https://api.ocr.space/parse/image"
    private const val MAX_LENS_AI_DIM_PX = 1024
    private const val MAX_OCR_SPACE_DIM_PX = 1000
    private const val MAX_OCR_SPACE_BYTES = 800 * 1024

    private const val PREFS_NAME = "a2z_screen_translate_prefs"
    private const val KEY_SOURCE_LANG = "source_lang"
    private const val KEY_TARGET_LANG = "target_lang"
    private const val KEY_MODE = "translate_mode"
    private const val KEY_OCR_SOURCE_SCRIPT = "ocr_source_script"
    private const val KEY_DEFAULT_TRIGGER_MODE = "default_trigger_mode"
    private const val KEY_FLOATING_BUBBLE = "floating_bubble_enabled"
    private const val KEY_WIFI_ONLY_PACK = "wifi_only_pack_download"
    private const val KEY_OVERLAY_OPACITY = "overlay_opacity"

    val PINNED_FAVORITE_CODES = listOf("ta", "hi", "ur", "en")

    private val NATIVE_NAMES = mapOf(
        "ta" to ("Tamil" to "தமிழ்"),
        "hi" to ("Hindi" to "हिन्दी"),
        "ur" to ("Urdu" to "اردو"),
        "en" to ("English" to "English"),
        "bn" to ("Bengali" to "বাংলা"),
        "te" to ("Telugu" to "తెలుగు"),
        "mr" to ("Marathi" to "मराठी"),
        "gu" to ("Gujarati" to "ગુજરાતી"),
        "kn" to ("Kannada" to "ಕನ್ನಡ"),
        "ml" to ("Malayalam" to "മലയാളം"),
        "pa" to ("Punjabi" to "ਪੰਜਾਬੀ"),
        "or" to ("Odia" to "ଓଡ଼ିଆ"),
        "as" to ("Assamese" to "অসমীয়া"),
        "ne" to ("Nepali" to "नेपाली"),
        "si" to ("Sinhala" to "සිංහල"),
        "sa" to ("Sanskrit" to "संस्कृतम्"),
        "ar" to ("Arabic" to "العربية"),
        "fa" to ("Persian" to "فارسی"),
        "es" to ("Spanish" to "Español"),
        "fr" to ("French" to "Français"),
        "de" to ("German" to "Deutsch"),
        "ja" to ("Japanese" to "日本語"),
        "ko" to ("Korean" to "한국어"),
        "zh" to ("Chinese" to "中文"),
        "ru" to ("Russian" to "Русский"),
        "tr" to ("Turkish" to "Türkçe"),
        "id" to ("Indonesian" to "Bahasa Indonesia"),
        "ms" to ("Malay" to "Bahasa Melayu"),
        "pt" to ("Portuguese" to "Português"),
        "it" to ("Italian" to "Italiano"),
        "vi" to ("Vietnamese" to "Tiếng Việt"),
        "th" to ("Thai" to "ไทย"),
        "nl" to ("Dutch" to "Nederlands"),
        "pl" to ("Polish" to "Polski"),
        "uk" to ("Ukrainian" to "Українська"),
        "el" to ("Greek" to "Ελληνικά"),
        "he" to ("Hebrew" to "עברית"),
        "sv" to ("Swedish" to "Svenska"),
        "cs" to ("Czech" to "Čeština"),
        "ro" to ("Romanian" to "Română"),
        "hu" to ("Hungarian" to "Magyar"),
        "fi" to ("Finnish" to "Suomi"),
        "da" to ("Danish" to "Dansk"),
        "no" to ("Norwegian" to "Norsk"),
        "bg" to ("Bulgarian" to "Български"),
        "hr" to ("Croatian" to "Hrvatski"),
        "sk" to ("Slovak" to "Slovenčina"),
        "sl" to ("Slovenian" to "Slovenščina"),
        "lt" to ("Lithuanian" to "Lietuvių"),
        "lv" to ("Latvian" to "Latviešu"),
        "et" to ("Estonian" to "Eesti"),
        "tl" to ("Filipino / Tagalog" to "Filipino"),
        "sw" to ("Swahili" to "Kiswahili"),
        "af" to ("Afrikaans" to "Afrikaans"),
        "sq" to ("Albanian" to "Shqip"),
        "be" to ("Belarusian" to "Беларуская"),
        "ca" to ("Catalan" to "Català"),
        "cy" to ("Welsh" to "Cymraeg"),
        "eo" to ("Esperanto" to "Esperanto"),
        "ga" to ("Irish" to "Gaeilge"),
        "gl" to ("Galician" to "Galego"),
        "ht" to ("Haitian Creole" to "Kreyòl Ayisyen"),
        "is" to ("Icelandic" to "Íslenska"),
        "ka" to ("Georgian" to "ქართული"),
        "mk" to ("Macedonian" to "Македонски"),
        "mt" to ("Maltese" to "Malti")
    )

    private val EXTRA_ONLINE_LANGUAGES = listOf(
        ScreenTranslateLanguage("ml", "Malayalam", "മലയാളം", supportsOffline = false, regionGroup = "Indian"),
        ScreenTranslateLanguage("pa", "Punjabi", "ਪੰਜਾਬੀ", supportsOffline = false, regionGroup = "Indian"),
        ScreenTranslateLanguage("or", "Odia", "ଓଡ଼ିଆ", supportsOffline = false, regionGroup = "Indian"),
        ScreenTranslateLanguage("as", "Assamese", "অসমীয়া", supportsOffline = false, regionGroup = "Indian"),
        ScreenTranslateLanguage("ne", "Nepali", "नेपाली", supportsOffline = false, regionGroup = "Indian"),
        ScreenTranslateLanguage("si", "Sinhala", "සිංහල", supportsOffline = false, regionGroup = "Indian"),
        ScreenTranslateLanguage("sa", "Sanskrit", "संस्कृतम्", supportsOffline = false, regionGroup = "Indian"),
        ScreenTranslateLanguage("my", "Burmese", "မြန်မာ", supportsOffline = false, regionGroup = "Global"),
        ScreenTranslateLanguage("km", "Khmer", "ខ្មែរ", supportsOffline = false, regionGroup = "Global"),
        ScreenTranslateLanguage("uz", "Uzbek", "Oʻzbek", supportsOffline = false, regionGroup = "Global"),
        ScreenTranslateLanguage("kk", "Kazakh", "Қазақ", supportsOffline = false, regionGroup = "Global"),
        ScreenTranslateLanguage("az", "Azerbaijani", "Azərbaycan", supportsOffline = false, regionGroup = "Global"),
        ScreenTranslateLanguage("am", "Amharic", "አማርኛ", supportsOffline = false, regionGroup = "Global"),
        ScreenTranslateLanguage("sr", "Serbian", "Српски", supportsOffline = false, regionGroup = "Global")
    )

    private val INDIAN_LANGUAGE_CODES = setOf(
        "ta", "hi", "ur", "bn", "te", "mr", "gu", "kn", "ml", "pa", "or", "as", "ne", "si", "sa"
    )

    val allLanguages: List<ScreenTranslateLanguage> by lazy {
        val mlKitCodes = runCatching { TranslateLanguage.getAllLanguages() }.getOrDefault(
            listOf("en", "hi", "ta", "ur", "bn", "te", "mr", "gu", "kn", "ar", "es", "fr", "de", "ja", "ko", "zh", "ru", "tr", "id")
        )
        val offlineList = mlKitCodes.map { code ->
            val pair = NATIVE_NAMES[code]
            val locale = Locale(code)
            val enName = pair?.first ?: locale.getDisplayLanguage(Locale.ENGLISH).replaceFirstChar { it.uppercase() }
            val natName = pair?.second ?: locale.getDisplayLanguage(locale).replaceFirstChar { it.uppercase() }
            ScreenTranslateLanguage(
                code = code,
                name = enName,
                nativeName = natName,
                supportsOffline = true,
                isPinnedFavorite = code in PINNED_FAVORITE_CODES,
                regionGroup = if (code in INDIAN_LANGUAGE_CODES) "Indian" else "Global"
            )
        }
        val combined = (offlineList + EXTRA_ONLINE_LANGUAGES.filter { extra ->
            offlineList.none { it.code.equals(extra.code, ignoreCase = true) }
        })
        combined.sortedWith(
            compareBy<ScreenTranslateLanguage> {
                val favIdx = PINNED_FAVORITE_CODES.indexOf(it.code)
                if (favIdx >= 0) favIdx else 100
            }.thenBy { if (it.regionGroup == "Indian") 0 else 1 }
                .thenBy { it.name }
        )
    }

    private val _settingsFlow = MutableStateFlow(ScreenTranslateSettings())
    val settingsFlow: StateFlow<ScreenTranslateSettings> = _settingsFlow.asStateFlow()

    private val _lensAiSettingsFlow = MutableStateFlow(LensAiSettings())
    val lensAiSettingsFlow: StateFlow<LensAiSettings> = _lensAiSettingsFlow.asStateFlow()

    private val _downloadedModelsFlow = MutableStateFlow<Set<String>>(setOf("en"))
    val downloadedModelsFlow: StateFlow<Set<String>> = _downloadedModelsFlow.asStateFlow()

    private val _downloadingModelsFlow = MutableStateFlow<Set<String>>(emptySet())
    val downloadingModelsFlow: StateFlow<Set<String>> = _downloadingModelsFlow.asStateFlow()

    private val translationCache = LruCache<String, String>(600)

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    private val visionOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .writeTimeout(7, TimeUnit.SECONDS)
            .build()
    }

    suspend fun loadLensAiSettings(context: Context): LensAiSettings = withContext(Dispatchers.IO) {
        val prefs = runCatching {
            context.applicationContext.screenTranslateVaultDataStore.data.first()
        }.getOrNull()
        val loaded = LensAiSettings(
            geminiApiKey = prefs?.get(DS_GEMINI_API_KEY)?.trim().orEmpty(),
            ocrSpaceApiKey = prefs?.get(DS_OCR_SPACE_KEY)?.trim().orEmpty()
        )
        _lensAiSettingsFlow.value = loaded
        loaded
    }

    suspend fun saveLensAiSettings(
        context: Context,
        geminiApiKey: String,
        ocrSpaceApiKey: String
    ): LensAiSettings = withContext(Dispatchers.IO) {
        val cleanGemini = geminiApiKey.trim()
        val cleanOcrSpace = ocrSpaceApiKey.trim()
        context.applicationContext.screenTranslateVaultDataStore.edit { prefs ->
            if (cleanGemini.isEmpty()) prefs.remove(DS_GEMINI_API_KEY)
            else prefs[DS_GEMINI_API_KEY] = cleanGemini

            if (cleanOcrSpace.isEmpty()) prefs.remove(DS_OCR_SPACE_KEY)
            else prefs[DS_OCR_SPACE_KEY] = cleanOcrSpace
        }
        val saved = LensAiSettings(
            geminiApiKey = cleanGemini,
            ocrSpaceApiKey = cleanOcrSpace
        )
        _lensAiSettingsFlow.value = saved
        saved
    }

    suspend fun testGeminiApiKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.length < 20) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid Gemini API key first"))
        }
        runCatching {
            val payload = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", "Reply with only OK"))
                        )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("temperature", 0.0)
                        put("maxOutputTokens", 8)
                    }
                )
            }
            val url = "$GEMINI_FLASH_ENDPOINT?key=${URLEncoder.encode(trimmedKey, "UTF-8")}"
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            visionOkHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching {
                        JSONObject(raw).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty().ifBlank { "HTTP ${resp.code}" }
                    error("Key rejected: $errMsg")
                }
                val text = extractGeminiCandidateText(raw)
                if (text.isBlank()) {
                    error("Empty response from Gemini")
                }
                "Verified — Gemini 2.5 Flash Lens AI ready"
            }
        }
    }

    fun normalizeLoadedSettings(raw: ScreenTranslateSettings): ScreenTranslateSettings {
        val safeSource = if (raw.sourceLang.equals(raw.targetLang, ignoreCase = true)) {
            "auto"
        } else {
            raw.sourceLang.ifBlank { "auto" }
        }
        val safeOcrScript = if (
            raw.ocrSourceScript == OcrSourceScript.ENGLISH &&
            raw.targetLang.equals("en", ignoreCase = true)
        ) {
            OcrSourceScript.AUTO
        } else {
            raw.ocrSourceScript
        }
        return raw.copy(
            sourceLang = safeSource,
            ocrSourceScript = safeOcrScript,
            overlayOpacity = raw.overlayOpacity.coerceIn(0.92f, 1.0f)
        )
    }

    fun loadSettings(context: Context): ScreenTranslateSettings {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val modeName = prefs.getString(KEY_MODE, ScreenTranslateMode.AUTO.name) ?: ScreenTranslateMode.AUTO.name
        val mode = runCatching { ScreenTranslateMode.valueOf(modeName) }.getOrDefault(ScreenTranslateMode.AUTO)
        val ocrScriptId = prefs.getString(KEY_OCR_SOURCE_SCRIPT, OcrSourceScript.AUTO.id)
        val triggerModeId = prefs.getString(KEY_DEFAULT_TRIGGER_MODE, ScreenTranslateTriggerMode.SELECT_AREA.id)
        val rawLoaded = ScreenTranslateSettings(
            sourceLang = prefs.getString(KEY_SOURCE_LANG, "auto") ?: "auto",
            targetLang = prefs.getString(KEY_TARGET_LANG, "hi") ?: "hi",
            mode = mode,
            ocrSourceScript = OcrSourceScript.fromId(ocrScriptId),
            defaultTriggerMode = ScreenTranslateTriggerMode.fromId(triggerModeId),
            floatingBubbleEnabled = prefs.getBoolean(KEY_FLOATING_BUBBLE, false),
            wifiOnlyPackDownload = prefs.getBoolean(KEY_WIFI_ONLY_PACK, false),
            overlayOpacity = prefs.getFloat(KEY_OVERLAY_OPACITY, 0.98f)
        )
        val loaded = normalizeLoadedSettings(rawLoaded)
        _settingsFlow.value = loaded
        return loaded
    }

    fun updateSettings(context: Context, transform: (ScreenTranslateSettings) -> ScreenTranslateSettings): ScreenTranslateSettings {
        val current = loadSettings(context)
        val updated = normalizeLoadedSettings(transform(current))
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SOURCE_LANG, updated.sourceLang)
            .putString(KEY_TARGET_LANG, updated.targetLang)
            .putString(KEY_MODE, updated.mode.name)
            .putString(KEY_OCR_SOURCE_SCRIPT, updated.ocrSourceScript.id)
            .putString(KEY_DEFAULT_TRIGGER_MODE, updated.defaultTriggerMode.id)
            .putBoolean(KEY_FLOATING_BUBBLE, updated.floatingBubbleEnabled)
            .putBoolean(KEY_WIFI_ONLY_PACK, updated.wifiOnlyPackDownload)
            .putFloat(KEY_OVERLAY_OPACITY, updated.overlayOpacity)
            .apply()
        _settingsFlow.value = updated
        return updated
    }

    fun languageByCode(code: String): ScreenTranslateLanguage {
        if (code.equals("auto", ignoreCase = true)) {
            return ScreenTranslateLanguage("auto", "Auto-Detect", "Auto", supportsOffline = true)
        }
        return allLanguages.firstOrNull { it.code.equals(code, ignoreCase = true) }
            ?: ScreenTranslateLanguage(code, code.uppercase(), code.uppercase(), supportsOffline = false)
    }

    /**
     * Refreshes the set of downloaded ML Kit offline translation models.
     */
    suspend fun refreshDownloadedModels(): Set<String> = withContext(Dispatchers.IO) {
        val codes = suspendCancellableCoroutine<Set<String>> { cont ->
            runCatching {
                RemoteModelManager.getInstance()
                    .getDownloadedModels(TranslateRemoteModel::class.java)
                    .addOnSuccessListener { models ->
                        val result = models.mapNotNull { it.language }.toSet() + setOf("en")
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(setOf("en"))
                    }
            }.onFailure {
                if (cont.isActive) cont.resume(setOf("en"))
            }
        }
        _downloadedModelsFlow.value = codes
        codes
    }

    /**
     * Downloads an offline ML Kit language pack (~30 MB) so the language works 100% offline,
     * and also auto-downloads the matching `tessdata_fast` Image OCR pack (e.g. `urd`/`ara` for Urdu/Arabic, `tam` for Tamil)
     * when [context] is provided.
     */
    suspend fun downloadOfflinePack(
        langCode: String,
        requireWifi: Boolean = false,
        context: Context? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val mlCode = TranslateLanguage.fromLanguageTag(langCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Language $langCode is online-only"))

        _downloadingModelsFlow.value = _downloadingModelsFlow.value + mlCode
        try {
            val model = TranslateRemoteModel.Builder(mlCode).build()
            val condBuilder = DownloadConditions.Builder()
            if (requireWifi) {
                condBuilder.requireWifi()
            }
            val conditions = condBuilder.build()

            val res = suspendCancellableCoroutine<Result<Unit>> { cont ->
                RemoteModelManager.getInstance()
                    .download(model, conditions)
                    .addOnSuccessListener {
                        if (cont.isActive) cont.resume(Result.success(Unit))
                    }
                    .addOnFailureListener { err ->
                        if (cont.isActive) cont.resume(Result.failure(err))
                    }
            }
            if (context != null) {
                val matchingTessCodes = ScreenTranslateOcrManager.tessCodesForLanguage(langCode)
                if (matchingTessCodes.isNotEmpty()) {
                    runCatching {
                        ScreenTranslateOcrManager.downloadTessPacksBatch(context, matchingTessCodes)
                    }
                }
            }
            refreshDownloadedModels()
            res
        } finally {
            _downloadingModelsFlow.value = _downloadingModelsFlow.value - mlCode
        }
    }

    /**
     * Deletes a downloaded offline ML Kit language pack to free up storage.
     */
    suspend fun deleteOfflinePack(langCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        val mlCode = TranslateLanguage.fromLanguageTag(langCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid offline language $langCode"))
        if (mlCode == TranslateLanguage.ENGLISH) {
            return@withContext Result.failure(IllegalArgumentException("English base model is built-in"))
        }
        val model = TranslateRemoteModel.Builder(mlCode).build()
        val res = suspendCancellableCoroutine<Result<Unit>> { cont ->
            RemoteModelManager.getInstance()
                .deleteDownloadedModel(model)
                .addOnSuccessListener {
                    if (cont.isActive) cont.resume(Result.success(Unit))
                }
                .addOnFailureListener { err ->
                    if (cont.isActive) cont.resume(Result.failure(err))
                }
        }
        refreshDownloadedModels()
        res
    }

    /**
     * Identifies the language of [sampleText] on-device using ML Kit Language ID,
     * returning raw `"und"` if undetermined.
     */
    suspend fun identifyLanguageOnDeviceRaw(sampleText: String): String = withContext(Dispatchers.IO) {
        if (sampleText.isBlank()) return@withContext "und"
        suspendCancellableCoroutine { cont ->
            runCatching {
                val identifier = LanguageIdentification.getClient()
                identifier.identifyLanguage(sampleText.take(250))
                    .addOnSuccessListener { code ->
                        identifier.close()
                        val resolved = if (code.isNullOrBlank()) "und" else code
                        if (cont.isActive) cont.resume(resolved)
                    }
                    .addOnFailureListener {
                        identifier.close()
                        if (cont.isActive) cont.resume("und")
                    }
            }.onFailure {
                if (cont.isActive) cont.resume("und")
            }
        }
    }

    /**
     * Identifies the language of [sampleText] on-device using ML Kit Language ID (defaulting to "en" if undetermined).
     */
    suspend fun identifyLanguageOnDevice(sampleText: String): String {
        val raw = identifyLanguageOnDeviceRaw(sampleText)
        return if (raw == "und") "en" else raw
    }

    data class TranslationBatchOutcome(
        val translatedTexts: List<String>,
        val engineBadge: String,
        val detectedSourceLangCode: String? = null
    )

    private data class CachedOnlineTranslation(
        val text: String,
        val detectedSourceLang: String?
    )

    private val onlineDetailCache = LruCache<String, CachedOnlineTranslation>(600)

    /**
     * Translates a list of screen text blocks into [targetLang] and returns `(translatedTexts, engineBadge)`.
     */
    suspend fun translateBatch(
        texts: List<String>,
        sourceLang: String,
        targetLang: String,
        mode: ScreenTranslateMode
    ): Pair<List<String>, String> {
        val outcome = translateBatchDetailed(texts, sourceLang, targetLang, mode)
        return outcome.translatedTexts to outcome.engineBadge
    }

    /**
     * Translates a list of screen text blocks into [targetLang] using either:
     * - ML Kit On-Device Translation (<150ms when offline models are downloaded)
     * - Fast Keyless Online Translation (`sl=auto` Google Translate + MyMemory fallback, 4s timeout)
     *
     * Returns [TranslationBatchOutcome] including [TranslationBatchOutcome.detectedSourceLangCode]
     * so overlays can show crisp badges like `TA -> EN`.
     */
    suspend fun translateBatchDetailed(
        texts: List<String>,
        sourceLang: String,
        targetLang: String,
        mode: ScreenTranslateMode
    ): TranslationBatchOutcome = withContext(Dispatchers.IO) {
        if (texts.isEmpty()) {
            return@withContext TranslationBatchOutcome(emptyList(), "Idle", null)
        }

        val downloaded = _downloadedModelsFlow.value.ifEmpty { refreshDownloadedModels() }
        val resolvedSourceForOffline = if (sourceLang.equals("auto", ignoreCase = true)) {
            val sample = texts.joinToString(" ").take(240)
            identifyLanguageOnDeviceRaw(sample).takeIf { it != "und" } ?: "en"
        } else {
            sourceLang
        }

        val srcMlCode = TranslateLanguage.fromLanguageTag(resolvedSourceForOffline)
        val tgtMlCode = TranslateLanguage.fromLanguageTag(targetLang)
        val offlineReady = srcMlCode != null &&
            tgtMlCode != null &&
            (srcMlCode in downloaded || srcMlCode == TranslateLanguage.ENGLISH) &&
            (tgtMlCode in downloaded || tgtMlCode == TranslateLanguage.ENGLISH)

        val useOffline = when (mode) {
            ScreenTranslateMode.OFFLINE_ONLY -> true
            ScreenTranslateMode.ONLINE_ONLY -> false
            ScreenTranslateMode.AUTO -> offlineReady
        }

        if (useOffline && srcMlCode != null && tgtMlCode != null) {
            val offlineResults = translateWithMlKitOffline(texts, srcMlCode, tgtMlCode)
            if (offlineResults != null) {
                return@withContext TranslationBatchOutcome(
                    translatedTexts = offlineResults,
                    engineBadge = "Offline • On-Device",
                    detectedSourceLangCode = resolvedSourceForOffline
                )
            }
            if (mode == ScreenTranslateMode.OFFLINE_ONLY) {
                val targetName = languageByCode(targetLang).name
                return@withContext TranslationBatchOutcome(
                    translatedTexts = texts,
                    engineBadge = "Download $targetName offline pack first",
                    detectedSourceLangCode = resolvedSourceForOffline
                )
            }
        } else if (mode == ScreenTranslateMode.OFFLINE_ONLY) {
            val targetName = languageByCode(targetLang).name
            return@withContext TranslationBatchOutcome(
                translatedTexts = texts,
                engineBadge = "Download $targetName offline pack first",
                detectedSourceLangCode = resolvedSourceForOffline
            )
        }

        // Keyless Online Engine (supports all 100+ languages immediately with sl=auto detection)
        val (onlineResults, detectedLang) = translateWithOnlineEngine(
            texts = texts,
            sourceLang = if (sourceLang.equals("auto", ignoreCase = true)) "auto" else sourceLang,
            targetLang = targetLang
        )
        TranslationBatchOutcome(
            translatedTexts = onlineResults,
            engineBadge = "Online • Live",
            detectedSourceLangCode = detectedLang ?: if (!sourceLang.equals("auto", ignoreCase = true)) sourceLang else resolvedSourceForOffline
        )
    }

    private suspend fun translateWithMlKitOffline(
        texts: List<String>,
        sourceMlCode: String,
        targetMlCode: String
    ): List<String>? = withContext(Dispatchers.IO) {
        if (sourceMlCode == targetMlCode) return@withContext texts
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceMlCode)
            .setTargetLanguage(targetMlCode)
            .build()
        val translator = Translation.getClient(options)
        try {
            // Verify model exists locally without triggering unexpected background download
            val modelReady = suspendCancellableCoroutine<Boolean> { cont ->
                RemoteModelManager.getInstance()
                    .getDownloadedModels(TranslateRemoteModel::class.java)
                    .addOnSuccessListener { models ->
                        val codes = models.mapNotNull { it.language }.toSet() + setOf("en")
                        val ok = sourceMlCode in codes && targetMlCode in codes
                        if (cont.isActive) cont.resume(ok)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(false)
                    }
            }
            if (!modelReady) return@withContext null

            texts.map { raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) return@map raw
                val cacheKey = "off|$sourceMlCode|$targetMlCode|$trimmed"
                translationCache.get(cacheKey)?.let { return@map it }

                val translated = suspendCancellableCoroutine<String?> { cont ->
                    translator.translate(trimmed)
                        .addOnSuccessListener { out ->
                            if (cont.isActive) cont.resume(out)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(null)
                        }
                } ?: trimmed
                translationCache.put(cacheKey, translated)
                translated
            }
        } finally {
            runCatching { translator.close() }
        }
    }

    private suspend fun translateWithOnlineEngine(
        texts: List<String>,
        sourceLang: String,
        targetLang: String
    ): Pair<List<String>, String?> = coroutineScope {
        val results = MutableList(texts.size) { idx -> texts[idx] }
        val uncachedIndices = mutableListOf<Int>()
        var detectedLang: String? = null

        texts.forEachIndexed { idx, raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) {
                val key = "on|$sourceLang|$targetLang|$trimmed"
                val cached = onlineDetailCache.get(key)
                if (cached != null) {
                    results[idx] = cached.text
                    if (detectedLang == null && !cached.detectedSourceLang.isNullOrBlank()) {
                        detectedLang = cached.detectedSourceLang
                    }
                } else {
                    uncachedIndices += idx
                }
            }
        }

        if (uncachedIndices.isEmpty()) return@coroutineScope results to detectedLang

        val batchDetected = uncachedIndices.chunked(5).map { chunkIndices ->
            async(Dispatchers.IO) {
                var chunkLang: String? = null
                chunkIndices.forEach { idx ->
                    val raw = texts[idx].trim()
                    val fetched = fetchSingleOnlineTranslation(raw, sourceLang, targetLang)
                    val translated = fetched?.text ?: raw
                    val det = fetched?.detectedSourceLang
                    if (chunkLang == null && !det.isNullOrBlank()) chunkLang = det
                    val key = "on|$sourceLang|$targetLang|$raw"
                    onlineDetailCache.put(key, CachedOnlineTranslation(translated, det))
                    translationCache.put(key, translated)
                    results[idx] = translated
                }
                chunkLang
            }
        }.awaitAll()

        val resolvedDetected = detectedLang ?: batchDetected.firstOrNull { !it.isNullOrBlank() }
        results to resolvedDetected
    }

    private fun fetchSingleOnlineTranslation(
        text: String,
        sourceLang: String,
        targetLang: String
    ): CachedOnlineTranslation? {
        if (text.isBlank()) return CachedOnlineTranslation(text, null)
        val sl = if (sourceLang.isBlank()) "auto" else sourceLang
        val tl = targetLang.ifBlank { "hi" }
        val encoded = URLEncoder.encode(text.take(600), "UTF-8")

        // Primary fast keyless endpoint: translate_a/single?client=gtx (4s timeout)
        val gtxResult = runCatching {
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t&q=$encoded"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val root = JSONArray(body)
                val sentences = root.optJSONArray(0) ?: return@use null
                val translated = buildString {
                    for (i in 0 until sentences.length()) {
                        val seg = sentences.optJSONArray(i) ?: continue
                        val part = seg.optString(0)
                        if (part.isNotEmpty()) append(part)
                    }
                }.trim()
                val detectedSrc = root.optString(2).trim().takeIf {
                    it.isNotBlank() && !it.equals("null", ignoreCase = true)
                }
                if (translated.isNotEmpty()) CachedOnlineTranslation(translated, detectedSrc) else null
            }
        }.getOrNull()

        if (gtxResult != null) return gtxResult

        // Secondary keyless fallback: MyMemory API
        return runCatching {
            val pairSrc = if (sl == "auto") "en" else sl
            val url = "https://api.mymemory.translated.net/get?q=$encoded&langpair=$pairSrc|$tl"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "A2Z-DroidHub/1.0")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val obj = JSONObject(resp.body?.string().orEmpty())
                val out = obj.optJSONObject("responseData")
                    ?.optString("translatedText")
                    ?.trim()
                    ?.takeIf {
                        it.isNotEmpty() &&
                            !it.contains("INVALID LANGUAGE PAIR", ignoreCase = true) &&
                            !it.contains("MYMEMORY WARNING", ignoreCase = true)
                    } ?: return@use null
                CachedOnlineTranslation(out, if (sl == "auto") null else sl)
            }
        }.getOrNull()
    }

    // =========================================================================
    // TIER 2: BUILT-IN LENS AI VISION (GEMINI 2.5 FLASH MULTIMODAL JSON)
    // =========================================================================

    suspend fun translateCroppedImageWithGeminiVision(
        bitmap: Bitmap,
        selectedRect: Rect,
        targetLangCode: String,
        targetLangName: String,
        apiKey: String
    ): LensAiVisionRunOutcome = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext LensAiVisionRunOutcome(emptyList(), null, "No Gemini key configured")
        }
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
            return@withContext LensAiVisionRunOutcome(emptyList(), null, "Invalid image crop")
        }

        val (jpegBytes, _, _) = prepareScaledJpegForApi(
            source = bitmap,
            maxDimPx = MAX_LENS_AI_DIM_PX,
            maxBytes = 1_400 * 1024,
            initialQuality = 82
        )
        val b64Image = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

        val prompt = """
            Detect ONLY genuine readable text regions in this cropped image.
            Strictly ignore flowers, leaves, decorative artwork, borders, frames, faces, and faint watermarks.
            Group tightly related lines inside the same poster banner, card, or paragraph into clean readable blocks.
            Identify the dominant source language ISO-639-1 code (such as UR, AR, TA, HI, BN, TE, ML, KN, GU, EN).
            Translate each text block naturally and accurately into $targetLangName (ISO code: $targetLangCode).
            Return strictly valid JSON with NO markdown and exact schema:
            {"sourceLang":"UR","blocks":[{"box_2d":[ymin,xmin,ymax,xmax],"original":"...","translated":"..."}]}
            where box_2d uses integer coordinates normalized 0..1000 relative to the image.
        """.trimIndent()

        val inlineDataPart = JSONObject().put(
            "inline_data",
            JSONObject().apply {
                put("mime_type", "image/jpeg")
                put("data", b64Image)
            }
        )
        val textPart = JSONObject().put("text", prompt)
        val partsArray = JSONArray().apply {
            // Multimodal best practice: place image inline_data BEFORE the text instruction
            put(inlineDataPart)
            put(textPart)
        }
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts", partsArray)))
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.1)
                    put("responseMimeType", "application/json")
                }
            )
        }

        val url = "$GEMINI_FLASH_ENDPOINT?key=${URLEncoder.encode(cleanKey, "UTF-8")}"
        val req = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        runCatching {
            visionOkHttpClient.newCall(req).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching {
                        JSONObject(rawBody).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty().ifBlank { "Lens AI HTTP ${resp.code}" }
                    return@use LensAiVisionRunOutcome(emptyList(), null, errMsg)
                }

                val candidateText = extractGeminiCandidateText(rawBody)
                val parsed = parseGeminiVisionResponseJson(
                    rawText = candidateText,
                    selectedRect = ScreenRectInt(
                        left = selectedRect.left,
                        top = selectedRect.top,
                        right = selectedRect.right,
                        bottom = selectedRect.bottom
                    )
                )

                val filtered = mutableListOf<CapturedScreenTextBlock>()
                for (block in parsed.blocks) {
                    val orig = block.originalText.trim()
                    val trans = block.translatedText.trim()
                    if (orig.isEmpty() || trans.isEmpty()) continue
                    val alreadyTarget = ScreenTranslateOcrManager.isTextAlreadyInTargetLanguage(
                        text = orig,
                        targetLang = targetLangCode
                    )
                    if (alreadyTarget && trans.equals(orig, ignoreCase = true)) continue
                    if (alreadyTarget) continue
                    filtered += CapturedScreenTextBlock(
                        originalText = orig,
                        boundsInScreen = Rect(
                            block.box.left,
                            block.box.top,
                            block.box.right,
                            block.box.bottom
                        ),
                        translatedText = trans,
                        confidence = 99f
                    )
                }

                LensAiVisionRunOutcome(
                    blocks = filtered.sortedWith(
                        compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }
                            .thenBy { it.boundsInScreen.left }
                    ),
                    detectedSourceLangCode = parsed.sourceLangCode,
                    errorMessage = null
                )
            }
        }.getOrElse { err ->
            LensAiVisionRunOutcome(
                blocks = emptyList(),
                detectedSourceLangCode = null,
                errorMessage = err.message ?: "Lens AI request failed"
            )
        }
    }

    // =========================================================================
    // TIER 3: KEYLESS ONLINE OCR (OCR.SPACE ENGINE 3) + BATCH TRANSLATE
    // =========================================================================

    suspend fun recognizeCroppedImageWithOcrSpaceEngine3(
        bitmap: Bitmap,
        selectedRect: Rect,
        ocrSpaceApiKey: String = ""
    ): OcrSpaceRunOutcome = withContext(Dispatchers.IO) {
        if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
            return@withContext OcrSpaceRunOutcome(emptyList(), "Invalid image crop")
        }

        val effectiveKey = ocrSpaceApiKey.trim().ifEmpty { DEFAULT_OCR_SPACE_KEY }
        val (jpegBytes, sentWidth, sentHeight) = prepareScaledJpegForApi(
            source = bitmap,
            maxDimPx = MAX_OCR_SPACE_DIM_PX,
            maxBytes = MAX_OCR_SPACE_BYTES,
            initialQuality = 85
        )

        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("apikey", effectiveKey)
            .addFormDataPart("OCREngine", "3")
            .addFormDataPart("language", "auto")
            .addFormDataPart("isOverlayRequired", "true")
            .addFormDataPart("scale", "true")
            .addFormDataPart("detectOrientation", "true")
            .addFormDataPart(
                "file",
                "crop.jpg",
                jpegBytes.toRequestBody("image/jpeg".toMediaType())
            )
            .build()

        val req = Request.Builder()
            .url(OCR_SPACE_ENDPOINT)
            .header("apikey", effectiveKey)
            .post(multipart)
            .build()

        runCatching {
            visionOkHttpClient.newCall(req).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@use OcrSpaceRunOutcome(emptyList(), "Online OCR HTTP ${resp.code}")
                }
                val parsed = parseOcrSpaceJsonToScreenBlocks(
                    rawJson = rawBody,
                    sentBitmapWidth = sentWidth,
                    sentBitmapHeight = sentHeight,
                    selectedRect = ScreenRectInt(
                        left = selectedRect.left,
                        top = selectedRect.top,
                        right = selectedRect.right,
                        bottom = selectedRect.bottom
                    )
                )
                val androidBlocks = parsed.map { item ->
                    CapturedScreenTextBlock(
                        originalText = item.originalText,
                        boundsInScreen = Rect(
                            item.box.left,
                            item.box.top,
                            item.box.right,
                            item.box.bottom
                        ),
                        confidence = 90f
                    )
                }
                OcrSpaceRunOutcome(blocks = androidBlocks)
            }
        }.getOrElse { err ->
            OcrSpaceRunOutcome(
                blocks = emptyList(),
                errorMessage = err.message ?: "Online OCR unavailable"
            )
        }
    }

    private fun prepareScaledJpegForApi(
        source: Bitmap,
        maxDimPx: Int,
        maxBytes: Int,
        initialQuality: Int
    ): Triple<ByteArray, Int, Int> {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val maxSide = max(w, h)
        var ownedScaled: Bitmap? = null
        val working = if (maxSide > maxDimPx) {
            val scale = maxDimPx.toFloat() / maxSide.toFloat()
            val targetW = (w * scale).roundToInt().coerceAtLeast(1)
            val targetH = (h * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(source, targetW, targetH, true).also { ownedScaled = it }
        } else {
            source
        }

        val sentW = working.width
        val sentH = working.height
        return try {
            val out = ByteArrayOutputStream()
            val qualities = listOf(initialQuality, 72, 60, 48, 38).distinct()
            var latestBytes = ByteArray(0)
            for (q in qualities) {
                out.reset()
                working.compress(Bitmap.CompressFormat.JPEG, q, out)
                latestBytes = out.toByteArray()
                if (latestBytes.size <= maxBytes) break
            }
            Triple(latestBytes, sentW, sentH)
        } finally {
            runCatching {
                val bmp = ownedScaled
                if (bmp != null && bmp !== source && !bmp.isRecycled) {
                    bmp.recycle()
                }
            }
        }
    }

    private val jsonMapAdapter by lazy {
        val moshi = Moshi.Builder().build()
        val type = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        moshi.adapter<Map<String, Any>>(type)
    }

    private fun extractGeminiCandidateText(rawResponseJson: String): String {
        return runCatching {
            val root = jsonMapAdapter.fromJson(rawResponseJson) ?: return@runCatching ""
            val candidates = root["candidates"] as? List<*> ?: return@runCatching ""
            val first = candidates.firstOrNull() as? Map<*, *> ?: return@runCatching ""
            val content = first["content"] as? Map<*, *> ?: return@runCatching ""
            val parts = content["parts"] as? List<*> ?: return@runCatching ""
            buildString {
                for (part in parts) {
                    val text = ((part as? Map<*, *>)?.get("text") as? String).orEmpty()
                    if (text.isNotBlank()) append(text)
                }
            }.trim()
        }.getOrDefault("")
    }

    /**
     * Pure-Kotlin coordinate mapper: maps normalized Gemini `box_2d = [ymin, xmin, ymax, xmax]` (0..1000)
     * into exact pixel bounds inside [selectedRect].
     */
    fun mapNormalizedBox2dToScreenRect(
        ymin: Double,
        xmin: Double,
        ymax: Double,
        xmax: Double,
        selectedRect: ScreenRectInt
    ): ScreenRectInt? {
        if (selectedRect.width <= 0 || selectedRect.height <= 0) return null
        val y0 = min(ymin, ymax).coerceIn(0.0, 1000.0)
        val y1 = max(ymin, ymax).coerceIn(0.0, 1000.0)
        val x0 = min(xmin, xmax).coerceIn(0.0, 1000.0)
        val x1 = max(xmin, xmax).coerceIn(0.0, 1000.0)
        if (x1 - x0 < 2.0 || y1 - y0 < 2.0) return null

        val left = (selectedRect.left + (x0 / 1000.0) * selectedRect.width).roundToInt()
            .coerceIn(selectedRect.left, selectedRect.right - 1)
        val top = (selectedRect.top + (y0 / 1000.0) * selectedRect.height).roundToInt()
            .coerceIn(selectedRect.top, selectedRect.bottom - 1)
        val right = (selectedRect.left + (x1 / 1000.0) * selectedRect.width).roundToInt()
            .coerceIn(left + 8, selectedRect.right)
        val bottom = (selectedRect.top + (y1 / 1000.0) * selectedRect.height).roundToInt()
            .coerceIn(top + 8, selectedRect.bottom)

        return if (right - left >= 8 && bottom - top >= 8) {
            ScreenRectInt(left, top, right, bottom)
        } else null
    }

    /**
     * Pure-Kotlin parser for Gemini Vision JSON (`{"sourceLang":"UR","blocks":[{"box_2d":[...],"original":"...","translated":"..."}]}`).
     * Uses Moshi (pure JVM + Android) and safely strips optional ```json code fences.
     */
    fun parseGeminiVisionResponseJson(
        rawText: String,
        selectedRect: ScreenRectInt
    ): LensAiVisionParseResult {
        val cleaned = stripMarkdownJsonFence(rawText)
        if (cleaned.isBlank()) return LensAiVisionParseResult(null, emptyList())

        return runCatching {
            val obj = jsonMapAdapter.fromJson(cleaned) ?: return@runCatching LensAiVisionParseResult(null, emptyList())
            val sourceLang = (obj["sourceLang"] as? String)?.trim()
                ?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) && !it.equals("auto", ignoreCase = true) }
                ?.uppercase()
            val arr = obj["blocks"] as? List<*> ?: return@runCatching LensAiVisionParseResult(sourceLang, emptyList())
            val out = mutableListOf<ParsedVisionBlock>()
            for (rawItem in arr) {
                val item = rawItem as? Map<*, *> ?: continue
                val boxArr = item["box_2d"] as? List<*> ?: continue
                if (boxArr.size < 4) continue
                val ymin = (boxArr[0] as? Number)?.toDouble() ?: continue
                val xmin = (boxArr[1] as? Number)?.toDouble() ?: continue
                val ymax = (boxArr[2] as? Number)?.toDouble() ?: continue
                val xmax = (boxArr[3] as? Number)?.toDouble() ?: continue
                val mapped = mapNormalizedBox2dToScreenRect(
                    ymin = ymin,
                    xmin = xmin,
                    ymax = ymax,
                    xmax = xmax,
                    selectedRect = selectedRect
                ) ?: continue
                val orig = (item["original"] as? String)?.trim().orEmpty()
                val trans = (item["translated"] as? String)?.trim().orEmpty()
                if (orig.isNotBlank() && trans.isNotBlank()) {
                    out += ParsedVisionBlock(box = mapped, originalText = orig, translatedText = trans)
                }
            }
            LensAiVisionParseResult(sourceLang, out)
        }.getOrDefault(LensAiVisionParseResult(null, emptyList()))
    }

    /**
     * Pure-Kotlin parser for OCR.space `ParsedResults[0].TextOverlay.Lines`, scaling coordinates from
     * the compressed image back to [selectedRect] screen pixels and merging vertically adjacent lines into blocks.
     */
    fun parseOcrSpaceJsonToScreenBlocks(
        rawJson: String,
        sentBitmapWidth: Int,
        sentBitmapHeight: Int,
        selectedRect: ScreenRectInt
    ): List<ParsedVisionBlock> {
        if (rawJson.isBlank() || sentBitmapWidth <= 0 || sentBitmapHeight <= 0) return emptyList()
        if (selectedRect.width <= 0 || selectedRect.height <= 0) return emptyList()

        return runCatching {
            val root = jsonMapAdapter.fromJson(rawJson) ?: return@runCatching emptyList()
            if ((root["IsErroredOnProcessing"] as? Boolean) == true) {
                return@runCatching emptyList()
            }
            val results = root["ParsedResults"] as? List<*> ?: return@runCatching emptyList()
            val firstRes = results.firstOrNull() as? Map<*, *> ?: return@runCatching emptyList()
            val overlay = firstRes["TextOverlay"] as? Map<*, *> ?: return@runCatching emptyList()
            val lines = overlay["Lines"] as? List<*> ?: return@runCatching emptyList()

            val scaleX = selectedRect.width.toDouble() / sentBitmapWidth.toDouble()
            val scaleY = selectedRect.height.toDouble() / sentBitmapHeight.toDouble()
            val lineBlocks = mutableListOf<ParsedVisionBlock>()

            for (rawLine in lines) {
                val lineObj = rawLine as? Map<*, *> ?: continue
                val words = lineObj["Words"] as? List<*>
                val lineTextRaw = (lineObj["LineText"] as? String)?.trim().orEmpty()

                var minLeft = Double.MAX_VALUE
                var minTop = (lineObj["MinTop"] as? Number)?.toDouble() ?: Double.MAX_VALUE
                var maxRight = 0.0
                val maxHeight = (lineObj["MaxHeight"] as? Number)?.toDouble() ?: 0.0
                var maxBottom = if (minTop < Double.MAX_VALUE) minTop + maxHeight else 0.0

                val wordsJoined = StringBuilder()
                if (words != null) {
                    for (rawWord in words) {
                        val wObj = rawWord as? Map<*, *> ?: continue
                        val wt = (wObj["WordText"] as? String)?.trim().orEmpty()
                        if (wt.isNotEmpty()) {
                            if (wordsJoined.isNotEmpty()) wordsJoined.append(' ')
                            wordsJoined.append(wt)
                        }
                        val wl = (wObj["Left"] as? Number)?.toDouble() ?: 0.0
                        val wtTop = (wObj["Top"] as? Number)?.toDouble() ?: 0.0
                        val ww = (wObj["Width"] as? Number)?.toDouble() ?: 0.0
                        val wh = (wObj["Height"] as? Number)?.toDouble() ?: 0.0
                        if (ww > 0.0 && wh > 0.0) {
                            minLeft = min(minLeft, wl)
                            minTop = min(minTop, wtTop)
                            maxRight = max(maxRight, wl + ww)
                            maxBottom = max(maxBottom, wtTop + wh)
                        }
                    }
                }

                val text = lineTextRaw.ifBlank { wordsJoined.toString().trim() }
                    .replace(Regex("\\s+"), " ")
                if (text.length < 2 ||
                    !ScreenTranslateOcrManager.hasMeaningfulLetters(text) ||
                    ScreenTranslateOcrManager.isSymbolOrGarbageNoise(text)
                ) {
                    continue
                }
                if (minLeft >= Double.MAX_VALUE || minTop >= Double.MAX_VALUE || maxRight <= minLeft || maxBottom <= minTop) {
                    continue
                }

                val sLeft = (selectedRect.left + minLeft * scaleX).roundToInt()
                    .coerceIn(selectedRect.left, selectedRect.right - 1)
                val sTop = (selectedRect.top + minTop * scaleY).roundToInt()
                    .coerceIn(selectedRect.top, selectedRect.bottom - 1)
                val sRight = (selectedRect.left + maxRight * scaleX).roundToInt()
                    .coerceIn(sLeft + 8, selectedRect.right)
                val sBottom = (selectedRect.top + maxBottom * scaleY).roundToInt()
                    .coerceIn(sTop + 8, selectedRect.bottom)

                lineBlocks += ParsedVisionBlock(
                    box = ScreenRectInt(sLeft, sTop, sRight, sBottom),
                    originalText = text
                )
            }

            mergeAdjacentParsedVisionBlocks(lineBlocks)
        }.getOrDefault(emptyList())
    }

    private fun mergeAdjacentParsedVisionBlocks(
        lines: List<ParsedVisionBlock>
    ): List<ParsedVisionBlock> {
        if (lines.size <= 1) return lines
        val sorted = lines.sortedWith(compareBy<ParsedVisionBlock> { it.box.top }.thenBy { it.box.left })
        val merged = mutableListOf<ParsedVisionBlock>()
        var current = sorted[0]

        for (i in 1 until sorted.size) {
            val next = sorted[i]
            val curBox = current.box
            val nextBox = next.box
            val curH = curBox.height.coerceAtLeast(12)
            val nextH = nextBox.height.coerceAtLeast(12)
            val lineH = max(curH, nextH)
            val minH = min(curH, nextH)
            val heightRatio = lineH.toFloat() / minH.toFloat()
            val verticalGap = nextBox.top - curBox.bottom
            val horizOverlap = min(curBox.right, nextBox.right) - max(curBox.left, nextBox.left)
            val minWidth = min(curBox.width, nextBox.width).coerceAtLeast(1)
            val curCenterX = (curBox.left + curBox.right) / 2
            val nextCenterX = (nextBox.left + nextBox.right) / 2
            val centeredClose = abs(curCenterX - nextCenterX) <= max(lineH * 3, minWidth / 2)
            val alignedLeft = abs(curBox.left - nextBox.left) <= lineH * 2

            val shouldCombine = verticalGap in -(lineH / 2)..(lineH * 4 / 5) &&
                heightRatio <= 2.2f &&
                (horizOverlap > minWidth * 0.30f || centeredClose || alignedLeft) &&
                (current.originalText.length + next.originalText.length) <= 320

            if (shouldCombine) {
                current = ParsedVisionBlock(
                    box = ScreenRectInt(
                        left = min(curBox.left, nextBox.left),
                        top = min(curBox.top, nextBox.top),
                        right = max(curBox.right, nextBox.right),
                        bottom = max(curBox.bottom, nextBox.bottom)
                    ),
                    originalText = "${current.originalText} ${next.originalText}"
                )
            } else {
                merged += current
                current = next
            }
        }
        merged += current
        return merged
    }

    private fun stripMarkdownJsonFence(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        val body = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
        return body.removeSuffix("```").trim()
    }
}
