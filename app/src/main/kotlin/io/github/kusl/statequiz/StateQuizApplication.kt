package io.github.kusl.statequiz

import android.app.Application
import android.os.Build
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.kusl.statequiz.logging.CrashLogger
import io.github.kusl.statequiz.logging.LogReport
import io.github.kusl.statequiz.logging.LogStore
import io.github.kusl.statequiz.logging.LogcatSink
import io.github.kusl.statequiz.logging.Logger
import io.github.kusl.statequiz.logging.Logs
import java.io.File

class StateQuizApplication : Application() {
    private val log = Logger("App")
    val logs: LogReport by lazy { LogReport(this, LogStore(File(filesDir, "logs"))) }
    val container: AppContainer by lazy { AppContainer(this, logs) }

    override fun onCreate() {
        super.onCreate()
        Logs.sendTo(LogcatSink, logs.store)
        Thread.setDefaultUncaughtExceptionHandler(CrashLogger(logs.store, Thread.getDefaultUncaughtExceptionHandler()))
        log.i("Started ${BuildConfig.VERSION_NAME} on Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT}, ${Build.MANUFACTURER} ${Build.MODEL}")
        LogReport.describeLastExit(this)?.let(log::i)
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) = log.d("Opened")

                override fun onStop(owner: LifecycleOwner) = log.d("Left")
            },
        )
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        log.d("Android asked for memory back, level $level")
    }
}
