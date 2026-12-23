package app.brumi.core.theme.slots

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import app.brumi.core.theme.BrumiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** New Year's Eve: rockets go up and burst at random places over the map. */
internal object Fireworks {
    val show: Slot<MapOverlayParams> = { p, m -> FireworkShow(p, m) }
}

private enum class Burst { PEONY, RING, WILLOW }

/** One rocket: where it bursts (0..1 of the map), and when it was lit. */
private class Rocket(
    val x: Float,
    val y: Float,
    val color: Color,
    val second: Color,
    val radiusDp: Float,
    val kind: Burst,
    val lean: Float,
    val litAt: Long,
    val seed: Int,
)

@Composable
private fun FireworkShow(p: MapOverlayParams, modifier: Modifier) {
    val v = BrumiTheme.current.variant
    val colors =
        remember(v) {
            listOf(
                v.map.route,
                v.extra("fireworkPink", v.map.jam),
                v.extra("fin", v.map.label),
                v.extra("fireworkPurple", v.map.label),
            )
        }
    // Also still when the user turned animations off in Android.
    if (!p.animated || !ValueAnimator.areAnimatorsEnabled()) {
        Canvas(modifier.fillMaxSize()) {
            STILL.forEachIndexed { i, at ->
                val r = rocket(Random(i + 1), colors, at, 0)
                drawRocket(r, RISE_MS + SPREAD_MS / 3)
            }
        }
        return
    }
    val rockets = remember { mutableStateListOf<Rocket>() }
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(colors) {
        val rnd = Random(System.nanoTime())
        launch {
            while (true) {
                delay(rnd.nextLong(PAUSE_MIN_MS, PAUSE_MAX_MS))
                // Frames stand still while the app is out of sight; do not pile up rockets for later.
                val salvo = if (rnd.nextInt(5) == 0) 3 else 1
                val lit = withFrameMillis { it }
                repeat(salvo) { k ->
                    if (rockets.size < MOST) rockets += rocket(rnd, colors, place(rnd), lit + k * SALVO_MS)
                }
            }
        }
        // Only draws frames while something is in the air.
        while (true) {
            snapshotFlow { rockets.isNotEmpty() }.first { it }
            withFrameMillis { t ->
                now = t
                rockets.removeAll { t - it.litAt > RISE_MS + SPREAD_MS }
            }
        }
    }
    Canvas(modifier.fillMaxSize()) { rockets.forEach { drawRocket(it, now - it.litAt) } }
}

/** Anywhere, except around the vehicle and the road just ahead of it: that part stays calm. */
private fun place(rnd: Random): Offset {
    while (true) {
        val at = Offset(0.06f + 0.88f * rnd.nextFloat(), 0.22f + 0.56f * rnd.nextFloat())
        if (at.x !in 0.34f..0.66f || at.y < 0.32f) return at
    }
}

private fun rocket(rnd: Random, colors: List<Color>, at: Offset, lit: Long) =
    Rocket(
        at.x,
        at.y,
        colors.random(rnd),
        colors.random(rnd),
        46f + 40f * rnd.nextFloat(),
        Burst.entries.random(rnd),
        -14f + 28f * rnd.nextFloat(),
        lit,
        rnd.nextInt(),
    )

private fun DrawScope.drawRocket(r: Rocket, age: Long) {
    if (age < 0) return
    val at = Offset(r.x * size.width, r.y * size.height)
    if (age < RISE_MS) {
        // Up from below, slowing down, with a tail of sparks.
        val t = age / RISE_MS.toFloat()
        val climb = 130.dp.toPx()
        for (k in 0..6) {
            val s = (t - k * 0.045f).coerceAtLeast(0f)
            val left = (1 - s).pow(2)
            val p = at + Offset(r.lean.dp.toPx() * left, climb * left)
            drawCircle(r.color.copy(alpha = (0.9f - k * 0.13f) * (0.4f + 0.6f * t)), (2.2f - k * 0.2f).dp.toPx(), p)
        }
        return
    }
    val t = ((age - RISE_MS) / SPREAD_MS.toFloat()).coerceIn(0f, 1f)
    val reach = r.radiusDp.dp.toPx() * (1 - (1 - t).pow(3))
    val fall = r.radiusDp.dp.toPx() * t * t * if (r.kind == Burst.WILLOW) 0.9f else 0.3f
    val fade = (1 - t).pow(if (r.kind == Burst.WILLOW) 0.5f else 0.75f)
    if (t < 0.18f) {
        val flash = 1 - t / 0.18f
        val glow = r.radiusDp.dp.toPx() * 1.2f
        val light = listOf(r.color.copy(alpha = 0.45f * flash), Color.Transparent)
        drawCircle(Brush.radialGradient(light, at, glow), glow, at)
        drawCircle(Color.White.copy(alpha = 0.9f * flash), 5.dp.toPx(), at)
    }
    val rnd = Random(r.seed)
    val shells = if (r.kind == Burst.PEONY) 2 else 1
    repeat(shells) { shell ->
        val count = if (shell == 0) 18 else 10
        for (k in 0 until count) {
            val a = 2 * PI * k / count + shell * 0.2
            val spread = if (r.kind == Burst.RING) 1f else 0.78f + 0.3f * rnd.nextFloat()
            val far = reach * spread * if (shell == 0) 1f else 0.55f
            val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
            val tip = at + dir * far + Offset(0f, fall)
            val tail = at + dir * (far * (if (r.kind == Burst.RING) 0.88f else 0.62f)) + Offset(0f, fall * 0.55f)
            // Twinkling out at the end.
            val twinkle = if (t > 0.55f && rnd.nextInt(3) == 0) 0.35f + 0.65f * ((age / 60 + k) % 2) else 1f
            val color = if (shell == 0) r.color else r.second
            drawLine(color.copy(alpha = 0.75f * fade), tail, tip, 1.6.dp.toPx(), StrokeCap.Round)
            drawCircle(color.copy(alpha = fade * twinkle), 2.dp.toPx() * (1 - 0.4f * t), tip)
        }
    }
}

/** Where the bursts stand on a map that does not move. */
private val STILL = listOf(Offset(0.2f, 0.42f), Offset(0.82f, 0.3f), Offset(0.76f, 0.62f), Offset(0.14f, 0.7f))

private const val RISE_MS = 650L
private const val SPREAD_MS = 1_500L
private const val SALVO_MS = 180L
private const val PAUSE_MIN_MS = 350L
private const val PAUSE_MAX_MS = 1_600L
private const val MOST = 5
