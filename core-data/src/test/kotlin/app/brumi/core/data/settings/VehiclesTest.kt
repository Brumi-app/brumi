package app.brumi.core.data.settings

import app.brumi.core.model.Vehicle
import app.brumi.core.model.VehicleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VehiclesTest {
    @Test
    fun `sizes, trailer and dangerous goods are kept`() {
        val lorry =
            Vehicle(
                "t",
                "DAF",
                type = VehicleType.TRUCK,
                heightM = 3.95,
                widthM = 2.55,
                lengthM = 16.5,
                weightT = 32.0,
                axleLoadT = 10.0,
                hazmat = true,
                tripWeightT = 27.5,
                tripHeightM = 4.0,
            )
        val caravan = Vehicle("c", "Golf", type = VehicleType.CAR, lengthM = 11.0, trailer = true, tempo100 = true)
        assertEquals(listOf(lorry, caravan), decodeVehicles(encodeVehicles(listOf(lorry, caravan))))
    }

    @Test
    fun `only a vehicle that routes differently goes along with the route`() {
        val car = Vehicle("a", "Auto", type = VehicleType.CAR)
        val camper = Vehicle("b", "Camper", type = VehicleType.CAMPER, heightM = 3.1)
        assertNull(AppSettings(vehicles = listOf(car), activeVehicleId = "a").routeOptions.vehicle)
        assertEquals(camper, AppSettings(vehicles = listOf(camper), activeVehicleId = "b").routeOptions.vehicle)
    }
}
