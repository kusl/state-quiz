package io.github.kusl.statequiz.domain

import io.github.kusl.statequiz.DAY
import io.github.kusl.statequiz.START
import io.github.kusl.statequiz.id
import io.github.kusl.statequiz.state
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RankingTest {
    private fun swipe(index: Int, place: String, liked: Boolean, at: Long = START) = SwipeVote(id(index, at), place, liked)

    @Test
    fun glicko2MatchesThePublishedExample() {
        val result = Glicko2.update(
            Rating(1500.0, 200.0, 0.06),
            listOf(
                GameResult(Rating(1400.0, 30.0), 1.0),
                GameResult(Rating(1550.0, 100.0), 0.0),
                GameResult(Rating(1700.0, 300.0), 0.0),
            ),
        )
        assertEquals(1464.06, result.rating, 0.01)
        assertEquals(151.52, result.deviation, 0.01)
        assertEquals(0.05999, result.volatility, 0.00001)
    }

    @Test
    fun uncertaintyShrinksWithGamesAndGrowsWithTime() {
        val votes = List(30) { MatchVote(id(it), "AA", if (it % 2 == 0) "AB" else "AC") }
        val fresh = MatchRanking.rank(votes, emptyList(), START + 1_000)
        val stale = MatchRanking.rank(votes, emptyList(), START + 2_000 * DAY)
        assertEquals("AA", fresh.first().place)
        assertTrue(fresh.first().rating.deviation < 200)
        assertTrue(stale.first().rating.deviation > fresh.first().rating.deviation)
        assertTrue(stale.all { it.rating.deviation <= Rating.MAX_DEVIATION })
        assertEquals(30, fresh.first().wins)
        assertEquals(30, fresh.first().played)
    }

    @Test
    fun oneLuckyWinDoesNotBeatALongRecord() {
        val proven = List(20) { MatchVote(id(it), "AA", "B$it") }
        val lucky = MatchVote(id(50), "ZZ", "YY")
        val order = MatchRanking.rank(proven + lucky, emptyList(), START + 100).map { it.place }
        assertEquals("AA", order.first())
        assertTrue(order.indexOf("ZZ") > 0)
    }

    @Test
    fun matchOrderDoesNotDependOnInputOrder() {
        val votes = List(40) { MatchVote(id(it), "P${it % 5}", "P${(it % 5 + 1 + it % 3) % 5}") }.filter { it.winner != it.loser }
        assertEquals(MatchRanking.rank(votes, emptyList(), START + 100), MatchRanking.rank(votes.shuffled(), emptyList(), START + 100))
    }

    @Test
    fun aRecentPassOutweighsAnOlderLike() {
        val votes = listOf(swipe(1, "ME", true), swipe(2, "ME", false, START + 5 * DAY))
        assertTrue(SwipeRanking.rank(votes, START + 5 * DAY).single().score < 0.5)
    }

    @Test
    fun manyLikesBeatOneLike() {
        val votes = List(12) { swipe(it, "AA", true) } + swipe(20, "AA", false) + swipe(21, "AB", true)
        val ranked = SwipeRanking.rank(votes, START)
        assertEquals(listOf("AA", "AB"), ranked.map { it.place })
        assertEquals(12, ranked.first().likes)
        assertEquals(1, ranked.first().passes)
    }

    @Test
    fun likesHalveInAWeekAndFutureVotesCountOnce() {
        val vote = listOf(swipe(1, "AA", true))
        assertEquals(3.0 / 5, SwipeRanking.rank(vote, START).single().score, 1e-9)
        assertEquals(2.5 / 4.5, SwipeRanking.rank(vote, START + 7 * DAY).single().score, 1e-9)
        assertEquals(3.0 / 5, SwipeRanking.rank(vote, START - 7 * DAY).single().score, 1e-9)
    }

    @Test
    fun theLatestSwipeCountsAsOneMatchAgainstAnAveragePlace() {
        val swipes = listOf(swipe(1, "AA", false), swipe(2, "AA", true), swipe(3, "AB", false))
        val standings = MatchRanking.rank(emptyList(), swipes, START + 100)
        assertEquals(listOf("AA", "AB"), standings.map { it.place })
        assertEquals(1500.0, standings.map { it.rating.rating }.average(), 0.5)
        assertEquals(0, standings.sumOf { it.played })
        assertEquals(standings.first().rating.rating, MatchRanking.rank(emptyList(), swipes.takeLast(2), START + 100).first().rating.rating, 0.5)
    }

    @Test
    fun winsBreakTiesBetweenPlacesLikedOnce() {
        val swipes = listOf("AA", "AB", "AC").mapIndexed { index, place -> swipe(index, place, true) }
        val untouched = SwipeRanking.rank(swipes, START + 100)
        assertTrue(untouched.all { it.tiesWith(untouched.first()) })
        val matches = listOf(MatchVote(id(10), "AC", "AB"))
        val standings = MatchRanking.rank(matches, swipes, START + 100).associateBy { it.place }
        val ranked = SwipeRanking.rank(swipes, START + 100, standings)
        assertEquals(listOf("AC", "AA", "AB"), ranked.map { it.place })
        assertFalse(ranked[0].tiesWith(ranked[1]))
    }

    @Test
    fun aFewSwipesAndMatchesFindTheFavorites() {
        val places = List(56) { state(it) }
        val quality = List(40) { seed ->
            val random = Random(seed)
            val taste = places.associate { it.id to 250 * gaussian(random) }
            fun prefers(gap: Double) = random.nextDouble() < 1 / (1 + 10.0.pow(-gap / 400))
            val swipes = places.mapIndexed { index, place -> swipe(index, place.id, prefers(taste.getValue(place.id))) }
            var matches = emptyList<MatchVote>()
            repeat(30) {
                val standings = MatchRanking.rank(matches, swipes, START + 1_000).associateBy { it.place }
                val (a, b) = Selector.nextMatch(places, standings, random)
                val first = prefers(taste.getValue(a.id) - taste.getValue(b.id))
                matches = matches + MatchVote(id(100 + it), if (first) a.id else b.id, if (first) b.id else a.id)
            }
            val top = MatchRanking.rank(matches, swipes, START + 1_000).filter { it.played > 0 }.take(5)
            top.map { taste.getValue(it.place) / 250 }.average()
        }.average()
        assertTrue("The top five are $quality deviations above average", quality > 0.9)
    }

    private fun gaussian(random: Random) = sqrt(-2 * ln(1 - random.nextDouble())) * cos(2 * PI * random.nextDouble())
}
