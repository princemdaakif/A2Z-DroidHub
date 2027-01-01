package com.example.feature.tools.pchid

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
    val recessedBg: Color,
    val primary: Color,
    val primaryGlow: Color,
    val onPrimary: Color,
    val primarySoftBg: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val connectedGreen: Color,
    val dangerBg: Color,
    val dangerBorder: Color,
    val dangerText: Color
) {
    val accentBrush: Brush
        get() = Brush.linearGradient(listOf(primary, primaryGlow))
}

@Composable
fun rememberPcHidColors(forceDarkRemote: Boolean = false): PcHidVisualTokens {
    val palette = LocalDroidHubColors.current
    val useDark = forceDarkRemote || palette.isDark
    return remember(useDark) {
        if (useDark) {
            PcHidVisualTokens(
                isDark = true,
                background = Color(0xFF0B0F1A),
                cardBg = Color(0xFF131929),
                cardBorder = Color.White.copy(alpha = 0.08f),
                keyBg = Color(0xFF1E263B),
                keyLip = Color(0xFF0D1220),
                keyBorder = Color.White.copy(alpha = 0.09f),
                recessedBg = Color(0xFF0D1220),
                primary = Color(0xFF6C7BFF),
                primaryGlow = Color(0xFF818CF8),
                onPrimary = Color(0xFFFFFFFF),
                primarySoftBg = Color(0xFF1E2747),
                textPrimary = Color(0xFFF3F6FC),
                textSecondary = Color(0xFF8E9BB5),
                connectedGreen = Color(0xFF34D399),
                dangerBg = Color(0xFF28151C),
                dangerBorder = Color(0xFFE55353).copy(alpha = 0.42f),
                dangerText = Color(0xFFF87171)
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
                recessedBg = Color(0xFFF1F5FD),
                primary = Color(0xFF4F46E5),
                primaryGlow = Color(0xFF6366F1),
                onPrimary = Color(0xFFFFFFFF),
                primarySoftBg = Color(0xFFE4EAFA),
                textPrimary = Color(0xFF0F172A),
                textSecondary = Color(0xFF64748B),
                connectedGreen = Color(0xFF16A34A),
                dangerBg = Color(0xFFFEE2E2),
                dangerBorder = Color(0xFFEF4444).copy(alpha = 0.45f),
                dangerText = Color(0xFFDC2626)
            )
        }
    }
}

fun HapticFeedback.performLightTapIfEnabled(enabled: Boolean) {
    if (enabled) {
        performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}

fun performRemoteHaptic(
    context: Context,
    hapticFallback: HapticFeedback,
    enabled: Boolean,
    intensity: Float = 0.7f
) {
    if (!enabled) return
    val clamped = intensity.coerceIn(0.1f, 1.0f)
    val vibrator = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    if (vibrator != null && vibrator.hasVibrator()) {
        val durationMs = (8L + (clamped * 16f).toLong()).coerceIn(8L, 28L)
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val amp = if (vibrator.hasAmplitudeControl()) {
                    (40 + (clamped * 200f).toInt()).coerceIn(1, 255)
                } else {
                    VibrationEffect.DEFAULT_AMPLITUDE
                }
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amp))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
            true
        }.getOrDefault(false)
        if (ok) return
    }
    hapticFallback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
}

/**
 * Physical raised 3D keycap supporting multi-touch, glowing accent gradient, intensity haptics, and hold-to-repeat.
 */
@Composable
fun RaisedKeyCap(
    modifier: Modifier = Modifier,
    colors: PcHidVisualTokens,
    selected: Boolean = false,
    accentFill: Boolean = false,
    cornerRadius: Dp = 10.dp,
    minHeight: Dp = 44.dp,
    vibrateOnTap: Boolean = true,
    hapticIntensity: Float = 0.7f,
    repeatable: Boolean = false,
    horizontalPadding: Dp = 2.dp,
    onPress: (() -> Unit)? = null,
    onRelease: (() -> Unit)? = null,
    onRepeat: (() -> Unit)? = null,
    onTap: (() -> Unit)? = null,
    content: @Composable BoxScope.(contentColor: Color) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var isPressed by remember { mutableStateOf(false) }

    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val currentOnRepeat by rememberUpdatedState(onRepeat)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentVibrate by rememberUpdatedState(vibrateOnTap)
    val currentIntensity by rememberUpdatedState(hapticIntensity)
    val currentRepeatable by rememberUpdatedState(repeatable)

    DisposableEffect(Unit) {
        onDispose {
            if (isPressed) {
                currentOnRelease?.invoke()
                isPressed = false
            }
        }
    }

    val isAccent = accentFill || selected
    val faceBg = when {
        isAccent -> colors.primary
        isPressed -> if (colors.isDark) Color(0xFF283350) else Color(0xFFE8EEFA)
        else -> colors.keyBg
    }
    val lipBg = when {
        isAccent -> colors.primary.copy(alpha = 0.50f)
        else -> colors.keyLip
    }
    val contentColor = when {
        isAccent -> colors.onPrimary
        else -> colors.textPrimary
    }

    val pressOffset = if (isPressed) 1.5.dp else 0.dp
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
                    performRemoteHaptic(context, haptic, currentVibrate, currentIntensity)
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
        val innerModifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = (minHeight - 2.dp).coerceAtLeast(24.dp))
            .padding(bottom = if (isPressed) 0.dp else 2.dp)
            .offset(y = pressOffset)
            .clip(shape)
            .let { base ->
                if (isAccent) base.background(colors.accentBrush) else base.background(faceBg)
            }
            .border(
                width = 1.dp,
                color = if (isAccent) colors.primaryGlow.copy(alpha = 0.85f) else colors.keyBorder,
                shape = shape
            )

        Box(
            contentAlignment = Alignment.Center,
            modifier = innerModifier.padding(horizontal = horizontalPadding, vertical = 2.dp)
        ) {
            content(contentColor)
        }
    }
}

@Composable
fun PcHidConnectedHeader(
    computerName: String,
    colors: PcHidVisualTokens,
    statusLabel: String = "Connected (Bluetooth)",
    onBack: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenMore: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("pc_hid_connected_back_btn")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = colors.textPrimary,
                modifier = Modifier.size(21.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = computerName,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    letterSpacing = 0.2.sp
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(colors.connectedGreen)
                )
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.5.sp
                    ),
                    color = colors.connectedGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onDisconnect)
                .testTag("pc_hid_disconnect_btn")
        ) {
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = colors.keyBg,
                border = BorderStroke(1.dp, colors.cardBorder)
            ) {
                Text(
                    text = "Disconnect",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier.testTag("pc_hid_settings_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Settings and Controls",
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(
            onClick = onOpenMore,
            modifier = Modifier.testTag("pc_hid_more_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "More options",
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp)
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
