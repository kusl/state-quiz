package io.github.kusl.statequiz.domain

import java.util.UUID
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class Uuid7Test {
    private var now = 1_790_000_000_123L
    private val random = Random(7)
    private val generator = Uuid7Generator({ now }, random::nextLong)

    @Test
    fun followsRfc9562Layout() {
        val id = generator.next()
        val uuid = UUID.fromString(id.toString())
        assertEquals(7, uuid.version())
        assertEquals(2, uuid.variant())
        assertEquals(now, id.timestampMillis)
        assertEquals(id, Uuid7.parse(id.toString()))
    }

    @Test
    fun staysOrderedWithinOneMillisecondAndAcrossOverflow() {
        val ids = List(10_000) { generator.next() }
        assertEquals(ids, ids.sorted())
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(ids.map { it.toString() }, ids.map { it.toString() }.sorted())
        assertTrue(ids.last().timestampMillis > now)
    }

    @Test
    fun staysOrderedWhenTheClockStepsBack() {
        val before = generator.next()
        now -= 60_000
        val after = generator.next()
        assertTrue(after > before)
        assertEquals(before.timestampMillis, after.timestampMillis)
    }

    @Test
    fun rejectsOtherVersions() {
        listOf("", "nonsense", UUID.randomUUID().toString(), generator.next().toString().uppercase() + "x").forEach {
            assertThrows(IllegalArgumentException::class.java) { Uuid7.parse(it) }
        }
    }
}
