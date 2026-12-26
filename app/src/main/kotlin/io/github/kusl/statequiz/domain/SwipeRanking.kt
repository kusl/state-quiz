package io.github.kusl.statequiz.domain

import kotlin.math.pow
import kotlin.math.roundToInt

data class SwipeStanding(val place: String, val score: Double, val likes: Int, val passes: Int, val lastSeen: Long, val strength: Int = 0) {
    val percent: Int get() = (score * 100).roundToInt()
    val liked: Boolean get() = score > 0.5

    fun tiesWith(other: SwipeStanding): Boolean = percent == other.percent && strength == other.strength && likes == other.likes
}

object SwipeRanking {
    const val HALF_LIFE_DAYS = 7.0
    private const val PRIOR = 2.0
    private const val DAY_MILLIS = 86_400_000.0
    private const val STRENGTH_STEP = 10.0

    private val Order = compareByDescending<SwipeStanding> { it.percent }
        .thenByDescending { it.strength }
        .thenByDescending { it.likes }
        .thenByDescending { it.lastSeen }
        .thenBy { it.place }

    fun rank(votes: List<SwipeVote>, now: Long, matches: Map<String, MatchStanding> = emptyMap()): List<SwipeStanding> = votes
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
                strength = matches[place]?.let { (it.score / STRENGTH_STEP).roundToInt() } ?: 0,
            )
        }
        .sortedWith(Order)

    private fun weight(at: Long, now: Long): Double = 2.0.pow(-((now - at).coerceAtLeast(0) / DAY_MILLIS) / HALF_LIFE_DAYS)
}
