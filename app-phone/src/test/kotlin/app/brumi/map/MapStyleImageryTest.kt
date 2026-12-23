package app.brumi.map

import androidx.compose.ui.graphics.Color
import app.brumi.core.map.MapSource
import app.brumi.core.map.MapStyle
import app.brumi.core.model.MapItem
import app.brumi.core.model.PoiKind
import app.brumi.core.theme.tokens.MapPalette
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapStyleImageryTest {
    private val grey = Color(0.5f, 0.5f, 0.5f)
    private val palette =
        MapPalette(
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
            grey,
        )
    private val source = MapSource("https://tiles.example/planet", "https://fonts.example/{fontstack}/{range}.pbf")

    private fun layerIds(p: MapPalette): List<String> =
        Json
            .parseToJsonElement(MapStyle.build(p, source))
            .jsonObject["layers"]!!
            .jsonArray
            .map { it.jsonObject["id"]!!.jsonPrimitive.content }

    @Test
    fun `drawn map has no photos`() {
        val ids = layerIds(palette)
        assertTrue("building" in ids)
        assertFalse(ids.any { it.startsWith("imagery-") })
    }

    @Test
    fun `what the driver took off the map is not drawn, the rest is`() {
        fun ids(p: MapPalette, hidden: Set<MapItem>) =
            Json
                .parseToJsonElement(MapStyle.build(p, source, hidden = hidden))
                .jsonObject["layers"]!!
                .jsonArray
                .map { it.jsonObject["id"]!!.jsonPrimitive.content }
        val all = ids(palette, emptySet())
        val expected =
            mapOf(
                MapItem.ROAD_NUMBERS to "road-shield",
                MapItem.ROAD_NAMES to "road-name",
                MapItem.PLACE_NAMES to "place",
                MapItem.BUILDINGS to "building",
                MapItem.ROAD_MARKINGS to "road-marking",
            )
        expected.forEach { (item, layer) -> assertEquals(all - layer, ids(palette, setOf(item))) }
        assertFalse("building-3d" in ids(palette.copy(buildings3d = true), setOf(MapItem.BUILDINGS)))
        assertTrue("route" in ids(palette, MapItem.entries.toSet()))
    }

    @Test
    fun `chosen kinds of places are on the map, under the route and the other names`() {
        fun style(pois: Set<PoiKind>) =
            Json
                .parseToJsonElement(MapStyle.build(palette, source, pois = pois))
                .jsonObject["layers"]!!
                .jsonArray
                .map { it.jsonObject }

        fun ids(pois: Set<PoiKind>) = style(pois).map { it["id"]!!.jsonPrimitive.content }
        assertFalse(ids(emptySet()).any { it.startsWith("poi") })
        val all = ids(PoiKind.entries.toSet())
        assertEquals(listOf("poi-16", "poi-15", "poi-14"), all.filter { it.startsWith("poi") })
        assertTrue(all.indexOf("poi-14") < all.indexOf("alternative-route"))
        assertTrue(all.indexOf("road-motorway") < all.indexOf("poi-16"))
        // Only what was chosen is asked for.
        val parking = style(setOf(PoiKind.PARKING)).filter { it["source-layer"]?.jsonPrimitive?.content == "poi" }
        assertEquals(2, parking.size)
        parking.forEach {
            assertTrue("brumi-poi-parkeren" in it.toString())
            assertFalse("museum" in it.toString())
        }
        java.io.File(System.getenv("BRUMI_POI_OUT") ?: return).writeText(
            MapStyle.build(palette, source, pois = PoiKind.entries.toSet()),
        )
    }

    @Test
    fun `satellite map shows photos under roads, labels and route`() {
        val style =
            Json.parseToJsonElement(
                MapStyle.build(palette.copy(imagery = true, imageryBrightness = 0.6f), source),
            )
        val ids = style.jsonObject["layers"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        // Dutch photos above Sentinel-2, all photos below the roads, the route and the names.
        assertTrue(ids.indexOf("imagery-sentinel") < ids.indexOf("imagery-nl"))
        val lastPhoto = ids.indexOfLast { it.startsWith("imagery-") }
        listOf("road-motorway", "route", "road-name").forEach { assertTrue(it, ids.indexOf(it) > lastPhoto) }
        assertFalse("building" in ids)
        assertFalse("road-marking" in ids)
        val nl = style.jsonObject["sources"]!!.jsonObject["imagery-nl"]!!.jsonObject
        assertEquals("raster", nl["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun `traffic is drawn as coloured road with delay labels, above the route`() {
        val ids = layerIds(palette)
        listOf("traffic-flow", "traffic-lines", "traffic-points", "traffic-delay").forEach { assertTrue(it, it in ids) }
        assertTrue(ids.indexOf("route") < ids.indexOf("traffic-flow"))
        assertTrue(ids.indexOf("traffic-flow") < ids.indexOf("traffic-delay"))
    }

    @Test
    fun `road numbers in their shields, one per road with the number used there, above the roads`() {
        val style = Json.parseToJsonElement(MapStyle.build(palette, source)).jsonObject
        val layers = style["layers"]!!.jsonArray.map { it.jsonObject }
        val ids = layers.map { it["id"]!!.jsonPrimitive.content }
        assertTrue(ids.indexOf("road-motorway") < ids.indexOf("road-shield"))
        assertFalse("road-shield-european" in ids)
        val national = layers.first { it["id"]!!.jsonPrimitive.content == "road-shield" }
        assertEquals("transportation_name", national["source-layer"]!!.jsonPrimitive.content)
        val text = national.toString()
        // Every country's networks, the German ones by their number, and Luxembourg's letters before its number.
        listOf(
            "NL:A",
            "NL:N",
            "BE:N-road",
            "BE:R-road",
            "LU:N-road",
            "LU:CR-road",
            "DE:A",
            "DE:B",
            "\"CR \"",
            "\"BE:\"",
        ).forEach { assertTrue(it, it in text) }
        java.io.File(System.getenv("BRUMI_STYLE_OUT") ?: return).writeText(style.toString())
    }

    @Test
    fun `3D map raises the buildings above the roads and below the route`() {
        val ids = layerIds(palette.copy(buildings3d = true))
        assertFalse("building" in ids)
        assertTrue(ids.indexOf("road-motorway") < ids.indexOf("building-3d"))
        assertTrue(ids.indexOf("building-3d") < ids.indexOf("route"))
        assertFalse("building-3d" in layerIds(palette))
    }
}
