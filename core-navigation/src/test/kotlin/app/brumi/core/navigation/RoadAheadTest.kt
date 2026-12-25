package app.brumi.core.navigation

import app.brumi.core.model.GeoPoint
import app.brumi.core.model.JamStretch
import app.brumi.core.model.MapMark
import app.brumi.core.model.MatrixAspect
import app.brumi.core.model.MatrixPortal
import app.brumi.core.model.ReportType
import app.brumi.core.model.RoadReport
import app.brumi.core.model.RouteReport
import app.brumi.core.model.TrafficAlong
import app.brumi.core.model.TrafficEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoadAheadTest {
    private val nl = GeoPoint(52.09, 5.12)
    private val de = GeoPoint(51.22, 6.77)

    private fun report(id: String, type: ReportType, along: Double, at: GeoPoint = nl, source: String = "user") =
        RouteReport(RoadReport(id, type, null, at, 90.0, source = source), along)

    private val ahead =
        RoadAhead { it.lon > 6.0 }.apply {
            reports =
                listOf(
                    report("cam", ReportType.SPEED_CAMERA, 1_500.0),
                    report("de-cam", ReportType.SPEED_CAMERA, 900.0, at = de),
                    report("jam", ReportType.TRAFFIC_JAM, 3_000.0),
                )
            traffic =
                TrafficAlong(
                    events = listOf(TrafficEvent("w", ReportType.ROADWORK, "Werk in uitvoering", 2_600.0, 400.0, nl)),
                    portals =
                        listOf(
                            MatrixPortal(
                                2_200.0,
                                nl,
                                "A12",
                                listOf(MatrixAspect.SpeedLimit(70), MatrixAspect.MoveLeft, MatrixAspect.LaneClosed),
                            ),
                        ),
                    jams = listOf(JamStretch(5_000.0, 7_000.0, 20, jam = true, delaySeconds = 300)),
                )
        }

    @Test
    fun `nearest hazard within reach, never enforcement in germany`() {
        val s = ahead.at(0.0, onMotorway = true, askConfirmation = true)
        assertEquals("cam", s.hazardId)
        assertEquals(1_500, s.hazard!!.distanceMeters)
        assertNull(ahead.at(0.0, onMotorway = false, askConfirmation = true).hazard)
        assertEquals("w", ahead.at(1_600.0, onMotorway = true, askConfirmation = true).hazardId)
    }

    @Test
    fun `an incident just passed is asked about when the server takes the answer`() {
        fun event(votable: Boolean) =
            TrafficEvent("v", ReportType.STOPPED_VEHICLE, "Stilstaand voertuig", 500.0, 0.0, nl, votable = votable)
        val road = RoadAhead { false }
        road.traffic = TrafficAlong(events = listOf(event(votable = true)))
        assertNull(road.at(450.0, true, true).question)
        assertEquals(
            PassedQuestion("v", "Stilstaand voertuig", fromRoadAuthority = true),
            road.at(600.0, true, true).question,
        )
        assertNull(road.at(600.0, true, askConfirmation = false).question)
        road.answered += "v"
        assertNull(road.at(600.0, true, true).question)
        road.answered.clear()
        road.traffic = TrafficAlong(events = listOf(event(votable = false)))
        assertNull(road.at(600.0, true, true).question)
    }

    @Test
    fun `roadworks are drawn along the route from start to end`() {
        // A straight route east along the 52nd parallel, about 6.9 km per 0.1 degree.
        ahead.line = listOf(GeoPoint(52.0, 5.0), GeoPoint(52.0, 5.1))
        val stretch =
            ahead
                .at(0.0, true, true)
                .marks
                .filterIsInstance<MapMark.Stretch>()
                .single()
        assertEquals(ReportType.ROADWORK, stretch.type)
        val length = stretch.points.zipWithNext { a, b -> a.distanceTo(b) }.sum()
        assertEquals(400.0, length, 1.0)
        assertEquals(2_600.0, GeoPoint(52.0, 5.0).distanceTo(stretch.points.first()), 1.0)
        ahead.line = emptyList()
    }

    @Test
    fun `an average speed check shows its length, its line and where it ends`() {
        val section =
            RoadAhead { false }.apply {
                line = listOf(GeoPoint(52.0, 5.0), GeoPoint(52.0, 5.2))
                pointAt = { m -> GeoPoint(52.0, 5.0 + m / 6_860.0 * 0.1) }
                reports =
                    listOf(
                        RouteReport(
                            RoadReport(
                                "t",
                                ReportType.AVERAGE_SPEED_CHECK,
                                null,
                                nl,
                                90.0,
                                source = "ndw",
                                limitKmh = 100,
                            ),
                            1_000.0,
                            5_200.0,
                        ),
                    )
            }
        // Halfway the section: its start is behind, but the line and its end are still on the map.
        val marks = section.at(3_000.0, true, true).marks
        assertEquals(listOf(RoadAhead.SECTION_END), marks.filterIsInstance<MapMark.Report>().map { it.hazard.label })
        val stretch = marks.filterIsInstance<MapMark.Stretch>().single()
        assertEquals(4_200.0, stretch.points.zipWithNext { a, b -> a.distanceTo(b) }.sum(), 5.0)
        // Before it: the start with its length.
        val labels =
            section
                .at(0.0, true, true)
                .marks
                .filterIsInstance<MapMark.Report>()
                .map { it.hazard.label }
        assertEquals(listOf("Trajectcontrole · 4,2 km", RoadAhead.SECTION_END), labels)
        // Past the end: nothing left.
        assertEquals(emptyList<MapMark>(), section.at(5_400.0, true, true).marks)
    }

    @Test
    fun `map marks ahead without enforcement in germany`() {
        val marks = ahead.at(0.0, true, true).marks
        assertEquals(
            setOf("Flitser", "Werk in uitvoering · 400 m", "File"),
            marks.filterIsInstance<MapMark.Report>().mapTo(mutableSetOf()) {
                it.hazard.label
            },
        )
        assertEquals(0, marks.filterIsInstance<MapMark.Gantry>().size)
        val near = ahead.at(1_100.0, true, true).marks
        assertEquals(1, near.filterIsInstance<MapMark.Gantry>().size)
        assertNull(
            near
                .filterIsInstance<MapMark.Gantry>()
                .single()
                .board.advice,
        )
    }

    @Test
    fun `matrix board shown before the gantry with advice`() {
        assertNull(ahead.at(500.0, true, true).matrixBoard)
        val board = ahead.at(1_100.0, true, true).matrixBoard!!
        assertEquals(3, board.aspects.size)
        assertEquals("Rechterrijstrook gesloten · max 70", board.advice)
        assertNull(ahead.at(2_300.0, true, true).matrixBoard)
    }

    @Test
    fun `asks about a passed driver report once`() {
        assertEquals("cam", ahead.at(1_600.0, true, true).question?.id)
        assertNull(ahead.at(1_600.0, true, askConfirmation = false).question)
        ahead.answered += "cam"
        assertNull(ahead.at(1_600.0, true, true).question)
        ahead.own += "jam"
        assertNull(ahead.at(3_100.0, true, true).question)
    }

    @Test
    fun `average speed section bar with running average`() {
        val road =
            RoadAhead { false }.apply {
                reports =
                    listOf(
                        RouteReport(
                            RoadReport(
                                "t",
                                ReportType.AVERAGE_SPEED_CHECK,
                                null,
                                nl,
                                90.0,
                                source = "osm",
                                limitKmh = 100,
                            ),
                            1_000.0,
                            5_000.0,
                        ),
                    )
            }
        assertNull(road.at(900.0, true, true, nowMillis = 0).sectionCheck)
        val start = road.at(1_000.0, true, true, nowMillis = 10_000).sectionCheck!!
        assertNull(start.averageKmh)
        assertEquals(4_000, start.remainingMeters)
        // 1000 m in 40 s = 90 km/h
        val mid = road.at(2_000.0, true, true, nowMillis = 50_000).sectionCheck!!
        assertEquals(90, mid.averageKmh)
        assertEquals(0.25f, mid.progress, 0.001f)
        assertEquals(false, mid.tooFast)
        assertNull(road.at(5_100.0, true, true, nowMillis = 200_000).sectionCheck)
    }

    @Test
    fun `delay counts only the jam still ahead`() {
        assertEquals(5, ahead.at(0.0, true, true).delayMinutes)
        assertEquals(3, ahead.at(5_800.0, true, true).delayMinutes)
        assertEquals(0, ahead.at(7_100.0, true, true).delayMinutes)
    }

    @Test
    fun `a binding matrix limit holds after the gantry until the next sign`() {
        val road =
            RoadAhead { false }.apply {
                traffic =
                    TrafficAlong(
                        portals =
                            listOf(
                                MatrixPortal(
                                    1_000.0,
                                    nl,
                                    "A2",
                                    listOf(MatrixAspect.SpeedLimit(90), MatrixAspect.SpeedLimit(90)),
                                ),
                                MatrixPortal(2_000.0, nl, "A2", listOf(MatrixAspect.Blank, MatrixAspect.Blank)),
                                MatrixPortal(3_000.0, nl, "A2", listOf(MatrixAspect.SpeedLimit(70, redRing = false))),
                            ),
                    )
            }
        assertNull(road.at(900.0, true, false).signedLimitKmh)
        assertEquals(90, road.at(1_500.0, true, false).signedLimitKmh)
        assertNull(road.at(2_100.0, true, false).signedLimitKmh)
        // Advice without a red ring does not change the limit.
        assertNull(road.at(3_100.0, true, false).signedLimitKmh)
    }

    @Test
    fun `the board says which lanes are closed`() {
        val free = MatrixAspect.Blank
        val x = MatrixAspect.LaneClosed
        assertEquals("Linkerrijstrook gesloten", RoadAhead.advice(listOf(MatrixAspect.MoveRight, free, free)))
        assertEquals("Linkerrijstrook gesloten", RoadAhead.advice(listOf(x, free, free)))
        assertEquals("Rechterrijstrook gesloten", RoadAhead.advice(listOf(free, free, MatrixAspect.MoveLeft)))
        assertEquals("Rechterrijstroken gesloten", RoadAhead.advice(listOf(free, x, x)))
        assertEquals("Rijstrook gesloten", RoadAhead.advice(listOf(free, x, free)))
        assertEquals("Rijstroken gesloten", RoadAhead.advice(listOf(x, x)))
        assertNull(RoadAhead.advice(listOf(free, free)))
    }

    @Test
    fun `a red light camera beside a motorway belongs to the ramp`() {
        fun camera(kind: String) =
            RouteReport(RoadReport("c", ReportType.SPEED_CAMERA, kind, nl, null, source = "osm"), 1_500.0)
        val road = RoadAhead { false }
        road.mainMotorwayAt = { true }
        road.reports = listOf(camera("Rood licht en snelheid"))
        assertNull(road.at(1_000.0, true, false).hazard)
        assertEquals(0, road.at(1_000.0, true, false).marks.size)
        // The motorway ends at these lights.
        road.mainMotorwayAt = { it < 1_550 }
        assertEquals("c", road.at(1_000.0, true, false).hazardId)
        road.mainMotorwayAt = { true }
        road.reports = listOf(camera("Vast"))
        assertEquals("c", road.at(1_000.0, true, false).hazardId)
    }

    @Test
    fun `signs of the motorway beside a street are not for that street`() {
        val road =
            RoadAhead { false }.apply {
                traffic =
                    TrafficAlong(
                        portals =
                            listOf(500.0, 1_500.0).map {
                                MatrixPortal(it, nl, "N7", listOf(MatrixAspect.SpeedLimit(80)))
                            },
                    )
                // A street in town for the first kilometre, then the motorway.
                signsAt = { it >= 1_000 }
            }
        val street = road.at(450.0, false, false)
        assertNull(street.matrixBoard)
        assertNull(street.nextSign)
        // On the map only the one that hangs above the route.
        assertEquals(1, street.marks.filterIsInstance<MapMark.Gantry>().size)
        assertNull(road.at(700.0, false, false).signedLimitKmh)
        assertEquals("max 80", road.at(1_100.0, true, false).matrixBoard?.advice)
        assertEquals(80, road.at(1_600.0, true, false).signedLimitKmh)
    }

    @Test
    fun `a matrix limit lapses far behind the last gantry`() {
        val road =
            RoadAhead { false }.apply {
                traffic =
                    TrafficAlong(
                        portals = listOf(MatrixPortal(1_000.0, nl, "A2", listOf(MatrixAspect.SpeedLimit(100)))),
                    )
            }
        assertEquals(100, road.at(3_000.0, true, false).signedLimitKmh)
        assertNull(road.at(1_000.0 + RoadAhead.SIGN_VALID + 1, true, false).signedLimitKmh)
    }

    @Test
    fun `the start of a jam shows its delay, on the map and as the hazard ahead`() {
        val road =
            RoadAhead { false }.apply {
                traffic =
                    app.brumi.core.model.TrafficAlong(
                        jams =
                            listOf(
                                app.brumi.core.model
                                    .JamStretch(1_500.0, 4_000.0, 20, jam = true, delaySeconds = 400),
                                app.brumi.core.model
                                    .JamStretch(2_000.0, 2_200.0, 60, jam = false, delaySeconds = 20),
                            ),
                    )
                pointAt = { GeoPoint(52.0, 5.0 + it / 100_000) }
            }
        val state = road.at(0.0, onMotorway = true, askConfirmation = false)
        assertEquals(ReportType.TRAFFIC_JAM, state.hazard?.type)
        assertEquals("Vertraging +7 min", state.hazard?.label)
        assertEquals(1_500, state.hazard?.distanceMeters)
        val marks = state.marks.filterIsInstance<app.brumi.core.model.MapMark.Report>()
        assertEquals(listOf("Vertraging +7 min"), marks.map { it.hazard.label })
        assertEquals(GeoPoint(52.0, 5.015), marks.single().point)
        // The same jam, a minute later with a longer tail: no new warning id.
        val later =
            road.apply {
                traffic =
                    traffic.copy(
                        jams = listOf(traffic.jams[0].copy(startAlongMeters = 1_200.0)),
                    )
            }
        assertEquals(state.hazardId, later.at(0.0, onMotorway = true, askConfirmation = false).hazardId)
    }
}
