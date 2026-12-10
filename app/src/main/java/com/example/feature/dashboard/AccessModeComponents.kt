package com.example.feature.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.feature.root.RootAccessState
import com.example.feature.root.RootEnvironmentInfo
import com.example.feature.shizuku.ShizukuStatus

enum class AccessModeTab(
    val title: String,
    val subtitle: String,
    val tier: ToolTier?,
    val accent: Color
) {
    ALL("All", "All Modes", null, ObsidianPalette.CatTransfer),
    NORMAL("Normal", "No Root Needed", ToolTier.FREE, ObsidianPalette.CatBattery),
    SHIZUKU("Shizuku", "No-Root ADB Pro", ToolTier.PRO, ObsidianPalette.CatPro),
    ROOT("Root", "Superuser & LSPosed", ToolTier.ROOT, ObsidianPalette.CatRoot)
}

@Immutable
private data class ModeDotVisual(
    val fill: Color?,
    val ring: Color
)

@Composable
fun ModesGuideHelpButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
        modifier = modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(
                indication = androidx.compose.material3.ripple(),
                interactionSource = null,
                role = Role.Button,
                onClick = onClick
            )
            .testTag("modes_guide_help_btn")
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                contentDescription = "Compare access modes guide",
                tint = ObsidianPalette.TextSecondary,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

/**
 * Pro Access-Tier Switcher (`All` | `Normal` | `Shizuku` | `Root`) with live status dots & tool counts.
 */
@Composable
fun ProAccessTierSwitcher(
    selectedMode: AccessModeTab,
    modeCounts: Map<AccessModeTab, Int>,
    shizukuStatus: ShizukuStatus,
    rootEnv: RootEnvironmentInfo,
    onSelectMode: (AccessModeTab) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: PaddingValues = PaddingValues(0.dp)
) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pro_access_tier_switcher"),
        contentPadding = horizontalPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(AccessModeTab.entries, key = { "mode_pill_${it.name}" }) { mode ->
            val isSelected = selectedMode == mode
            val count = modeCounts[mode] ?: 0
            val dotVisual: ModeDotVisual? = when (mode) {
                AccessModeTab.ALL -> null
                AccessModeTab.NORMAL -> ModeDotVisual(
                    fill = ObsidianPalette.CatBattery,
                    ring = ObsidianPalette.CatBattery
                )
                AccessModeTab.SHIZUKU -> when (shizukuStatus) {
                    ShizukuStatus.READY -> ModeDotVisual(
                        fill = ObsidianPalette.CatPro,
                        ring = ObsidianPalette.CatPro
                    )
                    ShizukuStatus.PERMISSION_REQUIRED -> ModeDotVisual(
                        fill = ObsidianPalette.CatStorage,
                        ring = ObsidianPalette.CatStorage
                    )
                    else -> ModeDotVisual(
                        fill = null,
                        ring = ObsidianPalette.CatPro.copy(alpha = 0.55f)
                    )
                }
                AccessModeTab.ROOT -> when (rootEnv.accessState) {
                    RootAccessState.ROOT_GRANTED -> ModeDotVisual(
                        fill = ObsidianPalette.CatRoot,
                        ring = ObsidianPalette.CatRoot
                    )
                    RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> ModeDotVisual(
                        fill = ObsidianPalette.CatStorage,
                        ring = ObsidianPalette.CatStorage
                    )
                    RootAccessState.NOT_ROOTED -> ModeDotVisual(
                        fill = null,
                        ring = ObsidianPalette.TextMuted.copy(alpha = 0.7f)
                    )
                }
            }

            val pillBg = if (isSelected) {
                mode.accent.copy(alpha = 0.16f)
            } else {
                ObsidianPalette.Surface
            }
            val pillBorder = if (isSelected) {
                mode.accent.copy(alpha = 0.52f)
            } else {
                ObsidianPalette.ElevatedGroupBorder
            }

            Surface(
                shape = CircleShape,
                color = pillBg,
                border = BorderStroke(if (isSelected) 1.2.dp else 1.dp, pillBorder),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        indication = androidx.compose.material3.ripple(),
                        interactionSource = null,
                        role = Role.Tab,
                        onClick = { onSelectMode(mode) }
                    )
                    .testTag("access_tier_pill_${mode.name.lowercase()}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (dotVisual != null) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .let { base ->
                                    if (dotVisual.fill != null) {
                                        base.background(dotVisual.fill)
                                    } else {
                                        base.border(1.5.dp, dotVisual.ring, CircleShape)
                                    }
                                }
                        )
                    }
                    Text(
                        text = mode.title,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 12.5.sp
                        ),
                        color = if (isSelected) ObsidianPalette.TextPrimary else ObsidianPalette.TextSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (isSelected) mode.accent.copy(alpha = 0.22f) else ObsidianPalette.CountPillBg
                    ) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (isSelected) mode.accent else ObsidianPalette.TextMuted,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Dynamic Contextual Mode Explainer Card right underneath the switcher.
 * Collapsible to a clean 1-line summary bar, animated smoothly across modes.
 */
