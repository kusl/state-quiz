package io.github.kusl.statequiz.domain

import kotlin.math.pow

data class SwipeStanding(val place: String, val score: Double, val likes: Int, val passes: Int, val lastSeen: Long)

object SwipeRanking {
    const val HALF_LIFE_DAYS = 7.0
    private const val PRIOR = 2.0
    private const val DAY_MILLIS = 86_400_000.0

    fun rank(votes: List<SwipeVote>, now: Long): List<SwipeStanding> = votes
        .groupBy { it.place }
        .map { (place, own) ->
            val liked = own.filter { it.liked }.sumOf { weight(it.at, now) }
            val passed = own.filterNot { it.liked }.sumOf { weight(it.at, now) }
            SwipeStanding(
                place = place,
                score = (liked + PRIOR) / (liked + passed + 2 * PRIOR),
                likes = own.count { it.liked },
                passes = own.count { !it.liked },
                lastSeen = own.maxOf { it.at },
            )
        }
        .sortedWith(compareByDescending<SwipeStanding> { it.score }.thenByDescending { it.likes }.thenBy { it.place })

    private fun weight(at: Long, now: Long): Double = 2.0.pow(-((now - at).coerceAtLeast(0) / DAY_MILLIS) / HALF_LIFE_DAYS)
}
