package com.example.feature.dns

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.AppSymbols
import com.example.core.ui.CleanCard
import com.example.core.ui.DesignTokens
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.core.ui.TonalIconTile
import com.example.ui.theme.SyncModalSystemBars

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DnsScreen(
    viewModel: DnsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Automatically refresh read-only Private DNS status when returning from system Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .testTag("dns_provider_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. CURRENT PRIVATE DNS (READ-ONLY)
            item(key = "dns_current_card") {
                CleanCard(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TonalIconTile(
                            idleIcon = AppSymbols.Shield,
                            selected = state.currentStatus.isHostnameActive,
                            tileSize = DesignTokens.ListIconTileSize,
                            iconSize = DesignTokens.StandardIconSize
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Current Private DNS",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (state.currentStatus.isHostnameActive) {
                                    state.currentStatus.hostname
                                } else {
                                    state.currentStatus.modeLabel
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (state.currentStatus.isHostnameActive) {
                                    "Encrypted DNS-over-TLS is active"
                                } else {
                                    "Tap any provider below to copy its hostname and open Android Settings"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = viewModel::refreshStatus,
                            modifier = Modifier.testTag("dns_refresh_status")
                        ) {
                            Icon(AppSymbols.Refresh, contentDescription = "Refresh DNS status")
                        }
                    }
                }
            }

            // 2. SPEED TEST ACTION
            item(key = "dns_speed_card") {
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TonalIconTile(
                            idleIcon = AppSymbols.Speed,
                            tileSize = DesignTokens.ListIconTileSize,
                            iconSize = DesignTokens.StandardIconSize
                        )
                        Column(Modifier.weight(1f)) {
                            Text("DNS speed test", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (state.sortedBySpeed) {
                                    "Providers sorted by fastest response"
                                } else {
                                    "Measure port 853 latency and sort fastest first"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = viewModel::runSpeedTest,
                            enabled = !state.isTestingSpeed,
                            modifier = Modifier.testTag("dns_speed_test_btn")
                        ) {
                            if (state.isTestingSpeed) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Test")
                            }
                        }
                    }
                }
            }

            // 3. PROVIDERS LIST HEADER
            item(key = "dns_providers_header") {
                SectionHeader("DNS providers (${state.presets.size})")
            }

            // 4. 11 PROVIDERS COMPACT ROWS
            items(state.presets, key = { it.id }) { preset ->
                val effectiveHost = viewModel.resolveEffectiveHostname(preset)
                val isActive = viewModel.isProviderActive(preset)
                val latency = state.latencyMs[preset.id]

                CleanCard(
                    containerColor = if (isActive) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.selectProvider(preset) }
                            .padding(vertical = 2.dp)
                            .testTag("dns_provider_${preset.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TonalIconTile(
                            idleIcon = AppSymbols.Dns,
                            selectedIcon = AppSymbols.CheckCircle,
                            selected = isActive,
                            tileSize = DesignTokens.ListIconTileSize,
                            iconSize = DesignTokens.StandardIconSize
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (isActive) {
                                    SubtleStatusChip(
                                        text = "Active",
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Text(
                                text = effectiveHost,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = preset.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (latency != null) {
                                SubtleStatusChip("${latency} ms")
                            } else {
                                SubtleStatusChip(preset.category)
                            }
                            Icon(
                                imageVector = AppSymbols.ContentCopy,
                                contentDescription = "Copy ${preset.name} hostname",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // NextDNS Config ID field
                    if (preset.requiresConfigId) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = state.nextDnsConfigId,
                            onValueChange = viewModel::onNextDnsIdChanged,
                            label = { Text("NextDNS Config ID (optional)") },
                            placeholder = { Text("e.g. abc123") },
                            supportingText = { Text("Builds ${effectiveHost}") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dns_nextdns_id_input")
                        )
                    }
                }
            }

            // 5. CUSTOM HOSTNAME SECTION
            item(key = "dns_custom_section") {
                SectionHeader("Custom hostname")
                CleanCard {
                    OutlinedTextField(
                        value = state.customHostname,
                        onValueChange = viewModel::onCustomHostnameChanged,
                        label = { Text("Private DNS hostname") },
                        placeholder = { Text("dns.example.com") },
                        isError = state.customError != null,
                        supportingText = {
                            Text(state.customError ?: "Enter any valid DNS-over-TLS hostname (no https://)")
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dns_custom_hostname_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = viewModel::selectCustomHostname,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dns_custom_copy_btn")
                    ) {
                        Icon(AppSymbols.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Copy & show setup guide")
                    }
                }
            }
        }
    }

    // GUIDED SETUP BOTTOM SHEET
    val sheetData = state.activeGuideSheet
    if (sheetData != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = viewModel::dismissGuideSheet,
            sheetState = sheetState,
            modifier = Modifier.statusBarsPadding()
        ) {
            SyncModalSystemBars()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = sheetData.providerName,
                        style = MaterialTheme.typography.titleLarge
                    )
                    SubtleStatusChip(
                        text = "Copied",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                // Large readable hostname box
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = sheetData.hostname,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = viewModel::copyGuideHostnameAgain,
                            modifier = Modifier.testTag("dns_guide_copy_again")
                        ) {
                            Icon(AppSymbols.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy again")
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = "How to enable Private DNS",
                    style = MaterialTheme.typography.titleMedium
                )

                val steps = listOf(
                    "Tap \"Open Network Settings\" below",
                    "Tap \"Private DNS\"",
                    "Choose \"Private DNS provider hostname\"",
                    "Long-press the box and tap \"Paste\"",
                    "Tap \"Save\""
                )
                steps.forEachIndexed { idx, step ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SubtleStatusChip("${idx + 1}")
                        Text(
                            text = step,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }

                Text(
                    text = "Note: Menu names vary slightly by brand (for example, Connections → More connection settings on Samsung, Connection & sharing on Xiaomi, or Network & internet on Pixel and OnePlus).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = viewModel::openNetworkSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dns_open_network_settings_btn")
                ) {
                    Icon(AppSymbols.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open Network Settings")
                }
            }
        }
    }
}
