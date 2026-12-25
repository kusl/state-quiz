package io.github.kusl.statequiz.domain

import io.github.kusl.statequiz.answer
import io.github.kusl.statequiz.id
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonBackupTest {
    private val context = ContextSnapshot(
        LocationReading(CaptureStatus.Captured, 29.32, -103.61, accuracyMeters = 4.0, fixedAt = utcText(1_790_000_000_000), provider = "gps"),
        listOf(SensorReading(SensorKind.Light, CaptureStatus.Captured, listOf(120.0), 3), SensorReading(SensorKind.Pressure, CaptureStatus.Unavailable)),
        BatteryReading(CaptureStatus.Captured, 80, true),
    )
    private val backup = Backup(
        id(99),
        "1.2.3",
        listOf(
            Recorded(answer(1), context),
            Recorded(answer(2, correct = false, difficulty = Difficulty.Adaptive, pool = Pool.inState("TX"))),
            Recorded(SwipeVote(id(3), "TX", true), context),
            Recorded(MatchVote(id(4), "TX", "NM")),
        ),
    )

    @Test
    fun everythingSurvivesARoundTrip() {
        assertEquals(backup, JsonBackup.decode(JsonBackup.encode(backup)))
    }

    @Test
    fun everyTimestampIsUtcWithMilliseconds() {
        val text = JsonBackup.encode(backup)
        val times = Regex("\"(?:at|exportedAt|fixedAt)\": \"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.toList()
        assertEquals(7, times.size)
        assertTrue(times.all { Regex("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d\\.\\d{3}Z").matches(it) })
    }

    @Test
    fun fileNamesHaveOneExtensionAndSortByTime() {
        assertEquals("state-quiz-2026-12-24-20-15-30.json", BackupFormat.fileName(1_798_143_330_000, "json"))
    }

    @Test
    fun damagedForeignAndNewerFilesAreRejected() {
        val good = JsonBackup.encode(backup)
        val bad = listOf(
            "",
            "[]",
            "{}",
            good.dropLast(20),
            good.replace("state-quiz-backup", "other"),
            good.replace("\"formatVersion\": 1", "\"formatVersion\": 2"),
            good.replace("\"isCorrect\": true", "\"isCorrect\": false"),
            good.replace("\"pool\": \"places:states\"", "\"pool\": \"places:mars\""),
            good.replace(id(3).toString(), "00000000-0000-4000-8000-000000000000"),
            good.replace("\"at\": \"${utcText(id(4).timestampMillis)}\"", "\"at\": \"2020-01-01T00:00:00.000Z\""),
            good.replace("\"latitude\": 29.32", "\"latitude\": 129.32"),
        )
        bad.forEachIndexed { index, text -> assertThrows("case $index", BackupException::class.java) { JsonBackup.decode(text) } }
    }
}
