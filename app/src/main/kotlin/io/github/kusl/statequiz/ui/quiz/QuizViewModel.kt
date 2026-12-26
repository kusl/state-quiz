package io.github.kusl.statequiz.ui.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kusl.statequiz.domain.AdaptiveLevel
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.Difficulty
import io.github.kusl.statequiz.domain.History
import io.github.kusl.statequiz.domain.HistoryRepository
import io.github.kusl.statequiz.domain.Place
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.Question
import io.github.kusl.statequiz.domain.QuestionMaker
import io.github.kusl.statequiz.domain.QuizAnswer
import io.github.kusl.statequiz.domain.Score
import io.github.kusl.statequiz.domain.Settings
import io.github.kusl.statequiz.domain.SettingsRepository
import io.github.kusl.statequiz.domain.Topic
import io.github.kusl.statequiz.logging.Logger
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class QuizSetup(val pool: Pool, val topic: Topic, val difficulty: Difficulty) {
    val topics: List<Topic> get() = Topic.forPool(pool)
}

data class Round(val question: Question?, val chosen: Place? = null) {
    val answered: Boolean get() = chosen != null
    val correct: Boolean get() = chosen != null && chosen == question?.correct
}

data class QuizState(val setup: QuizSetup, val round: Round, val score: Score, val level: AdaptiveLevel)

class QuizViewModel(
    private val atlas: Atlas,
    private val history: HistoryRepository,
    private val settings: SettingsRepository,
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::nanoTime,
) : ViewModel() {
    private class Table(val setup: QuizSetup, val maker: QuestionMaker)

    private val log = Logger("Quiz")
    private val setup = MutableStateFlow<QuizSetup?>(null)
    private val round = MutableStateFlow(Round(null))
    private val recent = ArrayDeque<Set<String>>()
    private var table: Table? = null
    private var askedAt = 0L

    val state: StateFlow<QuizState?> = combine(setup, round, history.history) { setup, round, history ->
        if (setup == null || history == null) {
            null
        } else {
            QuizState(setup, round, Score.replay(history.answers), AdaptiveLevel.replay(history.answers, setup.pool.isCities))
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            settings.settings.map(::setupOf).distinctUntilChanged().collect {
                setup.value = it
                ask(it)
            }
        }
    }

    fun answer(place: Place) {
        val setup = setup.value ?: return
        val question = round.value.takeUnless { it.answered }?.question ?: return
        round.value = Round(question, place)
        history.record(
            QuizAnswer(
                id = history.newId(),
                pool = setup.pool,
                topic = question.topic,
                difficulty = setup.difficulty,
                separation = question.separation,
                first = question.first.id,
                second = question.second.id,
                chosen = place.id,
                correct = question.correct.id,
                responseMillis = ((clock() - askedAt) / 1_000_000).coerceAtLeast(0),
            ),
        )
    }

    fun next() {
        val setup = setup.value ?: return
        if (round.value.answered) ask(setup)
    }

    fun choosePool(pool: Pool) = change { it.copy(quizPool = pool, quizTopic = it.quizTopic.takeIf(Topic.forPool(pool)::contains) ?: Topic.Population) }

    fun chooseTopic(topic: Topic) = change { it.copy(quizTopic = topic) }

    fun chooseDifficulty(difficulty: Difficulty) = change { it.copy(quizDifficulty = difficulty) }

    private fun change(transform: (Settings) -> Settings) {
        viewModelScope.launch { settings.update(transform) }
    }

    private fun setupOf(settings: Settings) = QuizSetup(
        settings.quizPool,
        settings.quizTopic.takeIf(Topic.forPool(settings.quizPool)::contains) ?: Topic.Population,
        settings.quizDifficulty,
    )

    private fun ask(setup: QuizSetup) {
        val current = table?.takeIf { it.setup.pool == setup.pool && it.setup.topic == setup.topic }
            ?: Table(setup, QuestionMaker(atlas.pool(setup.pool), setup.topic)).also {
                table = it
                recent.clear()
            }
        val band = if (setup.difficulty == Difficulty.Adaptive) {
            AdaptiveLevel.replay((history.history.value ?: History()).answers, setup.pool.isCities).band
        } else {
            setup.difficulty.band
        }
        val question = if (current.maker.isPlayable) current.maker.next(band, recent, random) else null
        if (question != null) {
            recent += question.key
            if (recent.size > REMEMBERED) recent.removeFirst()
            val gap = String.format(Locale.ROOT, "%.3f", question.separation)
            log.d("Asked ${setup.topic} in ${setup.pool} at ${setup.difficulty}, ${question.first.label} or ${question.second.label}, separation $gap")
        } else {
            log.w("No ${setup.topic} question is possible in ${setup.pool}")
        }
        askedAt = clock()
        round.value = Round(question)
    }

    private companion object {
        const val REMEMBERED = 20
    }
}
