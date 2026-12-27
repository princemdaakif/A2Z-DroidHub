package com.example.ui.theme

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

val DroidHubShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun DroidHubTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    accent: AppAccent = AppAccent.OCEAN,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
    }
    val isAmoled = themeMode == AppThemeMode.AMOLED
    val useDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val basePalette = if (useDark) DarkDroidHubPalette else LightDroidHubPalette
    val colorScheme = if (useDynamic) {
        val dyn = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (isAmoled) {
            dyn.copy(
                background = AmoledBlack,
                surface = AmoledSurfaceContainer,
                surfaceContainerLow = AmoledSurfaceContainer,
                surfaceContainer = AmoledSurfaceContainer
            )
        } else {
            dyn
        }
    } else {
        buildDroidHubColorScheme(useDark = useDark, isAmoled = isAmoled)
    }

    val palette = if (useDynamic) {
        basePalette.copy(
            background = if (isAmoled) AmoledBlack else colorScheme.background,
            surface = if (isAmoled) AmoledSurfaceContainer else colorScheme.surfaceContainerLow,
            surfaceElevated = colorScheme.surfaceContainerHigh,
            subCard = colorScheme.surfaceContainerHighest,
            divider = colorScheme.outlineVariant,
            border = colorScheme.outlineVariant,
            borderStrong = colorScheme.outline,
            textPrimary = colorScheme.onSurface,
            textSecondary = colorScheme.onSurfaceVariant,
            textMuted = colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            heroCard = colorScheme.primary,
            heroText = colorScheme.onPrimary,
            heroTextMuted = colorScheme.onPrimary.copy(alpha = 0.85f),
            navBarBg = if (isAmoled) AmoledBlack else colorScheme.surfaceContainer,
            navSelected = colorScheme.primary,
            navUnselected = colorScheme.onSurfaceVariant,
            activeChipBg = colorScheme.onSurface,
            activeChipText = colorScheme.surface,
            countPillBg = colorScheme.surfaceContainerHighest,
            countPillText = colorScheme.onSurfaceVariant,
            progressTrack = colorScheme.surfaceContainerHighest
        )
    } else if (isAmoled) {
        basePalette.copy(
            background = AmoledBlack,
            surface = AmoledSurfaceContainer,
            navBarBg = AmoledBlack
        )
    } else {
        basePalette
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(useDark) {
            val componentActivity = view.context as? ComponentActivity
            if (componentActivity != null) {
                runCatching {
                    val statusStyle = if (useDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                    val navStyle = if (useDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                    componentActivity.enableEdgeToEdge(
                        statusBarStyle = statusStyle,
                        navigationBarStyle = navStyle
                    )
                }
            }
        }
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    CompositionLocalProvider(LocalDroidHubColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DroidHubTypography,
            shapes = DroidHubShapes,
            content = content
        )
    }
}

/**
 * Keeps status bar and navigation bar icon colors synced inside ModalBottomSheet / Dialog windows
 * even when the in-app theme overrides the system dark-mode setting.
 */
@Composable
fun SyncModalSystemBars(isDark: Boolean = LocalDroidHubColors.current.isDark) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }
}
