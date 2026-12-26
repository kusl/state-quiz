package io.github.kusl.statequiz.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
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
import io.github.kusl.statequiz.logging.Logger
import io.github.kusl.statequiz.logging.Logs
import java.io.File
import java.io.InputStream
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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

    @Test
    fun undoRemovesAnEventThatIsStillBeingSaved() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val repository = RoomHistoryRepository(database.historyDao(), Uuid7Generator(System::currentTimeMillis, Random::nextLong), "test", scope) {
            release.await()
            snapshot
        }
        repository.history.filterNotNull().first()
        repository.record(events[2].event)
        repository.retract(events[2].event)
        assertEquals(0, repository.history.value?.size)
        assertEquals(0, repository.export().events.size)
        repository.merge(backup)
        events.forEach { repository.retract(it.event) }
        assertEquals(0, repository.export().events.size)
        assertNull(repository.failure.value)
    }

    @Test
    fun aFailedCaptureStillSavesTheEvent() = runBlocking {
        val repository = RoomHistoryRepository(database.historyDao(), Uuid7Generator(System::currentTimeMillis, Random::nextLong), "test", scope) {
            error("no sensors")
        }
        repository.history.filterNotNull().first()
        repository.record(events[1].event)
        assertEquals(listOf(events[1]), repository.export().events)
        assertNull(repository.failure.value)
    }

    @Test
    fun aBrokenDatabaseIsReportedAndCanBeOpenedAgain() = runBlocking {
        val file = app.getDatabasePath("history.db").apply { resolve("blocker").mkdirs() }
        val broken = Room.databaseBuilder<HistoryDatabase>(app, "history.db").setDriver(AndroidSQLiteDriver()).build()
        val repository = RoomHistoryRepository(broken.historyDao(), Uuid7Generator(System::currentTimeMillis, Random::nextLong), "test", scope) { null }
        repository.failure.filterNotNull().first()
        file.deleteRecursively()
        repository.load()
        assertEquals(0, repository.history.filterNotNull().first().size)
        assertNull(repository.failure.value)
        broken.close()
    }

    @Test
    fun filesThatCannotBeBackupsAreRejectedWithoutReadingThemWhole() {
        val files = BackupFiles(app)
        fun problem(input: InputStream) = assertThrows(BackupException::class.java) { files.load(input) }.problem
        assertEquals(BackupProblem.NotABackup, problem(ByteArray(1_000_000) { 1 }.inputStream()))
        assertEquals(BackupProblem.NotABackup, problem(ByteArray(0).inputStream()))
        val endless = object : InputStream() {
            override fun read() = 1

            override fun read(target: ByteArray, offset: Int, length: Int) = length
        }
        assertEquals(BackupProblem.TooLarge, problem(endless))
        assertEquals(backup, files.load(("\uFEFF\n" + JsonBackup.encode(backup)).byteInputStream()))
        assertTrue(app.cacheDir.listFiles().orEmpty().none { it.name.startsWith("import") })
    }

    @Test
    fun logsNeverHoldChoicesOrReadings() = runBlocking {
        val log = StringBuffer()
        Logs.sendTo({ _, _, message, error -> log.append(message).append(error?.stackTraceToString().orEmpty()).append('\n') })
        val repository = repository(snapshot)
        repository.history.filterNotNull().first()
        events.forEach { repository.record(it.event) }
        repository.export()
        val json = JsonBackup.encode(backup)
        listOf(json.replace("38.9", "\"38.9x\""), json.replace("\"liked\": true", "\"liked\": 38.9")).forEach { damaged ->
            val error = assertThrows(BackupException::class.java) { BackupFiles(app).load(damaged.byteInputStream()) }
            assertEquals(BackupProblem.Damaged, error.problem)
            Logger("Test").e("Import failed", error)
        }
        val file = File(app.cacheDir, "context.db")
        SqliteBackup.write(file, backup)
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL("UPDATE swipes SET context = replace(context, '38.9', '\"38.9x\"')")
        }
        Logger("Test").e("Import failed", assertThrows(BackupException::class.java) { BackupFiles(app).load(file.inputStream()) })
        Logs.sendTo()
        assertTrue(log.contains("Saved SwipeVote"))
        assertTrue(log.toString(), log.contains("Unreadable JSON at $.location.latitude") || log.contains("Unreadable JSON at $.latitude"))
        listOf("38.9", "12.5", "liked=", "winner").forEach { assertFalse("$it is in the log:\n$log", log.contains(it)) }
    }
}
