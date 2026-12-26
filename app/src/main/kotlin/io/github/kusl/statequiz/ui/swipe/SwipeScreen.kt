package io.github.kusl.statequiz.ui.swipe

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kusl.statequiz.R
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.Place
import io.github.kusl.statequiz.domain.UnitSystem
import io.github.kusl.statequiz.domain.whole
import io.github.kusl.statequiz.feedback.FeedbackButton
import io.github.kusl.statequiz.feedback.FeedbackEvent
import io.github.kusl.statequiz.feedback.FeedbackTextButton
import io.github.kusl.statequiz.feedback.LocalFeedback
import io.github.kusl.statequiz.ui.components.AppIcons
import io.github.kusl.statequiz.ui.components.CardShape
import io.github.kusl.statequiz.ui.components.MenuChip
import io.github.kusl.statequiz.ui.components.OptionSheet
import io.github.kusl.statequiz.ui.components.OutlineArt
import io.github.kusl.statequiz.ui.components.PlaceHeading
import io.github.kusl.statequiz.ui.components.PoolChoices
import io.github.kusl.statequiz.ui.components.shortcuts
import io.github.kusl.statequiz.ui.theme.LocalReduceMotion
import io.github.kusl.statequiz.ui.theme.LocalVerdictColors
import io.github.kusl.statequiz.ui.title
import kotlin.math.abs
import kotlinx.coroutines.launch

private const val COMMIT_SHARE = 0.28f
private const val FLIGHT_MILLIS = 220

@Composable
fun SwipeScreen(viewModel: SwipeViewModel, atlas: Atlas, units: UnitSystem, modifier: Modifier = Modifier) {
    val current by viewModel.deck.collectAsStateWithLifecycle()
    val deck = current ?: return
    val feedback = LocalFeedback.current
    val verdict = LocalVerdictColors.current
    var choosing by remember { mutableStateOf(false) }
    var request by remember(deck.turn) { mutableStateOf<Boolean?>(null) }

    fun ask(liked: Boolean) {
        if (request == null) request = liked
    }

    Column(
        modifier.fillMaxSize().padding(16.dp).shortcuts { key ->
            when (key) {
                Key.DirectionLeft -> ask(false)
                Key.DirectionRight -> ask(true)
                Key.U -> if (request == null) viewModel.undo()
                else -> return@shortcuts false
            }
            true
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MenuChip(deck.pool.title(atlas), "menu-pool") { choosing = true }
            FeedbackTextButton(viewModel::undo, Modifier.testTag("undo"), enabled = deck.canUndo && request == null) {
                Text(stringResource(R.string.undo))
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().widthIn(max = 520.dp), contentAlignment = Alignment.Center) {
            val width = with(LocalDensity.current) { maxWidth.toPx() }
            CardFace(atlas, deck.next, units, Modifier.fillMaxSize().padding(top = 20.dp, start = 14.dp, end = 14.dp).clearAndSetSemantics { })
            key(deck.turn) {
                TopCard(width, request, onCommit = { liked ->
                    feedback.perform(if (liked) FeedbackEvent.Like else FeedbackEvent.Pass)
                    viewModel.vote(liked)
                }) {
                    CardFace(atlas, deck.top, units, Modifier.fillMaxSize().testTag("swipe-card"))
                }
            }
        }
        Row(Modifier.fillMaxWidth().widthIn(max = 520.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            VoteButton(R.string.swipe_pass, AppIcons.Close, verdict.wrong.container, verdict.wrong.onContainer, "pass") { ask(false) }
            VoteButton(R.string.swipe_like, AppIcons.Heart, verdict.right.container, verdict.right.onContainer, "like") { ask(true) }
        }
    }

    if (choosing) {
        OptionSheet({ choosing = false }) {
            PoolChoices(atlas, deck.pool) {
                viewModel.choosePool(it)
                choosing = false
            }
        }
    }
}

@Composable
private fun RowScope.VoteButton(
    label: Int,
    icon: ImageVector,
    container: Color,
    content: Color,
    tag: String,
    onClick: () -> Unit,
) {
    FeedbackButton(
        onClick,
        Modifier.weight(1f).height(60.dp).testTag(tag),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun TopCard(width: Float, request: Boolean?, onCommit: (Boolean) -> Unit, content: @Composable () -> Unit) {
    val reduceMotion = LocalReduceMotion.current
    val verdict = LocalVerdictColors.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val commit by rememberUpdatedState(onCommit)
    var leaving by remember { mutableStateOf(false) }

    fun leave(liked: Boolean) {
        if (leaving) return
        leaving = true
        scope.launch {
            if (!reduceMotion) {
                val target = Offset(if (liked) width * 1.4f else -width * 1.4f, offset.value.y * 1.5f)
                offset.animateTo(target, tween(FLIGHT_MILLIS))
            }
            commit(liked)
        }
    }

    LaunchedEffect(request) { request?.let(::leave) }

    fun pull() = (offset.value.x / (width * COMMIT_SHARE)).coerceIn(-1f, 1f)

    Box(
        Modifier
            .fillMaxSize()
            .padding(bottom = 20.dp)
            .graphicsLayer {
                translationX = offset.value.x
                translationY = offset.value.y
                if (!reduceMotion) rotationZ = pull() * 9f
                shadowElevation = (4 + 14 * abs(pull())).dp.toPx()
                shape = CardShape
                clip = true
            }
            .pointerInput(width) {
                detectDragGestures(
                    onDragEnd = {
                        if (abs(offset.value.x) > width * COMMIT_SHARE) {
                            leave(offset.value.x > 0)
                        } else {
                            scope.launch { offset.animateTo(Offset.Zero, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
                        }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(Offset.Zero) } },
                ) { change, amount ->
                    change.consume()
                    if (!leaving) scope.launch { offset.snapTo(offset.value + Offset(amount.x, amount.y * 0.35f)) }
                }
            },
    ) {
        content()
        Stamp(R.string.swipe_like, verdict.right.accent, Modifier.align(Alignment.TopStart).graphicsLayer { alpha = pull().coerceAtLeast(0f); rotationZ = -14f })
        Stamp(R.string.swipe_pass, verdict.wrong.accent, Modifier.align(Alignment.TopEnd).graphicsLayer { alpha = (-pull()).coerceAtLeast(0f); rotationZ = 14f })
    }
}

@Composable
private fun Stamp(label: Int, color: Color, modifier: Modifier) {
    Text(
        stringResource(label).uppercase(),
        modifier
            .padding(28.dp)
            .border(4.dp, color, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clearAndSetSemantics { },
        color = color,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Black,
    )
}

@Composable
private fun CardFace(atlas: Atlas, place: Place, units: UnitSystem, modifier: Modifier) {
    Surface(modifier, shape = CardShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 2.dp) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlineArt(atlas, place, Modifier.fillMaxWidth().weight(1f))
            PlaceHeading(place, large = true)
            Text(
                stringResource(R.string.swipe_summary, whole(place.population), units.area(place.landSqMi)),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
