package io.github.kusl.statequiz.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

data class Rating(val rating: Double = 1500.0, val deviation: Double = MAX_DEVIATION, val volatility: Double = 0.06) {
    companion object {
        const val MAX_DEVIATION = 350.0
    }
}

data class GameResult(val opponent: Rating, val score: Double)

object Glicko2 {
    private const val SCALE = 173.7178
    private const val BASE = 1500.0
    private const val TAU = 0.5
    private const val TOLERANCE = 1e-6

    fun update(player: Rating, games: List<GameResult>, elapsedPeriods: Double = 1.0): Rating {
        if (games.isEmpty()) return age(player, elapsedPeriods)
        val mu = (player.rating - BASE) / SCALE
        val phi = player.deviation / SCALE
        var information = 0.0
        var surprise = 0.0
        games.forEach { game ->
            val g = damping(game.opponent.deviation / SCALE)
            val expected = expected(mu, (game.opponent.rating - BASE) / SCALE, g)
            information += g * g * expected * (1 - expected)
            surprise += g * (game.score - expected)
        }
        val variance = 1 / information
        val volatility = volatility(phi, player.volatility, variance, variance * surprise)
        val widened = sqrt(phi * phi + volatility * volatility * elapsedPeriods)
        val newPhi = 1 / sqrt(1 / (widened * widened) + information)
        val newMu = mu + newPhi * newPhi * surprise
        return Rating(newMu * SCALE + BASE, (newPhi * SCALE).coerceAtMost(Rating.MAX_DEVIATION), volatility)
    }

    fun age(player: Rating, periods: Double): Rating {
        val phi = player.deviation / SCALE
        val widened = sqrt(phi * phi + player.volatility * player.volatility * periods)
        return player.copy(deviation = (widened * SCALE).coerceAtMost(Rating.MAX_DEVIATION))
    }

    fun information(player: Rating, opponent: Rating): Double {
        val spread = sqrt(player.deviation * player.deviation + opponent.deviation * opponent.deviation) / SCALE
        val g = damping(spread)
        val expected = expected((player.rating - BASE) / SCALE, (opponent.rating - BASE) / SCALE, g)
        return expected * (1 - expected) * (player.deviation * player.deviation + opponent.deviation * opponent.deviation)
    }

    private fun damping(phi: Double) = 1 / sqrt(1 + 3 * phi * phi / (PI * PI))

    private fun expected(mu: Double, opponent: Double, g: Double) = 1 / (1 + exp(-g * (mu - opponent)))

    private fun volatility(phi: Double, sigma: Double, variance: Double, delta: Double): Double {
        val a = ln(sigma * sigma)
        fun f(x: Double): Double {
            val e = exp(x)
            val total = phi * phi + variance + e
            return e * (delta * delta - total) / (2 * total * total) - (x - a) / (TAU * TAU)
        }
        var low = a
        var high = if (delta * delta > phi * phi + variance) {
            ln(delta * delta - phi * phi - variance)
        } else {
            generateSequence(1) { it + 1 }.map { a - it * TAU }.first { f(it) >= 0 }
        }
        var fLow = f(low)
        var fHigh = f(high)
        while (abs(high - low) > TOLERANCE) {
            val next = low + (low - high) * fLow / (fHigh - fLow)
            val fNext = f(next)
            if (fNext * fHigh <= 0) {
                low = high
                fLow = fHigh
            } else {
                fLow /= 2
            }
            high = next
            fHigh = fNext
        }
        return exp(low / 2)
    }
}

data class MatchStanding(val place: String, val rating: Rating, val wins: Int, val losses: Int) {
    val score: Double get() = (rating.rating - 1500) * (1 - (rating.deviation / Rating.MAX_DEVIATION).pow(2))
    val played: Int get() = wins + losses
}

object MatchRanking {
    private const val DAY_MILLIS = 86_400_000.0
    private val Average = Rating(deviation = 0.0)

    private class Record(var last: Long, var rating: Rating = Rating(), var wins: Int = 0, var losses: Int = 0) {
        fun play(opponent: Rating, score: Double, at: Long) {
            rating = Glicko2.update(ratingAt(at), listOf(GameResult(opponent, score)), elapsedPeriods = 0.0)
            last = at
        }

        fun ratingAt(at: Long): Rating = Glicko2.age(rating, (at - last).coerceAtLeast(0) / DAY_MILLIS)
    }

    fun rank(matches: List<MatchVote>, swipes: List<SwipeVote>, now: Long): List<MatchStanding> {
        val records = HashMap<String, Record>()
        val latest = swipes.groupBy { it.place }.values.map { own -> own.maxBy { it.id } }
        (matches + latest).sortedBy { it.id }.forEach { vote ->
            fun record(place: String) = records.getOrPut(place) { Record(vote.at) }
            when (vote) {
                is MatchVote -> {
                    val winner = record(vote.winner)
                    val loser = record(vote.loser)
                    val winnerBefore = winner.ratingAt(vote.at)
                    winner.play(loser.ratingAt(vote.at), 1.0, vote.at)
                    loser.play(winnerBefore, 0.0, vote.at)
                    winner.wins++
                    loser.losses++
                }
                is SwipeVote -> record(vote.place).play(Average, if (vote.liked) 1.0 else 0.0, vote.at)
                is QuizAnswer -> Unit
            }
        }
        return records
            .map { (place, record) -> MatchStanding(place, record.ratingAt(now), record.wins, record.losses) }
            .sortedWith(compareByDescending<MatchStanding> { it.score }.thenByDescending { it.wins }.thenBy { it.place })
    }
}
