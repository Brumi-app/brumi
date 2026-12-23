package app.brumi.core.map

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import app.brumi.core.theme.tokens.MapDecor
import app.brumi.core.theme.tokens.MapPalette
import kotlin.math.atan2

internal enum class DecorScene { City, Motorway }

/** Text to draw on top of the map in screen space (road shields). */
internal data class MapText(
    val text: String,
    val world: Offset,
    val color: Color,
    val background: Color,
    val border: Color?,
)

/**
 * Draws map features in world units (the 390-wide design space) in the theme's palette and decoration style.
 * The caller has already applied the world-to-screen transform.
 */
internal class MapPainter(
    private val scope: DrawScope,
    private val m: MapPalette,
    private val decor: MapDecor,
    private val extras: Map<String, Color>,
    private val scale: Float,
    private val origin: Offset,
    private val viewport: Size,
) {
    val texts = mutableListOf<MapText>()

    private fun extra(name: String, fallback: Color) = extras[name] ?: fallback

    fun toScreen(world: Offset): Offset = Offset(origin.x + world.x * scale, origin.y + world.y * scale)

    /** The part of the world that is on screen, with a margin. */
    private val visible: Rect
        get() =
            Rect(
                (-origin.x) / scale - 40f,
                (-origin.y) / scale - 40f,
                (viewport.width - origin.x) / scale + 40f,
                (viewport.height - origin.y) / scale + 40f,
            )

    private fun stroke(width: Float, round: Boolean = true, dash: PathEffect? = null) =
        Stroke(
            width,
            cap = if (round) StrokeCap.Round else StrokeCap.Butt,
            join = if (round) StrokeJoin.Round else StrokeJoin.Miter,
            pathEffect = dash,
        )

    private fun line(from: Offset, to: Offset) =
        Path().apply {
            moveTo(from.x, from.y)
            lineTo(to.x, to.y)
        }

    private fun glow(path: Path, color: Color, width: Float, round: Boolean = true) =
        with(scope) {
            drawPath(path, color.copy(alpha = 0.12f), style = stroke(width * 4f, round))
            drawPath(path, color.copy(alpha = 0.28f), style = stroke(width * 2.2f, round))
            drawPath(path, color, style = stroke(width, round))
        }

    // ----- Areas -----------------------------------------------------------------------------------------

    fun field(tl: Offset, br: Offset) = scope.drawRect(m.field, tl, Size(br.x - tl.x, br.y - tl.y))

    fun park(tl: Offset, br: Offset) =
        with(scope) {
            val size = Size(br.x - tl.x, br.y - tl.y)
            when (decor) {
                MapDecor.Classic -> {
                    drawRoundRect(m.park, tl, size, CornerRadius(6f))
                    m.parkDots?.let { dots(Path().apply { addRect(Rect(tl, size)) }, it) }
                    m.areaOutline?.let { drawRoundRect(it, tl, size, CornerRadius(6f), style = Stroke(3f)) }
                }
                MapDecor.Pixel -> {
                    drawRect(m.park, tl, size)
                    tiles(Rect(tl, br), 13f) { x, y ->
                        drawRect(m.tree, Offset(x + 2f, y + 4f), Size(2f, 8f))
                        drawRect(m.tree, Offset(x + 7f, y + 3f), Size(2f, 9f))
                    }
                }
                MapDecor.Steampunk -> {
                    drawRect(m.park, tl, size)
                    drawRect(m.blockOutline, tl, size, style = Stroke(2f))
                }
                MapDecor.Neon -> {
                    drawRect(m.park, tl, size)
                    drawRect(extra("parkEdge", m.tree), tl, size, style = Stroke(1.5f))
                }
                MapDecor.Arcade -> drawRect(m.park, tl, size)
            }
        }

    fun water(path: Path) =
        with(scope) {
            drawPath(path, m.water)
            when (decor) {
                MapDecor.Steampunk -> drawPath(path, m.blockOutline, style = Stroke(2f))
                MapDecor.Neon -> drawPath(path, extra("waterEdge", m.water), style = Stroke(1.5f))
                MapDecor.Pixel, MapDecor.Arcade -> {
                    val b = path.getBounds().intersect(visible)
                    if (!b.isEmpty) {
                        tiles(b, 26f) { x, y ->
                            if (path.contains(Offset(x + 13f, y + 13f))) {
                                drawRect(m.decorAlt, Offset(x + 4f, y + 8f), Size(8f, 2f))
                                drawRect(m.decorAlt, Offset(x + 14f, y + 18f), Size(8f, 2f))
                            }
                        }
                    }
                }
                MapDecor.Classic -> {
                    m.waterDots?.let { dots(path, it) }
                    m.areaOutline?.let { drawPath(path, it, style = Stroke(3f)) }
                }
            }
        }

    /** Halftone dots inside [area]. */
    private fun dots(area: Path, color: Color) =
        with(scope) {
            val b = area.getBounds().intersect(visible)
            if (!b.isEmpty) clipPath(area) { tiles(b, 10f) { x, y -> drawCircle(color, 2f, Offset(x + 5f, y + 5f)) } }
        }

    private fun Path.contains(p: Offset): Boolean {
        val b = getBounds()
        if (!b.contains(p)) return false
        // Good enough for the placeholder shapes: test against a tiny rectangle path intersection.
        val probe = Path().apply { addRect(Rect(p, Size(0.5f, 0.5f))) }
        val result = Path()
        return result.op(this, probe, androidx.compose.ui.graphics.PathOperation.Intersect) && !result.isEmpty
    }

    private var blockIndex = 0

    fun block(tl: Offset, br: Offset) =
        with(scope) {
            val size = Size(br.x - tl.x, br.y - tl.y)
            val i = blockIndex++
            when (decor) {
                MapDecor.Classic -> {
                    drawRoundRect(m.block, tl, size, CornerRadius(4f))
                    m.areaOutline?.let { drawRoundRect(it, tl, size, CornerRadius(4f), style = Stroke(2f)) }
                }
                MapDecor.Pixel -> {
                    // A small forest: tree crowns on a 26 grid.
                    tiles(Rect(tl, br), 26f) { x, y ->
                        drawRect(m.tree, Offset(x + 3f, y + 2f), Size(20f, 16f))
                        drawRect(m.tree, Offset(x + 5f, y), Size(16f, 2f))
                        drawRect(m.decor, Offset(x + 11f, y + 18f), Size(4f, 6f))
                    }
                }
                MapDecor.Arcade -> {
                    val fills =
                        listOf(m.block, extra("block2", m.block), extra("block3", m.block), extra("block4", m.block))
                    drawRect(fills[i % fills.size], tl, size)
                    drawRect(extra("roof", m.vehicleInner), tl, Size(size.width, 6f))
                    if (i % 2 == 0) drawRect(m.jam, Offset(tl.x + 24f, tl.y + 40f), Size(40f, 4f))
                }
                MapDecor.Steampunk -> {
                    drawRect(m.block, tl, size)
                    drawRect(m.blockOutline, tl, size, style = Stroke(1.5f))
                }
                MapDecor.Neon -> {
                    drawRect(m.block, tl, size)
                    drawRect(m.blockOutline, tl, size, style = Stroke(1.5f))
                    for (k in 0 until 4) {
                        val wx = tl.x + 10f + ((i * 37 + k * 23) % (size.width - 20f).toInt().coerceAtLeast(1))
                        val wy = tl.y + 12f + ((i * 53 + k * 31) % (size.height - 24f).toInt().coerceAtLeast(1))
                        drawRect(m.decor.copy(alpha = 0.7f), Offset(wx, wy), Size(6f, 4f))
                    }
                }
            }
        }

    // ----- Roads -----------------------------------------------------------------------------------------

    fun minorRoad(path: Path) =
        with(scope) {
            when (decor) {
                MapDecor.Classic -> {
                    if (m.roadEdge != m.minorRoad) drawPath(path, m.roadEdge, style = stroke(13f))
                    drawPath(path, m.minorRoad, style = stroke(10f))
                }
                MapDecor.Pixel -> {
                    drawPath(path, m.roadEdge, style = stroke(22f, round = false))
                    drawPath(path, m.minorRoad, style = stroke(18f, round = false))
                }
                MapDecor.Arcade -> {
                    drawPath(path, m.minorRoad, style = stroke(24f, round = false))
                    drawPath(
                        path,
                        m.laneMarking,
                        style = stroke(3f, false, PathEffect.dashPathEffect(floatArrayOf(12f, 16f))),
                    )
                }
                MapDecor.Steampunk -> drawPath(path, m.minorRoad, style = stroke(7f, round = false))
                MapDecor.Neon -> glow(path, m.minorRoad.copy(alpha = 0.55f), 2f, round = false)
            }
        }

    fun majorRoad(path: Path) =
        with(scope) {
            when (decor) {
                MapDecor.Classic -> {
                    if (m.roadEdge != m.minorRoad) drawPath(path, m.roadEdge, style = stroke(20f))
                    drawPath(path, m.majorRoad, style = stroke(16f))
                }
                MapDecor.Pixel -> {
                    drawPath(path, m.roadEdge, style = stroke(30f, round = false))
                    drawPath(path, m.majorRoad, style = stroke(26f, round = false))
                }
                MapDecor.Arcade -> {
                    drawPath(path, m.majorRoad, style = stroke(40f, round = false))
                    drawPath(
                        path,
                        m.laneMarking,
                        style = stroke(4f, false, PathEffect.dashPathEffect(floatArrayOf(14f, 18f))),
                    )
                }
                MapDecor.Steampunk -> drawPath(path, m.majorRoad, style = stroke(16f, round = false))
                MapDecor.Neon -> glow(path, m.majorRoad.copy(alpha = 0.8f), 3f, round = false)
            }
        }

    fun ramp(path: Path) =
        with(scope) {
            when (decor) {
                MapDecor.Neon -> glow(path, m.motorwayEdge, 4f)
                MapDecor.Pixel -> {
                    drawPath(path, m.motorwayEdge, style = stroke(26f, round = false))
                    drawPath(path, m.motorway, style = stroke(20f, round = false))
                }
                else -> {
                    drawPath(path, m.motorwayEdge, style = stroke(24f))
                    drawPath(path, m.motorway, style = stroke(18f))
                }
            }
        }

    fun motorway(from: Offset, to: Offset, lanesPerSide: Int) =
        with(scope) {
            val path = line(from, to)
            val half = 13f * lanesPerSide
            val dir = (to - from).let { it / it.getDistance() }
            val normal = Offset(-dir.y, dir.x)
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
            when (decor) {
                MapDecor.Pixel -> {
                    drawPath(path, m.motorwayEdge, style = stroke(half * 4f + 6f, round = false))
                    drawPath(path, m.motorway, style = stroke(half * 4f, round = false))
                    for (side in listOf(-1f, 1f)) {
                        val o = normal * (side * half)
                        drawPath(
                            line(from + o, to + o),
                            m.laneMarking,
                            style = stroke(4f, false, PathEffect.dashPathEffect(floatArrayOf(10f, 16f))),
                        )
                    }
                }
                MapDecor.Arcade -> {
                    drawPath(path, m.motorway, style = stroke(half * 4f + 2f, round = false))
                    for (side in listOf(-1f, 1f)) {
                        val o = normal * (side * half * 2f)
                        drawPath(
                            line(from + o, to + o),
                            extra("roof", m.vehicleInner),
                            style = stroke(4f, round = false),
                        )
                    }
                    drawPath(path, m.jam, style = stroke(2f, round = false))
                    for (side in listOf(-1f, 1f)) {
                        val o = normal * (side * half)
                        drawPath(
                            line(from + o, to + o),
                            m.laneMarking,
                            style = stroke(3f, false, PathEffect.dashPathEffect(floatArrayOf(12f, 16f))),
                        )
                    }
                }
                else -> {
                    drawPath(path, m.motorwayEdge, style = stroke(half * 2f + 8f, round = false))
                    drawPath(path, m.motorway, style = stroke(half * 2f, round = false))
                    if (lanesPerSide > 1) drawPath(path, m.median, style = stroke(4f, round = false))
                    if (decor ==
                        MapDecor.Neon
                    ) {
                        glow(path, m.laneMarking, 2f, round = false)
                    } else {
                        drawPath(path, m.laneMarking, style = stroke(2f, round = false))
                    }
                    for (side in listOf(-1f, 1f)) {
                        val o = normal * (side * half / 2f)
                        drawPath(
                            line(from + o, to + o),
                            m.laneMarking.copy(alpha = 0.8f),
                            style = stroke(1.5f, false, dash),
                        )
                    }
                }
            }
        }

    fun junctions(points: List<Offset>): Unit =
        with(scope) {
            if (decor != MapDecor.Steampunk) return
            points.forEach {
                drawCircle(m.roadEdge, 11f, it)
                drawCircle(m.laneMarking, 4f, it)
            }
        }

    fun gantry(from: Offset, to: Offset) = scope.drawPath(line(from, to), m.gantry, style = stroke(5f, round = false))

    fun traffic(path: Path, jam: Boolean) =
        with(scope) {
            val color = if (jam) m.jam else m.busy
            if (decor == MapDecor.Neon) glow(path, color, 5f) else drawPath(path, color, style = stroke(6f))
        }

    fun shield(text: String, at: Offset) {
        texts += MapText(text, at, m.onShield, m.shield, if (decor == MapDecor.Pixel) m.vehicleInner else null)
    }

    fun route(path: Path) =
        with(scope) {
            when (decor) {
                MapDecor.Classic -> {
                    extras["routeGlow"]?.let { drawPath(path, it.copy(alpha = 0.18f), style = stroke(22f)) }
                    // An outline only where the theme gives the route its own: else it would hide in the road.
                    if (m.routeCasing != m.roadEdge) drawPath(path, m.routeCasing, style = stroke(14f))
                    drawPath(path, m.route, style = stroke(10f))
                }
                MapDecor.Pixel ->
                    along(path, 26f) { p, _ ->
                        // Light dots with a dark rim: the look of the design, with contrast on grass and sand.
                        drawRect(m.route, p - Offset(4f, 4f), Size(8f, 8f))
                        drawRect(extra("routeDot", m.routeAlternative), p - Offset(2.5f, 2.5f), Size(5f, 5f))
                    }
                MapDecor.Arcade -> {
                    drawPath(path, m.route.copy(alpha = 0.16f), style = stroke(40f, round = false))
                    along(path, 60f) { p, angle -> arrow(p, angle, m.route) }
                }
                MapDecor.Steampunk -> drawPath(path, m.route, style = stroke(7f))
                MapDecor.Neon -> glow(path, m.route, 5f, round = false)
            }
        }

    /** Small arrow pointing along the route (arcade). */
    private fun arrow(p: Offset, angle: Float, color: Color) =
        with(scope) {
            rotate(angle + 90f, p) {
                val a =
                    Path().apply {
                        moveTo(p.x, p.y - 10f)
                        lineTo(p.x + 10f, p.y)
                        lineTo(p.x + 4f, p.y)
                        lineTo(p.x + 4f, p.y + 8f)
                        lineTo(p.x - 4f, p.y + 8f)
                        lineTo(p.x - 4f, p.y)
                        lineTo(p.x - 10f, p.y)
                        close()
                    }
                drawPath(a, color)
            }
        }

    // ----- Decorations -----------------------------------------------------------------------------------

    fun decorations(scene: DecorScene) =
        with(scope) {
            val v = visible
            when (decor) {
                MapDecor.Classic ->
                    if (scene == DecorScene.Motorway) {
                        for (i in 0 until 12) drawCircle(m.tree, 9f, Offset(40f + (i % 3) * 26f, 120f + i * 48f))
                    }
                MapDecor.Pixel -> {
                    // Grass tufts everywhere, then two houses.
                    tiles(v, 26f) { x, y ->
                        drawRect(m.field, Offset(x + 4f, y + 6f), Size(2f, 4f))
                        drawRect(m.field, Offset(x + 7f, y + 8f), Size(2f, 2f))
                        drawRect(m.field, Offset(x + 16f, y + 17f), Size(2f, 4f))
                    }
                    if (scene == DecorScene.City) {
                        house(Offset(250f, 560f), m.decor)
                        house(Offset(96f, 376f), extra("roof2", m.decorAlt))
                    }
                }
                MapDecor.Arcade -> {
                    for (i in 0 until 40) {
                        val x = v.left + ((i * 97) % 1000) / 1000f * v.width
                        val y = v.top + ((i * 61) % 1000) / 1000f * v.height
                        drawRect(m.vehicleInner.copy(alpha = 0.6f), Offset(x, y), Size(5f, 3f))
                    }
                    val lamp = extra("lamp", m.laneMarking)
                    listOf(Offset(150f, 300f), Offset(240f, 380f), Offset(240f, 640f)).forEach {
                        drawCircle(
                            Brush.radialGradient(listOf(lamp.copy(alpha = 0.28f), lamp.copy(alpha = 0f)), it, 70f),
                            70f,
                            it,
                        )
                    }
                }
                MapDecor.Steampunk -> {
                    drawCircle(m.decorAlt.copy(alpha = 0.6f), 40f, Offset(60f, 460f))
                    drawCircle(m.decorAlt.copy(alpha = 0.6f), 50f, Offset(330f, 140f))
                    drawCircle(m.decorAlt.copy(alpha = 0.6f), 36f, Offset(120f, 760f))
                    if (scene == DecorScene.City) {
                        gear(Offset(300f, 430f), 31f, 10)
                        gear(Offset(250f, 470f), 18f, 8)
                    }
                }
                MapDecor.Neon -> {
                    var i = 0
                    tiles(v, 110f) { x, y ->
                        val ox = (i * 47 % 90).toFloat()
                        val oy = (i * 29 % 80).toFloat()
                        drawLine(
                            m.decorAlt.copy(alpha = 0.6f),
                            Offset(x + ox, y + oy),
                            Offset(
                                x + ox - 12f,
                                y + oy + 40f,
                            ),
                            1f,
                        )
                        i++
                    }
                }
            }
        }

    /** Overlay after everything else (arcade scanlines). */
    fun finish(): Unit =
        with(scope) {
            if (decor != MapDecor.Arcade) return
            val v = visible
            var y = v.top
            while (y < v.bottom) {
                drawRect(Color.Black.copy(alpha = 0.22f), Offset(v.left, y), Size(v.width, 1f))
                y += 4f
            }
        }

    private fun house(at: Offset, roof: Color) =
        with(scope) {
            drawRect(extra("wall", m.vehicleInner), at + Offset(0f, 16f), Size(52f, 34f))
            drawRect(roof, at + Offset(-4f, 0f), Size(60f, 18f))
            drawRect(extra("door", m.tree), at + Offset(20f, 32f), Size(12f, 18f))
        }

    private fun gear(c: Offset, r: Float, teeth: Int) =
        with(scope) {
            for (k in 0 until teeth) {
                rotate(360f / teeth * k, c) {
                    drawRect(
                        m.decor,
                        Offset(c.x - r * 0.1f, c.y - r - r * 0.25f),
                        Size(
                            r * 0.2f,
                            r * 0.35f,
                        ),
                    )
                }
            }
            drawCircle(m.decor, r * 0.9f, c)
            drawCircle(m.decorAlt, r * 0.35f, c)
        }

    /** Calls [block] for each cell of a grid aligned to multiples of [cell] inside [area]. */
    private inline fun tiles(area: Rect, cell: Float, block: (Float, Float) -> Unit) {
        val a = area.intersect(visible)
        if (a.isEmpty) return
        var y = (a.top / cell).toInt() * cell
        while (y < a.bottom) {
            var x = (a.left / cell).toInt() * cell
            while (x < a.right) {
                if (x >= area.left &&
                    y >= area.top &&
                    x + cell <= area.right + 0.1f &&
                    y + cell <= area.bottom + 0.1f
                ) {
                    block(x, y)
                }
                x += cell
            }
            y += cell
        }
    }

    /** Calls [block] at regular distances along [path], with the direction in degrees. */
    private inline fun along(path: Path, step: Float, block: (Offset, Float) -> Unit) {
        val measure = PathMeasure()
        measure.setPath(path, false)
        val v = visible
        var d = step / 2
        while (d < measure.length) {
            val p = measure.getPosition(d)
            if (v.contains(p)) {
                val t = measure.getTangent(d)
                block(p, Math.toDegrees(atan2(t.y, t.x).toDouble()).toFloat())
            }
            d += step
        }
    }
}
