package com.example.feature.transfer

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Message
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContactPhone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.flavor.FlavorFeatures
import com.example.core.network.LanPermissionBanner
import com.example.core.network.LanServerControlCard
import com.example.core.network.LanServerRegistry
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.feature.dashboard.ObsidianPalette
import com.example.feature.home.formatBytes

/**
 * Automatic "Getting ready…" checklist card.
 * On Android 13+, Location is marked optional so users are never unnecessarily blocked.
 */
@Composable
fun GettingReadyCardScreen(
    readiness: ReadinessState,
    onTurnOnWifi: () -> Unit,
    onTurnOnLocation: () -> Unit,
    onRequestPermissions: () -> Unit,
    onCancel: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.lg)
    ) {
        item {
            DsSurfaceCard {
                Text(
                    text = stringResource(R.string.transfer_getting_ready),
                    style = DsType.display,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(DsSpace.xs))
                Text(
                    text = stringResource(R.string.transfer_getting_ready_sub),
                    style = DsType.bodySecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(DsSpace.lg))

                ReadinessCheckRow(
                    icon = Icons.Rounded.Wifi,
                    label = stringResource(R.string.transfer_check_wifi),
                    ready = readiness.wifiOn
                )
                if (readiness.locationRequired) {
                    Spacer(Modifier.height(DsSpace.md))
                    ReadinessCheckRow(
                        icon = Icons.Rounded.LocationOn,
                        label = stringResource(R.string.transfer_check_location),
                        ready = readiness.locationOn
                    )
                }
                Spacer(Modifier.height(DsSpace.md))
                ReadinessCheckRow(
                    icon = Icons.Rounded.Security,
                    label = stringResource(R.string.transfer_check_permissions),
                    ready = readiness.permissionsGranted
                )
                Spacer(Modifier.height(DsSpace.md))
                ReadinessCheckRow(
                    icon = Icons.Rounded.Smartphone,
                    label = stringResource(R.string.transfer_check_connection),
                    ready = readiness.connectionReady
                )

                Spacer(Modifier.height(DsSpace.xl))

                when {
                    !readiness.wifiOn -> {
                        Text(
                            text = stringResource(R.string.transfer_turn_on_wifi_hint),
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        Button(
                            onClick = onTurnOnWifi,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .testTag("ready_turn_on_wifi_btn"),
                            shape = DsRadius.shapeLg
                        ) {
                            Icon(Icons.Rounded.Wifi, contentDescription = null)
                            Spacer(Modifier.width(DsSpace.sm))
                            Text(stringResource(R.string.transfer_turn_on_wifi), style = DsType.sectionTitle)
                        }
                    }

                    readiness.locationRequired && !readiness.locationOn -> {
                        Text(
                            text = stringResource(R.string.transfer_turn_on_location_hint),
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        Button(
                            onClick = onTurnOnLocation,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .testTag("ready_turn_on_location_btn"),
                            shape = DsRadius.shapeLg
                        ) {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null)
                            Spacer(Modifier.width(DsSpace.sm))
                            Text(stringResource(R.string.transfer_turn_on_location), style = DsType.sectionTitle)
                        }
                    }

                    !readiness.permissionsGranted -> {
                        Text(
                            text = stringResource(R.string.transfer_allow_permissions_hint),
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.md))
                        Button(
                            onClick = onRequestPermissions,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .testTag("ready_allow_perms_btn"),
                            shape = DsRadius.shapeLg
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null)
                            Spacer(Modifier.width(DsSpace.sm))
                            Text(stringResource(R.string.transfer_allow_permissions), style = DsType.sectionTitle)
                        }
                    }

                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(DsSpace.md))
                            Text("All set! Opening Quick Share…", style = DsType.body)
                        }
                    }
                }

                Spacer(Modifier.height(DsSpace.md))
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(stringResource(R.string.transfer_cancel))
                }
            }
        }
    }
}