@Composable
fun DynamicModeExplainerCard(
    selectedMode: AccessModeTab,
    shizukuStatus: ShizukuStatus,
    rootEnv: RootEnvironmentInfo,
    isCheckingRoot: Boolean,
    collapsed: Boolean,
    reduceAnimations: Boolean,
    onToggleCollapsed: () -> Unit,
    onSelectMode: (AccessModeTab) -> Unit,
    onOpenCompareSheet: () -> Unit,
    onSetupShizuku: () -> Unit,
    onGrantShizuku: () -> Unit,
    onRecheckShizuku: () -> Unit,
    onRecheckRoot: () -> Unit,
    onOpenRootManager: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = selectedMode.accent
    val shape = RoundedCornerShape(16.dp)
    val borderColor = if (selectedMode == AccessModeTab.ALL) {
        ObsidianPalette.ElevatedGroupBorder
    } else {
        accent.copy(alpha = 0.36f)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("mode_explainer_card"),
        shape = shape,
        color = ObsidianPalette.ElevatedGroupSurface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            accent.copy(alpha = if (selectedMode == AccessModeTab.ALL) 0.04f else 0.10f),
                            Color.Transparent
                        )
                    )
                )
        ) {
            AnimatedContent(
                targetState = selectedMode to collapsed,
                transitionSpec = {
                    if (reduceAnimations) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    }
                },
                label = "mode_explainer_content"
            ) { (mode, isCollapsed) ->
                if (mode == AccessModeTab.ALL) {
                    AllModesOverviewStrip(
                        shizukuStatus = shizukuStatus,
                        rootEnv = rootEnv,
                        onSelectMode = onSelectMode,
                        onOpenCompareSheet = onOpenCompareSheet
                    )
                } else if (isCollapsed) {
                    CollapsedModeSummaryBar(
                        mode = mode,
                        shizukuStatus = shizukuStatus,
                        rootEnv = rootEnv,
                        onExpand = onToggleCollapsed
                    )
                } else {
                    when (mode) {
                        AccessModeTab.NORMAL -> NormalModeExplainerBody(onCollapse = onToggleCollapsed)
                        AccessModeTab.SHIZUKU -> ShizukuModeExplainerBody(
                            status = shizukuStatus,
                            onCollapse = onToggleCollapsed,
                            onSetupShizuku = onSetupShizuku,
                            onGrantShizuku = onGrantShizuku,
                            onRecheckShizuku = onRecheckShizuku
                        )
                        AccessModeTab.ROOT -> RootModeExplainerBody(
                            rootEnv = rootEnv,
                            isCheckingRoot = isCheckingRoot,
                            onCollapse = onToggleCollapsed,
                            onRecheckRoot = onRecheckRoot,
                            onOpenRootManager = onOpenRootManager
                        )
                        AccessModeTab.ALL -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun AllModesOverviewStrip(
    shizukuStatus: ShizukuStatus,
    rootEnv: RootEnvironmentInfo,
    onSelectMode: (AccessModeTab) -> Unit,
    onOpenCompareSheet: () -> Unit
) {
    val shizukuReady = shizukuStatus == ShizukuStatus.READY
    val shizukuStateText = when (shizukuStatus) {
        ShizukuStatus.READY -> "Active"
        ShizukuStatus.PERMISSION_REQUIRED -> "Grant"
        else -> "Setup"
    }
    val rootStateText = when (rootEnv.accessState) {
        RootAccessState.ROOT_GRANTED -> "Active"
        RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> "Grant"
        RootAccessState.NOT_ROOTED -> "Not Rooted"
    }
    val rootColor = when (rootEnv.accessState) {
        RootAccessState.ROOT_GRANTED -> ObsidianPalette.CatRoot
        RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> ObsidianPalette.CatStorage
        RootAccessState.NOT_ROOTED -> ObsidianPalette.TextMuted
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OverviewReadinessChip(
                dotColor = ObsidianPalette.CatBattery,
                dotFilled = true,
                text = "Normal · Ready",
                accent = ObsidianPalette.CatBattery,
                onClick = { onSelectMode(AccessModeTab.NORMAL) },
                modifier = Modifier.weight(1f)
            )
            OverviewReadinessChip(
                dotColor = if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) ObsidianPalette.CatStorage else ObsidianPalette.CatPro,
                dotFilled = shizukuReady || shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED,
                text = "Shizuku · $shizukuStateText",
                accent = ObsidianPalette.CatPro,
                onClick = { onSelectMode(AccessModeTab.SHIZUKU) },
                modifier = Modifier.weight(1f)
            )
            OverviewReadinessChip(
                dotColor = rootColor,
                dotFilled = rootEnv.accessState != RootAccessState.NOT_ROOTED,
                text = "Root · $rootStateText",
                accent = rootColor,
                onClick = { onSelectMode(AccessModeTab.ROOT) },
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Tap a mode above to filter & see setup readiness",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = ObsidianPalette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        indication = androidx.compose.material3.ripple(),
                        interactionSource = null,
                        onClick = onOpenCompareSheet
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .testTag("mode_explainer_compare_btn")
            ) {
                Text(
                    text = "Compare modes",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp
                    ),
                    color = ObsidianPalette.CatTransfer
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Compare modes",
                    tint = ObsidianPalette.CatTransfer,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun OverviewReadinessChip(
    dotColor: Color,
    dotFilled: Boolean,
    text: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                indication = androidx.compose.material3.ripple(),
                interactionSource = null,
                onClick = onClick
            ),
        shape = RoundedCornerShape(10.dp),
        color = ObsidianPalette.SubCard,
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .let { base ->
                        if (dotFilled) base.background(dotColor)
                        else base.border(1.4.dp, dotColor, CircleShape)
                    }
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.5.sp
                ),
                color = ObsidianPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CollapsedModeSummaryBar(
    mode: AccessModeTab,
    shizukuStatus: ShizukuStatus,
    rootEnv: RootEnvironmentInfo,
    onExpand: () -> Unit
) {
    val statusText = when (mode) {
        AccessModeTab.NORMAL -> "Ready"
        AccessModeTab.SHIZUKU -> if (shizukuStatus == ShizukuStatus.READY) "Connected" else "Setup Needed"
        AccessModeTab.ROOT -> when (rootEnv.accessState) {
            RootAccessState.ROOT_GRANTED -> "Rooted (${rootEnv.managerName})"
            RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> "Grant Needed"
            RootAccessState.NOT_ROOTED -> "Not Rooted"
        }
        AccessModeTab.ALL -> "Overview"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                indication = androidx.compose.material3.ripple(),
                interactionSource = null,
                onClick = onExpand
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("mode_explainer_expand_btn"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(mode.accent)
        )
        Text(
            text = "${mode.title} Mode • $statusText",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = ObsidianPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Rounded.ExpandMore,
            contentDescription = "Expand mode info",
            tint = ObsidianPalette.TextSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun NormalModeExplainerBody(onCollapse: () -> Unit) {
    val accent = ObsidianPalette.CatBattery
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        ExplainerHeaderRow(
            title = "Normal Mode • Works on Every Phone",
            badgeText = "Ready",
            badgeAccent = accent,
            onCollapse = onCollapse
        )
        Text(
            text = "Everyday utility tools that run out-of-the-box using standard Android permissions. No PC, no Shizuku, and no root required — 100% safe for all devices.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.5.sp),
            color = ObsidianPalette.TextSecondary
        )
        ExplainerHighlightChipsRow(
            chips = listOf("No Setup", "Safe & Standard", "All Phones"),
            accent = accent
        )
    }
}

@Composable
private fun ShizukuModeExplainerBody(
    status: ShizukuStatus,
    onCollapse: () -> Unit,
    onSetupShizuku: () -> Unit,
    onGrantShizuku: () -> Unit,
    onRecheckShizuku: () -> Unit
) {
    val accent = ObsidianPalette.CatPro
    val isReady = status == ShizukuStatus.READY
    val statusBadge = when (status) {
        ShizukuStatus.READY -> "Connected"
        ShizukuStatus.PERMISSION_REQUIRED -> "Grant Needed"
        ShizukuStatus.NOT_RUNNING -> "Not Running"
        ShizukuStatus.NOT_INSTALLED -> "Not Installed"
    }
    val badgeColor = when (status) {
        ShizukuStatus.READY -> ObsidianPalette.CatBattery
        ShizukuStatus.PERMISSION_REQUIRED -> ObsidianPalette.CatStorage
        else -> accent
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        ExplainerHeaderRow(
            title = "Shizuku Mode • Pro System Tools (No Root)",
            badgeText = statusBadge,
            badgeAccent = badgeColor,
            onCollapse = onCollapse
        )
        Text(
            text = "Uses Android's built-in Wireless Debugging via the Shizuku app to unlock system-level tools like Debloater, App Freezer, Privacy Flip, and Refresh Rate Lock without rooting your phone.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.5.sp),
            color = ObsidianPalette.TextSecondary
        )
        ExplainerHighlightChipsRow(
            chips = listOf("No Root Needed", "Reversible", "Wireless ADB"),
            accent = accent
        )
        if (isReady) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = ObsidianPalette.CatBattery,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Shizuku service connected & ready",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianPalette.CatBattery
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = if (status == ShizukuStatus.PERMISSION_REQUIRED) onGrantShizuku else onSetupShizuku,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = accent.copy(alpha = 0.20f),
                        contentColor = accent
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("explainer_setup_shizuku_btn")
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (status == ShizukuStatus.PERMISSION_REQUIRED) "Grant Shizuku" else "Setup Shizuku",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = onRecheckShizuku,
                    border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    modifier = Modifier.testTag("explainer_recheck_shizuku_btn")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = ObsidianPalette.TextPrimary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Check Again",
                        style = MaterialTheme.typography.labelMedium,
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun RootModeExplainerBody(
    rootEnv: RootEnvironmentInfo,
    isCheckingRoot: Boolean,
    onCollapse: () -> Unit,
    onRecheckRoot: () -> Unit,
    onOpenRootManager: () -> Unit
) {
    val accent = ObsidianPalette.CatRoot
    val statusBadge = when (rootEnv.accessState) {
        RootAccessState.ROOT_GRANTED -> "Rooted · ${rootEnv.managerName}"
        RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> "Grant Needed"
        RootAccessState.NOT_ROOTED -> "Not Rooted"
    }
    val badgeColor = when (rootEnv.accessState) {
        RootAccessState.ROOT_GRANTED -> ObsidianPalette.CatBattery
        RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> ObsidianPalette.CatStorage
        RootAccessState.NOT_ROOTED -> accent
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        ExplainerHeaderRow(
            title = "Root & LSPosed Mode • Full Superuser Control",
            badgeText = statusBadge,
            badgeAccent = badgeColor,
            onCollapse = onCollapse
        )
        Text(
            text = "For rooted devices using Magisk, KernelSU, or APatch. Unlocks deep hardware control, systemless hosts ad-blocking, full app+data backups, Wi-Fi password viewer, and LSPosed modules like WaEnhancer.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.5.sp),
            color = ObsidianPalette.TextSecondary
        )
        ExplainerHighlightChipsRow(
            chips = listOf(
                "Magisk / KSU / APatch",
                if (rootEnv.lsposedInstalled) rootEnv.lsposedVariant else "LSPosed Ready",
                "Advanced"
            ),
            accent = accent
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = onRecheckRoot,
                enabled = !isCheckingRoot,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = badgeColor.copy(alpha = 0.18f),
                    contentColor = badgeColor
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("explainer_recheck_root_btn")
            ) {
                if (isCheckingRoot) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = badgeColor)
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isCheckingRoot) "Checking..." else "Request / Re-check Root",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (rootEnv.detectedManagers.isNotEmpty() || rootEnv.lsposedInstalled) {
                OutlinedButton(
                    onClick = onOpenRootManager,
                    border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
                    modifier = Modifier.testTag("explainer_open_root_mgr_btn")
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = ObsidianPalette.TextPrimary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Manager", style = MaterialTheme.typography.labelMedium, color = ObsidianPalette.TextPrimary, maxLines = 1)
                }
            }
        }
        if (!rootEnv.isGranted) {
            Text(
                text = "KernelSU / APatch tip: Enable A2Z DroidHub in your manager's Superuser tab.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = ObsidianPalette.TextMuted
            )
        }
    }
}

@Composable
private fun ExplainerHeaderRow(
    title: String,
    badgeText: String,
    badgeAccent: Color,
    onCollapse: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp
            ),
            color = ObsidianPalette.TextPrimary,
            maxLines = 2,
            modifier = Modifier.weight(1f)
        )
        ProToolBadgePill(text = badgeText, accent = badgeAccent)
        IconButton(
            onClick = onCollapse,
            modifier = Modifier
                .size(28.dp)
                .testTag("mode_explainer_collapse_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.ExpandLess,
                contentDescription = "Collapse mode card",
                tint = ObsidianPalette.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ExplainerHighlightChipsRow(
    chips: List<String>,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        chips.forEach { label ->
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = accent.copy(alpha = 0.11f),
                border = BorderStroke(0.6.dp, accent.copy(alpha = 0.25f))
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = accent,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

/**
 * Beginner-friendly "Compare Modes" bottom sheet opened from `?` or `Compare modes ›`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareModesBottomSheet(
    shizukuStatus: ShizukuStatus,
    rootEnv: RootEnvironmentInfo,
    onDismiss: () -> Unit,
    onOpenShizukuGuide: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianPalette.Surface,
        contentColor = ObsidianPalette.TextPrimary,
        scrimColor = Color.Black.copy(alpha = 0.68f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 22.dp)
                .testTag("compare_modes_bottom_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Compare Access Modes",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        ),
                        color = ObsidianPalette.TextPrimary
                    )
                    Text(
                        text = "See what each mode unlocks and whether your phone needs any setup",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianPalette.TextSecondary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ObsidianPalette.TextSecondary)
                }
            }

            CompareModeDetailCard(
                stepLabel = "1. Normal Mode",
                statusLabel = "Ready",
                accent = ObsidianPalette.CatBattery,
                icon = Icons.Rounded.VerifiedUser,
                whatItIs = "Standard Android tools that work immediately using everyday Android permissions.",
                setupRequired = "None — works out of the box on every Android phone.",
                examples = "Transfer & Phone Clone, Video Downloader, Price Tracker, Wallpaper Studio, Live Screen Translate."
            )

            CompareModeDetailCard(
                stepLabel = "2. Shizuku Mode",
                statusLabel = when (shizukuStatus) {
                    ShizukuStatus.READY -> "Connected"
                    ShizukuStatus.PERMISSION_REQUIRED -> "Grant Needed"
                    else -> "Setup Once"
                },
                accent = ObsidianPalette.CatPro,
                icon = Icons.Rounded.Security,
                whatItIs = "Safe ADB-level system power without unlocking your bootloader or rooting.",
                setupRequired = "Install the free Shizuku app and enable Wireless Debugging once.",
                examples = "Debloater, App Freezer, Auto-Hibernate, Per-Game Hz Locker.",
                extraActionLabel = if (shizukuStatus != ShizukuStatus.READY) "Open Shizuku Setup Guide" else null,
                onExtraAction = {
                    onDismiss()
                    onOpenShizukuGuide()
                }
            )

            CompareModeDetailCard(
                stepLabel = "3. Root & LSPosed Mode",
                statusLabel = when (rootEnv.accessState) {
                    RootAccessState.ROOT_GRANTED -> "Rooted (${rootEnv.managerName})"
                    RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> "Grant Needed"
                    RootAccessState.NOT_ROOTED -> "Not Rooted"
                },
                accent = ObsidianPalette.CatRoot,
                icon = Icons.Rounded.Shield,
                whatItIs = "Full superuser administrator control via Magisk, KernelSU, or APatch plus optional LSPosed.",
                setupRequired = "Rooted phone + Superuser grant to A2Z DroidHub.",
                examples = "Module Manager, Hosts Ad Blocker, Root App+Data Backup, Saved Wi-Fi Passwords, WaEnhancer Hub."
            )

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ObsidianPalette.CatTransfer,
                    contentColor = ObsidianPalette.Background
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("compare_modes_got_it_btn")
            ) {
                Text("Got it", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CompareModeDetailCard(
    stepLabel: String,
    statusLabel: String,
    accent: Color,
    icon: ImageVector,
    whatItIs: String,
    setupRequired: String,
    examples: String,
    extraActionLabel: String? = null,
    onExtraAction: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.ElevatedGroupSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.34f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProCategoryIconBadge(
                    icon = icon,
                    accent = accent,
                    containerSize = 36.dp,
                    iconSize = 18.dp,
                    cornerRadius = 10.dp
                )
                Text(
                    text = stepLabel,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    ),
                    color = ObsidianPalette.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                ProToolBadgePill(text = statusLabel, accent = accent)
            }

            CompareInfoLine(label = "What it is", value = whatItIs)
            CompareInfoLine(label = "Setup", value = setupRequired)
            CompareInfoLine(label = "Examples", value = examples)

            if (extraActionLabel != null && onExtraAction != null) {
                OutlinedButton(
                    onClick = onExtraAction,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(extraActionLabel, color = accent, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun CompareInfoLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp
            ),
            color = ObsidianPalette.TextMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.5.sp,
                lineHeight = 17.5.sp
            ),
            color = ObsidianPalette.TextSecondary
        )
    }
}
