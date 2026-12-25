package io.github.kusl.statequiz.feedback

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
import android.os.VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
import android.os.VibrationEffect.Composition.PRIMITIVE_THUD
import android.os.VibrationEffect.Composition.PRIMITIVE_TICK
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi
import java.util.concurrent.ConcurrentHashMap

class AndroidHaptics(context: Context) : FeedbackChannel {
    private val vibrator: Vibrator? = findVibrator(context)?.takeIf { it.hasVibrator() }
    private val effects = ConcurrentHashMap<FeedbackEvent, VibrationEffect>()

    override fun perform(event: FeedbackEvent) {
        val vibrator = vibrator ?: return
        val effect = effects.getOrPut(event) { effectFor(vibrator, event) }
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, TouchAudioAttributes)
        }
    }

    private fun effectFor(vibrator: Vibrator, event: FeedbackEvent): VibrationEffect {
        if (Build.VERSION.SDK_INT >= 31) composed(vibrator, event)?.let { return it }
        return if (Build.VERSION.SDK_INT >= 29) predefined(event) else waveform(vibrator, event)
    }

    @RequiresApi(31)
    private fun composed(vibrator: Vibrator, event: FeedbackEvent): VibrationEffect? {
        val steps = primitives(event)
        if (!vibrator.areAllPrimitivesSupported(*steps.map { it.id }.distinct().toIntArray())) return null
        return VibrationEffect.startComposition()
            .apply { steps.forEach { addPrimitive(it.id, it.scale, it.delayMs) } }
            .compose()
    }

    @RequiresApi(31)
    private fun primitives(event: FeedbackEvent): List<Step> = when (event) {
        FeedbackEvent.Tap -> listOf(Step(PRIMITIVE_CLICK, 0.45f))
        FeedbackEvent.Toggle -> listOf(Step(PRIMITIVE_TICK, 0.7f))
        FeedbackEvent.Pick -> listOf(Step(PRIMITIVE_TICK, 0.5f), Step(PRIMITIVE_CLICK, 0.9f, 45))
        FeedbackEvent.Like -> listOf(Step(PRIMITIVE_QUICK_RISE, 0.5f), Step(PRIMITIVE_CLICK, 0.8f, 30))
        FeedbackEvent.Pass -> listOf(Step(PRIMITIVE_THUD, 0.45f))
        FeedbackEvent.Correct -> listOf(Step(PRIMITIVE_QUICK_RISE, 0.6f), Step(PRIMITIVE_CLICK, 1f, 35))
        FeedbackEvent.Incorrect -> listOf(Step(PRIMITIVE_THUD, 0.6f), Step(PRIMITIVE_THUD, 0.4f, 90))
        FeedbackEvent.Milestone -> listOf(
            Step(PRIMITIVE_QUICK_RISE, 0.7f),
            Step(PRIMITIVE_CLICK, 0.8f, 50),
            Step(PRIMITIVE_CLICK, 1f, 70),
            Step(PRIMITIVE_TICK, 0.6f, 90),
        )
        FeedbackEvent.Success -> listOf(Step(PRIMITIVE_QUICK_RISE, 0.7f), Step(PRIMITIVE_CLICK, 1f, 50), Step(PRIMITIVE_TICK, 0.6f, 90))
    }

    @RequiresApi(29)
    private fun predefined(event: FeedbackEvent): VibrationEffect = VibrationEffect.createPredefined(
        when (event) {
            FeedbackEvent.Tap, FeedbackEvent.Like, FeedbackEvent.Pick -> VibrationEffect.EFFECT_CLICK
            FeedbackEvent.Toggle, FeedbackEvent.Pass -> VibrationEffect.EFFECT_TICK
            FeedbackEvent.Incorrect -> VibrationEffect.EFFECT_HEAVY_CLICK
            FeedbackEvent.Correct, FeedbackEvent.Milestone, FeedbackEvent.Success -> VibrationEffect.EFFECT_DOUBLE_CLICK
        },
    )

    private fun waveform(vibrator: Vibrator, event: FeedbackEvent): VibrationEffect {
        val (timings, amplitudes) = when (event) {
            FeedbackEvent.Tap -> longArrayOf(0, 12) to intArrayOf(0, 90)
            FeedbackEvent.Toggle, FeedbackEvent.Pass -> longArrayOf(0, 10) to intArrayOf(0, 70)
            FeedbackEvent.Like, FeedbackEvent.Pick -> longArrayOf(0, 10, 10) to intArrayOf(0, 60, 110)
            FeedbackEvent.Correct -> longArrayOf(0, 14, 50, 22) to intArrayOf(0, 100, 0, 180)
            FeedbackEvent.Incorrect -> longArrayOf(0, 36, 70, 36) to intArrayOf(0, 120, 0, 90)
            FeedbackEvent.Milestone -> longArrayOf(0, 14, 50, 18, 50, 30) to intArrayOf(0, 100, 0, 150, 0, 220)
            FeedbackEvent.Success -> longArrayOf(0, 16, 60, 28) to intArrayOf(0, 120, 0, 210)
        }
        return if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(timings, amplitudes, NO_REPEAT)
        } else {
            VibrationEffect.createWaveform(timings, NO_REPEAT)
        }
    }

    private class Step(val id: Int, val scale: Float, val delayMs: Int = 0)

    private companion object {
        const val NO_REPEAT = -1

                val TouchAudioAttributes: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        fun findVibrator(context: Context): Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
    }
}
