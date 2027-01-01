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
 * The app's look, taken from freein's own stylesheet rather than invented here: the same light and
 * dark values, and no hue at all - a state is a word and a filled or an empty mark, not a colour.
 *
 * The faces are the design's: Manrope for every word, Allura for the "in" of the wordmark, IBM Plex
 * Mono for code and keys. All three are SIL Open Font License 1.1, and the licence texts sit beside
 * the fonts as NOTICE-manrope.txt, NOTICE-allura.txt and NOTICE-ibmplexmono.txt. Manrope ships as a
 * variable font upstream; the four weights here are static instances cut from it with fontTools at
 * wght 400, 500, 700 and 800, because Android's resource fonts do not carry the axis.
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

val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_extrabold, FontWeight.ExtraBold),
)

/** Only the "in" of the wordmark uses this, at about 1.6x the size of "free". */
val Allura = FontFamily(Font(R.font.allura_regular, FontWeight.Normal))

/** Code, keys and the agent's tool lines. */
val PlexMono = FontFamily(Font(R.font.ibmplexmono_regular, FontWeight.Normal))

private val LocalFreein = staticCompositionLocalOf { LightFreein }

object Freein {
    val colors: FreeinColors
        @Composable get() = LocalFreein.current
}

private val FreeinTypography: Typography = with(Typography()) {
    Typography(
        displayLarge = displayLarge.copy(fontFamily = Manrope),
        displayMedium = displayMedium.copy(fontFamily = Manrope),
        displaySmall = displaySmall.copy(fontFamily = Manrope),
        headlineLarge = headlineLarge.copy(fontFamily = Manrope),
        headlineMedium = headlineMedium.copy(fontFamily = Manrope),
        headlineSmall = headlineSmall.copy(fontFamily = Manrope),
        titleLarge = titleLarge.copy(fontFamily = Manrope),
        titleMedium = titleMedium.copy(fontFamily = Manrope),
        titleSmall = titleSmall.copy(fontFamily = Manrope),
        bodyLarge = bodyLarge.copy(fontFamily = Manrope),
        bodyMedium = bodyMedium.copy(fontFamily = Manrope),
        bodySmall = bodySmall.copy(fontFamily = Manrope),
        labelLarge = labelLarge.copy(fontFamily = Manrope),
        labelMedium = labelMedium.copy(fontFamily = Manrope),
        labelSmall = labelSmall.copy(fontFamily = Manrope),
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
        MaterialTheme(colorScheme = scheme, typography = FreeinTypography, content = content)
    }
}
