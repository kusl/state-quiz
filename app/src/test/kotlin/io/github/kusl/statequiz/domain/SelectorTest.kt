package io.github.kusl.statequiz.domain

import io.github.kusl.statequiz.DAY
import io.github.kusl.statequiz.START
import io.github.kusl.statequiz.state
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectorTest {
    private val places = List(20) { state(it) }

    @Test
    fun unseenPlacesComeFirstWhenNothingIsDue() {
        val seen = places.take(15).associate { it.id to START }
        repeat(100) {
            assertTrue(Selector.nextSwipe(places, seen, START + 1_000, Random(it)).id !in seen)
        }
    }

    @Test
    fun oldSwipesComeBackBeforeEverythingHasBeenSeen() {
        val seen = places.take(5).associate { it.id to START }
        val next = List(300) { Selector.nextSwipe(places, seen, START + 5 * DAY, Random(it)).id }
        val returning = next.count { it in seen }
        assertTrue("$returning", returning in 60..120)
    }

    @Test
    fun aSwipeNeverRepeatsBackToBack() {
        repeat(100) { assertNotEquals("AA", Selector.nextSwipe(places.take(2), emptyMap(), START, Random(it), setOf("AA")).id) }
    }

    @Test
    fun matchesAreDistinctAndDoNotRepeat() {
        var previous: Set<String>? = null
        repeat(300) {
            val (a, b) = Selector.nextMatch(places, emptyMap(), Random(it), previous)
            val pair = setOf(a.id, b.id)
            assertEquals(2, pair.size)
            assertNotEquals(previous, pair)
            previous = pair
        }
    }

    @Test
    fun ratedPlacesMeetAgainInAHugePool() {
        val votes = List(10) { MatchVote(io.github.kusl.statequiz.id(it), "AA", "A${'B' + it}") }
        val standings = MatchRanking.rank(votes, START + DAY).associateBy { it.place }
        val pool = List(600) { state(it) }
        val again = List(300) { Selector.nextMatch(pool, standings, Random(it)) }.count { (a, b) -> a.id in standings || b.id in standings }
        assertTrue("$again", again > 120)
    }
}
