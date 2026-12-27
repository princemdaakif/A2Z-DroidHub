package com.example.feature.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.core.ui.AppSymbols
import com.example.core.ui.DesignTokens
import com.example.core.ui.SubtleStatusChip
import com.example.core.ui.TonalIconTile

@Immutable
private data class RecommendedPermissionStep(
    val id: String,
    val title: String,
    val description: String,
    val permission: String,
    val icon: ImageVector
)

private fun buildRecommendedSteps(): List<RecommendedPermissionStep> = buildList {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(
            RecommendedPermissionStep(
                id = "notifications",
                title = "Notifications",
                description = "App Store updates, price-drop alerts, and backup reminders.",
                permission = Manifest.permission.POST_NOTIFICATIONS,
                icon = AppSymbols.Notifications
            )
        )
        add(
            RecommendedPermissionStep(
                id = "nearby_wifi",
                title = "Nearby Wi-Fi",
                description = "Quick Share & Phone Clone peer discovery over Wi-Fi Direct.",
                permission = Manifest.permission.NEARBY_WIFI_DEVICES,
                icon = AppSymbols.Wifi
            )
        )
    } else {
        add(
            RecommendedPermissionStep(
                id = "location",
                title = "Location (Wi-Fi Scan)",
                description = "Needed on Android 12 and below to discover Wi-Fi Analyzer & Quick Share peers.",
                permission = Manifest.permission.ACCESS_FINE_LOCATION,
                icon = AppSymbols.Wifi
            )
        )
    }
    add(
        RecommendedPermissionStep(
            id = "camera",
            title = "Camera",
            description = "Document Scanner, QR Scanner, and Quick Share QR pairing.",
            permission = Manifest.permission.CAMERA,
            icon = AppSymbols.Camera
        )
    )
    add(
        RecommendedPermissionStep(
            id = "microphone",
            title = "Microphone",
            description = "Sound & Decibel Meter and audio diagnostics.",
            permission = Manifest.permission.RECORD_AUDIO,
            icon = AppSymbols.GraphicEq
        )
    )
}

private fun isPermissionGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/**
 * Non-blocking First-Run Optional Permission setup.
 * - Top bar has "Skip all".
 * - Every permission step has an explicit "Skip" button.
 * - Includes "Allow all recommended" batch button.
 * - Never includes Shizuku and never asks again at launch once completed or skipped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirstRunPermissionScreen(
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val steps = remember { buildRecommendedSteps() }
    var refreshTick by remember { mutableIntStateOf(0) }
    var skippedIds by remember { mutableStateOf(emptySet<String>()) }

    BackHandler(onBack = onFinish)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refreshTick++
    }

    val singleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        refreshTick++
    }

    val multiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        refreshTick++
        onFinish()
    }

    val grantedMap = remember(refreshTick) {
        steps.associate { it.id to isPermissionGranted(context, it.permission) }
    }
    val pendingToRequest = remember(grantedMap) {
        steps.filter { grantedMap[it.id] != true }.map { it.permission }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Optional Permissions",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = DesignTokens.WeightStrong)
                    )
                },
                actions = {
                    TextButton(
                        onClick = onFinish,
                        modifier = Modifier.testTag("first_run_skip_all_btn")
                    ) {
                        Text(
                            text = "Skip all",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = DesignTokens.WeightStrong)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 0.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = DesignTokens.Spacing, vertical = DesignTokens.SpaceMd),
                    verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)
                ) {
                    Button(
                        onClick = {
                            if (pendingToRequest.isEmpty()) {
                                onFinish()
                            } else {
                                multiLauncher.launch(pendingToRequest.toTypedArray())
                            }
                        },
                        shape = DesignTokens.ChipShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("first_run_allow_all_btn")
                    ) {
                        Text(
                            text = if (pendingToRequest.isEmpty()) "All set — Go to Home" else "Allow all recommended",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = DesignTokens.WeightStrong)
                        )
                    }
                    TextButton(
                        onClick = onFinish,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("first_run_continue_btn")
                    ) {
                        Text(
                            text = "Continue to Home",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = DesignTokens.WeightStrong)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(DesignTokens.Spacing),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceMd)
        ) {
            item(key = "header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DesignTokens.BoxShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(DesignTokens.Spacing),
                    verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)
                ) {
                    Text(
                        text = "Choose what A2Z DroidHub can use",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = DesignTokens.WeightStrong),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Every permission is optional. You can skip any step now and manage access anytime in Permission Center or inside a tool.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Normal),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(steps, key = { it.id }) { step ->
                val isGranted = grantedMap[step.id] == true
                val isSkipped = step.id in skippedIds
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DesignTokens.BoxShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(DesignTokens.Spacing),
                    verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceMd)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TonalIconTile(
                            idleIcon = step.icon,
                            selected = isGranted,
                            tileSize = DesignTokens.ListIconTileSize,
                            iconSize = DesignTokens.StandardIconSize
                        )
                        Spacer(Modifier.width(DesignTokens.SpaceMd))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = step.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = DesignTokens.WeightStrong),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = step.description,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Normal),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isGranted) {
                            SubtleStatusChip(
                                text = "Allowed",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        } else if (isSkipped) {
                            SubtleStatusChip(text = "Skipped")
                        }
                    }

                    if (!isGranted) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { skippedIds = skippedIds + step.id },
                                modifier = Modifier.testTag("first_run_skip_${step.id}")
                            ) {
                                Text(
                                    text = if (isSkipped) "Skipped" else "Skip",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = DesignTokens.WeightStrong)
                                )
                            }
                            Spacer(Modifier.width(DesignTokens.SpaceSm))
                            FilledTonalButton(
                                onClick = { singleLauncher.launch(step.permission) },
                                shape = DesignTokens.ChipShape,
                                modifier = Modifier.testTag("first_run_allow_${step.id}")
                            ) {
                                Text(
                                    text = "Allow",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = DesignTokens.WeightStrong)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
