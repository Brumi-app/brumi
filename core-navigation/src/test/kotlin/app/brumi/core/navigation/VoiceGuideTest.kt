package app.brumi.core.navigation

import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Lane
import app.brumi.core.model.LaneDirection
import app.brumi.core.model.Maneuver
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import app.brumi.core.model.RouteManeuver
import app.brumi.core.model.StreetSide
import app.brumi.core.model.VoiceDetail
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceGuideTest {
    // 1.5 km north, right turn, 120 m east, left turn, 400 m north to the destination.
    private val mPerLat = 111_195.0
    private val a = GeoPoint(52.0, 5.0)
    private val b = GeoPoint(52.0 + 1_500 / mPerLat, 5.0)
    private val c = GeoPoint(b.lat, 5.0 + 120 / (mPerLat * Math.cos(Math.toRadians(b.lat))))
    private val d = GeoPoint(c.lat + 400 / mPerLat, c.lon)
    private val route =
        Route(
            points = listOf(a, b, c, d),
            maneuvers =
                listOf(
                    RouteManeuver(Maneuver.STRAIGHT, 0, "Stationsweg", lengthMeters = 1_500.0, durationSeconds = 108.0),
                    RouteManeuver(Maneuver.RIGHT, 1, "Domstraat", lengthMeters = 120.0, durationSeconds = 20.0),
                    RouteManeuver(Maneuver.LEFT, 2, "Oudegracht", lengthMeters = 400.0, durationSeconds = 50.0),
                    RouteManeuver(Maneuver.ARRIVE, 3, ""),
                ),
            lengthMeters = 2_020.0,
            durationSeconds = 178.0,
            destination = Place("Werk", "", d),
        )

    @Test
    fun `a drive along the route gets a sensible series of prompts`() {
        val engine = NavigationEngine(route)
        val guide = VoiceGuide(route)
        val fixes = runBlocking { RouteSimulator(route, speedUp = 1.0, tickMillis = 0).fixes().toList() }
        val prompts = fixes.mapNotNull { guide.next(engine.update(it)) }
        assertEquals(
            listOf(
                "Volg de route. Over 1,5 kilometer, sla rechtsaf naar Domstraat.",
                "Over 150 meter, sla rechtsaf naar Domstraat, en daarna sla linksaf naar Oudegracht.",
                "Sla nu rechtsaf naar Domstraat, en daarna sla linksaf naar Oudegracht.",
                "Sla nu linksaf naar Oudegracht.",
                "Over 150 meter, bereik je je bestemming.",
                "Je nadert je bestemming.",
                "Je bent gearriveerd bij Werk.",
            ),
            prompts,
        )
    }

    @Test
    fun `a distance is said in fifties or hundreds, and where it is that far`() {
        val engine = NavigationEngine(route)
        val guide = VoiceGuide(route)
        val fixes = runBlocking { RouteSimulator(route, speedUp = 1.0, tickMillis = 0).fixes().toList() }
        val said =
            fixes.mapNotNull { fix ->
                val u = engine.update(fix)
                guide.next(u)?.let { it to u.distanceToManeuverMeters }
            }
        val distances = Regex("""Over (\d+) meter""")
        said.forEach { (text, left) ->
            val meters =
                distances
                    .find(text)
                    ?.groupValues
                    ?.get(1)
                    ?.toInt() ?: return@forEach
            assertEquals(text, 0, meters % 50)
            // Started at most the lead time before the mark, never after it.
            assertTrue("$text at $left m", left >= meters * VoiceGuide.MARK_SHARE)
            assertTrue("$text at $left m", left <= meters + 14.0 * VoiceGuide.LEAD_SECONDS)
        }
    }

    @Test
    fun `a trip to a shop ends at the car park and says how far the shop is`() {
        val parked =
            route.copy(
                destination = Place("Jumbo", "", d.offset(100.0, 0.0)),
                parking = Place("Markt Zuid", "", d),
            )
        val engine = NavigationEngine(parked)
        val guide = VoiceGuide(parked)
        val fixes = runBlocking { RouteSimulator(parked, speedUp = 1.0, tickMillis = 0).fixes().toList() }
        val prompts = fixes.mapNotNull { guide.next(engine.update(it)) }
        assertEquals(
            listOf(
                "Je nadert de parkeerplaats.",
                "Je bent bij parkeerplaats Markt Zuid. Jumbo ligt op 100 meter lopen.",
            ),
            prompts.takeLast(2),
        )
        val nearEnd = NavigationEngine(parked).let { e -> fixes.dropLast(3).map { e.update(it) }.last() }
        assertEquals("Parkeren: Markt Zuid", nearEnd.state.instruction.road)
    }

    @Test
    fun `the short level keeps the short arrival`() {
        val engine = NavigationEngine(route)
        val guide = VoiceGuide(route, VoiceDetail.SHORT)
        val fixes = runBlocking { RouteSimulator(route, speedUp = 1.0, tickMillis = 0).fixes().toList() }
        assertEquals("Je hebt je bestemming bereikt.", fixes.mapNotNull { guide.next(engine.update(it)) }.last())
    }

    @Test
    fun `the side of the road the destination is on is said on approach and on arrival`() {
        val left =
            route.copy(
                maneuvers =
                    route.maneuvers.dropLast(1) + RouteManeuver(Maneuver.ARRIVE, 3, "", side = StreetSide.LEFT),
            )
        val engine = NavigationEngine(left)
        val guide = VoiceGuide(left)
        val fixes = runBlocking { RouteSimulator(left, speedUp = 1.0, tickMillis = 0).fixes().toList() }
        val prompts = fixes.mapNotNull { guide.next(engine.update(it)) }
        assertEquals(
            listOf(
                "Je nadert je bestemming, aan de linkerkant.",
                "Je bent gearriveerd bij Werk. Je bestemming bevindt zich aan de linkerkant.",
            ),
            prompts.takeLast(2),
        )
    }

    @Test
    fun `short, a turn just before the destination says you reach it after`() {
        val short = route.copy(maneuvers = route.maneuvers.take(2) + RouteManeuver(Maneuver.ARRIVE, 3, ""))
        assertEquals("bereik je je bestemming", VoiceGuide.shortAction(short.maneuvers.last()))
    }

    @Test
    fun `in town no early prompt, outside town one about half a minute before the turn`() {
        fun prompts(r: Route): List<String> {
            val engine = NavigationEngine(r)
            val guide = VoiceGuide(r)
            val fixes = runBlocking { RouteSimulator(r, speedUp = 1.0, tickMillis = 0).fixes().toList() }
            return fixes.mapNotNull { guide.next(engine.update(it)) }
        }
        // At 50 km/h (the route above): after the opening prompt, the turn is next mentioned at 170 m.
        assertEquals(
            0,
            prompts(route).count {
                it.startsWith("Over") &&
                    it.contains("Domstraat") &&
                    !it.contains("1,5") &&
                    it.contains("kilometer")
            },
        )
        // At 80 km/h on the same roads: an early prompt between 500 m and 1 km, then one at about 270 m.
        val fast =
            route.copy(
                maneuvers = route.maneuvers.map { it.copy(durationSeconds = it.lengthMeters / (80 / 3.6)) },
                durationSeconds = route.lengthMeters / (80 / 3.6),
            )
        val early =
            prompts(fast)
                .drop(1)
                .filter { it.contains("Domstraat") && it.startsWith("Over") }
                .map { Regex("""Over (\d+) meter""").find(it)!!.groupValues[1].toInt() }
        assertEquals(2, early.size)
        assertTrue("early ${early[0]}", early[0] in 500..1_000)
        assertTrue("near ${early[1]}", early[1] in 200..300)
    }

    @Test
    fun `on the motorway prompts come at 5 km, 2 km, 1 km and 300 m`() {
        val start = GeoPoint(52.0, 5.0)
        val exit = GeoPoint(52.0 + 8_000 / mPerLat, 5.0)
        val end = GeoPoint(exit.lat, 5.0 + 500 / (mPerLat * Math.cos(Math.toRadians(exit.lat))))
        val motorway =
            Route(
                points = listOf(start, exit, end),
                maneuvers =
                    listOf(
                        RouteManeuver(
                            Maneuver.STRAIGHT,
                            0,
                            "A28",
                            lengthMeters = 8_000.0,
                            durationSeconds = 288.0,
                            onMotorway = true,
                        ),
                        RouteManeuver(
                            Maneuver.EXIT_RIGHT,
                            1,
                            "Afrit 37",
                            "Groningen",
                            exitNumber = "37",
                            lengthMeters = 500.0,
                        ),
                        RouteManeuver(Maneuver.ARRIVE, 2, ""),
                    ),
                lengthMeters = 8_500.0,
                durationSeconds = 330.0,
                destination = Place("Werk", "", end),
            )
        val engine = NavigationEngine(motorway)
        val guide = VoiceGuide(motorway)
        val prompts =
            SAMPLES.mapNotNull { along ->
                guide.next(engine.update(LocationFix(GeoPoint(start.lat + along / mPerLat, 5.0), 30.0)))
            }
        assertEquals(
            listOf(
                "Volg de route. Over 8 kilometer, neem afrit 37 richting Groningen.",
                "Over 5 kilometer, neem afrit 37 richting Groningen.",
                "Over 2 kilometer, neem afrit 37 richting Groningen.",
                "Over 1 kilometer, neem afrit 37 richting Groningen.",
                "Over 300 meter, neem afrit 37 richting Groningen.",
            ),
            prompts,
        )
    }

    @Test
    fun `the overview lists the turns still ahead`() {
        val engine = NavigationEngine(route)
        val ahead = engine.upcoming(alongMeters = 1_000.0)
        assertEquals(listOf(Maneuver.RIGHT, Maneuver.LEFT, Maneuver.ARRIVE), ahead.map { it.maneuver.maneuver })
        assertEquals(500.0, ahead.first().distanceMeters, 2.0)
        assertEquals(listOf(Maneuver.ARRIVE), engine.upcoming(alongMeters = 1_700.0).map { it.maneuver.maneuver })
    }

    @Test
    fun `short, normal and full say the same turn in more words`() {
        val printed = VoiceDetail.entries.associateWith { VoiceGuide.examples(it) }
        assertEquals(
            listOf("Over 200 meter rechts afslaan.", "Rechts afslaan.", "Over 200 meter rotonde, tweede afslag."),
            printed[VoiceDetail.SHORT],
        )
        assertEquals(
            listOf(
                "Over 200 meter, sla rechtsaf naar Domstraat.",
                "Sla nu rechtsaf naar Domstraat.",
                "Over 200 meter, neem op de rotonde de tweede afslag naar Stationsweg.",
            ),
            printed[VoiceDetail.NORMAL],
        )
        assertEquals(
            listOf(
                "Over 200 meter, sla rechtsaf naar Domstraat, richting Centrum, houd de rechterrijstrook aan. " +
                    "Daarna na 1,2 kilometer rotonde, tweede afslag.",
                "Sla nu rechtsaf naar Domstraat, richting Centrum.",
                "Over 200 meter, neem op de rotonde de tweede afslag naar Stationsweg. " +
                    "Daarna nog 400 meter tot je bestemming.",
            ),
            printed[VoiceDetail.FULL],
        )
    }

    @Test
    fun `alerts only says no turns, only the arrival`() {
        val engine = NavigationEngine(route)
        val guide = VoiceGuide(route, VoiceDetail.ALERTS)
        val fixes = runBlocking { RouteSimulator(route, speedUp = 1.0, tickMillis = 0).fixes().toList() }
        assertEquals(listOf("Je bent gearriveerd bij Werk."), fixes.mapNotNull { guide.next(engine.update(it)) })
    }

    @Test
    fun `lanes are named by side`() {
        fun lanes(vararg r: Boolean) = r.map { Lane(listOf(LaneDirection.THROUGH), it) }
        assertEquals("houd de rechterrijstrook aan", VoiceGuide.lanePhrase(lanes(false, false, true)))
        assertEquals("houd de linker twee rijstroken aan", VoiceGuide.lanePhrase(lanes(true, true, false)))
        assertEquals(null, VoiceGuide.lanePhrase(lanes(false, true, false)))
        assertEquals(null, VoiceGuide.lanePhrase(lanes(true, true)))
    }

    @Test
    fun `distances are spoken in rounded Dutch units`() {
        assertEquals("80 meter", VoiceGuide.distance(83.0))
        assertEquals("1 kilometer", VoiceGuide.distance(1_020.0))
        assertEquals("2,4 kilometer", VoiceGuide.distance(2_380.0))
    }

    @Test
    fun `onto the motorway by its on-ramp`() {
        assertEquals(
            "sla rechtsaf de A28 richting Assen / Groningen op",
            VoiceGuide.action(
                RouteManeuver(Maneuver.RIGHT, 0, "A28", "Assen / Groningen", entersMotorway = true),
            ),
        )
        assertEquals(
            "rijd de A7 op",
            VoiceGuide.action(RouteManeuver(Maneuver.STRAIGHT, 0, "A7", entersMotorway = true)),
        )
        assertEquals(
            "neem de oprit links richting Zwolle",
            VoiceGuide.action(RouteManeuver(Maneuver.LEFT, 0, "", "Zwolle", entersMotorway = true)),
        )
    }

    @Test
    fun `exits and roundabouts`() {
        assertEquals(
            "neem afrit 12 richting Utrecht",
            VoiceGuide.action(RouteManeuver(Maneuver.EXIT_RIGHT, 0, "Afrit 12", "Utrecht", exitNumber = "12")),
        )
        assertEquals(
            "neem op de rotonde de tweede afslag",
            VoiceGuide.action(RouteManeuver(Maneuver.ROUNDABOUT, 0, "", roundaboutExit = 2)),
        )
        assertEquals(
            "neem op de rotonde de eerste afslag naar Schutstraat",
            VoiceGuide.action(RouteManeuver(Maneuver.ROUNDABOUT, 0, "Schutstraat", roundaboutExit = 1)),
        )
    }

    private companion object {
        /** Metres along the motorway route: just before and just past each mark. */
        val SAMPLES = listOf(0.0, 2_900.0, 3_010.0, 3_200.0, 6_010.0, 6_200.0, 7_010.0, 7_200.0, 7_710.0, 7_800.0)
    }
}
