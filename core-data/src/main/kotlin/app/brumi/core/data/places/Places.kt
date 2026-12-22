package app.brumi.core.data.places

import app.brumi.core.data.network.JsonHttp
import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.routing.Polyline
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.core.model.ChargingTariff
import app.brumi.core.model.Connector
import app.brumi.core.model.EnergyCandidate
import app.brumi.core.model.FuelType
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.MapArea
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.model.PlaceKind
import app.brumi.core.model.Vehicle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

/** Charging locations and fuel stations in a box. */
interface PlacesFeed {
    val available: Boolean

    suspend fun area(west: Double, south: Double, east: Double, north: Double): List<MapPlace>

    /** Charging locations ([kind] CHARGING) or fuel stations within [corridorMeters] of the route, [from] to [to] metres along it. */
    suspend fun along(
        route: List<GeoPoint>,
        kind: PlaceKind,
        from: Double,
        to: Double,
        corridorMeters: Double = 4_000.0,
    ): List<EnergyCandidate>
}

/** Client for `/v1/places` on the Brumi server. Only the box on screen is sent. */
class BrumiPlaces(
    baseUrl: String,
    private val http: JsonHttp,
) : PlacesFeed {
    private val base = baseUrl.trimEnd('/')
    override val available: Boolean = base.isNotEmpty()

    override suspend fun area(west: Double, south: Double, east: Double, north: Double): List<MapPlace> {
        if (!available) throw ServiceException("Geen Brumi-server ingesteld")
        val box = listOf(west, south, east, north).joinToString(",") { "%.4f".format(Locale.ROOT, it) }
        return parse(http.get("$base/v1/places?bbox=$box"))
    }

    override suspend fun along(
        route: List<GeoPoint>,
        kind: PlaceKind,
        from: Double,
        to: Double,
        corridorMeters: Double,
    ): List<EnergyCandidate> {
        if (!available) throw ServiceException("Geen Brumi-server ingesteld")
        val body =
            buildJsonObject {
                put("polyline", Polyline.encode(route))
                put("precision", 6)
                put("kind", if (kind == PlaceKind.CHARGING) "charging" else "fuel")
                put("fromMeters", from)
                put("toMeters", to)
                put("corridorMeters", corridorMeters)
            }.toString()
        return parseAlong(http.post("$base/v1/places/along", body, compress = true))
    }

    companion object {
        private fun JsonObject.double(key: String) = this[key]?.jsonPrimitive?.doubleOrNull

        private fun JsonObject.int(key: String) = this[key]?.jsonPrimitive?.intOrNull

        private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.takeIf { it.isString }?.content

        private fun place(p: JsonObject, kind: PlaceKind): MapPlace? {
            val lat = p.double("lat") ?: return null
            val lon = p.double("lon") ?: return null
            val name = if (kind == PlaceKind.CHARGING) p.string("operator") else p.string("brand") ?: p.string("name")
            return MapPlace(
                id = p.string("id") ?: return null,
                kind = kind,
                point = GeoPoint(lat, lon),
                name = name,
                available = p.int("available"),
                total = p.int("total"),
                maxKw = p.int("maxKw"),
                pricePerKwh = p.double("pricePerKwh"),
                address = p.string("address"),
                title = p.string("name"),
                fuels =
                    p["fuels"]
                        ?.jsonArray
                        .orEmpty()
                        .mapNotNull { it.jsonPrimitive.content.let(FuelType::fromKey) }
                        .toSet(),
                tariff =
                    p["tariff"]?.takeIf { it is JsonObject }?.jsonObject?.let { t ->
                        ChargingTariff(
                            perKwh = t.double("perKwh"),
                            perSession = t.double("perSession"),
                            perHour = t.double("perHour"),
                            idlePerHour = t.double("idlePerHour"),
                            idleAfterMinutes = t.int("idleAfterMinutes"),
                        )
                    },
                connectors =
                    p["connectors"]
                        ?.jsonArray
                        .orEmpty()
                        .mapNotNull { c ->
                            val o = c.jsonObject
                            o.string("type")?.let(Connector::fromKey)?.let { it to o.int("kw") }
                        }.toMap(),
            )
        }

        fun parse(json: JsonElement): List<MapPlace> {
            val o = json.jsonObject

            fun list(key: String, kind: PlaceKind) =
                o[key]?.jsonArray.orEmpty().mapNotNull {
                    place(
                        it.jsonObject,
                        kind,
                    )
                }
            return list("charging", PlaceKind.CHARGING) + list("fuel", PlaceKind.FUEL)
        }

        fun parseAlong(json: JsonElement): List<EnergyCandidate> =
            json.jsonArray.mapNotNull { e ->
                val o = e.jsonObject
                val place =
                    o["charging"]?.jsonObject?.let { place(it, PlaceKind.CHARGING) }
                        ?: o["fuel"]?.jsonObject?.let { place(it, PlaceKind.FUEL) }
                        ?: return@mapNotNull null
                EnergyCandidate(place, o.double("along") ?: return@mapNotNull null, o.double("offset") ?: 0.0)
            }
    }
}

