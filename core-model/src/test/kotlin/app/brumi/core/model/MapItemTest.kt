package app.brumi.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class MapItemTest {
    private val at = GeoPoint(52.0, 5.0)
    private val camera = Hazard(ReportType.SPEED_CAMERA, "Flitser", 0)
    private val report = MapMark.Report(at, camera)
    private val closure = MapMark.Report(at, Hazard(ReportType.ROADWORK, "Werk", 0), ambient = true)
    private val stretch = MapMark.Stretch(listOf(at, at), ReportType.ROADWORK)
    private val limit = MapMark.LimitChange(at, 80)
    private val pin = MapMark.Pin(at, PinKind.DESTINATION, "Thuis")
    private val all = listOf(report, closure, stretch, limit, pin)

    @Test
    fun `only what the driver took off the map goes`() {
        assertEquals(all, all.without(emptySet()))
        assertEquals(listOf(closure, limit, pin), all.without(setOf(MapItem.REPORTS)))
        assertEquals(listOf(report, stretch, limit, pin), all.without(setOf(MapItem.CLOSURES)))
        // The destination stays, whatever is off.
        assertEquals(listOf(pin), all.without(MapItem.entries.toSet()))
    }

    @Test
    fun `stored and read back, also with something unknown in it`() {
        val some = setOf(MapItem.ROAD_NUMBERS, MapItem.BUILDINGS)
        assertEquals(some, MapItem.decode(MapItem.encode(some)))
        assertEquals(some, MapItem.decode("wegnummers,later,gebouwen"))
        assertEquals(emptySet<MapItem>(), MapItem.decode(""))
    }
}
