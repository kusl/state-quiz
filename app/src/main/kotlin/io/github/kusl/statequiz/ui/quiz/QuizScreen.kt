package io.github.kusl.statequiz.ui.quiz

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kusl.statequiz.R
import io.github.kusl.statequiz.domain.AdaptiveLevel
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.Difficulty
import io.github.kusl.statequiz.domain.Place
import io.github.kusl.statequiz.domain.Question
import io.github.kusl.statequiz.domain.Score
import io.github.kusl.statequiz.domain.UnitSystem
import io.github.kusl.statequiz.domain.whole
import io.github.kusl.statequiz.feedback.FeedbackButton
import io.github.kusl.statequiz.feedback.FeedbackEvent
import io.github.kusl.statequiz.feedback.LocalFeedback
import io.github.kusl.statequiz.ui.components.AppIcons
import io.github.kusl.statequiz.ui.components.CardShape
import io.github.kusl.statequiz.ui.components.ChipGroup
import io.github.kusl.statequiz.ui.components.ChoiceChip
import io.github.kusl.statequiz.ui.components.LabelSize
import io.github.kusl.statequiz.ui.components.LocalCelebration
import io.github.kusl.statequiz.ui.components.MenuChip
import io.github.kusl.statequiz.ui.components.OptionSheet
import io.github.kusl.statequiz.ui.components.OutlineArt
import io.github.kusl.statequiz.ui.components.PlaceHeading
import io.github.kusl.statequiz.ui.components.PoolChoices
import io.github.kusl.statequiz.ui.components.ValueSize
import io.github.kusl.statequiz.ui.components.facts
import io.github.kusl.statequiz.ui.components.focusRing
import io.github.kusl.statequiz.ui.components.shortcuts
import io.github.kusl.statequiz.ui.question
import io.github.kusl.statequiz.ui.summary
import io.github.kusl.statequiz.ui.theme.LocalReduceMotion
import io.github.kusl.statequiz.ui.theme.LocalVerdictColors
import io.github.kusl.statequiz.ui.title

private enum class Menu { Pool, Topic, Difficulty }

@Composable
fun QuizScreen(viewModel: QuizViewModel, atlas: Atlas, units: UnitSystem, modifier: Modifier = Modifier) {
    val current by viewModel.state.collectAsStateWithLifecycle()
    val state = current ?: return
    val feedback = LocalFeedback.current
    val celebration = LocalCelebration.current
    val streakMessage = stringResource(R.string.quiz_streak, state.score.streak + 1)
    var menu by remember { mutableStateOf<Menu?>(null) }

    fun choose(place: Place) {
        val question = state.round.question ?: return
        if (state.round.answered) return
        val correct = place == question.correct
        val milestone = correct && Score.isMilestone(state.score.streak + 1)
        feedback.perform(if (milestone) FeedbackEvent.Milestone else if (correct) FeedbackEvent.Correct else FeedbackEvent.Incorrect)
        if (milestone) celebration.celebrate(streakMessage)
        viewModel.answer(place)
    }

    fun handle(key: Key): Boolean {
        val question = state.round.question ?: return false
        when (key) {
            Key.One -> choose(question.first)
            Key.Two -> choose(question.second)
            Key.N, Key.Enter -> if (state.round.answered) viewModel.next() else return false
            else -> return false
        }
        return true
    }

    val scroll = rememberScrollState()
    LaunchedEffect(state.round.question) { scroll.scrollTo(0) }

    BoxWithConstraints(modifier.fillMaxSize().shortcuts { handle(it) }) {
        val artHeight = (maxHeight * 0.22f).coerceIn(96.dp, 200.dp)
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ScoreBar(state.score)
                SetupChips(state, atlas) { menu = it }
                val question = state.round.question
                if (question == null) {
                    Text(stringResource(R.string.quiz_not_enough), style = MaterialTheme.typography.bodyLarge)
                } else {
                    Text(
                        stringResource(question.topic.question),
                        Modifier.fillMaxWidth().semantics { heading() }.testTag("question"),
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                    )
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(question.first, question.second).forEachIndexed { index, place ->
                            ContenderCard(
                                atlas, question, place, state.round.chosen, units, artHeight,
                                Modifier.weight(1f).fillMaxHeight().testTag("answer-${index + 1}"),
                            ) { choose(place) }
                        }
                    }
                    if (state.round.answered) {
                        val entrance = remember(question) { MutableTransitionState(false).apply { targetState = true } }
                        AnimatedVisibility(entrance, enter = fadeIn()) {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Verdict(question, state.round.correct)
                                Comparison(atlas, question, units)
                            }
                        }
                    }
                }
            }
            if (state.round.answered) {
                FeedbackButton(
                    viewModel::next,
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 56.dp).testTag("next"),
                ) {
                    Text(stringResource(R.string.quiz_next), style = MaterialTheme.typography.titleMedium)
                    Icon(AppIcons.ArrowRight, contentDescription = null, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }

    menu?.let { SetupSheet(it, state.setup, atlas, viewModel) { menu = null } }
}

