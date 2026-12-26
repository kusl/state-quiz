package io.github.kusl.statequiz.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface SettingsRepository {
    val settings: Flow<Settings>
    suspend fun update(transform: (Settings) -> Settings)
}

data class ImportPreview(val fresh: EventCounts, val known: Int)

interface HistoryRepository {
    val history: StateFlow<History?>
    val failure: StateFlow<String?>
    fun newId(): Uuid7
    fun record(event: Event)
    fun retract(event: Event)
    suspend fun export(): Backup
    suspend fun preview(backup: Backup): ImportPreview
    suspend fun merge(backup: Backup)
    suspend fun clear()
    fun dismissFailure()
}

fun interface ContextCapturer {
    suspend fun capture(): ContextSnapshot?
}
