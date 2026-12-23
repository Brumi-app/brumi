package app.brumi.core.theme.slots

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.tokens.ThemeVariant

/**
 * Vehicles and map ornaments of the playful and seasonal themes, drawn as in the prototype (`carSvg()` and
 * `deco()` in prototypes/telefoon.html). The drawings use the prototype's units: the default vehicle disc has a
 * radius of 24, so 48 units are as wide as [VehicleParams.size]. Colours come from the variant's map palette
 * and its extras, so day and night each have their own.
 */
object SeasonSlots {
    val sleigh: Slot<VehicleParams> = { p, m -> SvgVehicle(p, m, HALF_SLEIGH) { v -> sleigh(v) } }
    val rocket: Slot<VehicleParams> = { p, m -> SvgVehicle(p, m, HALF_ROCKET) { v -> rocket(v) } }
    val pumpkin: Slot<VehicleParams> = { p, m -> SvgVehicle(p, m, HALF_PUMPKIN) { v -> pumpkinCar(v) } }
    val pawn: Slot<VehicleParams> = { p, m -> SvgVehicle(p, m, HALF_PAWN) { v -> pawn(v) } }
    val brick: Slot<VehicleParams> = { p, m -> SvgVehicle(p, m, HALF_BRICK) { v -> brick(v) } }

    /** Christmas: tree, present, tree, snowman. */
    val christmasDecor: Slot<MapDecorationParams> = { p, m ->
        SvgDecoration(p, m) { v ->
            when (p.index.mod(4)) {
                1 -> gift(v)
                3 -> snowman(v)
                else -> tree(v)
            }
        }
    }

    /** Halloween: pumpkin, tombstone, ghost, bat. */
    val halloweenDecor: Slot<MapDecorationParams> = { p, m ->
        SvgDecoration(p, m) { v ->
            when (p.index.mod(4)) {
                0 -> pumpkin(v, 0.8f)
                1 -> tomb(v)
                2 -> ghost(v)
                else -> bat(v)
            }
        }
    }

    // Half the width or height of each drawing's box around the vehicle's position, in prototype units.
    private const val HALF_SLEIGH = 48f
    private const val HALF_ROCKET = 34f
    private const val HALF_PUMPKIN = 30f
    private const val HALF_PAWN = 22f
    private const val HALF_BRICK = 24f
}

/** The variant whose colours a drawing uses. */
private class Palette(val variant: ThemeVariant) {
    val map = variant.map

    fun extra(
        name: String,
        fallback: Color,
    ): Color = variant.extra(name, fallback)
}

@Composable
private fun SvgVehicle(
    p: VehicleParams,
    modifier: Modifier,
    half: Float,
    draw: DrawScope.(Palette) -> Unit,
) {
    val palette = Palette(BrumiTheme.current.variant)
    val box: Dp = p.size * (2 * half / 48f)
    Canvas(modifier.size(box).semantics { contentDescription = "Jouw positie" }) {
        val unit = size.width / (2 * half)
        translate(size.width / 2, size.height / 2) {
            rotate(p.bearing, Offset.Zero) {
                scale(unit, unit, Offset.Zero) { draw(palette) }
            }
        }
    }
}

@Composable
private fun SvgDecoration(
    p: MapDecorationParams,
    modifier: Modifier,
    draw: DrawScope.(Palette) -> Unit,
) {
    val palette = Palette(BrumiTheme.current.variant)
    Canvas(modifier.size(p.size)) {
        val unit = size.width / 52f
        translate(size.width / 2, size.height / 2) {
            scale(unit, unit, Offset.Zero) { draw(palette) }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------
// Drawing helpers in prototype units
// ---------------------------------------------------------------------------------------------------------

private val parsed = HashMap<String, androidx.compose.ui.graphics.Path>()

private fun svg(d: String) = parsed.getOrPut(d) { PathParser().parsePathString(d).toPath() }

private fun DrawScope.fill(
    d: String,
    color: Color,
    alpha: Float = 1f,
) = drawPath(svg(d), color, alpha)

private fun DrawScope.line(
    d: String,
    color: Color,
    width: Float,
    round: Boolean = false,
) = drawPath(svg(d), color, style = Stroke(width, cap = if (round) StrokeCap.Round else StrokeCap.Butt))

private fun DrawScope.rect(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    color: Color,
    r: Float = 0f,
) = drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r))

private fun DrawScope.rectStroke(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    color: Color,
    r: Float,
    width: Float,
) = drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r), style = Stroke(width))

