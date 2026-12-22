package app.brumi.core.navigation

import app.brumi.core.model.GeoPoint
import app.brumi.core.navigation.AlternativeAdvice.Option
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlternativeAdviceTest {
    @Test
    fun `a clearly faster route is offered, measured against the current route from the same router`() {
        val pick =
            AlternativeAdvice.choose(
                currentSeconds = 3_600,
                currentMeters = 80_000.0,
                options =
                    listOf(
                        // The router's own idea of the current route: a bit slower than planned.
                        Option("current", 3_900, 80_000.0, 0.02),
                        Option("via N33", 3_500, 82_000.0, 0.6),
                    ),
            )!!
        assertEquals("via N33", pick.route)
        assertEquals(400, pick.savedSeconds)
    }

    @Test
    fun `a minute faster or a slightly shorter route is not worth it`() {
        assertNull(AlternativeAdvice.choose(3_600, 80_000.0, listOf(Option("a", 3_540, 79_000.0, 0.5))))
        // Much shorter, but much slower: no.
        assertNull(AlternativeAdvice.choose(3_600, 80_000.0, listOf(Option("b", 4_000, 60_000.0, 0.5))))
        // The current route again, quicker by the router's guess: not an alternative.
        assertNull(AlternativeAdvice.choose(3_600, 80_000.0, listOf(Option("c", 3_000, 80_000.0, 0.03))))
    }

    @Test
    fun `a clearly shorter route that is as fast is offered`() {
        val pick = AlternativeAdvice.choose(1_800, 30_000.0, listOf(Option("short", 1_830, 25_000.0, 0.7)))!!
        assertEquals(5_000, pick.savedMeters)
        assertEquals(-30, pick.savedSeconds)
    }

    @Test
    fun `how much of a route leaves the current one`() {
        val start = GeoPoint(52.0, 5.0)
        val line = listOf(start, start.offset(northMeters = 5_000.0, eastMeters = 0.0))
        // The same road, 10 m off (the other carriageway): all of it on the route.
        val along = listOf(start.offset(0.0, 10.0), start.offset(5_000.0, 10.0))
        assertEquals(0.0, AlternativeAdvice.offShare(densify(along), line), 0.01)
        // Half of it along, then off to the east.
        val away =
            densify(listOf(start, start.offset(2_500.0, 0.0), start.offset(2_500.0, 2_500.0)))
        assertEquals(0.5, AlternativeAdvice.offShare(away, line), 0.1)
    }

    @Test
    fun `where a route leaves the current one, also halfway a long straight`() {
        val start = GeoPoint(52.0, 5.0)
        val line = listOf(start, start.offset(10_000.0, 0.0))
        val away = listOf(start, start.offset(6_000.0, 0.0), start.offset(6_000.0, 3_000.0))
        assertEquals(6_000.0, AlternativeAdvice.splitMeters(away, line)!!, 150.0)
        assertNull(AlternativeAdvice.splitMeters(line, line))
    }

    @Test
    fun `several useful routes, best first`() {
        val options =
            listOf(
                Option("shorter", 3_620, 60_000.0, 0.5),
                Option("faster", 3_300, 80_000.0, 0.5),
                Option("fastest", 3_000, 82_000.0, 0.5),
                Option("no use", 3_590, 79_000.0, 0.5),
            )
        assertEquals(
            listOf("fastest", "faster", "shorter"),
            AlternativeAdvice.useful(3_600, 80_000.0, options).map { it.route },
        )
    }

    private fun densify(points: List<GeoPoint>): List<GeoPoint> =
        points.zipWithNext().flatMap { (a, b) ->
            (0 until 50).map { k ->
                val f = k / 50.0
                GeoPoint(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
            }
        } + points.last()
}
