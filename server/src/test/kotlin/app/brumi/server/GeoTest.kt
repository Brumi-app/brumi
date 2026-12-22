package app.brumi.server

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeoTest {
    @Test
    fun `decodes a precision 6 polyline`() {
        // Encoded with precision 6: (52.0, 4.0) -> (52.01, 4.0)
        val line = RouteLine(listOf(LatLon(52.0, 4.0), LatLon(52.01, 4.0)))
        val encoded = Polyline.encode(line.points)
        val decoded = RouteLine.decode(encoded)
        assertEquals(line.points, decoded.points)
        assertEquals(1112.0, decoded.length, 2.0)
    }

    @Test
    fun `projects a point on the route`() {
        val line = RouteLine(listOf(LatLon(52.0, 4.0), LatLon(52.01, 4.0), LatLon(52.01, 4.02)))
        val p = line.project(LatLon(52.005, 4.0003))
        assertEquals(556.0, p.along, 3.0)
        assertTrue(p.offset in 15.0..25.0)
        assertEquals(0.0, p.bearing, 1.0)
        val q = line.project(LatLon(52.01, 4.01))
        assertEquals(1112.0 + 686.0, q.along, 5.0)
        assertEquals(90.0, q.bearing, 1.0)
    }

    @Test
    fun `germany rule matches the app`() {
        assertTrue(Germany.enforcementRestricted(LatLon(51.2277, 6.7735))) // Düsseldorf
        assertTrue(!Germany.enforcementRestricted(LatLon(52.3676, 4.9041))) // Amsterdam
    }

    @Test
    fun `heading difference wraps`() {
        assertEquals(20.0, headingDifference(350.0, 10.0), 1e-9)
        assertEquals(180.0, headingDifference(0.0, 180.0), 1e-9)
    }
}

/** Test helper: encodes points as a precision 6 polyline, as the app does. */
object Polyline {
    fun encode(points: List<LatLon>): String {
        val sb = StringBuilder()
        var lastLat = 0L
        var lastLon = 0L
        fun put(v: Long) {
            var x = if (v < 0) (v shl 1).inv() else v shl 1
            while (x >= 0x20) {
                sb.append(((0x20 or (x and 0x1f).toInt()) + 63).toChar())
                x = x shr 5
            }
            sb.append((x + 63).toInt().toChar())
        }
        points.forEach {
            val lat = Math.round(it.lat * 1e6)
            val lon = Math.round(it.lon * 1e6)
            put(lat - lastLat)
            put(lon - lastLon)
            lastLat = lat
            lastLon = lon
        }
        return sb.toString()
    }

    @Test
    fun `the nearest place on a winding route is the one measured segment by segment`() {
        val random = kotlin.random.Random(7)
        var p = LatLon(52.0, 5.0)
        val points = List(400) { p.also { _ -> p = LatLon(p.lat + random.nextDouble(-0.001, 0.003), p.lon + random.nextDouble(-0.002, 0.003)) } }
        val line = RouteLine(points)
        repeat(200) {
            val at = points.random(random)
            val near = LatLon(at.lat + random.nextDouble(-0.01, 0.01), at.lon + random.nextDouble(-0.01, 0.01))
            val exact = points.zipWithNext { a, b -> RouteLine(listOf(a, b)).project(near).offset }.min()
            assertEquals(exact, line.project(near).offset, 0.5)
        }
    }
}
