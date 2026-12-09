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
import coil.compose.AsyncImage
import com.example.R
import com.example.core.flavor.FlavorFeatures
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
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
 * 5-tab Quick Share Send picker: Photos, Videos, Music, Apps, Files + system file picker.
 */
@Composable
fun SendPickerScreen(
    state: TransferUiState,
    selectedCount: Int,
    selectedBytes: Long,
    onSelectTab: (SendPickerTab) -> Unit,
    onToggleItem: (String) -> Unit,
    onToggleSelectAll: () -> Unit,
    onPickFromPhone: () -> Unit,
    onStartSend: () -> Unit,
    onShareViaAnyApp: (() -> Unit)? = null
) {
    val activeItems = state.pickerItems[state.activeSendTab].orEmpty()
    val allTabSelected = activeItems.isNotEmpty() && activeItems.all { it.id in state.selectedItemIds }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DsSpace.lg, vertical = DsSpace.sm)
        ) {
            Text(
                text = stringResource(R.string.transfer_what_to_send),
                style = DsType.screenTitle
            )
            Spacer(Modifier.height(DsSpace.sm))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                items(SendPickerTab.entries) { tab ->
                    val tabItems = state.pickerItems[tab].orEmpty()
                    val pickedInTab = tabItems.count { it.id in state.selectedItemIds }
                    val labelText = if (pickedInTab > 0) "${tab.title} · $pickedInTab" else "${tab.title} (${tabItems.size})"
                    FilterChip(
                        selected = state.activeSendTab == tab,
                        onClick = { onSelectTab(tab) },
                        label = { Text(labelText) },
                        leadingIcon = {
                            Icon(
                                imageVector = sendTabIcon(tab),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier.testTag("send_tab_${tab.name.lowercase()}")
                    )
                }
            }
            Spacer(Modifier.height(DsSpace.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onToggleSelectAll, modifier = Modifier.testTag("send_select_all_btn")) {
                    Text(
                        if (allTabSelected) stringResource(R.string.transfer_clear_all)
                        else stringResource(R.string.transfer_select_all)
                    )
                }
                FilledTonalButton(onClick = onPickFromPhone, modifier = Modifier.testTag("send_pick_more_btn")) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(DsSpace.xs))
                    Text(stringResource(R.string.transfer_pick_more_files))
                }
            }
            if (state.customPickedFiles.isNotEmpty()) {
                Surface(
                    shape = DsRadius.shapeSm,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth().padding(top = DsSpace.xs)
                ) {
                    Text(
                        text = "+ ${state.customPickedFiles.size} file${if (state.customPickedFiles.size == 1) "" else "s"} picked from phone storage",
                        style = DsType.label,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = DsSpace.md, vertical = DsSpace.sm)
                    )
                }
            }
        }

        if (state.isLoadingPicker) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (activeItems.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(DsSpace.xl), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                    Icon(
                        imageVector = sendTabIcon(state.activeSendTab),
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("No ${state.activeSendTab.title.lowercase()} found here.", style = DsType.bodySecondary)
                    FilledTonalButton(onClick = onPickFromPhone) {
                        Text(stringResource(R.string.transfer_pick_more_files))
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = DsSpace.lg, vertical = DsSpace.xs),
                verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
            ) {
                items(activeItems, key = { it.id }) { item ->
                    val checked = item.id in state.selectedItemIds
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DsRadius.shapeLg)
                            .clickable { onToggleItem(item.id) },
                        shape = DsRadius.shapeLg,
                        color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.padding(DsSpace.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.thumbnailUri != null && (item.tab == SendPickerTab.PHOTOS || item.tab == SendPickerTab.VIDEOS)) {
                                AsyncImage(
                                    model = item.thumbnailUri,
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(DsRadius.shapeSm)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(DsRadius.shapeSm)
                                        .background(MaterialTheme.colorScheme.secondaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = sendTabIcon(item.tab),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(DsSpace.md))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = DsType.body.copy(fontWeight = FontWeight.Medium),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatBytes(item.sizeBytes)}${if (item.subtitle.isNotBlank()) " · ${item.subtitle}" else ""}",
                                    style = DsType.label,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Checkbox(checked = checked, onCheckedChange = { onToggleItem(item.id) })
                        }
                    }
                }
            }
        }

        // Bottom selection summary bar + Quick Share Send button
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DsSpace.lg, vertical = DsSpace.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (selectedCount == 0) "Nothing selected"
                        else "$selectedCount selected · ${formatBytes(selectedBytes)}",
                        style = DsType.body.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = if (selectedCount == 0) "Tap items above or pick from phone" else "Ready for Quick Share",
                        style = DsType.label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(DsSpace.sm))
                if (onShareViaAnyApp != null) {
                    OutlinedButton(
                        onClick = onShareViaAnyApp,
                        enabled = selectedCount > 0,
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("send_picker_any_app_btn"),
                        shape = DsRadius.shapeLg
                    ) {
                        Text("Any App", style = DsType.labelMedium)
                    }
                    Spacer(Modifier.width(DsSpace.xs))
                }
                Button(
                    onClick = onStartSend,
                    enabled = selectedCount > 0,
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("send_picker_go_btn"),
                    shape = DsRadius.shapeLg
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = null)
                    Spacer(Modifier.width(DsSpace.xs))
                    Text("DroidHub", style = DsType.labelMedium)
                }
            }
        }
    }
}