@Composable
private fun ScoreBar(score: Score) {
    Surface(shape = CardShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp)) {
            Stat(stringResource(R.string.quiz_score), whole(score.points.toLong()), Modifier.weight(1f))
            Stat(stringResource(R.string.quiz_streak_label), whole(score.streak.toLong()), Modifier.weight(1f))
            Stat(stringResource(R.string.quiz_best), whole(score.bestStreak.toLong()), Modifier.weight(1f))
            Stat(
                stringResource(R.string.quiz_accuracy),
                if (score.answered == 0) "–" else "${(score.accuracy * 100).toInt()}%",
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, autoSize = ValueSize)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, autoSize = LabelSize)
    }
}

@Composable
private fun SetupChips(state: QuizState, atlas: Atlas, open: (Menu) -> Unit) {
    val setup = state.setup
    val difficulty = if (setup.difficulty == Difficulty.Adaptive) {
        stringResource(R.string.difficulty_level, stringResource(setup.difficulty.title), state.level.step, AdaptiveLevel.STEPS)
    } else {
        stringResource(setup.difficulty.title)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MenuChip(setup.pool.title(atlas), "menu-pool") { open(Menu.Pool) }
        MenuChip(stringResource(setup.topic.title), "menu-topic") { open(Menu.Topic) }
        MenuChip(difficulty, "menu-difficulty") { open(Menu.Difficulty) }
    }
}

@Composable
private fun SetupSheet(menu: Menu, setup: QuizSetup, atlas: Atlas, viewModel: QuizViewModel, onDismiss: () -> Unit) {
    OptionSheet(onDismiss) {
        when (menu) {
            Menu.Pool -> PoolChoices(atlas, setup.pool) {
                viewModel.choosePool(it)
                onDismiss()
            }
            Menu.Topic -> ChipGroup(stringResource(R.string.quiz_topic)) {
                setup.topics.forEach { topic ->
                    ChoiceChip(stringResource(topic.title), topic == setup.topic, "topic-${topic.name}") {
                        viewModel.chooseTopic(topic)
                        onDismiss()
                    }
                }
            }
            Menu.Difficulty -> {
                ChipGroup(stringResource(R.string.quiz_difficulty)) {
                    Difficulty.entries.forEach { difficulty ->
                        ChoiceChip(stringResource(difficulty.title), difficulty == setup.difficulty, "difficulty-${difficulty.name}") {
                            viewModel.chooseDifficulty(difficulty)
                            onDismiss()
                        }
                    }
                }
                Difficulty.entries.forEach {
                    Text(
                        stringResource(R.string.difficulty_explained, stringResource(it.title), stringResource(it.summary)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ContenderCard(
    atlas: Atlas,
    question: Question,
    place: Place,
    chosen: Place?,
    units: UnitSystem,
    artHeight: Dp,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val verdict = LocalVerdictColors.current
    val reduceMotion = LocalReduceMotion.current
    val answered = chosen != null
    val right = answered && place == question.correct
    val wrong = chosen == place && !right
    val container = when {
        right -> verdict.right.container
        wrong -> verdict.wrong.container
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val content = when {
        right -> verdict.right.onContainer
        wrong -> verdict.wrong.onContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val border = when {
        right -> verdict.right.accent
        wrong -> verdict.wrong.accent
        else -> Color.Transparent
    }
    val shake = remember(question) { Animatable(0f) }
    LaunchedEffect(wrong) {
        if (wrong && !reduceMotion) {
            shake.animateTo(0f, keyframes { durationMillis = 360; -14f at 60; 12f at 130; -8f at 200; 5f at 280 })
        }
    }
    Surface(
        onClick = onClick,
        enabled = !answered,
        shape = CardShape,
        color = container,
        contentColor = content,
        border = BorderStroke(2.dp, border),
        modifier = modifier.graphicsLayer { translationX = shake.value.dp.toPx() / 2 }.focusRing(),
    ) {
        Column(
            Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlineArt(atlas, place, Modifier.fillMaxWidth().height(artHeight))
            PlaceHeading(place)
            if (answered) {
                Text(
                    question.topic.format(place, units).orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                if (right || wrong) {
                    Icon(
                        if (right) AppIcons.Check else AppIcons.Close,
                        contentDescription = stringResource(if (right) R.string.quiz_right_answer else R.string.quiz_your_answer),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Verdict(question: Question, correct: Boolean) {
    val tone = if (correct) LocalVerdictColors.current.right else LocalVerdictColors.current.wrong
    val closeness = when (Difficulty.ofSeparation(question.separation)) {
        Difficulty.Expert -> R.string.gap_razor
        Difficulty.Hard -> R.string.gap_close
        Difficulty.Medium -> R.string.gap_clear
        else -> R.string.gap_wide
    }
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(question) { view.bringIntoView() }
    Surface(
        Modifier.fillMaxWidth().bringIntoViewRequester(view).testTag("verdict").semantics { liveRegion = LiveRegionMode.Polite },
        shape = CardShape,
        color = tone.container,
        contentColor = tone.onContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (correct) stringResource(R.string.quiz_correct) else stringResource(R.string.quiz_incorrect, question.correct.label),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(closeness), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Comparison(atlas: Atlas, question: Question, units: UnitSystem) {
    val first = facts(atlas, question.first, units).toMap()
    val second = facts(atlas, question.second, units).toMap()
    Surface(shape = CardShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            (first.keys + second.keys).forEach { label ->
                Column(Modifier.semantics(mergeDescendants = true) { }) {
                    Text(
                        label,
                        Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(first, second).forEach { side ->
                            Text(side[label] ?: "–", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
