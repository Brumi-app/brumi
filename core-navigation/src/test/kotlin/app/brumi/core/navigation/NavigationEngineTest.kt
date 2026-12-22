package app.brumi.core.navigation

import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Lane
import app.brumi.core.model.LaneDirection
import app.brumi.core.model.LanePoint
import app.brumi.core.model.Maneuver
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import app.brumi.core.model.RouteManeuver
import app.brumi.core.model.SpeedProfile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import kotlin.math.roundToInt

class NavigationEngineTest {
    // An L-shaped route: 1 km north, then 500 m east.
    private val start = GeoPoint(52.0, 5.0)
    private val corner = GeoPoint(52.0 + 1_000 / 111_195.0, 5.0)
    private val end = GeoPoint(corner.lat, 5.0 + 500 / (111_195.0 * Math.cos(Math.toRadians(corner.lat))))
    private val route =
        Route(
            points = listOf(start, GeoPoint((start.lat + corner.lat) / 2, 5.0), corner, end),
            maneuvers =
                listOf(
                    RouteManeuver(Maneuver.STRAIGHT, 0, "Stationsweg", lengthMeters = 1_000.0, durationSeconds = 72.0),
                    RouteManeuver(Maneuver.RIGHT, 2, "N201", lengthMeters = 500.0, durationSeconds = 36.0),
                    RouteManeuver(Maneuver.ARRIVE, 3, ""),
                ),
            lengthMeters = 1_500.0,
            durationSeconds = 108.0,
            destination = Place("Werk", "", end),
        )
    private val engine = NavigationEngine(route, now = { LocalTime.of(8, 30) })

    @Test
    fun `at the start the next instruction is the right turn with the arrival after it`() {
        val u = engine.update(LocationFix(start, 13.9))
        assertEquals(Maneuver.RIGHT, u.state.instruction.maneuver)
        assertEquals("N201", u.state.instruction.road)
        assertEquals(1_000, u.state.instruction.distanceMeters)
        assertEquals(Maneuver.ARRIVE, u.state.instruction.thenManeuver)
        // The arrival is 500 m after the turn: the length of the turn's leg.
        assertEquals(500, u.state.instruction.thenDistanceMeters)
        assertEquals(50, u.state.speed.currentKmh)
        assertEquals("08:31", u.state.eta.arrivalTime)
        assertFalse(u.offRoute)
    }

    @Test
    fun `on a roundabout its exit instruction stays until the exit is taken`() {
        // Straight north in 100 m steps: the roundabout is entered at point 2 and left at point 4.
        val points = (0..6).map { GeoPoint(52.0 + it * 100 / 111_195.0, 5.0) }
        val round =
            Route(
                points = points,
                maneuvers =
                    listOf(
                        RouteManeuver(Maneuver.STRAIGHT, 0, "Dorpsstraat", lengthMeters = 200.0),
                        RouteManeuver(
                            Maneuver.ROUNDABOUT,
                            2,
                            "N381",
                            roundaboutExit = 2,
                            exitShapeIndex = 4,
                            lengthMeters = 400.0,
                        ),
                        RouteManeuver(Maneuver.ARRIVE, 6, ""),
                    ),
                lengthMeters = 600.0,
                durationSeconds = 60.0,
                destination = Place("Werk", "", points.last()),
            )
        val e = NavigationEngine(round, now = { LocalTime.of(8, 30) })

        fun at(meters: Int) = e.update(LocationFix(GeoPoint(52.0 + meters / 111_195.0, 5.0), 8.0)).state.instruction

        assertEquals(Maneuver.ROUNDABOUT, at(150).maneuver)
        // Past the entry, driving round: still "neem de 2e afslag", counting down to the exit.
        val round250 = at(250)
        assertEquals(Maneuver.ROUNDABOUT, round250.maneuver)
        assertEquals(2, round250.roundaboutExit)
        assertEquals(150, round250.distanceMeters)
        assertEquals(Maneuver.ROUNDABOUT, at(390).maneuver)
        // Off the roundabout the next instruction comes.
        assertEquals(Maneuver.ARRIVE, at(450).maneuver)
    }

