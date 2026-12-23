package app.brumi.server.limits

import app.brumi.server.BrumiJson
import app.brumi.server.LatLon
import app.brumi.server.Valhalla
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import java.io.DataInputStream
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipFile
import kotlin.math.hypot

/**
 * One stretch of road from Rijkswaterstaat's road feature database (WKD, "Maximum snelheden"): the limit on
 * part of an NWB road section, as RD coordinates, with the driving direction it holds for.
 */
data class RwsSection(
    /** Empty when RWS itself is not sure of the limit. */
    val rules: List<TimedLimit>,
    /** "B" both ways, "H" along the drawn line, "T" against it. */
    val direction: String,
    val points: List<LatLon>,
    val meters: Double,
)

/**
 * The official speed limits of the Netherlands (Rijkswaterstaat, WKD, monthly, CC0) for state and provincial
 * roads, matched to the OSM ways Valhalla uses. They go into the same table as OSM's time-dependent limits,
 * as rules for the whole day; where RWS knows a way, its rules replace OSM's.
 *
 * A limit with a time window in RWS ("100 from 6 to 19, 130 otherwise") becomes two rules: the window first,
 * then the rest of the day.
 *
 * RWS gives its own certainty with every limit (`BETRWBHEID`). Where that is not 100% the value is a filled-in one:
 * often a flat 100 in the middle of a motorway with 120 or 130 at night. Those are left to OSM.
 */
object OfficialLimits {
    private val log = LoggerFactory.getLogger(OfficialLimits::class.java)
    private const val ALL_DAYS = 0b1111111
    private const val DAY = 24 * 60
    private val KEEP = setOf("R", "P")

    /** Rules from one WKD record, or null when it has no usable limit ("NVT", "NOA", empty). */
    fun rules(
        max: String,
        alternative: String,
        from: String,
        to: String,
    ): List<TimedLimit>? {
        val kmh = max.trim().toIntOrNull()?.takeIf { it in 5..130 } ?: return null
        val other = alternative.trim().toIntOrNull()?.takeIf { it in 5..130 }
        val start = from.trim().toIntOrNull()
        val end = to.trim().toIntOrNull()
        if (other == null || start == null || end == null || start == end) return listOf(TimedLimit(kmh, ALL_DAYS, 0, DAY))
        return listOf(
            TimedLimit(kmh, ALL_DAYS, start * 60, end * 60),
            TimedLimit(other, ALL_DAYS, 0, DAY),
        )
    }

    /** Whether RWS is sure of a limit: "100%", or no certainty given. */
    fun certain(reliability: String): Boolean = reliability.trim().removeSuffix("%").toIntOrNull()?.let { it >= 100 } ?: true

    /** Reads the state and provincial road sections with a limit from the WKD shapefile download. */
    fun read(zip: Path): List<RwsSection> =
        ZipFile(zip.toFile()).use { z ->
            val dbf = z.entries().asSequence().first { it.name.endsWith(".dbf", ignoreCase = true) }
            val shp = z.entries().asSequence().first { it.name.endsWith(".shp", ignoreCase = true) }
            val wanted = HashMap<Int, Record>()
            z.getInputStream(dbf).buffered(1 shl 20).use { readDbf(it, wanted) }
            val out = ArrayList<RwsSection>(wanted.size)
            z.getInputStream(shp).buffered(1 shl 20).use { input ->
                readShp(input) { index, rd ->
                    val r = wanted[index] ?: return@readShp
                    val part = cut(rd, r.from, r.to, r.length)
                    if (part.size < 2) return@readShp
                    val meters = rdLength(part)
                    out += RwsSection(r.rules, r.direction, part.map { (x, y) -> RdNew.toWgs84(x, y) }, meters)
                }
            }
            out
        }

    private class Record(val rules: List<TimedLimit>, val direction: String, val from: Double, val to: Double, val length: Double)

