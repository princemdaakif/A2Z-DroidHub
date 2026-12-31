package com.example.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DarkDroidHubPalette
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.PoppinsFontFamily
import com.example.ui.theme.SemanticGood
import com.example.ui.theme.SemanticGoodDark
import com.example.ui.theme.SemanticWarn
import com.example.ui.theme.SemanticWarnDark
import com.example.ui.theme.SyncModalSystemBars

/**
 * Unified design tokens matching the A2Z DroidHub Light & Dark specification:
 * Light: bg #EEF1F8, card #FFFFFF, text #141B34, secondary #5B6482, accent #2447D5
 * Dark:  bg #0E1220, card #1A2035, text #EEF1FB, secondary #A3ACCB, accent #7C9BFF
 */
@Immutable
data class DroidHubTokens(
    val isDark: Boolean,
    val background: Color,
    val card: Color,
    val cardSub: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val heroCard: Color,
    val heroText: Color,
    val divider: Color,
    val progressTrack: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val iconBoxAlpha: Float
)

@Composable
fun droidHubTokens(): DroidHubTokens {
    val p = LocalDroidHubColors.current
    return DroidHubTokens(
        isDark = p.isDark,
        background = p.background,
        card = p.surface,
        cardSub = if (p.isDark) Color(0xFF1C2338) else Color(0xFFEEF1F8),
        textPrimary = p.textPrimary,
        textSecondary = p.textSecondary,
        textMuted = p.textMuted,
        accent = if (p.isDark) Color(0xFF818CF8) else Color(0xFF2447D5),
        heroCard = p.heroCard,
        heroText = Color.White,
        divider = p.divider,
        progressTrack = p.progressTrack,
        success = if (p.isDark) SemanticGoodDark else SemanticGood,
        warning = if (p.isDark) SemanticWarnDark else SemanticWarn,
        error = if (p.isDark) Color(0xFFF87171) else Color(0xFFDC2626),
        iconBoxAlpha = if (p.isDark) 0.18f else 0.12f
    )
}

object DroidHubShapes {
    val Card = RoundedCornerShape(18.dp)
    val Hero = RoundedCornerShape(22.dp)
    val Sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val IconBox = RoundedCornerShape(14.dp)
    val InnerCard = RoundedCornerShape(14.dp)
    val Pill = CircleShape
}

object DroidHubType {
    val pageTitle = TextStyle(fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp)
    val cardTitle = TextStyle(fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp)
    val itemTitle = TextStyle(fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, lineHeight = 20.sp)
    val body = TextStyle(fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 19.sp)
    val caption = TextStyle(fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp)
    val sectionLabel = TextStyle(fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, lineHeight = 17.sp)
    val button = TextStyle(fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, lineHeight = 20.sp)
}

@Composable
fun DroidHubTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    backTestTag: String = "dh_top_bar_back",
    onSubtitleClick: (() -> Unit)? = null,
    subtitleTestTag: String = "dh_top_bar_subtitle",
    actions: @Composable RowScope.() -> Unit = {}
) {
    val t = droidHubTokens()
    Surface(color = t.background, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .heightIn(min = 60.dp)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(48.dp).testTag(backTestTag)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = t.textPrimary
                    )
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (onSubtitleClick != null) {
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onSubtitleClick)
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .testTag(subtitleTestTag)
                        } else {
                            Modifier.padding(horizontal = 4.dp)
                        }
                    ),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = title,
                    style = DroidHubType.pageTitle,
                    color = t.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = DroidHubType.caption,
                        color = t.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

@Composable
fun DroidHubCard(
    modifier: Modifier = Modifier,
    color: Color? = null,
    shape: RoundedCornerShape = DroidHubShapes.Card,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val t = droidHubTokens()
    val borderColor = if (t.isDark) Color.White.copy(alpha = 0.08f) else t.divider
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clip(shape).clickable(role = Role.Button, onClick = onClick)
                } else Modifier
            ),
        shape = shape,
        color = color ?: t.card,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun DroidHubIconBox(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    contentDescription: String? = null
) {
    val t = droidHubTokens()
    Box(
        modifier = modifier
            .size(size)
            .clip(DroidHubShapes.IconBox)
            .background(tint.copy(alpha = t.iconBoxAlpha)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Standard tool intro card: icon box, title, one-line explanation, and optional single main action.
 */
@Composable
fun DroidHubToolHeaderCard(
    icon: ImageVector,
    title: String,
    description: String,
    accent: Color? = null,
    primaryButtonLabel: String? = null,
    primaryButtonIcon: ImageVector? = null,
    primaryButtonLoading: Boolean = false,
    primaryButtonEnabled: Boolean = true,
    primaryButtonTestTag: String? = null,
    primaryButtonColor: Color? = null,
    onPrimaryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    val t = droidHubTokens()
    val effectiveAccent = accent ?: t.accent
    DroidHubCard(modifier = modifier, shape = DroidHubShapes.Hero) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DroidHubIconBox(icon = icon, tint = effectiveAccent, size = 48.dp, iconSize = 24.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = DroidHubType.cardTitle.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    color = t.textPrimary
                )
                Text(
                    text = description,
                    style = DroidHubType.caption,
                    color = t.textSecondary
                )
            }
        }
        if (extraContent != null) {
            Spacer(Modifier.height(12.dp))
            extraContent()
        }
        if (primaryButtonLabel != null && onPrimaryClick != null) {
            Spacer(Modifier.height(14.dp))
            DroidHubPrimaryButton(
                label = primaryButtonLabel,
                onClick = onPrimaryClick,
                icon = primaryButtonIcon,
                loading = primaryButtonLoading,
                enabled = primaryButtonEnabled,
                containerColor = primaryButtonColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (primaryButtonTestTag != null) Modifier.testTag(primaryButtonTestTag) else Modifier)
            )
        }
    }
}

