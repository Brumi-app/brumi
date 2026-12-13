package app.brumi.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleTest {
    private val here = GeoPoint(52.0, 5.0)
    private val fast = MapPlace("c1", PlaceKind.CHARGING, here, "Fastned", connectors = mapOf(Connector.CCS2 to 300))
    private val street =
        MapPlace("c2", PlaceKind.CHARGING, here, "Vattenfall", connectors = mapOf(Connector.TYPE2 to 11))
    private val chademo = MapPlace("c3", PlaceKind.CHARGING, here, "X", connectors = mapOf(Connector.CHADEMO to 50))
    private val shell = MapPlace("f1", PlaceKind.FUEL, here, "Shell", fuels = setOf(FuelType.PETROL, FuelType.DIESEL))
    private val lpg = MapPlace("f2", PlaceKind.FUEL, here, "LPG", fuels = setOf(FuelType.LPG))
    private val unknown = MapPlace("f3", PlaceKind.FUEL, here, "Tango")

    @Test
    fun `no drive given shows everything`() {
        val v = Vehicle("v", "Auto")
        listOf(fast, street, chademo, shell, lpg, unknown).forEach { assertTrue(v.canUse(it)) }
    }

    @Test
    fun `electric car with CCS uses CCS and type 2, not CHAdeMO or fuel`() {
        val v = Vehicle("v", "EV", drive = Drive.ELECTRIC, plugs = setOf(Connector.CCS2))
        assertTrue(v.canUse(fast))
        assertTrue(v.canUse(street))
        assertFalse(v.canUse(chademo))
        assertFalse(v.canUse(shell))
    }

    @Test
    fun `electric car without plugs uses every charger`() {
        val v = Vehicle("v", "EV", drive = Drive.ELECTRIC)
        assertTrue(v.canUse(chademo))
        assertFalse(v.canUse(unknown))
    }

    @Test
    fun `fuel car uses stations with its fuel, unknown ones only for petrol and diesel`() {
        val diesel = Vehicle("v", "Busje", drive = Drive.DIESEL)
        assertTrue(diesel.canUse(shell))
        assertTrue(diesel.canUse(unknown))
        assertFalse(diesel.canUse(lpg))
        assertFalse(diesel.canUse(fast))
        val gas = Vehicle("v", "LPG", drive = Drive.LPG)
        assertTrue(gas.canUse(lpg))
        assertFalse(gas.canUse(unknown))
    }

    @Test
    fun `plug-in hybrid charges and tanks petrol`() {
        val v = Vehicle("v", "PHEV", drive = Drive.PLUGIN_HYBRID, plugs = setOf(Connector.TYPE2))
        assertTrue(v.canUse(street))
        assertFalse(v.canUse(fast))
        assertTrue(v.canUse(shell))
        assertFalse(v.canUse(lpg))
    }

    @Test
    fun `size summary and route speed`() {
        val camper = Vehicle("c", "Camper", type = VehicleType.CAMPER, heightM = 3.1, weightT = 4.25, trailer = true)
        assertEquals("3,1 m hoog · 4,25 t · aanhanger", camper.sizeSummary)
        assertEquals(80, camper.maxSpeedKmh)
        assertEquals(90, Vehicle("a", "Golf", trailer = true).maxSpeedKmh)
        assertEquals(80, Vehicle("t", "DAF", type = VehicleType.TRUCK).maxSpeedKmh)
        assertEquals(null, Vehicle("a", "Golf", type = VehicleType.CAR).maxSpeedKmh)
        assertFalse(Vehicle("a", "Golf", type = VehicleType.CAMPER).routesDifferently)
        assertTrue(Vehicle("t", "DAF", type = VehicleType.TRUCK).routesDifferently)
        assertEquals("2,55", 2.55.formatSize())
        assertEquals("4", 4.0.formatSize())
    }
}