private fun DrawScope.oval(
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    color: Color,
) = drawOval(color, Offset(cx - rx, cy - ry), Size(2 * rx, 2 * ry))

private fun DrawScope.dot(
    cx: Float,
    cy: Float,
    r: Float,
    color: Color,
    alpha: Float = 1f,
) = drawCircle(color, r, Offset(cx, cy), alpha)

private fun DrawScope.ring(
    cx: Float,
    cy: Float,
    r: Float,
    color: Color,
    width: Float,
) = drawCircle(color, r, Offset(cx, cy), style = Stroke(width))

// ---------------------------------------------------------------------------------------------------------
// Vehicles
// ---------------------------------------------------------------------------------------------------------

/** Christmas: a red sleigh on golden runners, pulled by a reindeer with a red nose. */
private fun DrawScope.sleigh(v: Palette) {
    val m = v.map
    val wood = v.extra("wood", m.label)
    val woodDark = v.extra("woodDark", m.label)
    val gold = v.extra("gold", m.motorwayEdge)
    line("M-5 -16Q-6-24-3-30M5-16Q6-24 3-30", woodDark, 1.2f)
    translate(0f, -36f) {
        oval(0f, 0f, 5f, 7.5f, wood)
        dot(0f, -8f, 3.6f, wood)
        dot(0f, -11f, 1.8f, v.extra("nose", m.vehicle))
        line("M-2.5-10l-4-5m1.5 1.6-2.5.4M2.5-10l4-5m-1.5 1.6 2.5.4", woodDark, 1.4f)
    }
    line("M-14 16V-12Q-14-20-9-19M14 16V-12Q14-20 9-19", gold, 3f, round = true)
    rect(-11f, -14f, 22f, 28f, m.vehicle, 7f)
    rectStroke(-11f, -14f, 22f, 28f, v.extra("sleighEdge", m.jam), 7f, 1.5f)
    line("M-11-5H11", gold, 2f)
    rect(-8f, 3f, 16f, 8f, v.extra("sleighEdge", m.jam), 3f)
    dot(0f, -9f, 5f, v.extra("sack", m.tree))
    line("M-2-13h4", gold, 1.6f)
}

/** New Year's Eve: a rocket with a flame. */
private fun DrawScope.rocket(v: Palette) {
    val m = v.map
    val flame = v.extra("flame", m.route)
    val fin = v.extra("fin", m.label)
    dot(0f, 18f, 10f, flame, 0.25f)
    fill("M-5 14Q0 34 5 14Z", flame)
    fill("M-2.5 14Q0 25 2.5 14Z", v.extra("flameCore", m.vehicle))
    fill("M-6 4L-13 15L-6 12Z", fin)
    fill("M6 4L13 15L6 12Z", fin)
    rect(-6f, -12f, 12f, 26f, v.extra("rocket", m.jam), 3f)
    rect(-6f, -4f, 12f, 3f, m.vehicle)
    rect(-6f, 4f, 12f, 3f, m.vehicle)
    fill("M-6-12L0-26L6-12Z", m.route)
    dot(-12f, 24f, 1.3f, m.route)
    dot(11f, 27f, 1.1f, v.extra("rocket", m.jam))
    dot(3f, 33f, 1f, m.vehicle)
}

/** Halloween: a glowing pumpkin with an arrow ahead. */
private fun DrawScope.pumpkinCar(v: Palette) {
    val orange = v.extra("pumpkin", v.map.route)
    dot(0f, 0f, 22f, orange, 0.18f)
    fill("M0-30l6 9h-12z", v.map.vehicle)
    pumpkin(v, 1.15f, Offset(0f, 2f))
}

/** Board game: a pawn with a shadow. */
private fun DrawScope.pawn(v: Palette) {
    val path = "M-10 12C-10-2-6-6-6-10A7 7 0 1 1 6-10C6-6 10-2 10 12Z"
    oval(0f, 14f, 14f, 5f, v.extra("shadow", Color.Black).copy(alpha = 0.25f))
    fill(path, v.map.vehicle)
    drawPath(svg(path), v.extra("outline", v.map.label), style = Stroke(2.5f))
}

/** Building blocks: a blue brick with a window. */
private fun DrawScope.brick(v: Palette) {
    rect(-14f, -20f, 28f, 40f, v.extra("brick", v.map.vehicle), 3f)
    rect(-10f, -14f, 20f, 10f, v.map.vehicleInner)
}

// ---------------------------------------------------------------------------------------------------------
// Ornaments
// ---------------------------------------------------------------------------------------------------------