    @Test
    fun `halfway along the first leg the distance and progress update`() {
        val u = engine.update(LocationFix(GeoPoint((start.lat + corner.lat) / 2 + 0.00001, 5.00005), 13.9))
        assertEquals(500, u.state.instruction.distanceMeters)
        assertEquals(1f / 3f, u.state.progress, 0.02f)
        assertEquals(
            1_000.0,
            u.state.eta.remainingMeters
                .toDouble(),
            5.0,
        )
    }

    @Test
    fun `the remaining time follows the slow streets at the end, and is never 0 while still driving`() {
        // A fast first kilometre (30 s) and a slow last 500 m in town (120 s).
        val slowEnd =
            route.copy(
                maneuvers =
                    listOf(
                        RouteManeuver(Maneuver.STRAIGHT, 0, "A28", lengthMeters = 1_000.0, durationSeconds = 30.0),
                        RouteManeuver(Maneuver.RIGHT, 2, "Dorpsstraat", lengthMeters = 500.0, durationSeconds = 120.0),
                        RouteManeuver(Maneuver.ARRIVE, 3, ""),
                    ),
                durationSeconds = 150.0,
            )
        val e = NavigationEngine(slowEnd, now = { LocalTime.of(8, 30) })
        e.update(LocationFix(start, 13.9))
        e.update(LocationFix(corner, 13.9))
        // 300 m into the slow street: 48 s to go (the share of the distance would say 20 s, so "0 min").
        val u = e.update(LocationFix(corner.lerp(end, 0.6), 8.0))
        assertEquals(1, u.state.eta.remainingMinutes)
        assertEquals("08:30", u.state.eta.arrivalTime)
        val near = e.update(LocationFix(corner.lerp(end, 0.9), 8.0))
        assertEquals(1, near.state.eta.remainingMinutes)
    }

    @Test
    fun `after the turn the instruction is the arrival`() {
        engine.update(LocationFix(start, 13.9))
        engine.update(LocationFix(corner, 13.9))
        val u = engine.update(LocationFix(corner.lerp(end, 0.5), 13.9))
        assertEquals(Maneuver.ARRIVE, u.state.instruction.maneuver)
        assertEquals("Werk", u.state.instruction.road)
        assertNull(u.state.instruction.thenManeuver)
        assertNull(u.state.instruction.thenDistanceMeters)
    }

    @Test
    fun `leaving the route is detected after several fixes`() {
        val away = GeoPoint(start.lat, 5.01)
        assertFalse(engine.update(LocationFix(away, 10.0)).offRoute)
        assertFalse(engine.update(LocationFix(away, 10.0)).offRoute)
        assertTrue(engine.update(LocationFix(away, 10.0)).offRoute)
    }

    @Test
    fun `a single stray fix keeps the vehicle on the route`() {
        val onRoute = GeoPoint(start.lat + 200 / 111_195.0, 5.0)
        val stray = GeoPoint(onRoute.lat, 5.003)
        val u = engine.update(LocationFix(stray, 14.0, accuracyMeters = 8.0))
        assertTrue(u.snapped.distanceTo(onRoute) < 5.0)
        assertFalse(u.offRoute)
    }

    @Test
    fun `imprecise fixes never count as leaving the route`() {
        val away = GeoPoint(start.lat, 5.01)
        repeat(5) { assertFalse(engine.update(LocationFix(away, 10.0, accuracyMeters = 500.0)).offRoute) }
    }

    @Test
    fun `driving onto the destination's parking lot counts as arriving`() {
        // The last 300 m (along the second leg) are parking-lot aisles.
        engine.speedProfile = SpeedProfile(doubleArrayOf(0.0), listOf(null), parkingFromMeters = 1_200.0)
        val before = GeoPoint(corner.lat, 5.0 + 150 / (111_195.0 * Math.cos(Math.toRadians(corner.lat))))
        val onLot = GeoPoint(corner.lat, 5.0 + 220 / (111_195.0 * Math.cos(Math.toRadians(corner.lat))))
        assertFalse(engine.update(LocationFix(before, 5.0)).arrived)
        assertTrue(engine.update(LocationFix(onLot, 5.0)).arrived)
    }