    private fun readDbf(
        input: InputStream,
        wanted: MutableMap<Int, Record>,
    ) {
        val data = DataInputStream(input)
        val head = ByteArray(32).also { data.readFully(it) }
        val b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
        val count = b.getInt(4)
        val headerLength = b.getShort(8).toInt() and 0xffff
        val recordLength = b.getShort(10).toInt() and 0xffff
        val rest = ByteArray(headerLength - 32).also { data.readFully(it) }
        val fields = LinkedHashMap<String, Pair<Int, Int>>()
        var f = 0
        var at = 1
        while (rest[f].toInt() != 0x0d) {
            val name = String(rest, f, 11, Charsets.ISO_8859_1).trimEnd('\u0000')
            val len = rest[f + 16].toInt() and 0xff
            fields[name] = at to len
            at += len
            f += 32
        }
        val record = ByteArray(recordLength)
        fun ByteArray.field(name: String): String = fields[name]?.let { (o, l) -> String(this, o, l, Charsets.ISO_8859_1).trim() }.orEmpty()
        for (i in 0 until count) {
            data.readFully(record)
            if (record.field("WEGBEHSRT") !in KEEP) continue
            val known = rules(record.field("MAXSHD"), record.field("MAXSHD_ALT"), record.field("BEGINTIJD"), record.field("EINDTIJD")) ?: continue
            val rules = if (certain(record.field("BETRWBHEID"))) known else emptyList()
            wanted[i] =
                Record(
                    rules,
                    record.field("KENM_RICHT").ifEmpty { "B" },
                    record.field("VAN").toDoubleOrNull() ?: 0.0,
                    record.field("NAAR").toDoubleOrNull() ?: Double.MAX_VALUE,
                    record.field("LENGTE").toDoubleOrNull() ?: 0.0,
                )
        }
    }

