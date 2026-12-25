package io.github.kusl.statequiz.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object AppIcons {
    val Quiz by icon("Quiz", "M12 3.5A8.5 8.5 0 1 1 12 20.5A8.5 8.5 0 1 1 12 3.5Z", "M9.4 9.6A2.7 2.7 0 1 1 13.2 12.1C12.3 12.6 12 13 12 13.9", "M12 16.6V16.65")
    val Swipe by icon("Swipe", "M8 5H18.5V19H8Z", "M5.5 7V17", "M3 9V15")
    val Match by icon("Match", "M3.5 5H9.5V19H3.5Z", "M14.5 5H20.5V19H14.5Z", "M12 9V15")
    val Trophy by icon("Trophy", "M7.5 4H16.5V10A4.5 4.5 0 0 1 7.5 10Z", "M7.5 5.5H4C4 9 5.3 10.8 7.8 11", "M16.5 5.5H20C20 9 18.7 10.8 16.2 11", "M12 14.5V18", "M8 20.5H16")
    val Tune by icon("Tune", "M4 7H13", "M17 7H20", "M15 5V9", "M4 17H7", "M11 17H20", "M9 15V19")
    val Heart by icon("Heart", "M12 19.5C5 15 3.5 11.8 3.5 9.2A4.4 4.4 0 0 1 12 7.4A4.4 4.4 0 0 1 20.5 9.2C20.5 11.8 19 15 12 19.5Z")
    val Close by icon("Close", "M6 6L18 18", "M18 6L6 18")
    val Check by icon("Check", "M5 12.5L10 17.5L19.5 7")
    val ChevronDown by icon("ChevronDown", "M6 9.5L12 15.5L18 9.5")
    val ArrowRight by icon("ArrowRight", "M5 12H19", "M13 6L19 12L13 18")
    val Search by icon("Search", "M10.5 4A6.5 6.5 0 1 1 10.5 17A6.5 6.5 0 1 1 10.5 4Z", "M15.3 15.3L20.5 20.5")
    val Sparkle by icon("Sparkle", "M11 4L12.9 10.1L19 12L12.9 13.9L11 20L9.1 13.9L3 12L9.1 10.1Z", "M19 3.5V7.5", "M17 5.5H21")

    private fun icon(name: String, vararg paths: String): Lazy<ImageVector> = lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder("StateQuiz.$name", 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { path ->
                addPath(
                    pathData = addPathNodes(path),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
    }
}
