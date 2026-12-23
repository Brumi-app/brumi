package app.brumi.core.map

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.brumi.core.model.PoiKind
import app.brumi.core.theme.components.drawGlyph
import app.brumi.core.theme.icons.ThemeIcons
import app.brumi.core.theme.tokens.MapPalette
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.maplibre.android.maps.Style

/**
 * Places from the map data (OpenMapTiles `poi`) with the theme's icon and their name. The tiles have them from
 * zoom 14 on. The map itself keeps them from overlapping; the closer you look, the more kinds and places appear.
 */
object PoiLayers {
    /** Places of [kind] shown from [minZoom]: those in one of [classes] or [subclasses]; [named]: only with a name. */
    private class Group(
        val kind: PoiKind,
        val minZoom: Int,
        val classes: List<String> = emptyList(),
        val subclasses: List<String> = emptyList(),
        val named: Boolean? = true,
    )

    private val groups =
        listOf(
            Group(
                PoiKind.SIGHTS,
                14,
                classes = listOf("museum", "castle", "monument", "zoo", "theme_park", "aquarium"),
            ),
            Group(PoiKind.SIGHTS, 15, subclasses = listOf("attraction", "viewpoint")),
            Group(PoiKind.PARKING, 14, subclasses = listOf("parking")),
            // Most car parks have no name in the map data: only the icon, and only from close by.
            Group(PoiKind.PARKING, 16, subclasses = listOf("parking"), named = false),
            Group(
                PoiKind.FOOD,
                15,
                subclasses =
                    listOf("restaurant", "fast_food", "food_court", "cafe", "bar", "pub", "biergarten", "ice_cream"),
            ),
            Group(PoiKind.LODGING, 14, classes = listOf("campsite")),
            Group(PoiKind.LODGING, 15, subclasses = listOf("hotel", "hostel", "motel", "guest_house", "chalet")),
            Group(PoiKind.SHOPS, 14, subclasses = listOf("mall", "department_store")),
            Group(
                PoiKind.SHOPS,
                15,
                subclasses = listOf("supermarket", "marketplace", "doityourself", "garden_centre"),
            ),
            Group(
                PoiKind.SHOPS,
                16,
                classes = listOf("shop", "grocery", "clothing_store", "bakery", "butcher", "alcohol_shop"),
            ),
            Group(PoiKind.LEISURE, 14, subclasses = listOf("stadium", "water_park", "golf_course")),
            Group(
                PoiKind.LEISURE,
                15,
                subclasses =
                    listOf("theatre", "cinema", "sports_centre", "swimming_pool", "miniature_golf", "ice_rink"),
            ),
            Group(PoiKind.LEISURE, 16, subclasses = listOf("playground")),
            Group(PoiKind.TRANSIT, 14, classes = listOf("ferry_terminal"), subclasses = listOf("station", "halt")),
            Group(PoiKind.TRANSIT, 15, subclasses = listOf("subway", "bus_station")),
            Group(PoiKind.TRANSIT, 16, subclasses = listOf("tram_stop", "bus_stop")),
            Group(PoiKind.HEALTH, 14, subclasses = listOf("hospital")),
            Group(PoiKind.HEALTH, 15, subclasses = listOf("clinic", "doctors", "dentist", "pharmacy")),
            Group(PoiKind.SERVICES, 15, subclasses = listOf("townhall", "police", "post_office", "bank", "library")),
            Group(PoiKind.SERVICES, 16, subclasses = listOf("atm"), named = null),
            Group(PoiKind.TOILETS, 15, subclasses = listOf("toilets"), named = null),
        )

    internal fun image(kind: PoiKind) = "brumi-poi-${kind.key}"

    /** The layers for the [shown] kinds: one per zoom level from which places appear. */
    internal fun layers(m: MapPalette, font: String, shown: Set<PoiKind>): List<JsonObject> =
        groups
            .filter { it.kind in shown }
            .groupBy { it.minZoom }
            .toSortedMap(reverseOrder())
            // The most important places last: the map gives the topmost layer room first.
            .map { (zoom, wanted) -> layer(m, font, zoom, wanted, shown) }

