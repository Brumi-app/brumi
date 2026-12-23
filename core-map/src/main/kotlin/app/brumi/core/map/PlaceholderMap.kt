package app.brumi.core.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.brumi.core.model.Hazard
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.slots.CALLOUT_DOT
import app.brumi.core.theme.slots.MapCalloutParams
import app.brumi.core.theme.slots.MapDecorationParams
import app.brumi.core.theme.slots.MapOverlayParams
import app.brumi.core.theme.slots.MapPlaceParams
import app.brumi.core.theme.slots.VehicleParams
import kotlin.math.roundToInt

/** What the placeholder map shows. */
enum class PlaceholderScene { City, Motorway }

/**
 * Where the own vehicle sits on screen, as fractions of the map size. The map is shifted so that the
 * vehicle's world position lands here.
 */
data class MapAnchor(val x: Float = 0.5f, val y: Float = 0.744f)

/**
 * Stylised map drawn with the theme's map palette and decoration style. Stands in for the MapLibre map until
 * phase 2. The city scene is the composition of the designs in the ontwerpen folder (390 x 844), so screenshots
 * can be compared with them one to one.
 */
@Composable
fun PlaceholderMap(
    modifier: Modifier = Modifier,
    scene: PlaceholderScene = PlaceholderScene.City,
    showRoute: Boolean = false,
    showTraffic: Boolean = false,
    hazard: Hazard? = null,
    showVehicle: Boolean = true,
    anchor: MapAnchor = MapAnchor(),
    zoom: Float = 1f,
) = MapScene(modifier, scene, showRoute, showTraffic, hazard, showVehicle, anchor, zoom)

/**
 * A small piece of the city with what the theme draws on the map: the [hazard]'s callout on a road and
 * charging locations or fuel stations ([places]). For settings, to show what a choice puts on the map. Everything
 * stands on fixed spots in the sample's own box, left of the middle with its label to the right, so a long label
 * stays inside on a narrow phone too.
 */
@Composable
fun MapSample(
    modifier: Modifier = Modifier,
    hazard: Hazard? = null,
    places: List<MapPlaceParams> = emptyList(),
    /** Draw the hazard's stretch along the road from its place, as roadworks and closures are drawn. */
    stretch: Boolean = false,
    /** A second callout where the stretch ends ("Einde trajectcontrole"). */
    end: Hazard? = null,
) = MapScene(
    modifier,
    PlaceholderScene.City,
    showRoute = false,
    showTraffic = false,
    hazard = hazard,
    showVehicle = false,
    anchor = MapAnchor(),
    zoom = 1f,
    // With a callout at the end too, the start goes up so both fit.
    focus = CityWorld.hazard to Offset(HAZARD_AT, if (end != null && stretch) 0.28f else 0.5f),
    places = places.zip(PLACE_SPOTS),
    stretch = stretch,
    end = end,
)

/** How far a sample stretch runs down the road, in world units. */
private const val STRETCH_LENGTH = 58f

/** Where [MapSample] puts things, as fractions of its width and height. */
private const val HAZARD_AT = 0.3f
private val PLACE_SPOTS = listOf(Offset(0.1f, 0.3f), Offset(0.1f, 0.72f))

