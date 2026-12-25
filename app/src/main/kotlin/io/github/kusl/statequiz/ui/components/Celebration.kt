package io.github.kusl.statequiz.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.kusl.statequiz.ui.theme.LocalReduceMotion
import io.github.kusl.statequiz.ui.theme.LocalVerdictColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Stable
class CelebrationState {
    internal data class Moment(val id: Int, val message: String)

    internal var current by mutableStateOf<Moment?>(null)
        private set
    private var count = 0

    fun celebrate(message: String) {
        current = Moment(++count, message)
    }

    internal fun finish(id: Int) {
        if (current?.id == id) current = null
    }
}

val LocalCelebration = staticCompositionLocalOf { CelebrationState() }

private const val SPARKS = 72
private const val BURST_MS = 1_500
private const val HOLD_MS = 1_700L

@Composable
fun CelebrationOverlay(state: CelebrationState, modifier: Modifier = Modifier) {
    val moment = state.current ?: return
    key(moment.id) {
        val reduceMotion = LocalReduceMotion.current
        val burst = remember { Animatable(0f) }
        val scale = remember { Animatable(if (reduceMotion) 1f else 0.7f) }
        val alpha = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            if (!reduceMotion) {
                launch { burst.animateTo(1f, tween(BURST_MS, easing = LinearEasing)) }
                launch { scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) }
            }
            alpha.animateTo(1f, tween(160))
            delay(HOLD_MS)
            alpha.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
            state.finish(moment.id)
        }
        Box(modifier.fillMaxSize().testTag("celebration")) {
            if (!reduceMotion) Sparks(moment.id) { burst.value }
            Banner(
                moment.message,
                Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 72.dp, start = 24.dp, end = 24.dp)
                    .graphicsLayer {
                        this.alpha = alpha.value
                        scaleX = scale.value
                        scaleY = scale.value
                    },
            )
        }
    }
}

@Composable
private fun Banner(message: String, modifier: Modifier) {
    val success = LocalVerdictColors.current.right
    Row(
        modifier
            .shadow(8.dp, CircleShape)
            .background(success.accent, CircleShape)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(AppIcons.Sparkle, contentDescription = null, tint = success.onAccent)
        Text(
            message,
            color = success.onAccent,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp),
        )
    }
}

private class Spark(val angle: Float, val speed: Float, val spin: Float, val size: Float, val color: Int, val ribbon: Boolean)

@Composable
private fun Sparks(seed: Int, progress: () -> Float) {
    val scheme = MaterialTheme.colorScheme
    val verdict = LocalVerdictColors.current
    val colors = remember(scheme, verdict) {
        listOf(scheme.primary, scheme.secondary, scheme.tertiary, verdict.right.accent, verdict.gold)
    }
    val sparks = remember(seed) {
        val random = Random(seed)
        List(SPARKS) {
            Spark(
                angle = random.nextFloat() * 2 * PI.toFloat(),
                speed = 0.35f + random.nextFloat() * 0.65f,
                spin = random.nextFloat() * 540f - 270f,
                size = 0.5f + random.nextFloat(),
                color = random.nextInt(colors.size),
                ribbon = random.nextInt(3) == 0,
            )
        }
    }
    Canvas(Modifier.fillMaxSize()) { drawSparks(sparks, colors, progress()) }
}

private fun DrawScope.drawSparks(sparks: List<Spark>, colors: List<Color>, t: Float) {
    if (t <= 0f || t >= 1f) return
    val origin = Offset(size.width / 2, size.height * 0.24f)
    val reach = size.minDimension * 0.62f
    val eased = 1 - (1 - t) * (1 - t) * (1 - t)
    val fall = size.height * 0.34f * t * t
    val fade = ((1 - t) / 0.4f).coerceAtMost(1f)
    val unit = 5.dp.toPx()
    sparks.forEach { spark ->
        val distance = reach * spark.speed * eased
        val at = Offset(origin.x + cos(spark.angle) * distance, origin.y + sin(spark.angle) * distance * 0.8f + fall)
        val color = colors[spark.color].copy(alpha = fade)
        val length = unit * spark.size
        if (spark.ribbon) {
            val turn = (spark.spin * t) * PI.toFloat() / 180 + spark.angle
            val half = Offset(cos(turn) * length * 1.4f, sin(turn) * length * 1.4f)
            drawLine(color, at - half, at + half, strokeWidth = unit * 0.55f, cap = StrokeCap.Round)
        } else {
            drawCircle(color, length * 0.6f, at)
        }
    }
}
