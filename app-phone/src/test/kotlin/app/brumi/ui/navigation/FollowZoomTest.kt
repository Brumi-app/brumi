package app.brumi.ui.navigation

import app.brumi.core.model.Maneuver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowZoomTest {
    @Test
    fun `wider the faster, and wider still on the motorway`() {
        assertEquals(CLOSE_ZOOM, followZoom(false, 5_000.0, Maneuver.STRAIGHT, 20), 0.01)
        assertEquals(WIDE_ZOOM, followZoom(false, 5_000.0, Maneuver.STRAIGHT, 130), 0.01)
        assertEquals(14.2, followZoom(true, 5_000.0, Maneuver.STRAIGHT, 130), 0.01)
    }

    @Test
    fun `lanes bring the map in only when the junction is near, gradually`() {
        val far = followZoom(true, 1_400.0, Maneuver.EXIT_RIGHT, 110, laneAhead = 1_400.0)
        val coming = followZoom(true, 500.0, Maneuver.EXIT_RIGHT, 110, laneAhead = 500.0)
        val near = followZoom(true, 300.0, Maneuver.EXIT_RIGHT, 110, laneAhead = 300.0)
        assertEquals(followZoom(true, 1_400.0, Maneuver.EXIT_RIGHT, 110), far, 0.01)
        assertTrue(coming > far && coming < near)
        assertEquals(LANE_ZOOM_MOTORWAY, near, 0.01)
        assertEquals(LANE_ZOOM, followZoom(false, 100.0, Maneuver.LEFT, 40, laneAhead = 100.0), 0.01)
    }

    @Test
    fun `past the junction the map goes back out as gradually`() {
        val usual = followZoom(true, 3_000.0, Maneuver.STRAIGHT, 110)
        val just = followZoom(true, 3_000.0, Maneuver.STRAIGHT, 110, laneAhead = -20.0)
        val later = followZoom(true, 3_000.0, Maneuver.STRAIGHT, 110, laneAhead = -200.0)
        assertTrue(just > later && later > usual)
        assertEquals(usual, followZoom(true, 3_000.0, Maneuver.STRAIGHT, 110, laneAhead = -350.0), 0.01)
    }

    @Test
    fun `between two junctions close together the nearer one counts`() {
        val both = followZoom(true, 400.0, Maneuver.SLIGHT_LEFT, 90, laneAhead = 400.0, laneOther = -350.0)
        assertEquals(followZoom(true, 400.0, Maneuver.SLIGHT_LEFT, 90, laneAhead = 400.0), both, 0.01)
        val justPast = followZoom(true, 700.0, Maneuver.SLIGHT_LEFT, 90, laneAhead = 700.0, laneOther = -10.0)
        assertTrue(justPast > LANE_ZOOM_MOTORWAY - 0.2)
    }
}
