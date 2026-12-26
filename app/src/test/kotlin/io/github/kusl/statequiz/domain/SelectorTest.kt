package io.github.kusl.statequiz.domain

import io.github.kusl.statequiz.DAY
import io.github.kusl.statequiz.START
import io.github.kusl.statequiz.city
import io.github.kusl.statequiz.state
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectorTest {
    private val places = List(20) { state(it) }

    private fun seen(place: String, liked: Boolean = false, at: Long = START) = SwipeStanding(place, if (liked) 0.6 else 0.4, 0, 0, at)

    @Test
    fun unseenPlacesComeFirstWhenNothingIsDue() {
        val seen = places.take(15).associate { it.id to seen(it.id) }
        repeat(100) {
            assertTrue(Selector.nextSwipe(places, seen, START + 1_000, Random(it)).id !in seen)
        }
    }

    @Test
    fun oldSwipesComeBackBeforeEverythingHasBeenSeen() {
        val seen = places.take(5).associate { it.id to seen(it.id) }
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
        val standings = MatchRanking.rank(votes, emptyList(), START + DAY).associateBy { it.place }
        val pool = List(600) { state(it) }
        val again = List(300) { Selector.nextMatch(pool, standings, Random(it)) }.count { (a, b) -> a.id in standings || b.id in standings }
        assertTrue("$again", again > 120)
    }

    @Test
    fun likedPlacesComeBackMoreOften() {
        val seen = places.associate { it.id to seen(it.id, liked = it.id < "AF") }
        val liked = List(300) { Selector.nextSwipe(places, seen, START, Random(it)).id }.count { it < "AF" }
        assertTrue("$liked", liked > 200)
    }

    @Test
    fun wellKnownCitiesAreDealtFirst() {
        val cities = List(1_000) { city(it, population = if (it < 10) 1_000_000L else 100L) }
        val famous = List(300) { Selector.nextSwipe(cities, emptyMap(), START, Random(it)) }.count { it.population > 100 }
        assertTrue("$famous", famous in 100..250)
    }

    @Test
    fun favoritesMeetEachOther() {
        val swipes = places.mapIndexed { index, place -> SwipeVote(io.github.kusl.statequiz.id(index), place.id, index < 4) }
        val standings = MatchRanking.rank(emptyList(), swipes, START + 100).associateBy { it.place }
        val pairs = List(400) { Selector.nextMatch(places, standings, Random(it)) }
        val between = pairs.count { (a, b) -> a.id <= "AD" && b.id <= "AD" }
        assertTrue("$between", between > 30)
    }

    @Test
    fun aPairIsAlwaysPossible() = repeat(50) {
        val (a, b) = Selector.nextMatch(places.take(2), emptyMap(), Random(it), setOf("AA", "AB"))
        assertEquals(setOf("AA", "AB"), setOf(a.id, b.id))
    }
}