@Composable
private fun MapScene(
    modifier: Modifier,
    scene: PlaceholderScene,
    showRoute: Boolean,
    showTraffic: Boolean,
    hazard: Hazard?,
    showVehicle: Boolean,
    anchor: MapAnchor,
    zoom: Float,
    /** A world point and where it stands in the box (fractions), instead of the vehicle at [anchor]. */
    focus: Pair<Offset, Offset>? = null,
    /** Places with where they stand in the box (fractions). */
    places: List<Pair<MapPlaceParams, Offset>> = emptyList(),
    stretch: Boolean = false,
    end: Hazard? = null,
) {
    val theme = BrumiTheme.current
    val measurer = rememberTextMeasurer()
    val labelStyle = theme.typography.caption.copy(fontSize = 11.sp, lineHeight = 13.sp)
    val shieldStyle = theme.typography.label.copy(fontSize = 12.sp, lineHeight = 14.sp)
    val world = if (scene == PlaceholderScene.City) CityWorld else MotorwayWorld
    BoxWithConstraints(modifier.semantics { contentDescription = "Kaart" }) {
        val density = LocalDensity.current
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        // Portrait: the design width fills the screen. Landscape: zoom in like ontwerpen/LiggendKlassiek.
        val unit = with(density) { 1.dp.toPx() }
        val scale = (if (w <= h) w / WORLD_WIDTH else unit * 1.05f) * zoom
        val origin =
            if (focus != null) {
                val (point, at) = focus
                Offset(at.x * w - point.x * scale, at.y * h - point.y * scale)
            } else {
                Offset(anchor.x * w - world.vehicle.x * scale, anchor.y * h - world.vehicle.y * scale)
            }
        Canvas(Modifier.fillMaxSize()) {
            drawRect(theme.map.land)
            val painter = MapPainter(this, theme.map, theme.spec.mapDecor, theme.variant.extras, scale, origin, size)
            withTransform({
                translate(origin.x, origin.y)
                scale(scale, scale, pivot = Offset.Zero)
            }) {
                world.draw(painter, showRoute, showTraffic)
                painter.finish()
            }
            if (stretch && hazard != null) {
                // As the map style draws a stretch: the hazard colour dashed on a casing, a dot at both ends.
                val from = painter.toScreen(world.hazard)
                val to = painter.toScreen(world.hazard + Offset(0f, STRETCH_LENGTH))
                drawLine(theme.map.land, from, to, 9.dp.toPx())
                drawLine(
                    theme.map.hazard,
                    from,
                    to,
                    6.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 4.5.dp.toPx())),
                )
                listOf(from, to).forEach { end ->
                    drawCircle(theme.map.land, 6.dp.toPx(), end)
                    drawCircle(theme.map.hazard, 4.dp.toPx(), end)
                }
            }
            painter.texts.forEach { shield ->
                val layout = measurer.measure(shield.text, shieldStyle.copy(color = shield.color))
                val c = painter.toScreen(shield.world)
                val pad = Offset(7.dp.toPx(), 3.dp.toPx())
                val tl = Offset(c.x - layout.size.width / 2f - pad.x, c.y - layout.size.height / 2f - pad.y)
                val box = Size(layout.size.width + pad.x * 2, layout.size.height + pad.y * 2)
                drawRoundRect(shield.background, tl, box, CornerRadius(4.dp.toPx()))
                shield.border?.let { drawRect(it, tl, box, style = Stroke(2.dp.toPx())) }
                drawText(layout, topLeft = tl + pad)
            }
            world.labels.forEach { (text, at, kind) ->
                val color =
                    if (kind ==
                        LabelKind.Park
                    ) {
                        theme.variant.extra("parkLabel", theme.map.label)
                    } else {
                        theme.map.label
                    }
                val p = painter.toScreen(at)
                drawText(measurer, text, Offset(p.x, p.y - 13.sp.toPx()), TextStyle(color = color).merge(labelStyle))
            }
        }
        theme.slots.mapOverlay?.invoke(MapOverlayParams(animated = false), Modifier.fillMaxSize())
        theme.slots.mapDecoration?.let { ornament ->
            world.decorations.forEachIndexed { i, at ->
                Placed(at, scale, origin) { ornament(MapDecorationParams(i), Modifier) }
            }
        }
        places.forEach { (params, spot) ->
            val at = Offset((spot.x * w - origin.x) / scale, (spot.y * h - origin.y) / scale)
            Placed(at, scale, origin) { theme.slots.mapPlace(params, Modifier) }
        }
        if (end != null && stretch) {
            val dot = with(LocalDensity.current) { CALLOUT_DOT.toPx() }
            Placed(world.hazard + Offset(0f, STRETCH_LENGTH), scale, origin, pointX = dot / 2) {
                theme.slots.mapCallout(MapCalloutParams(hazard = end), Modifier)
            }
        }
        if (hazard != null) {
            // As on the real map: a callout beside the road, its dot on the place.
            val dot = with(LocalDensity.current) { CALLOUT_DOT.toPx() }
            Placed(world.hazard, scale, origin, pointX = dot / 2) {
                theme.slots.mapCallout(MapCalloutParams(hazard = hazard), Modifier)
            }
        }
        if (showVehicle) {
            Placed(world.vehicle, scale, origin) { theme.slots.vehicle(VehicleParams(), Modifier) }
        }
    }
}

