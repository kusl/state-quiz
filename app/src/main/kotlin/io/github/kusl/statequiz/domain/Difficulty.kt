package io.github.kusl.statequiz.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

enum class Difficulty(val band: ClosedFloatingPointRange<Double>, val points: Int) {
    Easy(0.50..1.0, 1),
    Medium(0.25..0.50, 2),
    Hard(0.08..0.25, 3),
    Expert(0.0..0.08, 5),
    Adaptive(0.0..1.0, 0),
    ;

    companion object {
        fun ofSeparation(separation: Double): Difficulty = when {
            separation >= Easy.band.start -> Easy
            separation >= Medium.band.start -> Medium
            separation >= Hard.band.start -> Hard
            else -> Expert
        }
    }
}

@JvmInline
value class AdaptiveLevel(val value: Double) {
    val step: Int get() = 1 + (value * (STEPS - 1)).toInt()
    val target: Double get() = EASIEST * (HARDEST / EASIEST).pow(value)
    val band: ClosedFloatingPointRange<Double> get() = target * 0.7..(target * 1.3).coerceAtMost(1.0)

    fun after(correct: Boolean) = AdaptiveLevel((value + if (correct) RISE else -FALL).coerceIn(0.0, 1.0))

    companion object {
        const val STEPS = 10
        private const val EASIEST = 0.75
        private const val HARDEST = 0.03
        private const val RISE = 0.04
        private const val FALL = 0.12
        val Start = AdaptiveLevel(0.2)

        fun replay(answers: List<QuizAnswer>, cities: Boolean): AdaptiveLevel = answers
            .filter { it.difficulty == Difficulty.Adaptive && it.pool.isCities == cities }
            .fold(Start) { level, answer -> level.after(answer.isCorrect) }
    }
}

data class Question(val topic: Topic, val first: Place, val second: Place, val separation: Double) {
    val correct: Place = topic.winner(first, second)
    val key: Set<String> get() = setOf(first.id, second.id)
}

class QuestionMaker(places: List<Place>, private val topic: Topic) {
    private class Entry(val place: Place, val value: Double, val position: Double)

    private val entries = places
        .mapNotNull { place -> topic.valueOf(place)?.let { Entry(place, it, topic.position(it)) } }
        .sortedBy { it.position }
    private val spread = entries.takeIf { it.isNotEmpty() }?.let { quantile(0.95) - quantile(0.05) } ?: 0.0

    val isPlayable: Boolean = entries.size >= 2 && entries.first().value != entries.last().value

    private fun quantile(q: Double) = entries[(q * (entries.size - 1)).toInt()].position

    private fun separation(a: Int, b: Int): Double {
        val byRank = abs(a - b).toDouble() / (entries.size - 1)
        val byValue = if (spread > 0) abs(entries[a].position - entries[b].position) / spread else 0.0
        return max(byRank, byValue).coerceAtMost(1.0)
    }

    fun next(band: ClosedFloatingPointRange<Double>, recent: Collection<Set<String>>, random: Random): Question {
        check(isPlayable) { "Not enough places for ${topic.name}" }
        val anchors = if (entries.size <= EXHAUSTIVE) entries.indices.shuffled(random) else List(ANCHORS) { random.nextInt(entries.size) }
        var fallback: Pair<Int, Int>? = null
        var fallbackMiss = Double.MAX_VALUE
        for (anchor in anchors) {
            repeat(TRIES) {
                val other = pick(anchor, band, random) ?: return@repeat
                if (playable(anchor, other, recent)) return question(anchor, other, random)
            }
            nearest(anchor, band, recent)?.let { (other, miss) ->
                if (miss < fallbackMiss) {
                    fallback = anchor to other
                    fallbackMiss = miss
                }
            }
        }
        val (a, b) = fallback ?: return if (recent.isEmpty()) error("No playable pair for ${topic.name}") else next(band, emptyList(), random)
        return question(a, b, random)
    }

    private fun pick(anchor: Int, band: ClosedFloatingPointRange<Double>, random: Random): Int? {
        val above = firstAtLeast(anchor, band.start, 1)..<firstAtLeast(anchor, band.endInclusive, 1, strict = true)
        val below = firstAtLeast(anchor, band.start, -1)..<firstAtLeast(anchor, band.endInclusive, -1, strict = true)
        val aboveCount = above.count()
        val total = aboveCount + below.count()
        if (total == 0) return null
        val roll = random.nextInt(total)
        return if (roll < aboveCount) anchor + above.first + roll else anchor - (below.first + roll - aboveCount)
    }

    private fun firstAtLeast(anchor: Int, limit: Double, direction: Int, strict: Boolean = false): Int {
        var low = 1
        var high = (if (direction > 0) entries.lastIndex - anchor else anchor) + 1
        while (low < high) {
            val middle = (low + high) / 2
            val gap = separation(anchor, anchor + direction * middle)
            if (if (strict) gap > limit else gap >= limit) high = middle else low = middle + 1
        }
        return low
    }

    private fun nearest(anchor: Int, band: ClosedFloatingPointRange<Double>, recent: Collection<Set<String>>): Pair<Int, Double>? {
        val candidates = if (entries.size <= EXHAUSTIVE) {
            entries.indices.asSequence()
        } else {
            (-NEIGHBOURS..NEIGHBOURS).asSequence().map { anchor + it }.filter { it in entries.indices }
        }
        return candidates
            .filter { it != anchor && playable(anchor, it, recent) }
            .map { it to miss(separation(anchor, it), band) }
            .minByOrNull { it.second }
    }

    private fun miss(separation: Double, band: ClosedFloatingPointRange<Double>) = when {
        separation < band.start -> band.start - separation
        separation > band.endInclusive -> separation - band.endInclusive
        else -> 0.0
    }

    private fun playable(a: Int, b: Int, recent: Collection<Set<String>>): Boolean {
        val first = entries[a].place
        val second = entries[b].place
        return entries[a].value != entries[b].value &&
            first.label != second.label &&
            UnitSystem.entries.all { topic.format(first, it) != topic.format(second, it) } &&
            setOf(first.id, second.id) !in recent
    }

    private fun question(a: Int, b: Int, random: Random): Question {
        val (left, right) = if (random.nextBoolean()) a to b else b to a
        return Question(topic, entries[left].place, entries[right].place, separation(a, b))
    }

    private companion object {
        const val EXHAUSTIVE = 80
        const val ANCHORS = 48
        const val TRIES = 6
        const val NEIGHBOURS = 40
    }
}
