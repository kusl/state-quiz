package io.github.kusl.statequiz.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kusl.statequiz.BuildConfig
import io.github.kusl.statequiz.R
import io.github.kusl.statequiz.data.BackupKind
import io.github.kusl.statequiz.data.capture.Readiness
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.CaptureStatus
import io.github.kusl.statequiz.domain.EventCounts
import io.github.kusl.statequiz.domain.SensorKind
import io.github.kusl.statequiz.domain.Settings
import io.github.kusl.statequiz.domain.ThemeMode
import io.github.kusl.statequiz.domain.UnitSystem
import io.github.kusl.statequiz.feedback.FeedbackEvent
import io.github.kusl.statequiz.feedback.FeedbackOutlinedButton
import io.github.kusl.statequiz.feedback.FeedbackTextButton
import io.github.kusl.statequiz.feedback.FeedbackTonalButton
import io.github.kusl.statequiz.feedback.LocalFeedback
import io.github.kusl.statequiz.logging.LogReport
import io.github.kusl.statequiz.ui.backupMessage
import io.github.kusl.statequiz.ui.components.CardShape
import io.github.kusl.statequiz.ui.components.ChoiceChip
import io.github.kusl.statequiz.ui.components.FactList
import io.github.kusl.statequiz.ui.components.LogViewer
import io.github.kusl.statequiz.ui.components.SectionTitle
import io.github.kusl.statequiz.ui.components.shareFile
import io.github.kusl.statequiz.ui.components.tryToOpen
import io.github.kusl.statequiz.ui.title
import kotlinx.coroutines.launch

