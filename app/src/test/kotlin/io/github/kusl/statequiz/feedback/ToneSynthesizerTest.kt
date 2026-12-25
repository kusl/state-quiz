package io.github.kusl.statequiz.feedback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToneSynthesizerTest {
    private fun samples(wav: ByteArray): ShortArray {
        val buffer = ByteBuffer.wrap(wav, 44, wav.size - 44).slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(buffer.remaining()).also(buffer::get)
    }

    @Test
    fun writesValidMonoPcmHeaders() = FeedbackEvent.entries.forEach { event ->
        val wav = ToneSynthesizer.wav(event)
        val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals(wav.size - 8, header.getInt(4))
        assertEquals("WAVEfmt ", String(wav, 8, 8))
        assertEquals("PCM", 1, header.getShort(20).toInt())
        assertEquals("mono", 1, header.getShort(22).toInt())
        assertEquals(ToneSynthesizer.SAMPLE_RATE, header.getInt(24))
        assertEquals("16 bit", 16, header.getShort(34).toInt())
        assertEquals("data", String(wav, 36, 4))
        assertEquals(wav.size - 44, header.getInt(40))
    }

    @Test
    fun isAudibleWithoutClipping() = FeedbackEvent.entries.forEach { event ->
        val peak = samples(ToneSynthesizer.wav(event)).maxOf { abs(it.toInt()) } / Short.MAX_VALUE.toFloat()
        assertTrue("$event peaks at $peak", peak in 0.2f..0.9f)
    }

    @Test
    fun isShortAndEndsInSilence() = FeedbackEvent.entries.forEach { event ->
        val samples = samples(ToneSynthesizer.wav(event))
        assertTrue("$event is too long", samples.size < ToneSynthesizer.SAMPLE_RATE * 5 / 4)
        assertEquals("$event ends on a click", 0, samples.last().toInt())
        assertTrue("$event starts on a click", abs(samples.first().toInt()) < 64)
    }

    @Test
    fun isDeterministic() = FeedbackEvent.entries.forEach { event ->
        assertArrayEquals(ToneSynthesizer.wav(event), ToneSynthesizer.wav(event))
    }

    @Test
    fun namesAreUniqueAndVersioned() {
        val names = FeedbackEvent.entries.map(ToneSynthesizer::fileName)
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.all { it.startsWith("sfx-v${ToneSynthesizer.VERSION}-") && it.endsWith(".wav") })
    }
}
