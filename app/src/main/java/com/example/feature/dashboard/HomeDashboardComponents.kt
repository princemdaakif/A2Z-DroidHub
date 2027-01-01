package com.example.feature.dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ui.rememberSpringPressInteraction

/**
 * Dual-tone luminous squircle icon badge used for the Top 9 flagship tools on Home.
 * Renders crisply without heavy blur or drop-shadow overhead.
 */
@Composable
fun HomeFlagshipIconBadge(
    icon: ImageVector,
    accent: Color,
    accentSecondary: Color,
    modifier: Modifier = Modifier,
    containerSize: Dp = 52.dp,
    iconSize: Dp = 26.dp,
    cornerRadius: Dp = 16.dp
) {
    val isDark = com.example.ui.theme.LocalDroidHubColors.current.isDark
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = remember(accent, accentSecondary, isDark) {
        if (isDark) {
            Brush.linearGradient(
                colors = listOf(
                    accent.copy(alpha = 0.28f),
                    accentSecondary.copy(alpha = 0.16f)
                )
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    accent.copy(alpha = 0.20f),
                    accentSecondary.copy(alpha = 0.10f)
                )
            )
        }
    }
    Box(
        modifier = modifier
            .size(containerSize)
            .clip(shape)
            .background(bgBrush)
            .let { mod ->
                if (isDark) {
                    mod.padding(0.dp)
                } else mod
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.matchParentSize(),
            shape = shape,
            color = Color.Transparent,
            border = BorderStroke(
                width = 1.dp,
                color = accent.copy(alpha = if (isDark) 0.42f else 0.28f)
            )
        ) {}
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isDark) Color(0xFFF8FAFC) else accentSecondary,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Flagship Cobalt-Emerald Gradient "My Phone" Hero Card with 4 live tabular metrics
 * and sleek animated mini progress bars underneath each metric.
 */
@Composable
fun RedesignedPhoneHeroCard(
    ramPct: Int,
    storagePct: Int,
    cpuPct: Int,
    tempC: Float,
    currentHz: Int,
    updatesCount: Int,
    reduceAnimations: Boolean,
    onOpenDeviceInfo: () -> Unit,
    onOpenAppsUpdates: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.985f
    )
    val shape = RoundedCornerShape(24.dp)
    val heroBrush = remember {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF0E2960),
                Color(0xFF143C8A),
                Color(0xFF0F4C5C)
            )
        )
    }
    val tempLabel = if (tempC > 0f) "${"%.1f".format(tempC)}°" else "—"
    val tempFraction = if (tempC > 0f) ((tempC - 20f) / 30f).coerceIn(0.08f, 1f) else 0f

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = Color.White),
                role = Role.Button,
                onClick = onOpenDeviceInfo
            )
            .testTag("hero_device_status_card"),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(heroBrush)
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF34D399))
                        )
                        Text(
                            text = "My phone",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            ),
                            color = Color.White
                        )
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "${currentHz} Hz",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 10.5.sp
                                ),
                                color = Color(0xFFD1FAE5),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        if (updatesCount > 0) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF10B981),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable(onClick = onOpenAppsUpdates)
                                    .testTag("dashboard_updates_banner")
                            ) {
                                Text(
                                    text = "$updatesCount updates",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.5.sp
                                    ),
                                    color = Color(0xFF042218),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = "Details",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            ),
                            color = Color.White.copy(alpha = 0.92f)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Open device details",
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HeroMiniGaugeColumn(
                        value = "$ramPct%",
                        label = "RAM",
                        fraction = ramPct / 100f,
                        barColor = Color(0xFF38BDF8),
                        reduceAnimations = reduceAnimations,
                        modifier = Modifier.weight(1f)
                    )
                    HeroMiniGaugeColumn(
                        value = "$storagePct%",
                        label = "Storage",
                        fraction = storagePct / 100f,
                        barColor = Color(0xFF34D399),
                        reduceAnimations = reduceAnimations,
                        modifier = Modifier.weight(1f)
                    )
                    HeroMiniGaugeColumn(
                        value = "$cpuPct%",
                        label = "CPU",
                        fraction = cpuPct / 100f,
                        barColor = Color(0xFFA78BFA),
                        reduceAnimations = reduceAnimations,
                        modifier = Modifier.weight(1f)
                    )
                    HeroMiniGaugeColumn(
                        value = tempLabel,
                        label = "Temp",
                        fraction = tempFraction,
                        barColor = if (tempC >= 40f) Color(0xFFF59E0B) else Color(0xFF2DD4BF),
                        reduceAnimations = reduceAnimations,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroMiniGaugeColumn(
    value: String,
    label: String,
    fraction: Float,
    barColor: Color,
    reduceAnimations: Boolean,
    modifier: Modifier = Modifier
) {
    val animatedFill by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = if (reduceAnimations) 0 else 280),
        label = "hero_metric_$label"
    )
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                fontFeatureSettings = "tnum"
            ),
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.5.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedFill)
                    .height(3.5.dp)
                    .clip(CircleShape)
                    .background(barColor)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            ),
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Single crisp tile inside the Top 9 Useful Tools 3×3 grid.
 * Features a dual-tone squircle icon badge, optional live micro-badge (real data only),
 * bold title, and muted 2-word subtitle with zero clutter.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UsefulToolBentoTile(
    tile: QuickAccessCandidate,
    liveBadgeText: String?,
    reduceAnimations: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = com.example.ui.theme.LocalDroidHubColors.current.isDark
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.955f
    )
    val shape = RoundedCornerShape(22.dp)
    val cardBorder = if (isDark) {
        BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    } else {
        BorderStroke(1.dp, ObsidianPalette.Border)
    }

    Surface(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = tile.accent),
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = shape,
        color = ObsidianPalette.Surface,
        border = cardBorder,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 122.dp)
                .padding(horizontal = 8.dp, vertical = 14.dp)
        ) {
            if (!liveBadgeText.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = tile.accent,
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Text(
                        text = liveBadgeText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color(0xFF041418),
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                HomeFlagshipIconBadge(
                    icon = tile.icon,
                    accent = tile.accent,
                    accentSecondary = tile.accentSecondary,
                    containerSize = 52.dp,
                    iconSize = 25.dp,
                    cornerRadius = 16.dp
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = tile.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.8.sp,
                            letterSpacing = (-0.1).sp
                        ),
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = tile.shortHint,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.8.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = ObsidianPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/**
 * Editable section header for the Top 9 Useful Tools grid.
 */
@Composable
fun UsefulToolsSectionHeader(
    count: Int,
    maxCount: Int,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Useful tools",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    letterSpacing = (-0.2).sp
                ),
                color = ObsidianPalette.TextPrimary
            )
            Surface(
                shape = CircleShape,
                color = Color(0xFF10B981).copy(alpha = 0.14f)
            ) {
                Text(
                    text = "$count/$maxCount",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = Color(0xFF10B981),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        Surface(
            onClick = onEditClick,
            shape = CircleShape,
            color = ObsidianPalette.Surface,
            border = BorderStroke(1.dp, ObsidianPalette.Border.copy(alpha = 0.7f)),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("dashboard_edit_quick_access_btn")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (count == 0) Icons.Rounded.Add else Icons.Rounded.Edit,
                    contentDescription = if (count == 0) "Add useful tools" else "Edit useful tools",
                    tint = Color(0xFF10B981),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (count == 0) "Add" else "Edit",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianPalette.TextPrimary
                )
            }
        }
    }
}

