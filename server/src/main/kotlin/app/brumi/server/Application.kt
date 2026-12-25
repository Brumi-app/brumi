package app.brumi.server

import app.brumi.server.admin.adminRoutes
import app.brumi.server.limits.ConditionalLimitImporter
import app.brumi.server.limits.OfficialLimitImporter
import app.brumi.server.traffic.LiveTraffic
import app.brumi.server.traffic.TrafficTiles
import java.nio.file.Path
import app.brumi.server.places.PlacesAlongRequest
import app.brumi.server.places.PlacesImporter
import app.brumi.server.places.PlacesService
import app.brumi.server.reports.AlongItem
import app.brumi.server.reports.MemoryReportStore
import app.brumi.server.reports.NewReport
import app.brumi.server.reports.OsmCameraImporter
import app.brumi.server.reports.PostgresReportStore
import app.brumi.server.reports.ReportRefused
import app.brumi.server.reports.ReportService
import app.brumi.server.reports.ReportStore
import app.brumi.server.reports.SubtypeChange
import app.brumi.server.traffic.SegmentShapes
import app.brumi.server.traffic.SignsAlong
import app.brumi.server.traffic.NdwImporter
import app.brumi.server.traffic.TrafficService
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.plugins.compression.minimumSize
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.flywaydb.core.Flyway
import org.slf4j.LoggerFactory

/** Settings from environment variables; nothing secret lives in the repository. */
data class ServerConfig(
    val port: Int = 8080,
    val databaseUrl: String? = null,
    val databaseUser: String? = null,
    val databasePassword: String? = null,
    /** Key for hashing device ids. Must be set in production; changing it resets trust scores. */
    val deviceSecret: String = "dev-only-secret",
    /** Basic-auth password for /admin; the admin page is off when empty. */
    val adminPassword: String? = null,
    val importTraffic: Boolean = true,
    /** Fixed cameras and average speed checks from OpenStreetMap, daily. */
    val importCameras: Boolean = true,
    /** Time-dependent speed limits from OpenStreetMap, daily. */
    val importLimits: Boolean = true,
    /** Charging locations (NDW, every 5 minutes) and fuel stations (OpenStreetMap, daily). */
    val importPlaces: Boolean = true,
    /** Vector tiles (TileJSON) and label fonts; the app builds the map style per theme itself. */
    val tilesUrl: String = "https://tiles.openfreemap.org/planet",
    val glyphsUrl: String = "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
    val routingUrl: String = "https://valhalla1.openstreetmap.de",
    val searchUrl: String = "https://photon.komoot.io",
    /** GraphHopper for curvy routes (issue #4); null while there is none. */
    val curvyRoutingUrl: String? = null,
    /** The own Valhalla inside the machine, for matching road data; null without one. */
    val valhallaUrl: String? = null,
    /** Valhalla's live traffic file, written with NDW speeds; null to leave routing without traffic. */
    val trafficTar: String? = null,
    /** Where the server keeps files between restarts (matched RWS limits). */
    val dataDir: String? = null,
) {
    /** The app routes on the own Valhalla (not an outside one): live traffic written there is in its routes. */
    val ownRouting: Boolean get() = valhallaUrl != null && routingUrl.trimEnd('/').endsWith("/valhalla")

    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()) =
            ServerConfig(
                port = env["PORT"]?.toIntOrNull() ?: 8080,
                databaseUrl = env["DATABASE_URL"],
                databaseUser = env["DATABASE_USER"],
                databasePassword = env["DATABASE_PASSWORD"],
                deviceSecret = env["DEVICE_SECRET"] ?: "dev-only-secret",
                adminPassword = env["ADMIN_PASSWORD"]?.takeIf { it.isNotBlank() },
                importTraffic = env["IMPORT_TRAFFIC"] != "false",
                importCameras = env["IMPORT_CAMERAS"] != "false",
                importLimits = env["IMPORT_LIMITS"] != "false",
                importPlaces = env["IMPORT_PLACES"] != "false",
                tilesUrl = env["TILES_URL"] ?: "https://tiles.openfreemap.org/planet",
                glyphsUrl = env["GLYPHS_URL"] ?: "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
                routingUrl = env["ROUTING_URL"] ?: "https://valhalla1.openstreetmap.de",
                searchUrl = env["SEARCH_URL"] ?: "https://photon.komoot.io",
                curvyRoutingUrl = env["CURVY_ROUTING_URL"]?.takeIf { it.isNotBlank() },
                valhallaUrl = env["VALHALLA_URL"]?.takeIf { it.isNotBlank() },
                trafficTar = env["TRAFFIC_TAR"]?.takeIf { it.isNotBlank() },
                dataDir = env["DATA_DIR"]?.takeIf { it.isNotBlank() },
            )
    }
}

