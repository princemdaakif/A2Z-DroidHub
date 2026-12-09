package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Shared semantic feedback tokens
val SemanticGood = Color(0xFF2E7D32)
val SemanticGoodDark = Color(0xFF81C784)
val SemanticWarn = Color(0xFFEF6C00)
val SemanticWarnDark = Color(0xFFFFB74D)

// AMOLED pure black & crisp slate surface tokens
val AmoledBlack = Color(0xFF000000)
val AmoledSurfaceContainer = Color(0xFF0B0F14)
val AmoledSurfaceVariant = Color(0xFF131922)
val AmoledSurfaceHighest = Color(0xFF1B2330)
val AmoledOutlineHairline = Color(0xFF263242)

// Kept for backward compatibility if referenced directly
val TealPrimaryLight = Color(0xFF006780)
val TealPrimaryDark = Color(0xFF5DD5FA)
val TealPrimaryContainerLight = Color(0xFFB8EAFF)
val TealPrimaryContainerDark = Color(0xFF004D61)

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED")
}

/**
 * 8 Curated Theme Palettes:
 * Ocean, Sunset, Violet, Rose, Mint, Gold, Graphite, Forest.
 * Also maps legacy enum keys (TEAL, BLUE, EMERALD, INDIGO, CORAL) cleanly via fromStoredName().
 */
