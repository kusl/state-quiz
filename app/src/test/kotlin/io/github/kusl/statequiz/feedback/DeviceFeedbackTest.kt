package io.github.kusl.statequiz.feedback

import android.content.Context
import android.media.AudioManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class DeviceFeedbackTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val vibrator = shadowOf(app.getSystemService(Vibrator::class.java))

    private fun everyEventVibrates() {
        vibrator.setHasVibrator(true)
        val haptics = AndroidHaptics(app)
        FeedbackEvent.entries.forEach {
            haptics.perform(it)
            assertTrue("$it", vibrator.isVibrating)
        }
    }

    @Test
    fun composedHapticsPlay() {
        vibrator.setSupportedPrimitives(
            listOf(
                VibrationEffect.Composition.PRIMITIVE_CLICK,
                VibrationEffect.Composition.PRIMITIVE_TICK,
                VibrationEffect.Composition.PRIMITIVE_THUD,
                VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
            ),
        )
        everyEventVibrates()
    }

    @Test
    fun simplePhonesUsePredefinedEffects() = everyEventVibrates()

    @Test
    @Config(sdk = [26])
    fun oldAndroidUsesWaveforms() {
        vibrator.setHasAmplitudeControl(false)
        everyEventVibrates()
        vibrator.setHasAmplitudeControl(true)
        everyEventVibrates()
    }

    @Test
    fun aPhoneWithoutAVibratorIsFine() {
        vibrator.setHasVibrator(false)
        AndroidHaptics(app).perform(FeedbackEvent.Tap)
        assertFalse(vibrator.isVibrating)
    }

    @Test
    fun soundsArePreparedOnceAndStaySilentWhenThePhoneIs() {
        val directory = File(app.cacheDir, "sfx").apply { mkdirs() }
        File(directory, "sfx-v0-tap.wav").writeText("old")
        val player = SoundPlayer(app, CoroutineScope(Dispatchers.Unconfined))
        assertEquals(FeedbackEvent.entries.map(ToneSynthesizer::fileName).toSet(), directory.list().orEmpty().toSet())
        val owner = ProcessLifecycleOwner.get()
        player.onStart(owner)
        FeedbackEvent.entries.forEach(player::perform)
        app.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_SILENT
        player.perform(FeedbackEvent.Tap)
        player.onStop(owner)
        player.perform(FeedbackEvent.Tap)
    }
}
