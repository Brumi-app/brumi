package app.brumi.core.data.road

import app.brumi.core.data.network.JsonHttp
import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.routing.Polyline
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.JamStretch
import app.brumi.core.model.MatrixAspect
import app.brumi.core.model.MatrixPortal
import app.brumi.core.model.ReportType
import app.brumi.core.model.RoadClosure
import app.brumi.core.model.RoadReport
import app.brumi.core.model.Route
import app.brumi.core.model.RouteReport
import app.brumi.core.model.TrafficAlong
import app.brumi.core.model.TrafficEvent
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.Locale

/** Reports from drivers: send, confirm, deny, take back, and what lies along the route. */
interface RoadReports {
    /** False when the app has no Brumi server configured. */
    val available: Boolean

    suspend fun report(type: ReportType, subtype: String?, at: GeoPoint, heading: Double?): RoadReport

    suspend fun confirm(id: String, stillThere: Boolean)

    suspend fun withdraw(id: String)

    /** Sets the subtype right after reporting ("Mobiel"). */
    suspend fun setSubtype(id: String, subtype: String?)

    suspend fun along(route: Route): List<RouteReport>
}

/** Live traffic along the route: incidents, matrix signs and jams. */
interface TrafficFeed {
    val available: Boolean

    suspend fun along(route: Route): TrafficAlong

    /** Only the matrix signs along [line], for the stretch just ahead; a much lighter question than [along]. */
    suspend fun signs(line: List<GeoPoint>): List<MatrixPortal> = emptyList()

    /** GeoJSON for the traffic layer in the box (west, south, east, north). */
    suspend fun area(west: Double, south: Double, east: Double, north: Double): String

    /** Closures and roadworks in the box (west, south, east, north). */
    suspend fun closures(west: Double, south: Double, east: Double, north: Double): List<RoadClosure> = emptyList()

    /** Tells whether the incident [id] ([TrafficEvent.votable]) was still there when passing it. */
    suspend fun vote(id: String, stillThere: Boolean) = Unit
}

/**
 * Client for reports on the Brumi server (see `server/`). Only coordinates are sent; reports and votes carry the
 * random install id from [SettingsRepository.deviceId] so the server can stop abuse. Routes are sent to look up
 * what lies along them and are not stored.
 */
