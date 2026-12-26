package io.github.kusl.statequiz.logging

import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LogEntry(val number: Long, val level: LogLevel, val text: String)

class LogStore(
    private val directory: File,
    private val maxFileBytes: Long = 256 * 1024,
    private val maxEntries: Int = 1_000,
    private val clock: () -> Long = System::currentTimeMillis,
) : LogSink {
    private val writer = Executors.newSingleThreadExecutor { task -> Thread(task, "log-writer").apply { isDaemon = true } }
    private val current = File(directory, "current.log")
    private val previous = File(directory, "previous.log")
    private val recent = ArrayDeque<LogEntry>()
    private val published = MutableStateFlow<List<LogEntry>>(emptyList())
    private var count = 0L

    val entries: StateFlow<List<LogEntry>> = published.asStateFlow()

    init {
        writer.execute(::load)
    }

    override fun write(level: LogLevel, tag: String, message: String, error: Throwable?) {
        val at = clock()
        writer.execute {
            val body = if (error == null) message else "$message\n${error.stackTraceToString().trimEnd()}"
            val text = "${stamp(at)} ${level.letter} $tag: ${body.take(MAX_ENTRY_CHARS)}"
            remember(level, text)
            publish()
            save(text)
        }
    }

    fun flush(timeoutMillis: Long = 2_000): Boolean = try {
        writer.submit { }.get(timeoutMillis, TimeUnit.MILLISECONDS)
        true
    } catch (_: TimeoutException) {
        false
    } catch (_: ExecutionException) {
        false
    }

    fun clear() = writer.execute {
        recent.clear()
        publish()
        current.delete()
        previous.delete()
    }

    fun text(maxChars: Int = Int.MAX_VALUE): String {
        val lines = ArrayDeque<String>()
        var size = 0
        for (entry in entries.value.asReversed()) {
            size += entry.text.length + 1
            if (size > maxChars) break
            lines.addFirst(entry.text)
        }
        return lines.joinToString("\n")
    }

    private fun load() {
        listOf(previous, current).forEach { file ->
            val block = StringBuilder()
            var level: LogLevel? = null
            fun finish() {
                level?.let { remember(it, block.toString()) }
                block.clear()
            }
            try {
                if (file.isFile) {
                    file.forEachLine { line ->
                        val start = Start.find(line)
                        if (start != null) {
                            finish()
                            level = LogLevel.entries.first { it.letter == start.groupValues[1].single() }
                            block.append(line)
                        } else if (level != null) {
                            block.append('\n').append(line)
                        }
                    }
                }
            } catch (_: IOException) {
                file.delete()
            }
            finish()
        }
        publish()
    }

    private fun remember(level: LogLevel, text: String) {
        recent.addLast(LogEntry(count++, level, text))
        while (recent.size > maxEntries) recent.removeFirst()
    }

    private fun publish() {
        published.value = recent.toList()
    }

    private fun save(text: String) {
        try {
            directory.mkdirs()
            if (current.length() > maxFileBytes) {
                previous.delete()
                current.renameTo(previous)
            }
            current.appendText(text + "\n")
        } catch (e: IOException) {
            LogcatSink.write(LogLevel.Warn, "Log", "The log could not be saved", e)
        }
    }

    private fun stamp(millis: Long) = Stamp.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

    private companion object {
        const val MAX_ENTRY_CHARS = 16_000
        val Stamp: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS", Locale.ROOT)
        val Start = Regex("""^\d\d-\d\d \d\d:\d\d:\d\d\.\d{3} ([DIWE]) """)
    }
}

class CrashLogger(private val store: LogStore, private val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(thread: Thread, error: Throwable) {
        try {
            Logs.write(LogLevel.Error, "Crash", "The app crashed on the ${thread.name} thread", error)
            store.flush()
        } finally {
            next?.uncaughtException(thread, error)
        }
    }
}
