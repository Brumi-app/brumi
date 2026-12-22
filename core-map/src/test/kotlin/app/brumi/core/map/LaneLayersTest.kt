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
    fun `three lanes with the right one to take - they grow out of the road and the route moves into its lane`() {
        val lanes =
            listOf(
                Lane(listOf(LaneDirection.THROUGH), false),
                Lane(listOf(LaneDirection.THROUGH), false),
                Lane(listOf(LaneDirection.SLIGHT_RIGHT), true),
            )
        val guide =
            LaneGuide(
                road,
                lanes,
                LaneGuide.followLane(lanes, Maneuver.EXIT_RIGHT),
                200.0,
                onMotorway = true,
                afterMeters = 40.0,
            )
        val features = Json.parseToJsonElement(LaneLayers.geoJson(guide)).jsonObject["features"]!!.jsonArray
        val kinds =
            features.map {
                it.jsonObject["properties"]!!
                    .jsonObject["kind"]!!
                    .jsonPrimitive.content
            }
        assertEquals(listOf("surface", "pick", "edge", "edge", "divider", "divider", "path"), kinds)

        fun points(f: Int, polygon: Boolean = false) =
            features[f]
                .jsonObject["geometry"]!!
                .jsonObject["coordinates"]!!
                .jsonArray
                .let { if (polygon) it[0].jsonArray else it }
                .map {
                    GeoPoint(
                        it.jsonArray[1]
                            .jsonPrimitive.content
                            .toDouble(),
                        it.jsonArray[0]
                            .jsonPrimitive.content
                            .toDouble(),
                    )
                }
        val middle = LaneLayers.densify(road, 4.0)
        val path = points(features.lastIndex)
        // The route line starts and ends in the middle of the road, where it joins the route line, and in
        // between runs in the right lane: 3.5 m off the middle.
        assertEquals(0.0, path.first().distanceTo(middle.first()), 0.05)
        assertEquals(0.0, path.last().distanceTo(middle.last()), 0.05)
        assertEquals(3.5, path[30].distanceTo(middle[30]), 0.1)
        // The road surface starts as wide as a road on the map and opens up to all three lanes.
        val left = points(2)
        val right = points(3)
        assertEquals(4.0, left.first().distanceTo(right.first()), 0.1)
        assertEquals(10.5, left[30].distanceTo(right[30]), 0.1)
        assertTrue(points(0, polygon = true).size > 2 * middle.size)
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
