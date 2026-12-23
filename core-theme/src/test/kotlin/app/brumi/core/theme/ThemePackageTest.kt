package app.brumi.core.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.luminance
import app.brumi.core.model.LaneDirection
import app.brumi.core.model.Maneuver
import app.brumi.core.model.PoiKind
import app.brumi.core.model.ReportType
import app.brumi.core.theme.icons.Glyph
import app.brumi.core.theme.packages.ThemeFileSource
import app.brumi.core.theme.packages.ThemePackageException
import app.brumi.core.theme.packages.ThemePackageLoader
import app.brumi.core.theme.slots.DefaultSlots
import app.brumi.core.theme.tokens.ThemeVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
class ThemePackageTest {
    private val themes = TestThemes.all

    @Test
    fun `catalogue starts with the classic themes and has all prototype themes`() {
        val ids = themes.map { it.id }
        assertEquals(listOf("brumi", "brumi-nacht"), ids.take(2))
        // The themes of the prototype (prototypes/telefoon.html), each once; satellite photos have their own button.
        assertEquals(42, ids.size)
        assertTrue("satelliet" !in ids)
        assertEquals(ids.size, ids.toSet().size)
        listOf("pixel-rpg", "retro-arcade", "steampunk", "cyberpunk", "kerst", "halloween", "e-ink").forEach {
            assertTrue("$it missing", it in ids)
        }
    }

    @Test
    fun `an unknown or removed theme falls back to Brumi`() {
        val registry = ThemeRegistry(TestThemes.source, includeInternal = false)
        assertTrue(registry.themes.none { it.internal })
        assertEquals("brumi", registry["test-pixel"].id)
        assertEquals("brumi-nacht", registry["klassiek-nacht"].id)
    }

    @Test
    fun `every theme has a day and a night variant and the night variant is dark`() {
        themes.forEach { theme ->
            assertTrue("${theme.id}: night variant must be dark", theme.night.colors.isDark)
        }
    }

    @Test
    fun `every theme has a colour and an icon for every report type`() {
        themes.forEach { theme ->
            ReportType.entries.forEach { type ->
                assertTrue("${theme.id}: no icon for ${type.key}", theme.icons.has(type.key))
                listOf(theme.day, theme.night).forEach { v ->
                    assertTrue("${theme.id}/${v.id}: no colour for ${type.key}", v.reportColors.containsKey(type))
                }
            }
        }
    }

    @Test
    fun `every theme has icons for all manoeuvres, lanes and buttons`() {
        val uiKeys =
            listOf(
                "menu",
                "search",
                "pin",
                "volume",
                "volume_off",
                "volume_alert",
                "zoom_in",
                "zoom_out",
                "locate",
                "traffic",
                "report",
                "pin_add",
                "close",
                "back",
                "clock",
            )
        val keys =
            Maneuver.entries.map { it.iconKey } + LaneDirection.entries.map { it.iconKey } +
                PoiKind.entries.map { it.icon } + uiKeys
        themes.forEach { theme -> keys.forEach { assertTrue("${theme.id}: no icon '$it'", theme.icons.has(it)) } }
    }

    @Test
    fun `pixel themes draw every icon in pixels, never a smooth fallback`() {
        val classic = themes.single { it.id == "brumi" }.icons
        val keys = classic.keys
        themes.filter { "pixel" in it.icons.setIds }.forEach { theme ->
            keys.forEach { key ->
                assertTrue("${theme.id}: '$key' is not a pixel icon", theme.icons[key] is Glyph.Pixels)
            }
        }
    }

    @Test
    fun `Brumi uses the default slots, the early themes replace components`() {
        themes.filter { it.id == "brumi" }.forEach { theme ->
            assertSame(DefaultSlots.vehicle, theme.slots.vehicle)
            assertTrue(theme.overriddenSlots.isEmpty())
        }
        val early = listOf("brumi-nacht", "pixel-rpg", "retro-arcade", "steampunk", "cyberpunk")
        themes.filter { it.id in early }.forEach { theme ->
            assertTrue("${theme.id} should replace components", theme.overriddenSlots.size >= 3)
            assertNotSame("${theme.id} vehicle", DefaultSlots.vehicle, theme.slots.vehicle)
        }
    }

    @Test
    fun `visible themes are distinguishable by day and by night`() {
        val visible = themes.filter { !it.internal }
        visible.forEach { a ->
            visible.filter { it.id > a.id }.forEach { b ->
                assertTrue("${a.id} and ${b.id} look the same by day", a.day != b.day)
                assertTrue("${a.id} and ${b.id} look the same at night", a.night != b.night)
            }
        }
    }

    @Test
    fun `games themes rearrange the navigation screen`() {
        listOf("pixel-rpg", "retro-arcade").forEach { id ->
            assertNotSame(id, DefaultSlots.navigationHud, themes.single { it.id == id }.slots.navigationHud)
        }
    }

    @Test(expected = ThemePackageException::class)
    fun `unknown slot style is rejected`() {
        val broken =
            ThemeFileSource { path ->
                val text = TestThemes.source.read(path)
                if (path ==
                    "themes/brumi.json"
                ) {
                    text.replace("\"borderWidth\"", "\"slots\": {\"vehicle\": \"bestaat-niet\"},\n  \"borderWidth\"")
                } else {
                    text
                }
            }
        ThemePackageLoader(broken).load("brumi")
    }