    /** Each polyline record (index from 0, in RD metres) of a shapefile. */
    private fun readShp(
        input: InputStream,
        each: (Int, List<Pair<Double, Double>>) -> Unit,
    ) {
        val data = DataInputStream(input)
        data.skipNBytes(100)
        var index = 0
        val header = ByteArray(8)
        while (true) {
            try {
                data.readFully(header)
            } catch (_: java.io.EOFException) {
                break
            }
            val words = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN).getInt(4)
            val content = ByteArray(words * 2).also { data.readFully(it) }
            val c = ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN)
            val type = c.getInt(0)
            if (type == 3 || type == 13 || type == 23) {
                val parts = c.getInt(36)
                val count = c.getInt(40)
                val first = 44 + 4 * parts
                val points = (0 until count).map { k -> c.getDouble(first + 16 * k) to c.getDouble(first + 16 * k + 8) }
                each(index, points)
            }
            index++
        }
    }

    private fun rdLength(points: List<Pair<Double, Double>>): Double =
        points.zipWithNext { a, b -> hypot(b.first - a.first, b.second - a.second) }.sum()

    /** The part of a line from [from] to [to] metres (RWS gives them on the section's own length [length]). */
    internal fun cut(
        points: List<Pair<Double, Double>>,
        from: Double,
        to: Double,
        length: Double,
    ): List<Pair<Double, Double>> {
        val total = rdLength(points)
        if (total <= 0) return emptyList()
        // RWS measures on its own length, which can differ a little from the drawn line.
        val scale = if (length > 0) total / length else 1.0
        val a = (from * scale).coerceIn(0.0, total)
        val b = (to * scale).coerceIn(0.0, total)
        if (b - a < 1) return emptyList()
        if (a <= 0.5 && b >= total - 0.5) return points
        val out = ArrayList<Pair<Double, Double>>()
        var walked = 0.0
        for ((p, q) in points.zipWithNext()) {
            val d = hypot(q.first - p.first, q.second - p.second)
            fun at(m: Double) = (m - walked) / d
            if (d > 0 && walked + d > a && walked < b) {
                val s = at(a).coerceIn(0.0, 1.0)
                val e = at(b).coerceIn(0.0, 1.0)
                if (out.isEmpty()) out += (p.first + (q.first - p.first) * s) to (p.second + (q.second - p.second) * s)
                out += (p.first + (q.first - p.first) * e) to (p.second + (q.second - p.second) * e)
            }
            walked += d
        }
        return out
    }

    /**
     * Matches the sections to OSM ways and keeps, per way, the rules that cover most of its matched length
     * (at least [MAJORITY] of it): a ramp that touches a motorway section does not take its limit. Sections RWS is not
     * sure of count too, so a neighbour's limit does not spill over onto their ways; ways they win are left out.
     */
    fun match(
        sections: List<RwsSection>,
        valhalla: Valhalla,
        threads: Int = 3,
    ): List<ConditionalGroup> {
        val byWay = ConcurrentHashMap<Long, ConcurrentHashMap<List<TimedLimit>, Double>>()
        val done = AtomicInteger()
        val usable = sections.filter { it.meters >= MIN_SECTION_M }
        runBlocking(Dispatchers.IO) {
            usable
                .chunked((usable.size + threads - 1) / threads.coerceAtLeast(1))
                .map { chunk ->
                    async {
                        for (s in chunk) {
                            matchOne(s, valhalla)?.forEach { e ->
                                if (e.wayId == 0L) return@forEach
                                byWay.getOrPut(e.wayId) { ConcurrentHashMap() }.merge(s.rules, minOf(e.meters, s.meters), Double::plus)
                            }
                            val n = done.incrementAndGet()
                            if (n % 10_000 == 0) log.info("RWS limits: {} of {} sections matched", n, usable.size)
                        }
                    }
                }.awaitAll()
        }
        val groups = LinkedHashMap<List<TimedLimit>, MutableList<Long>>()
        for ((way, votes) in byWay) {
            val rules = winner(votes) ?: continue
            groups.getOrPut(rules) { mutableListOf() } += way
        }
        return groups.map { (rules, ways) -> ConditionalGroup(rules, ways.sorted()) }
    }

    /** The rules that hold for a way, given the metres matched to each; null when none does clearly or RWS is unsure. */
    internal fun winner(votes: Map<List<TimedLimit>, Double>): List<TimedLimit>? {
        val (rules, meters) = votes.maxByOrNull { it.value } ?: return null
        return rules.takeIf { it.isNotEmpty() && meters >= votes.values.sum() * MAJORITY && meters >= MIN_WAY_M }
    }

    private fun matchOne(
        s: RwsSection,
        valhalla: Valhalla,
    ): List<Valhalla.Edge>? {
        val line = if (s.direction == "T") s.points.reversed() else s.points
        val forward = valhalla.edges(line, exact = false)
        if (s.direction != "B") return forward
        // A carriageway can be drawn against its driving direction: then the reverse matches better.
        fun fits(edges: List<Valhalla.Edge>?) = edges != null && edges.sumOf { it.meters } <= s.meters * DETOUR + DETOUR_SLACK_M
        if (fits(forward)) return forward
        val backward = valhalla.edges(line.reversed(), exact = false)
        return if (fits(backward)) backward else null
    }

    private const val MIN_SECTION_M = 20.0
    private const val MIN_WAY_M = 20.0
    private const val MAJORITY = 0.6
    private const val DETOUR = 1.6
    private const val DETOUR_SLACK_M = 150.0
}

/** Rijksdriehoeksmeting (EPSG:28992) to WGS84, with the usual polynomial (about a metre off at most). */
object RdNew {
    fun toWgs84(
        x: Double,
        y: Double,
    ): LatLon {
        val dx = (x - 155_000) * 1e-5
        val dy = (y - 463_000) * 1e-5
        val n =
            3235.65389 * dy - 32.58297 * dx * dx - 0.2475 * dy * dy - 0.84978 * dx * dx * dy -
                0.0655 * dy * dy * dy - 0.01709 * dx * dx * dy * dy - 0.00738 * dx + 0.0053 * dx * dx * dx * dx -
                0.00039 * dx * dx * dy * dy * dy + 0.00033 * dx * dx * dx * dx * dy - 0.00012 * dx * dy
        val e =
            5260.52916 * dx + 105.94684 * dx * dy + 2.45656 * dx * dy * dy - 0.81885 * dx * dx * dx +
                0.05594 * dx * dy * dy * dy - 0.05607 * dx * dx * dx * dy + 0.01199 * dy -
                0.00256 * dx * dx * dx * dy * dy + 0.00128 * dx * dy * dy * dy * dy + 0.00022 * dy * dy -
                0.00022 * dx * dx + 0.00026 * dx * dx * dx * dx * dx
        return LatLon(52.15517440 + n / 3600, 5.38720621 + e / 3600)
    }
}

