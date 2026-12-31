package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Shared semantic feedback tokens
val SemanticGood = Color(0xFF15803D)
val SemanticGoodDark = Color(0xFF34D399)
val SemanticWarn = Color(0xFFB45309)
val SemanticWarnDark = Color(0xFFFBBF24)

// Exact A2Z DroidHub Light & Dark Theme Tokens
val LightBackground = Color(0xFFEEF1F8)
val LightCard = Color(0xFFFFFFFF)
val LightCardElevated = Color(0xFFF5F7FC)
val LightTextPrimary = Color(0xFF141B34)
val LightTextSecondary = Color(0xFF5B6482)
val LightTextMuted = Color(0xFF7A83A0)
val LightHeroCard = Color(0xFF2447D5)
val LightDivider = Color(0xFFE3E8F3)

val DarkBackground = Color(0xFF0B0F1A)
val DarkCard = Color(0xFF131929)
val DarkCardElevated = Color(0xFF1C2338)
val DarkTextPrimary = Color(0xFFF1F5FF)
val DarkTextSecondary = Color(0xFF9EAAC9)
val DarkTextMuted = Color(0xFF7B88AB)
val DarkHeroCard = Color(0xFF2544D8)
val DarkDivider = Color(0xFF1F2842)

// AMOLED pure black & crisp cobalt-slate surface tokens
val AmoledBlack = Color(0xFF000000)
val AmoledSurfaceContainer = Color(0xFF111626)
val AmoledSurfaceVariant = Color(0xFF151B2C)
val AmoledSurfaceHighest = Color(0xFF1E263D)
val AmoledOutlineHairline = Color(0xFF232C46)

// Kept for backward compatibility if referenced directly
val TealPrimaryLight = LightHeroCard
val TealPrimaryDark = Color(0xFF5E82FF)
val TealPrimaryContainerLight = Color(0xFFDDE5FF)
val TealPrimaryContainerDark = Color(0xFF1F3270)

@Immutable
data class DroidHubPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val subCard: Color,
    val divider: Color,
    val border: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val heroCard: Color,
    val heroText: Color,
    val heroTextMuted: Color,
    val navBarBg: Color,
    val navSelected: Color,
    val navUnselected: Color,
    val activeChipBg: Color,
    val activeChipText: Color,
    val countPillBg: Color,
    val countPillText: Color,
    val iconBoxAlpha: Float,
    // Category & semantic accents tuned for contrast in each mode
    val catTransfer: Color,
    val catApps: Color,
    val catNetwork: Color,
    val catDevice: Color,
    val catBattery: Color,
    val catStorage: Color,
    val catMedia: Color,
    val catGaming: Color,
    val catPro: Color,
    val catRoot: Color,
    val catCustomize: Color,
    val catUtilities: Color,
    val starGold: Color,
    val progressTrack: Color
)

val LightDroidHubPalette = DroidHubPalette(
    isDark = false,
    background = LightBackground,
    surface = LightCard,
    surfaceElevated = LightCardElevated,
    subCard = Color(0xFFF3F6FC),
    divider = LightDivider,
    border = Color(0xFFE3E8F3),
    borderStrong = Color(0xFFD0D7E8),
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary,
    textMuted = LightTextMuted,
    heroCard = LightHeroCard,
    heroText = Color(0xFFFFFFFF),
    heroTextMuted = Color(0xFFDCE4FF),
    navBarBg = LightCard,
    navSelected = LightHeroCard,
    navUnselected = LightTextSecondary,
    activeChipBg = LightTextPrimary,
    activeChipText = Color(0xFFFFFFFF),
    countPillBg = Color(0xFFEEF1F8),
    countPillText = LightTextSecondary,
    iconBoxAlpha = 0.12f,
    catTransfer = Color(0xFF0284C7),
    catApps = Color(0xFF5B4BDB),
    catNetwork = Color(0xFF2447D5),
    catDevice = Color(0xFF0D9488),
    catBattery = Color(0xFF15803D),
    catStorage = Color(0xFFB45309),
    catMedia = Color(0xFFBE123C),
    catGaming = Color(0xFFC2410C),
    catPro = Color(0xFF6D28D9),
    catRoot = Color(0xFFB91C1C),
    catCustomize = Color(0xFFBE185D),
    catUtilities = Color(0xFF475569),
    starGold = Color(0xFFD97706),
    progressTrack = Color(0xFFE2E8F5)
)

