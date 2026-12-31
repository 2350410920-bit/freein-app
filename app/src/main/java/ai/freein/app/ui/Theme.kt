package ai.freein.app.ui

import ai.freein.app.R
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/**
 * The app's look, taken from freein's own stylesheet rather than invented here: Mali for every
 * word (the same face the site and the bot page use), the same light and dark values, and no hue
 * at all - a state is a word and a filled or an empty mark, not a colour.
 *
 * Mali is OFL; the three weights are in res/font and the licence is NOTICE-mali.txt at the root.
 */
data class FreeinColors(
    val bg: Color,
    val bg2: Color,
    val ink: Color,
    val ink2: Color,
    val line: Color,
    val line2: Color,
)

val LightFreein = FreeinColors(
    bg = Color(0xFFFFFFFF),
    bg2 = Color(0xFFF4F4F4),
    ink = Color(0xFF0A0A0A),
    ink2 = Color(0xFF4A4A4A),
    line = Color(0xFFE3E3E3),
    line2 = Color(0xFFC7C7C7),
)

val DarkFreein = FreeinColors(
    bg = Color(0xFF0B0B0B),
    bg2 = Color(0xFF141414),
    ink = Color(0xFFF5F5F2),
    ink2 = Color(0xFFA1A19F),
    line = Color(0xFF282828),
    line2 = Color(0xFF3B3B3B),
)

val Mali = FontFamily(
    Font(R.font.mali_regular, FontWeight.Normal),
    Font(R.font.mali_semibold, FontWeight.SemiBold),
    Font(R.font.mali_bold, FontWeight.Bold),
)

/**
 * The wordmark's two halves, and nothing else uses them. The mark is "free" upright and "in" in an
 * italic serif, so it needs two faces the app's own Mali cannot give: Poppins SemiBold (geometric,
 * circular bowls, single-storey a) for the upright half, and Playfair Display SemiBold Italic
 * (high contrast, slab-ish feet, a spurred n) for the italic half. Both are SIL Open Font License
 * 1.1 and both files are subset to the five letters the mark uses, so the pair costs 5.8 KB.
 * See NOTICE-wordmark.txt.
 */
val PoppinsWordmark = FontFamily(Font(R.font.wordmark_free, FontWeight.SemiBold))
val PlayfairWordmark = FontFamily(Font(R.font.wordmark_in, FontWeight.SemiBold))

private val LocalFreein = staticCompositionLocalOf { LightFreein }

object Freein {
    val colors: FreeinColors
        @Composable get() = LocalFreein.current
}

private val MaliTypography: Typography = with(Typography()) {
    Typography(
        displayLarge = displayLarge.copy(fontFamily = Mali),
        displayMedium = displayMedium.copy(fontFamily = Mali),
        displaySmall = displaySmall.copy(fontFamily = Mali),
        headlineLarge = headlineLarge.copy(fontFamily = Mali),
        headlineMedium = headlineMedium.copy(fontFamily = Mali),
        headlineSmall = headlineSmall.copy(fontFamily = Mali),
        titleLarge = titleLarge.copy(fontFamily = Mali),
        titleMedium = titleMedium.copy(fontFamily = Mali),
        titleSmall = titleSmall.copy(fontFamily = Mali),
        bodyLarge = bodyLarge.copy(fontFamily = Mali),
        bodyMedium = bodyMedium.copy(fontFamily = Mali),
        bodySmall = bodySmall.copy(fontFamily = Mali),
        labelLarge = labelLarge.copy(fontFamily = Mali),
        labelMedium = labelMedium.copy(fontFamily = Mali),
        labelSmall = labelSmall.copy(fontFamily = Mali),
    )
}

@Composable
fun FreeinTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    val c = if (dark) DarkFreein else LightFreein
    // The stock components (dialog, text field, button) read these, so they follow the same
    // palette without being restyled one by one. error is ink on purpose: there is no red.
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.ink, onPrimary = c.bg, primaryContainer = c.bg2, onPrimaryContainer = c.ink,
            secondary = c.ink2, onSecondary = c.bg,
            background = c.bg, onBackground = c.ink,
            surface = c.bg2, onSurface = c.ink,
            surfaceVariant = c.bg2, onSurfaceVariant = c.ink2,
            surfaceDim = c.bg, surfaceBright = c.bg2,
            surfaceContainerLowest = c.bg, surfaceContainerLow = c.bg,
            surfaceContainer = c.bg2, surfaceContainerHigh = c.bg2,
            surfaceContainerHighest = c.line,
            outline = c.line2, outlineVariant = c.line,
            error = c.ink, onError = c.bg,
        )
    } else {
        lightColorScheme(
            primary = c.ink, onPrimary = c.bg, primaryContainer = c.bg2, onPrimaryContainer = c.ink,
            secondary = c.ink2, onSecondary = c.bg,
            background = c.bg, onBackground = c.ink,
            surface = c.bg2, onSurface = c.ink,
            surfaceVariant = c.bg2, onSurfaceVariant = c.ink2,
            surfaceDim = c.bg2, surfaceBright = c.bg,
            surfaceContainerLowest = c.bg, surfaceContainerLow = c.bg,
            surfaceContainer = c.bg2, surfaceContainerHigh = c.bg2,
            surfaceContainerHighest = c.line,
            outline = c.line2, outlineVariant = c.line,
            error = c.ink, onError = c.bg,
        )
    }
    CompositionLocalProvider(LocalFreein provides c) {
        MaterialTheme(colorScheme = scheme, typography = MaliTypography, content = content)
    }
}
