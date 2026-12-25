package io.github.kusl.statequiz.data.history

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import io.github.kusl.statequiz.domain.Backup
import io.github.kusl.statequiz.domain.BackupException
import io.github.kusl.statequiz.domain.BackupFormat
import io.github.kusl.statequiz.domain.BackupProblem
import io.github.kusl.statequiz.domain.Event
import io.github.kusl.statequiz.domain.Recorded
import io.github.kusl.statequiz.domain.Uuid7
import io.github.kusl.statequiz.domain.utcText
import java.io.File

object SqliteBackup {
    private val Signature = "SQLite format 3\u0000".toByteArray()
    private val Tables = listOf(
        "CREATE TABLE meta (name TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)",
        "CREATE TABLE answers (id TEXT PRIMARY KEY NOT NULL, at TEXT NOT NULL, pool TEXT NOT NULL, topic TEXT NOT NULL, " +
            "difficulty TEXT NOT NULL, separation REAL NOT NULL, first TEXT NOT NULL, second TEXT NOT NULL, chosen TEXT NOT NULL, " +
            "correct TEXT NOT NULL, response_millis INTEGER NOT NULL, context TEXT)",
        "CREATE TABLE swipes (id TEXT PRIMARY KEY NOT NULL, at TEXT NOT NULL, place TEXT NOT NULL, liked INTEGER NOT NULL, context TEXT)",
        "CREATE TABLE matches (id TEXT PRIMARY KEY NOT NULL, at TEXT NOT NULL, winner TEXT NOT NULL, loser TEXT NOT NULL, context TEXT)",
    )

    fun matches(header: ByteArray): Boolean = header.size >= Signature.size && Signature.indices.all { header[it] == Signature[it] }

    fun write(file: File, backup: Backup) {
        SQLiteDatabase.deleteDatabase(file)
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.rawQuery("PRAGMA journal_mode = DELETE", null).use(Cursor::moveToFirst)
            db.beginTransaction()
            try {
                Tables.forEach(db::execSQL)
                mapOf(
                    "format" to BackupFormat.NAME,
                    "format_version" to BackupFormat.VERSION.toString(),
                    "export_id" to backup.exportId.toString(),
                    "exported_at" to utcText(backup.exportId.timestampMillis),
                    "app_version" to backup.appVersion,
                ).forEach { (name, value) -> db.insertOrThrow("meta", null, ContentValues().apply { put("name", name); put("value", value) }) }
                val rows = HistoryRows(backup.events.sortedBy { it.event.id })
                rows.answers.forEach { row ->
                    db.insertOrThrow("answers", null, values(row.id, row.at, row.context).apply {
                        put("pool", row.pool)
                        put("topic", row.topic)
                        put("difficulty", row.difficulty)
                        put("separation", row.separation)
                        put("first", row.first)
                        put("second", row.second)
                        put("chosen", row.chosen)
                        put("correct", row.correct)
                        put("response_millis", row.responseMillis)
                    })
                }
                rows.swipes.forEach { row ->
                    db.insertOrThrow("swipes", null, values(row.id, row.at, row.context).apply {
                        put("place", row.place)
                        put("liked", row.liked)
                    })
                }
                rows.matches.forEach { row ->
                    db.insertOrThrow("matches", null, values(row.id, row.at, row.context).apply {
                        put("winner", row.winner)
                        put("loser", row.loser)
                    })
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun read(file: File): Backup = try {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY) { }.use(::read)
    } catch (e: SQLiteException) {
        throw BackupException(BackupProblem.Damaged, e.message, e)
    }

    private fun read(db: SQLiteDatabase): Backup {
        val tables = db.rows("SELECT name FROM sqlite_master WHERE type = 'table'") { it.getString(0) }
        if (!tables.containsAll(listOf("meta", "answers", "swipes", "matches"))) throw BackupException(BackupProblem.NotABackup)
        val meta = db.rows("SELECT name, value FROM meta") { it.getString(0) to it.getString(1) }.toMap()
        BackupFormat.checkVersion(meta["format"], meta["format_version"]?.toIntOrNull())
        if (db.rows("PRAGMA quick_check") { it.getString(0) } != listOf("ok")) throw BackupException(BackupProblem.Damaged)

        val answers = db.events("SELECT * FROM answers") {
            AnswerRow(
                text("id"), checkedTime(), text("pool"), text("topic"), text("difficulty"), getDouble(getColumnIndexOrThrow("separation")),
                text("first"), text("second"), text("chosen"), text("correct"), getLong(getColumnIndexOrThrow("response_millis")), optional("context"),
            ).toRecorded()
        }
        val swipes = db.events("SELECT * FROM swipes") {
            SwipeRow(text("id"), checkedTime(), text("place"), getInt(getColumnIndexOrThrow("liked")) != 0, optional("context")).toRecorded()
        }
        val matches = db.events("SELECT * FROM matches") {
            MatchRow(text("id"), checkedTime(), text("winner"), text("loser"), optional("context")).toRecorded()
        }
        val exportId = BackupFormat.guarded("The export id") { Uuid7.parse(meta["export_id"].orEmpty()) }
        return Backup(exportId, meta["app_version"].orEmpty(), answers + swipes + matches)
    }

    private fun values(id: String, at: Long, context: String?) = ContentValues().apply {
        put("id", id)
        put("at", utcText(at))
        put("context", context)
    }

    private fun Cursor.text(column: String): String = requireNotNull(optional(column)) { "$column is missing" }

    private fun Cursor.optional(column: String): String? = getString(getColumnIndexOrThrow(column))

    private fun Cursor.checkedTime(): Long = BackupFormat.checkedId(text("id"), text("at")).timestampMillis

    private fun <T> SQLiteDatabase.rows(sql: String, read: (Cursor) -> T): List<T> = rawQuery(sql, null).use { cursor ->
        buildList { while (cursor.moveToNext()) add(read(cursor)) }
    }

    private fun <E : Event> SQLiteDatabase.events(sql: String, read: Cursor.() -> Recorded<E>): List<Recorded<E>> =
        BackupFormat.guarded(sql.substringAfterLast(' ')) { rows(sql, read) }
}