/** Places [content] centred on a world point, or with the spot [pointX] from its left edge on it. */
@Composable
private fun Placed(
    at: Offset,
    scale: Float,
    origin: Offset,
    pointX: Float? = null,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val x = origin.x + at.x * scale
                    val y = origin.y + at.y * scale
                    // Markers with a label keep their symbol (left part) on the point.
                    val symbolWidth = minOf(placeable.width, placeable.height)
                    placeable.place(
                        IntOffset(
                            (x - (pointX ?: (symbolWidth / 2f))).roundToInt(),
                            (y - placeable.height / 2f).roundToInt(),
                        ),
                    )
                }
            },
        contentAlignment = Alignment.TopStart,
    ) { content() }
}

internal const val WORLD_WIDTH = 390f

internal enum class LabelKind { Street, Park }

/** A scene: what to draw, where the vehicle and the hazard are, and the labels. */
internal interface MapWorld {
    val vehicle: Offset
    val hazard: Offset
    val labels: List<Triple<String, Offset, LabelKind>>

    /** Where a theme's ornaments stand (`DP` in the prototype). */
    val decorations: List<Offset>

    fun draw(p: MapPainter, showRoute: Boolean, showTraffic: Boolean)
}

/** The city from the designs: A12 across the top, Stationsweg, the park, the route turning left. */
internal object CityWorld : MapWorld {
    override val vehicle = Offset(195f, 628f)
    override val hazard = Offset(195f, 452f)
    override val decorations =
        listOf(
            Offset(28f, 640f),
            Offset(360f, 560f),
            Offset(260f, 620f),
            Offset(150f, 460f),
            Offset(360f, 170f),
            Offset(130f, 120f),
        )
    override val labels =
        listOf(
            Triple("Stationsweg", Offset(214f, 324f), LabelKind.Street),
            Triple("Stadspark", Offset(262f, 432f), LabelKind.Park),
        )

    private val roadsX = (-3..6).map { 70f + it * 125f }
    private val roadsY = listOf(-120f, 200f, 520f, 840f, 1160f)
    private val blockRows = listOf(-106f to -6f, 214f to 312f, 538f to 698f, 856f to 1000f)
    private val park = Offset(222f, 352f) to Offset(390f, 502f)

