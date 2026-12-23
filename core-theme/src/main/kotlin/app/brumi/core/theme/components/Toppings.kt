package app.brumi.core.theme.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.brumi.core.theme.tokens.ThemeVariant
import app.brumi.core.theme.tokens.Topping
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Draws the theme's [topping] over the top edge of a surface, after its content. It stays within the padding every
 * panel has, so it never covers text or icons. [seed] tells one surface from another.
 */
internal fun Modifier.topping(topping: Topping, variant: ThemeVariant, seed: Int): Modifier =
    when (topping) {
        Topping.None -> this
        Topping.Snow -> snow(variant)
        Topping.Garland -> garland(variant, seed)
    }

private fun Modifier.snow(variant: ThemeVariant) =
    drawWithCache {
        val fill = variant.extra("snow", Color.White)
        val edge = variant.extra("snowEdge", variant.colors.border)
        // Corners are round: the snow lies on the straight part and thins out over the bend.
        val inset = minOf(size.height * 0.28f, 14.dp.toPx())
        val cap = snowCap(size.width, inset, 1.dp.toPx())
        onDrawWithContent {
            drawContent()
            if (size.width > inset * 3) {
                drawPath(cap, edge, style = Stroke(1.5.dp.toPx()))
                drawPath(cap, fill)
            }
        }
    }

/** Snow from [inset] to the other side: a gently bumpy top, and a lower edge of uneven drips. */
private fun snowCap(width: Float, inset: Float, dp: Float): Path {
    // The same width always gives the same snow, so nothing flickers.
    val rnd = Random(width.roundToInt())
    val left = inset
    val right = width - inset
    val drips = ((right - left) / (14 * dp)).roundToInt().coerceAtLeast(3)
    val step = (right - left) / drips
    return Path().apply {
        moveTo(left, 2 * dp)
        cubicTo(left + step * 0.4f, -5 * dp, left + step, -4 * dp, left + step, -4 * dp)
        for (i in 1 until drips - 1) {
            val x = left + step * i
            quadraticTo(x + step / 2, -(4 + 2.5f * rnd.nextFloat()) * dp, x + step, -4 * dp)
        }
        cubicTo(right - step * 0.4f, -5 * dp, right, 2 * dp, right, 2 * dp)
        for (i in drips downTo 1) {
            val x = left + step * i
            val low = (if (rnd.nextInt(3) == 0) 7f else 3.5f) + 1.5f * rnd.nextFloat()
            cubicTo(x - step * 0.15f, low * dp, x - step * 0.85f, low * dp, x - step, 2 * dp)
        }
        close()
    }
}

private fun Modifier.garland(variant: ThemeVariant, seed: Int) =
    drawWithCache {
        val c = GarlandColors(variant)
        val wide = size.width > 180.dp.toPx()
        onDrawWithContent {
            drawContent()
            if (wide) drawGarland(c) else drawSingleBauble(c, c.baubles[seed.mod(3)])
        }
    }

private class GarlandColors(variant: ThemeVariant) {
    val fir = variant.extra("fir", variant.map.tree)
    val gold = variant.extra("gold", variant.colors.border)
    val baubles =
        listOf(variant.extra("bauble", variant.colors.accent), gold, variant.extra("baubleBlue", variant.colors.accent))
}

/** Fir swags along the top edge, with a bauble where they are pinned up and small lights between. */
private fun ContentDrawScope.drawGarland(c: GarlandColors) {
    val inset = 18.dp.toPx()
    val swags = ((size.width - 2 * inset) / 62.dp.toPx()).roundToInt().coerceAtLeast(2)
    val step = (size.width - 2 * inset) / swags
    val needle = 3.dp.toPx()
    val sag = 5.dp.toPx()
    for (s in 0 until swags) {
        val from = inset + s * step
        val rope = Path()
        rope.moveTo(from, 0f)
        rope.quadraticTo(from + step / 2, sag * 2, from + step, 0f)
        drawPath(rope, c.fir, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        for (k in 0..NEEDLES) {
            val t = k / NEEDLES.toFloat()
            val at = Offset(from + step * t, 4 * sag * t * (1 - t))
            val lean = if (k % 2 == 0) needle * 0.5f else -needle * 0.5f
            drawLine(c.fir, at - Offset(lean, needle), at + Offset(lean, needle), 1.4.dp.toPx(), StrokeCap.Round)
        }
        listOf(0.3f, 0.7f).forEach { t ->
            drawCircle(c.gold, 1.5.dp.toPx(), Offset(from + step * t, 4 * sag * t * (1 - t)))
        }
    }
    for (i in 0..swags) bauble(Offset(inset + i * step, 3.dp.toPx()), 4.2.dp.toPx(), c.baubles[i % 3], c.gold)
}

/** Buttons: one bauble over the top right corner, a different colour from one button to the next. */
private fun ContentDrawScope.drawSingleBauble(c: GarlandColors, color: Color) {
    if (size.height < 36.dp.toPx()) return
    val at = Offset(size.width - 7.dp.toPx(), 6.dp.toPx())
    drawLine(c.fir, at - Offset(8.dp.toPx(), 4.dp.toPx()), at, 2.5.dp.toPx(), StrokeCap.Round)
    drawLine(c.fir, at + Offset(3.dp.toPx(), 8.dp.toPx()), at, 2.5.dp.toPx(), StrokeCap.Round)
    bauble(at, 4.8.dp.toPx(), color, c.gold)
}

private fun DrawScope.bauble(at: Offset, r: Float, color: Color, cap: Color) {
    drawRoundRect(cap, at - Offset(r * 0.35f, r * 1.45f), Size(r * 0.7f, r * 0.7f), CornerRadius(r * 0.15f))
    drawCircle(color, r, at)
    drawCircle(Color.Black.copy(alpha = 0.18f), r, at, style = Stroke(r * 0.2f))
    drawCircle(Color.White.copy(alpha = 0.75f), r * 0.24f, at - Offset(r * 0.35f, r * 0.35f))
}

private const val NEEDLES = 12
