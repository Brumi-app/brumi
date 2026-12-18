package app.brumi.trip

import app.brumi.core.model.GeoPoint
import app.brumi.ui.navigation.rerouteWait
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionAndRetryTest {
    @Test
    fun `the whole of germany is in the region, down to the alps`() {
        listOf(
            GeoPoint(48.137, 11.575), // München
            GeoPoint(48.775, 9.182), // Stuttgart
            GeoPoint(47.999, 7.842), // Freiburg
            GeoPoint(47.409, 10.279), // Oberstdorf
            GeoPoint(53.551, 9.993), // Hamburg
            GeoPoint(52.090, 5.110), // Utrecht
            GeoPoint(49.611, 6.130), // Luxemburg
        ).forEach { assertTrue("$it", LocationSource.inRegion(it)) }
        assertFalse(LocationSource.inRegion(GeoPoint(45.46, 9.19))) // Milaan
        assertFalse(LocationSource.inRegion(GeoPoint(51.51, -0.13))) // Londen
    }

    @Test
    fun `failing reroutes are tried less and less often`() {
        assertEquals(10_000L, rerouteWait(0))
        assertEquals(20_000L, rerouteWait(1))
        assertEquals(40_000L, rerouteWait(2))
        assertEquals(60_000L, rerouteWait(3))
        assertEquals(60_000L, rerouteWait(12))
    }
}
