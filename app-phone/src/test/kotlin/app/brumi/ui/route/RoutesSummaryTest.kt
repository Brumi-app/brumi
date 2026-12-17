package app.brumi.ui.route

import app.brumi.core.data.routing.RouteChoice
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class RoutesSummaryTest {
    private val to = Place("Amsterdam", "", GeoPoint(52.1, 5.0))

    private fun choice(km: Double, min: Double) =
        RouteChoice("x", Route(listOf(GeoPoint(52.0, 5.0), GeoPoint(52.1, 5.0)), emptyList(), km * 1_000, min * 60, to))

    @Test
    fun `step 1 sums up all choices with the earliest arrival`() {
        val text =
            routesSummary(listOf(choice(46.0, 48.0), choice(41.0, 55.0), choice(44.0, 52.0)), LocalTime.of(8, 30))
        assertEquals("3 routes · 48–55 min · aankomst vanaf 09:18", text)
    }

    @Test
    fun `one route is summed up as itself`() {
        assertEquals("48 min · 46 km · aankomst 09:18", routesSummary(listOf(choice(46.0, 48.0)), LocalTime.of(8, 30)))
    }

    @Test
    fun `no routes, no text`() = assertEquals("", routesSummary(emptyList()))
}
