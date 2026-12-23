package app.brumi.core.theme.packages

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.unit.dp
import app.brumi.core.model.ReportType
import app.brumi.core.model.SoundStyle
import app.brumi.core.theme.ThemeSpec
import app.brumi.core.theme.icons.Glyph
import app.brumi.core.theme.icons.GlyphPart
import app.brumi.core.theme.icons.IconSet
import app.brumi.core.theme.icons.ThemeIcons
import app.brumi.core.theme.slots.SlotLibrary
import app.brumi.core.theme.tokens.BadgeShape
import app.brumi.core.theme.tokens.BadgeStyle
import app.brumi.core.theme.tokens.ColorRef
import app.brumi.core.theme.tokens.FontLibrary
import app.brumi.core.theme.tokens.MapDecor
import app.brumi.core.theme.tokens.MapPalette
import app.brumi.core.theme.tokens.MatrixStyle
import app.brumi.core.theme.tokens.ReportTileStyle
import app.brumi.core.theme.tokens.ShapeSpec
import app.brumi.core.theme.tokens.SpeedSignStyle
import app.brumi.core.theme.tokens.StartLook
import app.brumi.core.theme.tokens.StartPattern
import app.brumi.core.theme.tokens.SurfaceEffect
import app.brumi.core.theme.tokens.Texture
import app.brumi.core.theme.tokens.ThemeColors
import app.brumi.core.theme.tokens.ThemeFonts
import app.brumi.core.theme.tokens.ThemeShapes
import app.brumi.core.theme.tokens.ThemeVariant
import app.brumi.core.theme.tokens.Topping
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Reads text files of the theme packages. In the app this reads from assets; in tests from disk. */
fun interface ThemeFileSource {
    /** Returns the content of [path] relative to the package root (for example `themes/klassiek-licht.json`). */
    fun read(path: String): String
}

class ThemePackageException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

/** Turns theme package JSON into [ThemeSpec] objects. */
class ThemePackageLoader(private val source: ThemeFileSource) {
    private val json = Json { ignoreUnknownKeys = false }
    private val iconCache = mutableMapOf<String, IconSet>()
    private val variantCache = mutableMapOf<String, ThemeVariant>()

    fun loadIndex(): List<String> = decode<ThemeIndexDto>("index.json").themes

    fun loadAll(): List<ThemeSpec> = loadIndex().map { load(it) }

    fun load(id: String): ThemeSpec {
        val dto = decode<ThemeDto>("themes/$id.json")
        if (dto.id != id) throw ThemePackageException("themes/$id.json declares id '${dto.id}'")
        val iconIds = (dto.icons + CLASSIC_ICONS).distinct()
        val slots =
            try {
                SlotLibrary.build(dto.slots)
            } catch (e: IllegalArgumentException) {
                throw ThemePackageException("Theme '$id': ${e.message}", e)
            }
        val fontKeys = with(dto.fonts) { listOfNotNull(display, body, number, accent, sign) }
        fontKeys.forEach { key ->
            if (key !in FontLibrary.keys) throw ThemePackageException("Theme '$id': unknown font '$key'")
        }
        val decor =
            MapDecor.entries.firstOrNull { it.name.equals(dto.mapDecor, ignoreCase = true) }
                ?: throw ThemePackageException("Theme '$id': unknown map decor '${dto.mapDecor}'")
        return ThemeSpec(
            id = dto.id,
            name = dto.name,
            group = dto.group,
            internal = dto.internal,
            day = variant(dto.day),
            night = variant(dto.night),
            fonts =
                ThemeFonts(
                    displayKey = dto.fonts.display,
                    bodyKey = dto.fonts.body,
                    numberKey = dto.fonts.number ?: dto.fonts.display,
                    accentKey = dto.fonts.accent ?: dto.fonts.body,
                    signKey = dto.fonts.sign ?: dto.fonts.number ?: dto.fonts.display,
                    displayWeight = dto.fonts.displayWeight,
                    uppercaseLabels = dto.fonts.uppercaseLabels,
                    letterSpacingEm = dto.fonts.letterSpacingEm,
                ),
            shapes =
                ThemeShapes(
                    panel = shape(dto.shapes.panel),
                    control = shape(dto.shapes.control),
                    badge = shape(dto.shapes.badge),
                    chip = shape(dto.shapes.chip ?: dto.shapes.control),
                ),
            borderWidth = dto.borderWidth.dp,
            effect = effect(dto.effect),
            texture = dto.texture?.let { texture(it) },
            icons = ThemeIcons(iconIds.map { styled(iconSet(it), dto.iconStyle, id) }),
            mapDecor = decor,
            topping =
                Topping.entries.firstOrNull { it.name.equals(dto.topping, ignoreCase = true) }
                    ?: throw ThemePackageException("Theme '$id': unknown topping '${dto.topping}'"),
            words = dto.words,
            slots = slots,
            overriddenSlots = dto.slots.keys,
            sound =
                SoundStyle.fromKey(dto.sound)
                    ?: throw ThemePackageException("Theme '$id': unknown sound '${dto.sound}'"),
            start = dto.appIcon?.let { start(it, id) } ?: StartLook.Brand,
        )
    }