/**
 * Google Quick Share-style Nearby Radar Discovery screen:
 * - Shows live transport badge (Same Wi-Fi / Direct Wi-Fi)
 * - Displays discovered nearby phones as 1-tap cards (Sender taps Receiver OR Receiver taps Sender!)
 * - Includes on-demand "Create Direct Wi-Fi / QR" button for offline/different-Wi-Fi phones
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
    onEditName: (String) -> Unit,
    onTapPeer: (NearbyTransferPeer) -> Unit,
    onShowCode: () -> Unit,
    onScanCode: () -> Unit,
    onEnterCode: () -> Unit,
    onCreateDirectLink: () -> Unit
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember(friendlyName) { mutableStateOf(friendlyName) }

    val transition = rememberInfiniteTransition(label = "radar_pulse")
    val pulse1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse1"
    )
    val pulse2 by transition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse2"
    )
    val primaryColor = MaterialTheme.colorScheme.primary

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Live transport pill
        if (activeTransportLabel.isNotBlank()) {
            item {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = DsSpace.md, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Text(
                            text = activeTransportLabel,
                            style = DsType.label,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = DsType.screenTitle, textAlign = TextAlign.Center)
                Spacer(Modifier.height(DsSpace.xs))
                Text(
                    text = subtitle,
                    style = DsType.bodySecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }

        if (showTapConnectHint) {
            item {
                DsSurfaceCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                        text = stringResource(R.string.transfer_tap_connect_popup),
                        style = DsType.body.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // Animated Quick Share radar + centered icon
        item {
            Box(
                modifier = Modifier.size(168.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val maxR = size.minDimension / 2f
                    val p2 = pulse2 % 1f
                    drawCircle(
                        color = primaryColor.copy(alpha = (1f - pulse1) * 0.35f),
                        radius = maxR * (0.28f + 0.72f * pulse1),
                        style = Stroke(width = 3.dp.toPx())
                    )
                    drawCircle(
                        color = primaryColor.copy(alpha = (1f - p2) * 0.35f),
                        radius = maxR * (0.28f + 0.72f * p2),
                        style = Stroke(width = 3.dp.toPx())
                    )
                    drawCircle(
                        color = primaryColor.copy(alpha = 0.12f),
                        radius = maxR * 0.44f
                    )
                }
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NearMe,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }

        // Editable device name pill
        item {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { showRenameDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = DsSpace.lg, vertical = DsSpace.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                ) {
                    Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(friendlyName, style = DsType.body.copy(fontWeight = FontWeight.SemiBold))
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.transfer_edit_name),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Discovered nearby phones (1-tap Quick Share cards)
        if (nearbyPeers.isNotEmpty()) {
            item {
                Text(
                    text = if (isReceiver) "Nearby senders — tap to receive" else "Nearby phones — tap to send",
                    style = DsType.sectionTitle,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            items(nearbyPeers, key = { it.id }) { peer ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DsRadius.shapeLg)
                        .clickable { onTapPeer(peer) }
                        .testTag("nearby_peer_${peer.id}"),
                    shape = DsRadius.shapeLg,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(DsSpace.lg),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Smartphone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(Modifier.width(DsSpace.md))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = peer.friendlyName,
                                style = DsType.sectionTitle,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = if (peer.role == "RECEIVER") "Ready to receive · Tap to send now"
                                else "Ready to send · Tap to receive now",
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                text = if (peer.role == "RECEIVER") "Send" else "Get",
                                style = DsType.label.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = DsSpace.md, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        } else {
            item {
                DsSurfaceCard {
                    Text(
                        text = if (isReceiver) "Waiting for sender… Make sure both phones are on the same Wi-Fi, or tap Scan QR below."
                        else "Make sure the other phone has DroidHub open on Receive (or Ready to receive ON). Not on the same Wi-Fi? Tap Direct Wi-Fi / QR below.",
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Primary pairing buttons (QR + 6-digit PIN)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
            ) {
                if (isReceiver) {
                    Button(
                        onClick = onScanCode,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("radar_scan_code_btn"),
                        shape = DsRadius.shapeLg
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
                        Spacer(Modifier.width(DsSpace.xs))
                        Text(stringResource(R.string.transfer_scan_code))
                    }
                    if (hasQrReady) {
                        FilledTonalButton(
                            onClick = onShowCode,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("radar_show_code_btn"),
                            shape = DsRadius.shapeLg
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null)
                            Spacer(Modifier.width(DsSpace.xs))
                            Text("My QR")
                        }
                    }
                } else {
                    Button(
                        onClick = onShowCode,
                        enabled = hasQrReady,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("radar_show_code_btn"),
                        shape = DsRadius.shapeLg
                    ) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null)
                        Spacer(Modifier.width(DsSpace.xs))
                        Text(stringResource(R.string.transfer_show_code))
                    }
                    FilledTonalButton(
                        onClick = onScanCode,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("radar_scan_code_btn"),
                        shape = DsRadius.shapeLg
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null)
                        Spacer(Modifier.width(DsSpace.xs))
                        Text("Scan QR")
                    }
                }
            }
        }

        // Secondary actions: Enter 6-digit PIN + Direct Wi-Fi / No-Router Hotspot button on Sender
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
            ) {
                OutlinedButton(
                    onClick = onEnterCode,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("radar_enter_code_btn"),
                    shape = DsRadius.shapeLg
                ) {
                    Icon(Icons.Rounded.Dialpad, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(DsSpace.xs))
                    Text(stringResource(R.string.transfer_enter_code))
                }
                if (!isReceiver) {
                    FilledTonalButton(
                        onClick = onCreateDirectLink,
                        enabled = !isCreatingDirectLink,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("radar_direct_wifi_btn"),
                        shape = DsRadius.shapeLg
                    ) {
                        if (isCreatingDirectLink) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(DsSpace.xs))
                        Text("Direct Wi-Fi", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(stringResource(R.string.transfer_your_phone_name)) },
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
 * Big progress ring screen for Sending & Receiving with speed, transferred size, plain ETA, Pause & Cancel.
 */