    private fun layer(m: MapPalette, font: String, zoom: Int, wanted: List<Group>, shown: Set<PoiKind>): JsonObject {
        // A place already in an earlier layer (a supermarket among the shops) is not drawn a second time.
        val earlier = groups.filter { it.kind in shown && it.minZoom < zoom }.map(::matches)
        val here = json("any", *wanted.map(::matches).toTypedArray())
        val icon = wanted.flatMap { listOf(matches(it), image(it.kind)) }
        return MapStyle.symbolLayer(
            id = "poi-$zoom",
            sourceLayer = "poi",
            minZoom = zoom,
            filter =
                if (earlier.isEmpty()) here else json("all", here, json("!", json("any", *earlier.toTypedArray()))),
            layout =
                mapOf(
                    "icon-image" to json("case", *icon.toTypedArray(), ""),
                    "icon-padding" to json("interpolate", json("linear"), json("zoom"), 14, 14, 16, 8, 18, 3),
                    "text-field" to json("coalesce", json("get", "name"), ""),
                    "text-font" to JsonArray(listOf(JsonPrimitive(font))),
                    "text-size" to JsonPrimitive(11),
                    "text-max-width" to JsonPrimitive(8),
                    "text-anchor" to JsonPrimitive("top"),
                    "text-offset" to json(0, 1.1),
                    // No room for the name: the icon alone.
                    "text-optional" to JsonPrimitive(true),
                    "symbol-sort-key" to json("coalesce", json("get", "rank"), LAST_RANK),
                ),
            paint =
                mapOf(
                    "text-color" to MapStyle.c(m.label),
                    "text-halo-color" to MapStyle.c(m.land),
                    "text-halo-width" to JsonPrimitive(1.5),
                ),
        )
    }

    private fun matches(g: Group): JsonElement {
        fun among(key: String, values: List<String>) =
            json("in", json("coalesce", json("get", key), ""), json("literal", JsonArray(values.map(::JsonPrimitive))))
        val kind =
            json(
                "any",
                *listOfNotNull(
                    g.classes.takeIf { it.isNotEmpty() }?.let { among("class", it) },
                    g.subclasses.takeIf { it.isNotEmpty() }?.let { among("subclass", it) },
                ).toTypedArray(),
            )
        return when (g.named) {
            null -> kind
            true -> json("all", kind, json("has", "name"))
            false -> json("all", kind, json("!", json("has", "name")))
        }
    }

    private fun json(vararg parts: Any): JsonArray =
        JsonArray(
            parts.map {
                when (it) {
                    is JsonElement -> it
                    is Number -> JsonPrimitive(it)
                    else -> JsonPrimitive(it.toString())
                }
            },
        )

    /** The theme's icon of each kind on a disc in the colour of the map's names. Added once the style has loaded. */
    fun addImages(style: Style, palette: MapPalette, icons: ThemeIcons, density: Float) {
        val images = HashMap<String, Bitmap>()
        PoiKind.entries.forEach { kind -> images[image(kind)] = disc(palette, icons, kind, density) }
        style.addImages(images)
    }

    internal fun disc(palette: MapPalette, icons: ThemeIcons, kind: PoiKind, density: Float): Bitmap {
        val px = (DISC_DP * density).toInt()
        val image = ImageBitmap(px, px)
        val size = Size(px.toFloat(), px.toFloat())
        CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(image), size) {
            val r = px / 2f
            drawCircle(palette.land, r)
            drawCircle(palette.label, r - RING_DP * density)
            inset((DISC_DP - GLYPH_DP) / 2 * density) {
                icons[kind.icon]?.let { drawGlyph(it, palette.land) }
            }
        }
        return image.asAndroidBitmap().apply { this.density = (density * 160).toInt() }
    }

    private const val DISC_DP = 21f
    private const val RING_DP = 1.5f
    private const val GLYPH_DP = 12f
    private const val LAST_RANK = 10_000
}