    private fun start(icon: JsonObject, id: String): StartLook {
        fun text(key: String) = icon[key]?.jsonPrimitive?.content
        val background = icon["background"] ?: throw ThemePackageException("Theme '$id': appIcon without background")
        val colors =
            if (background is JsonArray) {
                background.map {
                    it.jsonPrimitive.content
                }
            } else {
                listOf(background.jsonPrimitive.content)
            }
        val pattern =
            text("pattern")?.let {
                StartPattern.fromKey(it) ?: throw ThemePackageException("Theme '$id': unknown pattern '$it'")
            }
        return StartLook(colors.map(::color), pattern, text("patternColor")?.let(::color) ?: Color.Transparent)
    }

    private inline fun <reified T> decode(path: String): T =
        try {
            json.decodeFromString<T>(source.read(path))
        } catch (e: Exception) {
            throw ThemePackageException("Cannot read theme package file '$path': ${e.message}", e)
        }

    private fun variant(id: String): ThemeVariant =
        variantCache.getOrPut(id) {
            val v = decode<VariantDto>("variants/$id.json")
            val c = v.colors
            val m = v.map
            val onPanel = color(c.onPanel)
            val accent = color(c.accent)
            val onAccent = color(c.onAccent)
            val panel = color(c.panel)
            val border = color(c.border)
            val jam = color(m.jam)
            ThemeVariant(
                id = v.id,
                colors =
                    ThemeColors(
                        background = color(c.background),
                        panel = panel,
                        panelAlt = color(c.panelAlt),
                        onPanel = onPanel,
                        border = border,
                        accent = accent,
                        onAccent = onAccent,
                        danger = color(c.danger),
                        onDanger = color(c.onDanger),
                        positive = color(c.positive),
                        positiveText = color(c.positiveText),
                        warning = color(c.warning),
                        onWarning = color(c.onWarning),
                        scrim = color(c.scrim),
                        isDark = v.dark,
                        onPanelMuted = c.onPanelMuted?.let { color(it) } ?: onPanel,
                        accentDeep = c.accentDeep?.let { color(it) } ?: accent,
                        onAccentMuted = c.onAccentMuted?.let { color(it) } ?: onAccent,
                        control = c.control?.let { color(it) } ?: panel,
                        controlBorder = c.controlBorder?.let { color(it) } ?: border,
                        warningBorder = c.warningBorder?.let { color(it) } ?: color(c.onWarning),
                        reportIcon = c.reportIcon?.let { color(it) } ?: color(c.danger),
                        locateIcon = c.locateIcon?.let { color(it) } ?: accent,
                        speedNumber = c.speedNumber?.let { color(it) } ?: onPanel,
                        highlight = c.highlight?.let { color(it) } ?: accent,
                        onHighlight = c.onHighlight?.let { color(it) } ?: onAccent,
                        highlightBorder =
                            (c.highlightBorder ?: c.highlight)?.let { color(it) } ?: accent,
                        accentBorder = c.accentBorder?.let { color(it) } ?: accent,
                    ),
                map =
                    MapPalette(
                        land = color(m.land),
                        field = color(m.field),
                        park = color(m.park),
                        water = color(m.water),
                        block = color(m.block),
                        minorRoad = color(m.minorRoad),
                        majorRoad = color(m.majorRoad),
                        motorway = color(m.motorway),
                        motorwayEdge = color(m.motorwayEdge),
                        laneMarking = color(m.laneMarking),
                        median = color(m.median),
                        route = color(m.route),
                        routeAlternative = color(m.routeAlternative),
                        busy = color(m.busy),
                        jam = jam,
                        vehicle = color(m.vehicle),
                        vehicleInner = color(m.vehicleInner),
                        label = color(m.label),
                        tree = color(m.tree),
                        gantry = color(m.gantry),
                        hazard = m.hazard?.let { color(it) } ?: jam,
                        blockOutline = m.blockOutline?.let { color(it) } ?: color(m.block),
                        roadEdge = m.roadEdge?.let { color(it) } ?: color(m.minorRoad),
                        areaOutline = m.areaOutline?.let { color(it) },
                        landDots = m.landDots?.let { color(it) },
                        parkDots = m.parkDots?.let { color(it) },
                        waterDots = m.waterDots?.let { color(it) },
                        routeCasing = (m.routeCasing ?: m.roadEdge)?.let { color(it) } ?: color(m.minorRoad),
                        decor = m.decor?.let { color(it) } ?: color(m.tree),
                        decorAlt = m.decorAlt?.let { color(it) } ?: color(m.label),
                        shield = m.shield?.let { color(it) } ?: jam,
                        onShield = m.onShield?.let { color(it) } ?: color(m.vehicleInner),
                        imagery = m.imagery,
                        imageryBrightness = m.imageryBrightness.coerceIn(0f, 1f),
                    ),
                reportColors =
                    v.reportColors
                        .mapKeys { (key, _) ->
                            ReportType.fromKey(key)
                                ?: throw ThemePackageException("Variant '$id': unknown report type '$key'")
                        }.mapValues { color(it.value) },
                badge =
                    BadgeStyle(
                        shape =
                            when (v.badge.shape) {
                                "circle" -> BadgeShape.Circle
                                "square" -> BadgeShape.Square
                                "diamond" -> BadgeShape.Diamond
                                else -> throw ThemePackageException(
                                    "Variant '$id': unknown badge shape '${v.badge.shape}'",
                                )
                            },
                        fill = colorRef(v.badge.fill),
                        stroke = colorRef(v.badge.stroke),
                        strokeWidth = v.badge.strokeWidth.dp,
                        glyph = colorRef(v.badge.glyph),
                        glyphScale = v.badge.glyphScale,
                    ),
                reportTile =
                    ReportTileStyle(
                        colorRef(v.reportTile.background),
                        colorRef(v.reportTile.content),
                        colorRef(v.reportTile.border),
                    ),
                speedSign =
                    SpeedSignStyle(
                        fill = color(v.speedSign.fill),
                        ring = color(v.speedSign.ring),
                        text = color(v.speedSign.text),
                        innerRing = v.speedSign.innerRing?.let { color(it) },
                        glow = v.speedSign.glow?.let { color(it) },
                    ),
                matrix =
                    MatrixStyle(
                        color(v.matrix.background),
                        color(v.matrix.cell),
                        color(v.matrix.red),
                        color(v.matrix.white),
                        color(v.matrix.frame),
                    ),
                mapStyleAsset = v.mapStyle,
                extras = v.extras.mapValues { color(it.value) },
            )
        }

