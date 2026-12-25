package io.github.kusl.statequiz

import io.github.kusl.statequiz.domain.Admission
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.Civics
import io.github.kusl.statequiz.domain.Difficulty
import io.github.kusl.statequiz.domain.Outline
import io.github.kusl.statequiz.domain.Place
import io.github.kusl.statequiz.domain.PlaceKind
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.Provenance
import io.github.kusl.statequiz.domain.QuizAnswer
import io.github.kusl.statequiz.domain.Topic
import io.github.kusl.statequiz.domain.Uuid7
import java.time.LocalDate

const val DAY = 86_400_000L
const val START = 1_790_000_000_000L

fun id(index: Int, at: Long = START + index): Uuid7 = Uuid7.of(at, index and 0xFFF, index.toLong())

fun state(index: Int, population: Long = 100_000L * (index + 1)): Place {
    val code = "${'A' + index / 26}${'A' + index % 26}"
    return Place(
        id = code,
        name = "State $code",
        kind = PlaceKind.State,
        stateCode = code,
        stateName = "State $code",
        population = population,
        basePopulation = population - index,
        landSqMi = 1_000.0 + index * 37,
        waterSqMi = 5.0 + index,
        latitude = 25.0 + index * 0.4,
        longitude = -120.0 + index,
        civics = Civics("The $code State", "West", "Pacific", 3, Admission(index + 1, LocalDate.of(1800, 1, 1).plusYears(index.toLong())), "c$index", "c$index", index + 1),
    )
}

fun city(index: Int, stateIndex: Int = 0, population: Long = 1_000L * (index + 1)): Place {
    val state = state(stateIndex)
    return Place(
        id = "c$index",
        name = "City $index",
        kind = PlaceKind.City,
        stateCode = state.stateCode,
        stateName = state.name,
        population = population,
        basePopulation = population,
        landSqMi = 2.0 + index,
        waterSqMi = 0.0,
        latitude = 30.0 + index * 0.01,
        longitude = -100.0,
        capital = index == 0,
    )
}

fun sampleAtlas(states: Int = 6, cities: Int = 20): Atlas {
    val places = List(states) { state(it) } + List(cities) { city(it, it % states) }
    val square = Outline(100f, 100f, listOf(floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f)), Outline.Projection(-121.0, 50.0, 1.0, 1.0))
    return Atlas(places, places.filterNot { it.isCity }.associate { it.id to square }, Provenance("2026-12-25", emptyList()))
}

fun answer(
    index: Int,
    correct: Boolean = true,
    difficulty: Difficulty = Difficulty.Easy,
    separation: Double = 0.6,
    pool: Pool = Pool.States,
) = QuizAnswer(id(index), pool, Topic.Population, difficulty, separation, "AA", "AB", if (correct) "AB" else "AA", "AB", 900)
