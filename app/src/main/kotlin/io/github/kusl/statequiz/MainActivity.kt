package io.github.kusl.statequiz

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.kusl.statequiz.logging.Logger
import io.github.kusl.statequiz.ui.App

class MainActivity : ComponentActivity() {
    private val log = Logger("App")
    private val container get() = (application as StateQuizApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val screen = resources.configuration
        log.d(
            "Screen ${screen.screenWidthDp}x${screen.screenHeightDp} dp, font scale ${screen.fontScale}, " +
                "${if (screen.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) "night" else "day"}, ${if (savedInstanceState == null) "new" else "restored"}",
        )
        setContent { App(container) }
    }

    override fun onStart() {
        super.onStart()
        container.prefetchLocation()
    }
}
