package app.brumi.core.data

import app.brumi.core.data.network.JsonHttp
import app.brumi.core.data.routing.Polyline
import app.brumi.core.data.routing.RouteOptions
import app.brumi.core.data.routing.ValhallaRouter
import app.brumi.core.data.routing.ValhallaSpeedLimits
import app.brumi.core.data.search.PhotonPlaceSearch
import app.brumi.core.model.Country
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Maneuver
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RoutingAndSearchTest {
    private val server = MockWebServer()
    private val http = JsonHttp()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    @Test
    fun `lanes are read from the osrm output`() {
        val json =
            kotlinx.serialization.json.Json.parseToJsonElement(
                """
                {"routes":[{"legs":[{"steps":[{"intersections":[
                  {"location":[5.11,52.08]},
                  {"location":[5.12,52.09],"lanes":[
                    {"indications":["left"],"valid":false,"active":false},
                    {"indications":["straight","right"],"valid_indication":"right","valid":true,"active":true}]}
                ]}]}]}]}
                """,
            )
        val points =
            app.brumi.core.data.routing.ValhallaLanes
                .parse(json as kotlinx.serialization.json.JsonObject)
        assertEquals(1, points.size)
        assertEquals(GeoPoint(52.09, 5.12), points[0].point)
        assertEquals(
            listOf(
                app.brumi.core.model
                    .Lane(listOf(app.brumi.core.model.LaneDirection.LEFT), false),
                app.brumi.core.model.Lane(
                    listOf(app.brumi.core.model.LaneDirection.THROUGH, app.brumi.core.model.LaneDirection.RIGHT),
                    true,
                ),
            ),
            points[0].lanes,
        )
    }

    @Test
    fun `polyline with precision 6 decodes`() {
        // Encoded with precision 6: (38.5, -120.2), (40.7, -120.95), (43.252, -126.453)
        val points = Polyline.decode("_izlhA~rlgdF_{geC~ywl@_kwzCn`{nI", precision = 6)
        assertEquals(3, points.size)
        assertEquals(38.5, points[0].lat, 1e-6)
        assertEquals(-120.2, points[0].lon, 1e-6)
        assertEquals(43.252, points[2].lat, 1e-6)
        assertEquals(-126.453, points[2].lon, 1e-6)
    }

    @Test
    fun `a roundabout is one instruction with its exit and the road after it`() =
        runTest {
            server.enqueue(MockResponse.Builder().body(ROUNDABOUT).build())
            val router = ValhallaRouter(server.url("/").toString(), http)
            val route = router.route(GeoPoint(38.5, -120.2), Place("Thuis", "", GeoPoint(43.252, -126.453)))

            assertEquals(listOf(Maneuver.ROUNDABOUT, Maneuver.ARRIVE), route.maneuvers.map { it.maneuver })
            assertEquals(1, route.maneuvers[0].roundaboutExit)
            assertEquals("Schutstraat", route.maneuvers[0].road)
            assertEquals(320.0, route.maneuvers[0].lengthMeters, 0.1)
        }

    @Test
    fun `an exit taken from an ordinary road is a turn onto the motorway`() =
        runTest {
            server.enqueue(MockResponse.Builder().body(ONTO_MOTORWAY).build())
            val router = ValhallaRouter(server.url("/").toString(), http)
            val route = router.route(GeoPoint(38.5, -120.2), Place("Groningen", "", GeoPoint(43.252, -126.453)))

            val entry = route.maneuvers[1]
            assertEquals(Maneuver.RIGHT, entry.maneuver)
            assertTrue(entry.entersMotorway)
            assertEquals("A28", entry.road)
            assertEquals("Assen / Groningen", entry.towards)
            assertEquals(null, entry.exitNumber)
        }

    @Test
    fun `valhalla route is parsed into points and maneuvers`() =
        runTest {
            server.enqueue(MockResponse.Builder().body(VALHALLA).build())
            val router = ValhallaRouter(server.url("/").toString(), http)
            val route = router.route(GeoPoint(38.5, -120.2), Place("Werk", "", GeoPoint(43.252, -126.453)))

            assertEquals(3, route.points.size)
            assertEquals(4_200.0, route.lengthMeters, 0.1)
            assertEquals(
                listOf(Maneuver.STRAIGHT, Maneuver.EXIT_RIGHT, Maneuver.ARRIVE),
                route.maneuvers.map { it.maneuver },
            )
            val exit = route.maneuvers[1]
            assertEquals("16", exit.exitNumber)
            assertEquals("Houten", exit.towards)
            assertEquals("Afrit 16", exit.road)
            assertTrue(exit.onMotorway)
            assertTrue(
                server
                    .takeRequest()
                    .body!!
                    .utf8()
                    .contains("\"language\":\"nl-NL\""),
            )
        }

    @Test
    fun `polyline encoding round-trips`() {
        val points = listOf(GeoPoint(52.0894, 5.1101), GeoPoint(52.091234, 5.098765), GeoPoint(51.9, 5.3))
        val back = Polyline.decode(Polyline.encode(points))
        points.zip(back).forEach { (a, b) ->
            assertEquals(a.lat, b.lat, 1e-6)
            assertEquals(a.lon, b.lon, 1e-6)
        }
    }

    @Test
    fun `speed limits are laid out along the route`() =
        runTest {
            server.enqueue(MockResponse.Builder().body(SPEED_LIMITS).build())
            val limits = ValhallaSpeedLimits(server.url("/").toString(), http)
            val destination = Place("X", "", GeoPoint(52.1, 5.0))
            val profile =
                limits.along(
                    Route(listOf(GeoPoint(52.0, 5.0), destination.point), emptyList(), 0.0, 0.0, destination),
                )
            assertEquals(30, profile.limitAt(0.0))
            assertEquals(30, profile.limitAt(199.0))
            assertEquals(null, profile.limitAt(250.0))
            assertEquals(100, profile.limitAt(1_000.0))
            assertEquals(null, profile.limitAt(5_000.0))
            val body =
                server
                    .takeRequest()
                    .body!!
                    .utf8()
            assertTrue(body.contains("edge_walk"))
        }

    @Test
    fun `avoid settings and heading are sent to valhalla`() =
        runTest {
            server.enqueue(MockResponse.Builder().body(VALHALLA).build())
            val router = ValhallaRouter(server.url("/").toString(), http)
            router.route(
                GeoPoint(52.0, 5.0),
                Place("Werk", "", GeoPoint(52.1, 5.1)),
                RouteOptions(avoidMotorways = true, avoidFerries = true),
                heading = -90.0,
            )
            val body =
                server
                    .takeRequest()
                    .body!!
                    .utf8()
            assertTrue(body, body.contains("\"use_highways\":0.0"))
            assertTrue(body, body.contains("\"use_ferry\":0.0"))
            assertTrue(body, body.contains("\"use_tolls\":0.5"))
            assertTrue(body, body.contains("\"heading\":270.0"))
        }

    @Test
    fun `photon results are parsed and limited to the region`() =
        runTest {
            server.enqueue(MockResponse.Builder().body(PHOTON).build())
            val search = PhotonPlaceSearch(server.url("/").toString(), http)
            val places = search.search("Domplein", near = GeoPoint(52.09, 5.12))

            assertEquals(1, places.size)
            assertEquals("Domplein", places[0].name)
            assertEquals("3512 JC Utrecht, Nederland", places[0].detail)
            assertEquals(Country.NL, places[0].country)
            val path = server.takeRequest().target
            assertTrue(path.contains("bbox=${PhotonPlaceSearch.REGION_BBOX}"))
            assertTrue(path.contains("q=Domplein"))
        }

    private companion object {
        val SPEED_LIMITS =
            """{"edges":[{"speed_limit":30,"length":0.2},{"length":0.1},""" +
                """{"speed_limit":100,"length":1.5},{"speed_limit":255,"length":3.0}]}"""

        val VALHALLA =
            """
            {"trip":{"summary":{"length":4.2,"time":300},"legs":[{"shape":"_izlhA~rlgdF_{geC~ywl@_kwzCn`{nI","maneuvers":[
              {"type":1,"instruction":"Rijd naar het noorden.","street_names":["A12"],"begin_shape_index":0,"length":3.0,"time":200,
               "highway":true},
              {"type":20,"instruction":"Neem afrit 16.","begin_shape_index":1,"length":1.2,"time":100,"highway":true,
               "sign":{"exit_number_elements":[{"text":"16"}],"exit_toward_elements":[{"text":"Houten"}]}},
              {"type":4,"instruction":"U bent aangekomen.","begin_shape_index":2,"length":0,"time":0}
            ]}]}}
            """.trimIndent()

        /** A roundabout as Valhalla gives it: enter (with the exit count), then leave onto the road. */
        val ROUNDABOUT =
            """
            {"trip":{"summary":{"length":1,"time":60},"legs":[{"shape":"_izlhA~rlgdF_{geC~ywl@_kwzCn`{nI","maneuvers":[
              {"type":26,"instruction":"Ga de rotonde op en neem de 1e afslag naar Schutstraat.","roundabout_exit_count":1,
               "begin_shape_index":0,"length":0.02,"time":5},
              {"type":27,"instruction":"Verlaat de rotonde naar Schutstraat.","street_names":["Schutstraat"],
               "begin_shape_index":1,"length":0.3,"time":30},
              {"type":4,"instruction":"U bent aangekomen.","begin_shape_index":2,"length":0,"time":0}
            ]}]}}
            """.trimIndent()

        /** Onto the A28 at Hoogeveen, as Valhalla describes it: an "exit" from a town road. */
        val ONTO_MOTORWAY =
            """
            {"trip":{"summary":{"length":30,"time":1200},"legs":[{"shape":"_izlhA~rlgdF_{geC~ywl@_kwzCn`{nI","maneuvers":[
              {"type":27,"instruction":"Verlaat de rotonde naar Schutstraat.","street_names":["Schutstraat"],
               "begin_shape_index":0,"length":0.3,"time":30},
              {"type":20,"instruction":"Neem afslag 26 naar A28 richting Assen/Groningen.","street_names":["A28","E 232"],
               "begin_shape_index":1,"length":28.7,"time":1100,"highway":true,
               "sign":{"exit_number_elements":[{"text":"26"}],"exit_branch_elements":[{"text":"A28"}],
                       "exit_toward_elements":[{"text":"Assen"},{"text":"Groningen"}]}},
              {"type":4,"instruction":"U bent aangekomen.","begin_shape_index":2,"length":0,"time":0}
            ]}]}}
            """.trimIndent()

        val PHOTON =
            """
            {"type":"FeatureCollection","features":[
              {"geometry":{"type":"Point","coordinates":[5.1214,52.0907]},
               "properties":{"name":"Domplein","postcode":"3512 JC","city":"Utrecht","country":"Nederland","countrycode":"NL"}}
            ]}
            """.trimIndent()
    }

    @Test
    fun `jams to avoid become small excluded squares`() {
        val router =
            app.brumi.core.data.routing
                .ValhallaRouter(
                    "https://x",
                    app.brumi.core.data.network
                        .JsonHttp(),
                )
        val body =
            router.request(
                GeoPoint(52.0, 5.0),
                app.brumi.core.model
                    .Place("B", "", GeoPoint(52.1, 5.1)),
                app.brumi.core.data.routing
                    .RouteOptions(avoid = listOf(GeoPoint(52.05, 5.05))),
                null,
            )
        // Leaving now, so the routing server's live traffic counts.
        assertEquals("0", body["date_time"]!!.jsonObject["type"].toString())
        val square = body["exclude_polygons"]!!.jsonArray.single().jsonArray
        assertEquals(5, square.size)
        assertEquals(square.first(), square.last())
        assertNull(
            router.request(
                GeoPoint(52.0, 5.0),
                app.brumi.core.model
                    .Place("B", "", GeoPoint(52.1, 5.1)),
                app.brumi.core.data.routing
                    .RouteOptions(),
                null,
            )["exclude_polygons"],
        )
    }

    @Test
    fun `staying on the same motorway at a junction needs no instruction, a signed branch does`() {
        fun route(maneuvers: String) =
            ValhallaRouter.parse(
                Json
                    .parseToJsonElement(
                        """{"legs":[{"shape":"_izlhA~rlgdF_{geC~ywl@_kwzCn`{nI","maneuvers":[$maneuvers]}],"summary":{"length":30,"time":1200}}""",
                    ).jsonObject,
                Place("B", "", GeoPoint(52.1, 5.1)),
            )
        val on =
            """{"type":1,"street_names":["A12","E 35"],"begin_shape_index":0,"length":10,"time":400,
               "highway":true}"""
        val arrive = """{"type":4,"begin_shape_index":2,"length":0,"time":0}"""
        val keepLeft =
            """{"type":24,"street_names":["A12","E 35"],"begin_shape_index":1,"length":20,"time":800,"highway":true,
               "sign":{"exit_toward_elements":[{"text":"Arnhem"}]}}"""
        val stays = route("$on,$keepLeft,$arrive")
        assertEquals(listOf(Maneuver.STRAIGHT, Maneuver.ARRIVE), stays.maneuvers.map { it.maneuver })
        assertEquals(30.0 * 1000, stays.maneuvers.first().lengthMeters, 1.0)
        // Onto another motorway, a numbered exit or the parallel road: the instruction stays.
        val other = """{"type":24,"street_names":["A2"],"begin_shape_index":1,"length":20,"time":800,"highway":true}"""
        assertEquals(3, route("$on,$other,$arrive").maneuvers.size)
        val signed =
            """{"type":23,"street_names":["A12"],"begin_shape_index":1,"length":20,"time":800,"highway":true,
               "sign":{"exit_toward_elements":[{"text":"Parallelbaan"}]}}"""
        assertEquals(3, route("$on,$signed,$arrive").maneuvers.size)
    }

    @Test
    fun `road distances come from one matrix request`() =
        runTest {
            server.enqueue(
                MockResponse
                    .Builder()
                    .body(
                        """{"sources_to_targets":[[{"distance":12.34,"time":900,"to_index":0,"from_index":0},
                           {"distance":null,"time":null,"to_index":1,"from_index":0}]]}""",
                    ).build(),
            )
            val router = ValhallaRouter(server.url("/").toString(), http)
            val meters = router.roadDistances(GeoPoint(52.0, 5.0), listOf(GeoPoint(52.1, 5.1), GeoPoint(53.0, 6.0)))
            assertEquals(listOf(12_340, null), meters)
            assertEquals("/sources_to_targets", server.takeRequest().url.encodedPath)
        }
}
