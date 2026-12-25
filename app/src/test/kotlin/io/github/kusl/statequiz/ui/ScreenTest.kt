package io.github.kusl.statequiz.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kusl.statequiz.AppContainer
import io.github.kusl.statequiz.MainActivity
import io.github.kusl.statequiz.StateQuizApplication
import io.github.kusl.statequiz.domain.History
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = StateQuizApplication::class, qualifiers = "w411dp-h891dp-xhdpi")
class ScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val container: AppContainer get() = (rule.activity.application as StateQuizApplication).container
    private val history: History get() = checkNotNull(container.history.history.value)

    private fun waitFor(tag: String) = rule.waitUntil(20_000) { rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun open(tab: Tab, tag: String) {
        waitFor("answer-1")
        rule.onNodeWithTag("tab-${tab.name}").performClick()
        waitFor(tag)
    }

    @Test
    fun quizAnswersAndMovesOn() {
        waitFor("answer-1")
        rule.onNodeWithTag("answer-1").performClick()
        rule.onNodeWithTag("verdict").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("next").performClick()
        rule.onNodeWithTag("next").assertDoesNotExist()
        assertEquals(1, history.answers.size)
    }

    @Test
    fun quizWorksFromAKeyboard() {
        waitFor("answer-1")
        rule.onRoot().performKeyInput { pressKey(Key.Two) }
        waitFor("verdict")
        assertEquals(1, history.answers.size)
        rule.onRoot().performKeyInput { pressKey(Key.N) }
        rule.onNodeWithTag("verdict").assertDoesNotExist()
    }

    @Test
    fun quizSetupChangesThePool() {
        waitFor("answer-1")
        rule.onNodeWithTag("menu-pool").performClick()
        waitFor("pool-cities:capitals")
        rule.onNodeWithTag("pool-cities:capitals").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("pool-cities:capitals")).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Capitals").assertIsDisplayed()
    }

    @Test
    fun swipeAndRankShowsTheResult() {
        open(Tab.Swipe, "swipe-card")
        rule.onNodeWithTag("swipe-card").performTouchInput { swipeRight() }
        rule.waitUntil(5_000) { history.swipes.size == 1 }
        rule.onNodeWithTag("pass").performClick()
        rule.waitUntil(5_000) { history.swipes.size == 2 }
        assertEquals(listOf(true, false), history.swipes.map { it.liked })
        val liked = history.swipes.first().place
        rule.onNodeWithTag("tab-Ranks").performClick()
        waitFor("entry-$liked")
        rule.onNodeWithTag("entry-$liked").performClick()
        rule.onNodeWithText("1 like, 0 passes").assertExists()
    }

    @Test
    fun matchPicksAWinner() {
        open(Tab.Match, "match-1")
        rule.onNodeWithTag("match-1").performClick()
        assertEquals(1, history.matches.size)
        rule.onNodeWithTag("skip").assertIsDisplayed()
    }

    @Test
    fun exploreFindsACity() {
        open(Tab.Ranks, "board-Explore")
        rule.onNodeWithTag("board-Explore").performClick()
        waitFor("entry-AL")
        rule.onNodeWithTag("search").performTextInput("terlingua")
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("entry-AL")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun settingsPersistAndEraseAsksFirst() {
        waitFor("answer-1")
        rule.onNodeWithTag("answer-2").performClick()
        rule.onNodeWithTag("tab-Settings").performClick()
        waitFor("toggle-motion")
        rule.onNodeWithTag("toggle-motion").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("toggle-motion") and isOn()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("erase").performScrollTo().performClick()
        assertTrue(history.size > 0)
        rule.onNodeWithTag("erase-confirm").performClick()
        rule.waitUntil(5_000) { history.size == 0 }
    }

    @Test
    @Config(qualifiers = "w900dp-h500dp-land-mdpi")
    fun wideScreensShowEveryTab() {
        waitFor("answer-1")
        Tab.entries.forEach { rule.onNodeWithTag("tab-${it.name}").assertIsDisplayed() }
        rule.onRoot().assertExists()
    }
}
