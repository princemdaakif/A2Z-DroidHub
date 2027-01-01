package com.example.feature.vpn

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DsType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalVpnScreen(
    modifier: Modifier = Modifier,
    viewModel: VpnViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCountrySheet by remember { mutableStateOf(false) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var showSplitTunnelSheet by remember { mutableStateOf(false) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        viewModel.onPermissionResult(res.resultCode == Activity.RESULT_OK)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setNotificationToggleEnabled(true)
        } else {
            viewModel.postBanner("Allow notification permission to show the Notification Bar Quick Toggle.")
        }
    }

    val importOvpnLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            showOptionsSheet = false
            showCountrySheet = false
            viewModel.importOvpnProfile(uri)
        }
    }

    LaunchedEffect(state.pendingConnectAfterPermission) {
        if (state.pendingConnectAfterPermission == null) return@LaunchedEffect
        val prepIntent = VpnService.prepare(context)
        if (prepIntent == null) {
            viewModel.onPermissionResult(true)
        } else {
            vpnPermissionLauncher.launch(prepIntent)
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearBanner()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        androidx.compose.foundation.layout.BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val minViewportHeight = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .heightIn(min = minViewportHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // 1. Compact IP Verification Pill + Options Gear
                VpnTopUtilityBar(
                    state = state,
                    onCheckPublicIp = viewModel::checkPublicIp,
                    onOpenOptions = { showOptionsSheet = true }
                )

                // 2. Centered TurboVPN-Style One-Tap Connect Orb
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    VpnTurboConnectOrbSection(
                        state = state,
                        onPrimaryToggle = viewModel::connectOrTogglePrimary
                    )
                }

                // 3. Bottom Location Selector + Fastest Shortcut
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    VpnSelectedCountryCard(
                        server = state.activeServer,
                        countryCount = state.totalCountryCount,
                        isLoading = state.isLoading,
                        onClick = { showCountrySheet = true }
                    )

                    AnimatedVisibility(
                        visible = !state.stage.isActiveOrTransitioning,
                        enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(160))
                    ) {
                        FilledTonalButton(
                            onClick = viewModel::connectFastest,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .height(50.dp)
                                .testTag("vpn_fastest_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = "Connect fastest server",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Connect Fastest Server",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = when {
                            state.totalServerCount > 0 && state.autoFailoverEnabled ->
                                "${state.totalServerCount} live free relays · Auto-failover on"
                            state.totalServerCount > 0 ->
                                "${state.totalServerCount} live free relays · Auto-failover off"
                            else -> "Free OpenVPN relays · No sign-up needed"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }
        }
    }

    // Country Directory Bottom Sheet
    if (showCountrySheet) {
        VpnCountryPickerSheet(
            state = state,
            onDismiss = { showCountrySheet = false },
            onSearchQueryChange = viewModel::onSearchQueryChange,
            onFilterModeChange = viewModel::onFilterModeChange,
            onSelectAndConnect = { server ->
                showCountrySheet = false
                viewModel.requestConnect(server)
            },
            onDisconnect = {
                showCountrySheet = false
                viewModel.disconnect()
            },
            onToggleFavorite = viewModel::toggleFavorite,
            onRemoveCustom = viewModel::removeCustomServer,
            onRefresh = { viewModel.refreshCatalog(showSpinner = true) },
            onProbePing = { viewModel.probeVisibleLatencies() },
            onImportOvpn = { importOvpnLauncher.launch(arrayOf("*/*")) }
        )
    }

    // Settings & Tools Bottom Sheet
    if (showOptionsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showOptionsSheet = false },
            sheetState = sheetState
        ) {
            VpnOptionsSheetContent(
                state = state,
                modifier = Modifier.navigationBarsPadding(),
                onToggleNotification = { wantOn ->
                    if (wantOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            return@VpnOptionsSheetContent
                        }
                    }
                    viewModel.setNotificationToggleEnabled(wantOn)
                },
                onToggleAutoFailover = viewModel::setAutoFailoverEnabled,
                onToggleAutoReconnect = viewModel::setAutoReconnectEnabled,
                onAddQuickTile = {
                    showOptionsSheet = false
                    VpnQuickTileService.requestAddTileToQuickSettings(context) { msg ->
                        viewModel.postBanner(msg)
                    }
                },
                onOpenSplitTunnel = {
                    showOptionsSheet = false
                    viewModel.loadInstalledAppsIfNeeded()
                    showSplitTunnelSheet = true
                },
                onImportOvpn = { importOvpnLauncher.launch(arrayOf("*/*")) },
                onProbePing = { viewModel.probeVisibleLatencies() },
                onRefreshServers = { viewModel.refreshCatalog(showSpinner = true) }
            )
        }
    }

    if (showSplitTunnelSheet) {
        VpnSplitTunnelModalSheet(
            currentMode = state.splitTunnelMode,
            currentPackages = state.splitTunnelPackages,
            installedApps = state.installedApps,
            isLoadingApps = state.isLoadingApps,
            onDismiss = { showSplitTunnelSheet = false },
            onSave = { mode, packages ->
                viewModel.updateSplitTunneling(mode, packages)
                showSplitTunnelSheet = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VpnCountryPickerSheet(
    state: VpnUiState,
    onDismiss: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onFilterModeChange: (VpnFilterMode) -> Unit,
    onSelectAndConnect: (VpnServer) -> Unit,
    onDisconnect: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onRemoveCustom: (String) -> Unit,
    onRefresh: () -> Unit,
    onProbePing: () -> Unit,
    onImportOvpn: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var expandedCountryCode by rememberSaveable { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Select Location (${state.totalCountryCount})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${state.totalServerCount} live free OpenVPN relays",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onImportOvpn,
                        modifier = Modifier.testTag("vpn_sheet_import_ovpn_btn")
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = "Import .ovpn file")
                    }
                    IconButton(
                        onClick = onProbePing,
                        enabled = !state.isProbingPing,
                        modifier = Modifier.testTag("vpn_sheet_ping_btn")
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = "Measure live ping")
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isRefreshing,
                        modifier = Modifier.testTag("vpn_sheet_refresh_btn")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh servers")
                    }
                }
            }

            if (state.isRefreshing || state.isProbingPing) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                )
            }

            VpnCountrySearchField(
                query = state.searchQuery,
                onQueryChange = onSearchQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vpn_search_input")
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(VpnFilterMode.entries, key = { it.name }) { mode ->
                    FilterChip(
                        selected = state.filterMode == mode,
                        onClick = { onFilterModeChange(mode) },
                        label = { Text(mode.label) },
                        modifier = Modifier.testTag("vpn_filter_${mode.name.lowercase()}")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 460.dp)
                    .testTag("vpn_country_list"),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.isLoading && state.countryGroups.isEmpty()) {
                    item(key = "sheet_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "Fetching live global VPN relays…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else if (state.countryGroups.isEmpty()) {
                    item(key = "sheet_empty") {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp)
                        ) {
                            CleanEmptyState(
                                icon = Icons.Rounded.Public,
                                title = "No matching countries",
                                subtitle = "Clear your search or tap Update List to fetch fresh relays."
                            )
                            FilledTonalButton(
                                onClick = onRefresh,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Update List")
                            }
                        }
                    }
                } else {
                    items(
                        items = state.countryGroups,
                        key = { "${it.countryCode}_${it.countryName}" }
                    ) { group ->
                        val isExpanded = expandedCountryCode == group.countryCode
                        val isCountryActive = state.activeServer?.countryShort.equals(group.countryCode, ignoreCase = true) &&
                            state.stage.isActiveOrTransitioning

                        VpnCountryCard(
                            group = group,
                            isExpanded = isExpanded,
                            isActiveCountry = isCountryActive,
                            activeServerId = state.activeServer?.id,
                            activeStage = state.stage,
                            favoriteIds = state.favoriteIds,
                            onToggleExpand = {
                                expandedCountryCode = if (isExpanded) null else group.countryCode
                            },
                            onQuickConnectCountry = {
                                if (isCountryActive) onDisconnect()
                                else onSelectAndConnect(group.primaryServer)
                            },
                            onSelectServer = onSelectAndConnect,
                            onToggleFavorite = onToggleFavorite,
                            onRemoveCustom = onRemoveCustom
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VpnCountrySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var tfv by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val pending = remember { ArrayDeque<String>() }
    var lastObserved by remember { mutableStateOf(query) }

    if (query != lastObserved) {
        lastObserved = query
        val idx = pending.indexOf(query)
        if (idx >= 0) {
            repeat(idx + 1) { pending.removeFirst() }
        } else if (query != tfv.text) {
            pending.clear()
            tfv = TextFieldValue(query, TextRange(query.length))
        }
    }

    OutlinedTextField(
        value = tfv,
        onValueChange = { next ->
            val changed = next.text != tfv.text
            tfv = next
            if (changed) {
                pending.addLast(next.text)
                while (pending.size > 32) pending.removeFirst()
                onQueryChange(next.text)
            }
        },
        placeholder = { Text("Search country or code") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (tfv.text.isNotEmpty()) {
                IconButton(
                    onClick = {
                        pending.clear()
                        tfv = TextFieldValue("")
                        onQueryChange("")
                    }
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    )
}

@Composable
private fun VpnCountryCard(
    group: VpnCountryGroup,
    isExpanded: Boolean,
    isActiveCountry: Boolean,
    activeServerId: String?,
    activeStage: VpnConnectionStage,
    favoriteIds: Set<String>,
    onToggleExpand: () -> Unit,
    onQuickConnectCountry: () -> Unit,
    onSelectServer: (VpnServer) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onRemoveCustom: (String) -> Unit
) {
    val pingColor = latencyColor(group.bestPingMs)
    val cardColor = if (isActiveCountry) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

    CleanCard(
        containerColor = cardColor,
        modifier = Modifier.testTag("vpn_country_card_${group.countryCode}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onQuickConnectCountry),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(text = group.flagEmoji, fontSize = 22.sp)
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = group.countryName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val pingText = if (group.bestPingMs < 999) "${group.bestPingMs} ms" else "—"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = pingText,
                        style = DsType.monoLabel.copy(fontWeight = FontWeight.Bold),
                        color = pingColor
                    )
                    Text(
                        text = "· ${group.servers.size} relays",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isActiveCountry) {
                Button(
                    onClick = onQuickConnectCountry,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("vpn_connect_country_${group.countryCode}")
                ) {
                    Text(
                        text = if (activeStage == VpnConnectionStage.CONNECTED) "On" else "…",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            } else {
                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.testTag("vpn_expand_country_${group.countryCode}")
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse relays" else "Show relays"
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(tween(150)) + expandVertically(tween(180)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(150))
        ) {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                group.servers.take(20).forEach { server ->
                    val isNodeActive = server.id == activeServerId && activeStage.isActiveOrTransitioning
                    VpnServerNodeRow(
                        server = server,
                        isFavorite = server.id in favoriteIds,
                        isActive = isNodeActive,
                        onClick = { onSelectServer(server) },
                        onToggleFavorite = { onToggleFavorite(server.id) },
                        onRemoveCustom = if (server.isCustom) {
                            { onRemoveCustom(server.id) }
                        } else null
                    )
                }
            }
        }
    }
}

@Composable
private fun VpnServerNodeRow(
    server: VpnServer,
    isFavorite: Boolean,
    isActive: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRemoveCustom: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("vpn_server_row_${server.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "${server.ip} · ${server.proto}:${server.port}",
                    style = DsType.monoLabel.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val speedMbps = (server.speedBps / 1_000_000.0).toInt()
                val pingLabel = if (server.effectivePingMs < 999) "${server.effectivePingMs} ms" else "—"
                val sub = buildString {
                    append(pingLabel)
                    if (speedMbps > 0) append(" · ${speedMbps} Mbps")
                    if (server.numVpnSessions > 0) append(" · ${server.numVpnSessions} users")
                }
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (onRemoveCustom != null) {
                IconButton(
                    onClick = onRemoveCustom,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete custom profile",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (isFavorite) "Remove favorite" else "Favorite server",
                    tint = if (isFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun latencyColor(pingMs: Int): Color = when {
    pingMs <= 90 -> Color(0xFF10B981)
    pingMs <= 200 -> Color(0xFFF59E0B)
    else -> Color(0xFF94A3B8)
}