    @Test
    fun `colour parsing supports rgb and argb`() {
        assertEquals(Color(0xFF1A6DE0), ThemePackageLoader.color("#1A6DE0"))
        assertEquals(Color(0x59000000), ThemePackageLoader.color("#59000000"))
    }

    /**
     * Contrast requirements (WCAG 2.x). Android Auto requires everything on the map to meet contrast
     * requirements; we apply the same rules on the phone.
     */
    @Test
    fun `all themes meet the contrast requirements in day and night`() {
        val failures = mutableListOf<String>()
        themes.forEach { theme ->
            listOf(theme.day, theme.night).forEach { v -> failures += contrastFailures(theme.id, v) }
        }
        assertTrue("Contrast too low:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    /** Roads, water and motorways can be told apart on every map, by their own colour or their edge. */
    @Test
    fun `roads and water stand out on every map`() {
        val failures = mutableListOf<String>()
        themes.forEach { theme ->
            listOf(theme.day, theme.night).forEach { v ->
                val m = v.map
                listOf(
                    Triple("minor road", maxOf(apart(m.minorRoad, m.land), apart(m.roadEdge, m.land)), ROAD),
                    Triple("major road", maxOf(apart(m.majorRoad, m.land), apart(m.roadEdge, m.land)), ROAD),
                    Triple("motorway", maxOf(apart(m.motorway, m.land), apart(m.motorwayEdge, m.land)), ROAD),
                    Triple("water", apart(m.water, m.land), WATER),
                    Triple("motorway/water", apart(m.motorway, m.water), WATER),
                ).filter { it.second < it.third }
                    .forEach { failures += "${theme.id}/${v.id}: ${it.first} = ${"%.1f".format(it.second)}" }
            }
        }
        assertTrue("Hard to tell apart:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    /** How different two colours look: the distance in CIELAB; around 2 is only just visible. */
    private fun apart(a: Color, b: Color): Double {
        val x = a.convert(ColorSpaces.CieLab)
        val y = b.convert(ColorSpaces.CieLab)
        return sqrt(
            listOf(x.red - y.red, x.green - y.green, x.blue - y.blue).sumOf { (it * it).toDouble() },
        )
    }

    private fun contrastFailures(themeId: String, v: ThemeVariant): List<String> {
        val c = v.colors
        val m = v.map
        val checks =
            listOf(
                Triple("onPanel/panel", contrast(c.onPanel, c.panel), TEXT),
                Triple("onPanel/panelAlt", contrast(c.onPanel, c.panelAlt), TEXT),
                // Read at a glance while driving: the small lines too.
                Triple("onPanelMuted/panel", contrast(c.onPanelMuted, c.panel), TEXT),
                Triple("onPanel/control", contrast(c.onPanel, c.control), TEXT),
                Triple("speedNumber/control", contrast(c.speedNumber, c.control), LARGE),
                Triple("onAccentMuted/accentDeep", contrast(c.onAccentMuted, c.accentDeep), TEXT),
                Triple("onAccent/accent", contrast(c.onAccent, c.accent), TEXT),
                Triple("onDanger/danger", contrast(c.onDanger, c.danger), TEXT),
                Triple("positiveText/panel", contrast(c.positiveText, c.panel), LARGE),
                Triple("onWarning/warning", contrast(c.onWarning, c.warning), TEXT),
                Triple("map route/land", contrast(m.route, m.land), GRAPHIC),
                // The arrow on its own disc.
                Triple("map vehicle/inner", contrast(m.vehicle, m.vehicleInner), ARROW),
                Triple("map vehicle/land", contrast(m.vehicle, m.land), GRAPHIC),
                Triple("map jam/land", contrast(m.jam, m.land), GRAPHIC),
                Triple("map hazard/land", contrast(m.hazard, m.land), GRAPHIC),
                Triple("map label/land", contrast(m.label, m.land), GRAPHIC),
                Triple("speed sign text/fill", contrast(v.speedSign.text, v.speedSign.fill), TEXT),
                // The route stands out from the road it runs on: by itself, or by its outline.
                Triple("route on the road", routeOnRoad(m), 1.0),
            )
        return checks
            .filter {
                it.second < it.third
            }.map { "$themeId/${v.id}: ${it.first} = ${"%.2f".format(it.second)} (needs ${it.third})" }
    }

    /** 1 or more when the route is clear on its road: itself against the road, or its outline. */
    private fun routeOnRoad(m: app.brumi.core.theme.tokens.MapPalette): Double {
        val itself = minOf(contrast(m.route, m.majorRoad), contrast(m.route, m.minorRoad)) / 2.0
        val outline =
            minOf(
                contrast(m.routeCasing, m.majorRoad) / 2.0,
                contrast(m.routeCasing, m.minorRoad) / 1.8,
                contrast(m.routeCasing, m.route) / 1.5,
            )
        return maxOf(itself, outline)
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private companion object {
        const val TEXT = 4.5
        const val LARGE = 3.0
        const val GRAPHIC = 3.0
        const val ARROW = 1.8
        const val ROAD = 7.5
        const val WATER = 3.0
    }
}
