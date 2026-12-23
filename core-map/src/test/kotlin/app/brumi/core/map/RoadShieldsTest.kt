package app.brumi.core.map

import app.brumi.core.theme.tokens.RoadShieldPalette
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** The shield expressions worked out on roads as they are in the map tiles. */
class RoadShieldsTest {
    private val layer = RoadShields.layers(RoadShieldPalette(), "font").single().jsonObject

    /** The text and image of a road with this `ref` and these route relations, or null without a shield. */
    private fun shield(ref: String?, vararg routes: Pair<String, String?>): Pair<Any?, Any?>? {
        val road = mutableMapOf<String, Any?>("class" to "primary", "ref" to ref)
        routes.forEachIndexed { i, (network, number) ->
            road["route_${i + 1}_network"] = network
            road["route_${i + 1}_ref"] = number
        }
        if (eval(layer["filter"]!!, road, emptyMap()) != true) return null
        val layout = layer["layout"]!!.jsonObject
        return eval(layout["text-field"]!!, road, emptyMap()) to eval(layout["icon-image"]!!, road, emptyMap())
    }

    @Test
    fun `a ring on the main roads stands before the number`() {
        val red = "brumi-shield-red-ring"
        assertEquals("A10" to red, shield("A10", "NL:A" to "A10", "NL:ring" to "RING", "e-road" to "E22"))
        assertEquals("A2" to red, shield("A2", "NL:ring" to "RING", "e-road" to "E35"))
        assertEquals("N7" to "brumi-shield-yellow-ring", shield("N7", "NL:N" to "N7", "NL:ring" to "RING"))
        assertEquals("N2" to "brumi-shield-yellow-randweg", shield("N2", "NL:N" to "N2", "NL:ring" to "Randweg"))
        assertEquals("RING" to "brumi-shield-white", shield(null, "NL:ring" to "RING"))
    }

    @Test
    fun `a ring in the city has its own field, beside a number if there is one`() {
        val city = "NL:binnenstedelijke_ring" to "RING"
        assertEquals("RING" to "brumi-shield-spindle", shield("RING", city))
        assertEquals("RING" to "brumi-shield-spindle", shield("RING"))
        assertEquals("N35" to "brumi-shield-yellow-stadsring", shield("RING;N35", "NL:N" to "N35", city))
        assertEquals("N337" to "brumi-shield-yellow-stadsring", shield("RING;N337"))
    }

    @Test
    fun `other roads keep their shield`() {
        assertEquals("A28" to "brumi-shield-red", shield("A28", "NL:A" to "A28", "e-road" to "E232"))
        assertEquals("R0" to "brumi-shield-white", shield("R0", "BE:R-road" to "R0"))
        assertEquals("E40" to "brumi-shield-green", shield("R0", "BE:R-road" to "R0", "e-road" to "E40"))
        assertEquals("A 4" to "brumi-shield-blue", shield("A 4"))
        assertEquals(null, shield("L 34"))
        assertEquals(null, shield(null))
    }

    /** As much of the MapLibre expression language as the shields use. */
    private fun eval(e: JsonElement, road: Map<String, Any?>, vars: Map<String, Any?>): Any? {
        if (e is JsonPrimitive) return if (e.isString) e.content else e.booleanOrNull ?: e.doubleOrNull
        val a = e.jsonArray

        fun arg(i: Int) = eval(a[i], road, vars)
        return when (val op = (a[0] as JsonPrimitive).content) {
            "get" -> road[arg(1)]
            "var" -> vars.getValue(arg(1) as String)
            "literal" -> (a[1] as JsonArray).map { eval(it, road, vars) }
            "coalesce" -> (1 until a.size).firstNotNullOfOrNull { arg(it) }
            "==" -> arg(1) == arg(2)
            "!=" -> arg(1) != arg(2)
            "!" -> arg(1) == false
            "any" -> (1 until a.size).any { arg(it) == true }
            "all" -> (1 until a.size).all { arg(it) == true }
            "concat" -> (1 until a.size).joinToString("") { arg(it).toString() }
            "in" -> arg(2).let { if (it is List<*>) arg(1) in it else (it as String).contains(arg(1) as String) }
            "slice" -> {
                val text = arg(1) as String
                val end = if (a.size > 3) (arg(3) as Double).toInt() else text.length
                text.take(end).drop((arg(2) as Double).toInt())
            }
            "case" -> arg((1 until a.size - 1 step 2).firstOrNull { arg(it) == true }?.plus(1) ?: (a.size - 1))
            "match" ->
                arg((2 until a.size - 1 step 2).firstOrNull { arg(it) == arg(1) }?.plus(1) ?: (a.size - 1))
            "let" -> {
                val inner = vars + (1 until a.size - 1 step 2).associate { (arg(it) as String) to arg(it + 1) }
                eval(a.last(), road, inner)
            }
            else -> error("unknown: $op")
        }
    }
}
