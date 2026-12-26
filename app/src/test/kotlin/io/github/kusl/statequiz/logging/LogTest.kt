package io.github.kusl.statequiz.logging

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager
import org.robolectric.shadows.ShadowLog

@RunWith(AndroidJUnit4::class)
class LogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val directory: File get() = folder.root.resolve("logs")

    private fun store(maxFileBytes: Long = 100_000, maxEntries: Int = 100) = LogStore(directory, maxFileBytes, maxEntries) { 0L }

    @After
    fun stop() = Logs.sendTo()

    @Test
    fun entriesSurviveARestartWithTheirStackTraces() {
        val first = store()
        first.write(LogLevel.Info, "App", "Started", null)
        first.write(LogLevel.Error, "Quiz", "Broke", IllegalStateException("inner\nsecond line"))
        assertTrue(first.flush())
        val second = store()
        second.write(LogLevel.Debug, "App", "Again", null)
        assertTrue(second.flush())
        val entries = second.entries.value
        assertEquals(listOf(LogLevel.Info, LogLevel.Error, LogLevel.Debug), entries.map { it.level })
        assertEquals(first.entries.value.map { it.text }, entries.take(2).map { it.text })
        assertTrue(entries[1].text.contains("IllegalStateException: inner\nsecond line\n\tat "))
        assertEquals(entries.size, entries.distinctBy { it.number }.size)
    }

    @Test
    fun oldEntriesMakeRoomForNewOnes() {
        val store = store(maxFileBytes = 2_000, maxEntries = 10)
        repeat(500) { store.write(LogLevel.Debug, "Test", "Line $it", null) }
        assertTrue(store.flush())
        assertEquals((490..499).map { "Line $it" }, store.entries.value.map { it.text.substringAfter("Test: ") })
        assertTrue(checkNotNull(directory.listFiles()).sumOf { it.length() } < 5_000)
        assertEquals(2, store.text(maxChars = 80).lines().size)
        assertTrue(store.text(maxChars = 80).endsWith("Line 499"))
        store.clear()
        assertTrue(store.flush())
        assertTrue(store.entries.value.isEmpty())
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun aFolderThatCannotBeWrittenDoesNotStopTheApp() {
        directory.writeText("in the way")
        val store = store()
        store.write(LogLevel.Info, "App", "Started", null)
        assertTrue(store.flush())
        assertEquals(1, store.entries.value.size)
    }

    @Test
    fun aCrashIsSavedBeforeTheAppEnds() {
        val store = store()
        Logs.sendTo(store)
        var passedOn: Throwable? = null
        val crash = IllegalArgumentException("All colors must be in the same ColorSpace!")
        CrashLogger(store) { _, error -> passedOn = error }.uncaughtException(Thread.currentThread(), crash)
        assertEquals(crash, passedOn)
        val saved = store().apply { flush() }.entries.value.single()
        assertEquals(LogLevel.Error, saved.level)
        assertTrue(saved.text.contains("same ColorSpace"))
    }

    @Test
    fun everyLevelReachesLogcat() {
        Logs.sendTo(LogcatSink)
        val log = Logger("Test")
        log.d("one")
        log.i("two")
        log.w("three")
        log.e("four", IllegalStateException("five"))
        val lines = ShadowLog.getLogsForTag(LogcatSink.TAG)
        assertEquals(listOf(Log.DEBUG, Log.INFO, Log.WARN, Log.ERROR), lines.map { it.type })
        assertEquals("[Test] one", lines.first().msg)
        assertTrue(lines.last().msg.contains("five"))
    }

    @Test
    fun theReportNamesTheVersionAndPhone() = runBlocking {
        val store = store()
        store.write(LogLevel.Info, "App", "Started", null)
        val report = LogReport(app, store)
        val text = report.text()
        assertTrue(text.startsWith("State Quiz "))
        assertTrue(text.contains("API "))
        assertTrue(text.endsWith("App: Started"))
    }

    @Test
    fun theLastExitIsExplained() {
        assertNull(LogReport.describeLastExit(app))
        val exits = shadowOf(app.getSystemService(ActivityManager::class.java))
        val cases = mapOf(
            ApplicationExitInfo.REASON_ANR to "stopped responding",
            ApplicationExitInfo.REASON_CRASH to "it crashed",
            ApplicationExitInfo.REASON_CRASH_NATIVE to "native code",
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE to "failed to start",
            ApplicationExitInfo.REASON_LOW_MEMORY to "low on memory",
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE to "too many resources",
            ApplicationExitInfo.REASON_USER_REQUESTED to "closed or updated",
            ApplicationExitInfo.REASON_OTHER to "reason ${ApplicationExitInfo.REASON_OTHER}",
        )
        cases.forEach { (reason, words) ->
            exits.addApplicationExitInfo(ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder().setReason(reason).setDescription("details").build())
            val text = checkNotNull(LogReport.describeLastExit(app))
            assertTrue(text, text.contains(words) && text.endsWith(": details"))
        }
    }

    @Test
    @Config(sdk = [26])
    fun olderAndroidHasNoExitReasons() = assertNull(LogReport.describeLastExit(app))

    @Test
    fun nothingListensByDefault() {
        Logs.sendTo()
        Logger("Test").e("nobody hears this")
        assertFalse(ShadowLog.getLogs().any { it.msg.contains("nobody hears this") })
    }
}
