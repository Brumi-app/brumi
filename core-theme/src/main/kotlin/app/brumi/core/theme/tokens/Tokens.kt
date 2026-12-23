package app.brumi.core.theme.tokens

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import app.brumi.core.model.ReportType

/** UI colours of one variant (day or night) of a theme. Names follow the prototype's CSS variables. */
@Immutable
data class ThemeColors(
    /** Background behind full screens (prototype `--land`). */
    val background: Color,
    /** Panels, sheets, cards (`--pn`). */
    val panel: Color,
    /** Secondary surface: buttons, list rows, tiles (`--pn2`). */
    val panelAlt: Color,
    /** Text and icons on panels (`--pnInk`). */
    val onPanel: Color,
    /** Panel borders (`--pnB`). */
    val border: Color,
    /** Primary action and instruction background (`--acc`). */
    val accent: Color,
    val onAccent: Color,
    /** Destructive actions and over-limit speed (`--dan`). */
    val danger: Color,
    val onDanger: Color,
    /** Progress and good news (`--ok`). */
    val positive: Color,
    /** ETA minutes and positive text (`--okInk`). */
    val positiveText: Color,
    /** Warning banner surface and text (`--warn`, `--warnInk`). */
    val warning: Color,
    val onWarning: Color,
    /** Dim layer behind dialogs and sheets. */
    val scrim: Color,
    val isDark: Boolean,
    /** Secondary text on panels: units, subtitles, distances. */
    val onPanelMuted: Color = onPanel,
    /** Second band of the instruction banner ("Daarna rechts"). */
    val accentDeep: Color = accent,
    val onAccentMuted: Color = onAccent,
    /** Map buttons and other small controls. */
    val control: Color = panel,
    val controlBorder: Color = border,
    val warningBorder: Color = onWarning,
    /** Tint of the report button icon on the map. */
    val reportIcon: Color = danger,
    /** Tint of the locate button icon on the map. */
    val locateIcon: Color = accent,
    /** Number in the current-speed box. */
    val speedNumber: Color = onPanel,
    /** Second brand colour for the main action of a screen (Start, Opslaan); defaults to the accent. */
    val highlight: Color = accent,
    val onHighlight: Color = onAccent,
    val highlightBorder: Color = highlight,
    /** Edge of accent-coloured surfaces; an ink edge gives the outlined look. */
    val accentBorder: Color = accent,
)

/** Map colours. In phase 2 these feed the MapLibre style; until then the placeholder map uses them. */
@Immutable
data class MapPalette(
    val land: Color,
    val field: Color,
    val park: Color,
    val water: Color,
    val block: Color,
    val minorRoad: Color,
    val majorRoad: Color,
    val motorway: Color,
    val motorwayEdge: Color,
    val laneMarking: Color,
    val median: Color,
    val route: Color,
    val routeAlternative: Color,
    val busy: Color,
    val jam: Color,
    val vehicle: Color,
    val vehicleInner: Color,
    val label: Color,
    val tree: Color,
    val gantry: Color,
    /** Hazard marker on the map (speed camera ahead). */
    val hazard: Color = jam,
    val blockOutline: Color = block,
    val roadEdge: Color = minorRoad,
    /** A drawn line around water, parks and buildings; null for none. */
    val areaOutline: Color? = null,
    /** Halftone dots printed on the land, on parks and on water; null for flat colour. */
    val landDots: Color? = null,
    val parkDots: Color? = null,
    val waterDots: Color? = null,
    /** The outline of the route, so it stands out from the road under it. */
    val routeCasing: Color = roadEdge,
    /** Decoration colours of the map style: gears, windows, houses, rain. */
    val decor: Color = tree,
    val decorAlt: Color = label,
    /** Road number shield (A12). */
    val shield: Color = jam,
    val onShield: Color = vehicleInner,
    /** Road number shields on the real map, per country and kind of road; by default the colours of the signs. */
    val roadShields: RoadShieldPalette = RoadShieldPalette(),
    /** Aerial photos instead of drawn land, water and buildings (roads, labels and the route stay on top). */
    val imagery: Boolean = false,
    /** Brightness of the photos, 0 to 1: lower at night. */
    val imageryBrightness: Float = 1f,
    /** Buildings standing up in 3D, in the [block] colour, instead of flat. */
    val buildings3d: Boolean = false,
)

/** One kind of road number shield: its plate, its number and its edge. */
@Immutable
data class ShieldColors(val background: Color, val text: Color, val border: Color)

/**
 * Road number shields in the colours of the signs: red (NL A, LU N), yellow (NL N, DE B, LU CR), white (BE A, R),
 * blue (BE N, DE A, LU A) and green (E roads). A theme may change them; the kind of road stays the same.
 */
