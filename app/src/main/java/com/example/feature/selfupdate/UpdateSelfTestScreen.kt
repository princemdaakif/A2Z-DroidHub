package com.example.feature.selfupdate

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ui.DsIcon
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSelfTestScreen(
    selfUpdateManager: SelfUpdateManager,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var snapshot by remember { mutableStateOf<UpdateSelfTestSnapshot?>(null) }
    var isRunning by remember { mutableStateOf(true) }

    fun runCheck(refreshRemote: Boolean) {
        scope.launch {
            isRunning = true
            snapshot = selfUpdateManager.buildSelfTestSnapshot(refreshRemote = refreshRemote)
            isRunning = false
        }
    }

    LaunchedEffect(Unit) {
        runCheck(refreshRemote = true)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Update test", style = DsType.screenTitle) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("update_test_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(DsIcon.size)
                        )
                    }
                },
                actions = {
                    IconButton(
                        enabled = !isRunning,
                        onClick = { runCheck(refreshRemote = true) },
                        modifier = Modifier.testTag("update_test_refresh_btn")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Re-run update test")
                    }
                    IconButton(
                        enabled = snapshot != null,
                        onClick = {
                            val s = snapshot ?: return@IconButton
                            val report = selfUpdateManager.formatSelfTestReport(s)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("A2Z DroidHub Update Test", report))
                            scope.launch {
                                snackbarHostState.showSnackbar("Update self-test report copied")
                            }
                        },
                        modifier = Modifier.testTag("update_test_copy_btn")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy report")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        val s = snapshot
        if (s == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text("Running update diagnostics...", style = DsType.body)
                }
            }
        } else {
            val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag("update_test_list"),
                contentPadding = PaddingValues(DsSpace.lg),
                verticalArrangement = Arrangement.spacedBy(DsSpace.md)
            ) {
                item(key = "silent_summary") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = if (s.silentUpdateAllowed) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (s.silentUpdateAllowed) Icons.Rounded.VerifiedUser else Icons.Rounded.Info,
                                contentDescription = null,
                                tint = if (s.silentUpdateAllowed) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(28.dp)
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (s.silentUpdateAllowed) {
                                        "Silent updates allowed on this phone"
                                    } else {
                                        "1-tap confirmation required on this phone"
                                    },
                                    style = DsType.sectionTitle,
                                    color = if (s.silentUpdateAllowed) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Text(
                                    text = s.silentUpdateReason,
                                    style = DsType.bodySecondary,
                                    color = if (s.silentUpdateAllowed) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                item(key = "installed_build") {
                    DsSectionHeader("Installed build & signing certificate")
                    Spacer(Modifier.height(DsSpace.xs))
                    DsSurfaceCard {
                        SelfTestKvRow("Version", "${s.installedVersionName} (${s.installedFlavor})")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        SelfTestKvRow("Installed versionCode", s.installedVersionCode.toString(), mono = true)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        SelfTestKvRow("Installer of record", s.installerDisplayName)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        SelfTestKvRow(
                            "Last updated",
                            if (s.lastUpdateTimeMs > 0L) fmt.format(Date(s.lastUpdateTimeMs)) else "Unknown"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        Column(
                            modifier = Modifier.padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Signing certificate SHA-256",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = s.installedCertSha256,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }

                item(key = "remote_release") {
                    DsSectionHeader("Latest GitHub release & asset")
                    Spacer(Modifier.height(DsSpace.xs))
                    DsSurfaceCard {
                        SelfTestKvRow("Latest release found", s.latestTagFound ?: "None found")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        SelfTestKvRow(
                            "Computed versionCode",
                            s.latestVersionCode?.toString() ?: "—",
                            mono = true
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        SelfTestKvRow("Asset chosen", s.assetChosen ?: "None")
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        SelfTestKvRow("Signature match", s.signatureMatchStatus)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        SelfTestKvRow("Check status", s.remoteCheckNote)
                    }
                }

                item(key = "permissions_status") {
                    DsSectionHeader("Install permission status")
                    Spacer(Modifier.height(DsSpace.xs))
                    DsSurfaceCard {
                        SelfTestStatusRow(
                            ok = s.canRequestPackageInstalls,
                            title = "Install unknown apps",
                            detail = if (s.canRequestPackageInstalls) "Allowed" else "Not allowed yet"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        SelfTestStatusRow(
                            ok = s.updateWithoutUserActionPermission,
                            title = "UPDATE_PACKAGES_WITHOUT_USER_ACTION",
                            detail = if (s.updateWithoutUserActionPermission) {
                                "Granted by Android"
                            } else {
                                "Not granted (requires Android 12+)"
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        SelfTestStatusRow(
                            ok = s.shizukuReady,
                            title = "Pro mode (Shizuku silent installer)",
                            detail = if (s.shizukuReady) "Ready" else "Optional — not active"
                        )
                        if (!s.canRequestPackageInstalls) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:${context.packageName}")
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { context.startActivity(intent) }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Open 'Install unknown apps' settings")
                            }
                        }
                    }
                }

                item(key = "install_log_header") {
                    DsSectionHeader("Last 10 install log lines")
                }

                if (s.installLogLines.isEmpty()) {
                    item(key = "install_log_empty") {
                        DsSurfaceCard {
                            Text(
                                text = "No self-update install attempts recorded yet.",
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = s.installLogLines,
                        key = { idx, _ -> "self_update_log_$idx" }
                    ) { _, line ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                item(key = "actions_footer") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                    ) {
                        FilledTonalButton(
                            enabled = !isRunning,
                            onClick = { runCheck(refreshRemote = true) },
                            modifier = Modifier.weight(1f).testTag("update_test_rerun_btn")
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Re-test")
                        }
                        Button(
                            onClick = {
                                val report = selfUpdateManager.formatSelfTestReport(s)
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("A2Z DroidHub Update Test", report))
                                scope.launch {
                                    snackbarHostState.showSnackbar("Update self-test report copied")
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("update_test_copy_footer_btn")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelfTestKvRow(
    label: String,
    value: String,
    mono: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.45f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            modifier = Modifier.weight(0.55f)
        )
    }
}

@Composable
private fun SelfTestStatusRow(
    ok: Boolean,
    title: String,
    detail: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