class BrumiReports(
    baseUrl: String,
    private val http: JsonHttp,
    private val settings: SettingsRepository,
) : RoadReports {
    private val base = baseUrl.trimEnd('/')
    override val available: Boolean = base.isNotEmpty()

    private fun check() {
        if (!available) throw ServiceException("Geen Brumi-server ingesteld")
    }

    private suspend fun device() = mapOf(BrumiServer.DEVICE_HEADER to settings.deviceId())

    override suspend fun report(type: ReportType, subtype: String?, at: GeoPoint, heading: Double?): RoadReport {
        check()
        val body =
            buildJsonObject {
                put("type", type.key)
                subtype?.let { put("subtype", it) }
                put("lat", at.lat)
                put("lon", at.lon)
                heading?.let { put("heading", it) }
            }
        return BrumiServer.parseReport(http.post("$base/v1/reports", body.toString(), device()).jsonObject)
            ?: throw ServiceException("Onverwacht antwoord van de server")
    }

    override suspend fun confirm(id: String, stillThere: Boolean) {
        check()
        http.post("$base/v1/reports/$id/${if (stillThere) "confirm" else "deny"}", "", device())
    }

    override suspend fun withdraw(id: String) {
        check()
        http.delete("$base/v1/reports/$id", device())
    }

    override suspend fun setSubtype(id: String, subtype: String?) {
        check()
        val body = buildJsonObject { subtype?.let { put("subtype", it) } }
        http.post("$base/v1/reports/$id/subtype", body.toString(), device())
    }

    override suspend fun along(route: Route): List<RouteReport> {
        check()
        val items =
            http
                .post("$base/v1/reports/along", BrumiServer.polylineBody(route), compress = true)
                .jsonObject["items"]
                ?.jsonArray
                .orEmpty()
        return items.mapNotNull { item ->
            val o = item.jsonObject
            val report = o["report"]?.jsonObject?.let(BrumiServer::parseReport) ?: return@mapNotNull null
            RouteReport(
                report,
                o["alongMeters"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null,
                o["endAlongMeters"]?.jsonPrimitive?.doubleOrNull,
            )
        }
    }
}

/** Client for live traffic on the Brumi server (NDW data). */
class BrumiTraffic(
    baseUrl: String,
    private val http: JsonHttp,
    private val settings: SettingsRepository,
) : TrafficFeed {
    private val base = baseUrl.trimEnd('/')
    override val available: Boolean = base.isNotEmpty()

    override suspend fun along(route: Route): TrafficAlong {
        if (!available) throw ServiceException("Geen Brumi-server ingesteld")
        val body = BrumiServer.polylineBody(route)
        return BrumiServer.parseTraffic(http.post("$base/v1/traffic/along", body, compress = true))
    }

    override suspend fun signs(line: List<GeoPoint>): List<MatrixPortal> {
        if (!available) throw ServiceException("Geen Brumi-server ingesteld")
        val body = BrumiServer.polylineBody(line)
        return BrumiServer.parseTraffic(http.post("$base/v1/traffic/signs", body, compress = true)).portals
    }

    override suspend fun area(west: Double, south: Double, east: Double, north: Double): String {
        if (!available) throw ServiceException("Geen Brumi-server ingesteld")
        val box = listOf(west, south, east, north).joinToString(",") { "%.5f".format(Locale.ROOT, it) }
        return http.get("$base/v1/traffic/area?bbox=$box&flow=1").toString()
    }

    override suspend fun closures(west: Double, south: Double, east: Double, north: Double): List<RoadClosure> {
        if (!available) throw ServiceException("Geen Brumi-server ingesteld")
        val box = listOf(west, south, east, north).joinToString(",") { "%.5f".format(Locale.ROOT, it) }
        return BrumiServer.parseClosures(http.get("$base/v1/traffic/closures?bbox=$box&jams=1"))
    }

    override suspend fun vote(id: String, stillThere: Boolean) {
        if (!available) throw ServiceException("Geen Brumi-server ingesteld")
        val body =
            buildJsonObject {
                put("id", id)
                put("stillThere", stillThere)
            }
        val device = mapOf(BrumiServer.DEVICE_HEADER to settings.deviceId())
        http.post("$base/v1/traffic/events/vote", body.toString(), device)
    }
}

/** Shared parsing and encoding for the Brumi server API. */
object BrumiServer {
    const val DEVICE_HEADER = "X-Brumi-Device"

    fun polylineBody(route: Route): String = polylineBody(route.points)

    fun polylineBody(line: List<GeoPoint>): String =
        buildJsonObject {
            put("polyline", Polyline.encode(line))
            put("precision", 6)
        }.toString()

    private fun JsonObject.double(key: String) = this[key]?.jsonPrimitive?.doubleOrNull

    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.takeIf { it.isString }?.content

    fun parseReport(o: JsonObject): RoadReport? {
        val type = o.string("type")?.let(ReportType::fromKey) ?: return null
        return RoadReport(
            id = o.string("id") ?: return null,
            type = type,
            subtype = o.string("subtype"),
            point = GeoPoint(o.double("lat") ?: return null, o.double("lon") ?: return null),
            heading = o.double("heading"),
            confirmations = o["confirmations"]?.jsonPrimitive?.intOrNull ?: 0,
            source = o.string("source") ?: "user",
            limitKmh = o["limitKmh"]?.jsonPrimitive?.intOrNull,
            end = o.double("endLat")?.let { lat -> o.double("endLon")?.let { lon -> GeoPoint(lat, lon) } },
        )
    }

    fun parseClosures(json: JsonElement): List<RoadClosure> =
        json.jsonArray.mapNotNull { e ->
            val x = e.jsonObject
            RoadClosure(
                id = x.string("id") ?: return@mapNotNull null,
                type = x.string("type")?.let(ReportType::fromKey) ?: return@mapNotNull null,
                description = x.string("description").orEmpty(),
                point = GeoPoint(x.double("lat") ?: return@mapNotNull null, x.double("lon") ?: return@mapNotNull null),
                until = x["end"]?.jsonPrimitive?.longOrNull,
                since = x["start"]?.jsonPrimitive?.longOrNull,
                lengthMeters = x["lengthMeters"]?.jsonPrimitive?.intOrNull,
            )
        }

    fun parseTraffic(json: JsonElement): TrafficAlong {
        val o = json.jsonObject
        val events =
            o["events"]?.jsonArray.orEmpty().mapNotNull { e ->
                val x = e.jsonObject
                TrafficEvent(
                    id = x.string("id") ?: return@mapNotNull null,
                    type = x.string("type")?.let(ReportType::fromKey) ?: return@mapNotNull null,
                    description = x.string("description").orEmpty(),
                    alongMeters = x.double("alongMeters") ?: return@mapNotNull null,
                    lengthMeters = x.double("lengthMeters") ?: 0.0,
                    point = GeoPoint(x.double("lat") ?: 0.0, x.double("lon") ?: 0.0),
                    until = x["end"]?.jsonPrimitive?.longOrNull,
                    votable = x["votable"]?.jsonPrimitive?.content == "true",
                )
            }
        val portals =
            o["matrixSigns"]?.jsonArray.orEmpty().mapNotNull { e ->
                val x = e.jsonObject
                MatrixPortal(
                    alongMeters = x.double("alongMeters") ?: return@mapNotNull null,
                    point = GeoPoint(x.double("lat") ?: 0.0, x.double("lon") ?: 0.0),
                    road = x.string("road").orEmpty(),
                    aspects = x["lanes"]?.jsonArray.orEmpty().map { aspect(it.jsonObject) },
                )
            }
        val jams =
            o["jams"]?.jsonArray.orEmpty().mapNotNull { e ->
                val x = e.jsonObject
                JamStretch(
                    startAlongMeters = x.double("startAlongMeters") ?: return@mapNotNull null,
                    endAlongMeters = x.double("endAlongMeters") ?: return@mapNotNull null,
                    speedKmh = x["speedKmh"]?.jsonPrimitive?.intOrNull ?: 0,
                    jam = x.string("level") == "file",
                    delaySeconds = x["delaySeconds"]?.jsonPrimitive?.intOrNull ?: 0,
                    routed = x["routed"]?.jsonPrimitive?.content == "true",
                )
            }
        return TrafficAlong(events, portals, jams)
    }

    /** NDW sign aspects to the ones the themes draw. */
    fun aspect(o: JsonObject): MatrixAspect {
        val flashing = o["flashing"]?.jsonPrimitive?.content == "true"
        return when (val a = o.string("aspect")) {
            "speedlimit" ->
                o["speed"]?.jsonPrimitive?.intOrNull?.let {
                    MatrixAspect.SpeedLimit(it, flashing, redRing = o["redRing"]?.jsonPrimitive?.content == "true")
                }
                    ?: MatrixAspect.Blank
            "lane_closed" -> MatrixAspect.LaneClosed
            "restriction_end" -> MatrixAspect.EndOfRestrictions
            else ->
                when {
                    a == null -> MatrixAspect.Blank
                    a.endsWith("merge_left") -> MatrixAspect.MoveLeft
                    a.endsWith("merge_right") -> MatrixAspect.MoveRight
                    else -> MatrixAspect.Blank
                }
        }
    }
}
