package com.example.feature.tools.utilities

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.local.QrHistoryDao
import com.example.data.local.QrHistoryEntity
import com.example.data.local.QuickNoteDao
import com.example.data.local.QuickNoteEntity
import com.example.data.local.UserSettings
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import kotlin.math.log2

@HiltViewModel
class UtilitiesExtendedViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val quickNoteDao: QuickNoteDao,
    private val qrHistoryDao: QrHistoryDao,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    val notes: StateFlow<List<QuickNoteEntity>> = quickNoteDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val qrHistory: StateFlow<List<QrHistoryEntity>> = qrHistoryDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<UserSettings> = preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val screenFilterRunning: StateFlow<Boolean> = ScreenFilterService.isRunning

    private val _ocrText = MutableStateFlow("")
    val ocrText: StateFlow<String> = _ocrText.asStateFlow()

    private val _isRunningOcr = MutableStateFlow(false)
    val isRunningOcr: StateFlow<Boolean> = _isRunningOcr.asStateFlow()

    private val _pickedBitmap = MutableStateFlow<Bitmap?>(null)
    val pickedBitmap: StateFlow<Bitmap?> = _pickedBitmap.asStateFlow()

    private val _fileHashReport = MutableStateFlow<FileHashReport?>(null)
    val fileHashReport: StateFlow<FileHashReport?> = _fileHashReport.asStateFlow()

    private val _isHashingFile = MutableStateFlow(false)
    val isHashingFile: StateFlow<Boolean> = _isHashingFile.asStateFlow()

    fun saveNote(id: Long, title: String, body: String) {
        if (title.isBlank() && body.isBlank()) return
        viewModelScope.launch {
            quickNoteDao.upsert(
                QuickNoteEntity(
                    id = id,
                    title = title.trim().ifBlank { "Untitled note" },
                    body = body.trim(),
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch { quickNoteDao.deleteById(id) }
    }

    fun recordQrHistory(content: String, kind: String) {
        val clean = content.trim()
        if (clean.isBlank()) return
        viewModelScope.launch { qrHistoryDao.insert(QrHistoryEntity(content = clean, kind = kind)) }
    }

    fun deleteQrHistory(id: Long) {
        viewModelScope.launch { qrHistoryDao.deleteById(id) }
    }

    fun clearQrHistory() {
        viewModelScope.launch { qrHistoryDao.clearAll() }
    }

    fun recognizeTextFromUri(uri: Uri) {
        _isRunningOcr.value = true
        runCatching {
            val image = InputImage.fromFilePath(context, uri)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    _ocrText.value = result.text.ifBlank { "No text detected in image." }
                    _isRunningOcr.value = false
                    recognizer.close()
                }
                .addOnFailureListener { err ->
                    _ocrText.value = "OCR error: ${err.localizedMessage}"
                    _isRunningOcr.value = false
                    recognizer.close()
                }
        }.onFailure { err ->
            _ocrText.value = "Could not load image: ${err.localizedMessage}"
            _isRunningOcr.value = false
        }
    }

    fun setOcrResult(text: String) {
        _ocrText.value = text
    }

    fun loadColorPickerImage(uri: Uri) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                }.getOrNull()
            }
            _pickedBitmap.value = bmp
        }
    }

    fun updateScreenFilter(enabled: Boolean?, warmth: Float?, dimAlpha: Float?) {
        viewModelScope.launch {
            preferencesRepository.setScreenFilterConfig(enabled, warmth, dimAlpha)
            val snap = preferencesRepository.getSnapshot()
            if (snap.screenFilterEnabled) {
                ScreenFilterService.startOrUpdate(context, snap.screenFilterWarmth, snap.screenFilterDimAlpha)
            } else {
                ScreenFilterService.stop(context)
            }
        }
    }

    fun copyText(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("A2Z DroidHub", text))
    }

    fun shareText(text: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    fun computeFileHashesForUri(uri: Uri) {
        viewModelScope.launch {
            _isHashingFile.value = true
            val report = withContext(Dispatchers.IO) {
                runCatching {
                    val name = context.contentResolver.query(
                        uri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE),
                        null,
                        null,
                        null
                    )?.use { c ->
                        if (c.moveToFirst()) {
                            val n = c.getString(0) ?: "picked_file"
                            val s = if (c.isNull(1)) -1L else c.getLong(1)
                            n to s
                        } else null
                    } ?: ("picked_file" to -1L)

                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        computeStreamHashes(stream, fileName = name.first, knownSizeBytes = name.second)
                    }
                }.getOrNull()
            }
            _fileHashReport.value = report
            _isHashingFile.value = false
        }
    }

    companion object {
        fun generatePassword(
            length: Int,
            includeUpper: Boolean,
            includeLower: Boolean,
            includeDigits: Boolean,
            includeSymbols: Boolean
        ): String {
            val pool = buildString {
                if (includeUpper) append("ABCDEFGHJKLMNPQRSTUVWXYZ")
                if (includeLower) append("abcdefghijkmnopqrstuvwxyz")
                if (includeDigits) append("23456789")
                if (includeSymbols) append("!@#$%^&*()-_=+[]{}?")
            }.ifEmpty { "abcdefghijkmnopqrstuvwxyz23456789" }
            val rng = SecureRandom()
            return buildString(length) {
                repeat(length.coerceIn(6, 64)) { append(pool[rng.nextInt(pool.length)]) }
            }
        }

        fun passwordStrengthLabel(password: String): Pair<String, Int> {
            if (password.isEmpty()) return "Empty" to 0
            var poolSize = 0
            if (password.any { it.isLowerCase() }) poolSize += 26
            if (password.any { it.isUpperCase() }) poolSize += 26
            if (password.any { it.isDigit() }) poolSize += 10
            if (password.any { !it.isLetterOrDigit() }) poolSize += 32
            val entropy = (password.length * log2(poolSize.coerceAtLeast(1).toDouble())).toInt()
            val label = when {
                entropy < 36 -> "Weak ($entropy bits)"
                entropy < 60 -> "Fair ($entropy bits)"
                entropy < 80 -> "Strong ($entropy bits)"
                else -> "Very strong ($entropy bits)"
            }
            return label to entropy
        }

        fun computeHash(input: String, algorithm: String): String = runCatching {
            MessageDigest.getInstance(algorithm)
                .digest(input.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.getOrDefault("Unavailable")

        fun computeStreamHashes(
            inputStream: java.io.InputStream,
            fileName: String = "stream",
            knownSizeBytes: Long = -1L
        ): FileHashReport {
            val md5 = MessageDigest.getInstance("MD5")
            val sha1 = MessageDigest.getInstance("SHA-1")
            val sha256 = MessageDigest.getInstance("SHA-256")
            val crc = java.util.zip.CRC32()
            val buf = ByteArray(16 * 1024)
            var totalRead = 0L
            while (true) {
                val n = inputStream.read(buf)
                if (n <= 0) break
                md5.update(buf, 0, n)
                sha1.update(buf, 0, n)
                sha256.update(buf, 0, n)
                crc.update(buf, 0, n)
                totalRead += n
            }
            return FileHashReport(
                fileName = fileName,
                fileSizeBytes = if (knownSizeBytes >= 0L) knownSizeBytes else totalRead,
                crc32 = "%08x".format(crc.value),
                md5 = md5.digest().joinToString("") { "%02x".format(it) },
                sha1 = sha1.digest().joinToString("") { "%02x".format(it) },
                sha256 = sha256.digest().joinToString("") { "%02x".format(it) }
            )
        }

        fun matchHashAlgorithm(report: FileHashReport, expectedRaw: String): String? {
            val expected = expectedRaw.trim().lowercase().replace(" ", "")
            if (expected.isEmpty()) return null
            return when (expected) {
                report.sha256.lowercase() -> "SHA-256"
                report.sha1.lowercase() -> "SHA-1"
                report.md5.lowercase() -> "MD5"
                report.crc32.lowercase() -> "CRC32"
                else -> null
            }
        }

        fun convertUnit(value: Double, category: String, fromUnit: String, toUnit: String): Double {
            if (category == "Temperature") {
                val c = when (fromUnit) {
                    "°F" -> (value - 32.0) * 5.0 / 9.0
                    "K" -> value - 273.15
                    else -> value
                }
                return when (toUnit) {
                    "°F" -> c * 9.0 / 5.0 + 32.0
                    "K" -> c + 273.15
                    else -> c
                }
            }
            val factorToBase: Map<String, Double> = when (category) {
                "Length" -> mapOf("m" to 1.0, "km" to 1000.0, "cm" to 0.01, "mm" to 0.001, "mi" to 1609.344, "ft" to 0.3048, "in" to 0.0254)
                "Weight" -> mapOf("kg" to 1.0, "g" to 0.001, "mg" to 1e-6, "lb" to 0.45359237, "oz" to 0.0283495231)
                "Data" -> mapOf("B" to 1.0, "KB" to 1024.0, "MB" to 1048576.0, "GB" to 1073741824.0, "TB" to 1099511627776.0)
                "Speed" -> mapOf("m/s" to 1.0, "km/h" to 1.0 / 3.6, "mph" to 0.44704, "knot" to 0.514444)
                else -> mapOf("m" to 1.0)
            }
            val base = value * (factorToBase[fromUnit] ?: 1.0)
            return base / (factorToBase[toUnit] ?: 1.0)
        }
    }
}

@androidx.compose.runtime.Immutable
data class FileHashReport(
    val fileName: String,
    val fileSizeBytes: Long,
    val crc32: String,
    val md5: String,
    val sha1: String,
    val sha256: String
)
