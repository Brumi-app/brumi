package app.brumi.core.data.routing

import app.brumi.core.data.network.JsonHttp
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Lane
import app.brumi.core.model.LaneDirection
import app.brumi.core.model.LanePoint
import app.brumi.core.model.Route
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Lane layouts (OSM `turn:lanes`) at the junctions of a planned route. */
interface LaneSource {
    suspend fun along(route: Route): List<LanePoint>
}

/**
 * Valhalla only returns lanes in its OSRM-compatible output, so the route is requested once more in that
 * format, pinned to the chosen route with through-points.
 */
class ValhallaLanes(
    private val baseUrl: String,
    private val http: JsonHttp,
) : LaneSource {
    override suspend fun along(route: Route): List<LanePoint> {
        val request =
            buildJsonObject {
                put(
                    "locations",
                    buildJsonArray {
                        pinPoints(route.points).forEachIndexed { i, p ->
                            add(
                                buildJsonObject {
                                    put("lat", p.lat)
                                    put("lon", p.lon)
                                    val ends = i == 0 || p == route.points.last()
                                    put("type", if (ends) "break" else "through")
                                },
                            )
                        }
                    },
                )
                put("costing", "auto")
                put("format", "osrm")
                put("units", "kilometers")
            }
        return parse(http.post("${baseUrl.trimEnd('/')}/route", request.toString()).jsonObject)
    }

    companion object {
        /** Valhalla accepts at most 10 locations in OSRM format: start, end and 8 pins. More gives a 400. */
        private const val PINS = 8

        /** Start, a few points spread over the route, and the end. */
        internal fun pinPoints(points: List<GeoPoint>): List<GeoPoint> {
            if (points.size <= 2) return points
            val step = (points.size - 1).toDouble() / (PINS + 1)
            val middle = (1..PINS).map { points[(it * step).toInt().coerceIn(1, points.lastIndex - 1)] }.distinct()
            return listOf(points.first()) + middle + points.last()
        }

        internal fun parse(response: JsonObject): List<LanePoint> {
            val routes = response["routes"]?.jsonArray ?: return emptyList()
            val legs =
                routes
                    .firstOrNull()
                    ?.jsonObject
                    ?.get("legs")
                    ?.jsonArray ?: return emptyList()
            return legs.flatMap { leg ->
                leg.jsonObject["steps"]?.jsonArray.orEmpty().flatMap { step ->
                    step.jsonObject["intersections"]?.jsonArray.orEmpty().mapNotNull { x ->
                        val i = x.jsonObject
                        val lanes = i["lanes"]?.jsonArray ?: return@mapNotNull null
                        val loc = i["location"]?.jsonArray ?: return@mapNotNull null
                        val parsed = lanes.map { lane(it.jsonObject) }
                        // More than one way on: a real junction. Without the field, take it for one.
                        val ways = i["entry"]?.jsonArray?.count { it.jsonPrimitive.booleanOrNull == true }
                        LanePoint(
                            GeoPoint(loc[1].jsonPrimitive.double, loc[0].jsonPrimitive.double),
                            parsed,
                            junction = ways == null || ways >= 2,
                        )
                    }
                }
            }
        }

        private fun lane(o: JsonObject): Lane {
            val indications =
                o["indications"]?.jsonArray.orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            val directions = indications.mapNotNull(::direction).distinct().ifEmpty { listOf(LaneDirection.THROUGH) }
            val active = o["active"]?.jsonPrimitive?.booleanOrNull ?: false
            return Lane(directions, recommended = active)
        }

        private fun direction(s: String): LaneDirection? =
            when (s) {
                "left", "sharp left", "uturn" -> LaneDirection.LEFT
                "slight left" -> LaneDirection.SLIGHT_LEFT
                "straight", "none" -> LaneDirection.THROUGH
                "slight right" -> LaneDirection.SLIGHT_RIGHT
                "right", "sharp right" -> LaneDirection.RIGHT
                else -> null
            }
    }
}
