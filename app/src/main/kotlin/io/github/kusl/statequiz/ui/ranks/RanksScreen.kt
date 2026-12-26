package io.github.kusl.statequiz.ui.ranks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kusl.statequiz.R
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.UnitSystem
import io.github.kusl.statequiz.domain.decimal
import io.github.kusl.statequiz.domain.signed
import io.github.kusl.statequiz.feedback.FeedbackEvent
import io.github.kusl.statequiz.feedback.FeedbackIconButton
import io.github.kusl.statequiz.feedback.rememberFeedbackClick
import io.github.kusl.statequiz.ui.components.AppIcons
import io.github.kusl.statequiz.ui.components.CardShape
import io.github.kusl.statequiz.ui.components.Chevron
import io.github.kusl.statequiz.ui.components.ChoiceChip
import io.github.kusl.statequiz.ui.components.FactList
import io.github.kusl.statequiz.ui.components.OutlineArt
import io.github.kusl.statequiz.ui.components.facts
import io.github.kusl.statequiz.ui.components.focusRing
import io.github.kusl.statequiz.ui.components.subtitle
import io.github.kusl.statequiz.ui.theme.LocalVerdictColors

@Composable
fun RanksScreen(viewModel: RanksViewModel, atlas: Atlas, units: UnitSystem, modifier: Modifier = Modifier) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Board.entries.forEachIndexed { index, board ->
                    SegmentedButton(
                        selected = query.board == board,
                        onClick = rememberFeedbackClick(FeedbackEvent.Toggle) { viewModel.show(board) },
                        shape = SegmentedButtonDefaults.itemShape(index, Board.entries.size),
                        icon = { },
                        modifier = Modifier.testTag("board-${board.name}"),
                    ) { Text(stringResource(board.title), maxLines = 1, autoSize = TabSize) }
                }
            }
            if (query.board == Board.Explore) SearchField(query.text, viewModel::search)
            if (query.board != Board.Explore || query.text.isBlank()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(stringResource(R.string.pools_places), query.scope == Scope.Places, "scope-places") { viewModel.show(Scope.Places) }
                    ChoiceChip(stringResource(R.string.pools_cities), query.scope == Scope.Cities, "scope-cities") { viewModel.show(Scope.Cities) }
                }
            }
        }
        val current = state ?: return@Column
        if (current.entries.isEmpty()) {
            Empty(current.query.board)
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize().testTag("ranks"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            current.hint?.let { hint ->
                item(key = hint) {
                    Text(
                        stringResource(if (hint == Hint.TiedLikes) R.string.hint_tied else R.string.hint_early),
                        Modifier.testTag("hint"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(current.entries, key = { it.place.id }) { entry ->
                EntryCard(atlas, entry, current, units, expanded == entry.place.id) {
                    expanded = entry.place.id.takeUnless { it == expanded }
                }
            }
        }
    }
}

private val TabSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 0.5.sp)

private val RankSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 16.sp, stepSize = 0.5.sp)

private val Board.title: Int
    get() = when (this) {
        Board.Swipes -> R.string.board_swipes
        Board.Matches -> R.string.board_matches
        Board.Explore -> R.string.board_explore
    }

@Composable
private fun SearchField(text: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = text,
        onValueChange = onChange,
        placeholder = { Text(stringResource(R.string.explore_hint)) },
        leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                FeedbackIconButton({ onChange("") }) { Icon(AppIcons.Close, stringResource(R.string.explore_clear)) }
            }
        },
        singleLine = true,
        shape = CircleShape,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        modifier = Modifier.fillMaxWidth().testTag("search"),
    )
}

@Composable
private fun Empty(board: Board) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            stringResource(
                when (board) {
                    Board.Swipes -> R.string.empty_swipes
                    Board.Matches -> R.string.empty_matches
                    Board.Explore -> R.string.empty_explore
                },
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun EntryCard(atlas: Atlas, entry: Entry, state: RanksState, units: UnitSystem, expanded: Boolean, onToggle: () -> Unit) {
    val description = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)
    Surface(
        onClick = rememberFeedbackClick(onClick = onToggle),
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .focusRing()
            .semantics { stateDescription = description }
            .testTag("entry-${entry.place.id}"),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (entry.rank == null) {
                    OutlineArt(atlas, entry.place, Modifier.size(44.dp))
                } else {
                    Medal(entry)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(entry.place.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        entry.place.subtitle(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                scoreText(entry, state.query.board)?.let {
                    Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                Chevron(expanded)
            }
            share(entry, state)?.let { Meter(it) }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlineArt(atlas, entry.place, Modifier.fillMaxWidth().height(150.dp))
                    FactList(personal(entry) + facts(atlas, entry.place, units))
                }
            }
        }
    }
}

private fun scoreText(entry: Entry, board: Board): String? = when (board) {
    Board.Swipes -> entry.swipe?.let { "${it.percent}%" }
    Board.Matches -> entry.match?.let { signed(it.score, 0) }
    Board.Explore -> null
}

private fun share(entry: Entry, state: RanksState): Float? = when (state.query.board) {
    Board.Swipes -> entry.swipe?.score?.toFloat()
    Board.Matches -> entry.match?.let { if (state.leader > 0) ((it.score / state.leader + 1) / 2).toFloat() else 0.5f }
    Board.Explore -> null
}

@Composable
private fun personal(entry: Entry): List<Pair<String, String>> = listOfNotNull(
    entry.swipe?.let {
        stringResource(R.string.board_swipes) to stringResource(
            R.string.swipe_record,
            pluralStringResource(R.plurals.likes, it.likes, it.likes),
            pluralStringResource(R.plurals.passes, it.passes, it.passes),
        )
    },
    entry.match?.let {
        stringResource(R.string.board_matches) to stringResource(
            R.string.match_record,
            pluralStringResource(R.plurals.wins, it.wins, it.wins),
            pluralStringResource(R.plurals.losses, it.losses, it.losses),
        )
    },
    entry.match?.let {
        stringResource(R.string.fact_rating) to stringResource(
            R.string.rating_range,
            decimal(it.rating.rating, 0),
            decimal(it.rating.deviation * 2, 0),
        )
    },
)

@Composable
private fun Medal(entry: Entry) {
    val verdict = LocalVerdictColors.current
    val color = when (entry.medal) {
        1 -> verdict.gold
        2 -> verdict.silver
        3 -> verdict.bronze
        else -> Color.Transparent
    }
    val content = when {
        entry.medal == null -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> verdict.right.onAccent
    }
    Box(Modifier.size(44.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Text(
            if (entry.sharing > 1) "=${entry.rank}" else "${entry.rank}",
            style = MaterialTheme.typography.titleMedium,
            color = content,
            maxLines = 1,
            autoSize = RankSize,
        )
    }
}

@Composable
private fun Meter(share: Float) {
    Box(
        Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Box(Modifier.fillMaxWidth(share.coerceIn(0.02f, 1f)).fillMaxHeight().background(MaterialTheme.colorScheme.primary, CircleShape))
    }
}
