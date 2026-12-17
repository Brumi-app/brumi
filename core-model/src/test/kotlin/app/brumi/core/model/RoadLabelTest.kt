package app.brumi.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoadLabelTest {
    private fun label(
        road: String,
        vararg names: String,
    ) = RouteManeuver(Maneuver.STRAIGHT, 0, road, streetNames = names.toList()).roadLabel

    @Test
    fun `number and name of the road you are on`() {
        assertEquals("N371 · Hoogeveenseweg", label("Hoogeveenseweg", "Hoogeveenseweg", "N371"))
        assertEquals("A28", label("A28", "A28"))
        assertEquals("B 56 · Bonner Straße", label("B 56", "B 56", "Bonner Straße"))
        assertEquals("Stationsweg", label("Stationsweg", "Stationsweg"))
    }

    @Test
    fun `exits and direction signs are no road name`() {
        assertNull(label("Afrit 16", "Afrit 16"))
        // Without street names the road field is a sign ("Utrecht"), not the road you are on.
        assertNull(label("Utrecht"))
    }
}