@Composable
fun TransferProgressRingScreen(
    isSending: Boolean,
    isPaused: Boolean,
    progress: LiveTransferProgress,
    onTogglePause: () -> Unit,
    onCancel: () -> Unit
) {
    val fraction = if (progress.totalBytes > 0) {
        (progress.transferredBytes.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val pct = (fraction * 100).toInt()
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val ringColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(DsSpace.lg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.size(196.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 14.dp.toPx()
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * fraction,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$pct%", style = DsType.display)
                Text(
                    text = if (isPaused) "Paused" else "${"%.1f".format(progress.speedMbps)} MB/s",
                    style = DsType.bodySecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(DsSpace.xl))

        val verb = if (isSending) "Sending" else "Receiving"
        val currentIdx = (progress.completedFiles + 1).coerceAtMost(progress.totalFiles.coerceAtLeast(1))
        Text(
            text = "$verb $currentIdx of ${progress.totalFiles.coerceAtLeast(1)} files",
            style = DsType.screenTitle,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(DsSpace.xs))
        Text(
            text = "${formatBytes(progress.transferredBytes)} / ${formatBytes(progress.totalBytes)} · ${if (isPaused) "Paused" else formatPlainEta(progress.etaSeconds)}",
            style = DsType.bodySecondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (progress.currentFileName.isNotBlank()) {
            Spacer(Modifier.height(DsSpace.sm))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Text(
                    text = progress.currentFileName,
                    style = DsType.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = DsSpace.md, vertical = 6.dp)
                )
            }
        }

        Spacer(Modifier.height(DsSpace.xl))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DsSpace.md)
        ) {
            FilledTonalButton(
                onClick = onTogglePause,
                modifier = Modifier.weight(1f).height(54.dp).testTag("transfer_pause_btn"),
                shape = DsRadius.shapeLg
            ) {
                Icon(if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, contentDescription = null)
                Spacer(Modifier.width(DsSpace.sm))
                Text(if (isPaused) stringResource(R.string.transfer_resume) else stringResource(R.string.transfer_pause))
            }
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f).height(54.dp).testTag("transfer_cancel_btn"),
                shape = DsRadius.shapeLg
            ) {
                Text(stringResource(R.string.transfer_cancel))
            }
        }
    }
}

/**
 * Done screen (supports Send Done, Receive Done with Open files / Install APK,
 * and Phone Clone Restore summary with default-SMS prompt & Install all apps).
 */