    /** [set] drawn in the theme's [style]: line width, ends, corners, a sketchy double line or stitches. */
    private fun styled(set: IconSet, style: IconStyleDto, themeId: String): IconSet {
        if (style == IconStyleDto()) return set
        if (style.weight !in
            0.5f..2f
        ) {
            throw ThemePackageException("Theme '$themeId': icon weight ${style.weight} out of 0.5..2")
        }
        val cap = style.cap?.let { capOf(it) }
        val join = style.join?.let { joinOf(it) }
        val dash = style.dash?.toFloatArray()
        return IconSet(
            set.id + "+" + themeId,
            set.glyphs.mapValues { (_, glyph) ->
                when (glyph) {
                    is Glyph.Pixels -> glyph
                    is Glyph.Vector ->
                        Glyph.Vector(
                            glyph.viewport,
                            glyph.parts.map { part ->
                                if (!part.stroke) {
                                    part
                                } else {
                                    GlyphPart(
                                        part.pathData,
                                        stroke = true,
                                        strokeWidth = part.strokeWidth * style.weight,
                                        cap = cap ?: part.cap,
                                        join = join ?: part.join,
                                        dash = dash,
                                    )
                                }
                            },
                            sketch = style.sketch,
                        )
                }
            },
        )
    }

    private fun capOf(name: String): StrokeCap =
        when (name) {
            "butt" -> StrokeCap.Butt
            "square" -> StrokeCap.Square
            "round" -> StrokeCap.Round
            else -> throw ThemePackageException("Unknown icon cap '$name'")
        }

