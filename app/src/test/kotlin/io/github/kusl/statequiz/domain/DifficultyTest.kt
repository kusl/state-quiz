package io.github.kusl.statequiz.domain

import io.github.kusl.statequiz.answer
import io.github.kusl.statequiz.city
import io.github.kusl.statequiz.state
import kotlin.math.pow
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DifficultyTest {
    private val fixed = Difficulty.entries - Difficulty.Adaptive

    @Test
    fun everyDifficultyStaysInsideItsBand() {
        val maker = QuestionMaker(List(51) { state(it, (500_000 * 1.09.pow(it)).toLong()) }, Topic.Population)
        fixed.forEach { difficulty ->
            repeat(300) {
                val question = maker.next(difficulty.band, emptyList(), Random(it))
                assertTrue("$difficulty ${question.separation}", question.separation in difficulty.band)
            }
        }
    }

    @Test
    fun bandsCoverTheWholeRangeWithoutOverlap() {
        val ordered = fixed.sortedBy { it.band.start }
        assertEquals(0.0, ordered.first().band.start, 0.0)
        assertEquals(1.0, ordered.last().band.endInclusive, 0.0)
        ordered.zipWithNext().forEach { (a, b) -> assertEquals(a.band.endInclusive, b.band.start, 0.0) }
        assertEquals(Difficulty.Easy, Difficulty.ofSeparation(0.5))
        assertEquals(Difficulty.Expert, Difficulty.ofSeparation(0.0799))
    }

    @Test
    fun aGiantIsNeverAnExpertMatchForASmallTownNearbyInRank() {
        val places = List(1_000) { city(it, population = 1_000L + it) } + city(1_000, population = 8_000_000)
        val maker = QuestionMaker(places, Topic.Population)
        repeat(3_000) {
            val question = maker.next(Difficulty.Expert.band, emptyList(), Random(it))
            assertFalse("c1000" in question.key)
        }
    }

    @Test
    fun tinyPoolsFallBackToTheClosestPair() {
        val maker = QuestionMaker(List(5) { state(it, 100L * 10.0.pow(it).toLong()) }, Topic.Population)
        val question = maker.next(Difficulty.Expert.band, emptyList(), Random(1))
        assertEquals(0.25, question.separation, 0.15)
    }

    @Test
    fun recentPairsAreSkippedUntilNothingElseIsLeft() {
        val maker = QuestionMaker(List(3) { state(it) }, Topic.Population)
        val recent = mutableListOf<Set<String>>()
        repeat(3) { recent += maker.next(0.0..1.0, recent, Random(it)).key }
        assertEquals(3, recent.toSet().size)
        assertTrue(maker.next(0.0..1.0, recent, Random(9)).key in recent)
    }

    @Test
    fun placesThatLookEqualAreNeverPaired() {
        val places = listOf(state(0, 1_000_000), state(1, 1_000_000), state(2, 3_000_000))
        val maker = QuestionMaker(places, Topic.Population)
        repeat(50) { assertTrue("AC" in maker.next(0.0..1.0, emptyList(), Random(it)).key) }
        assertFalse(QuestionMaker(places.take(2), Topic.Population).isPlayable)
        assertFalse(QuestionMaker(emptyList(), Topic.Population).isPlayable)
    }

    @Test
    fun placesWithoutAValueAreLeftOut() {
        val maker = QuestionMaker(List(4) { state(it) } + state(4).copy(civics = null), Topic.Admission)
        repeat(100) { assertFalse("AE" in maker.next(0.0..1.0, emptyList(), Random(it)).key) }
    }

    @Test
    fun adaptiveRisesSlowlyFallsFastAndTightensTheGap() {
        val start = AdaptiveLevel.Start
        val up = start.after(true)
        val down = start.after(false)
        assertEquals(3 * (up.value - start.value), start.value - down.value, 1e-9)
        assertTrue(up.target < start.target)
        assertEquals(1, AdaptiveLevel(0.0).step)
        assertEquals(AdaptiveLevel.STEPS, AdaptiveLevel(1.0).step)
    }

    @Test
    fun adaptiveLevelReplaysOnlyItsOwnAnswers() {
        val answers = List(5) { answer(it, difficulty = Difficulty.Adaptive) } +
            List(5) { answer(10 + it, difficulty = Difficulty.Easy) }
        assertEquals(AdaptiveLevel.Start.value + 0.2, AdaptiveLevel.replay(answers, cities = false).value, 1e-9)
        assertEquals(AdaptiveLevel.Start, AdaptiveLevel.replay(answers, cities = true))
        assertNotEquals(AdaptiveLevel.Start, AdaptiveLevel.replay(answers, cities = false))
    }
}
