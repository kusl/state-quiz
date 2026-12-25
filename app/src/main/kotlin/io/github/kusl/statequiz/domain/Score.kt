package io.github.kusl.statequiz.domain

data class Score(
    val points: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val correct: Int = 0,
    val answered: Int = 0,
) {
    val accuracy: Double get() = if (answered == 0) 0.0 else correct.toDouble() / answered

    fun after(answer: QuizAnswer): Score {
        if (!answer.isCorrect) return copy(streak = 0, answered = answered + 1)
        val run = streak + 1
        return Score(
            points = points + pointsFor(answer),
            streak = run,
            bestStreak = maxOf(bestStreak, run),
            correct = correct + 1,
            answered = answered + 1,
        )
    }

    companion object {
        fun replay(answers: List<QuizAnswer>): Score = answers.fold(Score(), Score::after)

        fun pointsFor(answer: QuizAnswer): Int = when (answer.difficulty) {
            Difficulty.Adaptive -> Difficulty.ofSeparation(answer.separation).points
            else -> answer.difficulty.points
        }

        fun isMilestone(streak: Int): Boolean = streak == 3 || streak == 5 || (streak > 0 && streak % 10 == 0)
    }
}
