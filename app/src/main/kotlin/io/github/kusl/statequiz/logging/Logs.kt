package io.github.kusl.statequiz.logging

import android.util.Log

enum class LogLevel(val priority: Int, val letter: Char) {
    Debug(Log.DEBUG, 'D'),
    Info(Log.INFO, 'I'),
    Warn(Log.WARN, 'W'),
    Error(Log.ERROR, 'E'),
}

fun interface LogSink {
    fun write(level: LogLevel, tag: String, message: String, error: Throwable?)
}

object Logs {
    @Volatile private var sinks: List<LogSink> = emptyList()

    fun sendTo(vararg targets: LogSink) {
        sinks = targets.toList()
    }

    fun write(level: LogLevel, tag: String, message: String, error: Throwable? = null) = sinks.forEach { it.write(level, tag, message, error) }
}

class Logger(private val tag: String) {
    fun d(message: String) = Logs.write(LogLevel.Debug, tag, message)
    fun i(message: String) = Logs.write(LogLevel.Info, tag, message)
    fun w(message: String, error: Throwable? = null) = Logs.write(LogLevel.Warn, tag, message, error)
    fun e(message: String, error: Throwable? = null) = Logs.write(LogLevel.Error, tag, message, error)
}

object LogcatSink : LogSink {
    const val TAG = "StateQuiz"

    override fun write(level: LogLevel, tag: String, message: String, error: Throwable?) {
        val text = if (error == null) "[$tag] $message" else "[$tag] $message\n${error.stackTraceToString()}"
        Log.println(level.priority, TAG, text)
    }
}