/**
 * Downloads the newest WKD limits once a month, matches them (an hour or so, in the background) and keeps
 * the result in [file], so a restart does not match again.
 */
class OfficialLimitImporter(
    private val valhalla: Valhalla,
    private val file: Path,
    private val listingUrl: String = "https://downloads.rijkswaterstaatdata.nl/wkd/geogegevens/Shape/Maximum%20snelheden/",
) {
    private val log = LoggerFactory.getLogger(OfficialLimitImporter::class.java)
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).followRedirects(HttpClient.Redirect.NORMAL).build()

    @Volatile
    var table: ConditionalTable? = load()
        private set

    private fun load(): ConditionalTable? =
        runCatching { if (Files.exists(file)) BrumiJson.decodeFromString(ConditionalTable.serializer(), Files.readString(file)) else null }
            .onFailure { log.warn("Could not read {}", file, it) }
            .getOrNull()

    /** The newest monthly download, as "dd-MM-yyyy". */
    private fun latest(): String? {
        val page = http.send(HttpRequest.newBuilder(URI(listingUrl)).timeout(Duration.ofMinutes(1)).build(), HttpResponse.BodyHandlers.ofString())
        if (page.statusCode() != 200) return null
        return Regex("""href="(\d{2})-(\d{2})-(\d{4})\.zip"""")
            .findAll(page.body())
            .map { it.groupValues }
            .maxByOrNull { (_, d, m, y) -> "$y$m$d" }
            ?.let { (_, d, m, y) -> "$d-$m-$y" }
    }

    fun refresh() {
        if (valhalla.tilesetModified() == null) {
            log.info("RWS limits: own routing server not available yet")
            return
        }
        val name = latest() ?: throw IllegalStateException("No RWS limit download found")
        val zip = file.resolveSibling("rws-limits.zip")
        val request = HttpRequest.newBuilder(URI("$listingUrl$name.zip")).timeout(Duration.ofMinutes(30)).build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofFile(zip))
        if (response.statusCode() != 200) throw IllegalStateException("RWS $name: ${response.statusCode()}")
        try {
            val sections = OfficialLimits.read(zip)
            log.info("RWS limits {}: {} sections, matching", name, sections.size)
            val groups = OfficialLimits.match(sections, valhalla)
            val ways = groups.sumOf { it.ways.size }
            if (ways < MIN_WAYS) throw IllegalStateException("Too few ways matched: $ways")
            val fresh = ConditionalTable(groups, System.currentTimeMillis())
            val tmp = file.resolveSibling("${file.fileName}.part")
            Files.writeString(tmp, BrumiJson.encodeToString(ConditionalTable.serializer(), fresh))
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            table = fresh
            log.info("RWS limits {}: {} ways in {} groups", name, ways, groups.size)
        } finally {
            Files.deleteIfExists(zip)
        }
    }

    fun start(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            delay(Duration.ofMinutes(5).toMillis())
            while (isActive) {
                val age = table?.let { System.currentTimeMillis() - it.updatedAt } ?: Long.MAX_VALUE
                if (age > MAX_AGE_MS) {
                    runCatching { refresh() }.onFailure { log.warn("RWS limit import failed", it) }
                }
                // Until the first table: soon again (the own routing server may still be being built).
                delay(if (table == null) Duration.ofMinutes(30).toMillis() else Duration.ofHours(6).toMillis())
            }
        }
    }

    private companion object {
        const val MIN_WAYS = 1_000
        const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
    }
}
