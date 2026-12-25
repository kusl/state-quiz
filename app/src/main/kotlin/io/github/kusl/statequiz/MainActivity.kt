package io.github.kusl.statequiz

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.kusl.statequiz.ui.App

class MainActivity : ComponentActivity() {
    private val container get() = (application as StateQuizApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { App(container) }
    }

    override fun onStart() {
        super.onStart()
        container.prefetchLocation()
    }
}
