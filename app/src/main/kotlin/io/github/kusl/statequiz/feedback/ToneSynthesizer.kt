package io.github.kusl.statequiz.feedback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

object ToneSynthesizer {
    const val SAMPLE_RATE = 44_100
    const val VERSION = 1
    private const val HEADER_BYTES = 44
    private const val ATTACK_SECONDS = 0.002
    private const val FADE_SECONDS = 0.004

    private data class Partial(val ratio: Double, val gain: Double, val decay: Double)

    private data class Note(
        val frequency: Double,
        val start: Double,
        val length: Double,
        val gain: Double = 1.0,
        val decay: Double = 7.0,
        val partials: List<Partial> = Bell,
    )

    private data class Cue(val peak: Double, val notes: List<Note>)

    private val Bell = listOf(Partial(1.0, 1.0, 1.0), Partial(2.01, 0.38, 2.0), Partial(3.02, 0.18, 3.4))
    private val Airy = listOf(Partial(1.0, 1.0, 1.0), Partial(2.01, 0.16, 2.6), Partial(3.02, 0.05, 4.0))
    private val Buzz = listOf(Partial(1.0, 1.0, 1.0), Partial(2.0, 0.45, 1.0), Partial(3.0, 0.28, 1.2), Partial(5.0, 0.10, 1.6))
    private val Pure = listOf(Partial(1.0, 1.0, 1.0))

    private const val B3 = 246.94
    private const val D5 = 587.33
    private const val F_SHARP_5 = 739.99
    private const val A5 = 880.0
    private const val D6 = 1174.66
    private const val F_SHARP_6 = 1479.98
    private const val A6 = 1760.0

    fun fileName(event: FeedbackEvent): String = "sfx-v$VERSION-${event.name.lowercase(Locale.ROOT)}.wav"

    fun wav(event: FeedbackEvent): ByteArray {
        val samples = render(cue(event))
        val dataBytes = samples.size * Short.SIZE_BYTES
        val out = ByteBuffer.allocate(HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(HEADER_BYTES - 8 + dataBytes).put("WAVE".toByteArray())
        out.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        out.putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * Short.SIZE_BYTES).putShort(Short.SIZE_BYTES.toShort()).putShort(16)
        out.put("data".toByteArray()).putInt(dataBytes)
        samples.forEach(out::putShort)
        return out.array()
    }

    private fun cue(event: FeedbackEvent): Cue = when (event) {
        FeedbackEvent.Tap -> Cue(
            0.42,
            listOf(
                Note(1800.0, 0.0, 0.040, gain = 0.6, decay = 130.0, partials = Pure),
                Note(600.0, 0.0, 0.040, decay = 95.0, partials = Pure),
            ),
        )
        FeedbackEvent.Toggle -> Cue(
            0.40,
            listOf(
                Note(520.0, 0.0, 0.050, decay = 70.0, partials = Airy),
                Note(780.0, 0.014, 0.046, gain = 0.7, decay = 80.0, partials = Airy),
            ),
        )
        FeedbackEvent.Pick -> Cue(0.46, arpeggio(listOf(A5, D6), step = 0.060, ring = 0.30, decay = 11.0))
        FeedbackEvent.Like -> Cue(0.52, arpeggio(listOf(F_SHARP_5, A5, D6), step = 0.050, ring = 0.34, decay = 10.0))
        FeedbackEvent.Pass -> Cue(
            0.42,
            listOf(
                Note(B3 * 1.5, 0.0, 0.140, decay = 18.0, partials = Airy),
                Note(B3, 0.070, 0.180, decay = 16.0, partials = Airy),
            ),
        )
        FeedbackEvent.Correct -> Cue(0.62, arpeggio(listOf(D5, F_SHARP_5, A5, D6), step = 0.075, ring = 0.46, decay = 8.0))
        FeedbackEvent.Incorrect -> Cue(
            0.46,
            listOf(
                Note(B3 / 2, 0.0, 0.120, decay = 11.0, partials = Buzz),
                Note(B3 / 2 * 0.94, 0.150, 0.160, gain = 0.9, decay = 11.0, partials = Buzz),
            ),
        )
        FeedbackEvent.Milestone -> Cue(
            0.66,
            arpeggio(listOf(D5, A5, D6, F_SHARP_6), step = 0.085, ring = 0.80, decay = 5.2) + shimmer(0.40),
        )
        FeedbackEvent.Success -> Cue(
            0.64,
            arpeggio(listOf(A5, D6, F_SHARP_6), step = 0.090, ring = 0.70, decay = 5.8) + shimmer(0.32),
        )
    }

    private fun arpeggio(notes: List<Double>, step: Double, ring: Double, decay: Double) =
        notes.mapIndexed { i, f -> Note(f, i * step, ring, gain = 0.8 + 0.07 * i, decay = decay) }

    private fun shimmer(start: Double) = listOf(
        Note(A6, start, 0.42, gain = 0.30, decay = 9.0, partials = Airy),
        Note(A6 * 4 / 3, start + 0.07, 0.40, gain = 0.22, decay = 10.0, partials = Airy),
    )

    private fun render(cue: Cue): ShortArray {
        val mix = DoubleArray(((cue.notes.maxOf { it.start + it.length }) * SAMPLE_RATE).roundToInt() + 1)
        cue.notes.forEach { note ->
            val offset = (note.start * SAMPLE_RATE).roundToInt()
            val count = minOf((note.length * SAMPLE_RATE).roundToInt(), mix.size - offset)
            for (i in 0 until count) {
                val t = i / SAMPLE_RATE.toDouble()
                val edge = minOf(1.0, t / ATTACK_SECONDS, (count - 1 - i) / (FADE_SECONDS * SAMPLE_RATE))
                mix[offset + i] += edge * note.gain * note.partials.sumOf { p ->
                    p.gain * exp(-note.decay * p.decay * t) * sin(2 * PI * note.frequency * p.ratio * t)
                }
            }
        }
        val loudest = mix.maxOf(::abs)
        return ShortArray(mix.size) { (mix[it] / loudest * cue.peak * Short.MAX_VALUE).roundToInt().toShort() }
    }
}
