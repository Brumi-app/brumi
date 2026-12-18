package app.brumi.core.data.routing

import app.brumi.core.data.network.JsonHttp
import app.brumi.core.data.network.ServiceException
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Maneuver
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import app.brumi.core.model.RouteManeuver
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Curvy routes from a self-hosted GraphHopper (issue #4): its "curvy" profile weighs roads by how winding they
 * are and keeps away from motorways. Valhalla has no such measure, so only this kind of route comes from here.
 */
class GraphHopperRouter(
    private val baseUrl: String,
    private val http: JsonHttp,
) : Router {
    override suspend fun routes(
        from: GeoPoint,
        to: Place,
        options: RouteOptions,
        heading: Double?,
        alternates: Int,
    ): List<Route> {
        val response =
            http
                .post(
                    "${baseUrl.trimEnd('/')}/route",
                    request(from, to, options, heading).toString(),
                ).jsonObject
        val path =
            response["paths"]?.jsonArray?.firstOrNull()?.jsonObject ?: throw ServiceException("Geen route gevonden")
        return listOf(parse(path, to, options.via))
    }

    internal fun request(
        from: GeoPoint,
        to: Place,
        options: RouteOptions,
        heading: Double?,
    ) = buildJsonObject {
        put(
            "points",
            buildJsonArray {
                (listOf(from) + options.via.map { it.point } + to.point).forEach { p ->
                    add(
                        buildJsonArray {
                            add(JsonPrimitive(p.lon))
                            add(JsonPrimitive(p.lat))
                        },
                    )
                }
            },
        )
        put("profile", PROFILE)
        put("locale", "nl")
        put("instructions", true)
        put("points_encoded", false)
        putJsonArray("details") { add(JsonPrimitive("road_class")) }
        if (heading != null) {
            putJsonArray("headings") {
                // One heading: for the start only.
                add(JsonPrimitive(((heading % 360) + 360) % 360))
            }
        }
        // The level and the driver's wishes only ever make roads less attractive, which the profile's landmarks allow.
        val level = options.curvyLevel
        val avoid =
            listOfNotNull(
                "road_class == MOTORWAY".takeIf { options.avoidMotorways },
                "toll != NO".takeIf { options.avoidTolls },
                "road_environment == FERRY".takeIf { options.avoidFerries },
            )
        putJsonObject("custom_model") {
            put("distance_influence", level.distanceInfluence)
            putJsonArray("priority") {
                level.rules.forEach { (kind, condition, factor) ->
                    add(
                        buildJsonObject {
                            put(kind, condition)
                            put("multiply_by", factor)
                        },
                    )
                }
                avoid.forEach { condition ->
                    add(
                        buildJsonObject {
                            put("if", condition)
                            put("multiply_by", AVOID_PRIORITY)
                        },
                    )
                }
            }
        }
    }

    companion object {
        /** The profile on the server (deploy/graphhopper/config.yml). */
        const val PROFILE = "curvy"

        private const val AVOID_PRIORITY = "0.05"

        internal fun parse(path: JsonObject, destination: Place, via: List<Place> = emptyList()): Route {
            val coordinates =
                path["points"]?.jsonObject?.get("coordinates")?.jsonArray
                    ?: throw ServiceException("Geen route gevonden")
            val points =
                coordinates.map { c ->
                    val xy = c.jsonArray
                    GeoPoint(xy[1].jsonPrimitive.doubleOrNull ?: 0.0, xy[0].jsonPrimitive.doubleOrNull ?: 0.0)
                }
            if (points.size < 2) throw ServiceException("Geen route gevonden")
            val motorway = motorwayStretches(path["details"]?.jsonObject?.get("road_class")?.jsonArray)
            var viaIndex = 0
            val maneuvers =
                path["instructions"]?.jsonArray.orEmpty().mapNotNull { element ->
                    val i = element.jsonObject
                    val sign = i["sign"]?.jsonPrimitive?.intOrNull ?: 0
                    val start =
                        i["interval"]
                            ?.jsonArray
                            ?.firstOrNull()
                            ?.jsonPrimitive
                            ?.intOrNull ?: 0
                    val end =
                        i["interval"]
                            ?.jsonArray
                            ?.getOrNull(1)
                            ?.jsonPrimitive
                            ?.intOrNull
                    val onMotorway = motorway.any { start in it }
                    val maneuver = maneuverOf(sign) ?: return@mapNotNull null
                    val street =
                        listOfNotNull(
                            i["street_ref"]?.jsonPrimitive?.contentOrNull,
                            i["street_name"]?.jsonPrimitive?.contentOrNull,
                        ).firstOrNull { it.isNotBlank() }.orEmpty()
                    RouteManeuver(
                        maneuver = maneuver,
                        shapeIndex = start,
                        road =
                            when (maneuver) {
                                Maneuver.WAYPOINT -> via.getOrNull(viaIndex++)?.name ?: "Tussenstop"
                                Maneuver.ARRIVE -> destination.name
                                else -> street
                            },
                        towards = i["street_destination"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                        streetNames =
                            listOfNotNull(
                                i["street_ref"]?.jsonPrimitive?.contentOrNull,
                                i["street_name"]?.jsonPrimitive?.contentOrNull,
                            ).filter { it.isNotBlank() },
                        text = i["text"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        lengthMeters = i["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                        durationSeconds = (i["time"]?.jsonPrimitive?.doubleOrNull ?: 0.0) / 1000,
                        onMotorway = onMotorway,
                        entersMotorway =
                            onMotorway && maneuver != Maneuver.STRAIGHT && motorway.none { start - 1 in it },
                        roundaboutExit =
                            i["exit_number"]?.jsonPrimitive?.intOrNull?.takeIf {
                                maneuver ==
                                    Maneuver.ROUNDABOUT
                            },
                        // The roundabout instruction's points run round it to the exit.
                        exitShapeIndex = end?.takeIf { maneuver == Maneuver.ROUNDABOUT && it > start },
                    )
                }
            return Route(
                points = points,
                maneuvers = maneuvers,
                lengthMeters = path["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                durationSeconds = (path["time"]?.jsonPrimitive?.doubleOrNull ?: 0.0) / 1000,
                destination = destination,
            )
        }

        /** GraphHopper's instruction signs; leaving a roundabout is part of the roundabout instruction. */
        private fun maneuverOf(sign: Int): Maneuver? =
            when (sign) {
                -98, -8, 8 -> Maneuver.U_TURN
                -7 -> Maneuver.EXIT_LEFT
                -6 -> null
                -3 -> Maneuver.SHARP_LEFT
                -2 -> Maneuver.LEFT
                -1 -> Maneuver.SLIGHT_LEFT
                1 -> Maneuver.SLIGHT_RIGHT
                2 -> Maneuver.RIGHT
                3 -> Maneuver.SHARP_RIGHT
                4 -> Maneuver.ARRIVE
                5 -> Maneuver.WAYPOINT
                6 -> Maneuver.ROUNDABOUT
                7 -> Maneuver.EXIT_RIGHT
                else -> Maneuver.STRAIGHT
            }

        /** Point index ranges on a motorway, from the road_class details: [[from, to, "motorway"], …]. */
        private fun motorwayStretches(details: JsonArray?): List<IntRange> =
            details.orEmpty().mapNotNull { d ->
                val a = d.jsonArray
                val from = a.getOrNull(0)?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                val to = a.getOrNull(1)?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                (from until to).takeIf { a.getOrNull(2)?.jsonPrimitive?.contentOrNull == "motorway" }
            }
    }
}

/**
 * Valhalla for every route, GraphHopper for curvy ones when the server has it. Without it, or when it fails, a
 * curvy route is Valhalla's scenic route, so the driver always gets a way there.
 */
class CombinedRouter(
    private val main: Router,
    private val curvy: Router?,
) : Router {
    override suspend fun routes(
        from: GeoPoint,
        to: Place,
        options: RouteOptions,
        heading: Double?,
        alternates: Int,
    ): List<Route> {
        // GraphHopper's curvy profile knows nothing about a vehicle's size: a lorry or caravan gets the scenic route.
        if (options.preference == RoutePreference.CURVY && curvy != null && options.vehicle == null) {
            try {
                return curvy.routes(from, to, options, heading, alternates)
            } catch (_: ServiceException) {
                // Falls back to the scenic route below.
            }
        }
        return main.routes(from, to, options, heading, alternates)
    }

    override val hasCurvy: Boolean get() = curvy != null

    override suspend fun roadDistances(from: GeoPoint, to: List<GeoPoint>): List<Int?> = main.roadDistances(from, to)
}
