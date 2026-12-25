package io.github.kusl.statequiz.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.kusl.statequiz.R
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.BackupException
import io.github.kusl.statequiz.domain.BackupProblem
import io.github.kusl.statequiz.domain.CaptureStatus
import io.github.kusl.statequiz.domain.Difficulty
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.ThemeMode
import io.github.kusl.statequiz.domain.Topic
import io.github.kusl.statequiz.domain.UnitSystem
import io.github.kusl.statequiz.domain.whole

@get:StringRes
val Topic.title: Int
    get() = when (this) {
        Topic.Population -> R.string.topic_population
        Topic.LandArea -> R.string.topic_land
        Topic.WaterArea -> R.string.topic_water
        Topic.Density -> R.string.topic_density
        Topic.Growth -> R.string.topic_growth
        Topic.North -> R.string.topic_north
        Topic.West -> R.string.topic_west
        Topic.Admission -> R.string.topic_admission
        Topic.CityCount -> R.string.topic_cities
    }

@get:StringRes
val Topic.question: Int
    get() = when (this) {
        Topic.Population -> R.string.question_population
        Topic.LandArea -> R.string.question_land
        Topic.WaterArea -> R.string.question_water
        Topic.Density -> R.string.question_density
        Topic.Growth -> R.string.question_growth
        Topic.North -> R.string.question_north
        Topic.West -> R.string.question_west
        Topic.Admission -> R.string.question_admission
        Topic.CityCount -> R.string.question_cities
    }

@get:StringRes
val Difficulty.title: Int
    get() = when (this) {
        Difficulty.Easy -> R.string.difficulty_easy
        Difficulty.Medium -> R.string.difficulty_medium
        Difficulty.Hard -> R.string.difficulty_hard
        Difficulty.Expert -> R.string.difficulty_expert
        Difficulty.Adaptive -> R.string.difficulty_adaptive
    }

@get:StringRes
val Difficulty.summary: Int
    get() = when (this) {
        Difficulty.Easy -> R.string.difficulty_easy_summary
        Difficulty.Medium -> R.string.difficulty_medium_summary
        Difficulty.Hard -> R.string.difficulty_hard_summary
        Difficulty.Expert -> R.string.difficulty_expert_summary
        Difficulty.Adaptive -> R.string.difficulty_adaptive_summary
    }

@get:StringRes
val ThemeMode.title: Int
    get() = when (this) {
        ThemeMode.System -> R.string.theme_system
        ThemeMode.Night -> R.string.theme_night
        ThemeMode.Day -> R.string.theme_day
        ThemeMode.HighContrast -> R.string.theme_contrast
    }

@get:StringRes
val UnitSystem.title: Int
    get() = when (this) {
        UnitSystem.Customary -> R.string.units_customary
        UnitSystem.Metric -> R.string.units_metric
    }

@get:StringRes
val CaptureStatus.title: Int
    get() = when (this) {
        CaptureStatus.Captured -> R.string.status_ready
        CaptureStatus.PermissionDenied -> R.string.status_denied
        CaptureStatus.ServicesDisabled -> R.string.status_off
        CaptureStatus.Unavailable -> R.string.status_unavailable
        CaptureStatus.Timeout -> R.string.status_timeout
        CaptureStatus.Error -> R.string.status_error
    }

@get:StringRes
val Throwable.backupMessage: Int
    get() = when ((this as? BackupException)?.problem) {
        BackupProblem.NotABackup -> R.string.backup_foreign
        BackupProblem.TooNew -> R.string.backup_new
        BackupProblem.Damaged -> R.string.backup_damaged
        BackupProblem.TooLarge -> R.string.backup_large
        null -> R.string.backup_failed
    }

@Composable
fun Pool.title(atlas: Atlas): String = when (this) {
    Pool.States -> stringResource(R.string.pool_states)
    Pool.Everywhere -> stringResource(R.string.pool_everywhere)
    Pool.Territories -> stringResource(R.string.pool_territories)
    Pool.Capitals -> stringResource(R.string.pool_capitals)
    Pool.AllCities -> stringResource(R.string.pool_all_cities)
    else -> topCount?.let { stringResource(R.string.pool_top_cities, whole(it.toLong())) }
        ?: stringResource(R.string.pool_in_state, stateCode?.let(atlas::get)?.name.orEmpty())
}
