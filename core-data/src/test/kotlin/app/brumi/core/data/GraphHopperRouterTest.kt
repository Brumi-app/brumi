package app.brumi.core.data

import app.brumi.core.data.network.JsonHttp
import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.routing.CombinedRouter
import app.brumi.core.data.routing.CurvyLevel
import app.brumi.core.data.routing.GraphHopperRouter
import app.brumi.core.data.routing.RouteOptions
import app.brumi.core.data.routing.RoutePreference
import app.brumi.core.data.routing.Router
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Maneuver
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphHopperRouterTest {
    private val place = Place("Hohe Acht", "Eifel", GeoPoint(50.38, 7.0))

    private val path =
        Json
            .parseToJsonElement(
                """
                {"distance": 12500.0, "time": 900000,
                 "points": {"coordinates": [[6.90, 50.30], [6.92, 50.31], [6.95, 50.33], [6.98, 50.36], [7.0, 50.38]]},
                 "details": {"road_class": [[0, 2, "secondary"], [2, 4, "motorway"], [4, 4, "tertiary"]]},
                 "instructions": [
                   {"sign": 0, "text": "Ga verder op L10", "street_name": "L10", "distance": 3000, "time": 200000, "interval": [0, 1]},
                   {"sign": 6, "exit_number": 2, "text": "Neem de 2e afslag", "street_name": "B412", "distance": 4000, "time": 300000, "interval": [1, 2]},
                   {"sign": -6, "text": "Verlaat de rotonde", "distance": 0, "time": 0, "interval": [2, 2]},
                   {"sign": 2, "text": "Sla rechtsaf naar A61", "street_ref": "A61", "street_name": "", "distance": 5500, "time": 400000, "interval": [2, 4]},
                   {"sign": 4, "text": "Bestemming bereikt", "distance": 0, "time": 0, "interval": [4, 4]}
                 ]}
                """.trimIndent(),
            ).jsonObject

    @Test
    fun `instructions become the route model`() {
        val route = GraphHopperRouter.parse(path, place)
        assertEquals(5, route.points.size)
        assertEquals(GeoPoint(50.30, 6.90), route.points.first())
        assertEquals(12_500.0, route.lengthMeters, 0.1)
        assertEquals(900.0, route.durationSeconds, 0.1)
        assertEquals(
            listOf(Maneuver.STRAIGHT, Maneuver.ROUNDABOUT, Maneuver.RIGHT, Maneuver.ARRIVE),
            route.maneuvers.map { it.maneuver },
        )
        assertEquals(2, route.maneuvers[1].roundaboutExit)
        assertEquals(2, route.maneuvers[1].exitShapeIndex)
        assertEquals("A61", route.maneuvers[2].road)
        assertTrue(route.maneuvers[2].onMotorway)
        assertTrue(route.maneuvers[2].entersMotorway)
        assertFalse(route.maneuvers[0].onMotorway)
        assertEquals("Hohe Acht", route.maneuvers[3].road)
    }

    @Test
    fun `the curvy profile, and the driver's wishes as a lower priority`() {
        val request =
            GraphHopperRouter("https://x", JsonHttp())
                .request(
                    GeoPoint(50.3, 6.9),
                    place,
                    RouteOptions(avoidMotorways = true, avoidTolls = true, curvyLevel = CurvyLevel.LIGHT),
                    heading = 90.0,
                )
        assertEquals("curvy", request["profile"]?.jsonPrimitive?.content)
        assertEquals(2, request["points"]?.jsonArray?.size)
        assertEquals(1, request["headings"]?.jsonArray?.size)
        val priority =
            request["custom_model"]
                ?.jsonObject
                ?.get("priority")
                ?.jsonArray
                .orEmpty()
        assertEquals(
            listOf("road_class == MOTORWAY", "toll != NO"),
            priority.map {
                it.jsonObject["if"]?.jsonPrimitive?.content
            },
        )
    }

    @Test
    fun `a higher level gives straight and big roads less room and the detour more`() {
        fun model(level: CurvyLevel) =
            GraphHopperRouter("https://x", JsonHttp())
                .request(GeoPoint(50.3, 6.9), place, RouteOptions(curvyLevel = level), heading = null)["custom_model"]
                ?.jsonObject
        val models = CurvyLevel.entries.map(::model)
        val influence =
            models.map {
                it
                    ?.get("distance_influence")
                    ?.jsonPrimitive
                    ?.content
                    ?.toInt()
            }
        assertEquals(influence.sortedByDescending { it }, influence)
        val rules = models.map { it?.get("priority")?.jsonArray?.size ?: 0 }
        assertEquals(rules.sorted(), rules)
        assertEquals(
            "curvature > 0.85",
            models
                .last()
                ?.get("priority")
                ?.jsonArray
                ?.last()
                ?.jsonObject
                ?.get("else_if")
                ?.jsonPrimitive
                ?.content,
        )
    }

    @Test
    fun `curvy routes fall back to the main router when GraphHopper fails`() =
        runTest {
            val scenic = Route(emptyList(), emptyList(), 1.0, 1.0, place)
            val main = FixedRouter(scenic)
            val failing =
                object : Router {
                    override suspend fun routes(
                        from: GeoPoint,
                        to: Place,
                        options: RouteOptions,
                        heading: Double?,
                        alternates: Int,
                    ): List<Route> = throw ServiceException("weg")
                }
            val router = CombinedRouter(main, failing)
            assertTrue(router.hasCurvy)
            assertSame(
                scenic,
                router.route(GeoPoint(50.3, 6.9), place, RouteOptions(preference = RoutePreference.CURVY)),
            )
            assertFalse(CombinedRouter(main, null).hasCurvy)
        }

    @Test
    fun `a vehicle with a size never gets GraphHopper's curvy route, which does not know it`() =
        runTest {
            val scenic = Route(emptyList(), emptyList(), 1.0, 1.0, place)
            val curvy = Route(emptyList(), emptyList(), 2.0, 2.0, place)
            val router = CombinedRouter(FixedRouter(scenic), FixedRouter(curvy))
            val caravan =
                app.brumi.core.model
                    .Vehicle("c", "Golf", trailer = true)
            val options = RouteOptions(preference = RoutePreference.CURVY, vehicle = caravan)
            assertSame(scenic, router.route(GeoPoint(50.3, 6.9), place, options))
            assertSame(curvy, router.route(GeoPoint(50.3, 6.9), place, options.copy(vehicle = null)))
        }

    private class FixedRouter(val route: Route) : Router {
        override suspend fun routes(
            from: GeoPoint,
            to: Place,
            options: RouteOptions,
            heading: Double?,
            alternates: Int,
        ) = listOf(route)
    }
}
