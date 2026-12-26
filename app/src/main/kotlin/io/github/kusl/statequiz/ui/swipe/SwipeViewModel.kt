package io.github.kusl.statequiz.ui.swipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.HistoryRepository
import io.github.kusl.statequiz.domain.Place
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.Selector
import io.github.kusl.statequiz.domain.SettingsRepository
import io.github.kusl.statequiz.domain.SwipeRanking
import io.github.kusl.statequiz.domain.SwipeVote
import io.github.kusl.statequiz.logging.Logger
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class Deck(val pool: Pool, val top: Place, val next: Place, val turn: Int = 0, val canUndo: Boolean = false)

class SwipeViewModel(
    private val atlas: Atlas,
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private class Turn(val vote: SwipeVote, val place: Place)

    private val log = Logger("Swipe")
    private val state = MutableStateFlow<Deck?>(null)
    private val turns = ArrayDeque<Turn>()
    val deck: StateFlow<Deck?> = state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.settings.map { it.swipePool }.distinctUntilChanged().collect { pool ->
                turns.clear()
                val top = draw(pool, emptySet())
                state.value = Deck(pool, top, draw(pool, setOf(top.id)), (state.value?.turn ?: -1) + 1)
            }
        }
    }

    fun vote(liked: Boolean) {
        val deck = state.value ?: return
        val vote = SwipeVote(history.newId(), deck.top.id, liked)
        history.record(vote)
        turns += Turn(vote, deck.top)
        if (turns.size > UNDO_LIMIT) turns.removeFirst()
        state.value = deck.copy(
            top = deck.next,
            next = draw(deck.pool, setOf(deck.top.id, deck.next.id)),
            turn = deck.turn + 1,
            canUndo = true,
        )
    }

    fun undo() {
        val deck = state.value ?: return
        val last = turns.removeLastOrNull() ?: return
        history.retract(last.vote)
        val next = if (deck.top == last.place) deck.next else deck.top
        state.value = deck.copy(top = last.place, next = next, turn = deck.turn + 1, canUndo = turns.isNotEmpty())
    }

    fun choosePool(pool: Pool) {
        viewModelScope.launch { settings.update { it.copy(swipePool = pool) } }
    }

    private fun draw(pool: Pool, exclude: Set<String>): Place {
        val now = clock()
        val standings = SwipeRanking.rank(history.history.value?.swipes.orEmpty(), now).associateBy { it.place }
        return Selector.nextSwipe(atlas.pool(pool), standings, now, random, exclude).also { log.d("Next card in $pool is ${it.label}") }
    }

    private companion object {
        const val UNDO_LIMIT = 20
    }
}