    private fun joinOf(name: String): StrokeJoin =
        when (name) {
            "miter" -> StrokeJoin.Miter
            "bevel" -> StrokeJoin.Bevel
            "round" -> StrokeJoin.Round
            else -> throw ThemePackageException("Unknown icon join '$name'")
        }

    private fun iconSet(id: String): IconSet =
        iconCache.getOrPut(id) {
            val dto = decode<IconSetDto>("icons/$id.json")
            IconSet(
                id = dto.id,
                glyphs =
                    dto.icons.mapValues { (key, icon) ->
                        when {
                            icon.rows.isNotEmpty() -> Glyph.Pixels(icon.rows)
                            icon.parts.isNotEmpty() ->
                                Glyph.Vector(
                                    dto.viewport,
                                    icon.parts.map { part ->
                                        GlyphPart(
                                            pathData = part.d,
                                            stroke =
                                                when (part.mode) {
                                                    "stroke" -> true
                                                    "fill" -> false
                                                    else -> throw ThemePackageException(
                                                        "Icon '$id/$key': unknown mode '${part.mode}'",
                                                    )
                                                },
                                            strokeWidth = part.width,
                                            cap =
                                                when (part.cap) {
                                                    "butt" -> StrokeCap.Butt
                                                    "square" -> StrokeCap.Square
                                                    else -> StrokeCap.Round
                                                },
                                            join =
                                                when (part.join) {
                                                    "miter" -> StrokeJoin.Miter
                                                    "bevel" -> StrokeJoin.Bevel
                                                    else -> StrokeJoin.Round
                                                },
                                        )
                                    },
                                )
                            else -> throw ThemePackageException("Icon '$id/$key' has neither parts nor rows")
                        }
                    },
            )
        }

    private fun shape(dto: ShapeDto): ShapeSpec =
        when (dto.type) {
            "rounded" -> ShapeSpec.Rounded(dto.size.dp)
            "straight" -> ShapeSpec.Straight
            "pill" -> ShapeSpec.Pill
            "cut" -> ShapeSpec.Cut(dto.size.dp, dto.onlyBottomEnd)
            "stepped" -> ShapeSpec.Stepped(dto.size.dp, dto.steps)
            "tab" -> ShapeSpec.Tab(dto.size.dp)
            else -> throw ThemePackageException("Unknown shape type '${dto.type}'")
        }

    private fun effect(dto: EffectDto): SurfaceEffect =
        when (dto.type) {
            "none" -> SurfaceEffect.None
            "shadow" -> SurfaceEffect.Shadow(dto.size.dp, color(dto.color))
            "glow" -> SurfaceEffect.Glow(dto.size.dp, color(dto.color))
            "hard" -> SurfaceEffect.HardOffset(dto.dx.dp, dto.dy.dp, color(dto.color))
            "inset" -> SurfaceEffect.Inset(dto.size.dp, color(dto.color))
            else -> throw ThemePackageException("Unknown effect type '${dto.type}'")
        }

    private fun texture(dto: TextureDto): Texture =
        when (dto.type) {
            "scanlines" -> Texture.Scanlines(color(dto.color), dto.size.dp)
            "dots" -> Texture.Dots(color(dto.color), dto.size.dp)
            "checker" -> Texture.Checker(color(dto.color), dto.size.dp)
            else -> throw ThemePackageException("Unknown texture type '${dto.type}'")
        }

    companion object {
        const val CLASSIC_ICONS = "classic"

        /** Parses `#RRGGBB` or `#AARRGGBB`. */
        fun color(value: String): Color {
            val hex = value.removePrefix("#")
            val argb =
                when (hex.length) {
                    6 -> 0xFF000000 or hex.toLong(16)
                    8 -> hex.toLong(16)
                    else -> throw ThemePackageException("Invalid colour '$value'")
                }
            return Color(argb)
        }

        fun colorRef(value: String): ColorRef =
            when (value) {
                "@report" -> ColorRef.Report
                "@contrast" -> ColorRef.ContrastOnReport
                "@panel" -> ColorRef.Panel
                "@onPanel" -> ColorRef.OnPanel
                "@accent" -> ColorRef.Accent
                else -> ColorRef.Fixed(color(value))
            }
    }
}
