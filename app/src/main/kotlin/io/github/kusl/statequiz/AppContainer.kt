package io.github.kusl.statequiz

import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import io.github.kusl.statequiz.data.BackupFiles
import io.github.kusl.statequiz.data.atlas.AtlasParser
import io.github.kusl.statequiz.data.capture.SnapshotCapturer
import io.github.kusl.statequiz.data.history.HistoryDatabase
import io.github.kusl.statequiz.data.history.RoomHistoryRepository
import io.github.kusl.statequiz.data.settings.DataStoreSettings
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.HistoryRepository
import io.github.kusl.statequiz.domain.SettingsRepository
import io.github.kusl.statequiz.domain.Uuid7Generator
import io.github.kusl.statequiz.feedback.AndroidHaptics
import io.github.kusl.statequiz.feedback.SoundPlayer
import io.github.kusl.statequiz.ui.match.MatchViewModel
import io.github.kusl.statequiz.ui.quiz.QuizViewModel
import io.github.kusl.statequiz.ui.ranks.RanksViewModel
import io.github.kusl.statequiz.ui.settings.SettingsViewModel
import io.github.kusl.statequiz.ui.swipe.SwipeViewModel
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface Startup {
    data object Loading : Startup
    data class Ready(val atlas: Atlas) : Startup
    data class Failed(val reason: String) : Startup
}

class AppContainer(context: Context) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val progress = MutableStateFlow<Startup>(Startup.Loading)

    val startup: StateFlow<Startup> = progress
    val capturer = SnapshotCapturer(app)
    val files = BackupFiles(app)
    val sound by lazy { SoundPlayer(app) }
    val haptics by lazy { AndroidHaptics(app) }
    val settings: SettingsRepository = DataStoreSettings(
        PreferenceDataStoreFactory.create(ReplaceFileCorruptionHandler { emptyPreferences() }) { app.preferencesDataStoreFile("settings") },
    )
    val history: HistoryRepository = RoomHistoryRepository(
        dao = Room.databaseBuilder<HistoryDatabase>(app, "history.db").setDriver(AndroidSQLiteDriver()).build().historyDao(),
        ids = Uuid7Generator(System::currentTimeMillis, SecureRandom()::nextLong),
        appVersion = BuildConfig.VERSION_NAME,
        scope = scope,
        capturer = { if (settings.settings.first().captureContext) capturer.capture() else null },
    )

    init {
        scope.launch {
            progress.value = try {
                val atlas = AtlasParser.parse { app.assets.open(it).reader() }
                val problem = combine(history.history, history.failure) { loaded, failure -> if (loaded != null) "" else failure }.first { it != null }
                if (problem.isNullOrEmpty()) Startup.Ready(atlas) else Startup.Failed(problem)
            } catch (e: Exception) {
                Log.e("StateQuiz", "Startup failed", e)
                Startup.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun viewModels(atlas: Atlas): ViewModelProvider.Factory = viewModelFactory {
        initializer { QuizViewModel(atlas, history, settings) }
        initializer { SwipeViewModel(atlas, history, settings) }
        initializer { MatchViewModel(atlas, history, settings) }
        initializer { RanksViewModel(atlas, history) }
        initializer { SettingsViewModel(settings, history, files, capturer) }
    }

    fun prefetchLocation() {
        scope.launch { if (settings.settings.first().captureContext) capturer.prefetchLocation() }
    }
}
