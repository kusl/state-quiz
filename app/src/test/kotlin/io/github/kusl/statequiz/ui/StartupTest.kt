package io.github.kusl.statequiz.ui

import android.content.Context
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kusl.statequiz.AppContainer
import io.github.kusl.statequiz.Startup
import io.github.kusl.statequiz.logging.LogReport
import io.github.kusl.statequiz.logging.LogStore
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StartupTest {
    @get:Rule
    val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun aFailedStartOffersLogsAndASecondTry() {
        val database = app.getDatabasePath("history.db").apply { resolve("blocker").mkdirs() }
        val container = AppContainer(app, LogReport(app, LogStore(app.filesDir.resolve("logs"))))
        rule.setContent { App(container) }
        rule.waitUntil(20_000) { rule.onAllNodes(hasTestTag("retry")).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(container.startup.value is Startup.Failed)
        rule.onNodeWithTag("logs-copy").assertExists()
        rule.onNodeWithTag("logs-share").assertExists()
        database.deleteRecursively()
        rule.onNodeWithTag("retry").performClick()
        rule.waitUntil(20_000) { rule.onAllNodes(hasTestTag("answer-1")).fetchSemanticsNodes().isNotEmpty() }
    }
}