private const val SOURCE_URL = "https://github.com/kusl/state-quiz"

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, atlas: Atlas, logs: LogReport, snackbar: SnackbarHostState, modifier: Modifier = Modifier) {
    val current by viewModel.state.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val import by viewModel.import.collectAsStateWithLifecycle()
    val readiness by viewModel.readiness.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val openFailed = stringResource(R.string.open_failed)
    var erasing by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(viewModel) {
        viewModel.refreshReadiness()
        onPauseOrDispose { }
    }
    Outcomes(viewModel, snackbar)

    fun warn() {
        scope.launch { snackbar.showNow(openFailed) }
    }

    val state = current ?: return
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("settings"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Look(state.settings, viewModel::change)
        Feel(state.settings, viewModel::change)
        ContextCapture(state.settings, readiness, viewModel, ::warn)
        Data(state.counts, busy, viewModel) { erasing = true }
        Section(R.string.settings_logs) {
            Text(
                stringResource(R.string.logs_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LogViewer(logs) { snackbar.showNow(it) }
        }
        About(atlas, ::warn)
    }

    import?.let { pending ->
        AlertDialog(
            onDismissRequest = viewModel::cancelImport,
            title = { Text(stringResource(R.string.import_title)) },
            text = {
                val fresh = pending.preview.fresh
                Text(
                    if (fresh.total == 0) {
                        stringResource(R.string.import_nothing)
                    } else {
                        stringResource(R.string.import_preview, fresh.answers, fresh.swipes, fresh.matches, pending.preview.known)
                    },
                )
            },
            confirmButton = {
                if (pending.preview.fresh.total > 0) {
                    FeedbackTextButton(viewModel::confirmImport, Modifier.testTag("import-confirm")) { Text(stringResource(R.string.import_confirm)) }
                }
            },
            dismissButton = { FeedbackTextButton(viewModel::cancelImport) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (erasing) {
        AlertDialog(
            onDismissRequest = { erasing = false },
            title = { Text(stringResource(R.string.erase_title)) },
            text = { Text(stringResource(R.string.erase_text)) },
            confirmButton = {
                FeedbackTextButton({ erasing = false; viewModel.erase() }, Modifier.testTag("erase-confirm")) {
                    Text(stringResource(R.string.erase_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { FeedbackTextButton({ erasing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Outcomes(viewModel: SettingsViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val feedback = LocalFeedback.current
    LaunchedEffect(viewModel, context, feedback) {
        viewModel.outcomes.collect { outcome ->
            val message = when (outcome) {
                Outcome.Saved -> resources.getString(R.string.done_saved)
                Outcome.Erased -> resources.getString(R.string.done_erased)
                is Outcome.Imported -> resources.getString(R.string.done_imported, outcome.counts.total)
                is Outcome.Failed -> resources.getString(outcome.cause.backupMessage)
                is Outcome.Share -> {
                    val opened = context.shareFile(outcome.uri, outcome.kind.mimeType, resources.getString(R.string.data_share))
                    if (opened) null else resources.getString(R.string.open_failed)
                }
            }
            if (outcome !is Outcome.Failed && outcome !is Outcome.Share) feedback.perform(FeedbackEvent.Success)
            if (message != null) launch { snackbar.showNow(message) }
        }
    }
}

private suspend fun SnackbarHostState.showNow(message: String) {
    currentSnackbarData?.dismiss()
    showSnackbar(message)
}

@Composable
private fun Section(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = CardShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionTitle(stringResource(title))
            content()
        }
    }
}

@Composable
private fun Look(settings: Settings, change: ((Settings) -> Settings) -> Unit) = Section(R.string.settings_look) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ThemeMode.entries.forEach { mode ->
            ChoiceChip(stringResource(mode.title), settings.theme == mode, "theme-${mode.name}") { change { it.copy(theme = mode) } }
        }
    }
    Text(stringResource(R.string.settings_units), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        UnitSystem.entries.forEach { units ->
            ChoiceChip(stringResource(units.title), settings.units == units, "units-${units.name}") { change { it.copy(units = units) } }
        }
    }
}

@Composable
private fun Feel(settings: Settings, change: ((Settings) -> Settings) -> Unit) = Section(R.string.settings_feel) {
    Toggle(R.string.settings_sound, R.string.settings_sound_hint, settings.sound, "sound") { on -> change { it.copy(sound = on) } }
    Toggle(R.string.settings_haptics, R.string.settings_haptics_hint, settings.haptics, "haptics") { on -> change { it.copy(haptics = on) } }
    Toggle(R.string.settings_motion, R.string.settings_motion_hint, settings.reduceMotion, "motion") { on -> change { it.copy(reduceMotion = on) } }
}

@Composable
private fun Toggle(title: Int, hint: Int, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val feedback = LocalFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(checked, role = Role.Switch) {
                feedback.perform(FeedbackEvent.Toggle)
                onChange(it)
            }
            .testTag("toggle-$tag"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun ContextCapture(settings: Settings, readiness: Readiness, viewModel: SettingsViewModel, onOpenFailed: () -> Unit) = Section(R.string.settings_context) {
    val context = LocalContext.current
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { viewModel.refreshReadiness() }
    fun request() = permissions.launch(
        buildList {
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= 29) add(Manifest.permission.ACTIVITY_RECOGNITION)
        }.toTypedArray(),
    )

    Toggle(R.string.settings_capture, R.string.settings_capture_hint, settings.captureContext, "capture") { on ->
        viewModel.change { it.copy(captureContext = on) }
        if (on) request()
    }
    if (!settings.captureContext) return@Section
    FactList(
        listOf(
            stringResource(R.string.ready_location) to stringResource(readiness.location.title),
            stringResource(R.string.ready_sensors) to stringResource(R.string.ready_sensor_count, readiness.sensors, SensorKind.entries.size),
            stringResource(R.string.ready_steps) to stringResource(readiness.steps.title),
        ),
    )
    if (readiness.location == CaptureStatus.PermissionDenied || readiness.steps == CaptureStatus.PermissionDenied) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FeedbackTonalButton({ request() }) { Text(stringResource(R.string.ready_allow)) }
            FeedbackTextButton({
                val details = Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                if (!context.tryToOpen(details)) onOpenFailed()
            }) { Text(stringResource(R.string.ready_settings)) }
        }
    }
}

@Composable
private fun Data(counts: EventCounts, busy: Boolean, viewModel: SettingsViewModel, onErase: () -> Unit) = Section(R.string.settings_data) {
    Text(
        stringResource(R.string.data_summary, counts.answers, counts.swipes, counts.matches),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    BackupKind.entries.forEach { kind ->
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(kind.mimeType)) { uri ->
            if (uri != null) viewModel.save(uri, kind)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(kind.title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(kind.hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FeedbackTonalButton({ viewModel.pick { save.launch(viewModel.suggestedName(kind)) } }, Modifier.testTag("save-${kind.name}"), enabled = !busy) {
                Text(stringResource(R.string.data_save))
            }
            FeedbackTextButton({ viewModel.share(kind) }, Modifier.testTag("share-${kind.name}"), enabled = !busy) {
                Text(stringResource(R.string.data_share))
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.open(uri) }
    FeedbackOutlinedButton(
        { viewModel.pick { open.launch(arrayOf("*/*")) } },
        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("import"),
        enabled = !busy,
    ) { Text(stringResource(R.string.data_import)) }
    Text(
        stringResource(R.string.data_import_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FeedbackTextButton(onErase, Modifier.testTag("erase"), enabled = !busy && counts.total > 0) {
        Text(stringResource(R.string.data_erase), color = MaterialTheme.colorScheme.error)
    }
}

private val BackupKind.title: Int
    get() = when (this) {
        BackupKind.Json -> R.string.data_json
        BackupKind.Sqlite -> R.string.data_sqlite
    }

private val BackupKind.hint: Int
    get() = when (this) {
        BackupKind.Json -> R.string.data_json_hint
        BackupKind.Sqlite -> R.string.data_sqlite_hint
    }

@Composable
private fun About(atlas: Atlas, onOpenFailed: () -> Unit) = Section(R.string.settings_about) {
    val context = LocalContext.current
    fun open(url: String) {
        if (!context.tryToOpen(Intent(Intent.ACTION_VIEW, url.toUri()))) onOpenFailed()
    }
    val provenance = atlas.provenance
    val rows = provenance.sources.map { it.name to it.vintage }
    Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
    Text(
        stringResource(R.string.about_data, provenance.checked, atlas.jurisdictions.size, atlas.cities.size),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FactList(rows)
    Text(stringResource(R.string.about_notice), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FeedbackTextButton({ open(SOURCE_URL) }) { Text(stringResource(R.string.about_source)) }
        FeedbackTextButton({ open("$SOURCE_URL/blob/main/LICENSE") }) { Text(stringResource(R.string.about_license)) }
    }
}
