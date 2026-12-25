package app.brumi.server.traffic

import app.brumi.server.BBox
import app.brumi.server.LatLon
import app.brumi.server.RouteLine
import app.brumi.server.headingDifference
import app.brumi.server.reports.ReportRefused
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.slf4j.LoggerFactory
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

@Serializable
data class TrafficEvent(
    val id: String,
    val type: String,
    val description: String,
    val alongMeters: Double,
    val lengthMeters: Double,
    val lat: Double,
    val lon: Double,
    /** Until when NDW expects it (epoch ms), when it says so. */
    val end: Long? = null,
    /** Drivers can say it is gone (`/v1/traffic/events/vote`). */
    val votable: Boolean = false,
)

/** A closure or roadworks in an area, shown on the map whether or not a route passes it. */
@Serializable
data class RoadClosureDto(
    val id: String,
    val type: String,
    val description: String,
    val lat: Double,
    val lon: Double,
    val end: Long? = null,
    val start: Long? = null,
    /** Length of the stretch along the road; null for a single point. */
    val lengthMeters: Int? = null,
)

@Serializable
data class LaneAspect(val aspect: String, val speed: Int? = null, val flashing: Boolean = false)

/** All signs above the carriageway at one gantry, left lane first. */
@Serializable
data class MatrixPortal(val alongMeters: Double, val lat: Double, val lon: Double, val road: String, val lanes: List<LaneAspect>)

@Serializable
data class SignsAlong(val matrixSigns: List<MatrixPortal>)

@Serializable
data class JamStretch(
    val startAlongMeters: Double,
    val endAlongMeters: Double,
    val speedKmh: Int,
    /** "druk" or "file". */
    val level: String,
    val delaySeconds: Int,
    /**
     * The queue is in the live traffic of the routing server: a route planned there already takes its time,
     * so its delay is not added again.
     */
    val routed: Boolean = false,
)

@Serializable
data class TrafficAlong(
    val events: List<TrafficEvent>,
    val matrixSigns: List<MatrixPortal>,
    val jams: List<JamStretch>,
    val delaySeconds: Int,
    val updatedAt: Long,
)

/** Everything known about the traffic right now. */
data class TrafficSnapshot(
    val situations: List<Situation> = emptyList(),
    val signs: List<MsiSign> = emptyList(),
    val displays: Map<String, MsiDisplay> = emptyMap(),
    val sites: Map<String, MeasurementSite> = emptyMap(),
    val speeds: Map<String, Double> = emptyMap(),
    /** Each motorway site to the next one downstream (see [FlowLinks]). */
    val links: Map<String, String> = emptyMap(),
    val updatedAt: Long = 0,
)

/**
 * Live traffic for the Netherlands from NDW open data: incidents, roadworks and closures, matrix signs and
 * measured speeds (for queues). Belgium, Luxembourg and Germany follow with their own feeds.
 */
