package io.github.kusl.statequiz.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kusl.statequiz.R
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.Place
import io.github.kusl.statequiz.domain.PlaceKind
import io.github.kusl.statequiz.domain.Topic
import io.github.kusl.statequiz.domain.UnitSystem
import io.github.kusl.statequiz.feedback.FeedbackEvent
import io.github.kusl.statequiz.feedback.rememberFeedbackClick
import io.github.kusl.statequiz.ui.theme.LocalReduceMotion
import io.github.kusl.statequiz.ui.title

val CardShape = RoundedCornerShape(24.dp)
val LabelSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp, stepSize = 0.5.sp)
val ValueSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 22.sp, stepSize = 0.5.sp)

@Composable
fun Modifier.focusRing(shape: Shape = CardShape): Modifier {
    var focused by remember { mutableStateOf(false) }
    val color = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent
    return onFocusChanged { focused = it.isFocused }.border(3.dp, color, shape)
}

@Composable
fun Modifier.shortcuts(handle: (Key) -> Boolean): Modifier {
    val requester = remember { FocusRequester() }
    val current by rememberUpdatedState(handle)
    LaunchedEffect(requester) { requester.requestFocus() }
    return onPreviewKeyEvent { it.type == KeyEventType.KeyDown && current(it.key) }
        .focusRequester(requester)
        .focusable()
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
fun ChoiceChip(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = rememberFeedbackClick(FeedbackEvent.Toggle, onClick),
        label = { Text(text) },
        shape = CircleShape,
        leadingIcon = if (selected) {
            { Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else {
            null
        },
        modifier = Modifier.testTag(tag),
    )
}

@Composable
fun Chevron(expanded: Boolean, modifier: Modifier = Modifier) {
    val reduceMotion = LocalReduceMotion.current
    val target = if (expanded) 180f else 0f
    val angle by animateFloatAsState(target, label = "chevron")
    Icon(AppIcons.ChevronDown, contentDescription = null, modifier = modifier.rotate(if (reduceMotion) target else angle))
}

@Composable
fun PlaceKind.label(): String = stringResource(
    when (this) {
        PlaceKind.State -> R.string.kind_state
        PlaceKind.District -> R.string.kind_district
        PlaceKind.Territory -> R.string.kind_territory
        PlaceKind.City -> R.string.kind_city
    },
)

@Composable
fun Place.subtitle(): String = when {
    capital -> stringResource(R.string.kind_capital, stateName)
    isCity -> stateName
    else -> civics?.nickname?.ifEmpty { null } ?: kind.label()
}

@Composable
fun facts(atlas: Atlas, place: Place, units: UnitSystem): List<Pair<String, String>> {
    val measured = Topic.entries.mapNotNull { topic -> topic.format(place, units)?.let { stringResource(topic.title) to it } }
    val civics = place.civics ?: return measured
    val named = listOf(
        R.string.fact_capital to atlas[civics.capitalId]?.name,
        R.string.fact_largest_city to civics.largestCityId?.let(atlas::get)?.name,
        R.string.fact_region to listOfNotNull(civics.region, civics.division).joinToString(" · "),
        R.string.fact_electoral_votes to civics.electoralVotes?.toString(),
    )
    return measured + named.mapNotNull { (label, value) -> value?.let { stringResource(label) to it } }
}

@Composable
fun FactList(facts: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        facts.forEachIndexed { index, (label, value) ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, Modifier.weight(1.2f), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End)
            }
        }
    }
}

@Composable
fun PlaceHeading(place: Place, modifier: Modifier = Modifier, large: Boolean = false) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            place.name,
            style = if (large) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            place.subtitle(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
