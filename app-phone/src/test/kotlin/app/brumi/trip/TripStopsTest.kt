package app.brumi.trip

import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import app.brumi.ui.navigation.rerouteText
import org.junit.Assert.assertEquals
import org.junit.Test

class TripStopsTest {
    private val end = Place("Amsterdam", "", GeoPoint(52.37, 4.90))
    private val route =
        Route(
            listOf(GeoPoint(52.09, 5.12), GeoPoint(52.20, 5.00), GeoPoint(52.30, 4.95), GeoPoint(52.37, 4.90)),
            emptyList(),
            40_000.0,
            2_400.0,
            end,
        )
    private val near = Place("Breukelen", "", GeoPoint(52.17, 5.01))
    private val far = Place("Amstelveen", "", GeoPoint(52.31, 4.94))

    @Test
    fun `a stop is added where it lies along the route, not simply last`() {
        val trip = TripRepository()
        trip.route = route
        trip.addStop(far)
        trip.addStop(near)
        assertEquals(listOf(near, far), trip.stops.value)
    }

    @Test
    fun `the driver sorts the stops, and a new stop keeps that order`() {
        val trip = TripRepository()
        trip.route = route
        trip.addStop(near)
        trip.addStop(far)
        trip.moveStop(far, -1)
        assertEquals(listOf(far, near), trip.stops.value)
        // Between the two along the route, but the driver's order of the others stays.
        val middle = Place("Abcoude", "", GeoPoint(52.27, 4.97))
        trip.addStop(middle)
        assertEquals(listOf(far, near), trip.stops.value - middle)
        trip.moveStop(far, 5)
        assertEquals(listOf(far, near), trip.stops.value - middle)
    }

    @Test
    fun `without a route a stop comes last, and one stop can be taken off`() {
        val trip = TripRepository()
        trip.addStop(far)
        trip.addStop(near)
        assertEquals(listOf(far, near), trip.stops.value)
        trip.removeStop(far)
        assertEquals(listOf(near), trip.stops.value)
    }

    @Test
    fun `the driver hears what a stop costs or saves`() {
        val newRoute = route.copy(durationSeconds = 46 * 60.0)
        assertEquals("Via Breukelen · 6 min langer", rerouteText(StopEdit(near, added = true), 40, newRoute))
        assertEquals("Breukelen van de route gehaald · 4 min korter", rerouteText(StopEdit(near), 50, newRoute))
        assertEquals("Nieuwe route berekend", rerouteText(null, 40, newRoute))
        assertEquals("Via Breukelen", rerouteText(StopEdit(near, added = true), null, newRoute))
    }
}
