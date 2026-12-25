package io.github.kusl.statequiz.domain

import java.util.UUID

@JvmInline
value class Uuid7 private constructor(private val value: UUID) : Comparable<Uuid7> {
    val timestampMillis: Long get() = value.mostSignificantBits ushr 16

    override fun compareTo(other: Uuid7): Int {
        val high = value.mostSignificantBits.toULong().compareTo(other.value.mostSignificantBits.toULong())
        return if (high != 0) high else value.leastSignificantBits.toULong().compareTo(other.value.leastSignificantBits.toULong())
    }

    override fun toString(): String = value.toString()

    companion object {
        private const val MAX_TIMESTAMP = (1L shl 48) - 1
        private const val RANDOM_B = (1L shl 62) - 1
        private val Canonical = Regex("[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

        fun of(timestampMillis: Long, counter: Int, random: Long): Uuid7 {
            require(timestampMillis in 0..MAX_TIMESTAMP) { "Timestamp out of range" }
            require(counter in 0..0xFFF) { "Counter out of range" }
            return Uuid7(UUID((timestampMillis shl 16) or 0x7000L or counter.toLong(), (2L shl 62) or (random and RANDOM_B)))
        }

        fun parse(text: String): Uuid7 {
            require(Canonical.matches(text)) { "Not a UUIDv7: $text" }
            return Uuid7(UUID.fromString(text))
        }
    }
}

class Uuid7Generator(private val clock: () -> Long, private val random: () -> Long) {
    private var lastMillis = -1L
    private var counter = 0

    @Synchronized
    fun next(): Uuid7 {
        val now = clock().coerceAtLeast(0)
        when {
            now > lastMillis -> restartAt(now)
            counter == MAX_COUNTER -> restartAt(lastMillis + 1)
            else -> counter++
        }
        return Uuid7.of(lastMillis, counter, random())
    }

    private fun restartAt(millis: Long) {
        lastMillis = millis
        counter = (random() and SEED_MASK).toInt()
    }

    private companion object {
        const val MAX_COUNTER = 0xFFF
        const val SEED_MASK = 0x7FFL
    }
}
