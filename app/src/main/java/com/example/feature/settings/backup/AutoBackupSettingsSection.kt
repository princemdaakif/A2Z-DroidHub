package com.example.feature.settings.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.feature.home.formatBytes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoBackupSettingsSection(
    uiState: AutoBackupUiState,
    onSelectFrequency: (AutoBackupFrequency) -> Unit,
    onSelectRetention: (Int) -> Unit,
    onToggleChargingOnly: (Boolean) -> Unit,
    onRunBackupNow: () -> Unit,
    onRestoreSnapshot: (String) -> Unit,
    onDeleteSnapshot: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingRestore by remember { mutableStateOf<AutoBackupSnapshot?>(null) }
    val dateFmt = remember { SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault()) }

    Column(modifier = modifier.fillMaxWidth()) {
        DsSectionHeader("Automatic local backups")
        Spacer(Modifier.height(DsSpace.sm))
        DsSurfaceCard {
            Text(
                text = "Save timestamped backups inside private app storage automatically. Old snapshots beyond your limit are pruned automatically.",
                style = DsType.bodySecondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(DsSpace.md))

            Text("Schedule", style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong))
            Spacer(Modifier.height(DsSpace.xs))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DsSpace.sm),
                verticalArrangement = Arrangement.spacedBy(DsSpace.xs)
            ) {
                AutoBackupFrequency.entries.forEach { freq ->
                    FilterChip(
                        selected = uiState.config.frequency == freq,
                        onClick = { onSelectFrequency(freq) },
                        label = { Text(freq.shortLabel) },
                        modifier = Modifier.testTag("auto_backup_freq_${freq.name.lowercase(Locale.US)}")
                    )
                }
            }

            Spacer(Modifier.height(DsSpace.sm))
            Text(
                text = "Keep last ${uiState.config.retentionCount} backups",
                style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong)
            )
            Spacer(Modifier.height(DsSpace.xs))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DsSpace.sm),
                verticalArrangement = Arrangement.spacedBy(DsSpace.xs)
            ) {
                AutoBackupManager.RETENTION_OPTIONS.forEach { count ->
                    FilterChip(
                        selected = uiState.config.retentionCount == count,
                        onClick = { onSelectRetention(count) },
                        label = { Text("$count") },
                        modifier = Modifier.testTag("auto_backup_keep_$count")
                    )
                }
            }

            Spacer(Modifier.height(DsSpace.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Run only while charging", style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong))
                    Text(
                        "Saves battery during scheduled backups",
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(DsSpace.md))
                Switch(
                    checked = uiState.config.onlyWhileCharging,
                    onCheckedChange = onToggleChargingOnly,
                    modifier = Modifier.testTag("auto_backup_charging_switch")
                )
            }

            Spacer(Modifier.height(DsSpace.md))
            val statusText = when {
                uiState.config.lastError != null -> "Last error: ${uiState.config.lastError}"
                uiState.config.lastBackupAtMs > 0L -> "Last backup: ${dateFmt.format(Date(uiState.config.lastBackupAtMs))}"
                else -> "No automatic backups yet"
            }
            Text(
                text = statusText,
                style = DsType.label,
                color = if (uiState.config.lastError != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Spacer(Modifier.height(DsSpace.sm))
            Button(
                onClick = onRunBackupNow,
                enabled = !uiState.isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auto_backup_run_now_btn")
            ) {
                if (uiState.isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(DsSpace.xs))
                Text(if (uiState.isBusy) "Saving backup…" else "Back up now")
            }

            if (uiState.snapshots.isNotEmpty()) {
                Spacer(Modifier.height(DsSpace.md))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(Modifier.height(DsSpace.sm))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.xs)
                ) {
                    Icon(
                        Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Saved snapshots (${uiState.snapshots.size})",
                        style = DsType.body.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
                Spacer(Modifier.height(DsSpace.xs))
                uiState.snapshots.forEachIndexed { idx, snap ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = dateFmt.format(Date(snap.createdAtMs)),
                                style = DsType.bodySecondary.copy(fontWeight = FontWeight.Medium),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatBytes(snap.sizeBytes),
                                style = DsType.label,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { pendingRestore = snap },
                            enabled = !uiState.isBusy,
                            modifier = Modifier.testTag("auto_backup_restore_$idx")
                        ) {
                            Icon(
                                Icons.Rounded.Restore,
                                contentDescription = "Restore backup",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = { onDeleteSnapshot(snap.fileName) },
                            enabled = !uiState.isBusy,
                            modifier = Modifier.testTag("auto_backup_delete_$idx")
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete backup",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (idx < uiState.snapshots.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    }
                }
            }
        }
    }

    pendingRestore?.let { snap ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore this backup?") },
            text = {
                Text("This will restore settings, tools, DNS rules, notes, and saved lists from ${dateFmt.format(Date(snap.createdAtMs))}.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestore = null
                        onRestoreSnapshot(snap.fileName)
                    },
                    modifier = Modifier.testTag("auto_backup_confirm_restore_btn")
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
