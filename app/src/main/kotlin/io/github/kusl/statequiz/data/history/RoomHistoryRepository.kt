package io.github.kusl.statequiz.data.history

import io.github.kusl.statequiz.domain.Backup
import io.github.kusl.statequiz.domain.ContextCapturer
import io.github.kusl.statequiz.domain.ContextSnapshot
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
import io.github.kusl.statequiz.logging.Logger
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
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
    private val log = Logger("History")
    private val pending = ConcurrentHashMap<Uuid7, Job>()
    private val database = Mutex()

    override val history: StateFlow<History?> = state.asStateFlow()
    override val failure: StateFlow<String?> = problem.asStateFlow()

    init {
        load()
    }

    fun load() {
        problem.value = null
        scope.launch { guarded("load the history") { database.withLock { reload() } } }
    }

    override fun newId(): Uuid7 = ids.next()

    override fun record(event: Event) {
        state.update { checkNotNull(it) { "History is not loaded" } + event }
        track(event) {
            guarded("save ${event.describe()}") {
                database.withLock { insert(listOf(Recorded(event))) }
                log.d("Saved ${event.describe()}")
                snapshot()?.toJson()?.let { context -> database.withLock { attach(event, context) } }
            }
        }
    }

    override fun retract(event: Event) {
        state.update { it?.minus(event) }
        val saving = pending[event.id]
        track(event) {
            saving?.cancelAndJoin()
            guarded("undo ${event.describe()}") {
                database.withLock { dao.remove(event.id.toString()) }
                log.d("Undid ${event.describe()}")
            }
        }
    }

    private suspend fun snapshot(): ContextSnapshot? = try {
        capturer.capture()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log.e("Could not record the context", e)
        null
    }

    private fun track(event: Event, block: suspend () -> Unit) {
        val job = scope.launch { block() }
        pending[event.id] = job
        job.invokeOnCompletion { pending.remove(event.id, job) }
    }

    private fun Event.describe() = "${javaClass.simpleName} $id"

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
            log.i("Merged a backup of ${backup.events.size} entries made by ${backup.appVersion}")
            reload()
        }
    }

    override suspend fun clear() {
        settle()
        database.withLock {
            dao.clear()
            log.i("Erased the history")
            state.value = History()
        }
    }

    override fun dismissFailure() {
        problem.value = null
    }

    private suspend fun settle() = pending.values.toList().joinAll()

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
        ).also { log.i("Loaded ${it.answers.size} answers, ${it.swipes.size} swipes and ${it.matches.size} matches") }
    }

    private suspend fun guarded(action: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.e("Could not $action", e)
            problem.value = e.message ?: e.javaClass.simpleName
        }
    }
}
