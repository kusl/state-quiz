package io.github.kusl.statequiz.domain

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

enum class BackupProblem { NotABackup, TooNew, Damaged, TooLarge }

class BackupException(val problem: BackupProblem, message: String? = null, cause: Throwable? = null) : Exception(message ?: problem.name, cause)

data class Recorded<out E : Event>(val event: E, val context: ContextSnapshot? = null)

data class Backup(val exportId: Uuid7, val appVersion: String, val events: List<Recorded<Event>>)

@OptIn(ExperimentalSerializationApi::class)
val EventJson = Json {
    exceptionsWithDebugInfo = false
    ignoreUnknownKeys = true
    explicitNulls = false
}

private val JsonPath = Regex("""\$[\w.\[\]']*""")

fun SerializationException.withoutContent(): String = "Unreadable JSON at ${JsonPath.find(message.orEmpty())?.value ?: "an unknown place"}"

fun utcText(millis: Long): String = UtcMillis.format(Instant.ofEpochMilli(millis))

private val UtcMillis = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)

object BackupFormat {
    const val NAME = "state-quiz-backup"
    const val VERSION = 1
    private val Stamp = DateTimeFormatter.ofPattern("uuuu-MM-dd-HH-mm-ss", Locale.ROOT).withZone(ZoneOffset.UTC)

    fun fileName(millis: Long, extension: String): String = "state-quiz-${Stamp.format(Instant.ofEpochMilli(millis))}.$extension"

    fun checkVersion(format: String?, version: Int?) {
        if (format != NAME || version == null) throw BackupException(BackupProblem.NotABackup)
        if (version > VERSION) throw BackupException(BackupProblem.TooNew)
        if (version < 1) throw BackupException(BackupProblem.Damaged, "Unknown format version $version")
    }

    fun checkedId(id: String, at: String): Uuid7 = Uuid7.parse(id).also {
        require(utcText(it.timestampMillis) == at) { "its time does not match its id" }
    }

    inline fun <T> guarded(what: String, block: () -> T): T = try {
        block()
    } catch (e: IllegalArgumentException) {
        throw BackupException(BackupProblem.Damaged, "$what: ${e.message}", e)
    }
}

object JsonBackup {
    @Serializable
    private data class Document(
        val format: String,
        val formatVersion: Int,
        val exportId: String,
        val exportedAt: String,
        val appVersion: String,
        val answers: List<Answer>,
        val swipes: List<Swipe>,
        val matches: List<Match>,
    )

    @Serializable
    private data class Answer(
        val id: String,
        val at: String,
        val pool: String,
        val topic: Topic,
        val difficulty: Difficulty,
        val separation: Double,
        val first: String,
        val second: String,
        val chosen: String,
        val correct: String,
        val isCorrect: Boolean,
        val responseMillis: Long,
        val context: ContextSnapshot? = null,
    )

    @Serializable
    private data class Swipe(val id: String, val at: String, val place: String, val liked: Boolean, val context: ContextSnapshot? = null)

    @Serializable
    private data class Match(val id: String, val at: String, val winner: String, val loser: String, val context: ContextSnapshot? = null)

    private val json = Json(EventJson) { prettyPrint = true }

    fun encode(backup: Backup): String {
        val events = backup.events.sortedBy { it.event.id }
        return json.encodeToString(
            Document(
                format = BackupFormat.NAME,
                formatVersion = BackupFormat.VERSION,
                exportId = backup.exportId.toString(),
                exportedAt = utcText(backup.exportId.timestampMillis),
                appVersion = backup.appVersion,
                answers = events.mapNotNull { (event, context) ->
                    (event as? QuizAnswer)?.run {
                        Answer(
                            id.toString(), utcText(at), pool.id, topic, difficulty, separation,
                            first, second, chosen, correct, isCorrect, responseMillis, context,
                        )
                    }
                },
                swipes = events.mapNotNull { (event, context) ->
                    (event as? SwipeVote)?.run { Swipe(id.toString(), utcText(at), place, liked, context) }
                },
                matches = events.mapNotNull { (event, context) ->
                    (event as? MatchVote)?.run { Match(id.toString(), utcText(at), winner, loser, context) }
                },
            ),
        )
    }

    fun decode(text: String): Backup {
        if (BackupFormat.NAME !in text) throw BackupException(BackupProblem.NotABackup)
        val document = try {
            val root = json.parseToJsonElement(text) as? JsonObject ?: throw BackupException(BackupProblem.NotABackup)
            BackupFormat.checkVersion(
                root["format"]?.jsonPrimitive?.content,
                root["formatVersion"]?.jsonPrimitive?.intOrNull,
            )
            json.decodeFromJsonElement(Document.serializer(), root)
        } catch (e: SerializationException) {
            throw BackupException(BackupProblem.Damaged, e.withoutContent())
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupProblem.Damaged, e.message, e)
        }
        val answers = document.answers.map {
            BackupFormat.guarded("Answer ${it.id}") {
                val pool = requireNotNull(Pool.parse(it.pool)) { "unknown pool ${it.pool}" }
                val answer = QuizAnswer(
                    BackupFormat.checkedId(it.id, it.at), pool, it.topic, it.difficulty, it.separation,
                    it.first, it.second, it.chosen, it.correct, it.responseMillis,
                )
                require(answer.isCorrect == it.isCorrect) { "the result does not match the choice" }
                Recorded(answer, it.context)
            }
        }
        val swipes = document.swipes.map {
            BackupFormat.guarded("Swipe ${it.id}") { Recorded(SwipeVote(BackupFormat.checkedId(it.id, it.at), it.place, it.liked), it.context) }
        }
        val matches = document.matches.map {
            BackupFormat.guarded("Match ${it.id}") { Recorded(MatchVote(BackupFormat.checkedId(it.id, it.at), it.winner, it.loser), it.context) }
        }
        val exportId = BackupFormat.guarded("The export id") { Uuid7.parse(document.exportId) }
        return Backup(exportId, document.appVersion, answers + swipes + matches)
    }
}
