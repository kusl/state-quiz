package io.github.kusl.statequiz.ui.ranks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.HistoryRepository
import io.github.kusl.statequiz.domain.MatchRanking
import io.github.kusl.statequiz.domain.MatchStanding
import io.github.kusl.statequiz.domain.Place
import io.github.kusl.statequiz.domain.SwipeRanking
import io.github.kusl.statequiz.domain.SwipeStanding
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class Board { Swipes, Matches, Explore }

enum class Scope { Places, Cities }

data class Query(val board: Board = Board.Swipes, val scope: Scope = Scope.Places, val text: String = "")

data class Entry(val rank: Int?, val place: Place, val swipe: SwipeStanding? = null, val match: MatchStanding? = null)

data class RanksState(val query: Query, val entries: List<Entry>, val leader: Double)

class RanksViewModel(
    private val atlas: Atlas,
    history: HistoryRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val choices = MutableStateFlow(Query())
    val query: StateFlow<Query> = choices

    private val standings = history.history.filterNotNull()
        .distinctUntilChangedBy { it.swipes to it.matches }
        .map { SwipeRanking.rank(it.swipes, clock()) to MatchRanking.rank(it.matches, clock()) }

    val state: StateFlow<RanksState?> = combine(choices, standings) { query, (swipes, matches) -> build(query, swipes, matches) }
        .flowOn(compute)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun show(board: Board) {
        choices.value = choices.value.copy(board = board)
    }

    fun show(scope: Scope) {
        choices.value = choices.value.copy(scope = scope)
    }

    fun search(text: String) {
        choices.value = choices.value.copy(text = text)
    }

    private fun build(query: Query, swipes: List<SwipeStanding>, matches: List<MatchStanding>): RanksState {
        val swipeById = swipes.associateBy { it.place }
        val matchById = matches.associateBy { it.place }
        fun entry(rank: Int?, place: Place) = Entry(rank, place, swipeById[place.id], matchById[place.id])
        fun ranked(ids: List<String>) = ids
            .mapNotNull(atlas::get)
            .filter { it.isCity == (query.scope == Scope.Cities) }
            .mapIndexed { index, place -> entry(index + 1, place) }

        val entries = when (query.board) {
            Board.Swipes -> ranked(swipes.map { it.place })
            Board.Matches -> ranked(matches.map { it.place })
            Board.Explore -> explore(query).map { entry(null, it) }
        }
        val leader = if (query.board == Board.Matches) entries.maxOfOrNull { abs(it.match?.score ?: 0.0) } ?: 0.0 else 1.0
        return RanksState(query, entries, leader)
    }

    private fun explore(query: Query): List<Place> = if (query.text.isBlank()) {
        if (query.scope == Scope.Cities) atlas.cities.take(EXPLORED_CITIES) else atlas.jurisdictions
    } else {
        atlas.search(query.text)
    }

    private companion object {
        const val EXPLORED_CITIES = 100
    }
}