@Composable
private fun ReadinessCheckRow(
    icon: ImageVector,
    label: String,
    ready: Boolean
) {
    val okColor = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (ready) okColor.copy(alpha = 0.16f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (ready) okColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(DsSpace.md))
        Text(
            text = label,
            style = DsType.body.copy(fontWeight = FontWeight.Medium),
            modifier = Modifier.weight(1f)
        )
        if (ready) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Ready",
                tint = okColor,
                modifier = Modifier.size(26.dp)
            )
        } else {
            Text(
                text = "Needed",
                style = DsType.label,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

/**
 * SHAREit-style 5-tab Send picker: Apps, Photos, Videos, Audio, Files
 * with instant Search bar, Internal Storage / SD Card switcher, multi-select checkboxes,
 * Select All, and sticky Send Now bottom bar.
 */
@Composable
fun SendPickerScreen(
    state: TransferUiState,
    selectedCount: Int,
    selectedBytes: Long,
    onSelectTab: (SendPickerTab) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectFilesStorage: (StorageDestination) -> Unit,
    onToggleItem: (String) -> Unit,
    onToggleSelectAll: () -> Unit,
    onPickFromPhone: () -> Unit,
    onPickPhotos: (() -> Unit)? = null,
    onPickFolder: (() -> Unit)? = null,
    onStartSend: () -> Unit,
    onShareViaAnyApp: (() -> Unit)? = null
) {
    val rawTabItems = state.pickerItems[state.activeSendTab].orEmpty()
    val query = state.sendSearchQuery.trim()
    val activeItems = remember(rawTabItems, query) {
        if (query.isBlank()) rawTabItems
        else rawTabItems.filter {
            it.name.contains(query, ignoreCase = true) || it.subtitle.contains(query, ignoreCase = true)
        }
    }
    val allTabSelected = activeItems.isNotEmpty() && activeItems.all { it.id in state.selectedItemIds }
    val hasSdCard = state.availableStorageDestinations.any { it.destination == StorageDestination.SD_CARD }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 5 clean SHAREit tabs: Apps, Photos, Videos, Audio, Files
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items = SendPickerTab.entries, key = { "picker_tab_${it.name}" }) { tab ->
                    val tabItems = state.pickerItems[tab].orEmpty()
                    val pickedInTab = tabItems.count { it.id in state.selectedItemIds }
                    val labelText = if (pickedInTab > 0) "${tab.title} · $pickedInTab" else "${tab.title} (${tabItems.size})"
                    val selected = state.activeSendTab == tab
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectTab(tab) },
                        label = {
                            Text(
                                text = labelText,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = sendTabIcon(tab),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = ObsidianPalette.Surface,
                            labelColor = ObsidianPalette.TextSecondary,
                            iconColor = ObsidianPalette.TextSecondary,
                            selectedContainerColor = ObsidianPalette.CatTransfer.copy(alpha = 0.18f),
                            selectedLabelColor = ObsidianPalette.CatTransfer,
                            selectedLeadingIconColor = ObsidianPalette.CatTransfer
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = ObsidianPalette.Border,
                            selectedBorderColor = ObsidianPalette.CatTransfer.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.testTag("send_tab_${tab.name.lowercase()}")
                    )
                }
            }

            // Internal Storage / SD Card switcher when on Files tab and SD Card is mounted
            if (state.activeSendTab == SendPickerTab.FILES && hasSdCard) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StorageDestination.entries.forEach { dest ->
                        val chosen = state.activeFilesStorage == dest
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (chosen) ObsidianPalette.CatTransfer.copy(alpha = 0.16f) else ObsidianPalette.Surface,
                            border = BorderStroke(
                                1.dp,
                                if (chosen) ObsidianPalette.CatTransfer.copy(alpha = 0.5f) else ObsidianPalette.Border
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectFilesStorage(dest) }
                                .testTag("files_storage_${dest.name.lowercase()}")
                        ) {
                            Text(
                                text = dest.shortLabel,
                                color = if (chosen) ObsidianPalette.CatTransfer else ObsidianPalette.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Instant search bar
            OutlinedTextField(
                value = state.sendSearchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                placeholder = {
                    Text(
                        "Search ${state.activeSendTab.title.lowercase()}…",
                        color = ObsidianPalette.TextMuted,
                        fontSize = 13.sp
                    )
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = ObsidianPalette.TextSecondary)
                },
                trailingIcon = {
                    if (state.sendSearchQuery.isNotEmpty()) {
                        androidx.compose.material3.IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = ObsidianPalette.TextSecondary)
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("send_picker_search_input")
            )

            // Quick Select All + Photo Picker / Files / Folder bar (min 48dp touch targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onToggleSelectAll,
                    modifier = Modifier.testTag("send_select_all_btn")
                ) {
                    Text(
                        text = if (allTabSelected) stringResource(R.string.transfer_clear_all)
                        else stringResource(R.string.transfer_select_all),
                        color = ObsidianPalette.CatTransfer,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (onPickPhotos != null) {
                        FilledTonalButton(
                            onClick = onPickPhotos,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.testTag("send_pick_photos_btn")
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Gallery", fontSize = 12.sp)
                        }
                    }
                    FilledTonalButton(
                        onClick = onPickFromPhone,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.testTag("send_pick_more_btn")
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Files", fontSize = 12.sp)
                    }
                    if (onPickFolder != null) {
                        FilledTonalButton(
                            onClick = onPickFolder,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.testTag("send_pick_folder_btn")
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Folder", fontSize = 12.sp)
                        }
                    }
                }
            }

            if (state.customPickedFiles.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianPalette.CatTransfer.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ObsidianPalette.CatTransfer.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "+ ${state.customPickedFiles.size} extra file${if (state.customPickedFiles.size == 1) "" else "s"} attached from storage",
                        style = DsType.label,
                        color = ObsidianPalette.CatTransfer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        if (state.isLoadingPicker) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ObsidianPalette.CatTransfer)
            }
        } else if (activeItems.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = sendTabIcon(state.activeSendTab),
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                        tint = ObsidianPalette.TextMuted
                    )
                    Text(
                        text = if (query.isNotBlank()) "No matches for \"$query\""
                        else "No ${state.activeSendTab.title.lowercase()} found here.",
                        color = ObsidianPalette.TextSecondary,
                        fontSize = 14.sp
                    )
                    FilledTonalButton(onClick = onPickFromPhone) {
                        Text("Pick from Phone Storage")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(activeItems, key = { it.id }) { item ->
                    val checked = item.id in state.selectedItemIds
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onToggleItem(item.id) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (checked) ObsidianPalette.CatTransfer.copy(alpha = 0.14f)
                        else ObsidianPalette.Surface,
                        border = BorderStroke(
                            1.dp,
                            if (checked) ObsidianPalette.CatTransfer.copy(alpha = 0.55f) else ObsidianPalette.Border
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.thumbnailUri != null && (item.tab == SendPickerTab.PHOTOS || item.tab == SendPickerTab.VIDEOS)) {
                                AsyncImage(
                                    model = item.thumbnailUri,
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ObsidianPalette.SubCard)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ObsidianPalette.CatTransfer.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = sendTabIcon(item.tab),
                                        contentDescription = null,
                                        tint = ObsidianPalette.CatTransfer,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    color = ObsidianPalette.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatBytes(item.sizeBytes)}${if (item.subtitle.isNotBlank()) " · ${item.subtitle}" else ""}",
                                    color = ObsidianPalette.TextSecondary,
                                    fontSize = 11.5.sp,
                                    maxLines = 1
                                )
                            }
                            Checkbox(checked = checked, onCheckedChange = { onToggleItem(item.id) })
                        }
                    }
                }
            }
        }

        // Sticky Obsidian Bottom Bar: selected count + total MB/GB + bold Send Now button
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ObsidianPalette.Surface,
            border = BorderStroke(1.dp, ObsidianPalette.Border)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (selectedCount == 0) "Select items to send"
                        else "$selectedCount selected · ${formatBytes(selectedBytes)}",
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (selectedCount == 0) "Tap items above or browse storage"
                        else "Direct Wi-Fi · Zero mobile data",
                        color = ObsidianPalette.TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
                Spacer(Modifier.width(8.dp))
                if (onShareViaAnyApp != null && selectedCount > 0) {
                    OutlinedButton(
                        onClick = onShareViaAnyApp,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("send_picker_any_app_btn"),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Text("Any App", fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Button(
                    onClick = onStartSend,
                    enabled = selectedCount > 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianPalette.CatTransfer,
                        contentColor = ObsidianPalette.Background
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("send_picker_go_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Send Now", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Obsidian SHAREit-style Radar Discovery & QR Pairing screen:
 * - Receiver shows pulsing emerald radar + inline QR code + 4-digit pairing code + "Save To" destination pill
 * - Sender shows pulsing cyan radar + discovered nearby devices + prominent "Scan QR Code" button + Direct Wi-Fi
 */
@Composable
fun RadarDiscoveryScreen(
    title: String,
    subtitle: String,
    friendlyName: String,
    activeTransportLabel: String,
    isCreatingDirectLink: Boolean,
    isReceiver: Boolean,
    nearbyPeers: List<NearbyTransferPeer>,
    showTapConnectHint: Boolean,
    hasQrReady: Boolean,
    qrBitmap: android.graphics.Bitmap? = null,
    pairingCode: String = "",
    quickShareWebPort: Int = 0,
    storageDestination: StorageDestination = StorageDestination.INTERNAL,
    availableStorageDestinations: List<StorageRootInfo> = emptyList(),
    lastSaveDirDisplay: String = "Internal Storage/Download/A2Z-DroidHub",
    onSelectStorageDestination: (StorageDestination) -> Unit = {},
    onEditName: (String) -> Unit,
    onTapPeer: (NearbyTransferPeer) -> Unit,
    onShowCode: () -> Unit,
    onScanCode: () -> Unit,
    onEnterCode: () -> Unit,
    onCreateDirectLink: () -> Unit,
    onShowSnackbar: (String) -> Unit = {},
    onRequestLanPermissions: () -> Unit = {}
) {
    val context = LocalContext.current
    val missingLanPerms = remember(quickShareWebPort) { LanServerRegistry.missingLanPermissions(context) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember(friendlyName) { mutableStateOf(friendlyName) }

    val transition = rememberInfiniteTransition(label = "radar_pulse")
    val pulse1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse1"
    )
    val pulse2 by transition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse2"
    )
    val accentColor = if (isReceiver) ObsidianPalette.CatBattery else ObsidianPalette.CatTransfer

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Live transport pill
        if (activeTransportLabel.isNotBlank()) {
            item {
                Surface(
                    shape = CircleShape,
                    color = ObsidianPalette.Surface,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Text(
                            text = activeTransportLabel,
                            color = ObsidianPalette.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title,
                    color = ObsidianPalette.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = ObsidianPalette.TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        if (showTapConnectHint) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accentColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.transfer_tap_connect_popup),
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        // Receiver: inline QR code + 4-digit pairing code + "Save To" destination pill
        if (isReceiver && qrBitmap != null) {
            item(key = "receiver_inline_qr") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = ObsidianPalette.Surface,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "Receiver QR Code",
                                modifier = Modifier
                                    .size(184.dp)
                                    .padding(10.dp)
                            )
                        }
                        if (pairingCode.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = accentColor.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = "Pairing Code · $pairingCode",
                                    color = accentColor,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.5.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Text(
                            text = "Scan this QR from the sending phone, or connect both phones to the same Wi-Fi or local phone Hotspot.",
                            color = ObsidianPalette.TextSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            // Animated 60fps pulsing radar rings
            item(key = "radar_rings") {
                Box(
                    modifier = Modifier.size(164.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val maxR = size.minDimension / 2f
                        val p2 = pulse2 % 1f
                        drawCircle(
                            color = accentColor.copy(alpha = (1f - pulse1) * 0.42f),
                            radius = maxR * (0.28f + 0.72f * pulse1),
                            style = Stroke(width = 3.dp.toPx())
                        )
                        drawCircle(
                            color = accentColor.copy(alpha = (1f - p2) * 0.42f),
                            radius = maxR * (0.28f + 0.72f * p2),
                            style = Stroke(width = 3.dp.toPx())
                        )
                        drawCircle(
                            color = accentColor.copy(alpha = 0.12f),
                            radius = maxR * 0.44f
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .background(accentColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NearMe,
                            contentDescription = null,
                            tint = ObsidianPalette.Background,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }
        }

        // Receiver Save To destination pill
        if (isReceiver) {
            item(key = "receiver_save_to") {
                StorageDestinationPill(
                    selected = storageDestination,
                    available = availableStorageDestinations,
                    displayPath = lastSaveDirDisplay,
                    onSelect = onSelectStorageDestination
                )
            }
        }

        // Editable device name pill
        item {
            Surface(
                shape = CircleShape,
                color = ObsidianPalette.Surface,
                border = BorderStroke(1.dp, ObsidianPalette.Border),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { showRenameDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
                    Text(friendlyName, color = ObsidianPalette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.transfer_edit_name),
                        modifier = Modifier.size(14.dp),
                        tint = accentColor
                    )
                }
            }
        }

        // Discovered nearby phones (1-tap cards)
        if (nearbyPeers.isNotEmpty()) {
            item {
                Text(
                    text = if (isReceiver) "NEARBY SENDERS · TAP TO RECEIVE" else "NEARBY DEVICES · TAP TO SEND",
                    color = ObsidianPalette.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            items(nearbyPeers, key = { it.id }) { peer ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onTapPeer(peer) }
                        .testTag("nearby_peer_${peer.id}"),
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianPalette.Surface,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Smartphone,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = peer.friendlyName,
                                color = ObsidianPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (peer.role == "RECEIVER") "Ready to receive · Tap to send now"
                                else "Ready to send · Tap to receive now",
                                color = ObsidianPalette.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = accentColor
                        ) {
                            Text(
                                text = if (peer.role == "RECEIVER") "Send" else "Get",
                                color = ObsidianPalette.Background,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        } else if (!isReceiver) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianPalette.Surface,
                    border = BorderStroke(1.dp, ObsidianPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Open Receive on the other phone (same Wi-Fi or local Hotspot). If your router hides nearby devices, use Scan QR Code, Enter PIN, or Direct Wi-Fi below.",
                        color = ObsidianPalette.TextSecondary,
                        fontSize = 12.5.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        // Primary pairing buttons: Prominent Scan QR Code + Show QR
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onScanCode,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = ObsidianPalette.Background
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("radar_scan_code_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan QR Code", fontWeight = FontWeight.Bold)
                }
                if (hasQrReady && !isReceiver) {
                    FilledTonalButton(
                        onClick = onShowCode,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("radar_show_code_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("My QR", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Secondary actions: Enter 4-digit Code + Direct Wi-Fi / Hotspot on Sender
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onEnterCode,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("radar_enter_code_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Dialpad, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Enter PIN", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!isReceiver) {
                    FilledTonalButton(
                        onClick = onCreateDirectLink,
                        enabled = !isCreatingDirectLink,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("radar_direct_wifi_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (isCreatingDirectLink) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Direct Wi-Fi", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (missingLanPerms.isNotEmpty()) {
            item(key = "quick_share_lan_perm") {
                LanPermissionBanner(
                    missingPermissions = missingLanPerms,
                    onRequestPermissions = onRequestLanPermissions
                )
            }
        }

        if (quickShareWebPort > 0) {
            item(key = "quick_share_http_bridge_card") {
                LanServerControlCard(
                    serviceId = LanServerRegistry.SERVICE_QUICK_SHARE,
                    serviceLabel = "Quick Share over Wi-Fi",
                    activePort = quickShareWebPort,
                    qrGenerator = { url -> TransferCrypto.generateQrBitmap(url) },
                    onNotify = onShowSnackbar,
                    initiallyExpanded = false,
                    onRequestDirectHotspot = if (!isReceiver) onCreateDirectLink else null
                )
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = ObsidianPalette.Surface,
            title = { Text(stringResource(R.string.transfer_your_phone_name), color = ObsidianPalette.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("Phone name") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onEditName(renameInput)
                    showRenameDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Quick Share-style incoming approval card shown on receiver with matching PIN & storage check.
 */
@Composable
fun ApprovalOfferScreen(
    offer: IncomingTransferOffer,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(DsSpace.lg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        DsSurfaceCard {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .align(Alignment.CenterHorizontally),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.NearMe,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(Modifier.height(DsSpace.md))
            Text(
                text = if (offer.mode == "PHONE_CLONE") "Incoming Phone Clone" else "Incoming Quick Share",
                style = DsType.label,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(DsSpace.xs))
            Text(
                text = "${offer.senderName} wants to send ${offer.fileCount} file${if (offer.fileCount == 1) "" else "s"} (${formatBytes(offer.totalBytes)})",
                style = DsType.screenTitle,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            if (offer.verificationPin.isNotBlank()) {
                Spacer(Modifier.height(DsSpace.md))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = "PIN ${offer.verificationPin.chunked(3).joinToString(" ")}",
                        style = DsType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = DsSpace.lg, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.height(DsSpace.md))

            if (!offer.hasEnoughSpace) {
                Surface(
                    shape = DsRadius.shapeSm,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(DsSpace.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Spacer(Modifier.width(DsSpace.sm))
                        Text(
                            text = "Low storage: only ${formatBytes(offer.freeSpaceBytes)} free, but ${formatBytes(offer.totalBytes)} is needed.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
                Spacer(Modifier.height(DsSpace.md))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DsSpace.md)
            ) {
                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier.weight(1f).height(54.dp).testTag("offer_decline_btn"),
                    shape = DsRadius.shapeLg
                ) {
                    Text(stringResource(R.string.transfer_decline), style = DsType.sectionTitle)
                }
                Button(
                    onClick = onAccept,
                    modifier = Modifier.weight(1f).height(54.dp).testTag("offer_accept_btn"),
                    shape = DsRadius.shapeLg
                ) {
                    Text(stringResource(R.string.transfer_accept), style = DsType.sectionTitle)
                }
            }
        }
    }
}

/**
 * Live Animated Transfer Screen:
 * - Step-by-step pipeline (Connecting -> Handshaking -> Transferring -> Verifying -> Done)
 * - 60fps circular progress ring + animated horizontal transfer wave
 * - Live MB/s speed, transferred vs total size, ETA, per-file live checkmark queue, Pause & Cancel
 */
@Composable
fun TransferProgressRingScreen(
    isSending: Boolean,
    isPaused: Boolean,
    progress: LiveTransferProgress,
    isClone: Boolean = false,
    onTogglePause: () -> Unit,
    onCancel: () -> Unit
) {
    val fraction = if (progress.totalBytes > 0) {
        (progress.transferredBytes.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val pct = (fraction * 100).toInt()
    val accentColor = when {
        isClone -> ObsidianPalette.CatApps
        isSending -> ObsidianPalette.CatTransfer
        else -> ObsidianPalette.CatBattery
    }
    val activeStep = if (progress.isVerifying) 3 else 2

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item(key = "pipeline_stepper") {
            TransferPipelineStepper(activeStepIndex = activeStep, accent = accentColor)
        }

        if (isClone) {
            item(key = "clone_bridge") {
                PhoneCloneBridgeVisual(isSending = isSending, isPaused = isPaused)
            }
        }

        item(key = "progress_ring_card") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ObsidianPalette.Surface,
                border = BorderStroke(1.dp, ObsidianPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(modifier = Modifier.size(182.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 13.dp.toPx()
                            drawArc(
                                color = ObsidianPalette.Border,
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = accentColor,
                                startAngle = -90f,
                                sweepAngle = (360f * fraction).coerceAtLeast(6f),
                                useCenter = false,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "$pct%",
                                color = ObsidianPalette.TextPrimary,
                                fontSize = 36.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isPaused) "Paused" else "${"%.1f".format(progress.speedMbps)} MB/s",
                                color = accentColor,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    AnimatedTransferWaveBar(accent = accentColor, isPaused = isPaused)

                    val laneText = if (progress.activeLanes > 1) {
                        "${progress.activeLanes} parallel lanes · AES-256 + SHA-256"
                    } else {
                        "Direct stream · AES-256 + SHA-256"
                    }
                    Surface(
                        shape = CircleShape,
                        color = accentColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                        modifier = Modifier.testTag("transfer_lane_integrity_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = "Encryption and SHA-256 integrity",
                                tint = accentColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = laneText,
                                color = accentColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }

                    val verb = when {
                        progress.isVerifying -> "Verifying SHA-256"
                        isSending -> "Sending"
                        else -> "Receiving"
                    }
                    val currentIdx = (progress.completedFiles + 1).coerceAtMost(progress.totalFiles.coerceAtLeast(1))
                    Text(
                        text = "$verb $currentIdx of ${progress.totalFiles.coerceAtLeast(1)} files",
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${formatBytes(progress.transferredBytes)} / ${formatBytes(progress.totalBytes)} · ${if (isPaused) "Paused" else formatPlainEta(progress.etaSeconds)}",
                        color = ObsidianPalette.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        item(key = "live_file_queue") {
            LiveFileQueueCard(progress = progress, isClone = isClone)
        }

        item(key = "controls") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FilledTonalButton(
                    onClick = onTogglePause,
                    modifier = Modifier.weight(1f).height(52.dp).testTag("transfer_pause_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPaused) stringResource(R.string.transfer_resume) else stringResource(R.string.transfer_pause))
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f).height(52.dp).testTag("transfer_cancel_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(stringResource(R.string.transfer_cancel), color = ObsidianPalette.CatMedia)
                }
            }
        }
    }
}

/**
 * Done screen (supports Send Done, Receive Done with 1-tap APK Install & Open Folder,
 * and Phone Clone Summary with Open Received Folder, Import Contacts (.vcf), and Install Cloned Apps).
 */
@Composable
fun TransferDoneScreen(
    state: TransferUiState,
    onSendMore: () -> Unit,
    onDone: () -> Unit,
    onOpenFiles: () -> Unit,
    onInstallApk: (java.io.File) -> Unit,
    onImportContacts: () -> Unit = {},
    onRequestDefaultSms: () -> Unit,
    onInstallAllApps: () -> Unit,
    onRetryRestore: () -> Unit
) {
    val isSender = state.flow == TransferFlowType.SEND || state.flow == TransferFlowType.CLONE_OLD
    val isCloneNew = state.flow == TransferFlowType.CLONE_NEW

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item(key = "done_stepper") {
            TransferPipelineStepper(activeStepIndex = 4, accent = ObsidianPalette.CatBattery)
        }

        item(key = "done_hero") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ObsidianPalette.Surface,
                border = BorderStroke(1.dp, ObsidianPalette.CatBattery.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Transfer Complete",
                        tint = ObsidianPalette.CatBattery,
                        modifier = Modifier.size(72.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (isSender) "${state.progress.completedFiles} files sent"
                        else "${state.progress.verifiedOk} files received",
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isSender) {
                            val avgSpeed = if (state.progress.speedMbps > 0.05) " · ${"%.1f".format(state.progress.speedMbps)} MB/s" else ""
                            "Verified with SHA-256$avgSpeed · Everything arrived safely."
                        } else {
                            "SHA-256 verified · Saved to ${state.lastSaveDirDisplay}"
                        },
                        color = ObsidianPalette.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    if (state.progress.verificationFailed > 0) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = ObsidianPalette.CatMedia.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, ObsidianPalette.CatMedia.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "${state.progress.verificationFailed} file(s) failed integrity check and were skipped",
                                color = ObsidianPalette.CatMedia,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        if (isCloneNew) {
            item(key = "clone_summary") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = ObsidianPalette.Surface,
                    border = BorderStroke(1.dp, ObsidianPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Phone Clone Summary",
                            color = ObsidianPalette.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (state.isRestoring) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = ObsidianPalette.CatBattery)
                                Spacer(Modifier.width(10.dp))
                                Text("Organizing contacts, apps & files…", color = ObsidianPalette.TextSecondary, fontSize = 13.sp)
                            }
                        } else {
                            state.restoreResults.forEach { res ->
                                val line = buildString {
                                    append("Copied ${res.restored} ${res.category.label.lowercase()}")
                                    if (res.skipped > 0) append(", ${res.skipped} skipped")
                                    if (res.failed > 0) append(", ${res.failed} need attention")
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (res.failed == 0) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (res.failed == 0) ObsidianPalette.CatBattery else ObsidianPalette.CatStorage,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(line, color = ObsidianPalette.TextPrimary, fontSize = 13.sp)
                                }
                            }

                            // 1-tap Import Contacts (.vcf) button
                            FilledTonalButton(
                                onClick = onImportContacts,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag("clone_import_contacts_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.ContactPhone, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Import Contacts (.vcf)", fontWeight = FontWeight.SemiBold)
                            }

                            if (FlavorFeatures.isFullVersion && state.needsDefaultSmsForRestore) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ObsidianPalette.SubCard,
                                    border = BorderStroke(1.dp, ObsidianPalette.Border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(stringResource(R.string.transfer_sms_prompt_title), color = ObsidianPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
                                        Text(stringResource(R.string.transfer_sms_prompt_body), color = ObsidianPalette.TextSecondary, fontSize = 12.sp)
                                        Button(onClick = onRequestDefaultSms) {
                                            Text(stringResource(R.string.transfer_ok))
                                        }
                                    }
                                }
                            }

                            if (state.restoreResults.any { it.failed > 0 }) {
                                OutlinedButton(onClick = onRetryRestore, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.transfer_retry_failed))
                                }
                            }
                        }
                    }
                }
            }

            if (state.receivedAppBundles.isNotEmpty()) {
                item(key = "clone_apps_card") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = ObsidianPalette.Surface,
                        border = BorderStroke(1.dp, ObsidianPalette.CatApps.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "${state.receivedAppBundles.size} cloned app(s) ready to install",
                                color = ObsidianPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Button(
                                onClick = onInstallAllApps,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ObsidianPalette.CatApps,
                                    contentColor = ObsidianPalette.Background
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("clone_install_all_apps_btn"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.InstallMobile, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Install Cloned Apps", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 1-tap Install button for any received .apk file
        if (!isSender && state.receivedApkFiles.isNotEmpty()) {
            item(key = "received_apks_card") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = ObsidianPalette.Surface,
                    border = BorderStroke(1.dp, ObsidianPalette.CatTransfer.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Received APKs · 1-Tap Install",
                            color = ObsidianPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        state.receivedApkFiles.forEach { apk ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Apps, contentDescription = null, tint = ObsidianPalette.CatTransfer)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = apk.name,
                                    color = ObsidianPalette.TextPrimary,
                                    fontSize = 13.5.sp,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Button(
                                    onClick = { onInstallApk(apk) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ObsidianPalette.CatTransfer,
                                        contentColor = ObsidianPalette.Background
                                    ),
                                    modifier = Modifier.testTag("install_apk_${apk.name}")
                                ) {
                                    Text("Install", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "done_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isSender) {
                    FilledTonalButton(
                        onClick = onSendMore,
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(stringResource(R.string.transfer_send_more))
                    }
                } else {
                    FilledTonalButton(
                        onClick = onOpenFiles,
                        modifier = Modifier.weight(1f).height(52.dp).testTag("open_received_folder_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Received Folder", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Button(
                    onClick = onDone,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianPalette.CatBattery,
                        contentColor = ObsidianPalette.Background
                    ),
                    modifier = Modifier.weight(1f).height(52.dp).testTag("transfer_done_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(stringResource(R.string.transfer_done), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * 4-step Quick Share & Phone Clone guide + WhatsApp migration guide.
 */
@Composable
fun TransferHelpGuideScreen() {
    val context = LocalContext.current
    val steps = listOf(
        Triple("1. Turn on Ready to Receive", "On the receiving phone, open Transfer and flip 'Ready to receive nearby' ON (or tap Receive).", Icons.Rounded.NearMe),
        Triple("2. Pick files & tap the phone", "On the sending phone, pick photos, apps, or files and tap the nearby phone's name on radar.", Icons.Rounded.Send),
        Triple("3. No shared Wi-Fi? Use Direct Wi-Fi", "Tap 'Direct Wi-Fi' on the sending phone to show a direct QR code — no router or mobile data needed.", Icons.Rounded.WifiTethering),
        Triple("4. Accept & verify", "Tap Accept on the receiving phone. Files are AES-256 encrypted, SHA-256 verified, and saved to Downloads/DroidHub.", Icons.Rounded.CheckCircle)
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        item {
            Text(stringResource(R.string.transfer_help_title), style = DsType.display)
        }
        items(items = steps, key = { "transfer_help_${it.first}" }) { (title, desc, icon) ->
            DsSurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(DsRadius.shapeSm)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.width(DsSpace.md))
                    Column(Modifier.weight(1f)) {
                        Text(title, style = DsType.sectionTitle)
                        Spacer(Modifier.height(DsSpace.xs))
                        Text(desc, style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            DsSurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Block, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(DsSpace.sm))
                    Text("What can't be copied directly", style = DsType.sectionTitle)
                }
                Spacer(Modifier.height(DsSpace.sm))
                Text(
                    text = "Android keeps private app data protected for your security:\n" +
                        "• Bank accounts, saved logins, and private game progress (sign in again on the new phone)\n" +
                        "• WhatsApp chats (use WhatsApp's built-in Transfer Chats below)\n" +
                        "• Saved Wi-Fi passwords (sync via Google backup)",
                    style = DsType.bodySecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            DsSurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Forum, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(DsSpace.sm))
                    Text("Move WhatsApp chats", style = DsType.sectionTitle)
                }
                Spacer(Modifier.height(DsSpace.sm))
                Text(
                    text = "1. On your old phone, open WhatsApp → Settings → Chats → Transfer chats.\n" +
                        "2. Tap Start and keep both phones nearby.\n" +
                        "3. On your new phone, install WhatsApp, sign in with the same number, and scan the QR code.",
                    style = DsType.bodySecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(DsSpace.md))
                FilledTonalButton(
                    onClick = {
                        val launch = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
                        if (launch != null) {
                            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } else {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://faq.whatsapp.com/209942271778103"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open WhatsApp")
                }
            }
        }
    }
}

fun sendTabIcon(tab: SendPickerTab): ImageVector = when (tab) {
    SendPickerTab.PHOTOS -> Icons.Rounded.Image
    SendPickerTab.VIDEOS -> Icons.Rounded.Videocam
    SendPickerTab.MUSIC -> Icons.Rounded.MusicNote
    SendPickerTab.APPS -> Icons.Rounded.Apps
    SendPickerTab.FILES -> Icons.Rounded.Folder
}

fun cloneCategoryIcon(cat: CloneCategory): ImageVector = when (cat) {
    CloneCategory.CONTACTS -> Icons.Rounded.Contacts
    CloneCategory.CALL_LOGS -> Icons.Rounded.Call
    CloneCategory.SMS_MMS -> Icons.Rounded.Message
    CloneCategory.CALENDAR -> Icons.Rounded.CalendarMonth
    CloneCategory.PHOTOS -> Icons.Rounded.Image
    CloneCategory.VIDEOS -> Icons.Rounded.Videocam
    CloneCategory.MUSIC -> Icons.Rounded.MusicNote
    CloneCategory.FILES -> Icons.Rounded.Folder
    CloneCategory.APPS -> Icons.Rounded.Apps
}
