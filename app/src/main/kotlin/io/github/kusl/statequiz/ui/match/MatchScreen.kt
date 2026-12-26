package io.github.kusl.statequiz.ui.match

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kusl.statequiz.R
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.Place
import io.github.kusl.statequiz.feedback.FeedbackEvent
import io.github.kusl.statequiz.feedback.FeedbackTextButton
import io.github.kusl.statequiz.feedback.LocalFeedback
import io.github.kusl.statequiz.ui.components.CardShape
import io.github.kusl.statequiz.ui.components.MenuChip
import io.github.kusl.statequiz.ui.components.OptionSheet
import io.github.kusl.statequiz.ui.components.OutlineArt
import io.github.kusl.statequiz.ui.components.PlaceHeading
import io.github.kusl.statequiz.ui.components.PoolChoices
import io.github.kusl.statequiz.ui.components.focusRing
import io.github.kusl.statequiz.ui.components.shortcuts
import io.github.kusl.statequiz.ui.theme.LocalReduceMotion
import io.github.kusl.statequiz.ui.title

@Composable
fun MatchScreen(viewModel: MatchViewModel, atlas: Atlas, modifier: Modifier = Modifier) {
    val current by viewModel.matchup.collectAsStateWithLifecycle()
    val matchup = current ?: return
    val feedback = LocalFeedback.current
    var choosing by remember { mutableStateOf(false) }

    fun pick(place: Place) {
        if (matchup.picked != null) return
        feedback.perform(FeedbackEvent.Pick)
        viewModel.pick(place)
    }

    Column(
        modifier.fillMaxSize().padding(16.dp).shortcuts { key ->
            when (key) {
                Key.DirectionLeft, Key.DirectionUp -> pick(matchup.first)
                Key.DirectionRight, Key.DirectionDown -> pick(matchup.second)
                Key.U -> viewModel.undo()
                else -> return@shortcuts false
            }
            true
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MenuChip(matchup.pool.title(atlas), "menu-pool") { choosing = true }
        Text(
            stringResource(R.string.match_question),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Contender(atlas, matchup, matchup.first, "match-1", Modifier.weight(1f)) { pick(matchup.first) }
                    Contender(atlas, matchup, matchup.second, "match-2", Modifier.weight(1f)) { pick(matchup.second) }
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Contender(atlas, matchup, matchup.first, "match-1", Modifier.weight(1f)) { pick(matchup.first) }
                    Contender(atlas, matchup, matchup.second, "match-2", Modifier.weight(1f)) { pick(matchup.second) }
                }
            }
            VersusBadge()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FeedbackTextButton(viewModel::undo, Modifier.testTag("undo"), enabled = matchup.canUndo) {
                Text(stringResource(R.string.undo))
            }
            FeedbackTextButton(viewModel::skip, Modifier.testTag("skip"), enabled = matchup.picked == null) {
                Text(stringResource(R.string.match_skip))
            }
        }
    }

    if (choosing) {
        OptionSheet({ choosing = false }) {
            PoolChoices(atlas, matchup.pool) {
                viewModel.choosePool(it)
                choosing = false
            }
        }
    }
}

@Composable
private fun Contender(atlas: Atlas, matchup: Matchup, place: Place, tag: String, modifier: Modifier, onClick: () -> Unit) {
    val reduceMotion = LocalReduceMotion.current
    val picked = matchup.picked == place
    val lost = matchup.picked != null && !picked
    val alpha by animateFloatAsState(if (lost) 0.4f else 1f, label = "alpha")
    val scale by animateFloatAsState(if (picked && !reduceMotion) 1.02f else 1f, label = "scale")
    Surface(
        onClick = onClick,
        enabled = matchup.picked == null,
        shape = CardShape,
        color = if (picked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (picked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(3.dp, if (picked) MaterialTheme.colorScheme.primary else Color.Transparent),
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
            }
            .focusRing()
            .testTag(tag),
    ) {
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        ) {
            OutlineArt(atlas, place, Modifier.fillMaxWidth().weight(1f))
            PlaceHeading(place)
        }
    }
}

@Composable
private fun VersusBadge() {
    Surface(
        Modifier.size(56.dp).clearAndSetSemantics { },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        border = BorderStroke(4.dp, MaterialTheme.colorScheme.surface),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.match_versus), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
        }
    }
}
