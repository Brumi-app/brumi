package app.brumi.core.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import app.brumi.core.theme.tokens.RoadShieldPalette
import app.brumi.core.theme.tokens.ShieldColors
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.maplibre.android.maps.ImageContent
import org.maplibre.android.maps.ImageStretches
import org.maplibre.android.maps.Style

/**
 * Road numbers in the shield of their country on the map: the number used where the road is, the national one
 * (A28, N33, N 12, A 4) or in Belgium the European one (E40). The kind of road comes from the route relations in the
 * OpenMapTiles data (`route_1_network` … `route_6_network`); German roads often have none there, so their kind
 * comes from the number itself ("A 4", "B 56").
 */
object RoadShields {
    enum class Kind(val image: String, val colors: (RoadShieldPalette) -> ShieldColors) {
        RED("brumi-shield-red", { it.red }),
        YELLOW("brumi-shield-yellow", { it.yellow }),
        WHITE("brumi-shield-white", { it.white }),
        BLUE("brumi-shield-blue", { it.blue }),
        GREEN("brumi-shield-green", { it.green }),
    }

    /** National networks with their shield, after OpenStreetMap Americana; `DE:A` and `DE:B` are ours (by number). */
    internal val NATIONAL: Map<String, Kind> =
        linkedMapOf(
            "NL:A" to Kind.RED,
            "NL:N" to Kind.YELLOW,
            "BE:A-road" to Kind.WHITE,
            "BE:B-road" to Kind.WHITE,
            "BE:R-road" to Kind.WHITE,
            "BE:N-road" to Kind.BLUE,
            "LU:A-road" to Kind.BLUE,
            "LU:B-road" to Kind.BLUE,
            "LU:N-road" to Kind.RED,
            "LU:CR-road" to Kind.YELLOW,
            "DE:A" to Kind.BLUE,
            "DE:B" to Kind.YELLOW,
        )

    /** Luxembourg's relations carry only the number ("12"); the sign shows its letters ("N 12"). */
    private val PREFIX = mapOf("LU:A-road" to "A ", "LU:B-road" to "B ", "LU:N-road" to "N ", "LU:CR-road" to "CR ")

    private const val ROUTES = 6

    private fun p(value: String) = JsonPrimitive(value)

    private fun arr(vararg items: Any): JsonArray =
        JsonArray(
            items.map {
                when (it) {
                    is JsonElement -> it
                    is String -> JsonPrimitive(it)
                    is Number -> JsonPrimitive(it)
                    is Boolean -> JsonPrimitive(it)
                    else -> error("not JSON: $it")
                }
            },
        )

    private fun get(key: String) = arr("get", key)

    /** The national network of a road: the first route relation with a known one, else by a German number. */
    private val network: JsonArray by lazy {
        val known = arr("literal", JsonArray(NATIONAL.keys.filter { !it.startsWith("DE:") }.map(::p)))
        val cases = mutableListOf<Any>("case")
        for (i in 1..ROUTES) {
            cases.add(arr("in", arr("coalesce", get("route_${i}_network"), ""), known))
            cases.add(get("route_${i}_network"))
        }
        val ref = arr("coalesce", get("ref"), "")
        cases.add(arr("==", arr("slice", ref, 0, 2), "A "))
        cases.add("DE:A")
        cases.add(arr("==", arr("slice", ref, 0, 2), "B "))
        cases.add("DE:B")
        // No relation in the tiles (often so on Dutch motorways, or only the European one): "A28" and "N33",
        // without a space, are Dutch numbers.
        val digit = arr("in", arr("slice", ref, 1, 2), "0123456789")
        cases.add(arr("all", arr("==", arr("slice", ref, 0, 1), "A"), digit))
        cases.add("NL:A")
        cases.add(arr("all", arr("==", arr("slice", ref, 0, 1), "N"), digit))
        cases.add("NL:N")
        cases.add("")
        arr(*cases.toTypedArray())
    }

    /** The number on the national shield, given the network in `net`. */
    private val nationalText: JsonArray by lazy {
        val number = mutableListOf<Any>("case")
        for (i in 1..ROUTES) {
            number.add(arr("==", get("route_${i}_network"), arr("var", "net")))
            number.add(arr("coalesce", get("route_${i}_ref"), ""))
        }
        number.add(arr("coalesce", get("ref"), ""))
        val withPrefix = mutableListOf<Any>("match", arr("var", "net"))
        PREFIX.forEach { (net, prefix) ->
            withPrefix.add(net)
            withPrefix.add(arr("concat", prefix, arr("var", "num")))
        }
        withPrefix.add(arr("var", "num"))
        arr("let", "num", arr(*number.toTypedArray()), arr(*withPrefix.toTypedArray()))
    }

