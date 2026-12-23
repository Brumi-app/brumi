package app.brumi.server.limits

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class OfficialLimitsTest {
    private val all = 0b1111111

    @Test
    fun `plain limit holds all day`() {
        assertEquals(listOf(TimedLimit(80, all, 0, 1440)), OfficialLimits.rules("80", "", "", ""))
    }

    @Test
    fun `time window first, then the other limit`() {
        // RWS: 100 from 6 to 19, 130 otherwise.
        assertEquals(
            listOf(TimedLimit(100, all, 6 * 60, 19 * 60), TimedLimit(130, all, 0, 1440)),
            OfficialLimits.rules("100", "130", "6", "19"),
        )
    }

    @Test
    fun `no usable limit gives nothing`() {
        assertNull(OfficialLimits.rules("NVT", "", "", ""))
        assertNull(OfficialLimits.rules("NOA", "", "", ""))
        assertNull(OfficialLimits.rules("", "", "", ""))
    }

    @Test
    fun `limits rws is not sure of are left to osm`() {
        assertTrue(OfficialLimits.certain("100%"))
        assertTrue(OfficialLimits.certain(""))
        assertTrue(!OfficialLimits.certain("50%"))
        val night = listOf(TimedLimit(130, all, 0, 1440))
        assertEquals(night, OfficialLimits.winner(mapOf(night to 500.0, emptyList<TimedLimit>() to 30.0)))
        // A neighbouring section that only touches the way does not give it its limit.
        assertNull(OfficialLimits.winner(mapOf(night to 30.0, emptyList<TimedLimit>() to 500.0)))
    }

    @Test
    fun `part of a section is cut out on its own length`() {
        val line = listOf(0.0 to 0.0, 100.0 to 0.0, 100.0 to 100.0)
        assertEquals(line, OfficialLimits.cut(line, 0.0, 200.0, 200.0))
        val part = OfficialLimits.cut(line, 50.0, 150.0, 200.0)
        assertEquals(listOf(50.0 to 0.0, 100.0 to 0.0, 100.0 to 50.0), part)
        // The drawn line is 200 m, RWS says 100 m: halfway is 50 RWS metres.
        assertEquals(listOf(100.0 to 0.0, 100.0 to 100.0), OfficialLimits.cut(line, 50.0, 100.0, 100.0))
        assertTrue(OfficialLimits.cut(line, 80.0, 80.5, 200.0).isEmpty())
    }

    @Test
    fun `rd new to wgs84`() {
        val amersfoort = RdNew.toWgs84(155_000.0, 463_000.0)
        assertEquals(52.15517, amersfoort.lat, 1e-5)
        assertEquals(5.38721, amersfoort.lon, 1e-5)
        // Amsterdam, the usual worked example of this polynomial.
        val amsterdam = RdNew.toWgs84(121_687.0, 487_484.0)
        assertTrue(abs(amsterdam.lat - 52.37422) < 2e-4 && abs(amsterdam.lon - 4.89801) < 2e-4, "$amsterdam")
    }

    @Test
    fun `official ways replace osm ones`() {
        val night = listOf(TimedLimit(130, all, 19 * 60, 6 * 60))
        val rws = listOf(TimedLimit(100, all, 6 * 60, 19 * 60), TimedLimit(130, all, 0, 1440))
        val merged =
            ConditionalLimitImporter.merge(
                listOf(ConditionalGroup(night, listOf(1, 2)), ConditionalGroup(night, listOf(3))),
                listOf(ConditionalGroup(rws, listOf(2, 3, 4))),
            )
        assertEquals(listOf(ConditionalGroup(night, listOf(1)), ConditionalGroup(rws, listOf(2, 3, 4))), merged)
    }
}
