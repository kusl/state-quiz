package io.github.kusl.statequiz.ui.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kusl.statequiz.data.BackupFiles
import io.github.kusl.statequiz.data.BackupKind
import io.github.kusl.statequiz.data.capture.Readiness
import io.github.kusl.statequiz.data.capture.SnapshotCapturer
import io.github.kusl.statequiz.domain.Backup
import io.github.kusl.statequiz.domain.EventCounts
import io.github.kusl.statequiz.domain.HistoryRepository
import io.github.kusl.statequiz.domain.ImportPreview
import io.github.kusl.statequiz.domain.Settings
import io.github.kusl.statequiz.domain.SettingsRepository
import io.github.kusl.statequiz.logging.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PendingImport(val backup: Backup, val preview: ImportPreview)

sealed interface Outcome {
    data object Saved : Outcome
    data class Imported(val counts: EventCounts) : Outcome
    data object Erased : Outcome
    data class Share(val uri: Uri, val kind: BackupKind) : Outcome
    data class Failed(val cause: Throwable) : Outcome
}

data class SettingsState(val settings: Settings, val counts: EventCounts)

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val history: HistoryRepository,
    private val files: BackupFiles,
    private val capturer: SnapshotCapturer,
) : ViewModel() {
    private val log = Logger("Settings")
    private val working = MutableStateFlow(false)
    private val pending = MutableStateFlow<PendingImport?>(null)
    private val sensing = MutableStateFlow(capturer.readiness())
    private val results = Channel<Outcome>(Channel.BUFFERED)

    val busy: StateFlow<Boolean> = working.asStateFlow()
    val import: StateFlow<PendingImport?> = pending.asStateFlow()
    val readiness: StateFlow<Readiness> = sensing.asStateFlow()
    val outcomes: Flow<Outcome> = results.receiveAsFlow()
    val state: StateFlow<SettingsState?> = combine(settings.settings, history.history) { settings, history ->
        SettingsState(settings, EventCounts(history?.answers.orEmpty().size, history?.swipes.orEmpty().size, history?.matches.orEmpty().size))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun change(transform: (Settings) -> Settings) {
        viewModelScope.launch { settings.update(transform) }
    }

    fun refreshReadiness() {
        sensing.value = capturer.readiness()
    }

    fun pick(launch: () -> Unit) {
        try {
            launch()
        } catch (e: ActivityNotFoundException) {
            log.w("No file picker", e)
            results.trySend(Outcome.Failed(e))
        }
    }

    fun suggestedName(kind: BackupKind): String = files.suggestedName(kind)

    fun save(uri: Uri, kind: BackupKind) = work {
        files.save(uri, history.export(), kind)
        Outcome.Saved
    }

    fun share(kind: BackupKind) = work { Outcome.Share(files.share(history.export(), kind), kind) }

    fun open(uri: Uri) = work {
        val backup = files.load(uri)
        pending.value = PendingImport(backup, history.preview(backup))
        null
    }

    fun confirmImport() {
        val import = pending.value ?: return
        pending.value = null
        work {
            history.merge(import.backup)
            Outcome.Imported(import.preview.fresh)
        }
    }

    fun cancelImport() {
        pending.value = null
    }

    fun erase() = work {
        history.clear()
        Outcome.Erased
    }

    private fun work(block: suspend () -> Outcome?) {
        if (!working.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                block()?.let { results.send(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.e("The backup work failed", e)
                results.send(Outcome.Failed(e))
            } finally {
                working.value = false
            }
        }
    }
}