class TrafficService(
    private val shapes: SegmentShapes = SegmentShapes(null),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val state = AtomicReference(TrafficSnapshot())
    val snapshot: TrafficSnapshot get() = state.get()

    private val votes = EventVotes(clock)

    /** The situations to show: without those that drivers passed and did not find. */
    private fun shown(s: TrafficSnapshot): List<Situation> = s.situations.filterNot(votes::gone)

    /** A driver passed [id] and did or did not see it. False when there is no such (votable) situation now. */
    fun vote(
        id: String,
        device: String,
        stillThere: Boolean,
    ): Boolean {
        val s = snapshot.situations
        if (s.none { it.id == id && it.votable }) return false
        if (votes.tooMany(device)) throw ReportRefused(429, "Even geduld: je hebt al veel gemeld")
        votes.vote(id, device, stillThere)
        return true
    }

    /** Whether a measurement site's speed is in the routing server's live traffic (see [LiveTraffic]). */
    var routed: (site: String) -> Boolean = { false }

    fun update(change: (TrafficSnapshot) -> TrafficSnapshot) {
        val s = state.updateAndGet { change(it).copy(updatedAt = clock()) }
        votes.keepOnly(s.situations.mapTo(HashSet()) { it.id })
    }

    fun along(route: RouteLine): TrafficAlong {
        val s = snapshot
        // Only what lies near the route is worth measuring against its every segment.
        val box = route.bbox.grow(CORRIDOR)
        val events =
            shown(s).mapNotNull { sit ->
                if (sit.line.first() !in box || sit.line.last() !in box) return@mapNotNull null
                val first = route.project(sit.line.first())
                val last = route.project(sit.line.last())
                val onRoute = first.offset < CORRIDOR && (sit.line.size == 1 || last.offset < CORRIDOR)
                // A single point lies on one carriageway; the other one is often within the corridor as well.
                val sameWay =
                    if (sit.line.size == 1) {
                        sit.heading == null || headingDifference(sit.heading, first.bearing) < 90
                    } else {
                        last.along >= first.along
                    }
                if (!onRoute || !sameWay) return@mapNotNull null
                val p = sit.line.first()
                TrafficEvent(
                    sit.id,
                    sit.type,
                    sit.description,
                    first.along,
                    (last.along - first.along).coerceAtLeast(0.0),
                    p.lat,
                    p.lon,
                    sit.end,
                    sit.votable,
                )
            }.sortedBy { it.alongMeters }

        val portals = signs(route, s)
        val measured = jams(route, s)
        // NDW's own jam reports ("file") count where no measurement site shows the queue already.
        val reported =
            events
                .filter { it.type == "file" && it.lengthMeters > 0 }
                .filter { e -> measured.none { it.startAlongMeters < e.alongMeters + e.lengthMeters && e.alongMeters < it.endAlongMeters } }
                .map { e -> stretch(e.alongMeters, e.alongMeters + e.lengthMeters, REPORTED_JAM_KMH) }
        val jams = (measured + reported).sortedBy { it.startAlongMeters }
        return TrafficAlong(events, portals, jams, jams.sumOf { it.delaySeconds }, s.updatedAt)
    }

    /** Only the matrix signs along [route]: a light question, asked every minute for the stretch just ahead. */
    fun signs(route: RouteLine): List<MatrixPortal> = signs(route, snapshot)

    private fun signs(
        route: RouteLine,
        s: TrafficSnapshot,
    ): List<MatrixPortal> {
        val box = route.bbox.grow(SIGN_CORRIDOR)
        return s.signs
            .asSequence()
            .mapNotNull { sign ->
                if (sign.position !in box) return@mapNotNull null
                val p = route.project(sign.position)
                if (p.offset > SIGN_CORRIDOR || headingDifference(p.bearing, sign.bearing) > 45) null else Triple(sign, p.along, p.offset)
            }.groupBy { (sign, _, _) -> Triple(sign.road, sign.carriageway, sign.km) }
            .values
            .toList()
            .let(::ownCarriageway)
            .mapNotNull { group ->
                val key = group.first().first
                val lanes =
                    group
                        .sortedBy { it.first.lane }
                        .map { (sign, _, _) -> s.displays[sign.id]?.let { LaneAspect(it.aspect, it.speed, it.flashing) } ?: LaneAspect("blank") }
                // Only gantries that ask something of the driver: a limit, a closed lane or "move over".
                if (lanes.none { it.aspect == "speedlimit" || it.aspect.startsWith("lane_closed") }) return@mapNotNull null
                val at = group.first().first.position
                MatrixPortal(group.minOf { it.second }, at.lat, at.lon, key.road, lanes)
            }.sortedBy { it.alongMeters }
    }

    /** Slow measurement sites on the route, joined into stretches. */
    private fun jams(route: RouteLine, s: TrafficSnapshot): List<JamStretch> {
        val box = route.bbox.grow(CORRIDOR)
        val slow =
            s.speeds
                .mapNotNull { (id, speed) ->
                    val site = s.sites[id] ?: return@mapNotNull null
                    if (site.road?.startsWith("A") != true || speed >= BUSY_KMH || site.position !in box) return@mapNotNull null
                    val p = route.project(site.position)
                    val sameWay = site.heading == null || headingDifference(site.heading, p.bearing) < 70
                    if (p.offset > CORRIDOR || !sameWay) null else Triple(p.along, speed, id)
                }.sortedBy { it.first }
        val out = mutableListOf<JamStretch>()
        var start = 0
        while (start < slow.size) {
            var end = start
            while (end + 1 < slow.size && slow[end + 1].first - slow[end].first < JOIN_METERS) end++
            val part = slow.subList(start, end + 1)
            val from = part.first().first - SITE_REACH
            val to = part.last().first + SITE_REACH
            out += stretch(from.coerceAtLeast(0.0), to, part.map { it.second }.average())
                .copy(routed = part.all { routed(it.third) })
            start = end + 1
        }
        return out
    }

    private fun stretch(from: Double, to: Double, speed: Double): JamStretch {
        val length = to - from
        val delay = (length / (speed.coerceAtLeast(5.0) / 3.6) - length / (FREE_FLOW_KMH / 3.6)).coerceAtLeast(0.0)
        return JamStretch(from, to, speed.toInt(), if (speed < JAM_KMH) "file" else "druk", delay.toInt())
    }

    /** Closures and roadworks that start in [box]: at the start of their stretch, with their end when known. */
    /** [jams]: jams and accidents as well (apps from 0.2.4 on ask "jams=1"; older ones would show them as text). */
    fun closures(box: BBox, jams: Boolean = false): List<RoadClosureDto> =
        shown(snapshot)
            .filter { (it.type in CLOSURE_TYPES || (jams && it.type in JAM_TYPES)) && it.line.first() in box }
            .map {
                RoadClosureDto(
                    it.id,
                    it.type,
                    it.description,
                    it.line.first().lat,
                    it.line.first().lon,
                    it.end,
                    it.start,
                    it.line.zipWithNext { a, b -> a.distanceTo(b) }.sum().toInt().takeIf { m -> m > 0 },
                )
            }

    /** GeoJSON for the traffic layer on the map: situations as lines, slow sites as points. */
    /** [withFlow]: the client draws slow road as lines ("flow=1"); older apps get dots only. */
    fun area(
        box: BBox,
        withFlow: Boolean = false,
    ): String {
        val s = snapshot
        val features = mutableListOf<kotlinx.serialization.json.JsonObject>()
        shown(s).filter { sit -> sit.line.any { it in box } }.forEach { sit ->
            features +=
                feature(
                    if (sit.line.size > 1) "LineString" else "Point",
                    sit.line,
                    mapOf("type" to sit.type, "level" to if (sit.type == "file") "file" else "melding", "text" to sit.description),
                )
        }
        if (withFlow) {
            flow(s, box.grow(SITE_REACH * 4)).forEach { features += it }
        } else {
            s.speeds.forEach { (id, speed) ->
                val site = s.sites[id] ?: return@forEach
                if (site.road?.startsWith("A") == true && speed < BUSY_KMH && site.position in box) {
                    features += feature("Point", listOf(site.position), mapOf("level" to level(speed)))
                }
            }
        }
        return buildJsonObject {
            put("type", "FeatureCollection")
            put("features", JsonArray(features))
        }.toString()
    }

    /**
     * Slow stretches as coloured road ("flow"): each slow site with the road to the next site, yellow when busy
     * and red in a jam. Joined stretches get one label with their delay ("+6 min") in the middle.
     */
    private fun flow(
        s: TrafficSnapshot,
        box: BBox,
    ): List<kotlinx.serialization.json.JsonObject> {
        fun slow(id: String): Double? {
            val site = s.sites[id] ?: return null
            val speed = s.speeds[id] ?: return null
            return speed.takeIf { site.road?.startsWith("A") == true && it < BUSY_KMH }
        }
        val previous = HashMap<String, String>().also { m -> s.links.forEach { (a, b) -> m[b] = a } }
        val out = mutableListOf<kotlinx.serialization.json.JsonObject>()
        val starts =
            s.speeds.keys.filter { id ->
                slow(id) != null && s.sites[id]?.position?.let { it in box } == true &&
                    previous[id]?.let { slow(it) } == null
            }
        for (start in starts) {
            var id: String? = start
            var delaySeconds = 0.0
            var worst = Double.MAX_VALUE
            val chain = mutableListOf<LatLon>()
            var guard = 0
            while (id != null && guard++ < MAX_CHAIN) {
                val speed = slow(id) ?: break
                val site = s.sites.getValue(id)
                worst = minOf(worst, speed)
                val nextId = s.links[id]
                val next = nextId?.let { s.sites[it] }
                if (next == null) {
                    out += feature("Point", listOf(site.position), mapOf("level" to level(speed)))
                    chain += site.position
                    break
                }
                val line = shapes.shape(site, next)
                if (line == null) {
                    // Road shape not known yet: a dot, never a straight line across the map.
                    out += feature("Point", listOf(site.position), mapOf("level" to level(speed)))
                }
                val nextSpeed = s.speeds[next.id] ?: speed
                val v = (speed + nextSpeed) / 2
                val length = site.position.distanceTo(next.position)
                delaySeconds += (length / (v.coerceAtLeast(5.0) / 3.6) - length / (FREE_FLOW_KMH / 3.6)).coerceAtLeast(0.0)
                if (line != null) out += feature("LineString", line, mapOf("level" to level(v), "flow" to "1"))
                chain += line ?: listOf(site.position)
                id = nextId.takeIf { slow(it) != null }
            }
            val minutes = (delaySeconds / 60).toInt()
            if (minutes >= 1 && chain.isNotEmpty()) {
                out +=
                    feature(
                        "Point",
                        listOf(chain[chain.size / 2]),
                        mapOf("level" to level(worst), "delay" to "+$minutes min"),
                    )
            }
        }
        return out
    }

    private fun level(speed: Double) = if (speed < JAM_KMH) "file" else "druk"

    /**
     * Gantries side by side over parallel carriageways (main road and parallel road, or a connector) are all
     * near the route: of gantries within [PORTAL_SAME_PLACE] of each other only the one closest to the route
     * stays, the one above the road the driver is on.
     */
    private fun ownCarriageway(groups: List<List<Triple<MsiSign, Double, Double>>>): List<List<Triple<MsiSign, Double, Double>>> {
        fun along(g: List<Triple<MsiSign, Double, Double>>) = g.minOf { it.second }

        fun offset(g: List<Triple<MsiSign, Double, Double>>) = g.minOf { it.third }
        return groups.filterIndexed { i, g ->
            groups.withIndex().none { (j, o) ->
                j != i && kotlin.math.abs(along(o) - along(g)) < PORTAL_SAME_PLACE &&
                    (offset(o) < offset(g) || (offset(o) == offset(g) && j < i))
            }
        }
    }

    private fun feature(type: String, points: List<LatLon>, props: Map<String, String>) =
        buildJsonObject {
            put("type", "Feature")
            putJsonObject("properties") { props.forEach { (k, v) -> put(k, v) } }
            putJsonObject("geometry") {
                put("type", type)
                fun pos(p: LatLon) =
                    buildJsonArray {
                        add(JsonPrimitive(p.lon))
                        add(JsonPrimitive(p.lat))
                    }
                put("coordinates", if (type == "Point") pos(points.first()) else buildJsonArray { points.forEach { add(pos(it)) } })
            }
        }

    companion object {
        const val CORRIDOR = 40.0

        /**
         * Signs hang above their road, so the nearest lane's lies within a few metres of the route (median 0.4 m,
         * 95% within 5.3 m over nine long routes). Further off they belong to a motorway beside the street.
         */
        const val SIGN_CORRIDOR = 12.0
        private const val PORTAL_SAME_PLACE = 80.0
        const val BUSY_KMH = 70.0
        const val JAM_KMH = 35.0

        /** Assumed speed in a jam NDW reports without a measurement on the route. */
        const val REPORTED_JAM_KMH = 25.0
        const val FREE_FLOW_KMH = 100.0
        private const val MAX_CHAIN = 200
        const val JOIN_METERS = 1_500.0

        /** Half the usual distance between loop detectors on a motorway. */
        const val SITE_REACH = 250.0
    }
}

