package io.github.kusl.statequiz.ui.swipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.HistoryRepository
import io.github.kusl.statequiz.domain.Place
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.Selector
import io.github.kusl.statequiz.domain.SettingsRepository
import io.github.kusl.statequiz.domain.SwipeVote
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class Deck(val pool: Pool, val top: Place, val next: Place, val turn: Int = 0)

class SwipeViewModel(
    private val atlas: Atlas,
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val state = MutableStateFlow<Deck?>(null)
    val deck: StateFlow<Deck?> = state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.settings.map { it.swipePool }.distinctUntilChanged().collect { pool ->
                val top = draw(pool, emptySet())
                state.value = Deck(pool, top, draw(pool, setOf(top.id)), (state.value?.turn ?: -1) + 1)
            }
        }
    }

    fun vote(liked: Boolean) {
        val deck = state.value ?: return
        history.record(SwipeVote(history.newId(), deck.top.id, liked))
        state.value = deck.copy(top = deck.next, next = draw(deck.pool, setOf(deck.top.id, deck.next.id)), turn = deck.turn + 1)
    }

    fun choosePool(pool: Pool) {
        viewModelScope.launch { settings.update { it.copy(swipePool = pool) } }
    }

    private fun draw(pool: Pool, exclude: Set<String>): Place {
        val lastSeen = history.history.value?.swipes.orEmpty().associate { it.place to it.at }
        return Selector.nextSwipe(atlas.pool(pool), lastSeen, clock(), random, exclude)
    }
}
