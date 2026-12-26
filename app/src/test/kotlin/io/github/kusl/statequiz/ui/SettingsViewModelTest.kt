package io.github.kusl.statequiz.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kusl.statequiz.FakeHistory
import io.github.kusl.statequiz.FakeSettings
import io.github.kusl.statequiz.R
import io.github.kusl.statequiz.answer
import io.github.kusl.statequiz.data.BackupFiles
import io.github.kusl.statequiz.data.BackupKind
import io.github.kusl.statequiz.data.capture.SnapshotCapturer
import io.github.kusl.statequiz.domain.BackupException
import io.github.kusl.statequiz.domain.BackupProblem
import io.github.kusl.statequiz.domain.CaptureStatus
import io.github.kusl.statequiz.domain.Difficulty
import io.github.kusl.statequiz.domain.History
import io.github.kusl.statequiz.domain.ThemeMode
import io.github.kusl.statequiz.domain.Topic
import io.github.kusl.statequiz.domain.UnitSystem
import io.github.kusl.statequiz.forgetFileProviderFolders
import io.github.kusl.statequiz.ui.settings.Outcome
import io.github.kusl.statequiz.ui.settings.SettingsViewModel
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SettingsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val history = FakeHistory(History(answers = listOf(answer(1), answer(2))))
    private val settings = FakeSettings()
    private val viewModel by lazy { SettingsViewModel(settings, history, BackupFiles(app, dispatcher), SnapshotCapturer(app)) }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        forgetFileProviderFolders()
    }

    @Test
    fun aSavedBackupCanBeOpenedAgain() = runTest(dispatcher) {
        BackupKind.entries.forEach { kind ->
            val uri = Uri.parse("content://test/${viewModel.suggestedName(kind)}")
            val saved = ByteArrayOutputStream()
            shadowOf(app.contentResolver).registerOutputStream(uri, saved)
            viewModel.save(uri, kind)
            assertEquals(Outcome.Saved, viewModel.outcomes.first())
            shadowOf(app.contentResolver).registerInputStream(uri, saved.toByteArray().inputStream())
            viewModel.open(uri)
            assertEquals(2, checkNotNull(viewModel.import.value).backup.events.size)
            viewModel.cancelImport()
            assertNull(viewModel.import.value)
        }
    }

    @Test
    fun sharingGivesAReadableFile() = runTest(dispatcher) {
        viewModel.share(BackupKind.Json)
        val shared = viewModel.outcomes.first() as Outcome.Share
        val text = checkNotNull(app.contentResolver.openInputStream(shared.uri)).use { it.reader().readText() }
        assertTrue(text.contains("state-quiz-backup"))
        assertFalse(viewModel.busy.value)
    }

    @Test
    fun failuresAreReported() = runTest(dispatcher) {
        val uri = Uri.parse("content://test/other.txt")
        shadowOf(app.contentResolver).registerInputStream(uri, "hello".byteInputStream())
        viewModel.open(uri)
        assertEquals(R.string.backup_foreign, (viewModel.outcomes.first() as Outcome.Failed).cause.backupMessage)
        viewModel.pick { throw ActivityNotFoundException() }
        assertEquals(R.string.backup_failed, (viewModel.outcomes.first() as Outcome.Failed).cause.backupMessage)
        assertFalse(viewModel.busy.value)
    }

    @Test
    fun importingErasingAndChangingWork() = runTest(dispatcher) {
        val uri = Uri.parse("content://test/backup.db")
        val saved = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(uri, saved)
        viewModel.save(uri, BackupKind.Sqlite)
        viewModel.outcomes.first()
        viewModel.erase()
        assertEquals(Outcome.Erased, viewModel.outcomes.first())
        assertEquals(0, history.current.size)
        shadowOf(app.contentResolver).registerInputStream(uri, saved.toByteArray().inputStream())
        viewModel.open(uri)
        assertNotNull(viewModel.import.value)
        viewModel.confirmImport()
        assertTrue(viewModel.outcomes.first() is Outcome.Imported)
        assertEquals(2, history.current.size)
        viewModel.change { it.copy(theme = ThemeMode.Day) }
        assertEquals(ThemeMode.Day, settings.settings.value.theme)
    }

    @Test
    fun everyChoiceHasItsOwnName() {
        fun <T> distinct(values: List<T>, name: (T) -> Int) = assertEquals(values.size, values.map(name).toSet().size)
        distinct(Topic.entries) { it.title }
        distinct(Topic.entries) { it.question }
        distinct(Difficulty.entries) { it.title }
        distinct(Difficulty.entries) { it.summary }
        distinct(ThemeMode.entries) { it.title }
        distinct(UnitSystem.entries) { it.title }
        distinct(CaptureStatus.entries) { it.title }
        distinct(BackupProblem.entries) { BackupException(it).backupMessage }
    }
}
