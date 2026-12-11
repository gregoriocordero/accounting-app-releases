package app.accounting.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Brand tokens Material3 has no slot for. Read them with [appColors].
 * Chart colors come from the documented data-viz palette (dataviz/references/palette.md), validated per mode.
 */
data class AppColors(
    val background: Color,
    val surface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    /** Fill of selected chips, text fields, tonal buttons and the tour card. */
    val fill: Color,
    val separator: Color,
    /** Text of money coming in, nothing else: the page is black or white, colour is only in data and in gains or losses. */
    val accent: Color,
    /** Text of a gain (positive amount or percent). */
    val gain: Color,
    /** Text of a loss (negative amount or percent). */
    val loss: Color,
    /** Donut slices, largest first (categorical slots 1-5, fixed order). */
    val donutSeries: List<Color>,
    /** Donut "other" slice: neutral. */
    val donutOther: Color,
    /** Two-series bars: earned/spent, personal/corporate card (categorical slots 1-2). */
    val barPair: List<Color>,
    val hairline: Dp,
)

internal val LightTokens = AppColors(
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF111113),
    textSecondary = Color(0xFF6A6A6F),
    fill = Color(0xFFEFEFF2),
    separator = Color(0xFFE5E5EA),
    accent = Color(0xFF1B68C9),
    gain = Color(0xFF006C10),
    loss = Color(0xFFB3261E),
    donutSeries = listOf(Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF00B894), Color(0xFFF2A600), Color(0xFFEE7FAC)),
    donutOther = Color(0xFF8E8E93),
    barPair = listOf(Color(0xFF257DE0), Color(0xFFF47230)),
    hairline = 0.5.dp,
)

internal val DarkTokens = AppColors(
    background = Color(0xFF000000),
    surface = Color(0xFF1C1C1E),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFFA1A1A6),
    fill = Color(0xFF2A2A2D),
    separator = Color(0xFF38383A),
    accent = Color(0xFF5AA5F5),
    gain = Color(0xFF53C556),
    loss = Color(0xFFFF6B6B),
    donutSeries = listOf(Color(0xFF338CED), Color(0xFFE76624), Color(0xFF00A888), Color(0xFFD28E05), Color(0xFFE24D8B)),
    donutOther = Color(0xFF6E6E73),
    barPair = listOf(Color(0xFF338CED), Color(0xFFE76624)),
    hairline = 0.5.dp,
)

private val LocalAppColors = staticCompositionLocalOf { LightTokens }

/** The brand tokens for the current light/dark mode. */
@Composable
fun appColors(): AppColors = LocalAppColors.current

/** Gain colour when [value] is above zero, loss colour when below, [neutral] at zero. */
fun AppColors.gainColor(value: Double, neutral: Color): Color = when {
    value > 0.0 -> gain
    value < 0.0 -> loss
    else -> neutral
}

/**
 * Flat Material3 scheme: ink (textPrimary) is the primary colour, so buttons, selection and the cursor are ink.
 * Every container is the surface colour, except the chip and field fill.
 */
private fun flatScheme(dark: Boolean, t: AppColors): ColorScheme =
    (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = t.textPrimary,
        onPrimary = t.background,
        primaryContainer = t.surface,
        onPrimaryContainer = t.textPrimary,
        secondary = t.textSecondary,
        onSecondary = t.surface,
        secondaryContainer = t.fill,
        onSecondaryContainer = t.textPrimary,
        tertiary = t.textSecondary,
        onTertiary = t.surface,
        tertiaryContainer = t.surface,
        onTertiaryContainer = t.textPrimary,
        background = t.background,
        onBackground = t.textPrimary,
        surface = t.surface,
        onSurface = t.textPrimary,
        surfaceVariant = t.fill,
        onSurfaceVariant = t.textSecondary,
        surfaceTint = t.surface,
        surfaceBright = t.surface,
        surfaceDim = t.surface,
        surfaceContainerLowest = t.surface,
        surfaceContainerLow = t.surface,
        surfaceContainer = t.surface,
        surfaceContainerHigh = t.surface,
        surfaceContainerHighest = t.fill,
        outline = t.textSecondary,
        outlineVariant = t.separator,
    )

private val AppTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.Light, fontSize = 56.sp, lineHeight = 60.sp, letterSpacing = (-1.5).sp),
    displayMedium = TextStyle(fontWeight = FontWeight.Light, fontSize = 48.sp, lineHeight = 52.sp, letterSpacing = (-1.0).sp),
    displaySmall = TextStyle(fontWeight = FontWeight.Light, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val tokens = if (dark) DarkTokens else LightTokens
    CompositionLocalProvider(LocalAppColors provides tokens) {
        MaterialTheme(
            colorScheme = flatScheme(dark, tokens),
            typography = AppTypography,
            shapes = AppShapes,
        ) {
            // Pages drawn outside the Scaffold have no Surface; without this their Text is black, invisible in the dark theme.
            CompositionLocalProvider(LocalContentColor provides tokens.textPrimary, content = content)
        }
    }
}
