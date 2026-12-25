package io.github.kusl.statequiz.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.kusl.statequiz.domain.ThemeMode
import io.github.kusl.statequiz.ui.theme.paletteFor
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test
    fun textIsReadableInEveryTheme() = ThemeMode.entries.forEach { mode ->
        val needed = if (mode == ThemeMode.HighContrast) 7f else 4.5f
        val palette = paletteFor(mode, systemDark = false)
        val scheme = palette.scheme
        val tones = listOf(palette.verdict.right, palette.verdict.wrong)
        val pairs = listOf(
            scheme.onPrimary to scheme.primary,
            scheme.onPrimaryContainer to scheme.primaryContainer,
            scheme.onSecondaryContainer to scheme.secondaryContainer,
            scheme.onSurface to scheme.surfaceContainerHigh,
            scheme.onSurfaceVariant to scheme.surfaceContainerHigh,
            scheme.primary to scheme.surfaceContainer,
            scheme.error to scheme.surfaceContainer,
        ) + tones.flatMap { listOf(it.onAccent to it.accent, it.onContainer to it.container) } +
            listOf(palette.verdict.gold, palette.verdict.silver, palette.verdict.bronze).map { palette.verdict.right.onAccent to it }
        pairs.forEachIndexed { index, (text, background) ->
            val ratio = contrast(text, background)
            assertTrue("$mode pair $index has contrast $ratio", ratio >= needed)
        }
    }
}
