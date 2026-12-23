package app.brumi.server

import app.brumi.server.reports.OsmCameras
import app.brumi.server.reports.MemoryReportStore
import app.brumi.server.reports.NewReport
import app.brumi.server.reports.ReportRefused
import app.brumi.server.reports.ReportService
import app.brumi.server.reports.ReportStore
import app.brumi.server.reports.SpeedCamera
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

open class ReportServiceTest {
    private var now = 1_800_000_000_000L
    protected open fun store(): ReportStore = MemoryReportStore()

    private val store by lazy { store() }
    private val service by lazy { ReportService(store, "test-secret") { now } }

    private val a = "device-aaaaaaaa"
    private val b = "device-bbbbbbbb"
    private val c = "device-cccccccc"
    private val utrecht = NewReport("file", "Stilstand", 52.0907, 5.1214, heading = 90.0)

    @BeforeTest
    fun setUp() {
        store
    }

    @Test
    fun `device ids are hashed and never stored`() {
        val r = service.create(a, utrecht)
        val stored = store.get(r.id)!!
        assertTrue(stored.deviceKey != a && stored.deviceKey.length == 32)
        assertFailsWith<ReportRefused> { service.create(null, utrecht) }
    }

    @Test
    fun `report expires after its lifetime and confirmations extend it`() {
        val r = service.create(a, utrecht)
        assertEquals(now + 30 * 60_000, r.expiresAt)
        now += 25 * 60_000
        val confirmed = service.vote(r.id, b, confirm = true)
        assertEquals(now + 15 * 60_000, confirmed.expiresAt)
        assertEquals(1, confirmed.confirmations)
        // A second vote from the same device changes nothing.
        assertEquals(1, service.vote(r.id, b, confirm = true).confirmations)
        now += 16 * 60_000
        assertTrue(service.area(BBox(5.0, 52.0, 5.2, 52.2)).isEmpty())
    }

    @Test
    fun `two denials remove an unconfirmed report and lower trust`() {
        val r = service.create(a, utrecht)
        service.vote(r.id, b, confirm = false)
        assertEquals(1, service.area(BBox(5.0, 52.0, 5.2, 52.2)).size)
        service.vote(r.id, c, confirm = false)
        now += 1
        assertTrue(service.area(BBox(5.0, 52.0, 5.2, 52.2)).isEmpty())
        assertEquals(-2, store.trust(service.deviceKey(a)))
    }

    @Test
    fun `cannot vote on own report`() {
        val r = service.create(a, utrecht)
        assertEquals(409, assertFailsWith<ReportRefused> { service.vote(r.id, a, confirm = true) }.status)
    }

    @Test
    fun `same situation nearby becomes a confirmation`() {
        val first = service.create(a, utrecht)
        val second = service.create(b, utrecht.copy(lat = 52.0912))
        assertEquals(first.id, second.id)
        assertEquals(1, second.confirmations)
        // Opposite direction is a different report.
        val other = service.create(c, utrecht.copy(heading = 270.0))
        assertTrue(other.id != first.id)
    }

    @Test
    fun `enforcement is refused and hidden in germany`() {
        val e = assertFailsWith<ReportRefused> { service.create(a, NewReport("flitser", null, 51.2277, 6.7735)) }
        assertEquals(422, e.status)
        service.create(a, NewReport("file", null, 51.2277, 6.7735))
        store.replaceCameras("osm", listOf(SpeedCamera("x", LatLon(51.23, 6.78), null, 50, "vast", "osm")))
        assertEquals(listOf("file"), service.area(BBox(6.7, 51.2, 6.8, 51.3)).map { it.type })
    }

    @Test
    fun `reports outside the region are refused`() {
        assertEquals(422, assertFailsWith<ReportRefused> { service.create(a, NewReport("file", null, 48.85, 2.35)) }.status)
    }

    @Test
    fun `rate limit per device`() {
        repeat(ReportService.MAX_PER_HOUR) { i -> service.create(a, utrecht.copy(lat = 52.0 + i * 0.01)) }
        assertEquals(429, assertFailsWith<ReportRefused> { service.create(a, utrecht.copy(lat = 52.5)) }.status)
        now += 61 * 60_000
        service.create(a, utrecht.copy(lat = 52.5))
    }

