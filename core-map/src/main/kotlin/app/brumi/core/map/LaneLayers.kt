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
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow

/**
 * The lanes of the junction ahead, drawn on the map by Brumi itself: the map tiles have no lanes, every road is a
 * single line. Along the stretch before the junction the road becomes its lanes, side by side with their markings,
 * the lanes to take lit in the route colour, and the route line moves over into the lane it follows. Everything
 * is in metres on the ground (a lane is [LaneGuide.LANE_WIDTH_M] wide), so it grows with the zoom like the road,
 * and only from [MIN_ZOOM] on, where lanes are big enough to see. Colours come from the theme's map palette.
 */
internal object LaneLayers {
    const val SOURCE = "brumi-lanes"

    /** Below this zoom a lane is a few pixels: the map shows the road as usual. */
    private const val MIN_ZOOM = 15

    private const val EDGE_M = 0.35
    private const val DIVIDER_M = 0.25
    private const val PICK_SHARE = 0.8
    private const val PATH_M = 1.3
    private const val PATH_CASING_M = 2.1

    /** Over this distance the route line moves from the middle of the road into its lane. */
    private const val SHIFT_M = 60.0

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

        fun line(id: String, k: String, layout: Map<String, JsonElement>, paint: Map<String, JsonElement>) =
            MapStyle.layer(
                id,
                "line",
                source = SOURCE,
                filter = kind(k),
                minZoom = MIN_ZOOM,
                layout = layout,
                paint = paint + ("line-width" to metres()),
            )
        return listOf(
            line(
                "lane-surface",
                "surface",
                flat,
                mapOf("line-color" to byRoad(MapStyle.c(m.motorway), MapStyle.c(m.majorRoad))),
            ),
            line(
                "lane-pick",
                "pick",
                flat,
                mapOf(
                    "line-color" to MapStyle.c(m.route),
                    "line-opacity" to JsonPrimitive(0.3),
                ),
            ),
            line(
                "lane-edge",
                "edge",
                flat,
                mapOf("line-color" to byRoad(MapStyle.c(m.motorwayEdge), MapStyle.c(m.roadEdge))),
            ),
            line(
                "lane-divider",
                "divider",
                flat,
                mapOf(
                    "line-color" to MapStyle.c(m.laneMarking),
                    "line-dasharray" to JsonArray(listOf(JsonPrimitive(12), JsonPrimitive(18))),
                ),
            ),
            line("lane-path-casing", "path-casing", round, mapOf("line-color" to MapStyle.c(m.routeCasing))),
            line("lane-path", "path", round, mapOf("line-color" to MapStyle.c(m.route))),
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

        // Lanes from left to right; offsets are to the right of the driving direction, from the road's middle.
        fun centre(i: Int) = (i + 0.5 - n / 2.0) * w
        val features = mutableListOf<String>()

        fun add(kind: String, line: List<GeoPoint>, widthM: Double) {
            features += feature(kind, line, widthM * px, guide.onMotorway)
        }
        add("surface", guide.points, n * w + 2 * EDGE_M)
        guide.lanes.forEachIndexed { i, lane ->
            if (lane.recommended) add("pick", offset(guide.points) { centre(i) }, w * PICK_SHARE)
        }
        add("edge", offset(guide.points) { -n * w / 2 }, EDGE_M)
        add("edge", offset(guide.points) { n * w / 2 }, EDGE_M)
        for (i in 1 until n) add("divider", offset(guide.points) { (i - n / 2.0) * w }, DIVIDER_M)
        val target = centre(guide.follow.coerceIn(0, n - 1))
        val path = offset(guide.points) { along -> target * min(1.0, along / SHIFT_M) }
        add("path-casing", path, PATH_CASING_M)
        add("path", path, PATH_M)
        return features.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}")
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
