package com.example.feature.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.feature.tools.ToolCategory

/**
 * Quick filter toggle modes shared across All Tools and Category Detail screens.
 */
enum class ToolQuickFilter(val label: String) {
    ALL("All"),
    STARRED("Starred"),
    NO_ROOT("Normal"),
    PRO_SHIZUKU("Shizuku"),
    ROOT("Root")
}

/**
 * Elevated grouped section container (#13161E surface, 18dp rounded, subtle top-highlight hairline border).
 */
@Composable
fun ObsidianGroupedSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ObsidianPalette.ElevatedGroupSurface,
        border = BorderStroke(
            1.dp,
            Brush.verticalGradient(
                listOf(
                    ObsidianPalette.ElevatedGroupBorderTop,
                    ObsidianPalette.ElevatedGroupBorder
                )
            )
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

/**
 * Ultra-thin 0.5dp inset divider aligned cleanly with row text start.
 */
@Composable
fun ObsidianInsetDivider(
    startInset: Dp = 76.dp,
    endInset: Dp = 16.dp
) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startInset, end = endInset),
        thickness = 0.5.dp,
        color = ObsidianPalette.CategoryDivider
    )
}

/**
 * Grouped list container rendering tool rows separated by ultra-thin inset dividers.
 */
@Composable
fun GroupedToolListCard(
    tools: List<ToolRegistryEntry>,
    favoriteIds: Set<String>,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onLongPressTool: (ToolRegistryEntry) -> Unit,
    rowTagPrefix: String = "tool_row",
    modifier: Modifier = Modifier
) {
    if (tools.isEmpty()) return
    ObsidianGroupedSectionCard(modifier = modifier) {
        tools.forEachIndexed { index, tool ->
            GroupedToolRow(
                tool = tool,
                isFavorite = tool.id in favoriteIds,
                onClick = { onOpenTool(tool) },
                onLongClick = { onLongPressTool(tool) },
                onToggleFavorite = { onToggleFavorite(tool.id) },
                modifier = Modifier.testTag("${rowTagPrefix}_${tool.id}")
            )
            if (index < tools.lastIndex) {
                ObsidianInsetDivider(startInset = 66.dp, endInset = 14.dp)
            }
        }
    }
}

/**
 * Calm, detail-rich, beginner-friendly tool row designed to live inside [ObsidianGroupedSectionCard]:
 * - Left: 40dp softly tinted rounded-square icon (12dp radius)
 * - Center: SemiBold 15sp title, clean 2-line 12.5sp plain-English description, 1-2 muted micro-tags
 * - Right: Star favorite toggle + crisp chevron
 * Supports long-press to open [ToolQuickInfoSheet].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupedToolRow(
    tool: ToolRegistryEntry,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = categoryAccentColor(tool.category)
    val microTags = remember(tool.id) { toolMicroTagsFor(tool) }
    val haptic = LocalHapticFeedback.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onLongClickLabel = "Tool info for ${tool.name}",
                role = Role.Button
            )
            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ProCategoryIconBadge(
            icon = tool.icon,
            accent = accent,
            containerSize = 40.dp,
            iconSize = 20.dp,
            cornerRadius = 12.dp
        )

        Spacer(Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = tool.name,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    lineHeight = 20.sp
                ),
                color = ObsidianPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = tool.description,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp
                ),
                color = ObsidianPalette.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (microTags.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(top = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    microTags.forEach { tag ->
                        ToolMicroTagChip(tag = tag)
                    }
                }
            }
        }

        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("tool_fav_${tool.id}")
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                contentDescription = if (isFavorite) "Remove ${tool.name} from starred" else "Star ${tool.name}",
                tint = if (isFavorite) ObsidianPalette.StarGold else ObsidianPalette.TextMuted,
                modifier = Modifier.size(19.dp)
            )
        }

        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = ObsidianPalette.TextMuted,
            modifier = Modifier
                .padding(end = 6.dp)
                .size(18.dp)
        )
    }
}

/**
 * Muted, low-noise micro-tag pill under a tool description.
 */
