package app.brumi.core.data.road

import app.brumi.core.model.GeoPoint
import app.brumi.core.model.MatrixAspect
import app.brumi.core.model.MatrixPortal
import app.brumi.core.model.ReportType
import app.brumi.core.model.TrafficAlong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BrumiServerTest {
    @Test
    fun `parses traffic along the route`() {
        val json =
            """
            {"events":[{"id":"R1","type":"werk","description":"Werk in uitvoering","alongMeters":1200.5,"lengthMeters":300,
              "lat":52.09,"lon":5.12},{"id":"R2","type":"onbekend","description":"x","alongMeters":1,"lengthMeters":0,"lat":0,"lon":0}],
             "matrixSigns":[{"alongMeters":800,"lat":52.1,"lon":5.1,"road":"A12","lanes":[
               {"aspect":"speedlimit","speed":70,"flashing":true,"redRing":true},{"aspect":"lane_closed_ahead_merge_left"},
               {"aspect":"lane_closed"},{"aspect":"restriction_end"},{"aspect":"lane_open"}]}],
             "jams":[{"startAlongMeters":2000,"endAlongMeters":4000,"speedKmh":20,"level":"file","delaySeconds":240,"routed":true}],
             "delaySeconds":240,"updatedAt":1}
            """.trimIndent()
        val t = BrumiServer.parseTraffic(Json.parseToJsonElement(json))
        assertEquals(1, t.events.size)
        assertEquals(ReportType.ROADWORK, t.events[0].type)
        assertEquals(
            listOf(
                MatrixAspect.SpeedLimit(70, flashing = true),
                MatrixAspect.MoveLeft,
                MatrixAspect.LaneClosed,
                MatrixAspect.EndOfRestrictions,
                MatrixAspect.Blank,
            ),
            t.portals[0].aspects,
        )
        assertEquals(true, t.jams[0].jam)
        assertEquals(true, t.jams[0].routed)
        assertEquals(0, t.delayAhead(0.0, skipRouted = true))
        assertEquals(240, t.delayAhead(0.0))
        assertEquals(120, t.delayAhead(3000.0))
    }

    @Test
    fun `fresh signs replace those on the stretch they were asked for`() {
        fun portal(at: Double, road: String) = MatrixPortal(at, GeoPoint(52.0, 5.0), road, emptyList())
        val known =
            TrafficAlong(portals = listOf(portal(500.0, "past"), portal(3_000.0, "old"), portal(20_000.0, "far")))
        val now = known.withSigns(listOf(portal(1_000.0, "new")), from = 1_000.0, to = 11_000.0)
        assertEquals(
            listOf("past" to 500.0, "new" to 2_000.0, "far" to 20_000.0),
            now.portals.map { it.road to it.alongMeters },
        )
    }

    @Test
    fun `parses a report and ignores unknown types`() {
        val r =
            BrumiServer.parseReport(
                Json
                    .parseToJsonElement(
                        """{"id":"a","type":"flitser","subtype":"Vast","lat":52.0,"lon":5.0,"createdAt":0,"expiresAt":1,"source":"osm"}""",
                    ).jsonObject,
            )!!
        assertEquals(ReportType.SPEED_CAMERA, r.type)
        assertFalse(r.fromDriver)
        assertNull(
            BrumiServer.parseReport(Json.parseToJsonElement("""{"id":"b","type":"ufo","lat":1,"lon":1}""").jsonObject),
        )
    }
}
