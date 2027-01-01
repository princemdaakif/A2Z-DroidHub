package com.example.feature.tools.aiphotostudio

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.StatFs
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.tensorflow.lite.gpu.CompatibilityList

@Singleton
class AiModelManagerRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val PREFS_NAME = "ai_photo_studio_prefs"
        private const val KEY_THEME_MODE = "ai_photo_studio_theme_mode"
        private const val KEY_ACCEL_MODE = "ai_photo_studio_accel_mode"
        private const val KEY_MODEL_VER_PREFIX = "ai_photo_studio_model_ver_"
        private const val KEY_MODEL_CUSTOM_PREFIX = "ai_photo_studio_model_custom_"
        private const val KEY_MODEL_REMOTE_VER_PREFIX = "ai_photo_studio_model_remote_ver_"
        private const val MODELS_DIR_NAME = "ai_photo_studio_models"
        private const val MINIMUM_VALID_MODEL_BYTES = 16_384L
    }

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeDownloads = ConcurrentHashMap<AiModelId, Job>()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    val modelsDir: File
        get() = File(context.filesDir, MODELS_DIR_NAME).apply { mkdirs() }

    private val _modelsState = MutableStateFlow<Map<AiModelId, AiModelState>>(emptyMap())
    val modelsState: StateFlow<Map<AiModelId, AiModelState>> = _modelsState.asStateFlow()

    private val _themeMode = MutableStateFlow(readSavedTheme())
    val themeMode: StateFlow<AiStudioThemeMode> = _themeMode.asStateFlow()

    private val _accelerationMode = MutableStateFlow(readSavedAccelMode())
    val accelerationMode: StateFlow<AccelerationMode> = _accelerationMode.asStateFlow()

    private val staticAbis: List<String> by lazy { Build.SUPPORTED_ABIS?.toList().orEmpty() }
    private val staticNnapiOk: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    private val staticOnnxOk: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
    private val staticGpuOk: Boolean by lazy {
        runCatching { CompatibilityList().isDelegateSupportedOnThisDevice }.getOrDefault(false)
    }

    @Volatile
    private var lastCapsTimestampMs: Long = 0L

    private val _hardwareCapabilities = MutableStateFlow(buildHardwareCapabilities())
    val hardwareCapabilities: StateFlow<HardwareCapabilities> = _hardwareCapabilities.asStateFlow()

    init {
        refreshInstalledModels()
    }

    private fun readSavedTheme(): AiStudioThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, AiStudioThemeMode.DARK.name)
        return runCatching { AiStudioThemeMode.valueOf(raw ?: AiStudioThemeMode.DARK.name) }
            .getOrDefault(AiStudioThemeMode.DARK)
    }

    private fun readSavedAccelMode(): AccelerationMode {
        val raw = prefs.getString(KEY_ACCEL_MODE, AccelerationMode.AUTO.name)
        return runCatching { AccelerationMode.valueOf(raw ?: AccelerationMode.AUTO.name) }
            .getOrDefault(AccelerationMode.AUTO)
    }

    fun setThemeMode(mode: AiStudioThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    fun toggleThemeMode() {
        val next = if (_themeMode.value == AiStudioThemeMode.DARK) {
            AiStudioThemeMode.LIGHT
        } else {
            AiStudioThemeMode.DARK
        }
        setThemeMode(next)
    }

    fun setAccelerationMode(mode: AccelerationMode) {
        prefs.edit().putString(KEY_ACCEL_MODE, mode.name).apply()
        _accelerationMode.value = mode
    }

    fun inspectHardwareCapabilities(forceRefresh: Boolean = false): HardwareCapabilities {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!forceRefresh && lastCapsTimestampMs > 0L && (now - lastCapsTimestampMs) < 5_000L) {
            return _hardwareCapabilities.value
        }
        val caps = buildHardwareCapabilities()
        lastCapsTimestampMs = now
        _hardwareCapabilities.value = caps
        return caps
    }

    private fun buildHardwareCapabilities(): HardwareCapabilities {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1024L)
        val availMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(256L)
        val isLowRam = (am?.isLowRamDevice == true) || totalMb <= 6400L

        val st = runCatching { StatFs(modelsDir.absolutePath) }.getOrNull()
        val availStorageMb = ((st?.availableBytes ?: 0L) / (1024L * 1024L)).coerceAtLeast(0L)
        val totalStorageMb = ((st?.totalBytes ?: 0L) / (1024L * 1024L)).coerceAtLeast(availStorageMb)

        val recommendedPreview = when {
            availMb < 800L -> 1080
            isLowRam -> 1280
            else -> 1440
        }
        val recommendedTile = when {
            availMb < 900L -> 384
            else -> 512
        }

        return HardwareCapabilities(
            totalRamMb = totalMb,
            availRamMb = availMb,
            availStorageMb = availStorageMb,
            totalStorageMb = totalStorageMb,
            isLowRamDevice = isLowRam,
            supportedAbis = staticAbis,
            nnapiAvailable = staticNnapiOk,
            tfliteGpuAvailable = staticGpuOk,
            onnxAvailable = staticOnnxOk,
            recommendedMaxPreviewPx = recommendedPreview,
            recommendedTileSize = recommendedTile
        )
    }

    fun requiredStorageMbFor(spec: AiModelId): Long =
        (spec.estimatedSizeMb * 1.15f).toLong().coerceAtLeast(5L) + 25L

    fun hasEnoughStorageFor(spec: AiModelId): Boolean {
        val caps = inspectHardwareCapabilities()
        return caps.availStorageMb == 0L || caps.availStorageMb >= requiredStorageMbFor(spec)
    }

    val essentialLitePackIds: List<AiModelId> =
        listOf(AiModelId.U2NET, AiModelId.REAL_ESRGAN, AiModelId.MI_GAN)

    fun downloadEssentialLitePack() {
        essentialLitePackIds.forEach { spec ->
            val st = _modelsState.value[spec]?.status
            if (st != ModelInstallStatus.INSTALLED && st != ModelInstallStatus.DOWNLOADING) {
                downloadOrUpdateModel(spec)
            }
        }
    }

    fun refreshInstalledModels() {
        inspectHardwareCapabilities()
        val updated = AiModelId.entries.associateWith { spec ->
            val file = modelFileFor(spec)
            val existing = _modelsState.value[spec]
            if (activeDownloads[spec]?.isActive == true && existing != null) {
                existing
            } else if (file.exists() && file.length() >= MINIMUM_VALID_MODEL_BYTES) {
                val installedVer = prefs.getString(KEY_MODEL_VER_PREFIX + spec.name, spec.version) ?: spec.version
                val remoteVer = prefs.getString(KEY_MODEL_REMOTE_VER_PREFIX + spec.name, spec.version) ?: spec.version
                val isCustom = prefs.getBoolean(KEY_MODEL_CUSTOM_PREFIX + spec.name, false)
                val status = if (!isCustom && remoteVer != installedVer) {
                    ModelInstallStatus.UPDATE_AVAILABLE
                } else {
                    ModelInstallStatus.INSTALLED
                }
                AiModelState(
                    spec = spec,
                    status = status,
                    progress = 1f,
                    installedVersion = installedVer,
                    actualSizeBytes = file.length(),
                    filePath = file.absolutePath,
                    lastError = null,
                    isCustomImported = isCustom
                )
            } else {
                AiModelState(
                    spec = spec,
                    status = ModelInstallStatus.NOT_INSTALLED,
                    progress = 0f
                )
            }
        }
        _modelsState.value = updated
    }

    fun modelFileFor(spec: AiModelId): File = File(modelsDir, spec.fileName)

    fun installedModelFile(spec: AiModelId): File? {
        val file = modelFileFor(spec)
        return if (file.exists() && file.length() >= MINIMUM_VALID_MODEL_BYTES) file else null
    }

    fun totalDiskUsageBytes(): Long =
        modelsDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.sumOf { it.length() } ?: 0L

    fun findBestInstalledModel(candidates: List<AiModelId>): AiModelId? {
        val caps = inspectHardwareCapabilities()
        return candidates.firstOrNull { spec ->
            installedModelFile(spec) != null && caps.availRamMb >= (spec.minFreeRamMb / 2)
        }
    }

    fun downloadOrUpdateModel(spec: AiModelId) {
        if (activeDownloads[spec]?.isActive == true) return
        val caps = inspectHardwareCapabilities()
        if (spec.runtime == AiModelRuntime.ONNX && !caps.onnxAvailable) {
            updateModelState(spec) {
                it.copy(
                    status = ModelInstallStatus.ERROR,
                    lastError = "ONNX Runtime requires Android 7.0+ (API 24)."
                )
            }
            return
        }
        val neededMb = requiredStorageMbFor(spec)
        if (caps.availStorageMb > 0L && caps.availStorageMb < neededMb) {
            updateModelState(spec) {
                it.copy(
                    status = ModelInstallStatus.ERROR,
                    lastError = "Insufficient storage: needs ~${neededMb} MB free (only ${caps.availStorageMb} MB available)."
                )
            }
            return
        }

        val job = scope.launch {
            val destFile = modelFileFor(spec)
            val tmpFile = File(modelsDir, "${spec.fileName}.tmp")
            updateModelState(spec) {
                it.copy(
                    status = ModelInstallStatus.DOWNLOADING,
                    progress = 0.02f,
                    downloadedBytes = 0L,
                    totalBytes = (spec.estimatedSizeMb * 1024L * 1024L).toLong(),
                    lastError = null
                )
            }
            try {
                val urlsToTry = listOfNotNull(spec.downloadUrl, spec.mirrorUrl)
                var downloaded = false
                var lastErrMsg = "Network error downloading ${spec.displayName}"

                for (url in urlsToTry) {
                    for (attempt in 1..2) {
                        val outcome = streamDownload(url, tmpFile) { copied, total ->
                            val frac = if (total > 0L) (copied.toFloat() / total.toFloat()) else 0.1f
                            updateModelState(spec) { cur ->
                                cur.copy(
                                    status = ModelInstallStatus.DOWNLOADING,
                                    progress = frac.coerceIn(0.02f, 0.99f),
                                    downloadedBytes = copied,
                                    totalBytes = if (total > 0L) total else cur.totalBytes
                                )
                            }
                        }
                        if (outcome.isSuccess) {
                            downloaded = true
                            break
                        } else {
                            lastErrMsg = outcome.exceptionOrNull()?.message ?: lastErrMsg
                            if (attempt == 1) {
                                kotlinx.coroutines.delay(700L)
                            }
                        }
                    }
                    if (downloaded) break
                }

                if (!downloaded) {
                    tmpFile.delete()
                    updateModelState(spec) {
                        it.copy(
                            status = if (destFile.exists()) ModelInstallStatus.INSTALLED else ModelInstallStatus.ERROR,
                            progress = if (destFile.exists()) 1f else 0f,
                            lastError = lastErrMsg
                        )
                    }
                    return@launch
                }

                if (isZipArchive(tmpFile)) {
                    val extractedErr = extractModelFromZip(tmpFile, spec.runtime)
                    if (extractedErr != null) {
                        tmpFile.delete()
                        updateModelState(spec) {
                            it.copy(
                                status = ModelInstallStatus.ERROR,
                                progress = 0f,
                                lastError = extractedErr
                            )
                        }
                        return@launch
                    }
                }

                val validationErr = validateModelFile(tmpFile, spec.runtime)
                if (validationErr != null) {
                    tmpFile.delete()
                    updateModelState(spec) {
                        it.copy(
                            status = ModelInstallStatus.ERROR,
                            progress = 0f,
                            lastError = validationErr
                        )
                    }
                    return@launch
                }

                if (destFile.exists()) destFile.delete()
                if (!tmpFile.renameTo(destFile)) {
                    tmpFile.copyTo(destFile, overwrite = true)
                    tmpFile.delete()
                }

                val targetVer = prefs.getString(KEY_MODEL_REMOTE_VER_PREFIX + spec.name, spec.version) ?: spec.version
                prefs.edit()
                    .putString(KEY_MODEL_VER_PREFIX + spec.name, targetVer)
                    .putBoolean(KEY_MODEL_CUSTOM_PREFIX + spec.name, false)
                    .apply()

                updateModelState(spec) {
                    it.copy(
                        status = ModelInstallStatus.INSTALLED,
                        progress = 1f,
                        installedVersion = targetVer,
                        actualSizeBytes = destFile.length(),
                        filePath = destFile.absolutePath,
                        lastError = null,
                        isCustomImported = false
                    )
                }
            } catch (_: CancellationException) {
                tmpFile.delete()
                refreshInstalledModels()
            } catch (t: Throwable) {
                tmpFile.delete()
                updateModelState(spec) {
                    it.copy(
                        status = ModelInstallStatus.ERROR,
                        progress = 0f,
                        lastError = t.message ?: "Download failed"
                    )
                }
            } finally {
                activeDownloads.remove(spec)
            }
        }
        activeDownloads[spec] = job
    }

    private fun streamDownload(
        url: String,
        tmpFile: File,
        onProgress: (Long, Long) -> Unit
    ): Result<Unit> = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "A2Z-DroidHub-AiPhotoStudio/1.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code} (${resp.message.ifBlank { "Server error" }})")
            }
            val body = resp.body ?: throw IllegalStateException("Empty response body")
            val total = body.contentLength()
            body.byteStream().use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buf = ByteArray(32 * 1024)
                    var copied = 0L
                    var lastEmit = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        copied += read
                        if (copied - lastEmit >= 128 * 1024) {
                            lastEmit = copied
                            onProgress(copied, total)
                        }
                    }
                    onProgress(copied, if (total > 0L) total else copied)
                    output.flush()
                }
            }
        }
    }

    private fun validateModelFile(file: File, runtime: AiModelRuntime): String? {
        if (!file.exists() || file.length() < MINIMUM_VALID_MODEL_BYTES) {
            return "Model file is incomplete or smaller than 16 KB."
        }
        val header = ByteArray(64)
        val n = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
        if (n < 8) return "Unreadable model file header."
        val headText = String(header, 0, minOf(n, 48), Charsets.UTF_8).lowercase()
        if (headText.contains("<!doctype") || headText.contains("<html") || headText.trimStart().startsWith("{")) {
            return "Download returned an HTML/JSON error page instead of model weights."
        }
        if (runtime == AiModelRuntime.TFLITE) {
            // FlatBuffer TFLite file identifier at bytes 4..7 is normally "TFL3"
            val id = String(header, 4, 4, Charsets.US_ASCII)
            if (id != "TFL3") {
                return "Invalid TFLite FlatBuffer signature (expected TFL3)."
            }
        }
        return null
    }

    private fun isZipArchive(file: File): Boolean {
        if (!file.exists() || file.length() < 4) return false
        val magic = ByteArray(4)
        val n = runCatching { file.inputStream().use { it.read(magic) } }.getOrDefault(0)
        return n >= 4 &&
            magic[0] == 0x50.toByte() &&
            magic[1] == 0x4B.toByte() &&
            magic[2] == 0x03.toByte() &&
            magic[3] == 0x04.toByte()
    }

    private fun extractModelFromZip(zipFile: File, runtime: AiModelRuntime): String? {
        val targetExt = if (runtime == AiModelRuntime.TFLITE) ".tflite" else ".onnx"
        val extractedFile = File(zipFile.parentFile, "${zipFile.name}.extracted")
        var found = false
        val extractResult = runCatching {
            ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.endsWith(targetExt, ignoreCase = true)) {
                        FileOutputStream(extractedFile).use { out ->
                            zis.copyTo(out, bufferSize = 32 * 1024)
                        }
                        found = extractedFile.exists() && extractedFile.length() >= MINIMUM_VALID_MODEL_BYTES
                        zis.closeEntry()
                        if (found) break
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        if (extractResult.isFailure || !found) {
            extractedFile.delete()
            return extractResult.exceptionOrNull()?.message
                ?: "Downloaded archive did not contain a valid $targetExt model."
        }
        if (!extractedFile.renameTo(zipFile)) {
            extractedFile.copyTo(zipFile, overwrite = true)
            extractedFile.delete()
        }
        return null
    }

    fun cancelDownload(spec: AiModelId) {
        activeDownloads.remove(spec)?.cancel()
        File(modelsDir, "${spec.fileName}.tmp").delete()
        refreshInstalledModels()
    }

    fun deleteModel(spec: AiModelId): Boolean {
        cancelDownload(spec)
        val file = modelFileFor(spec)
        val deleted = !file.exists() || file.delete()
        prefs.edit()
            .remove(KEY_MODEL_VER_PREFIX + spec.name)
            .remove(KEY_MODEL_CUSTOM_PREFIX + spec.name)
            .apply()
        refreshInstalledModels()
        return deleted
    }

    suspend fun importLocalModel(spec: AiModelId, uri: Uri): Result<AiModelState> = withContext(Dispatchers.IO) {
        runCatching {
            val caps = inspectHardwareCapabilities()
            val neededMb = requiredStorageMbFor(spec)
            if (caps.availStorageMb > 0L && caps.availStorageMb < neededMb) {
                throw IllegalStateException("Insufficient storage: needs ~${neededMb} MB free (${caps.availStorageMb} MB available)")
            }
            val dest = modelFileFor(spec)
            val tmp = File(modelsDir, "${spec.fileName}.tmp")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            } ?: throw IllegalStateException("Could not read selected model file")

            val validationErr = validateModelFile(tmp, spec.runtime)
            if (validationErr != null) {
                tmp.delete()
                throw IllegalStateException(validationErr)
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            prefs.edit()
                .putString(KEY_MODEL_VER_PREFIX + spec.name, "Local")
                .putBoolean(KEY_MODEL_CUSTOM_PREFIX + spec.name, true)
                .apply()

            refreshInstalledModels()
            _modelsState.value[spec] ?: AiModelState(spec = spec, status = ModelInstallStatus.INSTALLED)
        }
    }

    suspend fun checkForModelUpdates(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var updatesFound = 0
            for (spec in AiModelId.entries) {
                val installed = installedModelFile(spec) ?: continue
                if (prefs.getBoolean(KEY_MODEL_CUSTOM_PREFIX + spec.name, false)) continue
                if (spec.downloadUrl.endsWith(".zip", ignoreCase = true)) continue
                val req = Request.Builder().url(spec.downloadUrl).head().build()
                runCatching {
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val remoteLen = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                            val remoteTag = resp.header("ETag")?.trim('"')?.take(8)
                            if (remoteLen > MINIMUM_VALID_MODEL_BYTES &&
                                kotlin.math.abs(remoteLen - installed.length()) > 64 * 1024L
                            ) {
                                val nextVer = if (!remoteTag.isNullOrBlank()) "${spec.version}-$remoteTag" else "${spec.version}-new"
                                prefs.edit().putString(KEY_MODEL_REMOTE_VER_PREFIX + spec.name, nextVer).apply()
                                updatesFound++
                            }
                        }
                    }
                }
            }
            refreshInstalledModels()
            updatesFound
        }
    }

    private fun updateModelState(spec: AiModelId, transform: (AiModelState) -> AiModelState) {
        _modelsState.update { current ->
            val old = current[spec] ?: AiModelState(spec)
            current + (spec to transform(old))
        }
    }
}
