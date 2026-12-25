package io.github.kusl.statequiz.domain

import io.github.kusl.statequiz.DAY
import io.github.kusl.statequiz.START
import io.github.kusl.statequiz.id
import org.junit.Assert.assertEquals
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
        val fresh = MatchRanking.rank(votes, START + 1_000)
        val stale = MatchRanking.rank(votes, START + 2_000 * DAY)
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
        val order = MatchRanking.rank(proven + lucky, START + 100).map { it.place }
        assertEquals("AA", order.first())
        assertTrue(order.indexOf("ZZ") > 0)
    }

    @Test
    fun matchOrderDoesNotDependOnInputOrder() {
        val votes = List(40) { MatchVote(id(it), "P${it % 5}", "P${(it % 5 + 1 + it % 3) % 5}") }.filter { it.winner != it.loser }
        assertEquals(MatchRanking.rank(votes, START + 100), MatchRanking.rank(votes.shuffled(), START + 100))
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
}