@Immutable
data class RoadShieldPalette(
    val red: ShieldColors = ShieldColors(Color(0xFFD52B1E), Color.White, Color.White),
    val yellow: ShieldColors = ShieldColors(Color(0xFFFFCC00), Color(0xFF111111), Color(0xFF111111)),
    val white: ShieldColors = ShieldColors(Color.White, Color(0xFF111111), Color(0xFF111111)),
    val blue: ShieldColors = ShieldColors(Color(0xFF1F4EA1), Color.White, Color.White),
    val green: ShieldColors = ShieldColors(Color(0xFF00843D), Color.White, Color.White),
)

/** How the map is decorated and drawn, beyond its colours. */
enum class MapDecor {
    /** Smooth roads, rounded blocks. */
    Classic,

    /** Pixel tiles: grass, trees, houses, dotted route. */
    Pixel,

    /** Dark arcade street with lane arrows, lamps and scanlines. */
    Arcade,

    /** Parchment with outlined blocks, gears and brass roundels. */
    Steampunk,

    /** Glowing neon lines on a dark city. */
    Neon,
}

/** Visual effect under a panel: nothing, a soft shadow, a coloured glow, a hard offset shadow or an inner edge. */
@Immutable
sealed interface SurfaceEffect {
    data object None : SurfaceEffect

    data class Shadow(val elevation: Dp, val color: Color) : SurfaceEffect

    data class Glow(val radius: Dp, val color: Color) : SurfaceEffect

    data class HardOffset(val dx: Dp, val dy: Dp, val color: Color) : SurfaceEffect

    data class Inset(val width: Dp, val color: Color) : SurfaceEffect
}

/** What lies on or hangs from the top edge of panels and buttons. */
enum class Topping {
    None,

    /** A layer of fallen snow. */
    Snow,

    /** A fir garland with baubles on wide panels, a single bauble on buttons. */
    Garland,
}

/** Optional pattern drawn over panels. */
@Immutable
sealed interface Texture {
    data class Scanlines(val color: Color, val spacing: Dp) : Texture

    data class Dots(val color: Color, val spacing: Dp) : Texture

    data class Checker(val color: Color, val size: Dp) : Texture
}

/**
 * A colour that can depend on context. Theme packages use `@report`, `@contrast`, `@panel`, `@onPanel`,
 * `@accent` or a literal `#RRGGBB`.
 */
@Immutable
sealed interface ColorRef {
    data class Fixed(val color: Color) : ColorRef

    /** The colour of the report type being drawn. */
    data object Report : ColorRef

    /** Black or white, whichever reads best on the report colour. */
    data object ContrastOnReport : ColorRef

    data object Panel : ColorRef

    data object OnPanel : ColorRef

    data object Accent : ColorRef

    fun resolve(reportColor: Color, colors: ThemeColors): Color =
        when (this) {
            is Fixed -> color
            Report -> reportColor
            ContrastOnReport -> if (reportColor.luminance() > 0.45f) DARK_INK else Color.White
            Panel -> colors.panel
            OnPanel -> colors.onPanel
            Accent -> colors.accent
        }

    private companion object {
        val DARK_INK = Color(0xFF1B1B1B)
    }
}

enum class BadgeShape { Circle, Square, Diamond }

/** How a report icon badge is drawn (map tooltips, warnings, report tiles). */
@Immutable
data class BadgeStyle(
    val shape: BadgeShape,
    val fill: ColorRef,
    val stroke: ColorRef,
    val strokeWidth: Dp,
    val glyph: ColorRef,
    /** Glyph size as a fraction of the badge size. */
    val glyphScale: Float,
)

/** Colours of a report tile on the report screen. */
@Immutable
data class ReportTileStyle(val background: ColorRef, val content: ColorRef, val border: ColorRef)

@Immutable
data class SpeedSignStyle(
    val fill: Color,
    val ring: Color,
    val text: Color,
    /** Optional thin ring inside the main ring (steampunk). */
    val innerRing: Color? = null,
    /** Optional glow around the sign (neon). */
    val glow: Color? = null,
)

@Immutable
data class MatrixStyle(val background: Color, val cell: Color, val red: Color, val white: Color, val frame: Color)

/** Everything that differs between the day and the night look of a theme. */
@Immutable
data class ThemeVariant(
    val id: String,
    val colors: ThemeColors,
    val map: MapPalette,
    val reportColors: Map<ReportType, Color>,
    val badge: BadgeStyle,
    val reportTile: ReportTileStyle,
    val speedSign: SpeedSignStyle,
    val matrix: MatrixStyle,
    /** Asset path of the MapLibre style JSON (phase 2). */
    val mapStyleAsset: String?,
    /** Named colours for theme-specific slot styles (for example the arcade "paper" card). */
    val extras: Map<String, Color> = emptyMap(),
) {
    fun reportColor(type: ReportType): Color = reportColors[type] ?: colors.accent

    fun extra(name: String, fallback: Color): Color = extras[name] ?: fallback
}