    /** The European number (E232), or "". */
    private val europeanText: JsonArray by lazy {
        val cases = mutableListOf<Any>("case")
        for (i in 1..ROUTES) {
            cases.add(arr("==", get("route_${i}_network"), "e-road"))
            cases.add(arr("coalesce", get("route_${i}_ref"), ""))
        }
        cases.add("")
        arr(*cases.toTypedArray())
    }

    /** [body] with `net`, `nat` (national number) and `eur` (European number) defined. */
    private fun withNumbers(body: JsonElement): JsonArray =
        arr("let", "net", network, arr("let", "nat", nationalText, "eur", europeanText, body))

    private fun imageFor(kindOf: JsonElement): JsonArray {
        val match = mutableListOf<Any>("match", kindOf)
        NATIONAL.forEach { (net, kind) ->
            match.add(net)
            match.add(kind.image)
        }
        match.add(Kind.WHITE.image)
        return arr(*match.toTypedArray())
    }

    private fun textColorFor(kindOf: JsonElement, palette: RoadShieldPalette): JsonArray {
        val match = mutableListOf<Any>("match", kindOf)
        NATIONAL.forEach { (net, kind) ->
            match.add(net)
            match.add(MapStyle.c(kind.colors(palette).text))
        }
        match.add(MapStyle.c(palette.white.text))
        return arr(*match.toTypedArray())
    }

    /** Numbered through roads only; the tiles leave out the smaller ones at a regional zoom already. */
    private val shown =
        arr("in", get("class"), arr("literal", arr("motorway", "trunk", "primary", "secondary", "tertiary")))

    /**
     * The European number is the one people use only in Belgium (E40, E19); in the Netherlands, Germany and
     * Luxembourg it is the national one (A28, A 4). So a Belgian road with an E-number shows that, as does a road
     * whose country is unknown and has no other number; every other road shows its national number alone.
     */
    private val european =
        arr(
            "all",
            arr("!=", arr("var", "eur"), ""),
            arr("any", arr("==", arr("slice", arr("var", "net"), 0, 3), "BE:"), arr("==", arr("var", "net"), "")),
        )

    /** Further apart the closer you look: one shield per stretch of road on the screen, not one per block. */
    private val spacing =
        arr("interpolate", arr("linear"), arr("zoom"), 7, 300, 12, 500, 16, 900, 18, 1400)

    /** One shield per road, with the number that is used where the road is (see [european]). */
    fun layers(palette: RoadShieldPalette, font: String): List<JsonElement> =
        listOf(
            MapStyle.symbolLayer(
                id = "road-shield",
                sourceLayer = "transportation_name",
                minZoom = 7,
                filter =
                    arr(
                        "all",
                        shown,
                        withNumbers(arr("any", european, arr("!=", arr("var", "net"), ""))),
                    ),
                layout =
                    mapOf(
                        "symbol-placement" to p("line"),
                        "symbol-spacing" to spacing,
                        "text-rotation-alignment" to p("viewport"),
                        "icon-rotation-alignment" to p("viewport"),
                        "text-field" to withNumbers(arr("case", european, arr("var", "eur"), arr("var", "nat"))),
                        "text-font" to JsonArray(listOf(p(font))),
                        "text-size" to JsonPrimitive(11),
                        "icon-image" to
                            withNumbers(arr("case", european, p(Kind.GREEN.image), imageFor(arr("var", "net")))),
                        "icon-text-fit" to p("both"),
                        "icon-text-fit-padding" to arr(2, 4, 2, 4),
                    ),
                paint =
                    mapOf(
                        "text-color" to
                            withNumbers(
                                arr(
                                    "case",
                                    european,
                                    MapStyle.c(palette.green.text),
                                    textColorFor(arr("var", "net"), palette),
                                ),
                            ),
                    ),
            ),
        )

    /**
     * The shield plates as stretchable images: a rounded rectangle whose middle stretches to fit the number.
     * Added to the style once it has loaded.
     */
    fun addImages(style: Style, palette: RoadShieldPalette, density: Float) {
        val w = (18 * density).toInt()
        val h = (18 * density).toInt()
        val radius = 3 * density
        val edge = 1.2f * density
        val images = HashMap<String, Bitmap>()
        Kind.entries.forEach { kind ->
            val colors = kind.colors(palette)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bitmap.density = (density * 160).toInt()
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = colors.border.toArgb()
            canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, paint)
            paint.color = colors.background.toArgb()
            canvas.drawRoundRect(RectF(edge, edge, w - edge, h - edge), radius - edge / 2, radius - edge / 2, paint)
            images[kind.image] = bitmap
        }
        val inset = radius + edge
        style.addImages(
            images,
            false,
            listOf(ImageStretches(inset, w - inset)),
            listOf(ImageStretches(inset, h - inset)),
            ImageContent(inset, inset, w - inset, h - inset),
        )
    }
}
