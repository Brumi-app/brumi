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
 * Road numbers in the shield of their country on the map: the national number (A28, N33, N 12, A 4) and beside it
 * the European one (E232) where the road has one. The kind of road comes from the route relations in the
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

    /**
     * Where each shield stands, in ems beside the road's anchor: alone in the middle, or as a pair side by side
     * (national left, European right), so neither hides the other. The width of a shield follows its number.
     */
    private fun offset(national: Boolean): JsonArray {
        fun width(len: Int) = 0.62 * len + 0.9
        val gap = 0.35
        val cases = mutableListOf<Any>("case")
        for (n in 2..6) {
            for (e in 3..4) {
                val x = if (national) -(width(e) + gap) / 2 else (width(n) + gap) / 2
                cases.add(
                    arr(
                        "all",
                        arr("==", arr("length", arr("var", "nat")), n),
                        arr("==", arr("length", arr("var", "eur")), e),
                    ),
                )
                cases.add(arr("literal", arr(x, 0)))
            }
        }
        cases.add(arr("literal", arr(0, 0)))
        return arr(*cases.toTypedArray())
    }

    /** Numbered through roads only; the tiles leave out the smaller ones at a regional zoom already. */
    private val shown =
        arr("in", get("class"), arr("literal", arr("motorway", "trunk", "primary", "secondary", "tertiary")))

    fun layers(palette: RoadShieldPalette, font: String): List<JsonElement> {
        fun layer(id: String, national: Boolean): JsonElement {
            val kindOf = if (national) arr("var", "net") else p("e-road")
            val text = if (national) arr("var", "nat") else arr("var", "eur")
            val present = arr("!=", text, "")
            val pair = arr("all", arr("!=", arr("var", "nat"), ""), arr("!=", arr("var", "eur"), ""))
            return MapStyle.symbolLayer(
                id = id,
                sourceLayer = "transportation_name",
                minZoom = 7,
                filter =
                    arr(
                        "all",
                        shown,
                        withNumbers(if (national) arr("!=", arr("var", "net"), "") else present),
                    ),
                layout =
                    mapOf(
                        "symbol-placement" to p("line"),
                        "symbol-spacing" to JsonPrimitive(320),
                        "text-rotation-alignment" to p("viewport"),
                        "icon-rotation-alignment" to p("viewport"),
                        "text-field" to withNumbers(text),
                        "text-font" to JsonArray(listOf(p(font))),
                        "text-size" to JsonPrimitive(11),
                        "text-offset" to withNumbers(arr("case", pair, offset(national), arr("literal", arr(0, 0)))),
                        "icon-image" to
                            withNumbers(if (national) imageFor(kindOf) else p(Kind.GREEN.image)),
                        "icon-text-fit" to p("both"),
                        "icon-text-fit-padding" to arr(2, 4, 2, 4),
                    ),
                paint =
                    mapOf(
                        "text-color" to
                            if (national) {
                                withNumbers(textColorFor(kindOf, palette))
                            } else {
                                MapStyle.c(palette.green.text)
                            },
                    ),
            )
        }
        return listOf(layer("road-shield-national", true), layer("road-shield-european", false))
    }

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
