package app.brumi.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePartsTest {
    private val start = GeoPoint(52.0, 5.0)
    private val home = Place("Thuis", "", start.offset(3_000.0, 1_000.0))

    /** 1 km north on the A1, a stop, 2 km north on the N2, then 1 km east. */
    private val route =
        Route(
            points =
                listOf(
                    start,
                    start.offset(500.0, 0.0),
                    start.offset(1_000.0, 0.0),
                    start.offset(3_000.0, 0.0),
                    home.point,
                ),
            maneuvers =
                listOf(
                    RouteManeuver(Maneuver.STRAIGHT, 0, "A1", lengthMeters = 1_000.0, durationSeconds = 100.0),
                    RouteManeuver(Maneuver.WAYPOINT, 2, "N2", lengthMeters = 2_000.0, durationSeconds = 200.0),
                    RouteManeuver(Maneuver.RIGHT, 3, "Dorpsweg", lengthMeters = 1_000.0, durationSeconds = 100.0),
                    RouteManeuver(Maneuver.ARRIVE, 4, "Thuis"),
                ),
            lengthMeters = 4_000.0,
            durationSeconds = 400.0,
            destination = home,
        )

    @Test
    fun `from halfway - the road in effect first, stops behind are gone, the rest in place`() {
        val rest = route.part(2_000.0)
        assertEquals(listOf(Maneuver.WAYPOINT, Maneuver.RIGHT, Maneuver.ARRIVE), rest.maneuvers.map { it.maneuver })
        assertEquals(listOf(0, 1, 2), rest.maneuvers.map { it.shapeIndex })
        assertEquals(2_000.0, rest.lengthMeters, 10.0)
        assertEquals(200.0, rest.durationSeconds, 1.0)
        assertEquals(home.point, rest.points.last())
    }

    @Test
    fun `joined with a route planned from further on`() {
        val at = start.offset(1_500.0, 0.0)
        val shortcut =
            Route(
                points = listOf(at, at.offset(200.0, 0.0), home.point),
                maneuvers =
                    listOf(
                        RouteManeuver(Maneuver.STRAIGHT, 0, "N2", lengthMeters = 200.0, durationSeconds = 20.0),
                        RouteManeuver(Maneuver.RIGHT, 1, "Kortweg", lengthMeters = 1_640.0, durationSeconds = 120.0),
                        RouteManeuver(Maneuver.ARRIVE, 2, "Thuis"),
                    ),
                lengthMeters = 1_840.0,
                durationSeconds = 140.0,
                destination = home,
            )
        val joined = route.joined(1_500.0, shortcut)
        assertEquals(
            listOf(Maneuver.STRAIGHT, Maneuver.WAYPOINT, Maneuver.RIGHT, Maneuver.ARRIVE),
            joined.maneuvers.map { it.maneuver },
        )
        // Every maneuver stands where it stood in the route it came from.
        assertTrue(joined.points[joined.maneuvers[1].shapeIndex].distanceTo(route.points[2]) < 1)
        assertTrue(joined.points[joined.maneuvers[2].shapeIndex].distanceTo(shortcut.points[1]) < 1)
        assertEquals(joined.points.lastIndex, joined.maneuvers.last().shapeIndex)
        assertEquals(1_500.0 + 1_840.0, joined.lengthMeters, 10.0)
        assertEquals(joined.durationSeconds, joined.maneuvers.sumOf { it.durationSeconds }, 1.0)
        assertEquals(290.0, joined.durationSeconds, 2.0)
    }

    @Test
    fun `joined at the start is the other route`() {
        val joined = route.part(1_200.0).joined(0.0, route.part(1_200.0))
        assertEquals(2_800.0, joined.lengthMeters, 10.0)
        assertEquals(280.0, joined.durationSeconds, 2.0)
        assertEquals(3, joined.maneuvers.size)
    }
}
