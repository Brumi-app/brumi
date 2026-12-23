package app.brumi.core.theme.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.brumi.core.theme.tokens.StartLook
import app.brumi.core.theme.tokens.StartPattern
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** The colours and pattern of [look] over the whole area, at the scale the app icon has on the start screen. */
@Composable
fun StartBackdrop(look: StartLook, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (look.colors.size > 1) drawRect(Brush.verticalGradient(look.colors))
        look.pattern?.let { pattern(it, look.patternColor) }
    }
}

@Suppress("CyclomaticComplexMethod")
private fun DrawScope.pattern(pattern: StartPattern, color: Color) {
    when (pattern) {
        StartPattern.HALFTONE -> halftone(color)
        StartPattern.STUDS -> cells(48.dp) { x, y, _ -> drawCircle(color, 16.dp.toPx(), Offset(x, y)) }
        StartPattern.CHECKER -> checker(color)
        StartPattern.STRIPES -> diagonals(color, every = 48.dp, width = 24.dp)
        StartPattern.WEAVE -> diagonals(color, every = 13.dp, width = 4.dp)
        StartPattern.SCANLINES ->
            lines(
                13.dp,
                size.height,
            ) { drawRect(color, Offset(0f, it), Size(size.width, 5.dp.toPx())) }
        StartPattern.GRID -> grid(color)
        StartPattern.RAYS -> rays(color)
        StartPattern.RINGS -> rings(color)
        StartPattern.WAVES -> waves(color)
        StartPattern.HILLS -> hills(color)
        StartPattern.FOLDS -> folds(color)
        StartPattern.TRACK -> track(color)
        StartPattern.DRIPS -> drips(color)
        StartPattern.FRAME -> frame(color)
        StartPattern.SNOW -> scatter(62.dp) { at, r -> drawCircle(color, (2.5f + 5f * r).dp.toPx(), at) }
        StartPattern.STARS -> scatter(70.dp) { at, r -> star(color, at, (4f + 8f * r).dp.toPx()) }
        StartPattern.FLOWERS -> scatter(96.dp) { at, r -> flower(color, at, (5f + 2.5f * r).dp.toPx()) }
        StartPattern.LEAVES -> scatter(92.dp) { at, r -> leaf(color, at, (13f + 7f * r).dp.toPx()) }
        StartPattern.SHAPES -> shapes(color)
        StartPattern.GEARS -> scatter(150.dp) { at, r -> gear(color, at, (28f + 22f * r).dp.toPx()) }
    }
}

/** Calls [draw] with the centre and the column plus row of every cell of [step], counted from the middle. */
private inline fun DrawScope.cells(step: Dp, draw: (Float, Float, Int) -> Unit) {
    val s = step.toPx()
    val nx = ceil(center.x / s).toInt() + 1
    val ny = ceil(center.y / s).toInt() + 1
    for (row in -ny..ny) for (col in -nx..nx) draw(center.x + (col + 0.5f) * s, center.y + (row + 0.5f) * s, col + row)
}

private inline fun DrawScope.lines(step: Dp, until: Float, draw: (Float) -> Unit) {
    val s = step.toPx()
    repeat(ceil(until / s).toInt()) { draw(it * s) }
}

/** Loose spots with some disorder, the same every time, and none behind the logo. [draw] gets a size from 0 to 1. */
private inline fun DrawScope.scatter(step: Dp, draw: (Offset, Float) -> Unit) {
    val rnd = Random(step.value.toInt())
    val free = LOGO_HALF.toPx() + step.toPx() / 5
    cells(step) { x, y, _ ->
        val at =
            Offset(
                x + (rnd.nextFloat() - 0.5f) * step.toPx() * 0.6f,
                y + (rnd.nextFloat() - 0.5f) * step.toPx() * 0.6f,
            )
        val r = rnd.nextFloat()
        if (max(abs(at.x - center.x), abs(at.y - center.y)) > free) draw(at, r)
    }
}

private fun DrawScope.halftone(color: Color) {
    val step = 15.dp.toPx()
    repeat(ceil(size.height / step).toInt() + 1) { row ->
        val radius = (1f + 7.5f * row * step / size.height).dp.toPx()
        repeat(ceil(size.width / step).toInt() + 1) { col ->
            drawCircle(color, radius, Offset((col + (row % 2) * 0.5f) * step, row * step))
        }
    }
}

private fun DrawScope.checker(color: Color) {
    val s = 36.dp.toPx()
    cells(36.dp) { x, y, n -> if (n % 2 != 0) drawRect(color, Offset(x - s / 2, y - s / 2), Size(s, s)) }
}

private fun DrawScope.diagonals(color: Color, every: Dp, width: Dp) {
    val h = size.height
    lines(every, size.width + h) { x ->
        drawPath(
            polygon(
                listOf(Offset(x, 0f), Offset(x + width.toPx(), 0f), Offset(x + width.toPx() - h, h), Offset(x - h, h)),
            ),
            color,
        )
    }
}

private fun DrawScope.grid(color: Color) {
    val w = 2.dp.toPx()
    cells(27.dp) { x, y, _ ->
        // One line per column and row would do, but the cells are few and this keeps the middle in the middle.
        drawRect(color, Offset(x, y), Size(27.dp.toPx(), w))
        drawRect(color, Offset(x, y + w), Size(w, 27.dp.toPx() - w))
    }
}

private fun DrawScope.rays(color: Color) {
    val r = size.width + size.height
    repeat(RAYS) {
        val a = 2 * PI.toFloat() * it / RAYS
        val b = a + PI.toFloat() / RAYS
        drawPath(polygon(listOf(center, center + polar(a, r), center + polar(b, r))), color)
    }
}

