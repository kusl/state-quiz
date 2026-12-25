package io.github.kusl.statequiz.data

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kusl.statequiz.answer
import io.github.kusl.statequiz.data.history.HistoryDatabase
import io.github.kusl.statequiz.data.history.RoomHistoryRepository
import io.github.kusl.statequiz.data.history.SqliteBackup
import io.github.kusl.statequiz.domain.Backup
import io.github.kusl.statequiz.domain.BackupException
import io.github.kusl.statequiz.domain.BackupProblem
import io.github.kusl.statequiz.domain.BatteryReading
import io.github.kusl.statequiz.domain.CaptureStatus
import io.github.kusl.statequiz.domain.ContextSnapshot
import io.github.kusl.statequiz.domain.JsonBackup
import io.github.kusl.statequiz.domain.LocationReading
import io.github.kusl.statequiz.domain.MatchVote
import io.github.kusl.statequiz.domain.Recorded
import io.github.kusl.statequiz.domain.SensorKind
import io.github.kusl.statequiz.domain.SensorReading
import io.github.kusl.statequiz.domain.SwipeVote
import io.github.kusl.statequiz.domain.Uuid7Generator
import io.github.kusl.statequiz.id
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryStorageTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val snapshot = ContextSnapshot(
        LocationReading(CaptureStatus.Captured, 38.9, -77.0, accuracyMeters = 5.0, fixedAt = "2026-12-25T00:00:00.000Z", provider = "gps"),
        listOf(SensorReading(SensorKind.Light, CaptureStatus.Captured, listOf(12.5), 3)),
        BatteryReading(CaptureStatus.Captured, 80, true),
    )
    private val events = listOf(
        Recorded(answer(1), snapshot),
        Recorded(answer(2, correct = false)),
        Recorded(SwipeVote(id(3), "AA", true), snapshot),
        Recorded(MatchVote(id(4), "AA", "AB")),
    )
    private val backup = Backup(id(9), "test", events)
    private val database = Room.inMemoryDatabaseBuilder<HistoryDatabase>(app).setDriver(AndroidSQLiteDriver()).build()

    private fun repository(context: ContextSnapshot? = null) =
        RoomHistoryRepository(database.historyDao(), Uuid7Generator(System::currentTimeMillis, Random::nextLong), "test", scope) { context }

    @After
    fun close() {
        scope.cancel()
        database.close()
    }

    @Test
    fun recordsWithContextAndReloads() = runBlocking {
        val repository = repository(snapshot)
        repository.history.filterNotNull().first()
        repository.record(events[0].event)
        repository.record(events[2].event)
        assertEquals(listOf(events[0], events[2]), repository.export().events)
        assertEquals(repository.history.value, repository(null).history.filterNotNull().first())
        assertNull(repository.failure.value)
    }

    @Test
    fun importsOnlyWhatIsMissing() = runBlocking {
        val repository = repository()
        repository.history.filterNotNull().first()
        repository.record(events[1].event)
        val preview = repository.preview(backup)
        assertEquals(1, preview.known)
        assertEquals(3, preview.fresh.total)
        repository.merge(backup)
        repository.merge(backup)
        assertEquals(4, repository.history.value?.size)
        assertEquals(events.toSet(), repository.export().events.toSet())
        repository.clear()
        assertEquals(0, repository.export().events.size)
    }

    @Test
    fun bothBackupFormatsRoundTrip() = runBlocking {
        val files = BackupFiles(app)
        val json = JsonBackup.encode(backup).toByteArray()
        assertEquals(backup, files.load(json.inputStream()))

        val database = File(app.cacheDir, "round.db")
        SqliteBackup.write(database, backup)
        assertEquals(backup, files.load(database.inputStream()))
    }

    @Test
    fun rejectsForeignAndDamagedFiles() {
        val files = BackupFiles(app)
        fun problem(content: ByteArray) = assertThrows(BackupException::class.java) { files.load(content.inputStream()) }.problem
        assertEquals(BackupProblem.NotABackup, problem("{}".toByteArray()))
        assertEquals(BackupProblem.NotABackup, problem("hello".toByteArray()))
        val json = JsonBackup.encode(backup)
        assertEquals(BackupProblem.Damaged, problem(json.take(json.length / 2).toByteArray()))

        val database = File(app.cacheDir, "broken.db")
        SqliteBackup.write(database, backup)
        val content = database.readBytes()
        assertEquals(BackupProblem.Damaged, problem(content.copyOf(content.size / 2)))
    }
}
