package io.github.kusl.statequiz.feedback

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import io.github.kusl.statequiz.domain.Settings

@Immutable
class Feedback(private val channels: List<FeedbackChannel>) {
    fun perform(event: FeedbackEvent) = channels.forEach { it.perform(event) }

    companion object {
        val None = Feedback(emptyList())
    }
}

val LocalFeedback = staticCompositionLocalOf { Feedback.None }

@Composable
fun ProvideFeedback(sound: FeedbackChannel, haptics: FeedbackChannel, settings: Settings, content: @Composable () -> Unit) {
    val feedback = remember(sound, haptics, settings.sound, settings.haptics) {
        Feedback(listOfNotNull(sound.takeIf { settings.sound }, haptics.takeIf { settings.haptics }))
    }
    CompositionLocalProvider(LocalFeedback provides feedback, content = content)
}

@Composable
fun rememberFeedbackClick(event: FeedbackEvent = FeedbackEvent.Tap, onClick: () -> Unit): () -> Unit {
    val feedback = LocalFeedback.current
    return remember(feedback, event, onClick) { { feedback.perform(event); onClick() } }
}

@Composable
fun FeedbackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    event: FeedbackEvent = FeedbackEvent.Tap,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    content: @Composable RowScope.() -> Unit,
) = Button(onClick = rememberFeedbackClick(event, onClick), modifier = modifier, enabled = enabled, colors = colors, content = content)

@Composable
fun FeedbackTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    event: FeedbackEvent = FeedbackEvent.Tap,
    content: @Composable RowScope.() -> Unit,
) = FilledTonalButton(onClick = rememberFeedbackClick(event, onClick), modifier = modifier, enabled = enabled, content = content)

@Composable
fun FeedbackOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    event: FeedbackEvent = FeedbackEvent.Tap,
    content: @Composable RowScope.() -> Unit,
) = OutlinedButton(onClick = rememberFeedbackClick(event, onClick), modifier = modifier, enabled = enabled, content = content)

@Composable
fun FeedbackTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    event: FeedbackEvent = FeedbackEvent.Tap,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit,
) = TextButton(
    onClick = rememberFeedbackClick(event, onClick),
    modifier = modifier,
    enabled = enabled,
    contentPadding = contentPadding,
    content = content,
)

@Composable
fun FeedbackIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    event: FeedbackEvent = FeedbackEvent.Tap,
    content: @Composable () -> Unit,
) = IconButton(onClick = rememberFeedbackClick(event, onClick), modifier = modifier, enabled = enabled, content = content)