private fun DrawScope.rings(color: Color) {
    lines(
        29.dp,
        max(size.width, size.height) * 0.6f,
    ) { drawCircle(color, it + 32.dp.toPx(), style = Stroke(5.dp.toPx())) }
}

private fun DrawScope.waves(color: Color) {
    val half = 32.dp.toPx()
    lines(32.dp, size.height + half) { y ->
        val path = Path().apply { moveTo(-half, y) }
        repeat(ceil(size.width / half).toInt() + 2) {
            path.relativeQuadraticTo(half / 2, if (it % 2 == 0) -half else half, half, 0f)
        }
        drawPath(path, color, style = Stroke(5.dp.toPx()))
    }
}

/** Two rows of hills low on the screen, the far one fainter. */
private fun DrawScope.hills(color: Color) {
    fun row(top: Float, swing: Float) =
        Path().apply {
            val (w, h) = size
            moveTo(0f, h * top)
            cubicTo(w * 0.3f, h * (top - swing), w * 0.45f, h * (top + swing), w, h * (top - swing / 3))
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
    drawPath(row(top = 0.76f, swing = -0.1f), color.copy(alpha = color.alpha * 0.5f))
    drawPath(row(top = 0.82f, swing = 0.09f), color)
}

private fun DrawScope.folds(color: Color) {
    val (w, h) = size
    drawPath(polygon(listOf(Offset.Zero, Offset(w, 0f), Offset(0f, h * 0.42f))), color)
    drawPath(polygon(listOf(Offset(w, h * 0.34f), Offset(w, h), Offset(w * 0.25f, h))), color)
    drawPath(
        polygon(listOf(Offset(0f, h * 0.7f), Offset(w * 0.4f, h), Offset(0f, h))),
        color.copy(
            alpha =
                color.alpha * 0.6f,
        ),
    )
}

private fun DrawScope.track(color: Color) {
    val y = size.height * 0.8f
    lines(30.dp, size.width) { drawRect(color, Offset(it + 8.dp.toPx(), y), Size(14.dp.toPx(), 62.dp.toPx())) }
    listOf(12.dp, 42.dp).forEach { drawRect(color, Offset(0f, y + it.toPx()), Size(size.width, 8.dp.toPx())) }
}

private fun DrawScope.drips(color: Color) {
    val rnd = Random(DRIPS)
    val step = 34.dp.toPx()
    val top = size.height * 0.1f
    val path = Path().apply { lineTo(0f, top) }
    var x = 0f
    while (x < size.width) {
        val low = top + size.height * (0.03f + 0.15f * rnd.nextFloat())
        path.cubicTo(x + step * 0.3f, top, x + step * 0.1f, low, x + step / 2, low)
        path.cubicTo(x + step * 0.9f, low, x + step * 0.7f, top, x + step, top)
        x += step
    }
    path.lineTo(x, 0f)
    path.close()
    drawPath(path, color)
}

/** The white edge of a photo, with a tilted second one behind it. */
private fun DrawScope.frame(color: Color) {
    val w = 9.dp.toPx()
    val side = 118.dp.toPx()
    drawRect(
        color.copy(alpha = color.alpha * 0.45f),
        center - Offset(side + 3 * w, side - 2 * w),
        Size(
            2 * side,
            2 * side,
        ),
        style = Stroke(w),
    )
    drawRect(color, center - Offset(side, side), Size(2 * side, 2 * side), style = Stroke(w))
}

private fun DrawScope.shapes(color: Color) {
    val r = 24.dp.toPx()
    var kind = 0
    scatter(128.dp) { at, _ ->
        when (kind++ % 4) {
            0 -> drawCircle(color, r, at)
            1 ->
                drawPath(
                    polygon(listOf(at + Offset(0f, -r), at + Offset(r * 1.15f, r), at + Offset(-r * 1.15f, r))),
                    color,
                )
            2 -> drawRect(color, at - Offset(r * 0.8f, r * 0.8f), Size(r * 1.6f, r * 1.6f))
            else -> drawRect(color, at - Offset(r, r * 0.3f), Size(r * 2, r * 0.6f))
        }
    }
}

private fun DrawScope.star(color: Color, at: Offset, r: Float) {
    val points = List(8) { at + polar(PI.toFloat() * it / 4, if (it % 2 == 0) r else r * 0.35f) }
    drawPath(polygon(points), color)
}

private fun DrawScope.flower(color: Color, at: Offset, petal: Float) {
    repeat(5) { drawCircle(color, petal, at + polar(2 * PI.toFloat() * it / 5, petal * 1.45f)) }
}

private fun DrawScope.leaf(color: Color, at: Offset, r: Float) {
    val path =
        Path().apply {
            moveTo(at.x - r, at.y + r)
            quadraticTo(at.x - r, at.y - r, at.x + r, at.y - r)
            quadraticTo(at.x + r, at.y + r, at.x - r, at.y + r)
            close()
        }
    drawPath(path, color)
}

private fun DrawScope.gear(color: Color, at: Offset, r: Float) {
    // One path, so the teeth do not show through a see-through colour.
    val path = Path().apply { addOval(Rect(at, r)) }
    repeat(8) { path.addOval(Rect(at + polar(PI.toFloat() * it / 4, r), r * 0.26f)) }
    drawPath(path, color)
}

private fun polar(angle: Float, r: Float) = Offset(r * cos(angle), r * sin(angle))

private fun polygon(points: List<Offset>) =
    Path().apply {
        points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        close()
    }

private val LOGO_HALF = 90.dp
private const val RAYS = 12
private const val DRIPS = 7
