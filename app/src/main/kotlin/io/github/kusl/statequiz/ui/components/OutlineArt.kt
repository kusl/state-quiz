package io.github.kusl.statequiz.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.Outline
import io.github.kusl.statequiz.domain.Place

@Composable
fun OutlineArt(atlas: Atlas, place: Place, modifier: Modifier = Modifier) {
    val outline = atlas.outline(place) ?: return Spacer(modifier)
    val fill = MaterialTheme.colorScheme.secondaryContainer
    val line = MaterialTheme.colorScheme.secondary
    val pin = MaterialTheme.colorScheme.primary
    val halo = MaterialTheme.colorScheme.surfaceContainerLowest
    Spacer(
        modifier.drawWithCache {
            val inset = 6.dp.toPx()
            val scale = minOf((size.width - 2 * inset) / outline.width, (size.height - 2 * inset) / outline.height)
            val origin = Offset((size.width - outline.width * scale) / 2, (size.height - outline.height * scale) / 2)
            val path = outline.toPath(origin, scale)
            val stroke = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round)
            val spot = place.takeIf { it.isCity }?.let(outline::locate)?.let { (x, y) -> origin + Offset(x, y) * scale }
            onDrawBehind {
                drawPath(path, fill)
                drawPath(path, line, style = stroke)
                if (spot != null) {
                    drawCircle(pin.copy(alpha = 0.3f), 11.dp.toPx(), spot)
                    drawCircle(halo, 6.dp.toPx(), spot)
                    drawCircle(pin, 4.5.dp.toPx(), spot)
                }
            }
        },
    )
}

private fun Outline.toPath(origin: Offset, scale: Float) = Path().apply {
    fillType = PathFillType.EvenOdd
    rings.forEach { ring ->
        for (i in ring.indices step 2) {
            val x = origin.x + ring[i] * scale
            val y = origin.y + ring[i + 1] * scale
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}
