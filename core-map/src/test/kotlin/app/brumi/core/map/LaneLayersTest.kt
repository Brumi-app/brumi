package app.brumi.core.map

import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Lane
import app.brumi.core.model.LaneDirection
import app.brumi.core.model.LaneGuide
import app.brumi.core.model.Maneuver
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaneLayersTest {
    /** Northwards, then a bend to the north-east, like a road towards a junction. */
    private val road =
        listOf(
            GeoPoint(52.0, 5.0),
            GeoPoint(52.0, 5.0).offset(200.0, 0.0),
            GeoPoint(52.0, 5.0).offset(300.0, 100.0),
        )

    @Test
    fun `a line moved to the right keeps its distance, also through the bend`() {
        val right = LaneLayers.offset(road) { 3.5 }
        // Driving north, right is east.
        assertEquals(3.5, road[0].distanceTo(right[0]), 0.05)
        assertTrue(right[0].lon > road[0].lon)
        // Through the bend the corner moves further (along the bisector), so both sides stay 3.5 m off.
        assertEquals(3.5 / kotlin.math.cos(Math.toRadians(22.5)), road[1].distanceTo(right[1]), 0.05)
        assertEquals(3.5, road[2].distanceTo(right[2]), 0.05)
    }

    @Test
    fun `three lanes with the right one to take - surface, edges, two dividers, and the route moving into its lane`() {
        val lanes =
            listOf(
                Lane(listOf(LaneDirection.THROUGH), false),
                Lane(listOf(LaneDirection.THROUGH), false),
                Lane(listOf(LaneDirection.SLIGHT_RIGHT), true),
            )
        val guide = LaneGuide(road, lanes, LaneGuide.followLane(lanes, Maneuver.EXIT_RIGHT), 200.0, onMotorway = true)
        val features = Json.parseToJsonElement(LaneLayers.geoJson(guide)).jsonObject["features"]!!.jsonArray
        val kinds =
            features.map {
                it.jsonObject["properties"]!!
                    .jsonObject["kind"]!!
                    .jsonPrimitive.content
            }
        assertEquals(listOf("surface", "pick", "edge", "edge", "divider", "divider", "path-casing", "path"), kinds)

        val path =
            features
                .last()
                .jsonObject["geometry"]!!
                .jsonObject["coordinates"]!!
                .jsonArray

        fun point(i: Int) =
            path[i].jsonArray.let {
                GeoPoint(
                    it[1].jsonPrimitive.content.toDouble(),
                    it[0].jsonPrimitive.content.toDouble(),
                )
            }
        // It starts in the middle of the road, where the route line comes from, and ends in the right lane.
        assertEquals(0.0, point(0).distanceTo(road[0]), 0.05)
        assertEquals(3.5, point(2).distanceTo(road[2]), 0.05)
    }

    @Test
    fun `no lanes draw nothing`() {
        assertEquals(LaneLayers.EMPTY, LaneLayers.geoJson(null))
    }

    @Test
    fun `the route follows the lane nearest its turn among the recommended ones`() {
        val lanes = listOf(true, true, false).map { Lane(listOf(LaneDirection.THROUGH), it) }
        assertEquals(1, LaneGuide.followLane(lanes, Maneuver.EXIT_RIGHT))
        assertEquals(0, LaneGuide.followLane(lanes, Maneuver.SLIGHT_LEFT))
    }
}
