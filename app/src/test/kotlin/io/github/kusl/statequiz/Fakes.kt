package io.github.kusl.statequiz

import androidx.core.content.FileProvider
import io.github.kusl.statequiz.domain.Backup
import io.github.kusl.statequiz.domain.Event
import io.github.kusl.statequiz.domain.EventCounts
import io.github.kusl.statequiz.domain.History
import io.github.kusl.statequiz.domain.HistoryRepository
import io.github.kusl.statequiz.domain.ImportPreview
import io.github.kusl.statequiz.domain.Recorded
import io.github.kusl.statequiz.domain.Settings
import io.github.kusl.statequiz.domain.SettingsRepository
import io.github.kusl.statequiz.domain.Uuid7
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.robolectric.util.ReflectionHelpers

fun forgetFileProviderFolders() = ReflectionHelpers.getStaticField<MutableMap<*, *>>(FileProvider::class.java, "sCache").clear()

class FakeSettings(initial: Settings = Settings()) : SettingsRepository {
    override val settings = MutableStateFlow(initial)

    override suspend fun update(transform: (Settings) -> Settings) = settings.update(transform)
}

class FakeHistory(initial: History = History()) : HistoryRepository {
    private var issued = 0
    override val history = MutableStateFlow<History?>(initial)
    override val failure = MutableStateFlow<String?>(null)
    val current: History get() = checkNotNull(history.value)

    override fun newId(): Uuid7 = id(1_000 + issued++)

    override fun record(event: Event) {
        history.value = current + event
    }

    override fun retract(event: Event) {
        history.value = current - event
    }

    override suspend fun export() = Backup(newId(), "test", current.events.map { Recorded(it) })

    override suspend fun preview(backup: Backup) = ImportPreview(EventCounts(0, 0, 0), backup.events.size)

    override suspend fun merge(backup: Backup) = backup.events.forEach { record(it.event) }

    override suspend fun clear() {
        history.value = History()
    }

    override fun dismissFailure() {
        failure.value = null
    }
}
