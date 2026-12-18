package com.example.feature.downloader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DsColors
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloaderDiagnosticsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DownloaderViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val diag by viewModel.diagnostics.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Downloader Diagnostics", style = DsType.screenTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("downloader_diag_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars),
            contentPadding = PaddingValues(DsSpace.lg),
            verticalArrangement = Arrangement.spacedBy(DsSpace.md)
        ) {
            item {
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Engine Actions", style = DsType.titleMedium)
                    Spacer(Modifier.height(DsSpace.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                    ) {
                        Button(
                            onClick = {
                                val report = viewModel.buildDiagnosticsReport()
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Downloader Diagnostics", report))
                                scope.launch { snackbarHostState.showSnackbar("Diagnostics report copied.") }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("downloader_diag_copy_btn")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy report")
                        }
                    }
                    Spacer(Modifier.height(DsSpace.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                    ) {
                        FilledTonalButton(
                            enabled = !diag.isInitializing && !diag.isReinstalling && !uiState.isUpdatingEngine,
                            onClick = { viewModel.reinstallEngineNow() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("downloader_diag_reinstall_btn")
                        ) {
                            if (diag.isReinstalling) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            } else {
                                Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("Reinstall engine")
                        }
                        OutlinedButton(
                            enabled = !diag.isInitializing && !diag.isReinstalling && !uiState.isUpdatingEngine,
                            onClick = { viewModel.updateEngineNow() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("downloader_diag_update_btn")
                        ) {
                            if (uiState.isUpdatingEngine || diag.isUpdating) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            } else {
                                Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("Update engine")
                        }
                    }
                    if (uiState.engineStatus.isNotBlank()) {
                        Spacer(Modifier.height(DsSpace.sm))
                        Text(
                            text = uiState.engineStatus,
                            style = DsType.bodySmall,
                            color = if (uiState.engineError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (!diag.lastError.isNullOrBlank()) {
                item {
                    DsSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                            Text("Last Real Error", style = DsType.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                        Spacer(Modifier.height(DsSpace.xs))
                        Text(
                            text = diag.lastError.orEmpty(),
                            style = DsType.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.testTag("downloader_diag_last_error")
                        )
                    }
                }
            }

            item {
                DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Runtime & Binary Status", style = DsType.titleMedium)
                        IconButton(onClick = { viewModel.initializeEngineInBackground() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Re-check initialization")
                        }
                    }
                    Spacer(Modifier.height(DsSpace.xs))
                    DiagStatusRow("Android / Device", "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", true)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DiagStatusRow("Supported ABIs", Build.SUPPORTED_ABIS.joinToString(), Build.SUPPORTED_ABIS.isNotEmpty())
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DiagStatusRow(
                        "YoutubeDL (yt-dlp)",
                        if (diag.ytdlReady) "Ready · ${diag.ytdlVersionName.ifBlank { diag.ytdlVersion }.ifBlank { "initialized" }}"
                        else diag.lastError ?: "Not initialized",
                        diag.ytdlReady
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DiagStatusRow(
                        "FFmpeg",
                        if (diag.ffmpegReady) "Ready" else diag.ffmpegError ?: "Not initialized",
                        diag.ffmpegReady
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DiagStatusRow(
                        "Aria2c",
                        if (diag.aria2cReady) "Ready" else diag.aria2cError ?: "Not initialized",
                        diag.aria2cReady
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DiagStatusRow(
                        "Native libs (${diag.nativeLibDir.substringAfterLast('/')})",
                        "python=${diag.hasLibPython}, ffmpeg=${diag.hasLibFfmpeg}, aria2c=${diag.hasLibAria2c}",
                        diag.hasLibPython && diag.hasLibFfmpeg
                    )
                }
            }

            item {
                DsSectionHeader("Engine Log (${diag.logs.size})")
            }

            if (diag.logs.isEmpty()) {
                item {
                    DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                        Text("No engine logs recorded yet.", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                itemsIndexed(
                    items = diag.logs.reversed(),
                    key = { idx, _ -> "diag_log_$idx" }
                ) { _, line ->
                    DsSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(DsSpace.md)) {
                        Text(
                            text = line,
                            style = DsType.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (line.contains("FAILED", ignoreCase = true) || line.contains("error", ignoreCase = true)) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagStatusRow(title: String, detail: String, ok: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (ok) DsColors.Success else MaterialTheme.colorScheme.error,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = DsType.bodyMedium, fontWeight = FontWeight.Medium)
            Text(detail, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
