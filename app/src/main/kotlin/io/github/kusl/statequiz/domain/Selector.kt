package io.github.kusl.statequiz.domain

import kotlin.random.Random

object Selector {
    private const val RESURFACE_CHANCE = 0.3
    private const val RESURFACE_AFTER_MILLIS = 86_400_000L
    private const val SWIPE_POOL = 12
    private const val RETURN_CHANCE = 0.6
    private const val ANCHOR_SAMPLE = 6
    private const val OPPONENT_SAMPLE = 24

    fun nextSwipe(places: List<Place>, lastSeen: Map<String, Long>, now: Long, random: Random, exclude: Set<String> = emptySet()): Place {
        require(places.isNotEmpty()) { "No places to swipe" }
        val candidates = places.filterNot { it.id in exclude }.ifEmpty { places }
        val (seen, fresh) = candidates.partition { it.id in lastSeen }
        val due = seen.filter { now - lastSeen.getValue(it.id) >= RESURFACE_AFTER_MILLIS }
        return when {
            fresh.isEmpty() -> seen.oldest(lastSeen).random(random)
            due.isNotEmpty() && random.nextDouble() < RESURFACE_CHANCE -> due.oldest(lastSeen).random(random)
            else -> fresh.random(random)
        }
    }

    private fun List<Place>.oldest(lastSeen: Map<String, Long>) = sortedBy { lastSeen.getValue(it.id) }.take(SWIPE_POOL)

    fun nextMatch(places: List<Place>, standings: Map<String, MatchStanding>, random: Random, previous: Set<String>? = null): Pair<Place, Place> {
        require(places.size >= 2) { "A match needs two places" }
        val rated = places.filter { it.id in standings }
        val source = if (rated.size >= 2 && random.nextDouble() < RETURN_CHANCE) rated else places
        fun rating(place: Place) = standings[place.id]?.rating ?: Rating()

        val anchor = List(ANCHOR_SAMPLE) { source.random(random) }.maxBy { rating(it).deviation }
        val sample = sample(source, OPPONENT_SAMPLE, random) + sample(places, OPPONENT_SAMPLE, random)
        val valid = sample.filter { it.id != anchor.id && it.label != anchor.label }
        val opponent = valid.filterNot { setOf(it.id, anchor.id) == previous }
            .maxByOrNull { Glicko2.information(rating(anchor), rating(it)) }
            ?: places.filter { it.id != anchor.id }.random(random)
        return if (random.nextBoolean()) anchor to opponent else opponent to anchor
    }

    private fun sample(places: List<Place>, count: Int, random: Random): List<Place> =
        if (places.size <= count) places.shuffled(random) else List(count) { places.random(random) }.distinct()
}