    @Test
    fun `arrival is detected near the destination`() {
        assertTrue(engine.update(LocationFix(end, 0.0)).arrived)
    }

    @Test
    fun `simulator drives the whole route and ends at the destination`() =
        runBlocking {
            val fixes = RouteSimulator(route, speedUp = 1.0, tickMillis = 0).fixes().toList()
            assertTrue(fixes.size > 10)
            assertTrue(fixes.last().point.distanceTo(end) < 1.0)
            assertTrue(NavigationEngine(route).update(fixes.last()).arrived)
        }

    @Test
    fun `lanes appear only shortly before a turn with a choice`() {
        val lanes =
            listOf(
                Lane(listOf(LaneDirection.THROUGH), recommended = false),
                Lane(listOf(LaneDirection.RIGHT), recommended = true),
            )
        engine.setLanes(listOf(LanePoint(GeoPoint(corner.lat - 30 / 111_195.0, 5.0), lanes)))
        assertTrue(
            engine
                .update(LocationFix(start, 13.9))
                .state.lanes
                .isEmpty(),
        )
        val near = GeoPoint(corner.lat - 300 / 111_195.0, 5.0)
        assertEquals(lanes, engine.update(LocationFix(near, 13.9)).state.lanes)
    }

    @Test
    fun `an exit before the turn shows its own lanes first, the turn's lanes only after it`() {
        // Like a cloverleaf (Heerenveen, from Wolvega to Joure): first the exit for the other direction, where
        // the right lane leaves, then the exit to take, from the right lane.
        val exitFirst =
            listOf(Lane(listOf(LaneDirection.THROUGH), true), Lane(listOf(LaneDirection.SLIGHT_RIGHT), false))
        val turn = listOf(Lane(listOf(LaneDirection.THROUGH), false), Lane(listOf(LaneDirection.RIGHT), true))
        engine.setLanes(
            listOf(
                LanePoint(GeoPoint(corner.lat - 200 / 111_195.0, 5.0), exitFirst),
                LanePoint(GeoPoint(corner.lat - 30 / 111_195.0, 5.0), turn),
            ),
        )

        fun before(meters: Int) =
            engine.update(LocationFix(GeoPoint(corner.lat - meters / 111_195.0, 5.0), 13.9)).state.lanes
        assertEquals(exitFirst, before(350))
        assertEquals(turn, before(150))
        // The map draws the lanes of the same junction, on the road up to just past it.
        val guide = engine.update(LocationFix(GeoPoint(corner.lat - 100 / 111_195.0, 5.0), 13.9)).laneGuide!!
        assertEquals(turn, guide.lanes)
        assertEquals(1, guide.follow)
        assertEquals(70.0, guide.distanceMeters, 1.0)
    }

    @Test
    fun `lanes at a crossing you go straight over, from shortly before it until you pass it`() {
        // Traffic lights halfway: a left-turn lane and a lane straight on, which is the one to take.
        val lanes = listOf(Lane(listOf(LaneDirection.LEFT), false), Lane(listOf(LaneDirection.THROUGH), true))
        engine.setLanes(listOf(LanePoint(GeoPoint(start.lat + 500 / 111_195.0, 5.0), lanes)))

        fun at(meters: Int) =
            engine
                .update(
                    LocationFix(GeoPoint(start.lat + meters / 111_195.0, 5.0), 13.9),
                ).state.lanes
        assertTrue(at(100).isEmpty())
        assertEquals(lanes, at(300))
        assertEquals(lanes, at(495))
        assertTrue(at(530).isEmpty())
    }