@Composable
fun DroidHubPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    loading: Boolean = false,
    enabled: Boolean = true,
    containerColor: Color? = null
) {
    val t = droidHubTokens()
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = DroidHubShapes.Pill,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor ?: t.heroCard,
            contentColor = Color.White,
            disabledContainerColor = t.cardSub,
            disabledContentColor = t.textMuted
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 52.dp)
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Color.White
            )
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text = label, style = DroidHubType.button, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun DroidHubSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    contentColor: Color? = null
) {
    val t = droidHubTokens()
    val tint = contentColor ?: t.textPrimary
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = DroidHubShapes.Pill,
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = t.cardSub,
            contentColor = tint,
            disabledContainerColor = t.cardSub.copy(alpha = 0.5f),
            disabledContentColor = t.textMuted
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text = label, style = DroidHubType.button.copy(fontSize = 13.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun DroidHubSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    testTag: String = "dh_search_input"
) {
    val t = droidHubTokens()
    val borderColor = if (t.isDark) Color.White.copy(alpha = 0.08f) else t.divider
    Surface(
        shape = DroidHubShapes.Pill,
        color = t.card,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = t.textSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f).padding(vertical = 12.dp)) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = DroidHubType.body,
                        color = t.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = DroidHubType.body.copy(color = t.textPrimary),
                    cursorBrush = SolidColor(t.accent),
                    modifier = Modifier.fillMaxWidth().testTag(testTag)
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = t.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                Spacer(Modifier.width(12.dp))
            }
        }
    }
}

@Composable
fun DroidHubChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val t = droidHubTokens()
    val bg = when {
        selected && t.isDark -> t.textPrimary
        selected -> t.textPrimary
        else -> t.card
    }
    val fg = when {
        !enabled -> t.textMuted
        selected && t.isDark -> Color(0xFF0E1220)
        selected -> Color.White
        else -> t.textSecondary
    }
    Surface(
        shape = DroidHubShapes.Pill,
        color = if (enabled) bg else t.cardSub.copy(alpha = 0.6f),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 40.dp)
            .clip(DroidHubShapes.Pill)
            .clickable(enabled = enabled, role = Role.Tab, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            }
            Text(
                text = label,
                style = DroidHubType.caption.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DroidHubSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    enabled: Boolean = true,
    switchTestTag: String? = null
) {
    val t = droidHubTokens()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(DroidHubShapes.InnerCard)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) {
            DroidHubIconBox(
                icon = icon,
                tint = iconTint ?: t.accent,
                size = 40.dp,
                iconSize = 20.dp
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = DroidHubType.itemTitle,
                color = if (enabled) t.textPrimary else t.textMuted
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = DroidHubType.caption,
                    color = t.textSecondary
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = t.heroCard,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = if (t.isDark) Color(0xFF333F61) else Color(0xFFCFD6E6),
                uncheckedBorderColor = Color.Transparent
            ),
            modifier = if (switchTestTag != null) Modifier.testTag(switchTestTag) else Modifier
        )
    }
}

@Composable
fun DroidHubListRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    onClick: (() -> Unit)? = null,
    showChevron: Boolean = onClick != null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val t = droidHubTokens()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(
                if (onClick != null) {
                    Modifier.clip(DroidHubShapes.InnerCard).clickable(role = Role.Button, onClick = onClick)
                } else Modifier
            )
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) {
            DroidHubIconBox(
                icon = icon,
                tint = iconTint ?: t.accent,
                size = 42.dp,
                iconSize = 20.dp
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = DroidHubType.itemTitle,
                color = t.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = DroidHubType.caption,
                    color = t.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else if (showChevron) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = t.textMuted
            )
        }
    }
}

