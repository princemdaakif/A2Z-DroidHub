package com.example.feature.transfer

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContactPhone
import androidx.compose.material.icons.rounded.Contacts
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.flavor.FlavorFeatures
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubChip
import com.example.core.ui.DroidHubDialog
import com.example.core.ui.DroidHubEmptyState
import com.example.core.ui.DroidHubIconBox
import com.example.core.ui.DroidHubPrimaryButton
import com.example.core.ui.DroidHubSearchBar
import com.example.core.ui.DroidHubSecondaryButton
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import com.example.feature.home.formatBytes
import kotlinx.coroutines.delay

@Composable
fun GettingReadyCardScreen(
    readiness: ReadinessState,
    onTurnOnWifi: () -> Unit,
    onTurnOnLocation: () -> Unit,
    onRequestPermissions: () -> Unit,
    onCancel: () -> Unit
) {
    val t = droidHubTokens()
    Column(
        modifier = Modifier.fillMaxSize().background(t.background).padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        DroidHubCard(shape = DroidHubShapes.Hero, contentPadding = PaddingValues(22.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DroidHubIconBox(
                    icon = if (readiness.locationRequired && !readiness.locationOn) Icons.Rounded.LocationOn else Icons.Rounded.NearMe,
                    tint = t.accent,
                    size = 62.dp,
                    iconSize = 30.dp
                )

                when {
                    !readiness.permissionsGranted -> {
                        Text("Allow nearby scan", style = DroidHubType.pageTitle, color = t.textPrimary, textAlign = TextAlign.Center)
                        Text(
                            text = "Needed so DroidHub can find nearby phones automatically without a PIN.",
                            style = DroidHubType.body,
                            color = t.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        DroidHubPrimaryButton(
                            label = "Allow nearby scan",
                            icon = Icons.Rounded.Security,
                            onClick = onRequestPermissions,
                            modifier = Modifier.fillMaxWidth().testTag("ready_allow_perms_btn")
                        )
                    }
                    readiness.locationRequired && !readiness.locationOn -> {
                        Text("Turn on Location", style = DroidHubType.pageTitle, color = t.textPrimary, textAlign = TextAlign.Center)
                        Text(
                            text = "Android requires Location to discover nearby phones on this version.",
                            style = DroidHubType.body,
                            color = t.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        DroidHubPrimaryButton(
                            label = "Turn on Location",
                            icon = Icons.Rounded.LocationOn,
                            onClick = onTurnOnLocation,
                            modifier = Modifier.fillMaxWidth().testTag("ready_turn_on_location_btn")
                        )
                    }
                    else -> {
                        CircularProgressIndicator(color = t.accent, modifier = Modifier.size(30.dp), strokeWidth = 2.5.dp)
                        Text("Starting nearby scan…", style = DroidHubType.cardTitle, color = t.textPrimary)
                    }
                }

                TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.transfer_cancel), color = t.textSecondary)
                }
            }
        }
    }
}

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
    val t = droidHubTokens()
    val rawTabItems = state.pickerItems[state.activeSendTab].orEmpty()
    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(state.sendSearchQuery) {
        val q = state.sendSearchQuery.trim()
        if (q.isEmpty()) debouncedQuery = ""
        else {
            delay(400L)
            debouncedQuery = q
        }
    }
    val activeItems = remember(rawTabItems, debouncedQuery) {
        if (debouncedQuery.isBlank()) rawTabItems
        else rawTabItems.filter {
            it.name.contains(debouncedQuery, ignoreCase = true) || it.subtitle.contains(debouncedQuery, ignoreCase = true)
        }
    }
    val allTabSelected = activeItems.isNotEmpty() && activeItems.all { it.id in state.selectedItemIds }
    val hasSdCard = state.availableStorageDestinations.any { it.destination == StorageDestination.SD_CARD }

    Column(modifier = Modifier.fillMaxSize().background(t.background)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items = SendPickerTab.entries, key = { "picker_tab_${it.name}" }) { tab ->
                    val tabItems = state.pickerItems[tab].orEmpty()
                    val pickedInTab = tabItems.count { it.id in state.selectedItemIds }
                    val labelText = if (pickedInTab > 0) "${tab.title} · $pickedInTab" else "${tab.title} (${tabItems.size})"
                    DroidHubChip(
                        label = labelText,
                        selected = state.activeSendTab == tab,
                        icon = sendTabIcon(tab),
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.testTag("send_tab_${tab.name.lowercase()}")
                    )
                }
            }

            if (state.activeSendTab == SendPickerTab.FILES && hasSdCard) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StorageDestination.entries.forEach { dest ->
                        val chosen = state.activeFilesStorage == dest
                        DroidHubChip(
                            label = dest.shortLabel,
                            selected = chosen,
                            onClick = { onSelectFilesStorage(dest) },
                            modifier = Modifier.weight(1f).testTag("files_storage_${dest.name.lowercase()}")
                        )
                    }
                }
            }

            DroidHubSearchBar(
                query = state.sendSearchQuery,
                onQueryChange = onSearchQueryChange,
                placeholder = "Search ${state.activeSendTab.title.lowercase()}…",
                testTag = "send_picker_search_input"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onToggleSelectAll,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("send_select_all_btn")
                ) {
                    Text(
                        text = if (allTabSelected) stringResource(R.string.transfer_clear_all) else stringResource(R.string.transfer_select_all),
                        style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = t.accent
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (onPickPhotos != null) {
                        DroidHubSecondaryButton(
                            label = "Gallery",
                            onClick = onPickPhotos,
                            modifier = Modifier.testTag("send_pick_photos_btn")
                        )
                    }
                    DroidHubSecondaryButton(
                        label = "Files",
                        onClick = onPickFromPhone,
                        modifier = Modifier.testTag("send_pick_more_btn")
                    )
                    if (onPickFolder != null) {
                        DroidHubSecondaryButton(
                            label = "Folder",
                            onClick = onPickFolder,
                            modifier = Modifier.testTag("send_pick_folder_btn")
                        )
                    }
                }
            }

            if (state.customPickedFiles.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DroidHubShapes.InnerCard)
                        .background(t.accent.copy(alpha = t.iconBoxAlpha))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "+ ${state.customPickedFiles.size} extra file${if (state.customPickedFiles.size == 1) "" else "s"} attached",
                        style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium),
                        color = t.accent
                    )
                }
            }
        }

        when {
            state.isLoadingPicker -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = t.accent)
            }
            activeItems.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                DroidHubEmptyState(
                    icon = sendTabIcon(state.activeSendTab),
                    title = if (debouncedQuery.isNotBlank()) "No matches found" else "Nothing here yet",
                    description = if (debouncedQuery.isNotBlank()) "No matches for \"$debouncedQuery\"."
                    else "No ${state.activeSendTab.title.lowercase()} found here.",
                    actionLabel = "Pick from storage",
                    onAction = onPickFromPhone
                )
            }
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(activeItems, key = { it.id }) { item ->
                    val checked = item.id in state.selectedItemIds
                    DroidHubCard(
                        color = if (checked) t.accent.copy(alpha = if (t.isDark) 0.16f else 0.08f) else t.card,
                        contentPadding = PaddingValues(10.dp),
                        onClick = { onToggleItem(item.id) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (item.thumbnailUri != null && (item.tab == SendPickerTab.PHOTOS || item.tab == SendPickerTab.VIDEOS)) {
                                AsyncImage(
                                    model = item.thumbnailUri,
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(t.cardSub)
                                )
                            } else {
                                DroidHubIconBox(icon = sendTabIcon(item.tab), tint = t.accent, size = 46.dp, iconSize = 22.dp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.name, style = DroidHubType.itemTitle, color = t.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${formatBytes(item.sizeBytes)}${if (item.subtitle.isNotBlank()) " · ${item.subtitle}" else ""}",
                                    style = DroidHubType.caption,
                                    color = t.textSecondary,
                                    maxLines = 1
                                )
                            }
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggleItem(item.id) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = t.heroCard,
                                    checkmarkColor = Color.White,
                                    uncheckedColor = t.textMuted
                                )
                            )
                        }
                    }
                }
            }
        }

        Surface(modifier = Modifier.fillMaxWidth(), color = t.card) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (selectedCount == 0) "Select items" else "$selectedCount · ${formatBytes(selectedBytes)}",
                        style = DroidHubType.itemTitle,
                        color = t.textPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = if (selectedCount == 0) "Tap items above" else "Offline over Wi-Fi",
                        style = DroidHubType.caption,
                        color = t.textSecondary,
                        maxLines = 1
                    )
                }
                if (onShareViaAnyApp != null && selectedCount > 0) {
                    DroidHubSecondaryButton(
                        label = "Any app",
                        onClick = onShareViaAnyApp,
                        modifier = Modifier.testTag("send_picker_any_app_btn")
                    )
                }
                DroidHubPrimaryButton(
                    label = "Send now",
                    icon = Icons.Rounded.Send,
                    enabled = selectedCount > 0,
                    onClick = onStartSend,
                    modifier = Modifier.testTag("send_picker_go_btn")
                )
            }
        }
    }
}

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
    onRequestLanPermissions: () -> Unit = {},
    isClone: Boolean = false
) {
    val t = droidHubTokens()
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
    val accentColor = when {
        isClone && !isReceiver -> if (t.isDark) Color(0xFF9198FF) else Color(0xFF5B4BDB)
        isReceiver -> t.success
        else -> t.accent
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(t.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (activeTransportLabel.isNotBlank()) {
            item(key = "transport_pill") {
                Surface(shape = CircleShape, color = t.card) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(accentColor))
                        Text(activeTransportLabel, style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium), color = t.textPrimary)
                    }
                }
            }
        }

        item(key = "radar_title") {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = DroidHubType.pageTitle, color = t.textPrimary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = DroidHubType.body, color = t.textSecondary, textAlign = TextAlign.Center)
            }
        }

        if (showTapConnectHint) {
            item(key = "tap_hint") {
                DroidHubCard(color = accentColor.copy(alpha = t.iconBoxAlpha), contentPadding = PaddingValues(14.dp)) {
                    Text(stringResource(R.string.transfer_tap_connect_popup), style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium), color = t.textPrimary)
                }
            }
        }

        item(key = "radar_rings") {
            Box(modifier = Modifier.size(164.dp), contentAlignment = Alignment.Center) {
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
                    drawCircle(color = accentColor.copy(alpha = 0.12f), radius = maxR * 0.44f)
                }
                Box(
                    modifier = Modifier.size(62.dp).clip(CircleShape).background(accentColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.NearMe, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
        }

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

        item(key = "device_name_pill") {
            Surface(
                shape = CircleShape,
                color = t.card,
                modifier = Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable { showRenameDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
                    Text(friendlyName, style = DroidHubType.itemTitle.copy(fontSize = 13.5.sp), color = t.textPrimary)
                    Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.transfer_edit_name), modifier = Modifier.size(14.dp), tint = accentColor)
                }
            }
        }

        if (nearbyPeers.isNotEmpty()) {
            item(key = "peers_header") {
                Text(
                    text = "Nearby phones · tap to connect",
                    style = DroidHubType.sectionLabel,
                    color = t.textSecondary,
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp)
                )
            }
            items(nearbyPeers, key = { it.id }) { peer ->
                val transportLabel = TransferAutoFlowHelper.friendlyTransportBadge(peer.transport)
                val actionLabel = TransferAutoFlowHelper.nearbyPeerActionLabel(peer.role, isClone = isClone)
                DroidHubCard(
                    onClick = { onTapPeer(peer) },
                    contentPadding = PaddingValues(14.dp),
                    modifier = Modifier.testTag("nearby_peer_${peer.id}")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DroidHubIconBox(icon = Icons.Rounded.Smartphone, tint = accentColor, size = 46.dp, iconSize = 22.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(peer.friendlyName, style = DroidHubType.itemTitle, color = t.textPrimary)
                            Text("$transportLabel · Tap to connect", style = DroidHubType.caption, color = t.textSecondary)
                        }
                        Surface(shape = CircleShape, color = t.heroCard) {
                            Text(
                                text = actionLabel,
                                style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        } else {
            item(key = "peers_empty") {
                DroidHubCard(contentPadding = PaddingValues(14.dp)) {
                    Text(
                        text = if (isReceiver) {
                            "Open Send (or Old phone) on the other device nearby to connect automatically."
                        } else {
                            "Open Receive (or New phone) on the other device nearby — it appears here automatically."
                        },
                        style = DroidHubType.caption,
                        color = t.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item(key = "qr_actions") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DroidHubSecondaryButton(
                    label = "Scan QR",
                    icon = Icons.Rounded.QrCodeScanner,
                    contentColor = t.accent,
                    onClick = onScanCode,
                    modifier = Modifier.weight(1f).testTag("radar_scan_code_btn")
                )
                if (hasQrReady) {
                    DroidHubSecondaryButton(
                        label = "Show QR",
                        icon = Icons.Rounded.QrCode2,
                        contentColor = t.accent,
                        onClick = onShowCode,
                        modifier = Modifier.weight(1f).testTag("radar_show_code_btn")
                    )
                }
            }
        }
    }

    if (showRenameDialog) {
        DroidHubDialog(
            title = stringResource(R.string.transfer_your_phone_name),
            onDismissRequest = { showRenameDialog = false },
            confirmLabel = "Save",
            onConfirm = {
                onEditName(renameInput)
                showRenameDialog = false
            },
            dismissLabel = "Cancel"
        ) {
            OutlinedTextField(
                value = renameInput,
                onValueChange = { renameInput = it },
                singleLine = true,
                label = { Text("Phone name") },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ApprovalOfferScreen(
    offer: IncomingTransferOffer,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val t = droidHubTokens()
    Column(
        modifier = Modifier.fillMaxSize().background(t.background).padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        DroidHubCard(shape = DroidHubShapes.Hero, contentPadding = PaddingValues(22.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DroidHubIconBox(icon = Icons.Rounded.NearMe, tint = t.accent, size = 64.dp, iconSize = 30.dp)
                Text(
                    text = if (offer.mode == "PHONE_CLONE") "Incoming Phone Clone" else "Incoming transfer",
                    style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = t.accent
                )
                Text(
                    text = "${offer.senderName} wants to send ${offer.fileCount} file${if (offer.fileCount == 1) "" else "s"} (${formatBytes(offer.totalBytes)})",
                    style = DroidHubType.cardTitle,
                    color = t.textPrimary,
                    textAlign = TextAlign.Center
                )

                if (!offer.hasEnoughSpace) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DroidHubShapes.InnerCard)
                            .background(t.error.copy(alpha = t.iconBoxAlpha))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = t.error)
                        Text(
                            text = "Low storage: ${formatBytes(offer.freeSpaceBytes)} free, ${formatBytes(offer.totalBytes)} needed.",
                            style = DroidHubType.caption,
                            color = t.error
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DroidHubSecondaryButton(
                        label = stringResource(R.string.transfer_decline),
                        onClick = onDecline,
                        modifier = Modifier.weight(1f).testTag("offer_decline_btn")
                    )
                    DroidHubPrimaryButton(
                        label = stringResource(R.string.transfer_accept),
                        onClick = onAccept,
                        modifier = Modifier.weight(1f).testTag("offer_accept_btn")
                    )
                }
            }
        }
    }
}

@Composable
fun TransferProgressRingScreen(
    isSending: Boolean,
    isPaused: Boolean,
    progress: LiveTransferProgress,
    isClone: Boolean = false,
    onTogglePause: () -> Unit,
    onCancel: () -> Unit
) {
    val t = droidHubTokens()
    val fraction = if (progress.totalBytes > 0) {
        (progress.transferredBytes.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val pct = (fraction * 100).toInt()
    val accentColor = when {
        isClone -> if (t.isDark) Color(0xFF9198FF) else Color(0xFF5B4BDB)
        isSending -> t.accent
        else -> t.success
    }
    val activeStep = if (progress.isVerifying) 3 else 2

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(t.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item(key = "pipeline_stepper") {
            TransferPipelineStepper(activeStepIndex = activeStep, accent = accentColor)
        }
        if (isClone) {
            item(key = "clone_bridge") { PhoneCloneBridgeVisual(isSending = isSending, isPaused = isPaused) }
        }
        item(key = "progress_ring_card") {
            val trackColor = t.progressTrack
            DroidHubCard(shape = DroidHubShapes.Hero, contentPadding = PaddingValues(20.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(modifier = Modifier.size(182.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 13.dp.toPx()
                            drawArc(
                                color = trackColor,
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
                            Text("$pct%", style = DroidHubType.pageTitle.copy(fontSize = 36.sp), color = t.textPrimary)
                            Text(
                                text = if (isPaused) "Paused" else "${"%.1f".format(progress.speedMbps)} MB/s",
                                style = DroidHubType.itemTitle,
                                color = accentColor
                            )
                        }
                    }

                    AnimatedTransferWaveBar(accent = accentColor, isPaused = isPaused)

                    val laneText = if (progress.activeLanes > 1) "${progress.activeLanes} parallel lanes · AES-256" else "Direct stream · AES-256"
                    Surface(
                        shape = CircleShape,
                        color = accentColor.copy(alpha = t.iconBoxAlpha),
                        modifier = Modifier.testTag("transfer_lane_integrity_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = "Encrypted transfer", tint = accentColor, modifier = Modifier.size(14.dp))
                            Text(laneText, style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp), color = accentColor)
                        }
                    }

                    val verb = when {
                        progress.isVerifying -> "Verifying"
                        isSending -> "Sending"
                        else -> "Receiving"
                    }
                    val currentIdx = (progress.completedFiles + 1).coerceAtMost(progress.totalFiles.coerceAtLeast(1))
                    Text(
                        text = "$verb $currentIdx of ${progress.totalFiles.coerceAtLeast(1)} files",
                        style = DroidHubType.cardTitle,
                        color = t.textPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${formatBytes(progress.transferredBytes)} / ${formatBytes(progress.totalBytes)} · ${if (isPaused) "Paused" else formatPlainEta(progress.etaSeconds)}",
                        style = DroidHubType.caption,
                        color = t.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        item(key = "live_file_queue") { LiveFileQueueCard(progress = progress, isClone = isClone) }
        item(key = "controls") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DroidHubSecondaryButton(
                    label = if (isPaused) stringResource(R.string.transfer_resume) else stringResource(R.string.transfer_pause),
                    icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    onClick = onTogglePause,
                    modifier = Modifier.weight(1f).testTag("transfer_pause_btn")
                )
                DroidHubSecondaryButton(
                    label = stringResource(R.string.transfer_cancel),
                    contentColor = t.error,
                    onClick = onCancel,
                    modifier = Modifier.weight(1f).testTag("transfer_cancel_btn")
                )
            }
        }
    }
}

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
    val t = droidHubTokens()
    val isSender = state.flow == TransferFlowType.SEND || state.flow == TransferFlowType.CLONE_OLD
    val isCloneNew = state.flow == TransferFlowType.CLONE_NEW

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(t.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item(key = "done_stepper") { TransferPipelineStepper(activeStepIndex = 4, accent = t.success) }

        item(key = "done_hero") {
            DroidHubCard(shape = DroidHubShapes.Hero, contentPadding = PaddingValues(22.dp)) {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    DroidHubIconBox(icon = Icons.Rounded.CheckCircle, tint = t.success, size = 68.dp, iconSize = 36.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (isSender) "${state.progress.completedFiles} files sent" else "${state.progress.verifiedOk} files received",
                        style = DroidHubType.pageTitle.copy(fontSize = 22.sp),
                        color = t.textPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isSender) {
                            val avgSpeed = if (state.progress.speedMbps > 0.05) " · ${"%.1f".format(state.progress.speedMbps)} MB/s" else ""
                            "Verified with SHA-256$avgSpeed."
                        } else {
                            "Saved to ${state.lastSaveDirDisplay}"
                        },
                        style = DroidHubType.caption,
                        color = t.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    if (state.progress.verificationFailed > 0) {
                        Spacer(Modifier.height(8.dp))
                        Surface(shape = CircleShape, color = t.error.copy(alpha = t.iconBoxAlpha)) {
                            Text(
                                text = "${state.progress.verificationFailed} file(s) failed check and were skipped",
                                style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = t.error,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        if (isCloneNew) {
            item(key = "clone_summary") {
                DroidHubCard {
                    Text("Phone Clone summary", style = DroidHubType.cardTitle, color = t.textPrimary)
                    Spacer(Modifier.height(8.dp))
                    if (state.isRestoring) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = t.success)
                            Text("Organizing contacts, apps & files…", style = DroidHubType.caption, color = t.textSecondary)
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.restoreResults.forEach { res ->
                                val line = buildString {
                                    append("Copied ${res.restored} ${res.category.label.lowercase()}")
                                    if (res.skipped > 0) append(", ${res.skipped} skipped")
                                    if (res.failed > 0) append(", ${res.failed} need attention")
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(
                                        imageVector = if (res.failed == 0) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (res.failed == 0) t.success else t.warning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(line, style = DroidHubType.caption, color = t.textPrimary)
                                }
                            }
                            DroidHubSecondaryButton(
                                label = "Import contacts (.vcf)",
                                icon = Icons.Rounded.ContactPhone,
                                onClick = onImportContacts,
                                modifier = Modifier.fillMaxWidth().testTag("clone_import_contacts_btn")
                            )
                            if (FlavorFeatures.isFullVersion && state.needsDefaultSmsForRestore) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().clip(DroidHubShapes.InnerCard).background(t.cardSub).padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(stringResource(R.string.transfer_sms_prompt_title), style = DroidHubType.itemTitle, color = t.textPrimary)
                                    Text(stringResource(R.string.transfer_sms_prompt_body), style = DroidHubType.caption, color = t.textSecondary)
                                    DroidHubPrimaryButton(label = stringResource(R.string.transfer_ok), onClick = onRequestDefaultSms)
                                }
                            }
                            if (state.restoreResults.any { it.failed > 0 }) {
                                DroidHubSecondaryButton(
                                    label = stringResource(R.string.transfer_retry_failed),
                                    icon = Icons.Rounded.Refresh,
                                    onClick = onRetryRestore,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            if (state.receivedAppBundles.isNotEmpty()) {
                item(key = "clone_apps_card") {
                    DroidHubCard {
                        Text("${state.receivedAppBundles.size} cloned app(s) ready to install", style = DroidHubType.cardTitle, color = t.textPrimary)
                        Spacer(Modifier.height(10.dp))
                        DroidHubPrimaryButton(
                            label = "Install cloned apps",
                            icon = Icons.Rounded.InstallMobile,
                            onClick = onInstallAllApps,
                            modifier = Modifier.fillMaxWidth().testTag("clone_install_all_apps_btn")
                        )
                    }
                }
            }
        }

        if (!isSender && state.receivedApkFiles.isNotEmpty()) {
            item(key = "received_apks_card") {
                DroidHubCard {
                    Text("Received APKs", style = DroidHubType.cardTitle, color = t.textPrimary)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.receivedApkFiles.forEach { apk ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                DroidHubIconBox(icon = Icons.Rounded.Apps, tint = t.accent, size = 38.dp, iconSize = 18.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(apk.name, style = DroidHubType.caption, color = t.textPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                DroidHubSecondaryButton(
                                    label = "Install",
                                    contentColor = t.accent,
                                    onClick = { onInstallApk(apk) },
                                    modifier = Modifier.testTag("install_apk_${apk.name}")
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "done_actions") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isSender) {
                    DroidHubSecondaryButton(
                        label = stringResource(R.string.transfer_send_more),
                        onClick = onSendMore,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    DroidHubSecondaryButton(
                        label = "Open folder",
                        icon = Icons.Rounded.FolderOpen,
                        onClick = onOpenFiles,
                        modifier = Modifier.weight(1f).testTag("open_received_folder_btn")
                    )
                }
                DroidHubPrimaryButton(
                    label = stringResource(R.string.transfer_done),
                    onClick = onDone,
                    modifier = Modifier.weight(1f).testTag("transfer_done_btn")
                )
            }
        }
    }
}

@Composable
fun TransferHelpGuideScreen() {
    val context = LocalContext.current
    val t = droidHubTokens()
    val steps = listOf(
        Triple("1. Open Receive", "On the other phone, tap Receive or Phone Clone → New phone.", Icons.Rounded.NearMe),
        Triple("2. Pick files", "On this phone, select photos, videos, apps, or folders to send.", Icons.Rounded.Send),
        Triple("3. Tap the nearby phone", "Connect automatically over Wi-Fi with no PIN or hotspot.", Icons.Rounded.Wifi),
        Triple("4. Verified copy", "Files copy securely and are verified with SHA-256.", Icons.Rounded.CheckCircle)
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(t.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "help_title") {
            Text(stringResource(R.string.transfer_help_title), style = DroidHubType.pageTitle, color = t.textPrimary)
        }
        items(items = steps, key = { "transfer_help_${it.first}" }) { (title, desc, icon) ->
            DroidHubCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DroidHubIconBox(icon = icon, tint = t.accent, size = 48.dp, iconSize = 24.dp)
                    Column(Modifier.weight(1f)) {
                        Text(title, style = DroidHubType.itemTitle, color = t.textPrimary)
                        Text(desc, style = DroidHubType.caption, color = t.textSecondary)
                    }
                }
            }
        }
        item(key = "help_limits") {
            DroidHubCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DroidHubIconBox(icon = Icons.Rounded.Block, tint = t.warning, size = 38.dp, iconSize = 18.dp)
                    Text("What Android cannot copy", style = DroidHubType.cardTitle, color = t.textPrimary)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "• Bank logins, saved passwords, and private app data\n• WhatsApp chats (use WhatsApp's built-in Transfer chats)\n• Saved Wi-Fi passwords (synced via Google backup)",
                    style = DroidHubType.caption,
                    color = t.textSecondary
                )
            }
        }
        item(key = "help_whatsapp") {
            DroidHubCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DroidHubIconBox(icon = Icons.Rounded.Forum, tint = t.success, size = 38.dp, iconSize = 18.dp)
                    Text("Move WhatsApp chats", style = DroidHubType.cardTitle, color = t.textPrimary)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "1. Open WhatsApp → Settings → Chats → Transfer chats.\n2. Tap Start and keep both phones nearby.\n3. Scan the QR code on the new phone.",
                    style = DroidHubType.caption,
                    color = t.textSecondary
                )
                Spacer(Modifier.height(12.dp))
                DroidHubSecondaryButton(
                    label = "Open WhatsApp",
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
                )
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
