package io.github.kusl.statequiz.ui.components

import android.content.ClipData
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kusl.statequiz.R
import io.github.kusl.statequiz.feedback.FeedbackTextButton
import io.github.kusl.statequiz.feedback.FeedbackTonalButton
import io.github.kusl.statequiz.logging.LogEntry
import io.github.kusl.statequiz.logging.LogLevel
import io.github.kusl.statequiz.logging.LogReport
import io.github.kusl.statequiz.logging.Logger
import java.io.IOException
import kotlinx.coroutines.launch

private val log = Logger("Logs")

@Composable
fun LogButtons(logs: LogReport, onMessage: suspend (String) -> Unit, extra: @Composable () -> Unit = { }) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.settings_logs)
    val copied = stringResource(R.string.logs_copied)
    val failed = stringResource(R.string.logs_failed)

    fun copy() = scope.launch {
        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(title, logs.text(LogReport.MAX_CLIP_CHARS))))
        if (Build.VERSION.SDK_INT < 33) onMessage(copied)
    }

    fun share() = scope.launch {
        val shared = try {
            context.shareFile(logs.file(), LogReport.MIME_TYPE, title)
        } catch (e: IOException) {
            log.e("Could not write the log file", e)
            false
        }
        if (!shared) onMessage(failed)
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FeedbackTonalButton({ copy() }, Modifier.testTag("logs-copy")) { Text(stringResource(R.string.logs_copy)) }
        FeedbackTonalButton({ share() }, Modifier.testTag("logs-share")) { Text(stringResource(R.string.logs_share)) }
        extra()
    }
}

@Composable
fun LogViewer(logs: LogReport, onMessage: suspend (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    LogButtons(logs, onMessage) {
        FeedbackTextButton({ open = !open }, Modifier.testTag("logs-toggle")) {
            Text(stringResource(if (open) R.string.logs_hide else R.string.logs_show))
        }
    }
    if (open) LogLines(logs)
}

@Composable
private fun LogLines(logs: LogReport) {
    val entries by logs.store.entries.collectAsStateWithLifecycle()
    var problems by rememberSaveable { mutableStateOf(false) }
    val shown = remember(entries, problems) { entries.filter { !problems || it.level >= LogLevel.Warn }.asReversed() }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceChip(stringResource(R.string.logs_all), !problems, "logs-all") { problems = false }
        ChoiceChip(stringResource(R.string.logs_problems), problems, "logs-problems") { problems = true }
        FeedbackTextButton(logs.store::clear, Modifier.testTag("logs-clear"), enabled = entries.isNotEmpty()) {
            Text(stringResource(R.string.logs_clear))
        }
    }
    if (shown.isEmpty()) {
        Text(stringResource(R.string.logs_empty), style = MaterialTheme.typography.bodyMedium)
        return
    }
    SelectionContainer {
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .height(320.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(12.dp))
                .testTag("logs-lines"),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(shown, key = LogEntry::number) { entry ->
                Text(
                    entry.text,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (entry.level >= LogLevel.Warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
