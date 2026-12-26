package io.github.kusl.statequiz.logging

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import io.github.kusl.statequiz.BuildConfig
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LogReport(context: Context, val store: LogStore, private val io: CoroutineDispatcher = Dispatchers.IO) {
    private val app = context.applicationContext

    suspend fun text(maxChars: Int = Int.MAX_VALUE): String = withContext(io) {
        store.flush()
        header() + "\n\n" + store.text(maxChars)
    }

    suspend fun file(): Uri {
        val text = text()
        return withContext(io) {
            val directory = File(app.cacheDir, "logs").apply { mkdirs() }
            directory.listFiles()?.forEach(File::delete)
            val file = File(directory, "state-quiz-log-${FileStamp.format(Instant.now().atZone(ZoneId.systemDefault()))}.txt")
            file.writeText(text + "\n")
            FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        }
    }

    companion object {
        const val MIME_TYPE = "text/plain"
        const val MAX_CLIP_CHARS = 100_000
        private val FileStamp = DateTimeFormatter.ofPattern("uuuu-MM-dd-HH-mm-ss", Locale.ROOT)

        fun header(): String = listOf(
            "State Quiz ${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_TYPE})",
            "Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT}",
            "${Build.MANUFACTURER} ${Build.MODEL}",
            "Times are in ${ZoneId.systemDefault()}",
        ).joinToString("\n")

        fun describeLastExit(context: Context): String? {
            if (Build.VERSION.SDK_INT < 30) return null
            val manager = context.getSystemService(ActivityManager::class.java) ?: return null
            return manager.getHistoricalProcessExitReasons(null, 0, 1).firstOrNull()?.let(::describe)
        }

        @RequiresApi(30)
        private fun describe(exit: ApplicationExitInfo): String {
            val reason = when (exit.reason) {
                ApplicationExitInfo.REASON_ANR -> "it stopped responding"
                ApplicationExitInfo.REASON_CRASH -> "it crashed"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "it crashed in native code"
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "it failed to start"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "the phone was low on memory"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "it used too many resources"
                ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> "it was closed or updated"
                else -> "reason ${exit.reason}"
            }
            return listOfNotNull("The last run ended because $reason", exit.description).joinToString(": ")
        }
    }
}
