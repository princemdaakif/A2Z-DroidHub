package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val DroidHubShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp)
)

@Composable
fun DroidHubTheme(
    themeMode: AppThemeMode = AppThemeMode.AMOLED,
    dynamicColor: Boolean = false,
    accent: AppAccent = AppAccent.TEAL,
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

    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> accent.toColorScheme(useDark = useDark)
    }

    val colorScheme = if (isAmoled) {
        baseScheme.copy(
            background = AmoledBlack,
            onBackground = Color(0xFFF1F5F9),
            surface = AmoledBlack,
            onSurface = Color(0xFFF1F5F9),
            onSurfaceVariant = Color(0xFFB3C0CE),
            surfaceContainerLowest = AmoledBlack,
            surfaceContainerLow = AmoledSurfaceContainer,
            surfaceContainer = AmoledSurfaceContainer,
            surfaceContainerHigh = AmoledSurfaceVariant,
            surfaceContainerHighest = AmoledSurfaceHighest,
            surfaceVariant = AmoledSurfaceVariant,
            outlineVariant = AmoledOutlineHairline
        )
    } else {
        baseScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = DroidHubTypography,
        shapes = DroidHubShapes,
        content = content
    )
}