    override fun draw(p: MapPainter, showRoute: Boolean, showTraffic: Boolean) {
        for (x in roadsX) {
            for ((top, bottom) in blockRows) {
                val left = x + 16f
                val right = left + 92f
                val overlapsPark =
                    right > park.first.x && left < park.second.x && bottom > park.first.y && top < park.second.y
                if (!overlapsPark) p.block(Offset(left, top), Offset(right, bottom))
            }
        }
        p.park(park.first, park.second)
        p.water(
            Path().apply {
                moveTo(-800f, -800f)
                lineTo(140f, -800f)
                lineTo(140f, 0f)
                cubicTo(118f, 60f, 150f, 120f, 96f, 172f)
                cubicTo(66f, 200f, 0f, 196f, 0f, 196f)
                lineTo(-800f, 196f)
                close()
            },
        )
        p.decorations(DecorScene.City)
        p.motorway(Offset(-2000f, 258f), Offset(2400f, 258f), lanesPerSide = 1)
        roadsX.filter { it != 195f }.forEach { x ->
            p.minorRoad(
                Path().apply {
                    moveTo(x, -2000f)
                    lineTo(x, 3000f)
                },
            )
        }
        roadsY.forEach { y ->
            p.minorRoad(
                Path().apply {
                    moveTo(-2000f, y)
                    lineTo(2400f, y)
                },
            )
        }
        p.minorRoad(
            Path().apply {
                moveTo(230f, 844f)
                cubicTo(260f, 770f, 300f, 730f, 390f, 712f)
                lineTo(2400f, 700f)
            },
        )
        p.majorRoad(
            Path().apply {
                moveTo(-2000f, 330f)
                lineTo(2400f, 330f)
            },
        )
        p.majorRoad(
            Path().apply {
                moveTo(195f, -2000f)
                lineTo(195f, 3000f)
            },
        )
        p.junctions(listOf(Offset(195f, 200f), Offset(195f, 520f), Offset(70f, 330f), Offset(320f, 330f)))
        if (showTraffic) {
            p.traffic(
                Path().apply {
                    moveTo(340f, 330f)
                    lineTo(560f, 330f)
                },
                jam = false,
            )
            p.traffic(
                Path().apply {
                    moveTo(560f, 330f)
                    lineTo(900f, 330f)
                },
                jam = true,
            )
        }
        p.shield("A12", Offset(262f, 258f))
        if (showRoute) {
            p.route(
                Path().apply {
                    moveTo(195f, 1600f)
                    lineTo(195f, 330f)
                    lineTo(-2000f, 330f)
                },
            )
        }
    }
}

/** A motorway northwards with an exit to the right and a gantry. */
internal object MotorwayWorld : MapWorld {
    override val vehicle = Offset(207f, 628f)
    override val hazard = Offset(207f, 400f)
    override val decorations =
        listOf(
            Offset(345f, 760f),
            Offset(352f, 520f),
            Offset(40f, 600f),
            Offset(345f, 300f),
            Offset(36f, 380f),
            Offset(330f, 110f),
            Offset(44f, 160f),
        )
    override val labels = listOf(Triple("Houten", Offset(318f, 118f), LabelKind.Street))

    private val exit =
        Path().apply {
            moveTo(222f, 640f)
            cubicTo(232f, 470f, 262f, 330f, 420f, 210f)
            lineTo(2400f, 160f)
        }

    override fun draw(p: MapPainter, showRoute: Boolean, showTraffic: Boolean) {
        p.field(Offset(-2000f, -2000f), Offset(110f, 3000f))
        p.park(Offset(300f, 380f), Offset(1400f, 900f))
        p.water(Path().apply { addRect(Rect(300f, 1000f, 1400f, 3000f)) })
        for (i in 0 until 6) {
            val x = 300f + (i % 3) * 70f
            val y = -40f + (i / 3) * 70f
            p.block(Offset(x, y), Offset(x + 52f, y + 52f))
        }
        p.decorations(DecorScene.Motorway)
        p.minorRoad(
            Path().apply {
                moveTo(-2000f, 60f)
                lineTo(2400f, 60f)
            },
        )
        p.majorRoad(
            Path().apply {
                moveTo(300f, 150f)
                lineTo(2400f, 120f)
            },
        )
        p.ramp(exit)
        p.motorway(Offset(190f, 3000f), Offset(190f, -2000f), lanesPerSide = 2)
        p.gantry(Offset(130f, 300f), Offset(250f, 300f))
        if (showTraffic) {
            p.traffic(
                Path().apply {
                    moveTo(207f, 150f)
                    lineTo(207f, -800f)
                },
                jam = true,
            )
        }
        p.shield("A12", Offset(140f, 780f))
        if (showRoute) {
            p.route(
                Path().apply {
                    moveTo(207f, 1600f)
                    lineTo(207f, 700f)
                    lineTo(222f, 640f)
                    cubicTo(232f, 470f, 262f, 330f, 420f, 210f)
                    lineTo(2400f, 160f)
                },
            )
        }
    }
}
