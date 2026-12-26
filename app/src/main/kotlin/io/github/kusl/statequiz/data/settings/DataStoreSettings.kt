package io.github.kusl.statequiz.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.Settings
import io.github.kusl.statequiz.domain.SettingsRepository
import io.github.kusl.statequiz.logging.Logger
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class DataStoreSettings(private val store: DataStore<Preferences>) : SettingsRepository {
    private val log = Logger("Settings")

    override val settings: Flow<Settings> = store.data
        .catch { error ->
            if (error !is IOException) throw error
            log.e("Could not read the settings, so the defaults are used", error)
            emit(emptyPreferences())
        }
        .map(::read)
        .distinctUntilChanged()

    override suspend fun update(transform: (Settings) -> Settings) {
        try {
            store.edit { stored ->
                val before = read(stored)
                val after = transform(before)
                if (after != before) log.i("Changed to $after")
                write(stored, after)
            }
        } catch (e: IOException) {
            log.e("Could not save the settings", e)
        }
    }

    private fun read(stored: Preferences): Settings {
        val default = Settings()
        return Settings(
            theme = stored.enum(Theme, default.theme),
            units = stored.enum(Units, default.units),
            sound = stored[Sound] ?: default.sound,
            haptics = stored[Haptics] ?: default.haptics,
            reduceMotion = stored[ReduceMotion] ?: default.reduceMotion,
            captureContext = stored[CaptureContext] ?: default.captureContext,
            quizPool = stored.pool(QuizPool, default.quizPool),
            quizTopic = stored.enum(QuizTopic, default.quizTopic),
            quizDifficulty = stored.enum(QuizDifficulty, default.quizDifficulty),
            swipePool = stored.pool(SwipePool, default.swipePool),
            matchPool = stored.pool(MatchPool, default.matchPool),
        )
    }

    private fun write(target: MutablePreferences, settings: Settings) {
        target[Theme] = settings.theme.name
        target[Units] = settings.units.name
        target[Sound] = settings.sound
        target[Haptics] = settings.haptics
        target[ReduceMotion] = settings.reduceMotion
        target[CaptureContext] = settings.captureContext
        target[QuizPool] = settings.quizPool.id
        target[QuizTopic] = settings.quizTopic.name
        target[QuizDifficulty] = settings.quizDifficulty.name
        target[SwipePool] = settings.swipePool.id
        target[MatchPool] = settings.matchPool.id
    }

    private inline fun <reified E : Enum<E>> Preferences.enum(key: Preferences.Key<String>, default: E): E =
        enumValues<E>().firstOrNull { it.name == this[key] } ?: default

    private fun Preferences.pool(key: Preferences.Key<String>, default: Pool): Pool = this[key]?.let(Pool::parse) ?: default

    private companion object {
        val Theme = stringPreferencesKey("theme")
        val Units = stringPreferencesKey("units")
        val Sound = booleanPreferencesKey("sound")
        val Haptics = booleanPreferencesKey("haptics")
        val ReduceMotion = booleanPreferencesKey("reduce_motion")
        val CaptureContext = booleanPreferencesKey("capture_context")
        val QuizPool = stringPreferencesKey("quiz_pool")
        val QuizTopic = stringPreferencesKey("quiz_topic")
        val QuizDifficulty = stringPreferencesKey("quiz_difficulty")
        val SwipePool = stringPreferencesKey("swipe_pool")
        val MatchPool = stringPreferencesKey("match_pool")
    }
}