    @Test
    fun `the lanes on the map stay put while you drive over them, until they are far behind`() {
        val lanes = listOf(Lane(listOf(LaneDirection.LEFT), false), Lane(listOf(LaneDirection.THROUGH), true))
        engine.setLanes(listOf(LanePoint(GeoPoint(start.lat + 500 / 111_195.0, 5.0), lanes)))

        fun guide(meters: Int) =
            engine
                .update(
                    LocationFix(GeoPoint(start.lat + meters / 111_195.0, 5.0), 13.9),
                ).laneGuide
        val coming = guide(300)!!
        val over = guide(450)!!
        val past = guide(560)!!
        // The same stretch of road each time: it does not shrink behind the car.
        assertEquals(coming.points, over.points)
        assertEquals(coming.points, past.points)
        assertEquals(-60.0, past.distanceMeters, 1.0)
        assertNull(guide(700))
    }

    @Test
    fun `an interchange with two splits draws each once and stays motorway`() {
        // Hattemerbroek, from Zwolle to Apeldoorn: the A28 repeats the lanes of the split twice on the way to it, and
        // 760 m further on the connecting road splits again. Metres from the start: splits at 2000 and 2760.
        fun p(meters: Int) = GeoPoint(52.0 + meters / 111_195.0, 6.0)
        val points = listOf(0, 1_000, 1_200, 2_000, 2_550, 2_760, 6_000).map(::p)
        val interchange =
            Route(
                points = points,
                maneuvers =
                    listOf(
                        RouteManeuver(Maneuver.STRAIGHT, 0, "A28", lengthMeters = 2_000.0, onMotorway = true),
                        RouteManeuver(Maneuver.SLIGHT_RIGHT, 3, "A28", lengthMeters = 760.0),
                        RouteManeuver(Maneuver.SLIGHT_LEFT, 5, "A50", lengthMeters = 3_240.0, onMotorway = true),
                        RouteManeuver(Maneuver.ARRIVE, 6, ""),
                    ),
                lengthMeters = 6_000.0,
                durationSeconds = 240.0,
                destination = Place("Werk", "", points.last()),
            )
        val on = Lane(listOf(LaneDirection.THROUGH), true)
        val off = Lane(listOf(LaneDirection.THROUGH), false)
        val exit = Lane(listOf(LaneDirection.SLIGHT_RIGHT), true)
        val away = Lane(listOf(LaneDirection.SLIGHT_RIGHT), false)
        val first = listOf(off, off, exit, exit)
        val second = listOf(on, on, away)
        val e = NavigationEngine(interchange, now = { LocalTime.of(8, 30) })
        e.setLanes(
            listOf(
                LanePoint(p(1_000), first, junction = false),
                LanePoint(p(1_200), first, junction = false),
                LanePoint(p(2_000), first),
                LanePoint(p(2_550), second, junction = false),
                LanePoint(p(2_760), second),
            ),
        )
        val updates = (600..2_700 step 20).associateWith { e.update(LocationFix(p(it), 25.0)) }
        assertTrue(updates.values.all { it.state.onMotorway })

        fun guide(at: Int) = updates.getValue(at).laneGuide!!
        // One stretch per split, at the split itself, and one change from the first to the second.
        val places = updates.mapNotNull { (at, u) -> u.laneGuide?.let { (at + it.distanceMeters).roundToInt() } }
        assertEquals(2, places.map { (it + 5) / 10 }.distinct().size)
        assertEquals(1_000.0, guide(1_000).distanceMeters, 2.0)
        assertEquals(first, guide(2_200).lanes)
        assertEquals(560.0, guide(2_200).otherMeters!!, 2.0)
        assertEquals(second, guide(2_400).lanes)
        assertEquals(360.0, guide(2_400).distanceMeters, 2.0)
    }