enum class AppAccent(
    val label: String,
    val tagline: String,
    val lightPrimary: Color,
    val darkPrimary: Color,
    val lightContainer: Color,
    val darkContainer: Color,
    val lightSecondary: Color,
    val darkSecondary: Color,
    val lightTertiary: Color,
    val darkTertiary: Color,
    val lightSurface: Color,
    val darkSurface: Color,
    val lightCard: Color,
    val darkCard: Color
) {
    OCEAN(
        label = "Ocean",
        tagline = "Crisp Pacific blue & reef cyan",
        lightPrimary = Color(0xFF006780),
        darkPrimary = Color(0xFF5DD5FA),
        lightContainer = Color(0xFFB8EAFF),
        darkContainer = Color(0xFF004D61),
        lightSecondary = Color(0xFF3E6373),
        darkSecondary = Color(0xFFA7CBD9),
        lightTertiary = Color(0xFF1558B0),
        darkTertiary = Color(0xFF91C3FF),
        lightSurface = Color(0xFFF5FAFD),
        darkSurface = Color(0xFF0B1317),
        lightCard = Color(0xFFECF4F8),
        darkCard = Color(0xFF131D22)
    ),
    SUNSET(
        label = "Sunset",
        tagline = "Warm tangerine & dusk coral",
        lightPrimary = Color(0xFFB94022),
        darkPrimary = Color(0xFFFFB5A0),
        lightContainer = Color(0xFFFFDBD1),
        darkContainer = Color(0xFF8E280D),
        lightSecondary = Color(0xFF77574E),
        darkSecondary = Color(0xFFE7BDB2),
        lightTertiary = Color(0xFF8C5A00),
        darkTertiary = Color(0xFFFFBA4B),
        lightSurface = Color(0xFFFFF8F6),
        darkSurface = Color(0xFF16100E),
        lightCard = Color(0xFFF9EFEA),
        darkCard = Color(0xFF211815)
    ),
    VIOLET(
        label = "Violet",
        tagline = "Electric iris & twilight lavender",
        lightPrimary = Color(0xFF5848C4),
        darkPrimary = Color(0xFFC5C0FF),
        lightContainer = Color(0xFFE3DFFF),
        darkContainer = Color(0xFF3E2DA9),
        lightSecondary = Color(0xFF5E5C74),
        darkSecondary = Color(0xFFC7C4DF),
        lightTertiary = Color(0xFF844675),
        darkTertiary = Color(0xFFF6ADE0),
        lightSurface = Color(0xFFF8F7FE),
        darkSurface = Color(0xFF0E0E18),
        lightCard = Color(0xFFEFEFFA),
        darkCard = Color(0xFF171725)
    ),
    ROSE(
        label = "Rose",
        tagline = "Soft berry rose & velvet blush",
        lightPrimary = Color(0xFFA9305C),
        darkPrimary = Color(0xFFFFB1C7),
        lightContainer = Color(0xFFFFD9E2),
        darkContainer = Color(0xFF861445),
        lightSecondary = Color(0xFF74565F),
        darkSecondary = Color(0xFFE2BDC6),
        lightTertiary = Color(0xFF86532B),
        darkTertiary = Color(0xFFFCBA89),
        lightSurface = Color(0xFFFFF8F8),
        darkSurface = Color(0xFF170F12),
        lightCard = Color(0xFFF9EEF1),
        darkCard = Color(0xFF22171B)
    ),
    MINT(
        label = "Mint",
        tagline = "Fresh glacier mint & seafoam",
        lightPrimary = Color(0xFF006B58),
        darkPrimary = Color(0xFF56DBC0),
        lightContainer = Color(0xFF75F8DC),
        darkContainer = Color(0xFF005141),
        lightSecondary = Color(0xFF4A635D),
        darkSecondary = Color(0xFFB1CCC4),
        lightTertiary = Color(0xFF3E6375),
        darkTertiary = Color(0xFFA6CBE0),
        lightSurface = Color(0xFFF4FBF8),
        darkSurface = Color(0xFF0B1412),
        lightCard = Color(0xFFEBF5F1),
        darkCard = Color(0xFF131E1B)
    ),
    GOLD(
        label = "Gold",
        tagline = "Sunlit amber & warm honey",
        lightPrimary = Color(0xFF825500),
        darkPrimary = Color(0xFFFFB94F),
        lightContainer = Color(0xFFFFDDB2),
        darkContainer = Color(0xFF623F00),
        lightSecondary = Color(0xFF6F5B40),
        darkSecondary = Color(0xFFDDC2A1),
        lightTertiary = Color(0xFF516440),
        darkTertiary = Color(0xFFB7CEA2),
        lightSurface = Color(0xFFFFF9F2),
        darkSurface = Color(0xFF15110A),
        lightCard = Color(0xFFF8F0E5),
        darkCard = Color(0xFF201A11)
    ),
    GRAPHITE(
        label = "Graphite",
        tagline = "Monochrome titanium & cool steel",
        lightPrimary = Color(0xFF3D4B59),
        darkPrimary = Color(0xFFB7C7D8),
        lightContainer = Color(0xFFD4E3F5),
        darkContainer = Color(0xFF263442),
        lightSecondary = Color(0xFF52606E),
        darkSecondary = Color(0xFFBAC8D8),
        lightTertiary = Color(0xFF5F5A6F),
        darkTertiary = Color(0xFFC8C2DA),
        lightSurface = Color(0xFFF6F8FA),
        darkSurface = Color(0xFF0F1215),
        lightCard = Color(0xFFEDEFF3),
        darkCard = Color(0xFF181C21)
    ),
    FOREST(
        label = "Forest",
        tagline = "Deep pine canopy & sage moss",
        lightPrimary = Color(0xFF216C2E),
        darkPrimary = Color(0xFF8BD78E),
        lightContainer = Color(0xFFA7F4A8),
        darkContainer = Color(0xFF005318),
        lightSecondary = Color(0xFF526350),
        darkSecondary = Color(0xFFB8CCB4),
        lightTertiary = Color(0xFF39656B),
        darkTertiary = Color(0xFFA1CED5),
        lightSurface = Color(0xFFF5FBF3),
        darkSurface = Color(0xFF0C140D),
        lightCard = Color(0xFFECF4E9),
        darkCard = Color(0xFF141E15)
    );

    fun toColorScheme(useDark: Boolean): ColorScheme = if (useDark) {
        darkColorScheme(
            primary = darkPrimary,
            onPrimary = Color(0xFF0B1418),
            primaryContainer = darkContainer,
            onPrimaryContainer = lightContainer,
            secondary = darkSecondary,
            onSecondary = Color(0xFF152026),
            secondaryContainer = darkContainer.copy(alpha = 0.65f),
            onSecondaryContainer = lightContainer,
            tertiary = darkTertiary,
            onTertiary = Color(0xFF181424),
            tertiaryContainer = darkContainer.copy(alpha = 0.5f),
            onTertiaryContainer = lightContainer,
            background = darkSurface,
            onBackground = Color(0xFFE3E7EA),
            surface = darkSurface,
            onSurface = Color(0xFFE3E7EA),
            surfaceVariant = darkCard.copy(alpha = 0.9f),
            onSurfaceVariant = Color(0xFFC1C8CE),
            surfaceContainerLowest = Color(0xFF080C0F),
            surfaceContainerLow = darkCard,
            surfaceContainer = darkCard,
            surfaceContainerHigh = Color(
                red = (darkCard.red + 0.04f).coerceAtMost(1f),
                green = (darkCard.green + 0.04f).coerceAtMost(1f),
                blue = (darkCard.blue + 0.04f).coerceAtMost(1f),
                alpha = 1f
            ),
            surfaceContainerHighest = Color(
                red = (darkCard.red + 0.08f).coerceAtMost(1f),
                green = (darkCard.green + 0.08f).coerceAtMost(1f),
                blue = (darkCard.blue + 0.08f).coerceAtMost(1f),
                alpha = 1f
            ),
            outlineVariant = Color(0xFF3D474E)
        )
    } else {
        lightColorScheme(
            primary = lightPrimary,
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = lightContainer,
            onPrimaryContainer = Color(0xFF0D1820),
            secondary = lightSecondary,
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = lightContainer.copy(alpha = 0.65f),
            onSecondaryContainer = Color(0xFF101D26),
            tertiary = lightTertiary,
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = lightContainer.copy(alpha = 0.5f),
            onTertiaryContainer = Color(0xFF181228),
            background = lightSurface,
            onBackground = Color(0xFF161C20),
            surface = lightSurface,
            onSurface = Color(0xFF161C20),
            surfaceVariant = lightCard,
            onSurfaceVariant = Color(0xFF424A50),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = lightCard,
            surfaceContainer = lightCard,
            surfaceContainerHigh = Color(
                red = (lightCard.red - 0.03f).coerceAtLeast(0f),
                green = (lightCard.green - 0.03f).coerceAtLeast(0f),
                blue = (lightCard.blue - 0.03f).coerceAtLeast(0f),
                alpha = 1f
            ),
            surfaceContainerHighest = Color(
                red = (lightCard.red - 0.06f).coerceAtLeast(0f),
                green = (lightCard.green - 0.06f).coerceAtLeast(0f),
                blue = (lightCard.blue - 0.06f).coerceAtLeast(0f),
                alpha = 1f
            ),
            outlineVariant = Color(0xFFC2CBD2)
        )
    }

    companion object {
        val TEAL: AppAccent get() = OCEAN

        fun fromStoredName(raw: String?): AppAccent {
            if (raw.isNullOrBlank()) return OCEAN
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true) }
                ?.let { return it }
            return when (raw.uppercase()) {
                "TEAL", "BLUE" -> OCEAN
                "CORAL" -> SUNSET
                "INDIGO" -> VIOLET
                "EMERALD" -> FOREST
                else -> OCEAN
            }
        }
    }
}
