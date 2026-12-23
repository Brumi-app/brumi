package app.brumi.core.theme.packages

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// JSON format of theme packages in assets/brumi-themes. See docs/themapakket.md.

@Serializable
internal data class ThemeIndexDto(val themes: List<String>)

@Serializable
internal data class ThemeDto(
    val id: String,
    val name: String,
    val group: String,
    val internal: Boolean = false,
    /** Variant ids (files in variants/). */
    val day: String,
    val night: String,
    val fonts: FontsDto = FontsDto(),
    val shapes: ShapesDto,
    val borderWidth: Float = 1f,
    val effect: EffectDto = EffectDto(),
    val texture: TextureDto? = null,
    /** Icon set ids in lookup order; "classic" is always appended as the last fallback. */
    val icons: List<String> = emptyList(),
    /** Slot name to slot style, for example "vehicle": "pixel". */
    val slots: Map<String, String> = emptyMap(),
    /** classic, pixel, arcade, steampunk or neon. */
    val mapDecor: String = "classic",
    /** none, snow or garland: what lies on the top edge of panels and buttons. */
    val topping: String = "none",
    /** Display words, for example "left": "bakboord". */
    val words: Map<String, String> = emptyMap(),
    /** The instrument of the warning sounds, a [app.brumi.core.model.SoundStyle] key. */
    val sound: String = "studio",
    /** How the line icons and arrows are drawn in this theme. */
    val iconStyle: IconStyleDto = IconStyleDto(),
    /**
     * The app's icon in the launcher. Android wants that as a resource, so `tools/app-icons.py` draws it from this
     * block beforehand; the app itself takes the colours and pattern of the start screen from it. Null for the default.
     */
    val appIcon: JsonObject? = null,
)

/**
 * The theme's hand in the line icons and arrows: [weight] times the line width, [cap] (round, square, butt) and
 * [join] (round, miter, bevel) for line ends and corners, [sketch] for a doubled pencil line and [dash] for
 * stitches (dash and gap in viewport units). Filled parts and pixel icons stay as they are.
 */
@Serializable
internal data class IconStyleDto(
    val weight: Float = 1f,
    val cap: String? = null,
    val join: String? = null,
    val sketch: Boolean = false,
    val dash: List<Float>? = null,
)

@Serializable
internal data class FontsDto(
    val display: String = "sans",
    val body: String = "sans",
    val number: String? = null,
    val accent: String? = null,
    val sign: String? = null,
    val displayWeight: Int = 800,
    val uppercaseLabels: Boolean = false,
    val letterSpacingEm: Float = 0f,
)

@Serializable
internal data class ShapeDto(
    val type: String,
    val size: Float = 0f,
    val steps: Int = 2,
    val onlyBottomEnd: Boolean = false,
)

@Serializable
internal data class ShapesDto(
    val panel: ShapeDto,
    val control: ShapeDto,
    val badge: ShapeDto,
    val chip: ShapeDto? = null,
)

@Serializable
internal data class EffectDto(
    val type: String = "none",
    val color: String = "#00000000",
    val size: Float = 0f,
    val dx: Float = 0f,
    val dy: Float = 0f,
)

@Serializable
internal data class TextureDto(val type: String, val color: String, val size: Float)

@Serializable
internal data class VariantDto(
    val id: String,
    val dark: Boolean,
    val colors: ColorsDto,
    val map: MapDto,
    val reportColors: Map<String, String>,
    val badge: BadgeDto,
    val reportTile: ReportTileDto,
    val speedSign: SpeedSignDto,
    val matrix: MatrixDto,
    val mapStyle: String? = null,
    val extras: Map<String, String> = emptyMap(),
)

@Serializable
internal data class ColorsDto(
    val background: String,
    val panel: String,
    val panelAlt: String,
    val onPanel: String,
    val border: String,
    val accent: String,
    val onAccent: String,
    val danger: String,
    val onDanger: String,
    val positive: String,
    val positiveText: String,
    val warning: String,
    val onWarning: String,
    val scrim: String,
    val onPanelMuted: String? = null,
    val accentDeep: String? = null,
    val onAccentMuted: String? = null,
    val control: String? = null,
    val controlBorder: String? = null,
    val warningBorder: String? = null,
    val reportIcon: String? = null,
    val locateIcon: String? = null,
    val speedNumber: String? = null,
    val highlight: String? = null,
    val onHighlight: String? = null,
    val highlightBorder: String? = null,
    val accentBorder: String? = null,
)

@Serializable
internal data class MapDto(
    val land: String,
    val field: String,
    val park: String,
    val water: String,
    val block: String,
    val minorRoad: String,
    val majorRoad: String,
    val motorway: String,
    val motorwayEdge: String,
    val laneMarking: String,
    val median: String,
    val route: String,
    val routeAlternative: String,
    val busy: String,
    val jam: String,
    val vehicle: String,
    val vehicleInner: String,
    val label: String,
    val tree: String,
    val gantry: String,
    val hazard: String? = null,
    val blockOutline: String? = null,
    val roadEdge: String? = null,
    val areaOutline: String? = null,
    val landDots: String? = null,
    val parkDots: String? = null,
    val waterDots: String? = null,
    /** Outline of the route; when absent the road edge colour. */
    val routeCasing: String? = null,
    val decor: String? = null,
    val decorAlt: String? = null,
    val shield: String? = null,
    val onShield: String? = null,
    val imagery: Boolean = false,
    val imageryBrightness: Float = 1f,
)

@Serializable
internal data class BadgeDto(
    val shape: String,
    val fill: String,
    val stroke: String,
    val strokeWidth: Float,
    val glyph: String,
    val glyphScale: Float = 0.6f,
)

@Serializable
internal data class ReportTileDto(val background: String, val content: String, val border: String)

@Serializable
internal data class SpeedSignDto(
    val fill: String,
    val ring: String,
    val text: String,
    val innerRing: String? = null,
    val glow: String? = null,
)

@Serializable
internal data class MatrixDto(
    val background: String,
    val cell: String,
    val red: String,
    val white: String,
    val frame: String,
)

@Serializable
internal data class IconSetDto(val id: String, val viewport: Float = 24f, val icons: Map<String, IconDto>)

/** Either vector [parts] or pixel [rows]. */
@Serializable
internal data class IconDto(val parts: List<IconPartDto> = emptyList(), val rows: List<String> = emptyList())

@Serializable
internal data class IconPartDto(
    val d: String,
    /** "fill" or "stroke". */
    val mode: String = "stroke",
    val width: Float = 2f,
    /** "butt", "round" or "square". */
    val cap: String = "round",
    /** "miter", "round" or "bevel". */
    val join: String = "round",
)
