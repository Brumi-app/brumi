package app.brumi.core.navigation

import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlternativesAheadTest {
    private val start = GeoPoint(52.0, 5.0)
    private val route = Route(listOf(start, start), emptyList(), 0.0, 0.0, Place("Thuis", "", start))

    private fun option(split: Double, saved: Int) =
        AlternativesAhead.Ahead(route, 0.0, split, start.offset(split, 0.0), saved, 0)

    @Test
    fun `offered one by one, each shortly before its own junction`() {
        val ahead = AlternativesAhead()
        val near = option(8_000.0, 200)
        val far = option(20_000.0, 400)
        ahead.found(listOf(far, near))
        // At 100 km/h (28 m/s): from 3 minutes, 5 km, before the junction.
        assertNull(ahead.due(0.0, 28.0))
        assertEquals(near, ahead.due(4_000.0, 28.0))
        ahead.offered(near)
        assertNull(ahead.due(4_100.0, 28.0))
        assertEquals(far, ahead.due(16_000.0, 28.0))
    }

    @Test
    fun `too late to choose calmly - dropped`() {
        val ahead = AlternativesAhead()
        ahead.found(listOf(option(8_000.0, 200)))
        assertNull(ahead.due(7_500.0, 28.0))
        assertEquals(0, ahead.pending.size)
    }

    @Test
    fun `one route per junction, the best, and not again once offered`() {
        val ahead = AlternativesAhead()
        val best = option(8_100.0, 500)
        ahead.found(listOf(option(8_000.0, 200), best))
        assertEquals(listOf(best), ahead.pending)
        ahead.offered(best)
        ahead.found(listOf(option(8_000.0, 300)))
        assertEquals(0, ahead.pending.size)
    }
}