@Composable
fun TransferDoneScreen(
    state: TransferUiState,
    onSendMore: () -> Unit,
    onDone: () -> Unit,
    onOpenFiles: () -> Unit,
    onInstallApk: (java.io.File) -> Unit,
    onRequestDefaultSms: () -> Unit,
    onInstallAllApps: () -> Unit,
    onRetryRestore: () -> Unit
) {
    val isSender = state.flow == TransferFlowType.SEND || state.flow == TransferFlowType.CLONE_OLD
    val isCloneNew = state.flow == TransferFlowType.CLONE_NEW

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.lg),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = DsSpace.lg),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Done",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(84.dp)
                )
                Spacer(Modifier.height(DsSpace.md))
                Text(
                    text = if (isSender) "${state.progress.completedFiles} files sent"
                    else "${state.progress.verifiedOk} files received",
                    style = DsType.display,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(DsSpace.xs))
                Text(
                    text = if (isSender) "Verified with SHA-256 · Everything arrived safely."
                    else "Saved in Downloads/DroidHub & added to Gallery",
                    style = DsType.bodySecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }

        if (isCloneNew) {
            item {
                DsSurfaceCard {
                    Text("Setting up your new phone", style = DsType.sectionTitle)
                    Spacer(Modifier.height(DsSpace.md))
                    if (state.isRestoring) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(DsSpace.md))
                            Text("Copying contacts, messages and files…", style = DsType.body)
                        }
                    } else {
                        state.restoreResults.forEach { res ->
                            val line = buildString {
                                append("Copied ${res.restored} ${res.category.label.lowercase()}")
                                if (res.skipped > 0) append(", ${res.skipped} skipped")
                                if (res.failed > 0) append(", ${res.failed} need retry")
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = DsSpace.xs),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (res.failed == 0) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (res.failed == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(DsSpace.sm))
                                Text(line, style = DsType.bodySecondary)
                            }
                        }

                        if (FlavorFeatures.isFullVersion && state.needsDefaultSmsForRestore) {
                            Spacer(Modifier.height(DsSpace.md))
                            Surface(
                                shape = DsRadius.shapeSm,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(DsSpace.md), verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                                    Text(stringResource(R.string.transfer_sms_prompt_title), style = DsType.sectionTitle)
                                    Text(stringResource(R.string.transfer_sms_prompt_body), style = DsType.bodySecondary)
                                    Button(onClick = onRequestDefaultSms) {
                                        Text(stringResource(R.string.transfer_ok))
                                    }
                                }
                            }
                        }

                        if (state.restoreResults.any { it.failed > 0 }) {
                            Spacer(Modifier.height(DsSpace.sm))
                            OutlinedButton(onClick = onRetryRestore, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null)
                                Spacer(Modifier.width(DsSpace.sm))
                                Text(stringResource(R.string.transfer_retry_failed))
                            }
                        }
                    }
                }
            }

            if (state.receivedAppBundles.isNotEmpty()) {
                item {
                    DsSurfaceCard {
                        Text(
                            text = "${state.receivedAppBundles.size} apps ready to install",
                            style = DsType.sectionTitle
                        )
                        Spacer(Modifier.height(DsSpace.sm))
                        Button(
                            onClick = onInstallAllApps,
                            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("clone_install_all_apps_btn"),
                            shape = DsRadius.shapeLg
                        ) {
                            Icon(Icons.Rounded.InstallMobile, contentDescription = null)
                            Spacer(Modifier.width(DsSpace.sm))
                            Text(stringResource(R.string.transfer_install_all_apps), style = DsType.sectionTitle)
                        }
                    }
                }
            }
        }

        if (!isSender && !isCloneNew && state.receivedApkFiles.isNotEmpty()) {
            item {
                DsSurfaceCard {
                    Text("Received apps", style = DsType.sectionTitle)
                    Spacer(Modifier.height(DsSpace.sm))
                    state.receivedApkFiles.forEach { apk ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = DsSpace.xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Apps, contentDescription = null)
                            Spacer(Modifier.width(DsSpace.sm))
                            Text(apk.name, style = DsType.body, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Button(onClick = { onInstallApk(apk) }) {
                                Text(stringResource(R.string.transfer_install))
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DsSpace.md)
            ) {
                if (isSender) {
                    FilledTonalButton(
                        onClick = onSendMore,
                        modifier = Modifier.weight(1f).height(54.dp),
                        shape = DsRadius.shapeLg
                    ) {
                        Text(stringResource(R.string.transfer_send_more))
                    }
                } else {
                    FilledTonalButton(
                        onClick = onOpenFiles,
                        modifier = Modifier.weight(1f).height(54.dp),
                        shape = DsRadius.shapeLg
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(DsSpace.xs))
                        Text(stringResource(R.string.transfer_open_files))
                    }
                }
                Button(
                    onClick = onDone,
                    modifier = Modifier.weight(1f).height(54.dp).testTag("transfer_done_btn"),
                    shape = DsRadius.shapeLg
                ) {
                    Text(stringResource(R.string.transfer_done), style = DsType.sectionTitle)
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
        items(steps) { (title, desc, icon) ->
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
