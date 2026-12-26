package io.github.kusl.statequiz.ui

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kusl.statequiz.AppContainer
import io.github.kusl.statequiz.MainActivity
import io.github.kusl.statequiz.StateQuizApplication
import io.github.kusl.statequiz.answer
import io.github.kusl.statequiz.domain.Backup
import io.github.kusl.statequiz.domain.History
import io.github.kusl.statequiz.domain.JsonBackup
import io.github.kusl.statequiz.domain.Recorded
import io.github.kusl.statequiz.domain.SwipeVote
import io.github.kusl.statequiz.forgetFileProviderFolders
import io.github.kusl.statequiz.id
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = StateQuizApplication::class, qualifiers = "w411dp-h891dp-xhdpi")
class ScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @After
    fun forgetFolders() = forgetFileProviderFolders()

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
        rule.onNodeWithTag("search").performTextInput("juneau")
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Juneau")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("entry-AL").assertDoesNotExist()
        rule.onNodeWithTag("search").performTextInput("zzzz")
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("No place matches that search.")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun swipesCanBeUndone() {
        open(Tab.Swipe, "swipe-card")
        rule.onNodeWithTag("undo").assertIsNotEnabled()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitUntil(5_000) { history.swipes.size == 1 }
        rule.onNodeWithTag("undo").performClick()
        rule.waitUntil(5_000) { history.swipes.isEmpty() }
        rule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        rule.waitUntil(5_000) { history.swipes.size == 1 }
        rule.onRoot().performKeyInput { pressKey(Key.U) }
        rule.waitUntil(5_000) { history.swipes.isEmpty() }
        assertNull(container.history.failure.value)
    }

    @Test
    fun matchesCanBeSkippedAndUndoneFromAKeyboard() {
        open(Tab.Match, "match-1")
        rule.onNodeWithTag("skip").performClick()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitUntil(5_000) { history.matches.size == 1 }
        rule.onRoot().performKeyInput { pressKey(Key.U) }
        rule.waitUntil(5_000) { history.matches.isEmpty() }
        rule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        rule.waitUntil(5_000) { history.matches.size == 1 }
    }

    @Test
    fun poolsCanBeChosenForSwipesAndMatches() {
        listOf(Tab.Swipe to "swipe-card", Tab.Match to "match-1").forEach { (tab, tag) ->
            open(tab, tag)
            rule.onNodeWithTag("menu-pool").performClick()
            waitFor("pool-places:territories")
            rule.onNodeWithTag("pool-places:territories").performScrollTo().performClick()
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("pool-places:territories")).fetchSemanticsNodes().isEmpty() }
            rule.waitUntil(5_000) { rule.onNodeWithText("Territories").isDisplayed() }
            rule.onNodeWithTag("tab-Quiz").performClick()
        }
    }

    @Test
    fun quizTopicAndDifficultyCanBeChanged() {
        waitFor("answer-1")
        rule.onNodeWithTag("menu-topic").performClick()
        waitFor("topic-Admission")
        rule.onNodeWithTag("topic-Admission").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Which became a state first?")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("menu-difficulty").performClick()
        waitFor("difficulty-Adaptive")
        rule.onNodeWithTag("difficulty-Adaptive").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Adaptive 2/10")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun logsCanBeReadCopiedSharedAndCleared() {
        open(Tab.Settings, "logs-toggle")
        rule.onNodeWithTag("logs-toggle").performScrollTo().performClick()
        waitFor("logs-lines")
        rule.onNodeWithTag("logs-copy").performScrollTo().performClick()
        val clipboard = rule.activity.getSystemService(ClipboardManager::class.java)
        rule.waitUntil(5_000) { clipboard.primaryClip != null }
        val copied = checkNotNull(clipboard.primaryClip).getItemAt(0).text.toString()
        assertTrue(copied, copied.startsWith("State Quiz ") && copied.contains("Tab Settings"))

        rule.onNodeWithTag("logs-share").performClick()
        val shared = shadowOf(rule.activity)
        var chooser: Intent? = null
        rule.waitUntil(5_000) { shared.nextStartedActivity.also { chooser = it } != null }
        val send = checkNotNull(IntentCompat.getParcelableExtra(checkNotNull(chooser), Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals("text/plain", send.type)
        val file = checkNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        val text = checkNotNull(rule.activity.contentResolver.openInputStream(file)).use { it.reader().readText() }
        assertTrue(text.contains("Tab Settings"))

        rule.onNodeWithTag("logs-problems").performScrollTo().performClick()
        rule.onNodeWithText("Nothing to show").assertExists()
        rule.onNodeWithTag("logs-clear").performClick()
        rule.waitUntil(5_000) { container.logs.store.entries.value.isEmpty() }
    }

    @Test
    fun aBackupIsPreviewedBeforeItIsImported() {
        open(Tab.Settings, "import")
        val backup = Backup(id(9), "test", listOf(Recorded(answer(1)), Recorded(SwipeVote(id(2), "TX", true))))
        val uri = Uri.parse("content://test/backup.json")
        shadowOf(rule.activity.contentResolver).registerInputStream(uri, JsonBackup.encode(backup).byteInputStream())
        rule.onNodeWithTag("import").performScrollTo().performClick()
        val picker = shadowOf(rule.activity).nextStartedActivityForResult
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(picker.intent, Activity.RESULT_OK, Intent().setData(uri)) }
        waitFor("import-confirm")
        assertEquals(0, history.size)
        rule.onNodeWithTag("import-confirm").performClick()
        rule.waitUntil(5_000) { history.size == 2 }
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("share-Sqlite") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("share-Sqlite").performScrollTo().performClick()
        rule.waitUntil(5_000) { shadowOf(rule.activity).nextStartedActivity?.action == Intent.ACTION_CHOOSER }
    }

    @Test
    fun recordingContextAsksForPermission() {
        open(Tab.Settings, "toggle-capture")
        rule.onNodeWithTag("toggle-capture").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("App permissions")).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Not allowed").onFirst().assertExists()
        rule.onNodeWithText("App permissions").performScrollTo().performClick()
        rule.waitUntil(5_000) {
            generateSequence { shadowOf(rule.activity).nextStartedActivity }.any { it.action == android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS }
        }
        rule.onNodeWithText("Source code").performScrollTo().performClick()
        assertEquals(Intent.ACTION_VIEW, shadowOf(rule.activity).nextStartedActivity.action)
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
