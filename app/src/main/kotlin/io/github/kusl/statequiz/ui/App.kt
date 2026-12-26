package io.github.kusl.statequiz.ui

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.kusl.statequiz.AppContainer
import io.github.kusl.statequiz.R
import io.github.kusl.statequiz.Startup
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.Settings
import io.github.kusl.statequiz.feedback.FeedbackButton
import io.github.kusl.statequiz.feedback.FeedbackEvent
import io.github.kusl.statequiz.feedback.ProvideFeedback
import io.github.kusl.statequiz.feedback.rememberFeedbackClick
import io.github.kusl.statequiz.logging.LogReport
import io.github.kusl.statequiz.logging.Logger
import io.github.kusl.statequiz.ui.components.AppIcons
import io.github.kusl.statequiz.ui.components.CelebrationOverlay
import io.github.kusl.statequiz.ui.components.CelebrationState
import io.github.kusl.statequiz.ui.components.LabelSize
import io.github.kusl.statequiz.ui.components.LocalCelebration
import io.github.kusl.statequiz.ui.components.LogButtons
import io.github.kusl.statequiz.ui.match.MatchScreen
import io.github.kusl.statequiz.ui.quiz.QuizScreen
import io.github.kusl.statequiz.ui.ranks.RanksScreen
import io.github.kusl.statequiz.ui.settings.SettingsScreen
import io.github.kusl.statequiz.ui.swipe.SwipeScreen
import io.github.kusl.statequiz.ui.theme.LocalReduceMotion
import io.github.kusl.statequiz.ui.theme.StateQuizTheme
import io.github.kusl.statequiz.ui.theme.rememberPalette

private val log = Logger("Screen")

enum class Tab(@param:StringRes val label: Int, val icon: () -> ImageVector) {
    Quiz(R.string.tab_quiz, { AppIcons.Quiz }),
    Swipe(R.string.tab_swipe, { AppIcons.Swipe }),
    Match(R.string.tab_match, { AppIcons.Match }),
    Ranks(R.string.tab_ranks, { AppIcons.Trophy }),
    Settings(R.string.tab_settings, { AppIcons.Tune }),
}

@Composable
fun App(container: AppContainer) {
    val loaded by container.settings.settings.collectAsStateWithLifecycle(null)
    val settings = loaded ?: return
    val startup by container.startup.collectAsStateWithLifecycle()
    SystemBars(settings)
    StateQuizTheme(settings.theme, settings.reduceMotion) {
        ProvideFeedback(container.sound, container.haptics, settings) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                when (val current = startup) {
                    Startup.Loading -> Loading()
                    is Startup.Failed -> Notice(current.reason, container.logs, container::retry)
                    is Startup.Ready -> Home(container, current.atlas, settings)
                }
            }
        }
    }
}

@Composable
private fun SystemBars(settings: Settings) {
    val activity: Activity = LocalActivity.current ?: return
    val palette = rememberPalette(settings.theme)
    LaunchedEffect(activity, palette) {
        log.i("Theme ${settings.theme}, showing ${if (palette.dark) "dark" else "light"} colors")
        val clear = android.graphics.Color.TRANSPARENT
        val scrim = palette.scheme.background.copy(alpha = 0.8f).toArgb()
        val style = if (palette.dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, scrim)
        (activity as? ComponentActivity)?.enableEdgeToEdge(style, style)
    }
}

@Composable
private fun Loading() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

@Composable
private fun Notice(problem: String, logs: LogReport, onRetry: () -> Unit) {
    var message by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.startup_failed), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(problem, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        FeedbackButton(onRetry, Modifier.testTag("retry")) { Text(stringResource(R.string.retry)) }
        Text(stringResource(R.string.settings_logs), style = MaterialTheme.typography.titleMedium)
        LogButtons(logs, onMessage = { message = it })
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Home(container: AppContainer, atlas: Atlas, settings: Settings) {
    var tab by rememberSaveable { mutableStateOf(Tab.Quiz) }
    val snackbar = remember { SnackbarHostState() }
    val celebration = remember { CelebrationState() }
    val failure by container.history.failure.collectAsStateWithLifecycle()
    val failureMessage = stringResource(R.string.history_failed)

    LaunchedEffect(tab) { log.d("Tab $tab") }
    LaunchedEffect(failure) {
        if (failure != null) {
            snackbar.showSnackbar(failureMessage)
            container.history.dismissFailure()
        }
    }
    BackHandler(tab != Tab.Quiz) { tab = Tab.Quiz }

    CompositionLocalProvider(LocalCelebration provides celebration) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            Row(Modifier.fillMaxSize()) {
                if (wide) SideTabs(tab) { tab = it }
                Scaffold(
                    modifier = Modifier.weight(1f),
                    snackbarHost = { SnackbarHost(snackbar) },
                    bottomBar = { if (!wide) BottomTabs(tab) { tab = it } },
                    contentWindowInsets = if (wide) {
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
                    } else {
                        WindowInsets.safeDrawing
                    },
                ) { padding ->
                    Box(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Screens(container, atlas, settings, tab, snackbar, Modifier.widthIn(max = 840.dp))
                    }
                }
            }
            CelebrationOverlay(celebration)
        }
    }
}

@Composable
private fun Screens(container: AppContainer, atlas: Atlas, settings: Settings, tab: Tab, snackbar: SnackbarHostState, modifier: Modifier) {
    val factory = remember(container, atlas) { container.viewModels(atlas) }
    val reduceMotion = LocalReduceMotion.current
    AnimatedContent(
        tab,
        transitionSpec = {
            if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None else fadeIn() togetherWith fadeOut()
        },
        label = "tab",
    ) { current ->
        when (current) {
            Tab.Quiz -> QuizScreen(viewModel(factory = factory), atlas, settings.units, modifier)
            Tab.Swipe -> SwipeScreen(viewModel(factory = factory), atlas, settings.units, modifier)
            Tab.Match -> MatchScreen(viewModel(factory = factory), atlas, modifier)
            Tab.Ranks -> RanksScreen(viewModel(factory = factory), atlas, settings.units, modifier)
            Tab.Settings -> SettingsScreen(viewModel(factory = factory), atlas, container.logs, snackbar, modifier)
        }
    }
}

@Composable
private fun BottomTabs(selected: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = rememberFeedbackClick(FeedbackEvent.Toggle) { onSelect(tab) },
                icon = { Icon(tab.icon(), contentDescription = null) },
                label = { Text(stringResource(tab.label), maxLines = 1, autoSize = LabelSize) },
                modifier = Modifier.testTag("tab-${tab.name}"),
            )
        }
    }
}

@Composable
private fun SideTabs(selected: Tab, onSelect: (Tab) -> Unit) {
    NavigationRail {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
            Tab.entries.forEach { tab ->
                NavigationRailItem(
                    selected = tab == selected,
                    onClick = rememberFeedbackClick(FeedbackEvent.Toggle) { onSelect(tab) },
                    icon = { Icon(tab.icon(), contentDescription = null) },
                    label = { Text(stringResource(tab.label), maxLines = 1, autoSize = LabelSize) },
                    modifier = Modifier.testTag("tab-${tab.name}"),
                )
            }
        }
    }
}
