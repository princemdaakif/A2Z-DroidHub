package com.example.feature.tools.storage

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject

@Immutable
data class CompressedImageResult(
    val fileName: String,
    val originalBytes: Long,
    val compressedBytes: Long,
    val outputFile: File
)

@Immutable
data class VideoCompressionState(
    val isRunning: Boolean = false,
    val progressPct: Int = 0,
    val outputFile: File? = null,
    val originalBytes: Long = 0L,
    val outputBytes: Long = 0L,
    val statusMessage: String? = null
)

@Immutable
data class VaultFileEntry(
    val file: File,
    val displayName: String,
    val sizeBytes: Long
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@HiltViewModel
class StorageExtendedViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _leftoverFolders = MutableStateFlow<List<File>>(emptyList())
    val leftoverFolders: StateFlow<List<File>> = _leftoverFolders.asStateFlow()

    private val _imageResults = MutableStateFlow<List<CompressedImageResult>>(emptyList())
    val imageResults: StateFlow<List<CompressedImageResult>> = _imageResults.asStateFlow()

    private val _videoState = MutableStateFlow(VideoCompressionState())
    val videoState: StateFlow<VideoCompressionState> = _videoState.asStateFlow()

    private val _vaultFiles = MutableStateFlow<List<VaultFileEntry>>(emptyList())
    val vaultFiles: StateFlow<List<VaultFileEntry>> = _vaultFiles.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private var activeTransformer: Transformer? = null

    private val vaultDir: File
        get() = File(context.filesDir, "private_vault_aes256").apply { mkdirs() }

    fun scanLeftovers() {
        viewModelScope.launch {
            _leftoverFolders.value = withContext(Dispatchers.IO) {
                val installedPkgs = context.packageManager.getInstalledApplications(0).map { it.packageName }.toSet()
                val found = mutableListOf<File>()
                val roots = buildList {
                    context.getExternalFilesDir(null)?.let { add(it) }
                    Environment.getExternalStorageDirectory()?.takeIf { it.canRead() }?.let { ext ->
                        add(File(ext, "Download"))
                        add(File(ext, "Android/data"))
                    }
                }.filter { it.exists() && it.canRead() }

                roots.forEach { root ->
                    root.listFiles()?.forEach { child ->
                        if (child.isDirectory) {
                            val isEmpty = child.listFiles()?.isEmpty() == true
                            val looksLikePkg = child.name.contains('.') && child.name.count { it == '.' } >= 2
                            val isUninstalledPkg = looksLikePkg && child.name !in installedPkgs
                            if (isEmpty || isUninstalledPkg) found += child
                        }
                    }
                }
                found.distinctBy { it.absolutePath }
            }
        }
    }

    fun deleteLeftovers(targets: List<File>) {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                targets.count { runCatching { it.deleteRecursively() }.getOrDefault(false) }
            }
            _statusBanner.value = "Removed $count leftover folder(s)"
            scanLeftovers()
        }
    }

    fun compressImages(uris: List<Uri>, quality: Int, maxWidthPx: Int) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "DroidHub_Compressed").apply { mkdirs() }
            val results = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        val origSize = queryUriSize(uri)
                        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@mapNotNull null
                        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@mapNotNull null
                        val scaled = if (bmp.width > maxWidthPx) {
                            val ratio = maxWidthPx.toFloat() / bmp.width
                            Bitmap.createScaledBitmap(bmp, maxWidthPx, (bmp.height * ratio).toInt().coerceAtLeast(1), true)
                        } else bmp
                        val outFile = File(outDir, "img_${System.currentTimeMillis()}_${(100..999).random()}.jpg")
                        FileOutputStream(outFile).use { fos ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(25, 98), fos)
                        }
                        if (scaled !== bmp) scaled.recycle()
                        bmp.recycle()
                        CompressedImageResult(outFile.name, if (origSize > 0) origSize else rawBytes.size.toLong(), outFile.length(), outFile)
                    }.getOrNull()
                }
            }
            _imageResults.value = results + _imageResults.value
            _statusBanner.value = "Compressed ${results.size} image(s) to ${outDir.name}/"
        }
    }

    @OptIn(UnstableApi::class)
    fun compressVideo(uri: Uri, targetHeight: Int) {
        if (_videoState.value.isRunning) return
        val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "DroidHub_Compressed").apply { mkdirs() }
        val outFile = File(outDir, "vid_${targetHeight}p_${System.currentTimeMillis()}.mp4")
        val origSize = queryUriSize(uri)

        _videoState.value = VideoCompressionState(
            isRunning = true,
            progressPct = 0,
            originalBytes = origSize,
            statusMessage = "Compressing to ${targetHeight}p with Media3 Transformer…"
        )

        val edited = EditedMediaItem.Builder(MediaItem.fromUri(uri))
            .setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(targetHeight))))
            .build()

        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    _videoState.value = VideoCompressionState(
                        isRunning = false,
                        progressPct = 100,
                        outputFile = outFile,
                        originalBytes = origSize,
                        outputBytes = outFile.length(),
                        statusMessage = "Saved ${outFile.name}"
                    )
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    _videoState.value = VideoCompressionState(
                        isRunning = false,
                        progressPct = 0,
                        statusMessage = "Compression error: ${exportException.localizedMessage}"
                    )
                }
            })
            .build()

        activeTransformer = transformer
        transformer.start(edited, outFile.absolutePath)

        viewModelScope.launch(Dispatchers.Main) {
            val holder = ProgressHolder()
            while (isActive && _videoState.value.isRunning) {
                val state = transformer.getProgress(holder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    _videoState.value = _videoState.value.copy(progressPct = holder.progress.coerceIn(0, 99))
                }
                delay(300L)
            }
        }
    }

    @OptIn(UnstableApi::class)
    fun cancelVideoCompression() {
        runCatching { activeTransformer?.cancel() }
        activeTransformer = null
        _videoState.value = _videoState.value.copy(isRunning = false, statusMessage = "Cancelled")
    }

    // -------------------------------------------------------------------------
    // PRIVATE VAULT (AES-256-GCM backed by Android Keystore)
    // -------------------------------------------------------------------------
    fun loadVaultFiles() {
        viewModelScope.launch {
            _vaultFiles.value = withContext(Dispatchers.IO) {
                vaultDir.listFiles().orEmpty()
                    .filter { it.isFile && it.name.endsWith(".enc") }
                    .sortedByDescending { it.lastModified() }
                    .map { VaultFileEntry(it, it.name.removeSuffix(".enc"), it.length()) }
            }
        }
    }

    fun addFileToVault(uri: Uri) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val name = queryDisplayName(uri) ?: "file_${System.currentTimeMillis()}"
                    val plain = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Cannot read selected file")
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateVaultKey())
                    val iv = cipher.iv
                    val encrypted = cipher.doFinal(plain)
                    val out = File(vaultDir, "$name.enc")
                    FileOutputStream(out).use { fos ->
                        fos.write(iv.size)
                        fos.write(iv)
                        fos.write(encrypted)
                    }
                    name
                }
            }
            res.onSuccess { _statusBanner.value = "Encrypted '$it' into Private Vault" }
                .onFailure { _statusBanner.value = "Vault encrypt failed: ${it.localizedMessage}" }
            loadVaultFiles()
        }
    }

    fun exportFromVault(entry: VaultFileEntry, openShare: Boolean) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = entry.file.readBytes()
                    val ivLen = bytes[0].toInt() and 0xFF
                    val iv = bytes.copyOfRange(1, 1 + ivLen)
                    val payload = bytes.copyOfRange(1 + ivLen, bytes.size)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, getOrCreateVaultKey(), GCMParameterSpec(128, iv))
                    val plain = cipher.doFinal(payload)
                    val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "DroidHub_VaultExport").apply { mkdirs() }
                    val outFile = File(outDir, entry.displayName)
                    outFile.writeBytes(plain)
                    outFile
                }
            }
            res.onSuccess { file ->
                if (openShare) shareFile(file)
                _statusBanner.value = "Decrypted to ${file.name}"
            }.onFailure {
                _statusBanner.value = "Decrypt failed: ${it.localizedMessage}"
            }
        }
    }

    fun deleteFromVault(entry: VaultFileEntry) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { entry.file.delete() } }
            loadVaultFiles()
            _statusBanner.value = "Deleted ${entry.displayName} from vault"
        }
    }

    // -------------------------------------------------------------------------
    // SECURE DELETE (Overwrite with SecureRandom bytes + fsync before unlink)
    // -------------------------------------------------------------------------
    fun secureDeleteFile(file: File) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    if (!file.exists() || !file.isFile) return@runCatching false
                    val len = file.length()
                    val rng = SecureRandom()
                    val buf = ByteArray(65_536)
                    RandomAccessFile(file, "rws").use { raf ->
                        var written = 0L
                        while (written < len) {
                            rng.nextBytes(buf)
                            val chunk = minOf(buf.size.toLong(), len - written).toInt()
                            raf.write(buf, 0, chunk)
                            written += chunk
                        }
                        raf.fd.sync()
                    }
                    file.delete()
                }.getOrDefault(false)
            }
            _statusBanner.value = if (ok) "Securely overwritten and deleted ${file.name}" else "Could not delete ${file.name}"
        }
    }

    fun shareFile(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            context.startActivity(
                Intent(Intent.ACTION_SEND).apply {
                    type = "*/*"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    fun clearBanner() { _statusBanner.value = null }

    private fun getOrCreateVaultKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(VAULT_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                VAULT_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun queryUriSize(uri: Uri): Long = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        } ?: 0L
    }.getOrDefault(0L)

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    companion object {
        private const val VAULT_KEY_ALIAS = "a2z_droidhub_vault_aes256"
    }
}