/**
 * Live details for charging stations found by search: free points, power and price from the server, matched to
 * each result by place (the search and the national data put the same station a few metres apart). One request
 * per block of [MapPlacesLoader.CELL] degrees the results lie in.
 */
suspend fun PlacesFeed.chargingFor(results: List<Place>): Map<Place, MapPlace> {
    if (!available || results.isEmpty()) return emptyMap()
    val cells =
        results
            .map {
                floor(it.point.lon / MapPlacesLoader.CELL).toInt() to
                    floor(it.point.lat / MapPlacesLoader.CELL).toInt()
            }.distinct()
            .take(MAX_CELLS)
    val known =
        coroutineScope {
            cells
                .map { (x, y) ->
                    async {
                        val c = MapPlacesLoader.CELL
                        try {
                            area(x * c, y * c, (x + 1) * c, (y + 1) * c)
                        } catch (_: ServiceException) {
                            emptyList()
                        }
                    }
                }.awaitAll()
                .flatten()
        }
    return matchCharging(results, known)
}

/** For each result the nearest charging location within [MATCH_M] metres. */
fun matchCharging(results: List<Place>, known: List<MapPlace>): Map<Place, MapPlace> {
    val charging = known.filter { it.kind == PlaceKind.CHARGING }
    return results
        .mapNotNull { r ->
            charging
                .map { it to it.point.distanceTo(r.point) }
                .filter { it.second <= MATCH_M }
                .minByOrNull { it.second }
                ?.let { r to it.first }
        }.toMap()
}

private const val MATCH_M = 80.0
private const val MAX_CELLS = 12

/**
 * The places to draw for what is on screen, as the settings ask: nothing below a town zoom level, and one request
 * per block of [CELL] degrees around the screen, so small pans and the followed car do not ask again. Refreshed
 * every few minutes for the free charging points.
 */
class MapPlacesLoader(
    private val feed: PlacesFeed,
    private val settings: SettingsRepository,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun places(area: Flow<MapArea?>): Flow<List<MapPlace>> =
        combine(
            area.map { a -> a?.let(::block) }.distinctUntilChanged(),
            settings.settings.map { Triple(it.showCharging, it.showFuel, it.activeVehicle) }.distinctUntilChanged(),
        ) { block, (charging, fuel, vehicle) -> Shown(block, charging, fuel, vehicle) }
            .flatMapLatest { (block, charging, fuel, vehicle) ->
                if (block == null || !feed.available || !(charging || fuel)) {
                    flowOf(emptyList())
                } else {
                    flow {
                        while (true) {
                            try {
                                emit(
                                    feed.area(block.west, block.south, block.east, block.north).filter {
                                        (
                                            (it.kind == PlaceKind.CHARGING && charging) ||
                                                (it.kind == PlaceKind.FUEL && fuel)
                                        ) &&
                                            vehicle?.canUse(it) != false
                                    },
                                )
                            } catch (_: ServiceException) {
                                // Keep what is shown.
                            }
                            delay(REFRESH_MS)
                        }
                    }
                }
            }

    private data class Shown(val block: MapArea?, val charging: Boolean, val fuel: Boolean, val vehicle: Vehicle?)

    companion object {
        const val CELL = 0.05

        /** Below this zoom the map shows no places, and none are asked. */
        const val MIN_ZOOM = 12.0
        private const val REFRESH_MS = 3 * 60_000L

        /** The box to ask for: the screen grown to whole cells, or null when zoomed out too far. */
        fun block(a: MapArea): MapArea? {
            if (a.zoom < MIN_ZOOM) return null
            // Whole cells counted in integers, so the same block always gives the same box.
            val w = floor(a.west / CELL).toInt()
            val s = floor(a.south / CELL).toInt()
            val e = ceil(a.east / CELL).toInt()
            val n = ceil(a.north / CELL).toInt()
            if ((e - w) * (n - s) * CELL * CELL > MAX_AREA) return null
            return MapArea(w * CELL, s * CELL, e * CELL, n * CELL, 0.0)
        }

        /** As the server allows. */
        private const val MAX_AREA = 0.5
    }
}
