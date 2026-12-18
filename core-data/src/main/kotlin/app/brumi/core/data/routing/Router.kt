package app.brumi.core.data.routing

import app.brumi.core.data.network.JsonHttp
import app.brumi.core.data.network.ServiceException
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Maneuver
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import app.brumi.core.model.RouteManeuver
import app.brumi.core.model.StreetSide
import app.brumi.core.model.Vehicle
import app.brumi.core.model.VehicleType
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.roundToInt

/** What a route is best at; the driver's standard is set in the menu, the others are offered beside it. */
enum class RoutePreference(val label: String, val description: String) {
    FASTEST("Snelste", "Zo snel mogelijk"),
    SHORTEST("Kortste", "Zo min mogelijk kilometers"),
    ECO("Eco", "Brandstofbesparend: rustiger wegen, minder hard"),
    TOURIST("Toeristisch", "Mooie wegen: zo min mogelijk snelweg, wel doorrijden"),
    CURVY("Bochtig", "Zo veel mogelijk bochtige wegen, voor de motor of de mooie rit"),
    ;

    companion object {
        /**
         * What can be the standard route. Curvy is not: it has its own tab, chosen per trip, and the route
         * preview always opens on an ordinary route (a curvy standard saved earlier counts as the fastest).
         */
        val standard: List<RoutePreference> get() = entries - CURVY
    }
}

/**
 * How winding a curvy route may be (issue #4). Each level makes straight roads and big roads less attractive and
 * lets the detour grow; the numbers are the request's custom model on top of the server's "curvy" profile, and
 * may only make roads less attractive (the profile's landmarks require that).
 */
enum class CurvyLevel(
    val label: String,
    val description: String,
    internal val distanceInfluence: Int,
    /** GraphHopper priority rules: condition and factor, in order; "else" chains are written as `else_if`. */
    internal val rules: List<Triple<String, String, String>>,
) {
    LIGHT("Licht bochtig", "Geen snelweg, verder vrij direct", 100, emptyList()),
    CURVY(
        "Bochtig",
        "Liever provinciale en landelijke wegen",
        40,
        listOf(Triple("if", "road_class == PRIMARY", "0.7")),
    ),
    VERY(
        "Zeer bochtig",
        "Zo veel mogelijk bochten, een flinke omweg mag",
        20,
        listOf(
            Triple("if", "road_class == PRIMARY", "0.4"),
            Triple("else_if", "road_class == SECONDARY", "0.8"),
            Triple("if", "curvature > 0.94", "0.6"),
        ),
    ),
    EXTREME(
        "Extreem bochtig",
        "De bochtigste wegen; de reistijd is bijzaak",
        15,
        listOf(
            Triple("if", "road_class == PRIMARY", "0.2"),
            Triple("else_if", "road_class == SECONDARY", "0.5"),
            Triple("if", "curvature > 0.94", "0.3"),
            Triple("else_if", "curvature > 0.85", "0.6"),
        ),
    ),
}

/** What the driver wants to avoid; set in the menu. */
data class RouteOptions(
    val avoidMotorways: Boolean = false,
    val avoidTolls: Boolean = false,
    val avoidFerries: Boolean = false,
    val preference: RoutePreference = RoutePreference.FASTEST,
    /** Stops on the way, in order. */
    val via: List<Place> = emptyList(),
    /** Places to route around (jams): a small square around each is excluded. */
    val avoid: List<GeoPoint> = emptyList(),
    /** For [RoutePreference.CURVY]. */
    val curvyLevel: CurvyLevel = CurvyLevel.CURVY,
    /** Around speed cameras, police and average speed checks, however far ([EnforcementAvoidingRouter]). */
    val avoidEnforcement: Boolean = false,
    /**
     * A lorry, bus, camper or car with a trailer: routes keep off roads, bridges and tunnels it may not use (too
     * high, wide, long or heavy) and are timed at its speed. Null for an ordinary car. Only the size and kind are
     * sent to the routing server, never the description or the licence plate.
     */
    val vehicle: Vehicle? = null,
)

interface Router {
    /** [heading] is the current driving direction in degrees, so a reroute does not start with a U-turn. */
    suspend fun route(
        from: GeoPoint,
        to: Place,
        options: RouteOptions = RouteOptions(),
        heading: Double? = null,
    ): Route = routes(from, to, options, heading, alternates = 0).first()

