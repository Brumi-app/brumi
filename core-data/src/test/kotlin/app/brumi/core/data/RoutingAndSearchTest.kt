package app.brumi.core.data

import app.brumi.core.data.network.JsonHttp
import app.brumi.core.data.routing.Polyline
import app.brumi.core.data.routing.RouteOptions
import app.brumi.core.data.routing.RoutePreference
import app.brumi.core.data.routing.ValhallaRouter
import app.brumi.core.data.routing.ValhallaSpeedLimits
import app.brumi.core.data.routing.capSpeed
import app.brumi.core.data.routing.topSpeed
import app.brumi.core.data.search.PhotonPlaceSearch
import app.brumi.core.model.Country
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Maneuver
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import app.brumi.core.model.RouteManeuver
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
                  {"location":[5.115,52.085],"entry":[false,true],"lanes":[
                    {"indications":["left"],"active":false},{"indications":["straight"],"active":true}]},
                  {"location":[5.12,52.09],"entry":[false,true,true],"lanes":[
                    {"indications":["left"],"valid":false,"active":false},
                    {"indications":["straight","right"],"valid_indication":"right","valid":true,"active":true}]}
                ]}]}]}]}
                """,
            )
        val points =
            app.brumi.core.data.routing.ValhallaLanes
                .parse(json as kotlinx.serialization.json.JsonObject)
        assertEquals(listOf(false, true), points.map { it.junction })
        assertEquals(GeoPoint(52.09, 5.12), points[1].point)
        assertEquals(
            listOf(
                app.brumi.core.model
                    .Lane(listOf(app.brumi.core.model.LaneDirection.LEFT), false),
                app.brumi.core.model.Lane(
                    listOf(app.brumi.core.model.LaneDirection.THROUGH, app.brumi.core.model.LaneDirection.RIGHT),
                    true,
                ),
            ),
            points[1].lanes,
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
            // The instruction stays while driving round, until the exit at point 1.
            assertEquals(1, route.maneuvers[0].exitShapeIndex)
            // Under the map: the road after the roundabout.
            assertEquals("Schutstraat", route.maneuvers[0].roadLabel)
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
    fun `a lorry is routed as a lorry with its size, unknown sizes as the largest european lorry`() {
        val router = ValhallaRouter("https://x", http)
        val lorry =
            app.brumi.core.model.Vehicle(
                "t",
                "DAF",
                "BX-12-YZ",
                app.brumi.core.model.VehicleType.TRUCK,
                heightM = 3.8,
                weightT = 18.0,
                hazmat = true,
            )
        val body =
            router.request(
                GeoPoint(52.0, 5.0),
                Place("B", "", GeoPoint(52.1, 5.1)),
                RouteOptions(vehicle = lorry),
                null,
            )
        assertEquals("\"truck\"", body["costing"].toString())
        val truck = body["costing_options"]!!.jsonObject["truck"]!!.jsonObject
        assertEquals("3.8", truck["height"].toString())
        assertEquals("18.0", truck["weight"].toString())
        assertEquals("2.55", truck["width"].toString())
        assertEquals("18.75", truck["length"].toString())
        assertEquals("11.5", truck["axle_load"].toString())
        assertEquals("true", truck["hazmat"].toString())
        // Never a top_speed: Valhalla then misses obvious routes. The 80 km/h goes into the times instead.
        assertNull(truck["top_speed"])
        assertEquals(80, topSpeed(RouteOptions(vehicle = lorry)))
        // This trip's weight and height win over the vehicle's own.
        val loaded =
            router
                .request(
                    GeoPoint(52.0, 5.0),
                    Place("B", "", GeoPoint(52.1, 5.1)),
                    RouteOptions(vehicle = lorry.copy(tripWeightT = 12.0, tripHeightM = 4.2)),
                    null,
                )["costing_options"]!!
                .jsonObject["truck"]!!
                .jsonObject
        assertEquals("12.0", loaded["weight"].toString())
        assertEquals("4.2", loaded["height"].toString())
        // The licence plate and the description never go to the routing server.
        assertTrue(!body.toString().contains("BX-12-YZ") && !body.toString().contains("DAF"))
    }

    @Test
    fun `a car with a caravan keeps its own sizes and drives 90, an ordinary car sends none`() {
        val router = ValhallaRouter("https://x", http)
        val caravan =
            app.brumi.core.model.Vehicle(
                "c",
                "Golf",
                type = app.brumi.core.model.VehicleType.CAR,
                lengthM = 11.0,
                trailer = true,
            )
        val to = Place("B", "", GeoPoint(52.1, 5.1))
        val body = router.request(GeoPoint(52.0, 5.0), to, RouteOptions(vehicle = caravan), null)
        assertEquals("\"auto\"", body["costing"].toString())
        val auto = body["costing_options"]!!.jsonObject["auto"]!!.jsonObject
        assertEquals("11.0", auto["length"].toString())
        assertNull(auto["top_speed"])
        assertEquals(90, topSpeed(RouteOptions(vehicle = caravan)))
        assertNull(auto["height"])
        assertNull(auto["weight"])
        // Economical stays at the slower of the two.
        val eco = RoutePreference.ECO
        assertEquals(90, topSpeed(RouteOptions(vehicle = caravan, preference = eco)))
        assertEquals(100, topSpeed(RouteOptions(preference = eco)))
        val plain = router.request(GeoPoint(52.0, 5.0), to, RouteOptions(), null)
        val plainAuto = plain["costing_options"]!!.jsonObject["auto"]!!.jsonObject
        assertNull(plainAuto["top_speed"])
        assertNull(topSpeed(RouteOptions()))
        assertNull(plainAuto["length"])
    }

    @Test
    fun `the basic routes are sensible - shortest weighs distance, not the straightest line`() {
        val router = ValhallaRouter("https://x", http)
        val to = Place("B", "", GeoPoint(52.1, 5.1))

        fun opts(p: RoutePreference, vehicle: app.brumi.core.model.Vehicle? = null) =
            router
                .request(
                    GeoPoint(52.0, 5.0),
                    to,
                    RouteOptions(preference = p, vehicle = vehicle),
                    null,
                )["costing_options"]!!
                .jsonObject
                .values
                .single()
                .jsonObject
        val shortest = opts(RoutePreference.SHORTEST)
        assertNull(shortest["shortest"])
        assertEquals("0.9", shortest["use_distance"].toString())
        assertEquals("30", shortest["maneuver_penalty"].toString())
        val fastest = opts(RoutePreference.FASTEST)
        assertNull(fastest["use_distance"])
        assertNull(fastest["maneuver_penalty"])
        assertEquals("0.6", opts(RoutePreference.ECO)["use_distance"].toString())
        assertNull(opts(RoutePreference.ECO)["maneuver_penalty"])
        val lorry =
            app.brumi.core.model
                .Vehicle("t", "", type = app.brumi.core.model.VehicleType.TRUCK)
        assertEquals("30", opts(RoutePreference.ECO, lorry)["maneuver_penalty"].toString())
        val tourist = opts(RoutePreference.TOURIST)
        assertEquals("0.2", tourist["use_highways"].toString())
        assertEquals("30", tourist["maneuver_penalty"].toString())
    }

    @Test
    fun `capped times, a stretch the router counted faster takes as long as the top speed allows`() {
        val to = Place("B", "", GeoPoint(52.1, 5.1))
        val route =
            Route(
                listOf(GeoPoint(52.0, 5.0), GeoPoint(52.1, 5.1)),
                listOf(
                    // 10 km of motorway in 5 min (120 km/h), then 2 km in town in 4 min (30 km/h).
                    RouteManeuver(Maneuver.STRAIGHT, 0, "A28", lengthMeters = 10_000.0, durationSeconds = 300.0),
                    RouteManeuver(Maneuver.RIGHT, 1, "Stad", lengthMeters = 2_000.0, durationSeconds = 240.0),
                ),
                12_000.0,
                540.0,
                to,
            )
        val capped = route.capSpeed(80)
        assertEquals(450.0, capped.maneuvers[0].durationSeconds, 0.1)
        assertEquals(240.0, capped.maneuvers[1].durationSeconds, 0.1)
        assertEquals(690.0, capped.durationSeconds, 0.1)
    }

    @Test
    fun `photon results are parsed and limited to the region`() =
        runTest {
            // One search nationwide, one close by: the same Domplein twice is one result.
            repeat(2) { server.enqueue(MockResponse.Builder().body(PHOTON).build()) }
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
