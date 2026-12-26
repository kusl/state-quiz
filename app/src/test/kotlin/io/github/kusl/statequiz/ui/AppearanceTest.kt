package io.github.kusl.statequiz.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kusl.statequiz.AppContainer
import io.github.kusl.statequiz.MainActivity
import io.github.kusl.statequiz.StateQuizApplication
import io.github.kusl.statequiz.domain.MatchVote
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.SwipeVote
import io.github.kusl.statequiz.domain.ThemeMode
import io.github.kusl.statequiz.ui.components.CelebrationOverlay
import io.github.kusl.statequiz.ui.components.CelebrationState
import io.github.kusl.statequiz.ui.theme.LocalVerdictColors
import io.github.kusl.statequiz.ui.theme.StateQuizTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = StateQuizApplication::class, qualifiers = "w411dp-h891dp-mdpi")
class AppearanceTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val container: AppContainer get() = (rule.activity.application as StateQuizApplication).container

    private fun waitFor(tag: String) = rule.waitUntil(20_000) { rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun draw(name: String): Bitmap {
        rule.waitForIdle()
        return rule.runOnUiThread {
            val view = rule.activity.window.decorView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }.also { bitmap ->
            System.getenv("SCREENSHOTS")?.let { folder ->
                File(folder).mkdirs()
                File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    private fun Bitmap.brightness(): Double {
        val pixels = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
        assertTrue("Nothing was drawn", pixels.toSet().size > 20)
        return pixels.sumOf { (android.graphics.Color.red(it) + android.graphics.Color.green(it) + android.graphics.Color.blue(it)) / 765.0 } / pixels.size
    }

    private fun use(mode: ThemeMode) {
        runBlocking { container.settings.update { it.copy(theme = mode, swipePool = Pool.Capitals) } }
    }

    private fun addHistory() {
        listOf("TX", "NM", "ME", "HI").forEachIndexed { index, place -> container.history.record(SwipeVote(container.history.newId(), place, index != 1)) }
        repeat(3) { container.history.record(MatchVote(container.history.newId(), "TX", "NM")) }
    }

    private fun drawEveryScreen(name: String, dark: Boolean) {
        fun check(screen: String) {
            val brightness = draw("$name-$screen").brightness()
            assertTrue("$name $screen has brightness $brightness", if (dark) brightness < 0.45 else brightness > 0.55)
        }
        rule.onNodeWithTag("tab-Quiz").performClick()
        waitFor("answer-1")
        check("question")
        rule.onNodeWithTag("answer-1").performClick()
        check("answer")
        rule.onNodeWithTag("next").performClick()
        rule.onNodeWithTag("tab-Swipe").performClick()
        waitFor("swipe-card")
        check("swipe")
        rule.onNodeWithTag("tab-Match").performClick()
        waitFor("match-1")
        check("match")
        rule.onNodeWithTag("tab-Ranks").performClick()
        listOf("Swipes", "Matches").forEach {
            rule.onNodeWithTag("board-$it").performClick()
            waitFor("entry-TX")
            check("ranks-$it")
        }
        rule.onNodeWithTag("tab-Settings").performClick()
        waitFor("logs-toggle")
        check("settings")
        if (rule.onAllNodes(hasTestTag("logs-lines")).fetchSemanticsNodes().isEmpty()) {
            rule.onNodeWithTag("logs-toggle").performScrollTo().performClick()
            waitFor("logs-lines")
        }
        rule.onNodeWithTag("logs-lines").performScrollTo()
        check("logs")
    }

    private fun everyThemeDraws() {
        waitFor("answer-1")
        addHistory()
        ThemeMode.entries.filter { it != ThemeMode.System }.forEach { mode ->
            use(mode)
            drawEveryScreen("${mode.name}-${RuntimeEnvironment.getApiLevel()}", dark = mode != ThemeMode.Day)
        }
    }

    private fun theSunComesUp() {
        RuntimeEnvironment.setQualifiers("+night")
        rule.activityRule.scenario.recreate()
        waitFor("answer-1")
        addHistory()
        use(ThemeMode.System)
        drawEveryScreen("night-${RuntimeEnvironment.getApiLevel()}", dark = true)
        RuntimeEnvironment.setQualifiers("+notnight")
        rule.activityRule.scenario.recreate()
        waitFor("logs-toggle")
        drawEveryScreen("day-${RuntimeEnvironment.getApiLevel()}", dark = false)
    }

    @Test
    fun everyScreenDrawsInEveryTheme() = everyThemeDraws()

    @Test
    fun everyScreenDrawsBeforeAndAfterSunrise() = theSunComesUp()

    @Test
    @Config(sdk = [26])
    fun everyScreenDrawsBeforeAndAfterSunriseOnOldAndroid() = theSunComesUp()

    @Test
    fun celebrationsDrawInEveryTheme() {
        var mode by mutableStateOf(ThemeMode.System)
        val celebration = CelebrationState()
        rule.runOnUiThread {
            rule.activity.setContent {
                StateQuizTheme(mode) { Surface(Modifier.fillMaxSize()) { CelebrationOverlay(celebration) } }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        ThemeMode.entries.forEach {
            rule.runOnUiThread {
                mode = it
                celebration.celebrate("5 in a row!")
            }
            rule.mainClock.advanceTimeUntil(5_000) { rule.onAllNodes(hasTestTag("celebration")).fetchSemanticsNodes().isNotEmpty() }
            rule.mainClock.advanceTimeBy(500)
            draw("celebration-${it.name}").brightness()
            rule.mainClock.advanceTimeBy(5_000)
            rule.onNodeWithTag("celebration").assertDoesNotExist()
        }
    }

    @Test
    fun everyThemeColorSharesOneColorSpace() {
        var mode by mutableStateOf(ThemeMode.System)
        val seen = mutableMapOf<String, List<Color>>()
        listOf("+night", "+notnight").forEach { time ->
            RuntimeEnvironment.setQualifiers(time)
            rule.activityRule.scenario.recreate()
            rule.runOnUiThread {
                rule.activity.setContent {
                    StateQuizTheme(mode) {
                        val scheme = MaterialTheme.colorScheme
                        val verdict = LocalVerdictColors.current
                        val tones = listOf(verdict.right, verdict.wrong).flatMap { listOf(it.accent, it.onAccent, it.container, it.onContainer) }
                        val named = scheme.javaClass.methods
                            .filter { it.name.startsWith("get") && it.parameterCount == 0 && it.returnType == Long::class.javaPrimitiveType }
                            .map { Color((it.invoke(scheme) as Long).toULong()) }
                        seen["$time $mode"] = named + tones + listOf(verdict.gold, verdict.silver, verdict.bronze)
                    }
                }
            }
            ThemeMode.entries.forEach {
                mode = it
                rule.waitForIdle()
            }
        }
        assertEquals(2 * ThemeMode.entries.size, seen.size)
        seen.forEach { (theme, colors) ->
            assertTrue("$theme has ${colors.size} colors", colors.size > 40)
            assertTrue(theme, colors.all { it.colorSpace == ColorSpaces.Srgb })
        }
    }
}