@Composable
fun ToolMicroTagChip(
    tag: ToolMicroTag,
    modifier: Modifier = Modifier
) {
    val bgColor = tag.accent?.copy(alpha = 0.12f) ?: ObsidianPalette.SubCard
    val textColor = tag.accent ?: ObsidianPalette.TextSecondary
    val borderColor = tag.accent?.copy(alpha = 0.24f) ?: ObsidianPalette.Border

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = bgColor,
        border = BorderStroke(0.5.dp, borderColor)
    ) {
        Text(
            text = tag.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = if (tag.accent != null) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.1.sp
            ),
            color = textColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

/**
 * Elevated category row inside [ObsidianGroupedSectionCard] on Home "Browse by Category" & All Tools:
 * - 46dp glowing gradient icon tile (14dp radius)
 * - 15.5sp SemiBold #F5F7FA title + refined access badge ONLY where access differs
 * - 13sp Regular #94A3B8 description with full wrap (zero awkward truncation) + optional mixed-mode hint
 * - Sleek tabular pill count badge (#1C212E / #2B3245) + chevron
 */
@Composable
fun GroupedCategoryRow(
    category: ToolCategory,
    toolCount: Int,
    badgeCount: Int = 0,
    showMixedModeHint: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = categoryAccentColor(category)
    val categoryTierPill = remember(category) {
        when (category) {
            ToolCategory.NETWORK_PRIVACY -> "Privacy" to ObsidianPalette.CatNetwork
            ToolCategory.PRO_SHIZUKU -> "Shizuku · No Root" to ObsidianPalette.CatPro
            ToolCategory.ROOT_SUPERUSER -> "Root Required" to ObsidianPalette.CatRoot
            else -> null
        }
    }
    val mixedModeHint = remember(category, showMixedModeHint) {
        if (!showMixedModeHint) null
        else {
            val tiers = ToolRegistry.toolsForCategory(category).map { it.tier }.distinct()
            when {
                tiers.size <= 1 -> null
                ToolTier.FREE in tiers && ToolTier.PRO in tiers && ToolTier.ROOT in tiers ->
                    "Includes Normal + Shizuku + Root tools"
                ToolTier.FREE in tiers && ToolTier.PRO in tiers ->
                    "Includes Normal + Shizuku tools"
                ToolTier.FREE in tiers && ToolTier.ROOT in tiers ->
                    "Includes Normal + Root tools"
                else -> null
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                indication = androidx.compose.material3.ripple(),
                interactionSource = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ProCategoryIconBadge(
            icon = dashboardCategoryIcon(category),
            accent = accent,
            containerSize = 46.dp,
            iconSize = 22.dp,
            cornerRadius = 14.dp
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = category.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.5.sp,
                        lineHeight = 20.sp
                    ),
                    color = ObsidianPalette.CatTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                categoryTierPill?.let { (pillText, pillColor) ->
                    ProToolBadgePill(text = pillText, accent = pillColor)
                }
                if (badgeCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "$badgeCount new",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = dashboardCategorySubtitle(category),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                ),
                color = ObsidianPalette.CatDescription,
                maxLines = 3
            )
            if (mixedModeHint != null) {
                Text(
                    text = mixedModeHint,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = accent.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = ObsidianPalette.CountPillBg,
                border = BorderStroke(0.75.dp, ObsidianPalette.CountPillBorder)
            ) {
                Text(
                    text = toolCount.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = ObsidianPalette.CountPillText,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp)
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open ${category.title}",
                tint = ObsidianPalette.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Compact quick-filter toggle bar: All | Starred | No Root | Pro · Shizuku
 */
@Composable
fun QuickFilterToggleBar(
    selected: ToolQuickFilter,
    starredCount: Int,
    onSelect: (ToolQuickFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("quick_filter_toggle_bar"),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(ToolQuickFilter.entries, key = { "qf_${it.name}" }) { filter ->
            val isSelected = selected == filter
            val accent = when (filter) {
                ToolQuickFilter.ALL -> ObsidianPalette.TextPrimary
                ToolQuickFilter.STARRED -> ObsidianPalette.StarGold
                ToolQuickFilter.NO_ROOT -> ObsidianPalette.CatBattery
                ToolQuickFilter.PRO_SHIZUKU -> ObsidianPalette.CatPro
                ToolQuickFilter.ROOT -> ObsidianPalette.CatRoot
            }
            val bg = when {
                isSelected && filter == ToolQuickFilter.ALL -> ObsidianPalette.SurfaceElevated
                isSelected -> accent.copy(alpha = 0.16f)
                else -> Color.Transparent
            }
            val borderColor = when {
                isSelected && filter == ToolQuickFilter.ALL -> ObsidianPalette.BorderStrong
                isSelected -> accent.copy(alpha = 0.45f)
                else -> ObsidianPalette.GroupBorder
            }
            val labelText = if (filter == ToolQuickFilter.STARRED && starredCount > 0) {
                "${filter.label} ($starredCount)"
            } else {
                filter.label
            }

            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onSelect(filter) }
                    .testTag("quick_filter_${filter.name.lowercase()}"),
                shape = CircleShape,
                color = bg,
                border = BorderStroke(0.75.dp, borderColor)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (filter == ToolQuickFilter.STARRED) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = if (isSelected) ObsidianPalette.StarGold else ObsidianPalette.StarGold.copy(alpha = 0.65f),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (isSelected) accent else ObsidianPalette.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Reusable Quick Tool Info Bottom Sheet triggered by long-pressing any tool row
 * or tapping the `?` Info icon inside any tool screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolQuickInfoSheet(
    tool: ToolRegistryEntry,
    isFavorite: Boolean,
    isPinnedToHome: Boolean,
    onDismiss: () -> Unit,
    onOpenTool: (() -> Unit)? = null,
    onTogglePinToHome: (() -> Unit)? = null,
    onToggleFavorite: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val accent = categoryAccentColor(tool.category)
    val info = remember(tool.id) { toolQuickInfoFor(tool) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianPalette.Surface,
        contentColor = ObsidianPalette.TextPrimary,
        scrimColor = Color.Black.copy(alpha = 0.65f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 22.dp)
                .testTag("tool_quick_info_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: Icon + Name + Category + Star
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProCategoryIconBadge(
                    icon = tool.icon,
                    accent = accent,
                    containerSize = 48.dp,
                    iconSize = 24.dp,
                    cornerRadius = 14.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = tool.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        ),
                        color = ObsidianPalette.TextPrimary
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ToolMicroTagChip(ToolMicroTag(tool.category.title, accent))
                        info.microTags.take(1).forEach { tag ->
                            ToolMicroTagChip(tag)
                        }
                    }
                }
                if (onToggleFavorite != null) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("info_sheet_star_btn")
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            contentDescription = if (isFavorite) "Unstar tool" else "Star tool",
                            tint = if (isFavorite) ObsidianPalette.StarGold else ObsidianPalette.TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // What this tool does
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianPalette.SubCard,
                border = BorderStroke(1.dp, ObsidianPalette.GroupBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "What this tool does",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        ),
                        color = ObsidianPalette.TextMuted
                    )
                    Text(
                        text = info.whatItDoes,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp
                        ),
                        color = ObsidianPalette.TextPrimary
                    )
                }
            }

            // Permissions / Requirements
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianPalette.SubCard,
                border = BorderStroke(1.dp, ObsidianPalette.GroupBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Permissions & Requirements",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            ),
                            color = ObsidianPalette.TextMuted
                        )
                        Surface(
                            shape = CircleShape,
                            color = info.requirementAccent.copy(alpha = 0.14f),
                            border = BorderStroke(0.75.dp, info.requirementAccent.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (tool.tier == ToolTier.FREE) Icons.Rounded.CheckCircle else Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = info.requirementAccent,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = info.requirementBadge,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = info.requirementAccent
                                )
                            }
                        }
                    }
                    Text(
                        text = info.permissionsNote,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 17.5.sp
                        ),
                        color = ObsidianPalette.TextSecondary
                    )
                }
            }

            // Actions
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onOpenTool != null) {
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenTool()
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = ObsidianPalette.Background
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("info_sheet_open_tool_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Open Tool",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp
                        )
                    }
                }

                if (onTogglePinToHome != null) {
                    OutlinedButton(
                        onClick = onTogglePinToHome,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isPinnedToHome) ObsidianPalette.StarGold.copy(alpha = 0.45f) else ObsidianPalette.BorderStrong
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("info_sheet_pin_home_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = null,
                            tint = if (isPinnedToHome) ObsidianPalette.StarGold else ObsidianPalette.TextPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isPinnedToHome) "Pinned to Home Favorites" else "Pin to Home Favorites",
                            color = if (isPinnedToHome) ObsidianPalette.StarGold else ObsidianPalette.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        )
                    }
                }
            }
        }
    }
}
