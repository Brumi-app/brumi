package app.brumi.core.data

import app.brumi.core.data.routing.BrumiConditionalLimits
import app.brumi.core.data.routing.ValhallaSpeedLimits
import app.brumi.core.model.TimedLimit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class ConditionalLimitsTest {
    @Test
    fun `matrix signs only above motorways, expressways and ramps`() {
        val profile =
            ValhallaSpeedLimits.parse(
                Json
                    .parseToJsonElement(
                        """{"edges":[{"road_class":"secondary","use":"road","length":1.0},
                          {"road_class":"secondary","use":"ramp","length":1.0},
                          {"road_class":"motorway","use":"road","length":1.0},
                          {"road_class":"trunk","use":"road","length":1.0}]}""",
                    ).jsonObject,
            )
        assertEquals(listOf(false, true, true, true), listOf(500.0, 1_500.0, 2_500.0, 3_500.0).map(profile::signsAt))
        assertEquals(
            listOf(false, false, true, false),
            listOf(500.0, 1_500.0, 2_500.0, 3_500.0).map(profile::mainMotorwayAt),
        )
    }

    @Test
    fun `night limit from the server table applies on the matching ways`() {
        val table =
            BrumiConditionalLimits.parse(
                Json.parseToJsonElement(
                    """{"groups":[{"rules":[{"kmh":130,"days":127,"from":1140,"to":360}],"ways":[6928052]},
                       {"rules":[{"days":96,"from":0,"to":1440}],"ways":[42]}],"updatedAt":1}""",
                ),
            )
        assertEquals(listOf(TimedLimit(130, 127, 1140, 360)), table[6928052])
        assertEquals(listOf(TimedLimit(null, 96, 0, 1440)), table[42])

        val profile =
            ValhallaSpeedLimits.parse(
                Json
                    .parseToJsonElement(
                        """{"edges":[{"speed_limit":100,"way_id":6928052,"length":1.0},{"speed_limit":100,"way_id":7,"length":1.0}]}""",
                    ).jsonObject,
                table,
            )
        // Monday 2026-12-07.
        val noon = LocalDateTime.of(2026, 12, 7, 12, 0)
        val evening = LocalDateTime.of(2026, 12, 7, 20, 0)
        assertEquals(100, profile.limitAt(500.0, noon))
        assertEquals(130, profile.limitAt(500.0, evening))
        assertEquals(100, profile.limitAt(1500.0, evening))
    }

    @Test
    fun `dutch motorways are 100 by day, also where the map only knows 130`() {
        val profile =
            ValhallaSpeedLimits.parse(
                Json
                    .parseToJsonElement(
                        """{"admins":[{"country_code":"NL"},{"country_code":"DE"}],"edges":[
                          {"speed_limit":130,"road_class":"motorway","length":1.0,"end_node":{"admin_index":0}},
                          {"speed_limit":80,"road_class":"motorway","length":1.0,"end_node":{"admin_index":0}},
                          {"speed_limit":100,"road_class":"trunk","length":1.0,"end_node":{"admin_index":0}},
                          {"speed_limit":130,"road_class":"motorway","length":1.0,"end_node":{"admin_index":1}}]}""",
                    ).jsonObject,
            )
        val morning = LocalDateTime.of(2026, 12, 10, 8, 0)
        val night = LocalDateTime.of(2026, 12, 10, 22, 0)
        assertEquals(100, profile.limitAt(500.0, morning))
        assertEquals(130, profile.limitAt(500.0, night))
        assertEquals(80, profile.limitAt(1_500.0, morning))
        assertEquals(100, profile.limitAt(2_500.0, morning))
        assertEquals(130, profile.limitAt(3_500.0, morning))
    }

    @Test
    fun `official limits of rijkswaterstaat win over the dutch day rule`() {
        // RWS: 80 all day on a motorway OSM has at 130; and 100 by day, 120 at night.
        val table =
            mapOf(
                1L to listOf(TimedLimit(80, 127, 0, 1440)),
                2L to listOf(TimedLimit(100, 127, 360, 1140), TimedLimit(120, 127, 0, 1440)),
            )
        val profile =
            ValhallaSpeedLimits.parse(
                Json
                    .parseToJsonElement(
                        """{"admins":[{"country_code":"NL"}],"edges":[
                          {"speed_limit":130,"way_id":1,"road_class":"motorway","length":1.0,"end_node":{"admin_index":0}},
                          {"speed_limit":130,"way_id":2,"road_class":"motorway","length":1.0,"end_node":{"admin_index":0}}]}""",
                    ).jsonObject,
                table,
            )
        val morning = LocalDateTime.of(2026, 12, 10, 8, 0)
        val night = LocalDateTime.of(2026, 12, 10, 22, 0)
        assertEquals(80, profile.limitAt(500.0, morning))
        assertEquals(80, profile.limitAt(500.0, night))
        assertEquals(100, profile.limitAt(1_500.0, morning))
        assertEquals(120, profile.limitAt(1_500.0, night))
    }

    @Test
    fun `a lorry sees its own limit, also on the autobahn without one and under a time rule`() {
        val profile =
            ValhallaSpeedLimits.parse(
                Json
                    .parseToJsonElement(
                        """{"admins":[{"country_code":"NL"},{"country_code":"DE"}],"edges":[
                          {"speed_limit":130,"road_class":"motorway","length":1.0,"end_node":{"admin_index":0}},
                          {"speed_limit":250,"road_class":"motorway","length":1.0,"end_node":{"admin_index":1}},
                          {"speed_limit":100,"road_class":"primary","length":1.0,"end_node":{"admin_index":1}}]}""",
                    ).jsonObject,
            )
        val lorry =
            app.brumi.core.model
                .Vehicle("t", "DAF", type = app.brumi.core.model.VehicleType.TRUCK)
        val morning = LocalDateTime.of(2026, 12, 10, 8, 0)
        assertEquals(100, profile.limitAt(500.0, morning))
        assertNull(profile.limitAt(1_500.0, morning))
        val forLorry = profile.forVehicle(lorry)
        assertEquals(80, forLorry.limitAt(500.0, morning))
        assertEquals(80, forLorry.limitAt(1_500.0, morning))
        assertEquals(60, forLorry.limitAt(2_500.0, morning))
    }

    @Test
    fun `a route ending on a parking lot arrives where the lot begins`() {
        fun parse(
            edges: String,
        ) = ValhallaSpeedLimits.parse(Json.parseToJsonElement("""{"edges":[$edges]}""").jsonObject)
        val lot =
            parse(
                """{"use":"road","length":1.0},{"use":"parking_aisle","length":0.05},{"use":"road","length":0.1},
                  {"use":"parking_aisle","length":0.04},{"use":"parking_aisle","length":0.03}""",
            )
        assertEquals(1_150.0, lot.parkingFromMeters!!, 0.1)
        assertNull(
            parse(
                """{"use":"road","length":1.0},{"use":"parking_aisle","length":0.05},{"use":"road","length":0.1}""",
            ).parkingFromMeters,
        )
        assertNull(parse("""{"use":"road","length":1.0},{"use":"parking_aisle","length":0.6}""").parkingFromMeters)
    }
}
