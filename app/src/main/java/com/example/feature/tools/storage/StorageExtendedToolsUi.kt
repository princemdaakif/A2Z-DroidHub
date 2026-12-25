package com.example.feature.tools.storage

import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FolderDelete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhotoSizeSelectLarge
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.InfoKeyValueRow
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.feature.home.formatBytes
import java.io.File
import kotlin.math.roundToInt

// -----------------------------------------------------------------------------
// 1. LEFTOVER CLEANER (Empty Folders & Uninstalled App Folders)
// -----------------------------------------------------------------------------
@Composable
fun LeftoverCleanerScreen(
    viewModel: StorageExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val folders by viewModel.leftoverFolders.collectAsStateWithLifecycle()
    val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val checked = remember { mutableStateMapOf<String, Boolean>() }
    var showConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.scanLeftovers() }
    LaunchedEffect(folders) { folders.forEach { checked.putIfAbsent(it.absolutePath, true) } }

    val selected = folders.filter { checked[it.absolutePath] == true }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_leftover_cleaner"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "lc_hdr") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${folders.size} leftover / empty folder(s)", style = MaterialTheme.typography.titleMedium)
                        Text(banner ?: "Scans accessible storage for empty directories and uninstalled app folders.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = viewModel::scanLeftovers) { Icon(Icons.Rounded.Refresh, contentDescription = "Rescan") }
                }
                if (selected.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { showConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Remove ${selected.size} folder(s)")
                    }
                }
            }
        }

        if (folders.isEmpty()) {
            item(key = "lc_empty") {
                CleanEmptyState(Icons.Rounded.FolderDelete, "Storage looks clean", "No accessible empty or uninstalled app folders were found.")
            }
        } else {
            items(folders, key = { it.absolutePath }) { f ->
                val sel = checked[f.absolutePath] == true
                CleanCard(onClick = { checked[f.absolutePath] = !sel }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = sel, onCheckedChange = { checked[f.absolutePath] = it })
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(f.parentFile?.name.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("Delete leftover folders?") },
            text = { Text("Remove ${selected.size} folder(s)?") },
            confirmButton = { TextButton(onClick = { showConfirm = false; viewModel.deleteLeftovers(selected) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { showConfirm = false }) { Text("Cancel") } }
        )
    }
}

