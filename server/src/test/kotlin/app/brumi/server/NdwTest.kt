package app.brumi.server

import app.brumi.server.traffic.MsiSign
import app.brumi.server.traffic.Ndw
import app.brumi.server.traffic.TrafficService
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NdwTest {
    private val now = java.time.Instant.parse("2026-12-07T12:00:00Z").toEpochMilli()

    private val situations =
        """
        <d2:payload xmlns:d2="http://datex2.eu/schema/3/messageContainer" xmlns:sit="http://datex2.eu/schema/3/situation"
          xmlns:com="http://datex2.eu/schema/3/common" xmlns:loc="http://datex2.eu/schema/3/locationReferencing"
          xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
          <sit:situation id="S1">
            <sit:situationRecord xsi:type="sit:RoadOrCarriagewayOrLaneManagement" id="R1" version="1">
              <sit:validity><com:validityTimeSpecification><com:overallStartTime>2026-12-07T08:00:00Z</com:overallStartTime>
                <com:overallEndTime>2026-12-07T18:00:00Z</com:overallEndTime></com:validityTimeSpecification></sit:validity>
              <sit:cause><sit:causeType>roadMaintenance</sit:causeType></sit:cause>
              <sit:locationReference><loc:gmlLineString><loc:posList>52.09 5.12 52.09 5.13</loc:posList></loc:gmlLineString></sit:locationReference>
              <sit:roadOrCarriagewayOrLaneManagementType>laneClosures</sit:roadOrCarriagewayOrLaneManagementType>
            </sit:situationRecord>
          </sit:situation>
          <sit:situation id="S2">
            <sit:situationRecord xsi:type="sit:VehicleObstruction" id="R2" version="1">
              <sit:validity><com:validityTimeSpecification><com:overallStartTime>2026-12-07T11:50:00Z</com:overallStartTime></com:validityTimeSpecification></sit:validity>
              <sit:locationReference><loc:pointByCoordinates><loc:pointCoordinates><loc:latitude>52.0901</loc:latitude>
                <loc:longitude>5.16</loc:longitude></loc:pointCoordinates></loc:pointByCoordinates></sit:locationReference>
              <sit:vehicleObstructionType>brokenDownVehicle</sit:vehicleObstructionType>
            </sit:situationRecord>
          </sit:situation>
          <sit:situation id="S3">
            <sit:situationRecord xsi:type="sit:SpeedManagement" id="R3" version="1">
              <sit:locationReference><loc:gmlLineString><loc:posList>52.09 5.12 52.09 5.13</loc:posList></loc:gmlLineString></sit:locationReference>
            </sit:situationRecord>
          </sit:situation>
          <sit:situation id="S4">
            <sit:situationRecord xsi:type="sit:Accident" id="R4" version="1">
              <sit:validity><com:validityTimeSpecification><com:overallStartTime>2026-12-08T08:00:00Z</com:overallStartTime></com:validityTimeSpecification></sit:validity>
              <sit:locationReference><loc:gmlLineString><loc:posList>52.09 5.12 52.09 5.13</loc:posList></loc:gmlLineString></sit:locationReference>
            </sit:situationRecord>
          </sit:situation>
        </d2:payload>
        """.trimIndent()

    private val msi =
        """
        <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/"><soap:Body><NdwVms>
          <event><sign_id><uuid>L1</uuid></sign_id><display><speedlimit flashing="false" red_ring="true">80</speedlimit></display></event>
          <event><sign_id><uuid>L2</uuid></sign_id><display><lane_closed_ahead flashing="true"><merge_left/></lane_closed_ahead></display></event>
          <event><sign_id><uuid>L3</uuid></sign_id><display><lane_closed flashing="false"/></display></event>
          <event><sign_id><uuid>L4</uuid></sign_id><lanelocation><road>A2</road><carriageway>R</carriageway><lane>1</lane><km>1.0</km></lanelocation></event>
        </NdwVms></soap:Body></soap:Envelope>
        """.trimIndent()

    @Test
    fun `reads active situations with type and line`() {
        val list = Ndw.situations(situations.byteInputStream(), now)
        assertEquals(listOf("R1", "R2"), list.map { it.id })
        assertEquals("werk", list[0].type)
        assertEquals(listOf(LatLon(52.09, 5.12), LatLon(52.09, 5.13)), list[0].line)
        assertEquals("pech", list[1].type)
        assertEquals(listOf(LatLon(52.0901, 5.16)), list[1].line)
    }

    @Test
    fun `reads matrix sign displays`() {
        val d = Ndw.msiDisplays(msi.byteInputStream())
        assertEquals("speedlimit", d["L1"]!!.aspect)
        assertEquals(80, d["L1"]!!.speed)
        assertTrue(d["L1"]!!.redRing)
        assertEquals("lane_closed_ahead_merge_left", d["L2"]!!.aspect)
        assertTrue(d["L2"]!!.flashing)
        assertEquals("lane_closed", d["L3"]!!.aspect)
        assertEquals(null, d["L4"])
    }

    @Test
    fun `reads the msi point shapefile`() {
        val (shp, dbf) = shapefile(listOf(Triple("L1", 5.14, 52.09), Triple("L2", 5.14, 52.09)))
        val signs = Ndw.msiSigns(shp, dbf)
        assertEquals(2, signs.size)
        assertEquals("L2", signs[1].id)
        assertEquals(2, signs[1].lane)
        assertEquals(LatLon(52.09, 5.14), signs[0].position)
        assertEquals(90.0, signs[0].bearing, 1e-6)
    }

    @Test
    fun `traffic along a route`() {
        val traffic = TrafficService { now }
        val signs =
            listOf(
                MsiSign("L1", "A12", "R", 1, 10.0, LatLon(52.0901, 5.14), 90.0),
                MsiSign("L2", "A12", "R", 2, 10.0, LatLon(52.0900, 5.14), 90.0),
                MsiSign("L3", "A12", "R", 3, 10.0, LatLon(52.0899, 5.14), 90.0),
                // Other carriageway: ignored.
                MsiSign("X1", "A12", "L", 1, 10.0, LatLon(52.0902, 5.14), 270.0),
                // Parallel road in the same direction, 25 m beside the route: not the driver's road.
                MsiSign("P1", "A12", "Rp", 1, 10.02, LatLon(52.09 - 25 / 111_195.0, 5.1403), 90.0),
            )
        traffic.update {
            it.copy(
                situations = Ndw.situations(situations.byteInputStream(), now),
                signs = signs,
                displays = Ndw.msiDisplays(msi.byteInputStream()).let { d -> d + ("P1" to d.getValue("L1")) },
                sites =
                    mapOf(
                        "s1" to app.brumi.server.traffic.MeasurementSite("s1", LatLon(52.0901, 5.17), 90.0, "A12"),
                        "s2" to app.brumi.server.traffic.MeasurementSite("s2", LatLon(52.0901, 5.175), 90.0, "A12"),
                        "s3" to app.brumi.server.traffic.MeasurementSite("s3", LatLon(52.0901, 5.19), 90.0, "A12"),
                    ),
                speeds = mapOf("s1" to 20.0, "s2" to 30.0, "s3" to 110.0),
            )
        }
        val route = RouteLine(listOf(LatLon(52.09, 5.10), LatLon(52.09, 5.20)))
        val along = traffic.along(route)
        assertEquals(listOf("werk", "pech"), along.events.map { it.type })
        assertEquals(1, along.matrixSigns.size)
        assertEquals(listOf("speedlimit", "lane_closed_ahead_merge_left", "lane_closed"), along.matrixSigns[0].lanes.map { it.aspect })
        assertEquals(along.matrixSigns, traffic.signs(route))
        // A street 15 m beside the motorway: its signs are not for that street.
        val street = 52.0899 - 15 / 111_195.0
        assertEquals(emptyList(), traffic.signs(RouteLine(listOf(LatLon(street, 5.10), LatLon(street, 5.138), LatLon(street, 5.1401)))))
        // Asked for the road past the gantry only: nothing there.
        assertEquals(emptyList(), traffic.signs(RouteLine(listOf(LatLon(52.09, 5.15), LatLon(52.09, 5.20)))))
        assertEquals(1, along.jams.size)
        assertEquals("file", along.jams[0].level)
        assertTrue(along.delaySeconds in 60..200, "delay ${along.delaySeconds}")
        assertTrue(traffic.area(BBox(5.1, 52.0, 5.2, 52.2)).contains("\"LineString\""))
        // Closures and roadworks on the map, also without a route: only those, not the breakdown.
        assertEquals(listOf("werk"), traffic.closures(BBox(5.0, 52.0, 5.3, 52.2)).map { it.type })
        assertTrue(traffic.closures(BBox(6.0, 53.0, 6.1, 53.1)).isEmpty())
        // Apps that show jams and accidents as icons ask for them; a breakdown stays off the map.
        assertEquals(listOf("werk"), traffic.closures(BBox(5.0, 52.0, 5.3, 52.2), jams = true).map { it.type })
    }

    private val vehicle =
        situations
            .replace("<loc:pointByCoordinates>", "<loc:pointByCoordinates><loc:bearing>270</loc:bearing>")

    @Test
    fun `a vehicle on the other carriageway is not on the route`() {
        val traffic = TrafficService { now }
        val east = RouteLine(listOf(LatLon(52.09, 5.14), LatLon(52.09, 5.20)))
        val west = RouteLine(listOf(LatLon(52.09, 5.20), LatLon(52.09, 5.14)))
        traffic.update { it.copy(situations = Ndw.situations(vehicle.byteInputStream(), now)) }
        assertEquals(emptyList(), traffic.along(east).events)
        assertEquals(listOf("pech"), traffic.along(west).events.map { it.type })
        // Without a direction (0): on both sides, better once too often than missed.
        val unknown = vehicle.replace(">270<", ">0<")
        traffic.update { it.copy(situations = Ndw.situations(unknown.byteInputStream(), now)) }
        assertEquals(1, traffic.along(east).events.size)
    }

    @Test
    fun `a vehicle that a driver did not find disappears for everyone`() {
        var time = now
        val traffic = TrafficService { time }
        traffic.update { it.copy(situations = Ndw.situations(situations.byteInputStream(), now)) }
        val route = RouteLine(listOf(LatLon(52.09, 5.10), LatLon(52.09, 5.20)))

        fun shown() = traffic.along(route).events.map { it.id }
        assertEquals(listOf(false, true), traffic.along(route).events.map { it.votable })
        // Roadworks are not for drivers to take away, and what is not there cannot be voted on.
        assertTrue(!traffic.vote("R1", "a", stillThere = false))
        assertTrue(!traffic.vote("nope", "a", stillThere = false))
        assertTrue(traffic.vote("R2", "a", stillThere = false))
        assertEquals(listOf("R1"), shown())
        assertTrue(!traffic.area(BBox(5.1, 52.0, 5.2, 52.2)).contains("Pechgeval"))
        // Someone else does see it.
        traffic.vote("R2", "b", stillThere = true)
        assertEquals(listOf("R1", "R2"), shown())
        // The same driver voting twice counts once.
        traffic.vote("R2", "a", stillThere = false)
        assertEquals(listOf("R1", "R2"), shown())
        traffic.vote("R2", "c", stillThere = false)
        assertEquals(listOf("R1"), shown())
        time += app.brumi.server.traffic.EventVotes.HIDDEN_MS
        assertEquals(listOf("R1", "R2"), shown())
    }

    @Test
    fun `an accident needs two drivers`() {
        val traffic = TrafficService { now }
        val at = listOf(LatLon(52.09, 5.12))
        traffic.update {
            it.copy(situations = listOf(app.brumi.server.traffic.Situation("a1", "ongeluk", "Ongeluk", at, null, null, votable = true)))
        }
        val route = RouteLine(listOf(LatLon(52.09, 5.10), LatLon(52.09, 5.20)))
        traffic.vote("a1", "a", stillThere = false)
        assertEquals(1, traffic.along(route).events.size)
        traffic.vote("a1", "b", stillThere = false)
        assertEquals(0, traffic.along(route).events.size)
    }

    @Test
    fun `the road of a measurement site from its name`() {
        assertEquals("A28", Ndw.roadOf("0281hrr0123ra"))
        assertEquals("A1", Ndw.roadOf("0010vwa0541ra0"))
        assertEquals("A14", Ndw.roadOf("0141hrl0132ra"))
        assertEquals("N348", Ndw.roadOf("3481hrl0154ra"))
        // A street or provincial road near a motorway is not the motorway.
        assertEquals(null, Ndw.roadOf("Laan Corpus den Hoorn na afrit A7"))
        assertEquals("N354", Ndw.roadOf("N354 na aansl IJlst ri afrit A7"))
        assertEquals("A2", Ndw.roadOf("A2 - Lindenstraat"))
        assertEquals(null, Ndw.roadOf("Lindenstraat - A2"))
        assertEquals("A1", Ndw.roadOf("1 HRR_van_12400_tot_12900"))
        assertEquals("A7", Ndw.roadOf("007_HRR_Bolsward Oost"))
        assertEquals("A6", Ndw.roadOf("A6_HRL_van_96600_tot_96100"))
        assertEquals("A16", Ndw.roadOf("A16R hm23.2 - A16R hm25.8 hoofdrijbaan"))
        assertEquals("A27", Ndw.roadOf("RWS04_ZN_dBD34_r1_A27_Galder"))
        assertEquals("A4", Ndw.roadOf("RWS100175 S2 A4Re16.5-Keukenhof"))
        assertEquals("N207", Ndw.roadOf("N 207 hmp 33.5 Re"))
        assertEquals("N470", Ndw.roadOf("N470 km 15.391 Re"))
        assertEquals(null, Ndw.roadOf("Z_RWS_1204-Z_RWS_1205"))
    }

    @Test
    fun `speeds without a vehicle count still count, but not a zero`() {
        val xml =
            """
            <d2LogicalModel><payloadPublication>
              <siteMeasurements><measurementSiteReference id="rws"/>
                <measuredValue><measuredValue><basicData><averageVehicleSpeed><speed>32</speed></averageVehicleSpeed></basicData></measuredValue></measuredValue>
                <measuredValue><measuredValue><basicData><averageVehicleSpeed><speed>28</speed></averageVehicleSpeed></basicData></measuredValue></measuredValue>
              </siteMeasurements>
              <siteMeasurements><measurementSiteReference id="empty"/>
                <measuredValue><measuredValue><basicData><averageVehicleSpeed><speed>0</speed></averageVehicleSpeed></basicData></measuredValue></measuredValue>
              </siteMeasurements>
              <siteMeasurements><measurementSiteReference id="counted"/>
                <measuredValue><measuredValue><basicData><averageVehicleSpeed numberOfInputValuesUsed="4"><speed>0</speed></averageVehicleSpeed></basicData></measuredValue></measuredValue>
                <measuredValue><measuredValue><basicData><averageVehicleSpeed numberOfInputValuesUsed="0"><speed>90</speed></averageVehicleSpeed></basicData></measuredValue></measuredValue>
              </siteMeasurements>
              <siteMeasurements><measurementSiteReference id="lonely"/>
                <measuredValue><measuredValue><basicData><averageVehicleSpeed numberOfInputValuesUsed="1"><speed>20</speed></averageVehicleSpeed></basicData></measuredValue></measuredValue>
              </siteMeasurements>
            </payloadPublication></d2LogicalModel>
            """.trimIndent()
        // One car in a minute says nothing.
        assertEquals(mapOf("rws" to 30.0, "counted" to 0.0), Ndw.speeds(xml.byteInputStream()))
    }

    @Test
    fun `a reported jam without measurements still adds delay`() {
        val traffic = TrafficService { now }
        traffic.update {
            it.copy(
                situations =
                    listOf(
                        app.brumi.server.traffic.Situation(
                            "j1",
                            "file",
                            "File",
                            listOf(LatLon(52.09, 5.12), LatLon(52.09, 5.15)),
                            null,
                            null,
                        ),
                    ),
            )
        }
        val along = traffic.along(RouteLine(listOf(LatLon(52.09, 5.10), LatLon(52.09, 5.20))))
        assertEquals(1, along.jams.size)
        assertEquals("file", along.jams[0].level)
        // About 2 km at 25 instead of 100 km/h: some 3.5 minutes.
        assertTrue(along.delaySeconds in 150..300, "delay ${along.delaySeconds}")
    }

    /** Builds a tiny point shapefile in memory. */
    private fun shapefile(points: List<Triple<String, Double, Double>>): Pair<ByteArray, ByteArray> {
        val shp = ByteBuffer.allocate(100 + points.size * 28)
        shp.order(ByteOrder.BIG_ENDIAN).putInt(0, 9994)
        shp.order(ByteOrder.LITTLE_ENDIAN).putInt(32, 1)
        points.forEachIndexed { i, (_, x, y) ->
            val at = 100 + i * 28
            shp.order(ByteOrder.BIG_ENDIAN).putInt(at, i + 1).putInt(at + 4, 10)
            shp.order(ByteOrder.LITTLE_ENDIAN).putInt(at + 8, 1).putDouble(at + 12, x).putDouble(at + 20, y)
        }
        val fields = listOf("uuid" to 40, "road" to 10, "carriagew0" to 2, "lane" to 5, "km" to 9, "bearing" to 9)
        val recordLength = 1 + fields.sumOf { it.second }
        val headerLength = 32 + fields.size * 32 + 1
        val dbf = ByteBuffer.allocate(headerLength + points.size * recordLength).order(ByteOrder.LITTLE_ENDIAN)
        dbf.put(0, 3).putInt(4, points.size).putShort(8, headerLength.toShort()).putShort(10, recordLength.toShort())
        fields.forEachIndexed { i, (name, len) ->
            name.toByteArray().forEachIndexed { j, b -> dbf.put(32 + i * 32 + j, b) }
            dbf.put(32 + i * 32 + 11, 'C'.code.toByte()).put(32 + i * 32 + 16, len.toByte())
        }
        dbf.put(32 + fields.size * 32, 0x0d)
        points.forEachIndexed { i, (id, _, _) ->
            val values = listOf(id, "A12", "R", "${i + 1}", "10.0", "90.0")
            var at = headerLength + i * recordLength
            dbf.put(at++, ' '.code.toByte())
            fields.zip(values).forEach { (f, v) ->
                v.padEnd(f.second).toByteArray().forEachIndexed { j, b -> dbf.put(at + j, b) }
                at += f.second
            }
        }
        return shp.array() to dbf.array()
    }

    /** Smoke test against downloaded feeds: set NDW_SAMPLES to a folder with the unzipped files. */
    @Test
    fun `real feeds parse`() {
        val dir = System.getenv("NDW_SAMPLES")?.let(::File) ?: return
        val sit = Ndw.situations(File(dir, "actueel_beeld.xml").inputStream().buffered(), System.currentTimeMillis())
        val displays = Ndw.msiDisplays(File(dir, "Matrixsignaalinformatie.xml").inputStream().buffered())
        val signs = Ndw.msiSigns(File(dir, "MSI/shapes.shp").readBytes(), File(dir, "MSI/shapes.dbf").readBytes())
        val speeds = Ndw.speeds(File(dir, "trafficspeed.xml").inputStream().buffered())
        val sites = File(dir, "measurement.xml").takeIf { it.exists() }?.let { Ndw.sites(it.inputStream().buffered()) } ?: emptyMap()
        println("situations ${sit.size} by type ${sit.groupingBy { it.type }.eachCount()}")
        println("displays ${displays.size} non-blank ${displays.values.count { it.aspect != "blank" }}")
        println("signs ${signs.size} first ${signs.first()}")
        println("speeds ${speeds.size}, sites ${sites.size}, matched ${speeds.keys.count { it in sites }}, slow ${speeds.values.count { it < 70 }}")
        assertTrue(sit.isNotEmpty() && displays.isNotEmpty() && signs.isNotEmpty() && speeds.isNotEmpty())
    }
}