/** What the app needs to know about the services; lets us move tiles, routing or search without an update. */
@Serializable
data class AppConfig(
    val tilesUrl: String,
    val glyphsUrl: String,
    val routingUrl: String,
    val searchUrl: String,
    val curvyRoutingUrl: String? = null,
    val reportsEnabled: Boolean = true,
    val trafficEnabled: Boolean = true,
    val minAppVersion: Int = 1,
)

@Serializable
data class ErrorDto(val error: String)

@Serializable
data class AlongRequest(val polyline: String, val precision: Int = 6)

/** "Staat er nog" or "weg", about an incident from the road authority. */
@Serializable
data class EventVote(val id: String, val stillThere: Boolean)

@Serializable
data class AlongResponse(val items: List<AlongItem>)

private val log = LoggerFactory.getLogger("app.brumi.server")

fun main() {
    val config = ServerConfig.fromEnv()
    val store = config.databaseUrl?.let { postgresStore(config) } ?: MemoryReportStore().also {
        log.warn("DATABASE_URL not set: reports are kept in memory only")
    }
    if (config.deviceSecret == "dev-only-secret") log.warn("DEVICE_SECRET not set: using the development key")
    val shapes = SegmentShapes(config.routingUrl)
    val traffic = TrafficService(shapes = shapes)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    shapes.start(scope)
    if (config.importTraffic) NdwImporter(traffic).start(scope)
    if (config.importCameras) OsmCameraImporter(store).start(scope)
    val valhalla = config.valhallaUrl?.let(::Valhalla)
    if (valhalla != null && config.trafficTar != null && config.importTraffic) {
        val live = LiveTraffic(valhalla, TrafficTiles(Path.of(config.trafficTar)), traffic)
        // Only when the app routes there too; otherwise its routes do not hold these queues.
        if (config.ownRouting) traffic.routed = live::routed
        live.start(scope)
    }
    val official =
        if (valhalla != null && config.dataDir != null && config.importLimits) {
            OfficialLimitImporter(valhalla, Path.of(config.dataDir, "official-limits.json")).also { it.start(scope) }
        } else {
            null
        }
    val limits = ConditionalLimitImporter(official = { official?.table })
    if (config.importLimits) limits.start(scope)
    val places = PlacesService()
    if (config.importPlaces) PlacesImporter(places).start(scope)
    embeddedServer(Netty, port = config.port) {
        brumi(config, ReportService(store, config.deviceSecret), traffic, scope, limits, places)
    }.start(wait = true)
}

fun postgresStore(config: ServerConfig): ReportStore {
    val ds =
        HikariDataSource(
            HikariConfig().apply {
                jdbcUrl = config.databaseUrl
                username = config.databaseUser
                password = config.databasePassword
                maximumPoolSize = 8
            },
        )
    Flyway.configure().dataSource(ds).load().migrate()
    return PostgresReportStore(ds)
}

val BrumiJson =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

