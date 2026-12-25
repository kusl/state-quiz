package io.github.kusl.statequiz.domain

enum class ThemeMode { System, Night, Day, HighContrast }

data class Settings(
    val theme: ThemeMode = ThemeMode.System,
    val units: UnitSystem = UnitSystem.Customary,
    val sound: Boolean = true,
    val haptics: Boolean = true,
    val reduceMotion: Boolean = false,
    val captureContext: Boolean = false,
    val quizPool: Pool = Pool.States,
    val quizTopic: Topic = Topic.Population,
    val quizDifficulty: Difficulty = Difficulty.Easy,
    val swipePool: Pool = Pool.Everywhere,
    val matchPool: Pool = Pool.Everywhere,
)