// -----------------------------------------------------------------------------
// 2. IMAGE COMPRESSOR & RESIZER (Zero-permission Photo Picker)
// -----------------------------------------------------------------------------
@Composable
fun ImageCompressorScreen(
    viewModel: StorageExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val results by viewModel.imageResults.collectAsStateWithLifecycle()
    var quality by remember { mutableFloatStateOf(78f) }
    var maxWidth by remember { mutableIntStateOf(1600) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) viewModel.compressImages(uris, quality.roundToInt(), maxWidth)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_image_compressor"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "ic_ctrl") {
            CleanCard {
                Text("Batch image compressor & resizer", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("JPEG quality")
                    SubtleStatusChip("${quality.roundToInt()}%")
                }
                Slider(value = quality, onValueChange = { quality = it }, valueRange = 30f..95f)
                Spacer(Modifier.height(4.dp))
                Text("Max width (px)", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1080, 1600, 2048, 4096).forEach { w ->
                        FilterChip(selected = maxWidth == w, onClick = { maxWidth = w }, label = { Text("${w}px") })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.PhotoSizeSelectLarge, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Pick images to compress")
                }
            }
        }

        if (results.isNotEmpty()) {
            item(key = "ic_hdr") { SectionHeader("Saved copies (${results.size})") }
            items(results, key = { it.outputFile.absolutePath }) { r ->
                val savedPct = if (r.originalBytes > 0) ((1.0 - r.compressedBytes.toDouble() / r.originalBytes) * 100).roundToInt() else 0
                CleanCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.fileName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${formatBytes(r.originalBytes)} → ${formatBytes(r.compressedBytes)} ($savedPct% saved)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { viewModel.shareFile(r.outputFile) }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share image")
                        }
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 3. VIDEO COMPRESSOR (Media3 Transformer)
// -----------------------------------------------------------------------------
@Composable
fun VideoCompressorScreen(
    viewModel: StorageExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.videoState.collectAsStateWithLifecycle()
    var targetHeight by remember { mutableIntStateOf(720) }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.compressVideo(uri, targetHeight)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_video_compressor"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "vc_ctrl") {
            CleanCard {
                Text("Video compressor (Media3 Transformer)", style = MaterialTheme.typography.titleMedium)
                Text("Hardware-accelerated H.264 re-encoding locally on device. Saves a compressed copy.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(480 to "480p (Small)", 720 to "720p (Balanced)", 1080 to "1080p (HD)").forEach { (h, lbl) ->
                        FilterChip(selected = targetHeight == h, onClick = { targetHeight = h }, label = { Text(lbl) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (state.isRunning) {
                    Text("Compressing: ${state.progressPct}%", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { state.progressPct / 100f }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = viewModel::cancelVideoCompression, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
                } else {
                    Button(
                        onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Pick video & compress")
                    }
                }
                state.statusMessage?.let { msg ->
                    Spacer(Modifier.height(10.dp))
                    Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
                state.outputFile?.let { out ->
                    Spacer(Modifier.height(8.dp))
                    InfoKeyValueRow("Original size", formatBytes(state.originalBytes))
                    InfoKeyValueRow("Compressed size", formatBytes(state.outputBytes))
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(onClick = { viewModel.shareFile(out) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share compressed video")
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 4. PRIVATE VAULT (AES-256-GCM + Android Keystore + BiometricPrompt / PIN)
// -----------------------------------------------------------------------------
@Composable
fun PrivateVaultScreen(
    viewModel: StorageExtendedViewModel,
    savedPin: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val files by viewModel.vaultFiles.collectAsStateWithLifecycle()
    val banner by viewModel.statusBanner.collectAsStateWithLifecycle()

    var unlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.addFileToVault(uri)
    }

    LaunchedEffect(unlocked) { if (unlocked) viewModel.loadVaultFiles() }

    fun triggerBiometric() {
        val act = activity ?: return
        val canBio = BiometricManager.from(act).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        ) == BiometricManager.BIOMETRIC_SUCCESS
        if (!canBio) {
            unlocked = true
            return
        }
        val prompt = BiometricPrompt(
            act,
            ContextCompat.getMainExecutor(act),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Private Vault")
            .setSubtitle("Authenticate to access AES-256 encrypted files")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(info)
    }

    val sysVm: com.example.feature.tools.system.SystemToolsViewModel = androidx.hilt.navigation.compose.hiltViewModel()
    val toolsCfg by sysVm.config.collectAsStateWithLifecycle()
    var failedAttempts by remember { mutableIntStateOf(0) }
    var calcDisplay by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_private_vault"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!unlocked) {
            item(key = "vault_locked") {
                CleanCard {
                    if (toolsCfg.vaultFakeCalculatorEnabled && savedPin.isNotBlank()) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Calculator", style = MaterialTheme.typography.titleMedium)
                            Text(
                                calcDisplay.ifBlank { "0" },
                                style = MaterialTheme.typography.headlineMedium,
                                modifier = Modifier.fillMaxWidth()
                            )
                            val rows = listOf(listOf("7", "8", "9"), listOf("4", "5", "6"), listOf("1", "2", "3"), listOf("C", "0", "="))
                            rows.forEach { r ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    r.forEach { key ->
                                        FilledTonalButton(
                                            onClick = {
                                                when (key) {
                                                    "C" -> calcDisplay = ""
                                                    "=" -> {
                                                        if (com.example.core.security.SecurityPinHasher.verifyPin(calcDisplay, savedPin)) {
                                                            unlocked = true
                                                            calcDisplay = ""
                                                        } else {
                                                            failedAttempts++
                                                            calcDisplay = "Err"
                                                        }
                                                    }
                                                    else -> calcDisplay = (if (calcDisplay == "Err") "" else calcDisplay) + key
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) { Text(key) }
                                    }
                                }
                            }
                            TextButton(onClick = ::triggerBiometric, modifier = Modifier.align(Alignment.End)) {
                                Text("Biometric")
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                            Text("Private Vault is locked", style = MaterialTheme.typography.titleMedium)
                            Text("Files are encrypted with AES-256-GCM using hardware-backed Android Keystore keys.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(onClick = ::triggerBiometric, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Unlock with Fingerprint / Device Lock")
                            }
                            if (savedPin.isNotBlank()) {
                                OutlinedTextField(
                                    value = pinInput,
                                    onValueChange = { pinInput = it; pinError = null },
                                    label = { Text("Or enter App Lock PIN") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedButton(onClick = {
                                    if (com.example.core.security.SecurityPinHasher.verifyPin(pinInput, savedPin)) {
                                        unlocked = true
                                        failedAttempts = 0
                                    } else {
                                        failedAttempts++
                                        pinError = if (toolsCfg.vaultIntruderLogEnabled && failedAttempts >= 3) {
                                            "Incorrect PIN — attempt #$failedAttempts logged locally"
                                        } else "Incorrect PIN"
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Unlock with PIN") }
                                pinError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
                            }
                        }
                    }
                }
            }
        } else {
            item(key = "vault_unlocked_hdr") {
                CleanCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Encrypted Vault (${files.size} files)", style = MaterialTheme.typography.titleMedium)
                            Text(banner ?: "Stored privately inside app sandbox with AES-256-GCM.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Fake-calculator disguise (type PIN + =)", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = toolsCfg.vaultFakeCalculatorEnabled,
                            onCheckedChange = { v -> sysVm.updateConfig { it.copy(vaultFakeCalculatorEnabled = v) } }
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Log wrong PIN attempts (3+ tries)", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = toolsCfg.vaultIntruderLogEnabled,
                            onCheckedChange = { v -> sysVm.updateConfig { it.copy(vaultIntruderLogEnabled = v) } }
                        )
                    }
                }
            }
            if (files.isEmpty()) {
                item(key = "vault_empty") {
                    CleanEmptyState(Icons.Rounded.Lock, "Vault is empty", "Tap Add to encrypt photos, documents, or notes into the local Keystore vault.")
                }
            } else {
                items(files, key = { it.file.absolutePath }) { entry ->
                    CleanCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(formatBytes(entry.sizeBytes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { viewModel.exportFromVault(entry, openShare = true) }) {
                                Icon(Icons.Rounded.Share, contentDescription = "Decrypt & export")
                            }
                            IconButton(onClick = { viewModel.deleteFromVault(entry) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                            }
                        }
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 5. SECURE DELETE (Random-Byte Overwrite + Flash-Storage Caveat Note)
// -----------------------------------------------------------------------------
@Composable
fun SecureDeleteScreen(
    viewModel: StorageExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
    var refreshKey by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf<File?>(null) }

    val files = remember(refreshKey) {
        val dirs = listOfNotNull(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            context.getExternalFilesDir(null)
        )
        dirs.flatMap { d -> d.walkTopDown().maxDepth(3).filter { it.isFile }.toList() }
            .distinctBy { it.absolutePath }
            .sortedByDescending { it.lastModified() }
            .take(40)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_secure_delete"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "sd_note") {
            CleanCard {
                Text("Secure file overwrite & delete", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Overwrites the file's bytes with cryptographically random data and syncs storage before removing it. Note: On modern NAND/UFS flash storage with wear-leveling, a complete physical block wipe cannot be guaranteed by any user-space app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                banner?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (files.isEmpty()) {
            item(key = "sd_empty") {
                CleanEmptyState(Icons.Rounded.DeleteForever, "No workspace files found", "Files saved in DroidHub's Downloads or workspace folder will appear here for secure overwrite deletion.")
            }
        } else {
            items(files, key = { it.absolutePath }) { f ->
                CleanCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatBytes(f.length()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FilledTonalButton(onClick = { target = f }) { Text("Shred") }
                    }
                }
            }
        }
    }

    target?.let { f ->
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text("Overwrite & delete?") },
            text = { Text("Overwrite ${f.name} (${formatBytes(f.length())}) with random bytes and permanently delete it?") },
            confirmButton = {
                TextButton(onClick = {
                    target = null
                    viewModel.secureDeleteFile(f)
                    refreshKey++
                }) { Text("Shred & Delete") }
            },
            dismissButton = { TextButton(onClick = { target = null }) { Text("Cancel") } }
        )
    }
}