@Composable
fun DroidHubDialog(
    title: String,
    onDismissRequest: () -> Unit,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    confirmLabel: String = "Done",
    onConfirm: (() -> Unit)? = onDismissRequest,
    dismissLabel: String? = null,
    onDismissButton: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val t = droidHubTokens()
    AlertDialog(
        onDismissRequest = onDismissRequest,
        shape = DroidHubShapes.Hero,
        containerColor = t.card,
        titleContentColor = t.textPrimary,
        textContentColor = t.textSecondary,
        title = {
            SyncModalSystemBars(isDark = t.isDark)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (icon != null) {
                    DroidHubIconBox(icon = icon, tint = iconTint ?: t.accent, size = 36.dp, iconSize = 18.dp)
                }
                Text(text = title, style = DroidHubType.cardTitle, color = t.textPrimary)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content
            )
        },
        confirmButton = {
            if (onConfirm != null) {
                Button(
                    onClick = onConfirm,
                    shape = DroidHubShapes.Pill,
                    colors = ButtonDefaults.buttonColors(containerColor = t.heroCard, contentColor = Color.White),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(confirmLabel, style = DroidHubType.button.copy(fontSize = 13.5.sp))
                }
            }
        },
        dismissButton = if (dismissLabel != null) {
            {
                TextButton(
                    onClick = onDismissButton ?: onDismissRequest,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(dismissLabel, style = DroidHubType.button.copy(fontSize = 13.5.sp), color = t.textSecondary)
                }
            }
        } else null
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DroidHubBottomSheet(
    onDismissRequest: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val t = droidHubTokens()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        shape = DroidHubShapes.Sheet,
        containerColor = t.card,
        contentColor = t.textPrimary
    ) {
        SyncModalSystemBars(isDark = t.isDark)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!title.isNullOrBlank()) {
                Text(text = title, style = DroidHubType.pageTitle, color = t.textPrimary)
            }
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, style = DroidHubType.body, color = t.textSecondary)
            }
            content()
        }
    }
}

@Composable
fun DroidHubProgressCard(
    title: String,
    subtitle: String,
    progress: Float? = null,
    accent: Color? = null,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    val barColor = accent ?: t.accent
    DroidHubCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = title, style = DroidHubType.itemTitle, color = t.textPrimary, modifier = Modifier.weight(1f))
            if (progress != null) {
                Text(
                    text = "${(progress.coerceIn(0f, 1f) * 100).toInt()}%",
                    style = DroidHubType.itemTitle,
                    color = barColor
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                color = barColor,
                trackColor = t.progressTrack,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(DroidHubShapes.Pill)
            )
        } else {
            LinearProgressIndicator(
                color = barColor,
                trackColor = t.progressTrack,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(DroidHubShapes.Pill)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(text = subtitle, style = DroidHubType.caption, color = t.textSecondary)
    }
}

@Composable
fun DroidHubEmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    accent: Color? = null,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    DroidHubCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DroidHubIconBox(icon = icon, tint = accent ?: t.accent, size = 56.dp, iconSize = 26.dp)
            Text(
                text = title,
                style = DroidHubType.cardTitle,
                color = t.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = description,
                style = DroidHubType.caption,
                color = t.textSecondary,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                DroidHubSecondaryButton(label = actionLabel, onClick = onAction)
            }
        }
    }
}

@Composable
fun DroidHubErrorState(
    title: String = "Something went wrong",
    message: String,
    retryLabel: String = "Try again",
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    DroidHubCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DroidHubIconBox(
                icon = Icons.Rounded.ErrorOutline,
                tint = t.error,
                size = 56.dp,
                iconSize = 28.dp
            )
            Text(
                text = title,
                style = DroidHubType.cardTitle,
                color = t.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                style = DroidHubType.body,
                color = t.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            DroidHubPrimaryButton(
                label = retryLabel,
                icon = Icons.Rounded.Refresh,
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun DroidHubSetupBanner(
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
    icon: ImageVector = Icons.Rounded.Info,
    accent: Color? = null,
    actionTestTag: String? = null,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    val tint = accent ?: t.warning
    DroidHubCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DroidHubIconBox(icon = icon, tint = tint, size = 42.dp, iconSize = 20.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = DroidHubType.itemTitle, color = t.textPrimary)
                Text(text = description, style = DroidHubType.caption, color = t.textSecondary)
            }
        }
        Spacer(Modifier.height(10.dp))
        DroidHubPrimaryButton(
            label = actionLabel,
            onClick = onAction,
            containerColor = t.heroCard,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (actionTestTag != null) Modifier.testTag(actionTestTag) else Modifier)
        )
    }
}

/**
 * Fallback helper for non-composable callers; prefers LocalDroidHubColors inside Composables.
 */
fun fallbackDarkTokens(): DroidHubTokens = DroidHubTokens(
    isDark = true,
    background = DarkDroidHubPalette.background,
    card = DarkDroidHubPalette.surface,
    cardSub = Color(0xFF1C2338),
    textPrimary = DarkDroidHubPalette.textPrimary,
    textSecondary = DarkDroidHubPalette.textSecondary,
    textMuted = DarkDroidHubPalette.textMuted,
    accent = Color(0xFF818CF8),
    heroCard = DarkDroidHubPalette.heroCard,
    heroText = Color.White,
    divider = DarkDroidHubPalette.divider,
    progressTrack = DarkDroidHubPalette.progressTrack,
    success = SemanticGoodDark,
    warning = SemanticWarnDark,
    error = Color(0xFFF87171),
    iconBoxAlpha = 0.18f
)
