package app.brumi.server.traffic

import app.brumi.server.LatLon
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.format.DateTimeParseException
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamReader

/** A traffic situation from NDW "actueel beeld" (DATEX II v3), with [type] as an app report key. */
data class Situation(
    val id: String,
    val type: String,
    val description: String,
    val line: List<LatLon>,
    val start: Long?,
    val end: Long?,
    /** For a single point: the direction of traffic there, to tell the two carriageways apart. */
    val heading: Double? = null,
    /** Something that comes and goes (a vehicle, an obstacle, an accident): drivers can say it is gone. */
    val votable: Boolean = false,
)

/** One matrix sign above one lane, with its position from the NDW MSI shapefile. */
data class MsiSign(
    val id: String,
    val road: String,
    val carriageway: String,
    val lane: Int,
    val km: Double,
    val position: LatLon,
    val bearing: Double,
)

/** What a sign shows: blank, an arrow, a cross, a limit, end of restrictions. */
data class MsiDisplay(val aspect: String, val speed: Int? = null, val flashing: Boolean = false, val redRing: Boolean = false)

/** A measurement site (loop detectors) for speeds. */
data class MeasurementSite(
    val id: String,
    val position: LatLon,
    val heading: Double?,
    val road: String?,
    /** On the main carriageway; false for slip roads, connectors and parallel roads, which are slower anyway. */
    val main: Boolean = true,
)

/**
 * Streaming readers for the NDW open data feeds (opendata.ndw.nu). The feeds are large, so everything is read
 * with StAX and only the fields Brumi uses are kept.
 */