private fun DrawScope.tree(v: Palette) {
    val green = v.extra("fir", v.map.tree)
    val gold = v.extra("star", v.map.motorwayEdge)
    val red = v.extra("bauble", v.map.route)
    rect(-2.5f, 8f, 5f, 7f, v.extra("wood", v.map.label))
    fill("M0-22L12 0H-12Z", green)
    fill("M0-12L15 10H-15Z", green)
    fill("M0-27l2 4 4.5.6-3.3 3 .8 4.4L0-17l-4 2 .8-4.4-3.3-3 4.5-.6z", gold)
    dot(-5f, 2f, 2f, red)
    dot(6f, 5f, 2f, gold)
    dot(2f, -6f, 1.8f, red)
    dot(-8f, 8f, 1.8f, v.extra("baubleBlue", v.map.water))
}

private fun DrawScope.gift(v: Palette) {
    val ribbon = v.extra("star", v.map.motorwayEdge)
    rect(-8f, -6f, 16f, 13f, v.extra("bauble", v.map.route), 2f)
    rect(-1.5f, -6f, 3f, 13f, ribbon)
    rect(-8f, -1f, 16f, 3f, ribbon)
    line("M0-6c-6-6-8 0 0 0c6-6 8 0 0 0", ribbon, 1.6f)
}

private fun DrawScope.snowman(v: Palette) {
    val snow = v.extra("snow", v.map.vehicleInner)
    val edge = v.extra("snowEdge", v.map.water)
    dot(0f, 6f, 9f, snow)
    ring(0f, 6f, 9f, edge, 1.2f)
    dot(0f, -8f, 6f, snow)
    ring(0f, -8f, 6f, edge, 1.2f)
    val coal = v.extra("coal", v.map.label)
    dot(-2f, -9f, 1f, coal)
    dot(2f, -9f, 1f, coal)
    fill("M0-7l5 1.5-5 1z", v.extra("carrot", v.map.busy))
    line("M-6-3h12", v.extra("bauble", v.map.route), 2.4f)
}

private fun DrawScope.pumpkin(
    v: Palette,
    scale: Float,
    at: Offset = Offset.Zero,
) {
    val orange = v.extra("pumpkin", v.map.route)
    val face = v.extra("pumpkinFace", v.map.vehicle)
    translate(at.x, at.y) {
        scale(scale, scale, Offset.Zero) {
            oval(0f, 0f, 14f, 11f, orange)
            drawOval(v.extra("pumpkinEdge", v.map.jam), Offset(-14f, -11f), Size(28f, 22f), style = Stroke(1.5f))
            line("M-6-10C-10-4-10 4-6 10M6-10C10-4 10 4 6 10", v.extra("pumpkinRib", orange), 1.5f)
            rect(-2f, -16f, 4f, 6f, v.extra("stem", v.map.tree), 1f)
            fill("M-8-2l3-5 3 5zM2-2l3-5 3 5z", face)
            fill("M-7 3Q0 9 7 3L4 5 2 3 0 6-2 3-4 5Z", face)
        }
    }
}

private fun DrawScope.tomb(v: Palette) {
    val dark = v.map.land
    fill("M-9 12V-4a9 9 0 0 1 18 0V12Z", v.extra("stone", v.map.majorRoad))
    drawPath(svg("M-9 12V-4a9 9 0 0 1 18 0V12Z"), dark, style = Stroke(1.5f))
    drawContext.canvas.nativeCanvas.drawText(
        "RIP",
        0f,
        3f,
        android.graphics.Paint().apply {
            color = dark.toArgb()
            textSize = 6f
            isFakeBoldText = true
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        },
    )
    line("M-12 12h24", v.extra("grass", v.map.park), 3f)
}

private fun DrawScope.ghost(v: Palette) {
    fill("M-10 12V-2a10 10 0 0 1 20 0V12l-3.5-3-3.3 3-3.2-3-3.3 3-3.2-3z", v.extra("ghost", v.map.label), 0.92f)
    val eye = v.map.land
    dot(-3.5f, -2f, 1.8f, eye)
    dot(3.5f, -2f, 1.8f, eye)
    oval(0f, 4f, 2f, 2.6f, eye)
}

private fun DrawScope.bat(v: Palette) {
    fill("M-16 0q5-7 10-1q3-5 6-1q3-4 6 1q5-6 10 1q-6 0-8 5q-3-3-6 1q-3-4-6-1q-2-5-8-5z", v.extra("bat", v.map.land))
    dot(-1f, -1f, 0.9f, v.map.vehicle)
    dot(2f, -1f, 0.9f, v.map.vehicle)
}
