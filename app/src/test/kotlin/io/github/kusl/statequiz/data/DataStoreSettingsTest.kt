package io.github.kusl.statequiz.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.kusl.statequiz.data.settings.DataStoreSettings
import io.github.kusl.statequiz.domain.Difficulty
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.Settings
import io.github.kusl.statequiz.domain.ThemeMode
import io.github.kusl.statequiz.domain.Topic
import io.github.kusl.statequiz.domain.UnitSystem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStoreSettingsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun startsWithDefaultsAndKeepsEveryChange() = runTest {
        val settings = DataStoreSettings(PreferenceDataStoreFactory.create(scope = backgroundScope) { folder.root.resolve("s.preferences_pb") })
        assertEquals(Settings(), settings.settings.first())
        assertFalse(settings.settings.first().captureContext)
        val changed = Settings(
            theme = ThemeMode.HighContrast, units = UnitSystem.Metric, sound = false, haptics = false, reduceMotion = true, captureContext = true,
            quizPool = Pool.inState("TX"), quizTopic = Topic.Density, quizDifficulty = Difficulty.Adaptive, swipePool = Pool.AllCities, matchPool = Pool.top(500),
        )
        settings.update { changed }
        assertEquals(changed, settings.settings.first())
    }
}