    @Test
    fun `low trust blocks reporting`() {
        store.adjustTrust(service.deviceKey(a), ReportService.MIN_TRUST)
        assertEquals(403, assertFailsWith<ReportRefused> { service.create(a, utrecht) }.status)
    }

    @Test
    fun `withdraw only by the reporter and only shortly after`() {
        val r = service.create(a, utrecht)
        assertEquals(403, assertFailsWith<ReportRefused> { service.withdraw(r.id, b) }.status)
        service.withdraw(r.id, a)
        assertEquals(null, store.get(r.id))
        val s = service.create(a, utrecht)
        now += 6 * 60_000
        assertEquals(409, assertFailsWith<ReportRefused> { service.withdraw(s.id, a) }.status)
    }

    @Test
    fun `along the route in driving direction only`() {
        val route = RouteLine(listOf(LatLon(52.09, 5.10), LatLon(52.09, 5.20)))
        service.create(a, NewReport("file", null, 52.0901, 5.15, heading = 90.0))
        service.create(a, NewReport("ongeluk", null, 52.0901, 5.12, heading = 270.0))
        service.create(a, NewReport("gevaar", null, 52.0901, 5.11))
        service.create(a, NewReport("werk", null, 52.095, 5.13))
        val along = service.along(route)
        assertEquals(listOf("gevaar", "file"), along.map { it.report.type })
        assertTrue(along[0].alongMeters < along[1].alongMeters)
    }

    @Test
    fun `reporter can set the subtype shortly after`() {
        val r = service.create(a, utrecht.copy(subtype = null))
        assertEquals("Langzaam", service.setSubtype(r.id, a, "Langzaam").subtype)
        assertEquals("Langzaam", store.get(r.id)!!.subtype)
        assertEquals(403, assertFailsWith<ReportRefused> { service.setSubtype(r.id, b, "x") }.status)
        now += 6 * 60_000
        assertEquals(409, assertFailsWith<ReportRefused> { service.setSubtype(r.id, a, "x") }.status)
    }

    @Test
    fun `purge removes expired reports and their votes`() {
        val r = service.create(a, utrecht)
        service.vote(r.id, b, confirm = true)
        now += 3 * 24 * 3_600_000L
        assertEquals(1, service.purge())
        assertEquals(null, store.get(r.id))
    }

    @Test
    fun `average speed section only when driven from start to end`() {
        store.replaceCameras(
            "osm",
            listOf(
                SpeedCamera("t1", LatLon(52.09, 5.12), 90.0, 100, "traject", "osm", end = LatLon(52.09, 5.16)),
                SpeedCamera("t2", LatLon(52.09, 5.17), 270.0, 100, "traject", "osm", end = LatLon(52.09, 5.13)),
                SpeedCamera("c1", LatLon(52.0901, 5.18), null, 80, "vast", "osm"),
            ),
        )
        val route = RouteLine(listOf(LatLon(52.09, 5.10), LatLon(52.09, 5.20)))
        val along = service.along(route)
        assertEquals(listOf("traject", "flitser"), along.map { it.report.type })
        val section = along[0]
        assertEquals(100, section.report.limitKmh)
        assertTrue(section.endAlongMeters!! - section.alongMeters in 2_600.0..2_800.0)
        assertEquals(null, along[1].endAlongMeters)
    }

    @Test
    fun `a red light camera counts only right beside the route`() {
        // About 11 m and 31 m north of the route; an ordinary camera at 31 m does count.
        store.replaceCameras(
            "osm",
            listOf(
                SpeedCamera("near", LatLon(52.0901, 5.12), null, null, OsmCameras.KIND_RED_LIGHT, "osm"),
                SpeedCamera("ramp", LatLon(52.09028, 5.14), null, null, OsmCameras.KIND_RED_LIGHT_AND_SPEED, "osm"),
                SpeedCamera("fixed", LatLon(52.09028, 5.16), null, 100, OsmCameras.KIND_FIXED, "osm"),
            ),
        )
        val route = RouteLine(listOf(LatLon(52.09, 5.10), LatLon(52.09, 5.20)))
        assertEquals(listOf("cam-near", "cam-fixed"), service.along(route).map { it.report.id })
    }
}
