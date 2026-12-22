package app.brumi.core.map

import app.brumi.core.model.GeoPoint
import app.brumi.core.model.LaneGuide
import app.brumi.core.theme.tokens.MapPalette
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow

/**
 * The lanes of the junction ahead, drawn on the map by Brumi itself: the map tiles have no lanes, every road is a
 * single line. Out of the road the lanes widen smoothly, side by side with their markings, the lanes to take lit
 * in the route colour; the route line, as wide as everywhere else, moves over into the lane it follows. Past the
 * junction they narrow back into the route line, so everything joins up. The road and lanes are in metres on the
 * ground (a lane is [LaneGuide.LANE_WIDTH_M] wide), so they grow with the zoom like the road, and only from
 * [MIN_ZOOM] on, where lanes are big enough to see. Colours come from the theme's map palette.
 */
internal object LaneLayers {
    const val SOURCE = "brumi-lanes"

    /** Below this zoom a lane is a few pixels: the map shows the road as usual. */
    private const val MIN_ZOOM = 15

    private const val EDGE_M = 0.35
    private const val DIVIDER_M = 0.25

    /** The lit part of a recommended lane, from its left side, as a share of its width. */
    private const val PICK_FROM = 0.08
    private const val PICK_TO = 0.92

    /** Where the lanes begin, the road is as wide as the map draws a road up close: they grow out of it. */
    private const val START_WIDTH_M = 4.0

    /** Over this distance the road widens into its lanes. */
    private const val WIDEN_M = 50.0

    /** Over this distance the route line moves from the middle of the road into its lane. */
    private const val SHIFT_M = 80.0

    /** Points along the stretch this far apart at most, so widening and moving over are smooth. */
    private const val STEP_M = 4.0

    fun layers(m: MapPalette): List<JsonObject> {
        fun kind(k: String) =
            buildJsonArray {
                add(JsonPrimitive("=="))
                add(
                    buildJsonArray {
                        add(JsonPrimitive("get"))
                        add(JsonPrimitive("kind"))
                    },
                )
                add(JsonPrimitive(k))
            }

        fun byRoad(motorway: JsonPrimitive, other: JsonPrimitive) =
            buildJsonArray {
                add(JsonPrimitive("case"))
                add(
                    buildJsonArray {
                        add(JsonPrimitive("get"))
                        add(JsonPrimitive("motorway"))
                    },
                )
                add(motorway)
                add(other)
            }
        val flat = mapOf("line-cap" to JsonPrimitive("butt"), "line-join" to JsonPrimitive("round"))
        val round = mapOf("line-cap" to JsonPrimitive("round"), "line-join" to JsonPrimitive("round"))

        fun fill(id: String, k: String, paint: Map<String, JsonElement>) =
            MapStyle.layer(id, "fill", source = SOURCE, filter = kind(k), minZoom = MIN_ZOOM, paint = paint)

        fun line(id: String, k: String, layout: Map<String, JsonElement>, paint: Map<String, JsonElement>) =
            MapStyle.layer(
                id,
                "line",
                source = SOURCE,
                filter = kind(k),
                minZoom = MIN_ZOOM,
                layout = layout,
                paint = paint,
            )
        return listOf(
            fill(
                "lane-surface",
                "surface",
                mapOf(
                    "fill-color" to byRoad(MapStyle.c(m.motorway), MapStyle.c(m.majorRoad)),
                ),
            ),
            fill("lane-pick", "pick", mapOf("fill-color" to MapStyle.c(m.route), "fill-opacity" to JsonPrimitive(0.3))),
            line(
                "lane-edge",
                "edge",
                flat,
                mapOf(
                    "line-color" to byRoad(MapStyle.c(m.motorwayEdge), MapStyle.c(m.roadEdge)),
                    "line-width" to metres(),
                ),
            ),
            line(
                "lane-divider",
                "divider",
                flat,
                mapOf(
                    "line-color" to MapStyle.c(m.laneMarking),
                    "line-width" to metres(),
                    "line-dasharray" to JsonArray(listOf(JsonPrimitive(12), JsonPrimitive(18))),
                ),
            ),
            // The route line itself, as wide as on the rest of the route, so the two join up seamlessly.
            line(
                "lane-path-casing",
                "path",
                round,
                mapOf("line-color" to MapStyle.c(m.routeCasing), "line-width" to MapStyle.routeCasingWidth()),
            ),
            line(
                "lane-path",
                "path",
                round,
                mapOf(
                    "line-color" to MapStyle.c(m.route),
                    "line-width" to MapStyle.routeWidth(),
                ),
            ),
        )
    }

    /** A feature's "w" (its width in pixels at zoom 18) at every zoom: doubling with each step, as the ground does. */
    private fun metres(): JsonArray {
        fun scaled(factor: Double) =
            buildJsonArray {
                add(JsonPrimitive("*"))
                add(
                    buildJsonArray {
                        add(JsonPrimitive("get"))
                        add(JsonPrimitive("w"))
                    },
                )
                add(JsonPrimitive(factor))
            }
        return buildJsonArray {
            add(JsonPrimitive("interpolate"))
            add(
                buildJsonArray {
                    add(JsonPrimitive("exponential"))
                    add(JsonPrimitive(2))
                },
            )
            add(buildJsonArray { add(JsonPrimitive("zoom")) })
            add(JsonPrimitive(10))
            add(scaled(2.0.pow(10 - 18)))
            add(JsonPrimitive(22))
            add(scaled(2.0.pow(22 - 18)))
        }
    }

    /** Nothing to draw. */
    const val EMPTY = """{"type":"FeatureCollection","features":[]}"""

