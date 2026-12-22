package app.brumi.core.data.routing

import app.brumi.core.data.network.JsonHttp
import app.brumi.core.data.network.ServiceException
import app.brumi.core.model.RoadKind
import app.brumi.core.model.Route
import app.brumi.core.model.SpeedProfile
import app.brumi.core.model.TimedLimit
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
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Speed limits along a planned route (from OSM `maxspeed`). */
interface SpeedLimits {
    suspend fun along(route: Route): SpeedProfile
}

/** Asks Valhalla's trace_attributes for the limit of every road section the route uses. */
class ValhallaSpeedLimits(
    private val baseUrl: String,
    private val http: JsonHttp,
    /** Time-dependent limits by OSM way id; without them only the plain limits are used. */
    private val conditional: ConditionalLimitSource? = null,
) : SpeedLimits {
    override suspend fun along(route: Route): SpeedProfile {
        val request =
            buildJsonObject {
                put("encoded_polyline", Polyline.encode(route.points))
                put("shape_match", "edge_walk")
                put("costing", "auto")
                putJsonObject("filters") {
                    put(
                        "attributes",
                        buildJsonArray {
                            add(JsonPrimitive("edge.speed_limit"))
                            add(JsonPrimitive("edge.length"))
                            add(JsonPrimitive("edge.way_id"))
                            add(JsonPrimitive("edge.road_class"))
                            add(JsonPrimitive("edge.use"))
                            add(JsonPrimitive("node.admin_index"))
                            add(JsonPrimitive("admin.country_code"))
                        },
                    )
                    put("action", "include")
                }
            }
        val response = http.post("${baseUrl.trimEnd('/')}/trace_attributes", request.toString()).jsonObject
        val timed =
            try {
                conditional?.table().orEmpty()
            } catch (_: ServiceException) {
                emptyMap()
            }
        return parse(response, timed)
    }

    companion object {
        /** Above this a limit is Valhalla's "unlimited" marker (German Autobahn): no sign. */
        private const val MAX_REAL_LIMIT = 150

        private const val NL_DAY_KMH = 100
        private const val ALL_DAYS = 0b1111111
        private const val WHOLE_DAY = 24 * 60

        /** A longer stretch of "parking aisles" is not just the lot in front of the door. */
        private const val MAX_LOT_METERS = 400.0

        /** 100 km/h every day from 6:00 to 19:00. */
        private val NL_DAY = TimedLimit(NL_DAY_KMH, days = 0b1111111, from = 6 * 60, to = 19 * 60)

        internal fun parse(
            response: JsonObject,
            timed: Map<Long, List<TimedLimit>> = emptyMap(),
        ): SpeedProfile {
            val edges = response["edges"]?.jsonArray ?: throw ServiceException("Geen snelheidslimieten gevonden")
            val countries =
                response["admins"]
                    ?.jsonArray
                    ?.map { it.jsonObject["country_code"]?.jsonPrimitive?.contentOrNull }
                    .orEmpty()
            val starts = DoubleArray(edges.size)
            val limits = ArrayList<Int?>(edges.size)
            val conditional = ArrayList<List<TimedLimit>>(edges.size)
            val roads = ArrayList<Pair<String?, RoadKind>>(edges.size)
            val signed = ArrayList<Boolean>(edges.size)
            val mainMotorway = ArrayList<Boolean>(edges.size)
            var at = 0.0
            var parkingFrom: Double? = null
            edges.forEachIndexed { i, e ->
                val edge = e.jsonObject
                starts[i] = at
                // The last run of parking-lot aisles: from its start the driver is on the destination's lot.
                val use = edge["use"]?.jsonPrimitive?.contentOrNull
                val parking = use == "parking_aisle"
                parkingFrom = if (parking) parkingFrom ?: at else null
                val limit = edge["speed_limit"]?.jsonPrimitive?.intOrNull?.takeIf { it in 1..MAX_REAL_LIMIT }
                limits += limit
                val fromOsm =
                    edge["way_id"]
                        ?.jsonPrimitive
                        ?.longOrNull
                        ?.let { timed[it] }
                        .orEmpty()
                val country =
                    edge["end_node"]
                        ?.jsonObject
                        ?.get("admin_index")
                        ?.jsonPrimitive
                        ?.intOrNull
                        ?.let { countries.getOrNull(it) }
                val roadClass = edge["road_class"]?.jsonPrimitive?.contentOrNull
                val motorway = roadClass == "motorway"
                roads +=
                    country to
                    when (roadClass) {
                        "motorway" -> RoadKind.MOTORWAY
                        "trunk" -> RoadKind.EXPRESSWAY
                        else -> RoadKind.OTHER
                    }
                signed += motorway || roadClass == "trunk" || use == "ramp"
                mainMotorway += motorway && use != "ramp"
                // Dutch law since 2020: on every motorway at most 100 from 6:00 to 19:00, also where OSM only
                // has the night limit. Comes first, so it wins over OSM's own daytime rules.
                // Rijkswaterstaat's own limits (rules that cover the whole day) already hold the day limit.
                val official = fromOsm.any { it.days == ALL_DAYS && it.from == 0 && it.to == WHOLE_DAY }
                val dutchDay = country == "NL" && motorway && !official && (limit ?: NL_DAY_KMH + 1) > NL_DAY_KMH
                conditional += if (dutchDay) listOf(NL_DAY) + fromOsm else fromOsm
                at += (edge["length"]?.jsonPrimitive?.doubleOrNull ?: 0.0) * 1_000
            }
            val lot = parkingFrom?.takeIf { at - it <= MAX_LOT_METERS }
            return SpeedProfile(
                starts,
                limits,
                if (conditional.any { it.isNotEmpty() }) conditional else emptyList(),
                lot,
                roads,
                signed = signed,
                mainMotorway = mainMotorway,
            )
        }
    }
}