/**
 * Large editable card displayed when the user has not added any tools to Home yet.
 * Keeps the Home screen minimal while making customization immediately discoverable.
 */
@Composable
fun EmptyUsefulToolsCard(
    reduceAnimations: Boolean,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = com.example.ui.theme.LocalDroidHubColors.current.isDark
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.98f
    )
    val shape = RoundedCornerShape(24.dp)
    val emerald = Color(0xFF10B981)
    val cyan = Color(0xFF38BDF8)
    val cardBrush = remember(isDark) {
        if (isDark) {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF131929),
                    Color(0xFF0F202F),
                    Color(0xFF131929)
                )
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    emerald.copy(alpha = 0.08f),
                    cyan.copy(alpha = 0.06f)
                )
            )
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = emerald),
                role = Role.Button,
                onClick = onAddClick
            )
            .testTag("empty_useful_tools_card"),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(
            width = 1.dp,
            color = emerald.copy(alpha = if (isDark) 0.36f else 0.4f)
        ),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 204.dp)
                .background(cardBrush)
                .padding(horizontal = 24.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeFlagshipIconBadge(
                    icon = Icons.Rounded.Add,
                    accent = emerald,
                    accentSecondary = cyan,
                    containerSize = 62.dp,
                    iconSize = 30.dp,
                    cornerRadius = 20.dp
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Add your tools here",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            letterSpacing = (-0.2).sp
                        ),
                        color = ObsidianPalette.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Nothing is shown unless you add it. Pick AI Photo Studio, Game Controller, VPN, PC Input, or any tool you use.",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.8.sp,
                            lineHeight = 18.sp
                        ),
                        color = ObsidianPalette.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(2.dp))
                Button(
                    onClick = onAddClick,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = emerald,
                        contentColor = Color(0xFF042218)
                    ),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("empty_useful_tools_edit_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Edit & Add Tools",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

/**
 * Full-featured dark cobalt & emerald ModalBottomSheet for editing & reordering
 * up to 9 flagship Useful Tools (basic everyday tools are excluded).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditTopUsefulToolsSheet(
    allCandidates: List<QuickAccessCandidate>,
    currentIds: List<String>,
    onSave: (List<String>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val maxCount = HomeQuickToolsCatalog.MAX_USEFUL_TOOLS
    val selectedIds = remember { mutableStateListOf<String>().apply { addAll(currentIds.take(maxCount)) } }
    var searchQuery by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf("All") }

    val byId = remember(allCandidates) { allCandidates.associateBy { it.id } }
    val groups = remember { listOf("All", "Featured", "Media", "Network", "Device") }

    val filteredCandidates = remember(allCandidates, searchQuery, selectedGroup) {
        val q = searchQuery.trim().lowercase()
        allCandidates.filter { item ->
            val groupMatch = selectedGroup == "All" || item.groupLabel == selectedGroup
            val queryMatch = q.isEmpty() ||
                item.label.lowercase().contains(q) ||
                item.shortHint.lowercase().contains(q) ||
                item.subtitle.lowercase().contains(q)
            groupMatch && queryMatch
        }
    }

    val isDark = com.example.ui.theme.LocalDroidHubColors.current.isDark
    val sheetBg = if (isDark) Color(0xFF0B0F1A) else ObsidianPalette.Background
    val cardBg = if (isDark) Color(0xFF131929) else ObsidianPalette.Surface
    val emerald = Color(0xFF10B981)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = ObsidianPalette.TextPrimary,
        modifier = Modifier.testTag("edit_useful_tools_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Sheet Title Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Edit Useful Tools (${selectedIds.size}/$maxCount)",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianPalette.TextPrimary
                    )
                    Text(
                        text = if (selectedIds.isEmpty()) {
                            "Tap any tool below to pin it to your Home screen."
                        } else {
                            "Pick, reorder, or remove tools anytime — Home shows only what you add."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianPalette.TextSecondary
                    )
                }
                if (selectedIds.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            selectedIds.clear()
                            onReset()
                        },
                        modifier = Modifier.testTag("edit_tools_reset_btn")
                    ) {
                        Text("Clear all", color = emerald, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Active Pinned Strip with reorder arrows + remove
            if (selectedIds.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_tools_selected_strip")
                ) {
                    itemsIndexed(
                        items = selectedIds.toList(),
                        key = { _, id -> "pinned_$id" }
                    ) { index, id ->
                        val item = byId[id] ?: return@itemsIndexed
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cardBg,
                            border = BorderStroke(1.dp, item.accent.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${index + 1}. ${item.label}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ObsidianPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (index > 0) {
                                    IconButton(
                                        onClick = {
                                            val tmp = selectedIds[index - 1]
                                            selectedIds[index - 1] = selectedIds[index]
                                            selectedIds[index] = tmp
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = "Move ${item.label} left",
                                            tint = ObsidianPalette.TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                if (index < selectedIds.lastIndex) {
                                    IconButton(
                                        onClick = {
                                            val tmp = selectedIds[index + 1]
                                            selectedIds[index + 1] = selectedIds[index]
                                            selectedIds[index] = tmp
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                            contentDescription = "Move ${item.label} right",
                                            tint = ObsidianPalette.TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { selectedIds.remove(id) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove ${item.label}",
                                        tint = ObsidianPalette.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Search box
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Filter flagship tools…") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = ObsidianPalette.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = emerald,
                    unfocusedBorderColor = ObsidianPalette.Border
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_tools_search_input")
            )

            // Filter Chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(groups, key = { "grp_$it" }) { group ->
                    val active = selectedGroup == group
                    FilterChip(
                        selected = active,
                        onClick = { selectedGroup = group },
                        label = {
                            Text(
                                text = group,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = emerald.copy(alpha = 0.2f),
                            selectedLabelColor = emerald
                        ),
                        border = null
                    )
                }
            }

            // Scrollable Tools List
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filteredCandidates, key = { "cand_${it.id}" }) { item ->
                    val isPinned = item.id in selectedIds
                    val canAdd = !isPinned && selectedIds.size < maxCount
                    Surface(
                        onClick = {
                            if (isPinned) {
                                selectedIds.remove(item.id)
                            } else if (canAdd) {
                                selectedIds.add(item.id)
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isPinned) item.accent.copy(alpha = 0.12f) else cardBg,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isPinned) item.accent.copy(alpha = 0.5f) else ObsidianPalette.Border.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_tool_row_${item.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            HomeFlagshipIconBadge(
                                icon = item.icon,
                                accent = item.accent,
                                accentSecondary = item.accentSecondary,
                                containerSize = 40.dp,
                                iconSize = 20.dp,
                                cornerRadius = 12.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ObsidianPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ObsidianPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isPinned -> item.accent
                                            canAdd -> ObsidianPalette.SurfaceElevated
                                            else -> ObsidianPalette.SurfaceElevated.copy(alpha = 0.4f)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPinned) Icons.Rounded.Check else Icons.Rounded.Add,
                                    contentDescription = if (isPinned) "Pinned" else "Add",
                                    tint = if (isPinned) Color(0xFF041418) else ObsidianPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Footer Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onSave(selectedIds.toList()) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = emerald,
                        contentColor = Color(0xFF042218)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 48.dp)
                        .testTag("edit_tools_save_btn")
                ) {
                    Text(
                        text = if (selectedIds.isEmpty()) "Save" else "Save (${selectedIds.size})",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
