package io.github.kusl.statequiz.domain

sealed interface Event {
    val id: Uuid7
    val at: Long get() = id.timestampMillis
}

data class QuizAnswer(
    override val id: Uuid7,
    val pool: Pool,
    val topic: Topic,
    val difficulty: Difficulty,
    val separation: Double,
    val first: String,
    val second: String,
    val chosen: String,
    val correct: String,
    val responseMillis: Long,
) : Event {
    init {
        require(first != second) { "An answer compares two different places" }
        require(chosen == first || chosen == second) { "The chosen place must be one of the two" }
        require(correct == first || correct == second) { "The correct place must be one of the two" }
        require(separation in 0.0..1.0) { "Separation must be between 0 and 1" }
        require(responseMillis >= 0) { "Response time cannot be negative" }
    }

    val isCorrect: Boolean get() = chosen == correct
}

data class SwipeVote(override val id: Uuid7, val place: String, val liked: Boolean) : Event {
    init {
        require(place.isNotBlank()) { "A swipe needs a place" }
    }
}

data class MatchVote(override val id: Uuid7, val winner: String, val loser: String) : Event {
    init {
        require(winner.isNotBlank() && loser.isNotBlank()) { "A match needs two places" }
        require(winner != loser) { "A match needs two different places" }
    }
}

data class History(
    val answers: List<QuizAnswer> = emptyList(),
    val swipes: List<SwipeVote> = emptyList(),
    val matches: List<MatchVote> = emptyList(),
) {
    val size: Int get() = answers.size + swipes.size + matches.size
    val events: List<Event> get() = answers + swipes + matches

    operator fun plus(event: Event): History = when (event) {
        is QuizAnswer -> copy(answers = answers + event)
        is SwipeVote -> copy(swipes = swipes + event)
        is MatchVote -> copy(matches = matches + event)
    }

    operator fun minus(event: Event): History = when (event) {
        is QuizAnswer -> copy(answers = answers.filterNot { it.id == event.id })
        is SwipeVote -> copy(swipes = swipes.filterNot { it.id == event.id })
        is MatchVote -> copy(matches = matches.filterNot { it.id == event.id })
    }
}

data class EventCounts(val answers: Int, val swipes: Int, val matches: Int) {
    val total: Int get() = answers + swipes + matches
}
