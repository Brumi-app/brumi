package app.brumi.core.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import app.brumi.core.theme.tokens.RoadShieldPalette
import app.brumi.core.theme.tokens.ShieldColors
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.maplibre.android.maps.ImageContent
import org.maplibre.android.maps.ImageStretches
import org.maplibre.android.maps.Style
import kotlin.math.ceil

/**
 * Road numbers in the shield of their country on the map: the number used where the road is, the national one
 * (A28, N33, N 12, A 4) or in Belgium the European one (E40). The kind of road comes from the route relations in the
 * OpenMapTiles data (`route_1_network` … `route_6_network`); German roads often have none there, so their kind
 * comes from the number itself ("A 4", "B 56").
 *
 * Dutch ring roads carry their ring too, as on the signs (Richtlijnen Bewegwijzering): a white plate with "RING"
 * that holds the number of the road (RING A10, Randweg N2), or, for a ring within a city, "RING" in the white
 * spindle of the city routes, before the number if there is one. Belgian rings have a number of their own (R0).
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

    /** How a ring road is marked; [text] is on the sign. */
    internal enum class Ring(val key: String, val text: String) {
        RING("ring", "RING"),
        BYPASS("randweg", "Randweg"),
        CITY("stadsring", "RING"),
    }

    /** The city ring's spindle on its own. */
    private const val SPINDLE = "brumi-shield-spindle"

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

    /** The number on the road itself, without the ring before it ("RING;N35"); "" for "RING" alone. */
    private val ownRef: JsonArray by lazy {
        val ref = arr("coalesce", get("ref"), "")
        arr("case", arr("==", ref, "RING"), "", arr("==", arr("slice", ref, 0, 5), "RING;"), arr("slice", ref, 5), ref)
    }

    /** The [Ring.key] of a ring road, or "". */
    private val ring: JsonArray by lazy {
        fun onRoute(network: String, vararg more: (Int) -> JsonArray) =
            (1..ROUTES).map { i ->
                arr("all", arr("==", get("route_${i}_network"), network), *more.map { it(i) }.toTypedArray())
            }

        fun any(tests: List<JsonArray>) = arr("any", *tests.toTypedArray())
        arr(
            "case",
            any(onRoute("NL:ring", { i -> arr("==", get("route_${i}_ref"), Ring.BYPASS.text) })),
            Ring.BYPASS.key,
            any(onRoute("NL:ring")),
            Ring.RING.key,
            any(onRoute("NL:binnenstedelijke_ring")),
            Ring.CITY.key,
            arr("==", arr("slice", arr("coalesce", get("ref"), ""), 0, 4), "RING"),
            Ring.CITY.key,
            "",
        )
    }

    /** The national network of a road: the first route relation with a known one, else by a German number. */
    private val network: JsonArray by lazy {
        val known = arr("literal", JsonArray(NATIONAL.keys.filter { !it.startsWith("DE:") }.map(::p)))
        val cases = mutableListOf<Any>("case")
        for (i in 1..ROUTES) {
            cases.add(arr("in", arr("coalesce", get("route_${i}_network"), ""), known))
            cases.add(get("route_${i}_network"))
        }
        val ref = ownRef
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
        number.add(ownRef)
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

    /** [body] with `net`, `nat` (national number), `eur` (European number) and `ring` defined. */
    private fun withNumbers(body: JsonElement): JsonArray =
        arr("let", "net", network, "ring", ring, arr("let", "nat", nationalText, "eur", europeanText, body))

    private val isRing = arr("!=", arr("var", "ring"), "")
    private val numbered = arr("!=", arr("var", "net"), "")

    /** The national number, or the word on the sign of a ring without one. */
    private val nationalOrRing =
        arr(
            "case",
            numbered,
            arr("var", "nat"),
            arr("==", arr("var", "ring"), Ring.BYPASS.key),
            Ring.BYPASS.text,
            Ring.RING.text,
        )

    /** The shield under [nationalOrRing]: the plain one, one with the ring beside the number, or the ring's own. */
    private val nationalImage by lazy {
        arr(
            "case",
            arr("all", isRing, numbered),
            arr("concat", imageFor(arr("var", "net")), "-", arr("var", "ring")),
            numbered,
            imageFor(arr("var", "net")),
            arr("==", arr("var", "ring"), Ring.CITY.key),
            SPINDLE,
            Kind.WHITE.image,
        )
    }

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
            arr(
                "any",
                arr("==", arr("slice", arr("var", "net"), 0, 3), "BE:"),
                arr("all", arr("!", numbered), arr("!", isRing)),
            ),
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
                        withNumbers(arr("any", european, numbered, isRing)),
                    ),
                layout =
                    mapOf(
                        "symbol-placement" to p("line"),
                        "symbol-spacing" to spacing,
                        // The ring itself before its slip roads: those have the number only, and would take its place.
                        "symbol-sort-key" to withNumbers(arr("case", isRing, 0, 1)),
                        "text-rotation-alignment" to p("viewport"),
                        "icon-rotation-alignment" to p("viewport"),
                        "text-field" to withNumbers(arr("case", european, arr("var", "eur"), nationalOrRing)),
                        "text-font" to JsonArray(listOf(p(font))),
                        "text-size" to JsonPrimitive(11),
                        "icon-image" to
                            withNumbers(arr("case", european, p(Kind.GREEN.image), nationalImage)),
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
        val images = HashMap<String, Bitmap>()
        Kind.entries.forEach { kind -> images[kind.image] = plate(kind.colors(palette), density) }
        val side = PLATE_DP * density
        val inset = (RADIUS_DP + EDGE_DP) * density
        style.addImages(
            images,
            false,
            listOf(ImageStretches(inset, side - inset)),
            listOf(ImageStretches(inset, side - inset)),
            ImageContent(inset, inset, side - inset, side - inset),
        )
        Ring.entries.forEach { ring ->
            // Only Dutch roads: the red and the yellow shield.
            listOf(Kind.RED, Kind.YELLOW).forEach { kind ->
                val (bitmap, left) = ringPlate(ring, kind.colors(palette), palette.white, density)
                style.addImage(
                    "${kind.image}-${ring.key}",
                    bitmap,
                    false,
                    // Only the number's part grows; in height only above and below the word, so it keeps its shape.
                    // These bands must lie within the content, or the map cannot fit the image and leaves it out.
                    listOf(ImageStretches(left + inset, left + side - inset)),
                    listOf(
                        ImageStretches(inset, inset + density),
                        ImageStretches(side - inset - density, side - inset),
                    ),
                    ImageContent(left + inset, inset, left + side - inset, side - inset),
                )
            }
        }
        val spindle = spindle(palette.white, density)
        val margin = SPINDLE_MARGIN_DP * density
        style.addImage(
            SPINDLE,
            spindle,
            false,
            listOf(ImageStretches(margin, spindle.width - margin)),
            listOf(ImageStretches(inset, side - inset)),
            ImageContent(margin, inset, spindle.width - margin, side - inset),
        )
    }

    private fun blank(width: Float, density: Float): Bitmap =
        Bitmap
            .createBitmap(ceil(width).toInt(), (PLATE_DP * density).toInt(), Bitmap.Config.ARGB_8888)
            .apply { this.density = (density * 160).toInt() }

    private fun plate(colors: ShieldColors, density: Float): Bitmap =
        blank(PLATE_DP * density, density).also {
            Canvas(it).drawPlate(RectF(0f, 0f, it.width.toFloat(), it.height.toFloat()), colors, density)
        }

    /** A number's shield with the ring to its left; also where that shield starts. */
    internal fun ringPlate(
        ring: Ring,
        number: ShieldColors,
        plate: ShieldColors,
        density: Float,
    ): Pair<Bitmap, Float> {
        val text = wordPaint(plate, density)
        val side = PLATE_DP * density
        val word = text.measureText(ring.text)
        if (ring == Ring.CITY) {
            // Two signs side by side: the spindle and the number.
            val width = word + 2 * SPINDLE_MARGIN_DP * density
            val left = ceil(width + density)
            val bitmap = blank(left + side, density)
            val canvas = Canvas(bitmap)
            canvas.drawSpindle(width, plate, density)
            canvas.drawWord(ring.text, SPINDLE_MARGIN_DP * density, text)
            canvas.drawPlate(RectF(left, 0f, left + side, side), number, density)
            return bitmap to left
        }
        // One white plate, the number's shield inside it on the right.
        val left = ceil(word + 2 * WORD_MARGIN_DP * density)
        val bitmap = blank(left + side, density)
        val canvas = Canvas(bitmap)
        canvas.drawPlate(RectF(0f, 0f, left + side, side), plate, density)
        val ringed = EDGE_DP * density
        canvas.drawPlate(RectF(left, ringed, left + side - ringed, side - ringed), number, density)
        canvas.drawWord(ring.text, WORD_MARGIN_DP * density, text)
        return bitmap to left
    }

    private fun spindle(colors: ShieldColors, density: Float): Bitmap {
        val width = wordPaint(colors, density).measureText(Ring.CITY.text) + 2 * SPINDLE_MARGIN_DP * density
        return blank(width, density).also { Canvas(it).drawSpindle(it.width.toFloat(), colors, density) }
    }

    private fun wordPaint(colors: ShieldColors, density: Float) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colors.text.toArgb()
            textSize = WORD_DP * density
            typeface = Typeface.DEFAULT_BOLD
        }

    private fun Canvas.drawWord(word: String, x: Float, paint: Paint) {
        val capitals = Rect().also { paint.getTextBounds("R", 0, 1, it) }
        drawText(word, x, (height + capitals.height()) / 2f, paint)
    }

    private fun Canvas.drawPlate(at: RectF, colors: ShieldColors, density: Float) {
        val radius = RADIUS_DP * density
        val edge = EDGE_DP * density
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = colors.border.toArgb()
        drawRoundRect(at, radius, radius, paint)
        paint.color = colors.background.toArgb()
        val inside = RectF(at.left + edge, at.top + edge, at.right - edge, at.bottom - edge)
        drawRoundRect(inside, radius - edge / 2, radius - edge / 2, paint)
    }

    /** The field of the city routes: straight sides, the top and bottom curved outwards. */
    private fun Canvas.drawSpindle(width: Float, colors: ShieldColors, density: Float) {
        val h = height.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun shape(edge: Float) =
            Path().apply {
                val corner = h * SPINDLE_CORNER
                moveTo(edge, corner + edge / 2)
                quadTo(width / 2, 2 * edge - corner, width - edge, corner + edge / 2)
                lineTo(width - edge, h - corner - edge / 2)
                quadTo(width / 2, h + corner - 2 * edge, edge, h - corner - edge / 2)
                close()
            }
        paint.color = colors.border.toArgb()
        drawPath(shape(0f), paint)
        paint.color = colors.background.toArgb()
        drawPath(shape(EDGE_DP * density), paint)
    }

    private const val PLATE_DP = 18f
    private const val RADIUS_DP = 3f
    private const val EDGE_DP = 1.2f
    private const val WORD_DP = 10f
    private const val WORD_MARGIN_DP = 4f
    private const val SPINDLE_MARGIN_DP = 5f

    /** How far down the sides of the spindle start, as a part of its height. */
    private const val SPINDLE_CORNER = 0.2f
}
