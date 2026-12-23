package app.brumi.core.theme.slots

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.brumi.core.theme.BrumiTheme
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Winter: now and then a snow shower drifts over the map, and then it is dry again for a while. */
internal object Snowfall {
    val showers: Slot<MapOverlayParams> = { p, m -> SnowShowers(p, m) }
}

/** A flake that falls again and again while the shower lasts, each time at another place. */
private class Flake(rnd: Random) {
    val radiusDp = 2f + 5f * rnd.nextFloat() * rnd.nextFloat()

    /** Big flakes are close by and fall faster. */
    val fallMs = (11_500 - 900 * radiusDp + 1_500 * rnd.nextFloat()).toLong()
    val firstMs = (fallMs * rnd.nextFloat()).toLong()
    val x = rnd.nextFloat()
    val swayDp = 8f + 14f * rnd.nextFloat()
    val swayMs = 2_600f + 2_200f * rnd.nextFloat()
}

@Composable
private fun SnowShowers(p: MapOverlayParams, modifier: Modifier) {
    // Hanging flakes would only look like spots on the map, so without movement there is no snow.
    if (!p.animated || !ValueAnimator.areAnimatorsEnabled()) return
    val v = BrumiTheme.current.variant
    val fill = v.extra("snow", Color.White)
    val edge = v.extra("snowEdge", v.map.label)
    val flakes = remember { Random(FLAKES).let { rnd -> List(FLAKES) { Flake(rnd) } } }
    // Time into the shower; negative while it is dry.
    var time by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(Unit) {
        val rnd = Random(System.nanoTime())
        delay(FIRST_MS)
        while (true) {
            val start = withFrameMillis { it }
            val end = SHOWER_MS + flakes.maxOf { it.fallMs }
            do {
                withFrameMillis { time = it - start }
            } while (time < end)
            time = -1
            // No frames are drawn while it is dry.
            delay(rnd.nextLong(DRY_MIN_MS, DRY_MAX_MS))
        }
    }
    Canvas(modifier.fillMaxSize()) {
        if (time >= 0) flakes.forEach { drawFlake(it, time, fill, edge) }
    }
}

private fun DrawScope.drawFlake(f: Flake, time: Long, fill: Color, edge: Color) {
    val since = time - f.firstMs
    if (since < 0) return
    val round = since / f.fallMs
    // The shower ends by itself: flakes in the air still come down, no new ones follow.
    if (f.firstMs + round * f.fallMs > SHOWER_MS) return
    val fallen = (since % f.fallMs) / f.fallMs.toFloat()
    val r = f.radiusDp.dp.toPx()
    val sway = f.swayDp.dp.toPx() * sin(2 * PI * time / f.swayMs + f.x * 9).toFloat()
    val at = Offset((f.x + round * 0.382f) % 1f * size.width + sway, -r + fallen * (size.height + 2 * r))
    // The edge keeps white flakes visible over a white landscape.
    if (f.radiusDp < CRYSTAL_DP) {
        drawCircle(edge, r, at, style = Stroke(1.6.dp.toPx()))
        drawCircle(fill, r, at)
    } else {
        val turn = time / f.swayMs * 0.5f
        drawCrystal(at, r * 1.4f, turn, edge, 3.dp.toPx())
        drawCrystal(at, r * 1.4f, turn, fill, 1.3.dp.toPx())
    }
}

/** A snow crystal: three crossing lines with a small branch near every tip. */
private fun DrawScope.drawCrystal(at: Offset, r: Float, turn: Float, color: Color, width: Float) {
    fun towards(angle: Double, far: Float) = Offset(cos(angle).toFloat(), sin(angle).toFloat()) * far
    for (k in 0 until 6) {
        val a = turn + k * PI / 3
        val fork = at + towards(a, r * 0.55f)
        drawLine(color, at, at + towards(a, r), width, StrokeCap.Round)
        drawLine(color, fork, fork + towards(a + PI / 4, r * 0.35f), width, StrokeCap.Round)
        drawLine(color, fork, fork + towards(a - PI / 4, r * 0.35f), width, StrokeCap.Round)
    }
}

private const val FLAKES = 75

/** From this size a flake is drawn as a crystal instead of a dot. */
private const val CRYSTAL_DP = 3.2f
private const val FIRST_MS = 4_000L
private const val SHOWER_MS = 22_000L
private const val DRY_MIN_MS = 45_000L
private const val DRY_MAX_MS = 120_000L