object Ndw {
    private val factory: XMLInputFactory =
        XMLInputFactory.newInstance().apply {
            setProperty(XMLInputFactory.SUPPORT_DTD, false)
            setProperty("javax.xml.stream.isSupportingExternalEntities", false)
            setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true)
        }

    private fun reader(input: InputStream): XMLStreamReader = factory.createXMLStreamReader(input)

    private fun XMLStreamReader.xsiType(): String? =
        getAttributeValue("http://www.w3.org/2001/XMLSchema-instance", "type")?.substringAfter(':')

    private fun time(s: String?): Long? =
        try {
            s?.trim()?.let { Instant.parse(it).toEpochMilli() }
        } catch (_: DateTimeParseException) {
            null
        }

    // -----------------------------------------------------------------------------------------------------
    // Actueel beeld: incidents, roadworks, closures and queues
    // -----------------------------------------------------------------------------------------------------

    /** Situations that are active at [now]. */
    fun situations(input: InputStream, now: Long): List<Situation> {
        val r = reader(input)
        val out = mutableListOf<Situation>()
        var id: String? = null
        var recordType: String? = null
        var cause: String? = null
        var management: String? = null
        var vehicle: String? = null
        var start: Long? = null
        var end: Long? = null
        val line = mutableListOf<LatLon>()
        var lat: Double? = null
        var bearing: Double? = null
        var depth = 0
        val text = StringBuilder()
        while (r.hasNext()) {
            when (r.next()) {
                XMLStreamConstants.START_ELEMENT -> {
                    text.setLength(0)
                    when (r.localName) {
                        "situationRecord" -> {
                            depth++
                            id = r.getAttributeValue(null, "id")
                            recordType = r.xsiType()
                            cause = null
                            management = null
                            vehicle = null
                            start = null
                            end = null
                            bearing = null
                            line.clear()
                        }
                    }
                }
                XMLStreamConstants.CHARACTERS -> text.append(r.text)
                XMLStreamConstants.END_ELEMENT -> {
                    val value = text.toString().trim()
                    when (r.localName) {
                        "causeType" -> cause = value
                        "roadOrCarriagewayOrLaneManagementType" -> management = value
                        "vehicleObstructionType" -> vehicle = value
                        "overallStartTime" -> start = time(value)
                        "overallEndTime" -> end = time(value)
                        // 0 is what a source without a direction fills in.
                        "bearing" -> bearing = value.toDoubleOrNull()?.takeIf { it > 0 }
                        "posList" ->
                            value
                                .split(Regex("\\s+"))
                                .mapNotNull { it.toDoubleOrNull() }
                                .chunked(2)
                                .filter { it.size == 2 }
                                .forEach { line += LatLon(it[0], it[1]) }
                        "latitude" -> lat = value.toDoubleOrNull()
                        "longitude" -> {
                            val lon = value.toDoubleOrNull()
                            if (lat != null && lon != null && line.isEmpty()) line += LatLon(lat, lon)
                        }
                        "situationRecord" -> {
                            depth--
                            val type = reportType(recordType, cause, management, vehicle)
                            val active = (start == null || start <= now) && (end == null || end > now)
                            if (type != null && active && line.isNotEmpty() && id != null) {
                                out +=
                                    Situation(
                                        id,
                                        type.first,
                                        type.second,
                                        line.toList(),
                                        start,
                                        end,
                                        heading = bearing.takeIf { line.size == 1 },
                                        votable = recordType in VOTABLE,
                                    )
                            }
                        }
                    }
                    text.setLength(0)
                }
            }
        }
        r.close()
        return out
    }

    private val VOTABLE = setOf("VehicleObstruction", "GeneralObstruction", "Accident")

    /** Maps a DATEX II record to an app report type and a short Dutch description; null = not shown. */
    internal fun reportType(record: String?, cause: String?, management: String?, vehicle: String?): Pair<String, String>? =
        when (record) {
            "Accident" -> "ongeluk" to "Ongeluk"
            "AbnormalTraffic" -> "file" to "File"
            "VehicleObstruction" ->
                if (vehicle == "brokenDownVehicle") "pech" to "Pechgeval" else "stil" to "Stilstaand voertuig"
            "GeneralObstruction" -> "gevaar" to "Obstakel op de weg"
            "PoorEnvironmentConditions" -> "gevaar" to "Slecht zicht of gladheid"
            "RoadOrCarriagewayOrLaneManagement" ->
                when (management) {
                    "roadClosed", "carriagewayClosures" -> "dicht" to if (cause == "roadMaintenance") "Weg dicht (werk)" else "Weg dicht"
                    "laneClosures", "narrowLanes", "lanesDeviated" -> "werk" to "Werkzaamheden"
                    else -> null
                }
            else -> null
        }

    // -----------------------------------------------------------------------------------------------------
    // Matrix signs
    // -----------------------------------------------------------------------------------------------------

    /** The current display of every sign, by sign id. */
    fun msiDisplays(input: InputStream): Map<String, MsiDisplay> {
        val r = reader(input)
        val out = HashMap<String, MsiDisplay>()
        var signId: String? = null
        var inSignId = false
        var inDisplay = false
        var aspect: MsiDisplay? = null
        val text = StringBuilder()
        while (r.hasNext()) {
            when (r.next()) {
                XMLStreamConstants.START_ELEMENT -> {
                    text.setLength(0)
                    val name = r.localName
                    when {
                        name == "event" -> {
                            signId = null
                            aspect = null
                        }
                        name == "sign_id" -> inSignId = true
                        name == "display" -> inDisplay = true
                        inDisplay && aspect == null -> {
                            val flashing = r.getAttributeValue(null, "flashing") == "true"
                            val redRing = r.getAttributeValue(null, "red_ring") == "true"
                            aspect = MsiDisplay(name, flashing = flashing, redRing = redRing)
                        }
                        inDisplay && aspect != null && aspect.aspect == "lane_closed_ahead" ->
                            aspect = aspect.copy(aspect = "lane_closed_ahead_$name")
                    }
                }
                XMLStreamConstants.CHARACTERS -> text.append(r.text)
                XMLStreamConstants.END_ELEMENT -> {
                    val v = text.toString().trim()
                    when (r.localName) {
                        "uuid" -> if (inSignId) signId = v
                        "sign_id" -> inSignId = false
                        "speedlimit" -> if (aspect?.aspect == "speedlimit") aspect = aspect.copy(speed = v.toIntOrNull())
                        "display" -> inDisplay = false
                        "event" -> {
                            val s = signId
                            val a = aspect
                            if (s != null && a != null) out[s] = a
                        }
                    }
                    text.setLength(0)
                }
            }
        }
        r.close()
        return out
    }

    /** Reads the point shapefile (`shapes.shp` + `shapes.dbf`) of the NDW MSI download. */
    fun msiSigns(shp: ByteArray, dbf: ByteArray): List<MsiSign> {
        val points = ArrayList<LatLon>()
        val s = ByteBuffer.wrap(shp)
        var pos = 100
        while (pos + 8 <= shp.size) {
            val contentWords = s.order(ByteOrder.BIG_ENDIAN).getInt(pos + 4)
            val type = s.order(ByteOrder.LITTLE_ENDIAN).getInt(pos + 8)
            if (type == 1) {
                val x = s.order(ByteOrder.LITTLE_ENDIAN).getDouble(pos + 12)
                val y = s.order(ByteOrder.LITTLE_ENDIAN).getDouble(pos + 20)
                points += LatLon(y, x)
            } else {
                points += LatLon(Double.NaN, Double.NaN)
            }
            pos += 8 + contentWords * 2
        }
        val rows = dbfRows(dbf)
        return rows.mapIndexedNotNull { i, row ->
            val p = points.getOrNull(i)?.takeUnless { it.lat.isNaN() } ?: return@mapIndexedNotNull null
            MsiSign(
                id = row["uuid"] ?: return@mapIndexedNotNull null,
                road = row["road"].orEmpty(),
                carriageway = row["carriagew0"].orEmpty(),
                lane = row["lane"]?.toDoubleOrNull()?.toInt() ?: 0,
                km = row["km"]?.toDoubleOrNull() ?: 0.0,
                position = p,
                bearing = row["bearing"]?.toDoubleOrNull() ?: 0.0,
            )
        }
    }

    private fun dbfRows(dbf: ByteArray): List<Map<String, String>> {
        val b = ByteBuffer.wrap(dbf).order(ByteOrder.LITTLE_ENDIAN)
        val count = b.getInt(4)
        val headerLength = b.getShort(8).toInt() and 0xffff
        val recordLength = b.getShort(10).toInt() and 0xffff
        val fields = mutableListOf<Pair<String, Int>>()
        var f = 32
        while (dbf[f].toInt() != 0x0d) {
            val name = String(dbf, f, 11, Charsets.ISO_8859_1).trimEnd('\u0000')
            fields += name to (dbf[f + 16].toInt() and 0xff)
            f += 32
        }
        return (0 until count).map { i ->
            var at = headerLength + i * recordLength + 1
            fields.associate { (name, len) ->
                val v = String(dbf, at, len, Charsets.ISO_8859_1).trim()
                at += len
                name to v
            }
        }
    }

    // -----------------------------------------------------------------------------------------------------
    // Speeds
    // -----------------------------------------------------------------------------------------------------

    private val SIDES =
        mapOf(
            "northBound" to 0.0,
            "northEastBound" to 45.0,
            "eastBound" to 90.0,
            "southEastBound" to 135.0,
            "southBound" to 180.0,
            "southWestBound" to 225.0,
            "westBound" to 270.0,
            "northWestBound" to 315.0,
        )

    /** Point measurement sites from the (very large) site table, read once a day. */
    fun sites(input: InputStream): Map<String, MeasurementSite> {
        val r = reader(input)
        val out = HashMap<String, MeasurementSite>()
        var id: String? = null
        var name: String? = null
        var side: String? = null
        var lat: Double? = null
        var lon: Double? = null
        var carriageway: String? = null
        var inName = false
        val text = StringBuilder()
        while (r.hasNext()) {
            when (r.next()) {
                XMLStreamConstants.START_ELEMENT -> {
                    text.setLength(0)
                    if (r.localName == "measurementSiteName") inName = true
                    if (r.localName == "measurementSiteRecord") {
                        id = r.getAttributeValue(null, "id")
                        name = null
                        side = null
                        lat = null
                        lon = null
                        carriageway = null
                    }
                }
                XMLStreamConstants.CHARACTERS -> text.append(r.text)
                XMLStreamConstants.END_ELEMENT -> {
                    val v = text.toString().trim()
                    when (r.localName) {
                        "value" -> if (inName && name == null && v.isNotEmpty()) name = v
                        "measurementSiteName" -> inName = false
                        "measurementSide" -> side = v
                        "carriageway" -> if (carriageway == null) carriageway = v
                        "latitude" -> if (lat == null) lat = v.toDoubleOrNull()
                        "longitude" -> if (lon == null) lon = v.toDoubleOrNull()
                        "measurementSiteRecord" -> {
                            val la = lat
                            val lo = lon
                            // Only the main carriageway: slip roads and connectors are slow by design, not jammed.
                            val main = carriageway == null || carriageway == "mainCarriageway"
                            if (id != null && la != null && lo != null && main) {
                                out[id] =
                                    MeasurementSite(
                                        id,
                                        LatLon(la, lo),
                                        SIDES[side],
                                        name?.let(::roadOf),
                                        main = carriageway == null || carriageway == "mainCarriageway",
                                    )
                            }
                        }
                    }
                    text.setLength(0)
                }
            }
        }
        r.close()
        return out
    }

    /** Rijkswaterstaat roads below this number are motorways; above it, its own N roads. */
    private const val RWS_MOTORWAYS = 100

    /** Fewer vehicles than this in a minute (where the feed counts them) says nothing about the traffic. */
    const val MIN_VEHICLES = 3

    private val RWS_CODE = Regex("""(\d{4})[a-z]{3}\d{4}[a-z]{2}\d*""")
    private val RWS_LEADING = Regex("""(\d{1,3})[ _]HR[LR].*""")
    private val ROAD_IN_NAME = Regex("""(?<![A-Za-z])([ANS]) ?(\d{1,3})(?!\d)""")

    /**
     * The road a measurement site lies on, from its name. Rijkswaterstaat names its motorway sites in several
     * ways: "0028hrr0123ra" (A28), "1 HRR_van_12400_tot_12900" (A1), "A16R hm23.2 - …", "RWS04_…_A27_Galder";
     * provinces write "N 207 hmp 33.5 Re" or "N470 km 15.391". A motorway wins over other roads in the name.
     */
    fun roadOf(name: String): String? {
        val n = name.trim()
        // Rijkswaterstaat: three digits of road number and one of variant ("0281hrr…" is the A28; "3481…" the N348).
        RWS_CODE.matchEntire(n)?.let {
            val road = it.groupValues[1].take(3).toInt()
            return if (road < RWS_MOTORWAYS) "A$road" else "N$road"
        }
        RWS_LEADING.matchEntire(n)?.let { return "A${it.groupValues[1].toInt()}" }
        val found = ROAD_IN_NAME.findAll(n).toList()
        fun road(m: MatchResult) = m.groupValues[1] + m.groupValues[2].toInt()
        // A motorway only when the name is about it ("A2 - Lindenstraat", "A16R hm23.2", "…_A27_…"); in
        // "Laan Corpus den Hoorn na afrit A7" it is a city street near it.
        val start = n.indexOfFirst { it.isLetterOrDigit() }
        fun aboutIt(m: MatchResult): Boolean {
            val after = n.substring(m.range.last + 1)
            return m.range.first == start || n.getOrNull(m.range.first - 1) == '_' ||
                after.startsWith("R") || after.startsWith("L") || after.startsWith("_")
        }
        found.firstOrNull { road(it).startsWith("A") && aboutIt(it) }?.let { return road(it) }
        return found.map(::road).firstOrNull { !it.startsWith("A") }
    }

    /**
     * Average speed (km/h) per site over the lanes that measured something this minute. Where the feed counts the
     * vehicles, a site with fewer than [MIN_VEHICLES] is left out: one slow car at night is not a jam.
     */
    fun speeds(input: InputStream): Map<String, Double> {
        val r = reader(input)
        val out = HashMap<String, Double>()
        var site: String? = null
        var sum = 0.0
        var n = 0
        var vehicles = 0
        var uncounted = false
        var inSpeed = false
        // Null: the feed does not say how many vehicles were measured (most Rijkswaterstaat sites).
        var inputs: Int? = null
        val text = StringBuilder()
        while (r.hasNext()) {
            when (r.next()) {
                XMLStreamConstants.START_ELEMENT -> {
                    text.setLength(0)
                    when (r.localName) {
                        "siteMeasurements" -> {
                            site = null
                            sum = 0.0
                            n = 0
                            vehicles = 0
                            uncounted = false
                        }
                        "measurementSiteReference" -> site = r.getAttributeValue(null, "id")
                        "averageVehicleSpeed" -> {
                            inSpeed = true
                            inputs = r.getAttributeValue(null, "numberOfInputValuesUsed")?.toIntOrNull()
                        }
                    }
                }
                XMLStreamConstants.CHARACTERS -> text.append(r.text)
                XMLStreamConstants.END_ELEMENT -> {
                    when (r.localName) {
                        "speed" ->
                            if (inSpeed) {
                                val v = text.toString().trim().toDoubleOrNull()
                                // Without a count, 0 km/h means "nothing measured", not a standstill.
                                val counted = inputs?.let { it > 0 } ?: (v != null && v > 0)
                                if (v != null && v >= 0 && counted) {
                                    sum += v
                                    n++
                                    val count = inputs
                                    if (count == null) uncounted = true else vehicles += count
                                }
                            }
                        "averageVehicleSpeed" -> inSpeed = false
                        "siteMeasurements" ->
                            site?.let { if (n > 0 && (uncounted || vehicles >= MIN_VEHICLES)) out[it] = sum / n }
                    }
                    text.setLength(0)
                }
            }
        }
        r.close()
        return out
    }
}
