package io.github.kusl.statequiz.feedback

enum class FeedbackEvent { Tap, Toggle, Pick, Like, Pass, Correct, Incorrect, Milestone, Success }

fun interface FeedbackChannel {
    fun perform(event: FeedbackEvent)
}
