package app.brumi.core.navigation

import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Maneuver
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import app.brumi.core.model.RouteManeuver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class DrivingPaceTest {
    @Test
    fun `without driving it is the plan`() {
        assertEquals(1.0, DrivingPace().factor(true), 0.0)
        assertEquals(1.0, DrivingPace().factor(false), 0.0)
    }

    @Test
    fun `time won counts for a part, time lost in full`() {
        val quick = DrivingPace().apply { drove(600.0, 540.0, onMotorway = true) }
        val slow = DrivingPace().apply { drove(600.0, 660.0, onMotorway = true) }
        assertEquals(0.96, quick.factor(true), 0.001)
        assertEquals(1.067, slow.factor(true), 0.001)
        // The motorway says nothing about town.
        assertEquals(1.0, quick.factor(false), 0.0)
    }

    @Test
    fun `it stays within bounds and forgets what was long ago`() {
        val p = DrivingPace()
        repeat(100) { p.drove(60.0, 300.0, onMotorway = false) }
        assertEquals(DrivingPace.SLOWEST, p.factor(false), 0.0)
        repeat(200) { p.drove(60.0, 60.0, onMotorway = false) }
        assertEquals(1.0, p.factor(false), 0.01)
        repeat(200) { p.drove(60.0, 20.0, onMotorway = false) }
        assertEquals(DrivingPace.FASTEST, p.factor(false), 0.0)
    }

    // Straight north, 30 km planned at 25 m/s (20 minutes).
    private val points = (0..300).map { at(it * 100.0) }
    private val route =
        Route(
            points = points,
            maneuvers =
                listOf(
                    RouteManeuver(Maneuver.STRAIGHT, 0, "N34", lengthMeters = 30_000.0, durationSeconds = 1_200.0),
                    RouteManeuver(Maneuver.ARRIVE, 300, ""),
                ),
            lengthMeters = 30_000.0,
            durationSeconds = 1_200.0,
            destination = Place("Werk", "", points.last()),
        )

    private fun at(meters: Double) = GeoPoint(52.0 + meters / 111_195.0, 5.0)

    /** Drives [seconds] at [mps] from [from] metres, a fix every second; returns the engine's minutes left. */
    private fun NavigationEngine.drive(
        from: Double,
        mps: Double,
        seconds: Int,
        clock: Long = 0,
        timed: Boolean = true,
    ): Int {
        var left = 0
        for (s in 0..seconds) {
            val time = if (timed) (clock + s) * 1_000L else null
            val fix = LocationFix(at(from + s * mps), mps, timeMillis = time)
            left = update(fix).state.eta.remainingMinutes
        }
        return left
    }

    private fun engine(pace: DrivingPace = DrivingPace()) =
        NavigationEngine(route, now = { LocalTime.of(8, 0) }, pace = pace)

    @Test
    fun `driving slower than planned moves the arrival back, faster a little forward`() {
        // Halfway: ten minutes left by plan.
        val plan = engine().drive(0.0, 25.0, 600)
        assertTrue("plan $plan", plan in 10..11)
        assertTrue(engine().drive(0.0, 20.0, 750) > plan)
        assertTrue(engine().drive(0.0, 35.0, 428) in plan - 2 until plan)
    }

    @Test
    fun `the simulator, without times, keeps to the plan`() {
        val pace = DrivingPace()
        engine(pace).drive(0.0, 50.0, 300, timed = false)
        assertEquals(1.0, pace.factor(false), 0.0)
    }

    @Test
    fun `a queue already in the delay, a long stop and a gap in the fixes do not count`() {
        val queue = DrivingPace()
        engine(queue).apply { inJam = { true } }.drive(0.0, 5.0, 600)
        assertEquals(1.0, queue.factor(false), 0.0)

        // Filling up for ten minutes: at most what a red light takes.
        val stop = DrivingPace()
        engine(stop).apply {
            drive(0.0, 25.0, 100)
            drive(2_500.0, 0.0, 600, clock = 101)
        }
        assertTrue("${stop.factor(false)}", stop.factor(false) < 1.26)
        val light = DrivingPace()
        engine(light).apply {
            drive(0.0, 25.0, 100)
            drive(2_500.0, 0.0, 100, clock = 101)
        }
        assertEquals(light.factor(false), stop.factor(false), 0.03)

        val gap = DrivingPace()
        engine(gap).apply {
            drive(0.0, 25.0, 10)
            drive(5_000.0, 25.0, 10, clock = 1_000)
        }
        assertEquals(1.0, gap.factor(false), 0.01)
    }
}
