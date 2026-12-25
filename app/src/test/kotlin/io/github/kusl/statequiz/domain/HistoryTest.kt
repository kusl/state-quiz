package io.github.kusl.statequiz.domain

import io.github.kusl.statequiz.answer
import io.github.kusl.statequiz.id
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTest {
    @Test
    fun scoreFollowsTheAnswers() {
        val answers = listOf(
            answer(1),
            answer(2, difficulty = Difficulty.Hard),
            answer(3, correct = false),
            answer(4, difficulty = Difficulty.Adaptive, separation = 0.05),
        )
        assertEquals(Score(points = 9, streak = 1, bestStreak = 2, correct = 3, answered = 4), Score.replay(answers))
        assertEquals(0.75, Score.replay(answers).accuracy, 0.0)
        assertEquals(0.0, Score().accuracy, 0.0)
    }

    @Test
    fun milestones() {
        assertEquals(listOf(3, 5, 10, 20), (0..25).filter(Score::isMilestone))
    }

    @Test
    fun eventsRejectImpossibleValues() {
        assertThrows(IllegalArgumentException::class.java) { answer(1).copy(chosen = "ZZ") }
        assertThrows(IllegalArgumentException::class.java) { answer(1).copy(second = "AA") }
        assertThrows(IllegalArgumentException::class.java) { answer(1).copy(separation = Double.NaN) }
        assertThrows(IllegalArgumentException::class.java) { MatchVote(id(1), "AA", "AA") }
    }

    @Test
    fun readingsHaveValuesOnlyWhenCaptured() {
        assertThrows(IllegalArgumentException::class.java) { LocationReading(CaptureStatus.Timeout, latitude = 0.0) }
        assertThrows(IllegalArgumentException::class.java) { LocationReading(CaptureStatus.Captured, latitude = 91.0, longitude = 0.0) }
        assertThrows(IllegalArgumentException::class.java) { SensorReading(SensorKind.Light, CaptureStatus.Captured) }
        assertThrows(IllegalArgumentException::class.java) { SensorReading(SensorKind.Light, CaptureStatus.Captured, listOf(Double.NaN)) }
        assertThrows(IllegalArgumentException::class.java) { BatteryReading(CaptureStatus.Unavailable, percent = 0) }
    }

    @Test
    fun poolsRoundTripThroughTheirIds() {
        val pools = Pool.jurisdictionPools + Pool.cityPools + Pool.inState("TX")
        pools.forEach { assertEquals(it, Pool.parse(it.id)) }
        listOf("", "cities:in-", "cities:in-texas", "cities:top-7", "places:mars").forEach { assertEquals(null, Pool.parse(it)) }
        assertTrue(Pool.Capitals.isCities)
        assertFalse(Pool.Territories.isCities)
        assertEquals("TX", Pool.inState("TX").stateCode)
        assertEquals(100, Pool.top(100).topCount)
    }
}
