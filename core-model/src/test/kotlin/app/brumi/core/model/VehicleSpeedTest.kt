package app.brumi.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VehicleSpeedTest {
    private val car = Vehicle("a", "Golf", type = VehicleType.CAR)
    private val caravan = car.copy(trailer = true)
    private val lorry = Vehicle("t", "DAF", type = VehicleType.TRUCK)
    private val lightLorry = lorry.copy(weightT = 7.0)
    private val camper = Vehicle("c", "Camper", type = VehicleType.CAMPER, weightT = 4.5)
    private val bus = Vehicle("b", "Bus", type = VehicleType.BUS)

    @Test
    fun `an ordinary car has no limit of its own`() {
        listOf("NL", "BE", "LU", "DE").forEach { c ->
            RoadKind.entries.forEach { assertNull(car.speedCap(c, it)) }
        }
    }

    @Test
    fun `car with caravan`() {
        assertEquals(90, caravan.speedCap("NL", RoadKind.MOTORWAY))
        assertEquals(80, caravan.speedCap("NL", RoadKind.OTHER))
        assertEquals(80, caravan.speedCap("DE", RoadKind.MOTORWAY))
        assertEquals(100, caravan.copy(tempo100 = true).speedCap("DE", RoadKind.MOTORWAY))
        assertEquals(80, caravan.copy(tempo100 = true).speedCap("DE", RoadKind.OTHER))
        assertEquals(90, caravan.copy(tempo100 = true).speedCap("NL", RoadKind.MOTORWAY))
        assertNull(caravan.speedCap("BE", RoadKind.MOTORWAY))
        assertEquals(75, caravan.speedCap("LU", RoadKind.OTHER))
    }

    @Test
    fun `lorries by weight, unknown weight counts as heavy`() {
        assertEquals(80, lorry.speedCap("NL", RoadKind.MOTORWAY))
        assertEquals(60, lorry.speedCap("DE", RoadKind.OTHER))
        assertEquals(80, lightLorry.speedCap("DE", RoadKind.OTHER))
        assertEquals(60, lorry.speedCap("BE", RoadKind.OTHER))
        assertEquals(90, lightLorry.speedCap("BE", RoadKind.OTHER))
        assertEquals(90, lorry.speedCap("BE", RoadKind.MOTORWAY))
        assertEquals(90, lorry.speedCap("LU", RoadKind.MOTORWAY))
    }

    @Test
    fun `heavy camper and bus`() {
        assertEquals(100, camper.speedCap("DE", RoadKind.MOTORWAY))
        assertEquals(80, camper.speedCap("DE", RoadKind.OTHER))
        assertEquals(60, camper.copy(trailer = true).speedCap("DE", RoadKind.OTHER))
        // A camper works like a van: up to 3.5 t it is a car, above it a vehicle over 3.5 t.
        assertEquals(80, camper.speedCap("NL", RoadKind.MOTORWAY))
        assertNull(camper.copy(weightT = 3.5).speedCap("NL", RoadKind.MOTORWAY))
        assertEquals(90, camper.copy(weightT = 3.5, trailer = true).speedCap("NL", RoadKind.MOTORWAY))
        assertEquals(80, bus.speedCap("NL", RoadKind.MOTORWAY))
        assertEquals(100, bus.copy(tempo100 = true).speedCap("NL", RoadKind.MOTORWAY))
        assertEquals(100, bus.copy(tempo100 = true).speedCap("DE", RoadKind.EXPRESSWAY))
        assertEquals(90, bus.speedCap("BE", RoadKind.MOTORWAY))
        assertEquals(75, bus.speedCap("BE", RoadKind.OTHER))
        assertNull(bus.speedCap("FR", RoadKind.MOTORWAY))
    }

    @Test
    fun `the profile shows the lower limit, and the cap on a motorway without one`() {
        val profile =
            SpeedProfile(
                doubleArrayOf(0.0, 100.0, 200.0, 300.0),
                listOf(130, null, 50, null),
                roads =
                    listOf(
                        "NL" to RoadKind.MOTORWAY,
                        "DE" to RoadKind.MOTORWAY,
                        "DE" to RoadKind.OTHER,
                        "DE" to RoadKind.OTHER,
                    ),
            )
        assertEquals(130, profile.forVehicle(car).limitAt(50.0))
        val forLorry = profile.forVehicle(lorry)
        assertEquals(80, forLorry.limitAt(50.0))
        assertEquals(80, forLorry.limitAt(150.0))
        assertEquals(50, forLorry.limitAt(250.0))
        assertNull(forLorry.limitAt(350.0))
        assertEquals(200.0 to 50, forLorry.nextChange(50.0, 500.0))
    }
}
