package io.github.kusl.statequiz.ui.match

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.HistoryRepository
import io.github.kusl.statequiz.domain.MatchRanking
import io.github.kusl.statequiz.domain.MatchVote
import io.github.kusl.statequiz.domain.Place
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.Selector
import io.github.kusl.statequiz.domain.SettingsRepository
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Matchup(val pool: Pool, val first: Place, val second: Place, val picked: Place? = null)

class MatchViewModel(
    private val atlas: Atlas,
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val state = MutableStateFlow<Matchup?>(null)
    val matchup: StateFlow<Matchup?> = state.asStateFlow()
    private var dealing: Job? = null

    init {
        viewModelScope.launch {
            settings.settings.map { it.matchPool }.distinctUntilChanged().collect { deal(it, 0) }
        }
    }

    fun pick(place: Place) {
        val current = state.value?.takeIf { it.picked == null } ?: return
        val other = if (place == current.first) current.second else current.first
        history.record(MatchVote(history.newId(), winner = place.id, loser = other.id))
        state.value = current.copy(picked = place)
        deal(current.pool, REVEAL_MILLIS)
    }

    fun skip() {
        state.value?.takeIf { it.picked == null }?.let { deal(it.pool, 0) }
    }

    fun choosePool(pool: Pool) {
        viewModelScope.launch { settings.update { it.copy(matchPool = pool) } }
    }

    private fun deal(pool: Pool, waitMillis: Long) {
        dealing?.cancel()
        dealing = viewModelScope.launch {
            val previous = state.value?.let { setOf(it.first.id, it.second.id) }
            val votes = history.history.value?.matches.orEmpty()
            val (first, second) = withContext(compute) {
                val standings = MatchRanking.rank(votes, clock()).associateBy { it.place }
                Selector.nextMatch(atlas.pool(pool), standings, random, previous)
            }
            delay(waitMillis)
            state.value = Matchup(pool, first, second)
        }
    }

    private companion object {
        const val REVEAL_MILLIS = 420L
    }
}
