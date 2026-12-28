package com.example.feature.tools.pchid

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LocalDroidHubColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Immutable
data class PcHidVisualTokens(
    val isDark: Boolean,
    val background: Color,
    val cardBg: Color,
    val cardBorder: Color,
    val keyBg: Color,
    val keyLip: Color,
    val keyBorder: Color,
    val primary: Color,
    val onPrimary: Color,
    val primarySoftBg: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val connectedGreen: Color
)

@Composable
fun rememberPcHidColors(): PcHidVisualTokens {
    val palette = LocalDroidHubColors.current
    return remember(palette.isDark) {
        if (palette.isDark) {
            PcHidVisualTokens(
                isDark = true,
                background = Color(0xFF0B101D),
                cardBg = Color(0xFF141B2D),
                cardBorder = Color(0xFF212B42),
                keyBg = Color(0xFF1C2438),
                keyLip = Color(0xFF0E1424),
                keyBorder = Color(0xFF2A3550),
                primary = Color(0xFF7B97FF),
                onPrimary = Color(0xFF0B101D),
                primarySoftBg = Color(0xFF1F2B4D),
                textPrimary = Color(0xFFF1F5FB),
                textSecondary = Color(0xFF94A3B8),
                connectedGreen = Color(0xFF2DD4BF)
            )
        } else {
            PcHidVisualTokens(
                isDark = false,
                background = Color(0xFFEAEFF9),
                cardBg = Color(0xFFFFFFFF),
                cardBorder = Color(0xFFD6DFEF),
                keyBg = Color(0xFFFFFFFF),
                keyLip = Color(0xFFCCD5E6),
                keyBorder = Color(0xFFDCE4F2),
                primary = Color(0xFF1D42D8),
                onPrimary = Color(0xFFFFFFFF),
                primarySoftBg = Color(0xFFE4EAFA),
                textPrimary = Color(0xFF0F172A),
                textSecondary = Color(0xFF64748B),
                connectedGreen = Color(0xFF16A34A)
            )
        }
    }
}

fun HapticFeedback.performLightTapIfEnabled(enabled: Boolean) {
    if (enabled) {
        performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}

/**
 * Physical raised 3D keycap supporting multi-touch, instant press/release, and optional hold-to-repeat.
 */
@Composable
fun RaisedKeyCap(
    modifier: Modifier = Modifier,
    colors: PcHidVisualTokens,
    selected: Boolean = false,
    accentFill: Boolean = false,
    cornerRadius: Dp = 12.dp,
    minHeight: Dp = 46.dp,
    vibrateOnTap: Boolean = true,
    repeatable: Boolean = false,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    onRepeat: (() -> Unit)? = null,
    onTap: (() -> Unit)? = null,
    content: @Composable BoxScope.(contentColor: Color) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var isPressed by remember { mutableStateOf(false) }

    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val currentOnRepeat by rememberUpdatedState(onRepeat)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentVibrate by rememberUpdatedState(vibrateOnTap)
    val currentRepeatable by rememberUpdatedState(repeatable)

    DisposableEffect(Unit) {
        onDispose {
            if (isPressed) {
                currentOnRelease?.invoke()
                isPressed = false
            }
        }
    }

    val faceBg = when {
        accentFill || selected -> colors.primary
        isPressed -> if (colors.isDark) Color(0xFF26314D) else Color(0xFFF1F5FD)
        else -> colors.keyBg
    }
    val lipBg = when {
        accentFill || selected -> colors.primary.copy(alpha = 0.65f)
        else -> colors.keyLip
    }
    val contentColor = when {
        accentFill || selected -> colors.onPrimary
        else -> colors.textPrimary
    }

    val pressOffset = if (isPressed) 2.dp else 0.dp
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .clip(shape)
            .background(lipBg)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isPressed = true
                    haptic.performLightTapIfEnabled(currentVibrate)
                    currentOnPress?.invoke()
                    var repeatJob: Job? = null
                    if (currentRepeatable && currentOnRepeat != null) {
                        repeatJob = scope.launch {
                            delay(340L)
                            while (isActive) {
                                currentOnRepeat?.invoke()
                                delay(52L)
                            }
                        }
                    }
                    var releasedCleanly = false
                    try {
                        val up = waitForUpOrCancellation()
                        releasedCleanly = up != null
                    } finally {
                        repeatJob?.cancel()
                        isPressed = false
                        currentOnRelease?.invoke()
                        if (releasedCleanly && currentOnPress == null) {
                            currentOnTap?.invoke()
                        }
                    }
                }
            }
    ) {
        Surface(
            shape = shape,
            color = faceBg,
            border = BorderStroke(1.dp, if (accentFill || selected) colors.primary else colors.keyBorder),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = minHeight - 2.dp)
                .padding(bottom = if (isPressed) 0.dp else 2.5.dp)
                .offset(y = pressOffset)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                content(contentColor)
            }
        }
    }
}

@Composable
fun PcHidConnectedHeader(
    computerName: String,
    colors: PcHidVisualTokens,
    statusLabel: String = "Connected",
    onBack: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenMore: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("pc_hid_connected_back_btn")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = colors.textPrimary
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = computerName,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(colors.connectedGreen)
                )
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.connectedGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        TextButton(
            onClick = onDisconnect,
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("pc_hid_disconnect_btn")
        ) {
            Text(
                text = "Disconnect",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.primary
            )
        }
        IconButton(
            onClick = onOpenMore,
            modifier = Modifier.testTag("pc_hid_more_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "More options",
                tint = colors.textPrimary
            )
        }
    }
}

@Composable
fun PcHidSubScreenHeader(
    title: String,
    colors: PcHidVisualTokens,
    onBack: () -> Unit,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("pc_hid_sub_back_btn")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = colors.textPrimary
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp
            ),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
fun PcHidConnectHeader(
    colors: PcHidVisualTokens,
    onBack: () -> Unit,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("pc_hid_back_btn")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = colors.textPrimary
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = stringResource(R.string.title_pc_keyboard_mouse),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 21.sp
            ),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onRefresh,
            modifier = Modifier.testTag("pc_hid_refresh_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "Refresh paired computers",
                tint = colors.textSecondary
            )
        }
    }
}

@Composable
fun PcHidTabBar(
    activeTab: HidControlTab,
    colors: PcHidVisualTokens,
    onSelectTab: (HidControlTab) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = colors.cardBg,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            HidControlTab.entries.forEach { tab ->
                val selected = activeTab == tab
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (selected) colors.primary else Color.Transparent)
                        .clickable { onSelectTab(tab) }
                        .testTag("hid_tab_${tab.name.lowercase()}")
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) colors.onPrimary else colors.textPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
