package io.github.kusl.statequiz.ui

import io.github.kusl.statequiz.FakeHistory
import io.github.kusl.statequiz.FakeSettings
import io.github.kusl.statequiz.START
import io.github.kusl.statequiz.answer
import io.github.kusl.statequiz.domain.Difficulty
import io.github.kusl.statequiz.domain.History
import io.github.kusl.statequiz.domain.MatchVote
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.Settings
import io.github.kusl.statequiz.domain.SwipeVote
import io.github.kusl.statequiz.domain.Topic
import io.github.kusl.statequiz.id
import io.github.kusl.statequiz.sampleAtlas
import io.github.kusl.statequiz.ui.match.MatchViewModel
import io.github.kusl.statequiz.ui.quiz.QuizViewModel
import io.github.kusl.statequiz.ui.ranks.Board
import io.github.kusl.statequiz.ui.ranks.Hint
import io.github.kusl.statequiz.ui.ranks.RanksViewModel
import io.github.kusl.statequiz.ui.ranks.Scope
import io.github.kusl.statequiz.ui.swipe.SwipeViewModel
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val atlas = sampleAtlas(states = 12, cities = 30)
    private val history = FakeHistory()
    private val settings = FakeSettings()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun quiz() = QuizViewModel(atlas, history, settings, Random(3)) { 0L }

    @Test
    fun quizRecordsOneAnswerPerQuestion() = runTest(dispatcher) {
        val quiz = quiz()
        val asked = checkNotNull(quiz.state.value)
        val question = checkNotNull(asked.round.question)
        quiz.next()
        assertEquals(question, quiz.state.value?.round?.question)
        quiz.answer(question.correct)
        quiz.answer(if (question.correct == question.first) question.second else question.first)
        val answered = checkNotNull(quiz.state.value)
        assertTrue(answered.round.correct)
        assertEquals(1, answered.score.streak)
        assertEquals(1, history.current.answers.size)
        quiz.next()
        assertFalse(checkNotNull(quiz.state.value).round.answered)
        assertNotEquals(question, quiz.state.value?.round?.question)
    }

    @Test
    fun scoreSurvivesRestart() = runTest(dispatcher) {
        history.history.value = History(answers = listOf(answer(1), answer(2, correct = false), answer(3)))
        val score = checkNotNull(quiz().state.value).score
        assertEquals(1, score.streak)
        assertEquals(3, score.answered)
    }

    @Test
    fun changingPoolDropsATopicItCannotUse() = runTest(dispatcher) {
        settings.settings.value = Settings(quizTopic = Topic.Admission)
        val quiz = quiz()
        assertEquals(Topic.Admission, quiz.state.value?.setup?.topic)
        quiz.choosePool(Pool.AllCities)
        val state = checkNotNull(quiz.state.value)
        assertEquals(Topic.Population, state.setup.topic)
        assertTrue(checkNotNull(state.round.question).first.isCity)
        quiz.chooseDifficulty(Difficulty.Adaptive)
        assertEquals(Difficulty.Adaptive, quiz.state.value?.setup?.difficulty)
    }

    @Test
    fun poolWithoutAnswersHasNoQuestion() = runTest(dispatcher) {
        settings.settings.value = Settings(quizPool = Pool.Territories)
        assertNull(checkNotNull(quiz().state.value).round.question)
    }

    @Test
    fun swipingMovesTheNextCardUp() = runTest(dispatcher) {
        val swipe = SwipeViewModel(atlas, history, settings, Random(4)) { 0L }
        val deck = checkNotNull(swipe.deck.value)
        assertNotEquals(deck.top, deck.next)
        swipe.vote(true)
        assertEquals(deck.next, swipe.deck.value?.top)
        assertEquals(deck.top.id, history.current.swipes.single().place)
        assertTrue(history.current.swipes.single().liked)
    }

    @Test
    fun matchRecordsTheWinnerAndDealsAgain() = runTest(dispatcher) {
        val match = MatchViewModel(atlas, history, settings, Random(5), { 0L }, dispatcher)
        val first = checkNotNull(match.matchup.value)
        match.pick(first.second)
        match.pick(first.first)
        assertEquals(first.second, match.matchup.value?.picked)
        val vote = history.current.matches.single()
        assertEquals(first.second.id, vote.winner)
        assertEquals(first.first.id, vote.loser)
        testScheduler.advanceUntilIdle()
        val next = checkNotNull(match.matchup.value)
        assertNull(next.picked)
        assertNotEquals(setOf(first.first, first.second), setOf(next.first, next.second))
    }

    @Test
    fun ranksSplitPlacesFromCitiesAndSearch() = runTest(dispatcher) {
        val swipe = SwipeViewModel(atlas, history, settings, Random(6)) { 0L }
        repeat(3) { swipe.vote(true) }
        swipe.choosePool(Pool.AllCities)
        swipe.vote(false)
        val ranks = RanksViewModel(atlas, history, { 0L }, dispatcher)
        backgroundScope.launch { ranks.state.collect { } }
        assertEquals(3, ranks.state.filterNotNull().first { it.query.scope == Scope.Places }.entries.size)
        ranks.show(Scope.Cities)
        assertEquals(1, ranks.state.filterNotNull().first { it.query.scope == Scope.Cities }.entries.size)
        ranks.show(Board.Explore)
        ranks.search("city 7")
        val found = ranks.state.filterNotNull().first { it.query.text == "city 7" }.entries
        assertEquals("City 7", found.first().place.name)
    }

    @Test
    fun undoBringsTheLastCardBack() = runTest(dispatcher) {
        val swipe = SwipeViewModel(atlas, history, settings, Random(7)) { 0L }
        val first = checkNotNull(swipe.deck.value)
        assertFalse(first.canUndo)
        swipe.vote(true)
        swipe.vote(false)
        swipe.undo()
        assertEquals(first.next, swipe.deck.value?.top)
        assertEquals(listOf(first.top.id), history.current.swipes.map { it.place })
        swipe.undo()
        val back = checkNotNull(swipe.deck.value)
        assertEquals(first.top, back.top)
        assertEquals(first.next, back.next)
        assertFalse(back.canUndo)
        assertTrue(history.current.swipes.isEmpty())
        swipe.undo()
        assertEquals(back, swipe.deck.value)
    }

    @Test
    fun undoBringsTheLastPairBackEvenDuringTheReveal() = runTest(dispatcher) {
        val match = MatchViewModel(atlas, history, settings, Random(8), { 0L }, dispatcher)
        val first = checkNotNull(match.matchup.value)
        match.pick(first.first)
        match.undo()
        testScheduler.advanceUntilIdle()
        assertEquals(first, match.matchup.value)
        assertTrue(history.current.matches.isEmpty())
        match.pick(first.second)
        testScheduler.advanceUntilIdle()
        assertTrue(checkNotNull(match.matchup.value).canUndo)
        match.choosePool(Pool.AllCities)
        testScheduler.advanceUntilIdle()
        assertFalse(checkNotNull(match.matchup.value).canUndo)
        match.undo()
        assertEquals(1, history.current.matches.size)
    }

    @Test
    fun tiedPlacesShareARankAndAHint() = runTest(dispatcher) {
        val swipes = listOf("AA", "AB", "AC", "AD").mapIndexed { index, place -> SwipeVote(id(index), place, true) } + SwipeVote(id(9), "AE", false)
        history.history.value = History(swipes = swipes)
        val ranks = RanksViewModel(atlas, history, { START + 1_000 }, dispatcher)
        backgroundScope.launch { ranks.state.collect { } }
        val tied = ranks.state.filterNotNull().first()
        assertEquals(listOf(1, 1, 1, 1, 5), tied.entries.map { it.rank })
        assertTrue(tied.entries.all { it.medal == null })
        assertEquals(Hint.TiedLikes, tied.hint)
        history.history.value = History(swipes = swipes, matches = listOf(MatchVote(id(10), "AC", "AB")))
        ranks.show(Board.Matches)
        val matches = ranks.state.filterNotNull().first { it.query.board == Board.Matches }
        assertEquals(listOf("AC", "AB"), matches.entries.map { it.place.id })
        assertEquals(listOf(1, 2), matches.entries.map { it.medal })
        assertEquals(Hint.EarlyMatches, matches.hint)
        val settled = List(60) { MatchVote(id(20 + it), "A${'A' + it % 3}", "A${'D' + it % 3}") }
        history.history.value = History(matches = settled)
        assertNull(ranks.state.filterNotNull().first { it.entries.size == 6 }.hint)
    }
}
