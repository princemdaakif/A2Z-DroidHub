package com.example.feature.tools.multiboot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalDroidHubColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddIsoChooserSheet(
    onDismiss: () -> Unit,
    onPickFromPhone: () -> Unit,
    onOpenGetIso: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = palette.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Add an ISO file",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.textPrimary
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onPickFromPhone)
                    .testTag("multiboot_pick_iso_from_phone"),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = palette.navSelected)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "Pick from phone",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Choose any ISO, IMG, WIM, or EFI file",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                }
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenGetIso)
                    .testTag("multiboot_choose_official_download"),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, tint = palette.navSelected)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "Get official ISO",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Windows from Microsoft, Linux with SHA-256",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultibootAdvancedSheet(
    options: MultibootOptions,
    onDismiss: () -> Unit,
    onPartitionStyleChange: (PartitionStyle) -> Unit,
    onFileSystemChange: (IsoFileSystem) -> Unit,
    onSecureBootChange: (Boolean) -> Unit,
    onVerifyChange: (Boolean) -> Unit,
    onOpenLogs: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = palette.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Advanced options",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.textPrimary
            )
            Spacer(Modifier.height(14.dp))

            Text(
                text = "Partition style",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = palette.textPrimary
            )
            PartitionStyle.entries.forEach { style ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onPartitionStyleChange(style) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = options.partitionStyle == style,
                        onClick = { onPartitionStyleChange(style) }
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(style.label, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        Text(style.description, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = palette.divider)
            Spacer(Modifier.height(12.dp))

            Text(
                text = "File system",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = palette.textPrimary
            )
            IsoFileSystem.entries.forEach { fs ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onFileSystemChange(fs) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = options.fileSystem == fs,
                        onClick = { onFileSystemChange(fs) }
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(fs.label, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        Text(fs.description, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    }
                }
            }
            Text(
                text = "Need NTFS or ext4? Format Partition 1 on a PC after setup.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
                modifier = Modifier.padding(start = 12.dp, top = 4.dp)
            )

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = palette.divider)
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Secure Boot support",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Keeps Ventoy's official signed shim. Enroll key once in MOKManager on first PC boot.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
                Switch(
                    checked = options.secureBootEnabled,
                    onCheckedChange = onSecureBootChange
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verify after write",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Reads back boot sectors and partition headers to confirm the setup.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
                Switch(
                    checked = options.verifyAfterWrite,
                    onCheckedChange = onVerifyChange
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(
                    onClick = onOpenLogs,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("View log", color = palette.navSelected)
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Done")
                }
            }
        }
    }
}

@Composable
fun EraseDriveConfirmDialog(
    drive: UsbDriveInfo,
    options: MultibootOptions,
    onDismiss: () -> Unit,
    onConfirmErase: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val errorTint = if (palette.isDark) Color(0xFFF87171) else Color(0xFFDC2626)
    val layoutSummary = if (options.layoutMode == StorageLayoutMode.SPLIT) {
        val totalGb = drive.totalGbRounded.coerceAtLeast(2)
        val isoGb = clampIsoSplitGb(options.isoPartitionGb, totalGb)
        "Split: $isoGb GB ISOs + ${totalGb - isoGb} GB My files"
    } else {
        "All space for ISO files"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = errorTint, modifier = Modifier.size(28.dp))
        },
        title = {
            Text(
                text = "Erase this USB drive?",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${drive.displayName} (${formatStorageSize(drive.totalBytes)})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )
                Text(
                    text = "$layoutSummary • ${options.partitionStyle.shortLabel} • ${options.fileSystem.label}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
                Text(
                    text = "Everything on this USB drive will be erased permanently. Your phone storage will never be touched.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = errorTint
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = onConfirmErase,
                colors = ButtonDefaults.buttonColors(containerColor = errorTint, contentColor = Color.White),
                modifier = Modifier.testTag("multiboot_confirm_erase_button")
            ) {
                Text("Erase & set up")
            }
        }
    )
}

@Composable
fun MultibootLogsDialog(
    logs: List<MultibootLogEntry>,
    onDismiss: () -> Unit,
    onCopyLogs: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Multiboot USB log") },
        text = {
            val content = if (logs.isEmpty()) "No log entries yet." else logs.joinToString("\n") { it.formatLine() }
            Text(
                text = content,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = palette.textSecondary,
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
            )
        },
        dismissButton = {
            TextButton(onClick = onCopyLogs) { Text("Copy") }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun VentoyCreditDialog(
    installedVersion: String?,
    onDismiss: () -> Unit,
    onOpenSource: () -> Unit,
    onOpenLicense: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(VENTOY_LICENSE_LABEL) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Multiboot USB downloads and writes the official unmodified Ventoy boot files directly from Ventoy's GitHub releases, verified with SHA-256."
                )
                if (!installedVersion.isNullOrBlank()) {
                    Text("Latest fetched version: $installedVersion", fontWeight = FontWeight.SemiBold)
                }
                Text("Ventoy is free and open-source software by longpanda, licensed under the GNU General Public License v3.0.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onOpenSource) { Text("Source on GitHub") }
                    TextButton(onClick = onOpenLicense) { Text("GPL v3.0") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
