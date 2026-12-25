package io.github.kusl.statequiz

import android.app.Application

class StateQuizApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
