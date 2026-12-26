package io.github.kusl.statequiz.domain

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random

object Selector {
    private const val RESURFACE_CHANCE = 0.3
    private const val RESURFACE_AFTER_MILLIS = 86_400_000L
    private const val LIKED_AGAIN_CHANCE = 2.0 / 3
    private const val SWIPE_POOL = 12
    private const val CONTENDER_CHANCE = 0.5
    private const val NEWCOMERS = 8
    private const val RETURN_CHANCE = 0.6
    private const val ANCHOR_SAMPLE = 6
    private const val OPPONENT_SAMPLE = 24

    fun nextSwipe(places: List<Place>, standings: Map<String, SwipeStanding>, now: Long, random: Random, exclude: Set<String> = emptySet()): Place {
        require(places.isNotEmpty()) { "No places to swipe" }
        val candidates = places.filterNot { it.id in exclude }.ifEmpty { places }
        val (seen, fresh) = candidates.partition { it.id in standings }
        val due = seen.filter { now - standings.getValue(it.id).lastSeen >= RESURFACE_AFTER_MILLIS }
        return when {
            fresh.isEmpty() -> again(seen, standings, random)
            due.isNotEmpty() && random.nextDouble() < RESURFACE_CHANCE -> again(due, standings, random)
            else -> familiar(fresh, 1, random).single()
        }
    }

    private fun again(seen: List<Place>, standings: Map<String, SwipeStanding>, random: Random): Place {
        val liked = seen.filter { standings.getValue(it.id).liked }
        val source = if (liked.isNotEmpty() && random.nextDouble() < LIKED_AGAIN_CHANCE) liked else seen
        return source.sortedBy { standings.getValue(it.id).lastSeen }.take(SWIPE_POOL).random(random)
    }

    fun nextMatch(places: List<Place>, standings: Map<String, MatchStanding>, random: Random, previous: Set<String>? = null): Pair<Place, Place> {
        require(places.size >= 2) { "A match needs two places" }
        val (known, fresh) = places.partition { it.id in standings }
        fun rating(place: Place) = standings[place.id]?.rating ?: Rating()
        fun allowed(a: Place, b: Place) = a.id != b.id && a.label != b.label && setOf(a.id, b.id) != previous

        val contest = if (random.nextDouble() < CONTENDER_CHANCE) contenders(known, fresh, random, ::rating, ::allowed) else null
        val pair = contest ?: informative(places, known, random, ::rating, ::allowed)
        return if (random.nextBoolean()) pair else pair.second to pair.first
    }

    private fun contenders(
        known: List<Place>,
        fresh: List<Place>,
        random: Random,
        rating: (Place) -> Rating,
        allowed: (Place, Place) -> Boolean,
    ): Pair<Place, Place>? {
        val candidates = known + familiar(fresh, NEWCOMERS, random)
        fun hunch(place: Place) = rating(place).run { this.rating + deviation * random.nextGaussian() }
        val first = candidates.maxByOrNull(::hunch) ?: return null
        val second = candidates.filter { allowed(first, it) }.maxByOrNull(::hunch) ?: return null
        return first to second
    }

    private fun informative(
        places: List<Place>,
        known: List<Place>,
        random: Random,
        rating: (Place) -> Rating,
        allowed: (Place, Place) -> Boolean,
    ): Pair<Place, Place> {
        val source = if (known.size >= 2 && random.nextDouble() < RETURN_CHANCE) known else places
        val anchor = familiar(source, ANCHOR_SAMPLE, random).maxBy { rating(it).deviation }
        val opponent = (familiar(source, OPPONENT_SAMPLE, random) + familiar(places, OPPONENT_SAMPLE, random))
            .filter { allowed(anchor, it) }
            .maxByOrNull { Glicko2.information(rating(anchor), rating(it)) }
            ?: places.filter { it.id != anchor.id }.random(random)
        return anchor to opponent
    }

    private fun familiar(places: List<Place>, count: Int, random: Random): List<Place> {
        if (places.size <= count) return places.shuffled(random)
        if (!places.first().isCity) return places.shuffled(random).take(count)
        val totals = DoubleArray(places.size)
        var total = 0.0
        places.forEachIndexed { index, place ->
            total += sqrt(place.population.toDouble().coerceAtLeast(1.0))
            totals[index] = total
        }
        return List(count) {
            val found = totals.binarySearch(random.nextDouble() * total)
            places[(if (found < 0) -found - 1 else found).coerceAtMost(places.lastIndex)]
        }.distinct()
    }

    private fun Random.nextGaussian(): Double = sqrt(-2 * ln(1 - nextDouble())) * cos(2 * PI * nextDouble())
}
