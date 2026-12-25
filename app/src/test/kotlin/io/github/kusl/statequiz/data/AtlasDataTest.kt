package io.github.kusl.statequiz.data

import io.github.kusl.statequiz.data.atlas.AtlasParser
import io.github.kusl.statequiz.domain.Difficulty
import io.github.kusl.statequiz.domain.PlaceKind
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.QuestionMaker
import io.github.kusl.statequiz.domain.Topic
import io.github.kusl.statequiz.domain.UnitSystem
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AtlasDataTest {
    private val atlas by lazy { AtlasParser.parse { File("../data/atlas", it).reader() } }

    @Test
    fun hasEveryStateAndTerritory() {
        assertEquals(51, atlas.pool(Pool.States).size)
        assertEquals(5, atlas.pool(Pool.Territories).size)
        assertEquals(56, atlas.pool(Pool.Capitals).size)
        assertEquals(538, atlas.jurisdictions.sumOf { it.civics?.electoralVotes ?: 0 })
        assertTrue(atlas.cities.size > 18_000)
    }

    @Test
    fun everyCapitalAndLargestCityExists() = atlas.jurisdictions.forEach { place ->
        val civics = checkNotNull(place.civics)
        assertEquals(place.stateCode, atlas[civics.capitalId]?.stateCode)
        if (place.kind == PlaceKind.State) assertEquals(atlas.pool(Pool.inState(place.id)).first(), atlas[checkNotNull(civics.largestCityId)])
    }

    @Test
    fun capitalsLieInsideTheirOutline() = atlas.jurisdictions.forEach { place ->
        val capital = checkNotNull(atlas[checkNotNull(place.civics).capitalId])
        assertNotNull(capital.label, checkNotNull(atlas.outline(place)).locate(capital))
    }

    @Test
    fun knowsWellKnownComparisons() {
        fun place(id: String) = checkNotNull(atlas[id])
        assertEquals("CA", Topic.Population.winner(place("CA"), place("TX")).id)
        assertEquals("AK", Topic.LandArea.winner(place("AK"), place("TX")).id)
        assertEquals("GU", Topic.West.winner(place("GU"), place("HI")).id)
        assertEquals("DE", Topic.Admission.winner(place("DE"), place("PA")).id)
        assertEquals("AK", Topic.North.winner(place("AK"), place("ME")).id)
    }

    @Test
    fun everyPoolTopicAndDifficultyHasFairQuestions() {
        val random = Random(1)
        val pools = Pool.jurisdictionPools + Pool.cityPools + atlas.jurisdictions.map { Pool.inState(it.id) }
        pools.forEach { pool ->
            Topic.forPool(pool).forEach { topic ->
                val maker = QuestionMaker(atlas.pool(pool), topic)
                if (!maker.isPlayable) {
                    assertTrue("$pool $topic", atlas.pool(pool).size < 2 || topic in setOf(Topic.WaterArea, Topic.Growth))
                    return@forEach
                }
                Difficulty.entries.forEach { difficulty ->
                    val question = maker.next(difficulty.band, emptyList(), random)
                    assertNotEquals(question.first, question.second)
                    assertNotEquals(topic.valueOf(question.first), topic.valueOf(question.second))
                    assertNotEquals("$pool $topic", topic.format(question.first, UNITS), topic.format(question.second, UNITS))
                }
            }
        }
    }

    @Test
    fun difficultyBandsHoldOnRealStates() {
        val maker = QuestionMaker(atlas.pool(Pool.States), Topic.Population)
        val random = Random(2)
        Difficulty.entries.filter { it != Difficulty.Adaptive }.forEach { difficulty ->
            repeat(50) { assertTrue(maker.next(difficulty.band, emptyList(), random).separation in difficulty.band) }
        }
    }

    @Test
    fun searchFindsPlacesWithoutAccentsOrCase() {
        assertEquals("Bayamón", atlas.search("bayamon").first().name)
        assertEquals("CA", atlas.search("golden state").first().id)
        assertEquals("Springfield", atlas.search("springfield il").first().name)
        assertEquals("IL", atlas.search("springfield il").first().stateCode)
        assertTrue(atlas.search("zzzz").isEmpty())
        assertFalse(atlas.search("new").isEmpty())
    }

    private companion object {
        val UNITS = UnitSystem.Customary
    }
}