val DarkDroidHubPalette = DroidHubPalette(
    isDark = true,
    background = DarkBackground,
    surface = DarkCard,
    surfaceElevated = DarkCardElevated,
    subCard = Color(0xFF0D1220),
    divider = DarkDivider,
    border = Color.White.copy(alpha = 0.08f),
    borderStrong = Color.White.copy(alpha = 0.16f),
    textPrimary = DarkTextPrimary,
    textSecondary = DarkTextSecondary,
    textMuted = DarkTextMuted,
    heroCard = DarkHeroCard,
    heroText = Color(0xFFFFFFFF),
    heroTextMuted = Color(0xFFDCE6FF),
    navBarBg = Color(0xFF0D1220),
    navSelected = Color(0xFF818CF8),
    navUnselected = DarkTextSecondary,
    activeChipBg = Color(0xFF6C7BFF),
    activeChipText = Color(0xFFFFFFFF),
    countPillBg = Color(0xFF1C2338),
    countPillText = DarkTextSecondary,
    iconBoxAlpha = 0.18f,
    catTransfer = Color(0xFF38BDF8),
    catApps = Color(0xFF8B9CFF),
    catNetwork = Color(0xFF5E8FFF),
    catDevice = Color(0xFF34D399),
    catBattery = Color(0xFF34D399),
    catStorage = Color(0xFFFBBF24),
    catMedia = Color(0xFFFB7185),
    catGaming = Color(0xFFFB923C),
    catPro = Color(0xFFA78BFA),
    catRoot = Color(0xFFF87171),
    catCustomize = Color(0xFFF472B6),
    catUtilities = Color(0xFF94A3B8),
    starGold = Color(0xFFFBBF24),
    progressTrack = Color(0xFF242F4D)
)

val LocalDroidHubColors = staticCompositionLocalOf<DroidHubPalette> {
    DarkDroidHubPalette
}

enum class AppThemeMode(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED")
}

fun buildDroidHubColorScheme(
    useDark: Boolean,
    isAmoled: Boolean = false
): ColorScheme {
    val palette = if (useDark) DarkDroidHubPalette else LightDroidHubPalette
    val bg = if (isAmoled) AmoledBlack else palette.background
    val card = if (isAmoled) AmoledSurfaceContainer else palette.surface
    return if (useDark) {
        darkColorScheme(
            primary = palette.navSelected,
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = palette.heroCard,
            onPrimaryContainer = Color(0xFFFFFFFF),
            secondary = palette.catTransfer,
            onSecondary = Color(0xFF0A1628),
            secondaryContainer = Color(0xFF1F2B4D),
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.catDevice,
            onTertiary = Color(0xFF052220),
            background = bg,
            onBackground = palette.textPrimary,
            surface = card,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            surfaceContainerLowest = if (isAmoled) AmoledBlack else Color(0xFF090D16),
            surfaceContainerLow = card,
            surfaceContainer = card,
            surfaceContainerHigh = palette.surfaceElevated,
            surfaceContainerHighest = Color(0xFF252E47),
            outline = palette.borderStrong,
            outlineVariant = palette.divider
        )
    } else {
        lightColorScheme(
            primary = palette.heroCard,
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDCE4FF),
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.catTransfer,
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE0F2FE),
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.catDevice,
            onTertiary = Color(0xFFFFFFFF),
            background = bg,
            onBackground = palette.textPrimary,
            surface = card,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = card,
            surfaceContainer = card,
            surfaceContainerHigh = palette.surfaceElevated,
            surfaceContainerHighest = Color(0xFFE2E7F3),
            outline = palette.borderStrong,
            outlineVariant = palette.divider
        )
    }
}

/**
 * Curated accents kept for backward compatibility with PreferencesRepository & Settings gallery.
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
        label = "DroidHub Blue",
        tagline = "Signature calm blue & soft slate",
        lightPrimary = LightHeroCard,
        darkPrimary = DarkHeroCard,
        lightContainer = Color(0xFFDCE4FF),
        darkContainer = Color(0xFF1F3270),
        lightSecondary = Color(0xFF0284C7),
        darkSecondary = Color(0xFF38BDF8),
        lightTertiary = Color(0xFF0D9488),
        darkTertiary = Color(0xFF2DD4BF),
        lightSurface = LightBackground,
        darkSurface = DarkBackground,
        lightCard = LightCard,
        darkCard = DarkCard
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
        lightSurface = LightBackground,
        darkSurface = DarkBackground,
        lightCard = LightCard,
        darkCard = DarkCard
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
        lightSurface = LightBackground,
        darkSurface = DarkBackground,
        lightCard = LightCard,
        darkCard = DarkCard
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
        lightSurface = LightBackground,
        darkSurface = DarkBackground,
        lightCard = LightCard,
        darkCard = DarkCard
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
        lightSurface = LightBackground,
        darkSurface = DarkBackground,
        lightCard = LightCard,
        darkCard = DarkCard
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
        lightSurface = LightBackground,
        darkSurface = DarkBackground,
        lightCard = LightCard,
        darkCard = DarkCard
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
        lightSurface = LightBackground,
        darkSurface = DarkBackground,
        lightCard = LightCard,
        darkCard = DarkCard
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
        lightSurface = LightBackground,
        darkSurface = DarkBackground,
        lightCard = LightCard,
        darkCard = DarkCard
    );

    fun toColorScheme(useDark: Boolean): ColorScheme = buildDroidHubColorScheme(useDark = useDark)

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