    /** The best route first, then up to [alternates] clearly different alternatives. Never empty. */
    suspend fun routes(
        from: GeoPoint,
        to: Place,
        options: RouteOptions = RouteOptions(),
        heading: Double? = null,
        alternates: Int = 2,
    ): List<Route>

    /** Whether curvy routes really are curvy here (GraphHopper), not the scenic route standing in for them. */
    val hasCurvy: Boolean get() = false

    /** The driving distance in meters from [from] to each of [to]; null where it is not known. */
    suspend fun roadDistances(from: GeoPoint, to: List<GeoPoint>): List<Int?> = to.map { null }
}

/** Car routes from a Valhalla server, with Dutch instructions. */
class ValhallaRouter(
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
        val request = request(from, to, options, heading, alternates)
        val response = http.post("${baseUrl.trimEnd('/')}/route", request.toString()).jsonObject
        val trip = response["trip"]?.jsonObject ?: throw ServiceException("Geen route gevonden")
        val others =
            response["alternates"]?.jsonArray.orEmpty().mapNotNull { it.jsonObject["trip"]?.jsonObject }
        val cap = topSpeed(options)
        return (listOf(trip) + others).map { parse(it, to, options.via).let { r -> cap?.let(r::capSpeed) ?: r } }
    }

    /** One matrix request for all of [to], so a list of search results costs a single call. */
    override suspend fun roadDistances(from: GeoPoint, to: List<GeoPoint>): List<Int?> {
        if (to.isEmpty()) return emptyList()
        val request =
            buildJsonObject {
                put("sources", buildJsonArray { add(location(from)) })
                put("targets", buildJsonArray { to.forEach { add(location(it)) } })
                put("costing", "auto")
            }
        val response = http.post("${baseUrl.trimEnd('/')}/sources_to_targets", request.toString()).jsonObject
        return parseDistances(response, to.size)
    }

    private fun location(
        p: GeoPoint,
        heading: Double? = null,
    ) = buildJsonObject {
        put("lat", p.lat)
        put("lon", p.lon)
        if (heading != null) {
            put("heading", ((heading % 360) + 360) % 360)
            put("heading_tolerance", HEADING_TOLERANCE)
        }
    }

    internal fun request(
        from: GeoPoint,
        to: Place,
        options: RouteOptions,
        heading: Double?,
        alternates: Int = 0,
    ) = buildJsonObject {
        put(
            "locations",
            buildJsonArray {
                add(location(from, heading))
                options.via.forEach { add(location(it.point)) }
                add(location(to.point))
            },
        )
        val costing = costingFor(options.vehicle)
        put("costing", costing)
        // Leaving now: the routing server then uses its live traffic (queues measured by NDW) and today's
        // time-dependent restrictions.
        putJsonObject("date_time") { put("type", 0) }
        putJsonObject("costing_options") {
            putJsonObject(costing) {
                // Valhalla preferences run from 0 (avoid where possible) to 1 (prefer).
                put(
                    "use_highways",
                    when {
                        options.avoidMotorways -> 0.0
                        options.preference == RoutePreference.TOURIST ||
                            options.preference == RoutePreference.CURVY -> TOURIST_USE_HIGHWAYS
                        else -> 1.0
                    },
                )
                put("use_tolls", if (options.avoidTolls) 0.0 else 0.5)
                put("use_ferry", if (options.avoidFerries) 0.0 else 0.5)
                // No top_speed: with it Valhalla misses obvious routes (Hoogeveen–Groningen at 80 km/h: 74 km
                // over the N34 in 85 min instead of the A28 in 56). The times are capped afterwards ([capSpeed]).
                // Tuned on 16 trips in the four countries, by car and lorry, on distance, time with stops
                // (lights, giving way, turns, roundabouts), stops and fuel (with what each stop costs to pull away
                // again): see docs/ontwikkelplan.md, log 2026-12-17.
                when (options.preference) {
                    // Valhalla's own costs already count junctions: its fastest beat its alternatives in 31 of
                    // 32 trips, stops included.
                    RoutePreference.FASTEST -> Unit
                    // Short but sensible: distance weighs most, time still a little, and every turn costs. The
                    // plain shortest drove through towns for a few hundred metres (31% slower, 70% more stops).
                    RoutePreference.SHORTEST -> {
                        put("use_distance", SHORT_USE_DISTANCE)
                        put("maneuver_penalty", SHORT_MANEUVER_PENALTY)
                        put("use_living_streets", 0.1)
                    }
                    // Economical: distance weighs in as well as time (and no more than 100 km/h, in the times);
                    // for a lorry every turn costs more fuel, so it weighs more.
                    RoutePreference.ECO -> {
                        put("use_distance", ECO_USE_DISTANCE)
                        if (costing == "truck") put("maneuver_penalty", SHORT_MANEUVER_PENALTY)
                        put("use_living_streets", 0.1)
                    }
                    // Scenic: off the motorway onto through roads, but no tracks or residential detours, and not
                    // every side road (a turn costs). Curvy routes come from GraphHopper; here (without it) they
                    // are the scenic route.
                    RoutePreference.TOURIST, RoutePreference.CURVY -> {
                        put("maneuver_penalty", SHORT_MANEUVER_PENALTY)
                        put("use_tracks", 0.0)
                        put("use_living_streets", 0.0)
                    }
                }
                options.vehicle?.let { size(it, costing) }
            }
        }
        if (options.avoid.isNotEmpty()) {
            put(
                "exclude_polygons",
                buildJsonArray {
                    options.avoid.forEach { p ->
                        val dLat = AVOID_HALF_METERS / 111_195.0
                        val dLon = dLat / kotlin.math.cos(Math.toRadians(p.lat))
                        add(
                            buildJsonArray {
                                listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1, -1 to -1).forEach { (x, y) ->
                                    add(
                                        buildJsonArray {
                                            add(JsonPrimitive(p.lon + x * dLon))
                                            add(JsonPrimitive(p.lat + y * dLat))
                                        },
                                    )
                                }
                            },
                        )
                    }
                },
            )
        }
        put("units", "kilometers")
        putJsonObject("directions_options") {
            put("units", "kilometers")
            put("language", "nl-NL")
        }
    }

    companion object {
        private const val HEADING_TOLERANCE = 45

        /** Valhalla's costing for [vehicle]: lorries and buses have their own, the rest drive as a car. */
        internal fun costingFor(vehicle: Vehicle?): String =
            when (vehicle?.type) {
                VehicleType.TRUCK -> "truck"
                VehicleType.BUS -> "bus"
                else -> "auto"
            }

        /**
         * The vehicle's size, for the restrictions on the way (maxheight, maxwidth, maxlength, maxweight; for a
         * lorry also axle load and dangerous goods). A car leaves out what is not known, so nothing is avoided for
         * it. A lorry would otherwise get Valhalla's American defaults (4.11 m high, 21.6 m long); unknown sizes
         * are the largest allowed on European roads instead.
         */
        private fun kotlinx.serialization.json.JsonObjectBuilder.size(v: Vehicle, costing: String) {
            val truck = costing == "truck"
            (v.routeHeightM ?: EU_HEIGHT.takeIf { truck })?.let { put("height", it) }
            (v.widthM ?: EU_WIDTH.takeIf { truck })?.let { put("width", it) }
            (v.lengthM ?: EU_LENGTH.takeIf { truck })?.let { put("length", it) }
            (v.routeWeightT ?: EU_WEIGHT.takeIf { truck })?.let { put("weight", it) }
            if (truck) {
                put("axle_load", v.axleLoadT ?: EU_AXLE_LOAD)
                put("hazmat", v.hazmat)
            }
        }

        /** The largest lorry on European roads (directive 96/53/EC): height, width, road train length, weight. */
        private const val EU_HEIGHT = 4.0
        private const val EU_WIDTH = 2.55
        private const val EU_LENGTH = 18.75
        private const val EU_WEIGHT = 40.0
        private const val EU_AXLE_LOAD = 11.5

        /** Half the side of the square excluded around a jam. */
        private const val AVOID_HALF_METERS = 40.0

        internal fun parse(trip: JsonObject, destination: Place, via: List<Place> = emptyList()): Route {
            val legs = trip["legs"]?.jsonArray ?: throw ServiceException("Geen route gevonden")
            val points = mutableListOf<GeoPoint>()
            val maneuvers = mutableListOf<RouteManeuver>()
            legs.forEachIndexed { legIndex, legElement ->
                val leg = legElement.jsonObject
                val offset = if (points.isEmpty()) 0 else points.size - 1
                val shape = Polyline.decode(leg["shape"]?.jsonPrimitive?.contentOrNull.orEmpty(), precision = 6)
                points += if (points.isEmpty()) shape else shape.drop(1)
                var previousOnMotorway = false
                var previousStreets = emptySet<String>()
                val legManeuvers = mutableListOf<RouteManeuver>()
                leg["maneuvers"]?.jsonArray?.forEach {
                    val raw = it.jsonObject
                    val m = maneuver(raw, offset, previousOnMotorway)
                    val wasOnMotorway = previousOnMotorway
                    previousOnMotorway = m.onMotorway
                    val type = raw["type"]?.jsonPrimitive?.intOrNull
                    val last = legManeuvers.lastOrNull()
                    val streets = streetsOf(raw)
                    val before = previousStreets
                    previousStreets = streets
                    // At a junction or exit where the route simply stays on the same motorway ("Houd links aan om
                    // op A12 te blijven"), the driver need not do anything: no instruction. A numbered exit or the
                    // parallel road is a real choice and keeps it.
                    val sign = raw["sign"]?.jsonObject
                    val signText =
                        sign
                            ?.values
                            ?.joinToString(" ")
                            .orEmpty()
                            .lowercase()
                    val staysOnRoad =
                        type in STAY_TYPES &&
                            wasOnMotorway &&
                            m.onMotorway &&
                            last != null &&
                            streets.any { it in before } &&
                            sign?.get("exit_number_elements") == null &&
                            "parallel" !in signText
                    // Merging onto the motorway right after its on-ramp is part of that turn: no own prompt.
                    if (staysOnRoad && last != null) {
                        legManeuvers[legManeuvers.lastIndex] =
                            last.copy(
                                streetNames = last.streetNames.ifEmpty { m.streetNames },
                                lengthMeters = last.lengthMeters + m.lengthMeters,
                                durationSeconds = last.durationSeconds + m.durationSeconds,
                            )
                    } else if (type in MERGE_TYPES && last?.entersMotorway == true) {
                        // The road you are on after the on-ramp is the motorway, not the (nameless) ramp.
                        legManeuvers[legManeuvers.lastIndex] =
                            last.copy(
                                streetNames = m.streetNames.ifEmpty { last.streetNames },
                                lengthMeters = last.lengthMeters + m.lengthMeters,
                                durationSeconds = last.durationSeconds + m.durationSeconds,
                            )
                    } else if (type == EXIT_ROUNDABOUT && last?.maneuver == Maneuver.ROUNDABOUT) {
                        // "Verlaat de rotonde" is the second half of "neem de 2e afslag": one instruction, with
                        // the road it leads to.
                        legManeuvers[legManeuvers.lastIndex] =
                            last.copy(
                                road = last.road.ifBlank { m.road },
                                towards = last.towards ?: m.towards,
                                exitShapeIndex = m.shapeIndex,
                                // After the roundabout you are on the road it leads to, not on the roundabout.
                                streetNames = m.streetNames.ifEmpty { last.streetNames },
                                lengthMeters = last.lengthMeters + m.lengthMeters,
                                durationSeconds = last.durationSeconds + m.durationSeconds,
                            )
                    } else {
                        legManeuvers += m
                    }
                }
                // The end of every leg but the last is a stop on the way; the next leg starts with a "depart" step.
                maneuvers +=
                    legManeuvers
                        .mapIndexed { i, m ->
                            val stopEnd = legIndex < legs.lastIndex && i == legManeuvers.lastIndex
                            if (stopEnd) {
                                m.copy(
                                    maneuver = Maneuver.WAYPOINT,
                                    road =
                                        via.getOrNull(legIndex)?.name ?: "Tussenstop",
                                )
                            } else {
                                m
                            }
                        }.let {
                            if (legIndex > 0 &&
                                it.isNotEmpty() &&
                                it.first().maneuver == Maneuver.STRAIGHT
                            ) {
                                it.drop(1)
                            } else {
                                it
                            }
                        }
            }
            if (points.size < 2) throw ServiceException("Geen route gevonden")
            val summary = trip["summary"]?.jsonObject
            return Route(
                points = points,
                maneuvers = maneuvers,
                lengthMeters = (summary?.get("length")?.jsonPrimitive?.doubleOrNull ?: 0.0) * 1000,
                durationSeconds = summary?.get("time")?.jsonPrimitive?.doubleOrNull ?: 0.0,
                destination = destination,
                liveTraffic = true,
            )
        }

        /**
         * [previousOnMotorway]: whether the stretch before this manoeuvre was motorway. Valhalla calls the slip
         * road onto a motorway an "exit" when the junction has a number ("Neem afslag 26 naar A28"); coming from
         * an ordinary road it is an on-ramp, and is told as a turn onto the motorway.
         */
        private fun maneuver(m: JsonObject, offset: Int, previousOnMotorway: Boolean = false): RouteManeuver {
            val type = m["type"]?.jsonPrimitive?.intOrNull ?: 0
            val sign = m["sign"]?.jsonObject

            fun signText(key: String) =
                sign
                    ?.get(key)
                    ?.jsonArray
                    ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                    ?.joinToString(" / ")
                    ?.ifBlank { null }
            val streets =
                (m["street_names"] ?: m["begin_street_names"])
                    ?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    .orEmpty()
            val onMotorway = m["highway"]?.jsonPrimitive?.booleanOrNull ?: false
            val branch = signText("exit_branch_elements")
            val toward = signText("exit_toward_elements")
            val kind = maneuverFor(type)
            val exitType = kind == Maneuver.EXIT_LEFT || kind == Maneuver.EXIT_RIGHT
            val entersMotorway = type in RAMP_TYPES || (exitType && !previousOnMotorway && onMotorway)
            if (entersMotorway) {
                return RouteManeuver(
                    maneuver =
                        when (type) {
                            19, 21 -> Maneuver.LEFT
                            18, 20 -> Maneuver.RIGHT
                            else -> Maneuver.STRAIGHT
                        },
                    shapeIndex = (m["begin_shape_index"]?.jsonPrimitive?.intOrNull ?: 0) + offset,
                    road = branch?.substringBefore(" / ") ?: streets.firstOrNull() ?: "",
                    towards = toward,
                    text = m["instruction"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    lengthMeters = (m["length"]?.jsonPrimitive?.doubleOrNull ?: 0.0) * 1000,
                    durationSeconds = m["time"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    onMotorway = onMotorway,
                    entersMotorway = true,
                    streetNames = streets,
                )
            }
            val exit = signText("exit_number_elements")
            val towards = toward ?: branch
            val road =
                streets.firstOrNull()
                    ?: exit?.let { "Afrit $it" }
                    ?: towards
                    ?: ""
            return RouteManeuver(
                maneuver = kind,
                shapeIndex = (m["begin_shape_index"]?.jsonPrimitive?.intOrNull ?: 0) + offset,
                road = road,
                towards = towards,
                exitNumber = exit,
                text = m["instruction"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                lengthMeters = (m["length"]?.jsonPrimitive?.doubleOrNull ?: 0.0) * 1000,
                durationSeconds = m["time"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                onMotorway = onMotorway,
                roundaboutExit = m["roundabout_exit_count"]?.jsonPrimitive?.intOrNull?.takeIf { type == 26 && it > 0 },
                // Valhalla's destination types: 5 on the right, 6 on the left (4 straight ahead).
                side =
                    when (type) {
                        5 -> StreetSide.RIGHT
                        6 -> StreetSide.LEFT
                        else -> null
                    },
                streetNames = streets,
            )
        }

        /** Valhalla's ramp types: onto a slip road from an ordinary road (straight, right, left). */
        private val RAMP_TYPES = 17..19

        private const val EXIT_ROUNDABOUT = 27

        /** Merge, merge right, merge left. */
        private val MERGE_TYPES = setOf(25, 37, 38)

        /** Stay straight, right and left; slight right and left at a fork. */
        private val STAY_TYPES = setOf(9, 16, 22, 23, 24)

        private fun streetsOf(m: JsonObject): Set<String> =
            listOfNotNull(m["street_names"], m["begin_street_names"])
                .flatMap { names -> names.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull } }
                .toSet()

        /** Valhalla maneuver types, see the Valhalla API reference ("Maneuver types"). */
        internal fun maneuverFor(type: Int): Maneuver =
            when (type) {
                4, 5, 6 -> Maneuver.ARRIVE
                9 -> Maneuver.SLIGHT_RIGHT
                10, 2 -> Maneuver.RIGHT
                11 -> Maneuver.SHARP_RIGHT
                12, 13 -> Maneuver.U_TURN
                14 -> Maneuver.SHARP_LEFT
                15, 3 -> Maneuver.LEFT
                16 -> Maneuver.SLIGHT_LEFT
                18, 20 -> Maneuver.EXIT_RIGHT
                19, 21 -> Maneuver.EXIT_LEFT
                // "Stay" at a fork: keep to one side, often to stay on the same motorway (not an exit).
                23 -> Maneuver.SLIGHT_RIGHT
                24 -> Maneuver.SLIGHT_LEFT
                26, 27 -> Maneuver.ROUNDABOUT
                else -> Maneuver.STRAIGHT
            }
    }
}

/** Google encoded polyline, as used by Valhalla with precision 6. */
object Polyline {
    fun decode(encoded: String, precision: Int = 6): List<GeoPoint> {
        val factor = Math.pow(10.0, precision.toDouble())
        val result = ArrayList<GeoPoint>()
        var index = 0
        var lat = 0
        var lon = 0
        while (index < encoded.length) {
            for (component in 0..1) {
                var shift = 0
                var value = 0
                var b: Int
                do {
                    b = encoded[index++].code - 63
                    value = value or ((b and 0x1f) shl shift)
                    shift += 5
                } while (b >= 0x20)
                val delta = if (value and 1 != 0) (value shr 1).inv() else value shr 1
                if (component == 0) lat += delta else lon += delta
            }
            result += GeoPoint(lat / factor, lon / factor)
        }
        return result
    }

    fun encode(points: List<GeoPoint>, precision: Int = 6): String {
        val factor = Math.pow(10.0, precision.toDouble())
        val out = StringBuilder()
        var lastLat = 0L
        var lastLon = 0L
        for (p in points) {
            val lat = Math.round(p.lat * factor)
            val lon = Math.round(p.lon * factor)
            write(lat - lastLat, out)
            write(lon - lastLon, out)
            lastLat = lat
            lastLon = lon
        }
        return out.toString()
    }

    private fun write(delta: Long, out: StringBuilder) {
        var v = if (delta < 0) (delta shl 1).inv() else delta shl 1
        while (v >= 0x20) {
            out.append(((0x20 or (v and 0x1f).toInt()) + 63).toChar())
            v = v shr 5
        }
        out.append((v.toInt() + 63).toChar())
    }
}

private const val ECO_TOP_SPEED = 100

/** The highest speed the route's times may count with: the vehicle's, and 100 km/h for the economical route. */
internal fun topSpeed(options: RouteOptions): Int? {
    val vehicle = options.vehicle?.maxSpeedKmh
    return if (options.preference == RoutePreference.ECO) minOf(vehicle ?: ECO_TOP_SPEED, ECO_TOP_SPEED) else vehicle
}

/**
 * The route with no stretch faster than [kmh]: a manoeuvre's time grows to its length at that speed when the
 * router counted it faster, and the total with it. Per manoeuvre, so the motorway gets slower and the town not.
 */
internal fun Route.capSpeed(kmh: Int): Route {
    val mps = kmh / 3.6
    var extra = 0.0
    val capped =
        maneuvers.map { m ->
            val least = m.lengthMeters / mps
            if (m.durationSeconds >= least) {
                m
            } else {
                extra += least - m.durationSeconds
                m.copy(durationSeconds = least)
            }
        }
    return copy(maneuvers = capped, durationSeconds = durationSeconds + extra)
}

private const val ECO_USE_DISTANCE = 0.6

/** Shortest: distance weighs 90%, time 10%. */
private const val SHORT_USE_DISTANCE = 0.9

/** Seconds a turn onto another road costs (Valhalla's default: 5). */
private const val SHORT_MANEUVER_PENALTY = 30

/**
 * Mostly off the motorway, but on it where the way around is long: 0.05 made trips 64% slower (at worst 2.2×)
 * with 18 stops per 10 km; 0.2 keeps 14% motorway, 49% slower, at worst 2.3× on a single trip.
 */
private const val TOURIST_USE_HIGHWAYS = 0.2

/** Meters per target from a Valhalla matrix answer (kilometers there); null for a target it could not reach. */
internal fun parseDistances(response: JsonObject, count: Int): List<Int?> {
    val row =
        response["sources_to_targets"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonArray
            .orEmpty()
    val byIndex =
        row
            .mapNotNull { cell ->
                val o = cell.jsonObject
                val index = o["to_index"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                val km = o["distance"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                index to (km * 1000).roundToInt()
            }.toMap()
    return List(count) { byIndex[it] }
}