    @Test
    fun `a road between two motorways with a turn in it is not motorway`() {
        val points = (0..4).map { GeoPoint(52.0 + it * 0.01, 6.0) }
        val e =
            NavigationEngine(
                Route(
                    points = points,
                    maneuvers =
                        listOf(
                            RouteManeuver(Maneuver.STRAIGHT, 0, "A28", lengthMeters = 1_112.0, onMotorway = true),
                            RouteManeuver(Maneuver.EXIT_RIGHT, 1, "N35", lengthMeters = 1_112.0),
                            RouteManeuver(Maneuver.LEFT, 2, "A28", lengthMeters = 2_224.0, onMotorway = true),
                            RouteManeuver(Maneuver.ARRIVE, 4, ""),
                        ),
                    lengthMeters = 4_448.0,
                    durationSeconds = 240.0,
                    destination = Place("Werk", "", points.last()),
                ),
            )
        assertTrue(e.update(LocationFix(GeoPoint(52.005, 6.0), 25.0)).state.onMotorway)
        assertFalse(e.update(LocationFix(GeoPoint(52.015, 6.0), 15.0)).state.onMotorway)
    }

    @Test
    fun `lanes of a junction already passed are not shown`() {
        val lanes = listOf(Lane(listOf(LaneDirection.THROUGH), false), Lane(listOf(LaneDirection.RIGHT), true))
        engine.setLanes(listOf(LanePoint(corner, lanes)))
        val past = GeoPoint(corner.lat, 5.0 + 100 / (111_195.0 * Math.cos(Math.toRadians(corner.lat))))
        assertTrue(
            engine
                .update(LocationFix(past, 13.9))
                .state.lanes
                .isEmpty(),
        )
    }

    @Test
    fun `lanes without a choice are not shown`() {
        val all = listOf(Lane(listOf(LaneDirection.RIGHT), true), Lane(listOf(LaneDirection.RIGHT), true))
        engine.setLanes(listOf(LanePoint(corner, all)))
        val near = GeoPoint(corner.lat - 200 / 111_195.0, 5.0)
        assertTrue(
            engine
                .update(LocationFix(near, 13.9))
                .state.lanes
                .isEmpty(),
        )
    }

    @Test
    fun `distances are rounded like spoken guidance`() {
        assertEquals(340, NavigationEngine.roundDistance(338.0))
        assertEquals(4_800, NavigationEngine.roundDistance(4_769.0))
    }

    @Test
    fun `out to a roundabout and back on the same road, the car stays on the way out`() {
        val m = 1 / 111_195.0
        val east = 6 * m / Math.cos(Math.toRadians(52.0))
        val a = GeoPoint(52.0, 5.0)
        val turn = GeoPoint(52.0 + 400 * m, 5.0)
        val back = GeoPoint(52.0 + 400 * m, 5.0 + east)
        val end = GeoPoint(52.0 - 100 * m, 5.0 + east)
        val outAndBack =
            Route(
                points =
                    listOf(
                        a,
                        GeoPoint(52.0 + 200 * m, 5.0),
                        turn,
                        back,
                        GeoPoint(52.0 + 200 * m, 5.0 + east),
                        end,
                    ),
                maneuvers =
                    listOf(
                        RouteManeuver(Maneuver.STRAIGHT, 0, "Het Haagje", lengthMeters = 400.0),
                        RouteManeuver(Maneuver.ROUNDABOUT, 2, "Het Haagje", lengthMeters = 506.0),
                        RouteManeuver(Maneuver.ARRIVE, 5, ""),
                    ),
                lengthMeters = 906.0,
                durationSeconds = 120.0,
                destination = Place("Thuis", "", end),
            )
        val e = NavigationEngine(outAndBack, now = { LocalTime.of(8, 30) })
        e.update(LocationFix(a, 8.0, bearing = 0.0))
        // Driving north, but the fix lies a little nearer the way back.
        val u = e.update(LocationFix(GeoPoint(52.0 + 100 * m, 5.0 + east * 0.6), 8.0, bearing = 0.0))
        assertEquals(100.0, u.distanceAlongMeters, 10.0)
        assertEquals(Maneuver.ROUNDABOUT, u.state.instruction.maneuver)
    }
}
