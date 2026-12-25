package io.github.kusl.statequiz.data.history

import android.util.Log
import io.github.kusl.statequiz.domain.Backup
import io.github.kusl.statequiz.domain.ContextCapturer
import io.github.kusl.statequiz.domain.Event
import io.github.kusl.statequiz.domain.EventCounts
import io.github.kusl.statequiz.domain.History
import io.github.kusl.statequiz.domain.HistoryRepository
import io.github.kusl.statequiz.domain.ImportPreview
import io.github.kusl.statequiz.domain.MatchVote
import io.github.kusl.statequiz.domain.QuizAnswer
import io.github.kusl.statequiz.domain.Recorded
import io.github.kusl.statequiz.domain.SwipeVote
import io.github.kusl.statequiz.domain.Uuid7
import io.github.kusl.statequiz.domain.Uuid7Generator
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RoomHistoryRepository(
    private val dao: HistoryDao,
    private val ids: Uuid7Generator,
    private val appVersion: String,
    private val scope: CoroutineScope,
    private val capturer: ContextCapturer,
) : HistoryRepository {
    private val state = MutableStateFlow<History?>(null)
    private val problem = MutableStateFlow<String?>(null)
    private val pending = ConcurrentHashMap.newKeySet<Job>()
    private val database = Mutex()

    override val history: StateFlow<History?> = state.asStateFlow()
    override val failure: StateFlow<String?> = problem.asStateFlow()

    init {
        scope.launch { guarded { database.withLock { reload() } } }
    }

    override fun newId(): Uuid7 = ids.next()

    override fun record(event: Event) {
        state.update { checkNotNull(it) { "History is not loaded" } + event }
        val job = scope.launch {
            guarded {
                database.withLock { insert(listOf(Recorded(event))) }
                capturer.capture()?.toJson()?.let { context -> database.withLock { attach(event, context) } }
            }
        }
        pending += job
        job.invokeOnCompletion { pending -= job }
    }

    override suspend fun export(): Backup {
        settle()
        return database.withLock { Backup(ids.next(), appVersion, stored()) }
    }

    override suspend fun preview(backup: Backup): ImportPreview {
        val known = state.value?.events.orEmpty().mapTo(HashSet()) { it.id }
        val fresh = backup.events.map { it.event }.distinctBy { it.id }.filterNot { it.id in known }
        val counts = EventCounts(fresh.count { it is QuizAnswer }, fresh.count { it is SwipeVote }, fresh.count { it is MatchVote })
        return ImportPreview(counts, backup.events.size - counts.total)
    }

    override suspend fun merge(backup: Backup) {
        settle()
        database.withLock {
            insert(backup.events)
            reload()
        }
    }

    override suspend fun clear() {
        settle()
        database.withLock {
            dao.clear()
            state.value = History()
        }
    }

    override fun dismissFailure() {
        problem.value = null
    }

    private suspend fun settle() = pending.toList().joinAll()

    private suspend fun insert(events: List<Recorded<Event>>) = HistoryRows(events).run { dao.add(answers, swipes, matches) }

    private suspend fun attach(event: Event, context: String) = when (event) {
        is QuizAnswer -> dao.attachToAnswer(event.id.toString(), context)
        is SwipeVote -> dao.attachToSwipe(event.id.toString(), context)
        is MatchVote -> dao.attachToMatch(event.id.toString(), context)
    }

    private suspend fun stored(): List<Recorded<Event>> =
        dao.answers().map { it.toRecorded() } + dao.swipes().map { it.toRecorded() } + dao.matches().map { it.toRecorded() }

    private suspend fun reload() {
        state.value = History(
            dao.answers().map { it.toEvent() },
            dao.swipes().map { it.toEvent() },
            dao.matches().map { it.toEvent() },
        )
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("StateQuiz", "History access failed", e)
            problem.value = e.message ?: e.javaClass.simpleName
        }
    }
}