fun Application.brumi(
    config: ServerConfig,
    reports: ReportService,
    traffic: TrafficService,
    scope: CoroutineScope? = null,
    limits: ConditionalLimitImporter = ConditionalLimitImporter(),
    places: PlacesService = PlacesService(),
) {
    install(ContentNegotiation) { json(BrumiJson) }
    // Saves mobile data, above all on the daily limit table.
    install(Compression) {
        gzip { minimumSize(1024) }
    }
    install(StatusPages) {
        exception<ReportRefused> { call, e -> call.respond(HttpStatusCode.fromValue(e.status), ErrorDto(e.message ?: "")) }
        exception<IllegalArgumentException> { call, e -> call.respond(HttpStatusCode.BadRequest, ErrorDto(e.message ?: "Ongeldig verzoek")) }
        exception<io.ktor.server.plugins.BadRequestException> { call, _ -> call.respond(HttpStatusCode.BadRequest, ErrorDto("Ongeldig verzoek")) }
    }
    scope?.launch(Dispatchers.IO) {
        while (isActive) {
            runCatching { reports.purge() }.onFailure { log.warn("Purge failed", it) }
            delay(10 * 60_000L)
        }
    }

    routing {
        get("/health") { call.respondText("ok") }

        // The same table for everyone: no route goes to the server for this.
        get("/v1/limits/conditional") {
            call.response.header("Cache-Control", "public, max-age=21600")
            call.respond(limits.table)
        }

        get("/v1/config") {
            call.respond(AppConfig(config.tilesUrl, config.glyphsUrl, config.routingUrl, config.searchUrl, config.curvyRoutingUrl))
        }

        route("/v1/reports") {
            get {
                val box = BBox.parse(call.request.queryParameters["bbox"]) ?: throw IllegalArgumentException("bbox ontbreekt")
                require((box.maxLon - box.minLon) * (box.maxLat - box.minLat) <= MAX_AREA) { "Gebied te groot" }
                call.response.header("Cache-Control", "no-store")
                call.respond(reports.area(box))
            }
            post {
                val body = call.receive<NewReport>()
                call.respond(HttpStatusCode.Created, reports.create(call.request.headers[DEVICE_HEADER], body))
            }
            post("/along") {
                val body = call.receive<AlongRequest>()
                call.respond(AlongResponse(reports.along(RouteLine.decode(body.polyline, body.precision))))
            }
            post("/{id}/confirm") {
                call.respond(reports.vote(call.parameters["id"]!!, call.request.headers[DEVICE_HEADER], confirm = true))
            }
            post("/{id}/deny") {
                call.respond(reports.vote(call.parameters["id"]!!, call.request.headers[DEVICE_HEADER], confirm = false))
            }
            post("/{id}/subtype") {
                val body = call.receive<SubtypeChange>()
                call.respond(reports.setSubtype(call.parameters["id"]!!, call.request.headers[DEVICE_HEADER], body.subtype))
            }
            delete("/{id}") {
                reports.withdraw(call.parameters["id"]!!, call.request.headers[DEVICE_HEADER])
                call.respond(HttpStatusCode.NoContent)
            }
        }

        route("/v1/traffic") {
            post("/along") {
                val body = call.receive<AlongRequest>()
                call.respond(traffic.along(RouteLine.decode(body.polyline, body.precision)))
            }
            // The matrix signs on the stretch just ahead, every minute; the rest of the traffic comes less often.
            post("/signs") {
                val body = call.receive<AlongRequest>()
                call.respond(SignsAlong(traffic.signs(RouteLine.decode(body.polyline, body.precision))))
            }
            // An incident just passed: still there or gone.
            post("/events/vote") {
                val body = call.receive<EventVote>()
                val device = reports.voter(call.request.headers[DEVICE_HEADER])
                if (!traffic.vote(body.id, device, body.stillThere)) throw ReportRefused(404, "Melding niet meer actief")
                call.respond(HttpStatusCode.NoContent)
            }
            get("/area") {
                val box = BBox.parse(call.request.queryParameters["bbox"]) ?: throw IllegalArgumentException("bbox ontbreekt")
                require((box.maxLon - box.minLon) * (box.maxLat - box.minLat) <= MAX_AREA) { "Gebied te groot" }
                call.respondText(traffic.area(box, call.request.queryParameters["flow"] == "1"), ContentType.Application.Json)
            }
            // Closures and roadworks: only the box is asked, nothing about the trip.
            get("/closures") {
                val box = BBox.parse(call.request.queryParameters["bbox"]) ?: throw IllegalArgumentException("bbox ontbreekt")
                require((box.maxLon - box.minLon) * (box.maxLat - box.minLat) <= MAX_AREA) { "Gebied te groot" }
                call.respond(traffic.closures(box, jams = call.request.queryParameters["jams"] == "1"))
            }
        }

        // Charging locations and fuel stations on screen. Only the box is asked: nothing about the trip.
        get("/v1/places") {
            val box = BBox.parse(call.request.queryParameters["bbox"]) ?: throw IllegalArgumentException("bbox ontbreekt")
            require((box.maxLon - box.minLon) * (box.maxLat - box.minLat) <= PlacesService.MAX_AREA) { "Gebied te groot" }
            call.respond(places.area(box))
        }
        // Charging or fuel stops along a planned route: the route is used for this answer and not stored.
        post("/v1/places/along") {
            val body = call.receive<PlacesAlongRequest>()
            require(body.corridorMeters in 0.0..10_000.0) { "Gang te breed" }
            val line = RouteLine.decode(body.polyline, body.precision)
            call.respond(places.along(line, body.kind, body.fromMeters, body.toMeters, body.corridorMeters))
        }

        adminRoutes(config, reports, traffic)
    }
}

const val DEVICE_HEADER = "X-Brumi-Device"

/** Largest box (in square degrees) a client can ask for: roughly the Netherlands. */
const val MAX_AREA = 12.0