    /** The features for [guide]; [EMPTY] without one. */
    fun geoJson(guide: LaneGuide?): String {
        if (guide == null || guide.points.size < 2 || guide.lanes.isEmpty()) return EMPTY
        val n = guide.lanes.size
        val w = LaneGuide.LANE_WIDTH_M
        val px = pixelsPerMetreAt18(guide.points.first().lat)
        val points = densify(guide.points, STEP_M)
        val length = points.zipWithNext { a, b -> a.distanceTo(b) }.sum()
        val after = guide.afterMeters.coerceIn(1.0, length / 2)
        val full = n * w / 2

        /** 0 where the stretch begins and ends, 1 in between: smoothly over [over] metres at the start. */
        fun ramp(along: Double, over: Double): Double {
            val t = minOf(along / over, (length - along) / after).coerceIn(0.0, 1.0)
            return t * t * (3 - 2 * t)
        }

        // How far the road is opened up: from the width of a road on the map to all its lanes.
        val start = (START_WIDTH_M / 2 / full).coerceAtMost(1.0)

        fun open(along: Double) = start + (1 - start) * ramp(along, WIDEN_M)

        // Offsets are to the right of the driving direction, from the road's middle; lanes from left to right.
        fun side(i: Double) = (i - n / 2.0) * w
        val features = mutableListOf<String>()

        fun band(kind: String, left: Double, right: Double) {
            val l = offset(points) { left * open(it) }
            val r = offset(points) { right * open(it) }
            features += polygon(kind, l + r.reversed() + l.first(), guide.onMotorway)
        }

        fun line(kind: String, line: List<GeoPoint>, widthM: Double) {
            features += feature(kind, line, widthM * px, guide.onMotorway)
        }
        band("surface", -full - EDGE_M, full + EDGE_M)
        guide.lanes.forEachIndexed { i, lane ->
            if (lane.recommended) band("pick", side(i + PICK_FROM), side(i + PICK_TO))
        }
        line("edge", offset(points) { -full * open(it) }, EDGE_M)
        line("edge", offset(points) { full * open(it) }, EDGE_M)
        for (i in 1 until n) line("divider", offset(points) { side(i.toDouble()) * open(it) }, DIVIDER_M)
        val target = side(guide.follow.coerceIn(0, n - 1) + 0.5)
        line("path", offset(points) { target * open(it) * ramp(it, SHIFT_M) }, 0.0)
        return features.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}")
    }

    /** [points] with extra points in between where two are more than [step] metres apart. */
    internal fun densify(points: List<GeoPoint>, step: Double): List<GeoPoint> {
        val out = mutableListOf(points.first())
        for ((a, b) in points.zipWithNext()) {
            val d = a.distanceTo(b)
            val parts = ceil(d / step).toInt().coerceAtLeast(1)
            for (k in 1..parts) {
                val f = k.toDouble() / parts
                out += GeoPoint(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
            }
        }
        return out
    }

    /** MapLibre's world is 512 pixels wide at zoom 0. */
    internal fun pixelsPerMetreAt18(lat: Double): Double =
        512 * 2.0.pow(18) / (EARTH_CIRCUMFERENCE_M * cos(lat * PI / 180))

    private const val EARTH_CIRCUMFERENCE_M = 40_075_016.686

    /**
     * [points] moved sideways by [by] metres (to the right of the direction of travel; negative to the left), where
     * [by] may change with the distance along the line. Each point moves along the bisector of its two segments, so
     * the parallel lines keep their distance through bends.
     */
    internal fun offset(points: List<GeoPoint>, by: (alongMeters: Double) -> Double): List<GeoPoint> {
        var along = 0.0
        return points.mapIndexed { i, p ->
            if (i > 0) along += points[i - 1].distanceTo(p)
            val before = if (i > 0) direction(points[i - 1], p) else null
            val after = if (i < points.lastIndex) direction(p, points[i + 1]) else null
            val (e, n) =
                when {
                    before == null -> after!!
                    after == null -> before
                    else -> normalise(before.first + after.first, before.second + after.second) ?: after
                }
            // The bisector is longer than the normal through a bend: lengthen the shift, within reason.
            val cosHalf = after?.let { e * it.first + n * it.second } ?: 1.0
            val stretch = 1 / cosHalf.coerceAtLeast(0.5)
            val m = by(along) * stretch
            // Right of (east, north) is (north, -east).
            p.offset(northMeters = -e * m, eastMeters = n * m)
        }
    }

    /** Unit vector from [a] to [b] in metres east and north. */
    private fun direction(a: GeoPoint, b: GeoPoint): Pair<Double, Double> {
        val east = (b.lon - a.lon) * cos(a.lat * PI / 180)
        val north = b.lat - a.lat
        return normalise(east, north) ?: (0.0 to 1.0)
    }

    private fun normalise(e: Double, n: Double): Pair<Double, Double>? {
        val l = hypot(e, n)
        return if (l < 1e-12) null else (e / l) to (n / l)
    }

    private fun polygon(kind: String, ring: List<GeoPoint>, motorway: Boolean): String =
        ring.joinToString(
            ",",
            """{"type":"Feature","properties":{"kind":"$kind","motorway":$motorway},""" +
                """"geometry":{"type":"Polygon","coordinates":[[""",
            "]]}}",
        ) { "[${it.lon},${it.lat}]" }

    private fun feature(kind: String, line: List<GeoPoint>, widthPx18: Double, motorway: Boolean): String =
        line.joinToString(
            ",",
            """{"type":"Feature","properties":{"kind":"$kind","w":${"%.3f".format(
                java.util.Locale.ROOT,
                widthPx18,
            )},""" +
                """"motorway":$motorway},"geometry":{"type":"LineString","coordinates":[""",
            "]}}",
        ) { "[${it.lon},${it.lat}]" }
}
