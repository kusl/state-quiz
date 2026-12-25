package io.github.kusl.statequiz.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.kusl.statequiz.R
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.feedback.rememberFeedbackClick
import io.github.kusl.statequiz.ui.title

@Composable
fun MenuChip(text: String, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    AssistChip(
        onClick = rememberFeedbackClick(onClick = onClick),
        label = { Text(text) },
        shape = CircleShape,
        trailingIcon = { Icon(AppIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(18.dp)) },
        modifier = modifier.testTag(tag),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptionSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

@Composable
fun ChipGroup(title: String, content: @Composable () -> Unit) {
    SectionTitle(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
fun PoolChoices(atlas: Atlas, selected: Pool, minimum: Int = 2, onSelect: (Pool) -> Unit) {
    @Composable
    fun chip(pool: Pool, text: String = pool.title(atlas)) = ChoiceChip(text, pool == selected, "pool-${pool.id}") { onSelect(pool) }

    ChipGroup(stringResource(R.string.pools_places)) { Pool.jurisdictionPools.forEach { chip(it) } }
    ChipGroup(stringResource(R.string.pools_cities)) { Pool.cityPools.forEach { chip(it) } }
    ChipGroup(stringResource(R.string.pools_by_state)) {
        atlas.jurisdictions
            .filter { atlas.pool(Pool.inState(it.stateCode)).size >= minimum }
            .forEach { chip(Pool.inState(it.stateCode), it.name) }
    }
}
