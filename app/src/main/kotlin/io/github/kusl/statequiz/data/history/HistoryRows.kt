package io.github.kusl.statequiz.data.history

import io.github.kusl.statequiz.domain.ContextSnapshot
import io.github.kusl.statequiz.domain.Difficulty
import io.github.kusl.statequiz.domain.Event
import io.github.kusl.statequiz.domain.EventJson
import io.github.kusl.statequiz.domain.MatchVote
import io.github.kusl.statequiz.domain.Pool
import io.github.kusl.statequiz.domain.QuizAnswer
import io.github.kusl.statequiz.domain.Recorded
import io.github.kusl.statequiz.domain.SwipeVote
import io.github.kusl.statequiz.domain.Topic
import io.github.kusl.statequiz.domain.Uuid7
import io.github.kusl.statequiz.domain.withoutContent
import kotlinx.serialization.SerializationException

class HistoryRows(events: List<Recorded<Event>>) {
    val answers = events.mapNotNull { (event, context) -> (event as? QuizAnswer)?.toRow(context) }
    val swipes = events.mapNotNull { (event, context) -> (event as? SwipeVote)?.toRow(context) }
    val matches = events.mapNotNull { (event, context) -> (event as? MatchVote)?.toRow(context) }
}

fun ContextSnapshot.toJson(): String = EventJson.encodeToString(ContextSnapshot.serializer(), this)

private fun String.toSnapshot(): ContextSnapshot = try {
    EventJson.decodeFromString(ContextSnapshot.serializer(), this)
} catch (e: SerializationException) {
    throw IllegalArgumentException(e.withoutContent())
}

private fun QuizAnswer.toRow(context: ContextSnapshot?) = AnswerRow(
    id.toString(), at, pool.id, topic.name, difficulty.name, separation, first, second, chosen, correct, responseMillis, context?.toJson(),
)

private fun SwipeVote.toRow(context: ContextSnapshot?) = SwipeRow(id.toString(), at, place, liked, context?.toJson())

private fun MatchVote.toRow(context: ContextSnapshot?) = MatchRow(id.toString(), at, winner, loser, context?.toJson())

fun AnswerRow.toEvent() = QuizAnswer(
    Uuid7.parse(id),
    requireNotNull(Pool.parse(pool)) { "Unknown pool $pool" },
    Topic.valueOf(topic),
    Difficulty.valueOf(difficulty),
    separation,
    first,
    second,
    chosen,
    correct,
    responseMillis,
)

fun SwipeRow.toEvent() = SwipeVote(Uuid7.parse(id), place, liked)

fun MatchRow.toEvent() = MatchVote(Uuid7.parse(id), winner, loser)

fun AnswerRow.toRecorded() = Recorded(toEvent(), context?.toSnapshot())

fun SwipeRow.toRecorded() = Recorded(toEvent(), context?.toSnapshot())

fun MatchRow.toRecorded() = Recorded(toEvent(), context?.toSnapshot())
