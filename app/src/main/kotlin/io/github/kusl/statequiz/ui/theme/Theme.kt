package io.github.kusl.statequiz.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import io.github.kusl.statequiz.domain.ThemeMode

@Immutable
data class Tone(val accent: Color, val onAccent: Color, val container: Color, val onContainer: Color)

@Immutable
data class VerdictColors(val right: Tone, val wrong: Tone, val gold: Color, val silver: Color, val bronze: Color)

@Immutable
data class Palette(val scheme: ColorScheme, val verdict: VerdictColors, val dark: Boolean)

val LocalVerdictColors = staticCompositionLocalOf { DayVerdict }
val LocalReduceMotion = staticCompositionLocalOf { false }

@Composable
fun StateQuizTheme(mode: ThemeMode, reduceMotion: Boolean = false, content: @Composable () -> Unit) {
    val palette = rememberPalette(mode)
    CompositionLocalProvider(LocalVerdictColors provides palette.verdict, LocalReduceMotion provides reduceMotion) {
        MaterialTheme(colorScheme = palette.scheme, typography = AppTypography, content = content)
    }
}

@Composable
fun rememberPalette(mode: ThemeMode): Palette {
    val systemDark = isSystemInDarkTheme()
    val context = LocalContext.current
    return remember(mode, systemDark, context) {
        val palette = paletteFor(mode, systemDark)
        if (mode != ThemeMode.System || Build.VERSION.SDK_INT < 31) {
            palette
        } else {
            palette.copy(scheme = if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context))
        }
    }
}

fun paletteFor(mode: ThemeMode, systemDark: Boolean): Palette = when (mode) {
    ThemeMode.System -> paletteFor(if (systemDark) ThemeMode.Night else ThemeMode.Day, systemDark)
    ThemeMode.Night -> Palette(NightScheme, NightVerdict, dark = true)
    ThemeMode.Day -> Palette(DayScheme, DayVerdict, dark = false)
    ThemeMode.HighContrast -> Palette(ContrastScheme, ContrastVerdict, dark = true)
}

private val Base = Typography()

private val AppTypography = Base.copy(
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.Bold),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
)

private val NightScheme = darkColorScheme(
    primary = Color(0xFFF5C26B), onPrimary = Color(0xFF402D00),
    primaryContainer = Color(0xFF5B4205), onPrimaryContainer = Color(0xFFFFDEA6),
    secondary = Color(0xFF8FCFE3), onSecondary = Color(0xFF003642),
    secondaryContainer = Color(0xFF1B4A58), onSecondaryContainer = Color(0xFFC2EBF8),
    tertiary = Color(0xFFFFB4A1), onTertiary = Color(0xFF561F10),
    tertiaryContainer = Color(0xFF733423), onTertiaryContainer = Color(0xFFFFDBD1),
    background = Color(0xFF0B1426), onBackground = Color(0xFFE2E8F5),
    surface = Color(0xFF0B1426), onSurface = Color(0xFFE2E8F5),
    surfaceVariant = Color(0xFF2A3650), onSurfaceVariant = Color(0xFFBBC6DD),
    surfaceContainerLowest = Color(0xFF070E1C), surfaceContainerLow = Color(0xFF101B31),
    surfaceContainer = Color(0xFF15213A), surfaceContainerHigh = Color(0xFF1C2A46),
    surfaceContainerHighest = Color(0xFF253453),
    outline = Color(0xFF8592AD), outlineVariant = Color(0xFF36435F),
)

private val DayScheme = lightColorScheme(
    primary = Color(0xFF1F4E79), onPrimary = Color.White,
    primaryContainer = Color(0xFFD2E4FA), onPrimaryContainer = Color(0xFF001D35),
    secondary = Color(0xFF7A5900), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDEA6), onSecondaryContainer = Color(0xFF271900),
    tertiary = Color(0xFF8F4B39), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDBD1), onTertiaryContainer = Color(0xFF3A0B01),
    background = Color(0xFFFBF8F1), onBackground = Color(0xFF1B1C1E),
    surface = Color(0xFFFBF8F1), onSurface = Color(0xFF1B1C1E),
    surfaceVariant = Color(0xFFE2E3E8), onSurfaceVariant = Color(0xFF43474E),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF6F2EA),
    surfaceContainer = Color(0xFFF0ECE3), surfaceContainerHigh = Color(0xFFEAE6DD),
    surfaceContainerHighest = Color(0xFFE4E0D7),
    outline = Color(0xFF73777F), outlineVariant = Color(0xFFC5C6CD),
)

private val ContrastScheme = darkColorScheme(
    primary = Color(0xFFFFE500), onPrimary = Color.Black,
    primaryContainer = Color(0xFFFFE500), onPrimaryContainer = Color.Black,
    secondary = Color(0xFF66FFFF), onSecondary = Color.Black,
    secondaryContainer = Color(0xFF003C3C), onSecondaryContainer = Color.White,
    tertiary = Color(0xFFFF9EFF), onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF420042), onTertiaryContainer = Color.White,
    error = Color(0xFFFF8080), onError = Color.Black,
    background = Color.Black, onBackground = Color.White,
    surface = Color.Black, onSurface = Color.White,
    surfaceVariant = Color(0xFF1A1A1A), onSurfaceVariant = Color.White,
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF121212), surfaceContainerHigh = Color(0xFF1A1A1A),
    surfaceContainerHighest = Color(0xFF242424),
    outline = Color.White, outlineVariant = Color(0xFFBDBDBD),
)

private val NightVerdict = VerdictColors(
    right = Tone(Color(0xFF7FDCA4), Color(0xFF00391F), Color(0xFF12513A), Color(0xFFB9F6D0)),
    wrong = Tone(Color(0xFFFFB3AE), Color(0xFF5F1412), Color(0xFF6B2523), Color(0xFFFFDAD7)),
    gold = Color(0xFFF5C26B), silver = Color(0xFFC9D2E3), bronze = Color(0xFFE0A070),
)

private val DayVerdict = VerdictColors(
    right = Tone(Color(0xFF17693F), Color.White, Color(0xFFC3F0D3), Color(0xFF00210F)),
    wrong = Tone(Color(0xFFB3261E), Color.White, Color(0xFFFFDAD6), Color(0xFF410002)),
    gold = Color(0xFF8A6400), silver = Color(0xFF5A6474), bronze = Color(0xFF8A4B1F),
)

private val ContrastVerdict = VerdictColors(
    right = Tone(Color(0xFF8DFF8D), Color.Black, Color(0xFF003D00), Color.White),
    wrong = Tone(Color(0xFFFF9A9A), Color.Black, Color(0xFF4D0000), Color.White),
    gold = Color(0xFFFFE500), silver = Color.White, bronze = Color(0xFFFFB86B),
)
