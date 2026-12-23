package app.brumi.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PoiKindTest {
    @Test
    fun `stored and read back, also none at all and with something unknown in it`() {
        val some = setOf(PoiKind.PARKING, PoiKind.TOILETS)
        assertEquals(some, PoiKind.decode(PoiKind.encode(some)))
        assertEquals(some, PoiKind.decode("parkeren,later,toiletten"))
        assertEquals(emptySet<PoiKind>(), PoiKind.decode(PoiKind.encode(emptySet())))
    }
}
