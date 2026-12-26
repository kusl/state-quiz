package io.github.kusl.statequiz.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.kusl.statequiz.data.history.SqliteBackup
import io.github.kusl.statequiz.domain.Backup
import io.github.kusl.statequiz.domain.BackupException
import io.github.kusl.statequiz.domain.BackupFormat
import io.github.kusl.statequiz.domain.BackupProblem
import io.github.kusl.statequiz.domain.JsonBackup
import io.github.kusl.statequiz.logging.Logger
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class BackupKind(val extension: String, val mimeType: String) {
    Json("json", "application/json"),
    Sqlite("db", "application/vnd.sqlite3"),
}

class BackupFiles(context: Context, private val io: CoroutineDispatcher = Dispatchers.IO) {
    private val app = context.applicationContext
    private val log = Logger("Backup")

    fun suggestedName(kind: BackupKind): String = BackupFormat.fileName(System.currentTimeMillis(), kind.extension)

    suspend fun save(uri: Uri, backup: Backup, kind: BackupKind) = withContext(io) {
        val file = render(backup, kind)
        try {
            val output = app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open $uri")
            output.use { out -> file.inputStream().use { it.copyTo(out) } }
            log.i("Saved ${backup.events.size} entries as $kind, ${file.length()} bytes")
        } finally {
            file.delete()
        }
    }

    suspend fun share(backup: Backup, kind: BackupKind): Uri = withContext(io) {
        val file = render(backup, kind)
        log.i("Sharing ${backup.events.size} entries as $kind, ${file.length()} bytes")
        FileProvider.getUriForFile(app, "${app.packageName}.files", file)
    }

    suspend fun load(uri: Uri): Backup = withContext(io) {
        val input = app.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
        input.use { load(it) }
    }

    fun load(input: InputStream): Backup {
        val file = File.createTempFile("import", null, app.cacheDir)
        try {
            file.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_BYTES) throw BackupException(BackupProblem.TooLarge)
                    output.write(buffer, 0, count)
                }
            }
            val backup = when {
                SqliteBackup.matches(header(file)) -> SqliteBackup.read(file)
                startsLikeJson(file) -> readJson(file)
                else -> throw BackupException(BackupProblem.NotABackup)
            }
            log.i("Read a backup of ${backup.events.size} entries, ${file.length()} bytes")
            return backup
        } finally {
            file.delete()
        }
    }

    private fun header(file: File): ByteArray = file.inputStream().use { input ->
        ByteArray(HEADER_BYTES).let { it.copyOf(input.read(it).coerceAtLeast(0)) }
    }

    private fun startsLikeJson(file: File): Boolean = file.bufferedReader().use { reader ->
        generateSequence { reader.read().takeIf { it >= 0 } }.map(Int::toChar).firstOrNull { !it.isWhitespace() && it != '\uFEFF' } == '{'
    }

    private fun readJson(file: File): Backup = try {
        JsonBackup.decode(file.readText().removePrefix("\uFEFF"))
    } catch (e: OutOfMemoryError) {
        throw BackupException(BackupProblem.TooLarge, cause = e)
    }

    private fun render(backup: Backup, kind: BackupKind): File {
        val directory = File(app.cacheDir, "exports").apply { mkdirs() }
        directory.listFiles()?.forEach(File::delete)
        val file = File(directory, BackupFormat.fileName(backup.exportId.timestampMillis, kind.extension))
        when (kind) {
            BackupKind.Json -> file.writeText(JsonBackup.encode(backup))
            BackupKind.Sqlite -> SqliteBackup.write(file, backup)
        }
        return file
    }

    private companion object {
        const val HEADER_BYTES = 16
        const val MAX_BYTES = 64L * 1024 * 1024
    }
}
