package app.brumi.core.data

import app.brumi.core.data.routing.RoutePlanner
import app.brumi.core.data.routing.RoutePreference
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePlannerTest {
    private val place = Place("Werk", "", GeoPoint(52.0, 5.0))

    private fun route(
        km: Double,
        min: Double,
    ) = Route(emptyList(), emptyList(), km * 1_000, min * 60, place)

    @Test
    fun `always fastest, shortest and eco, then the motorway-free route and one alternative`() {
        val choices =
            RoutePlanner.combine(
                routes = listOf(route(21.0, 18.0), route(21.1, 18.5), route(24.0, 22.0), route(26.0, 25.0)),
                noMotorway = route(17.0, 27.0),
                shortest = route(16.0, 29.0),
                eco = route(19.5, 21.0),
                tourist = route(23.0, 30.0),
            )
        assertEquals(
            listOf("Snelste", "Kortste", "Eco", "Toeristisch", "Zonder snelweg", "Alternatief"),
            choices.map { it.label },
        )
        assertEquals(listOf(21.0, 16.0, 19.5, 23.0, 17.0, 24.0), choices.map { it.route.lengthMeters / 1_000 })
    }

    @Test
    fun `the same route is one choice, extras only when they differ`() {
        val choices = RoutePlanner.combine(listOf(route(5.0, 12.0)), noMotorway = route(5.05, 12.0))
        assertEquals(listOf("Snelste"), choices.map { it.label })
        assertEquals(RoutePreference.entries.toSet() - RoutePreference.CURVY, choices.single().preferences)
    }

    @Test
    fun `only the standard routes that coincide are merged`() {
        val choices =
            RoutePlanner.combine(
                listOf(route(21.0, 18.0)),
                noMotorway = null,
                shortest = route(16.0, 29.0),
                eco = route(21.0, 18.0),
                tourist = route(25.0, 30.0),
            )
        assertEquals(listOf("Snelste", "Kortste", "Toeristisch"), choices.map { it.label })
    }

    @Test
    fun `a shortest or eco route that saves too little is no choice of its own`() {
        // Hoogeveen–Groningen by lorry: the shortest saves 0,7 km by going through Assen; eco is longer.
        val choices =
            RoutePlanner.combine(
                listOf(route(61.5, 56.0)),
                noMotorway = null,
                shortest = route(60.8, 67.0),
                eco = route(75.3, 91.0),
            )
        assertEquals(listOf("Snelste"), choices.map { it.label })
        assertEquals(61.5, choices.single().route.lengthMeters / 1_000, 0.01)
        assertEquals(
            setOf(RoutePreference.FASTEST, RoutePreference.SHORTEST, RoutePreference.ECO, RoutePreference.TOURIST),
            choices.single().preferences,
        )
    }

    @Test
    fun `a shortest route that saves enough is offered`() {
        val choices = RoutePlanner.combine(listOf(route(61.5, 56.0)), noMotorway = null, shortest = route(58.0, 60.0))
        assertEquals(listOf("Snelste", "Kortste"), choices.map { it.label })
    }

    private fun line(vararg points: GeoPoint): Route {
        val length = points.toList().zipWithNext { a, b -> a.distanceTo(b) }.sum()
        return Route(points.toList(), emptyList(), length, length / 20, place)
    }

    @Test
    fun `a curvy route is only offered when it really goes another way`() {
        val a = GeoPoint(52.0, 5.0)
        val b = GeoPoint(52.0, 5.1)
        val fastest = line(a, b)
        // The same road, a few metres beside it (another lane of the GPS line).
        assertFalse(RoutePlanner.differs(fastest, line(GeoPoint(52.0002, 5.0), GeoPoint(52.0002, 5.1))))
        // Out over a road 2 km to the north for most of the way.
        val north = line(a, GeoPoint(52.018, 5.01), GeoPoint(52.018, 5.09), b)
        assertTrue(RoutePlanner.differs(fastest, north))
    }

    /** A road that swings 55 m to either side every 600 m, about 7 km long: a winding country road. */
    private val winding =
        line(
            *Array(350) { i ->
                GeoPoint(52.0 + 0.0005 * kotlin.math.sin(i * 20.0 / 600.0 * 2 * Math.PI), 5.0 + i * 20.0 / 68_600.0)
            },
        )

    /** Straight, with a block of side streets (100 m in, 100 m along, 100 m out) every 400 m. */
    private fun sideStreets(): Route {
        val points = mutableListOf<GeoPoint>()
        val lon = 1 / 68_600.0
        val lat = 1 / 111_320.0
        for (k in 0 until 17) {
            val x = k * 400.0
            points += GeoPoint(52.0, 5.0 + x * lon)
            points += GeoPoint(52.0, 5.0 + (x + 200) * lon)
            points += GeoPoint(52.0 + 100 * lat, 5.0 + (x + 200) * lon)
            points += GeoPoint(52.0 + 100 * lat, 5.0 + (x + 300) * lon)
            points += GeoPoint(52.0, 5.0 + (x + 300) * lon)
        }
        points += GeoPoint(52.0, 5.0 + 6_800 * lon)
        return line(*points.toTypedArray())
    }

    @Test
    fun `a winding road measures more curviness than a straight one`() {
        val straight = line(GeoPoint(52.0, 5.0), GeoPoint(52.0, 5.1))
        assertEquals(0.0, RoutePlanner.curviness(straight), 0.01)
        assertTrue(RoutePlanner.curviness(winding) > 100)
        assertEquals(null, RoutePlanner.curvinessLabel(straight, straight))
        assertTrue(RoutePlanner.curvinessLabel(winding, winding) == null)
    }

    @Test
    fun `turning through side streets is no curvy route`() {
        // A main road with a few gentle bends.
        val fastest =
            line(
                *Array(35) { i -> GeoPoint(52.0 + 0.0002 * kotlin.math.sin(i * 0.9), 5.0 + i * 200.0 / 68_600.0) },
            )
        val side = RoutePlanner.curviness(sideStreets())
        val wind = RoutePlanner.curviness(winding)
        val main = RoutePlanner.curviness(fastest)
        assertTrue("side $side wind $wind main $main", side < wind / 2)
        assertFalse(RoutePlanner.worthOffering(fastest, sideStreets()))
    }
}