/** Fetches the NDW feeds on a schedule and feeds them into the [TrafficService]. */
class NdwImporter(
    private val traffic: TrafficService,
    private val baseUrl: String = "https://opendata.ndw.nu",
) {
    private val log = LoggerFactory.getLogger(NdwImporter::class.java)
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).followRedirects(HttpClient.Redirect.NORMAL).build()

    private fun open(file: String): InputStream {
        val request =
            HttpRequest
                .newBuilder(URI("$baseUrl/$file"))
                .header("User-Agent", "Brumi/0.1 (navigation server)")
                .timeout(Duration.ofMinutes(5))
                .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofInputStream())
        if (response.statusCode() != 200) throw IllegalStateException("NDW $file: ${response.statusCode()}")
        val body = response.body().buffered()
        return if (file.endsWith(".gz")) GZIPInputStream(body, 1 shl 16) else body
    }

    @Volatile private var lastSpeeds: Map<String, Double> = emptyMap()

    fun refreshLive() {
        val now = System.currentTimeMillis()
        val situations = open("actueel_beeld.xml.gz").use { Ndw.situations(it, now) }
        val displays = open("Matrixsignaalinformatie.xml.gz").use { Ndw.msiDisplays(it) }
        val measured = open("trafficspeed.xml.gz").use { Ndw.speeds(it) }
        // Slow only when slow two minutes running: one odd minute (a lorry alone on the loop) shows nothing.
        val before = lastSpeeds
        val speeds = measured.mapValues { (id, v) -> maxOf(v, before[id] ?: v) }
        lastSpeeds = measured
        traffic.update { it.copy(situations = situations, displays = displays, speeds = speeds) }
        log.info("NDW live: {} situations, {} signs shown, {} speeds", situations.size, displays.size, speeds.size)
    }

    fun refreshStatic() {
        val sites = open("measurement_current.xml.gz").use { Ndw.sites(it) }
        var shp: ByteArray? = null
        var dbf: ByteArray? = null
        ZipInputStream(open("ndw_msi_shapefiles_latest.zip")).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                when {
                    entry.name.endsWith(".shp") -> shp = zip.readBytes()
                    entry.name.endsWith(".dbf") -> dbf = zip.readBytes()
                }
            }
        }
        val signs = if (shp != null && dbf != null) Ndw.msiSigns(shp!!, dbf!!) else emptyList()
        val links = FlowLinks.build(sites)
        traffic.update { it.copy(sites = sites, signs = signs, links = links) }
        log.info("NDW static: {} measurement sites, {} matrix signs", sites.size, signs.size)
    }

    /** Live feeds every minute, the site tables once a day. */
    fun start(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                runCatching { refreshStatic() }.onFailure { log.warn("NDW static import failed", it) }
                delay(Duration.ofHours(24).toMillis())
            }
        }
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                runCatching { refreshLive() }.onFailure { log.warn("NDW live import failed", it) }
                delay(60_000)
            }
        }
    }
}

/** Situation types that are always on the map: closed roads and roadworks. */
private val CLOSURE_TYPES = setOf("dicht", "werk")
private val JAM_TYPES = setOf("file", "ongeluk")
