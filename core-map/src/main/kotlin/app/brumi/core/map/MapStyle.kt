package app.brumi.core.map

import androidx.compose.ui.graphics.Color
import app.brumi.core.model.MapItem
import app.brumi.core.model.PoiKind
import app.brumi.core.theme.tokens.MapPalette
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.roundToInt

/** Where the vector tiles and label fonts come from. Provided by the app (see [LocalMapSource]). */
data class MapSource(val tilesUrl: String, val glyphsUrl: String)

/**
 * Builds a MapLibre style (JSON) for OpenMapTiles vector tiles from a theme's [MapPalette].
 * Every theme therefore gets its own day and night map without separate style files.
 */
object MapStyle {
    const val ROUTE_SOURCE = "brumi-route"
    const val ALTERNATIVES_SOURCE = "brumi-alternatives"
    const val TRAFFIC_SOURCE = "brumi-traffic"
    const val STRETCH_SOURCE = "brumi-stretches"

    /** The layers that draw each [MapItem]; the other items are markers, not part of the style. */
    private val itemLayers =
        mapOf(
            MapItem.ROAD_NUMBERS to setOf("road-shield"),
            MapItem.ROAD_NAMES to setOf("road-name"),
            MapItem.PLACE_NAMES to setOf("place"),
            MapItem.BUILDINGS to setOf("building", "building-outline", "building-3d"),
            MapItem.ROAD_MARKINGS to setOf("road-marking"),
        )

    /** The style without the layers of what the driver has [hidden], and with the places of the kinds in [pois]. */
    fun build(
        m: MapPalette,
        source: MapSource,
        labelFont: String = "Noto Sans Regular",
        hidden: Set<MapItem> = emptySet(),
        pois: Set<PoiKind> = emptySet(),
    ): String =
        buildJsonObject {
            put("version", 8)
            put("name", "Brumi")
            put("glyphs", source.glyphsUrl)
            putJsonObject("sources") {
                putJsonObject("omt") {
                    put("type", "vector")
                    put("url", source.tilesUrl)
                }
                if (m.imagery) {
                    Imagery.layers.forEach { l ->
                        putJsonObject(l.id) {
                            put("type", "raster")
                            put("tiles", JsonArray(listOf(JsonPrimitive(l.tiles))))
                            put("tileSize", 256)
                            put("bounds", JsonArray(l.bounds.map { JsonPrimitive(it) }))
                            put("maxzoom", l.maxZoom)
                            put("attribution", l.attribution)
                        }
                    }
                }
                putJsonObject(ALTERNATIVES_SOURCE) {
                    put("type", "geojson")
                    put(
                        "data",
                        buildJsonObject {
                            put("type", "FeatureCollection")
                            put("features", JsonArray(emptyList()))
                        },
                    )
                }
                putJsonObject(TRAFFIC_SOURCE) {
                    put("type", "geojson")
                    put(
                        "data",
                        buildJsonObject {
                            put("type", "FeatureCollection")
                            put("features", JsonArray(emptyList()))
                        },
                    )
                }
                putJsonObject(STRETCH_SOURCE) {
                    put("type", "geojson")
                    put(
                        "data",
                        buildJsonObject {
                            put("type", "FeatureCollection")
                            put("features", JsonArray(emptyList()))
                        },
                    )
                }
                putJsonObject(LaneLayers.SOURCE) {
                    put("type", "geojson")
                    put(
                        "data",
                        buildJsonObject {
                            put("type", "FeatureCollection")
                            put("features", JsonArray(emptyList()))
                        },
                    )
                }
                putJsonObject(ROUTE_SOURCE) {
                    put("type", "geojson")
                    put(
                        "data",
                        buildJsonObject {
                            put("type", "FeatureCollection")
                            put("features", JsonArray(emptyList()))
                        },
                    )
                }
            }
            val off = hidden.flatMap { itemLayers[it].orEmpty() }.map { JsonPrimitive(it) }
            put("layers", JsonArray(layers(m, labelFont, pois).filterNot { (it as JsonObject)["id"] in off }))
        }.toString()

    private fun layers(m: MapPalette, font: String, pois: Set<PoiKind>): List<JsonElement> =
        buildList {
            add(layer("background", "background", paint = mapOf("background-color" to c(m.land))))
            if (m.imagery) {
                // Aerial photos instead of drawn land; roads stay as a thin, see-through hybrid layer on top.
                Imagery.layers.forEach { l ->
                    add(
                        layer(
                            l.id,
                            "raster",
                            source = l.id,
                            paint =
                                mapOf(
                                    "raster-brightness-max" to JsonPrimitive(m.imageryBrightness),
                                    "raster-fade-duration" to JsonPrimitive(0),
                                ),
                        ),
                    )
                }
                add(road("road-minor", m.minorRoad, minor, zoomed(13 to 0.5, 18 to 4.0), minZoom = 14, opacity = 0.45))
                add(road("road-major", m.majorRoad, major, zoomed(9 to 0.8, 18 to 7.0), opacity = 0.55))
                add(road("road-motorway", m.motorway, motorway, zoomed(6 to 1.0, 18 to 9.0), opacity = 0.6))
            } else {
                m.landDots?.let { add(layer("land-dots", "background", paint = Halftone.background(Halftone.LAND))) }
                add(fill("landcover-wood", "landcover", m.park, filter = inClass("wood", "forest")))
                add(fill("landcover-grass", "landcover", m.field, filter = inClass("grass", "farmland", "meadow")))
                add(fill("park", "park", m.park))
                if (m.parkDots != null) {
                    add(dots("wood-dots", "landcover", Halftone.PARK, inClass("wood", "forest")))
                    add(dots("park-dots", "park", Halftone.PARK))
                }
                m.areaOutline?.let { add(outline("park-outline", "park", it)) }
                add(fill("water", "water", m.water))
                if (m.waterDots != null) add(dots("water-dots", "water", Halftone.WATER))
                m.areaOutline?.let { add(outline("water-outline", "water", it)) }
                add(
                    layer(
                        "waterway",
                        "line",
                        "waterway",
                        paint = mapOf("line-color" to c(m.water), "line-width" to zoomed(10 to 1.0, 16 to 4.0)),
                    ),
                )
                if (!m.buildings3d) {
                    add(fill("building", "building", m.block, minZoom = 14))
                    m.areaOutline?.let { add(outline("building-outline", "building", it, minZoom = 15, thin = true)) }
                }
                // Casings first, then fills, from minor to motorway, so bigger roads lie on top.
                add(road("road-minor-casing", m.roadEdge, minor, zoomed(13 to 1.5, 18 to 16.0), minZoom = 13))
                add(road("road-major-casing", m.roadEdge, major, zoomed(9 to 1.5, 18 to 24.0)))
                add(road("road-motorway-casing", m.motorwayEdge, motorway, zoomed(6 to 1.5, 18 to 30.0)))
                add(road("road-minor", m.minorRoad, minor, zoomed(13 to 1.0, 18 to 13.0), minZoom = 13))
                add(road("road-major", m.majorRoad, major, zoomed(9 to 1.0, 18 to 20.0)))
                add(road("road-motorway", m.motorway, motorway, zoomed(6 to 1.0, 18 to 26.0)))
            }
            // Dashed centre lines on bigger roads (the designs' lane markings); also keeps dark themes' roads readable.
            // Not over photos: there the real markings show.
            if (!m.imagery) {
                add(
                    layer(
                        "road-marking",
                        "line",
                        "transportation",
                        filter = inClass("motorway", "trunk", "primary", "secondary", "tertiary"),
                        minZoom = 13,
                        paint =
                            mapOf(
                                "line-color" to c(m.laneMarking),
                                "line-width" to zoomed(13 to 0.6, 18 to 2.5),
                                "line-dasharray" to JsonArray(listOf(JsonPrimitive(3), JsonPrimitive(3))),
                                "line-opacity" to JsonPrimitive(0.8),
                            ),
                    ),
                )
            }
            // 3D: the buildings stand up from the map at their real height (OpenMapTiles `render_height`), growing
            // in as you zoom in; above the roads, below the route, which stays visible in front of them.
            if (m.buildings3d) {
                fun grow(key: String) =
                    buildJsonArray {
                        add(JsonPrimitive("interpolate"))
                        add(buildJsonArray { add(JsonPrimitive("linear")) })
                        add(buildJsonArray { add(JsonPrimitive("zoom")) })
                        add(JsonPrimitive(13))
                        add(JsonPrimitive(0))
                        add(JsonPrimitive(14))
                        add(
                            buildJsonArray {
                                add(JsonPrimitive("coalesce"))
                                add(
                                    buildJsonArray {
                                        add(JsonPrimitive("get"))
                                        add(JsonPrimitive(key))
                                    },
                                )
                                add(JsonPrimitive(0))
                            },
                        )
                    }
                add(
                    layer(
                        "building-3d",
                        "fill-extrusion",
                        "building",
                        minZoom = 13,
                        paint =
                            mapOf(
                                "fill-extrusion-color" to c(m.block),
                                "fill-extrusion-height" to grow("render_height"),
                                "fill-extrusion-base" to grow("render_min_height"),
                                "fill-extrusion-opacity" to JsonPrimitive(0.9),
                            ),
                    ),
                )
            }
            // Places under the route and all other names: they never cover the route and give way to those.
            addAll(PoiLayers.layers(m, font, pois))
            add(
                layer(
                    "alternative-route",
                    "line",
                    null,
                    source = ALTERNATIVES_SOURCE,
                    layout = mapOf("line-cap" to JsonPrimitive("round"), "line-join" to JsonPrimitive("round")),
                    paint =
                        mapOf(
                            "line-color" to c(m.routeAlternative),
                            "line-width" to zoomed(8 to 3.0, 18 to 12.0),
                        ),
                ),
            )
            add(
                layer(
                    "route-casing",
                    "line",
                    null,
                    source = ROUTE_SOURCE,
                    layout = mapOf("line-cap" to JsonPrimitive("round"), "line-join" to JsonPrimitive("round")),
                    paint = mapOf("line-color" to c(m.routeCasing), "line-width" to routeCasingWidth()),
                ),
            )
            add(
                layer(
                    "route",
                    "line",
                    null,
                    source = ROUTE_SOURCE,
                    layout = mapOf("line-cap" to JsonPrimitive("round"), "line-join" to JsonPrimitive("round")),
                    paint = mapOf("line-color" to c(m.route), "line-width" to routeWidth()),
                ),
            )
            // The lanes of the junction ahead, on top of the route they replace there.
            addAll(LaneLayers.layers(m))
            // Live traffic on top of the route: jams and busy stretches in the theme's colours, closures and
            // roadworks dashed in the hazard colour.
            val level =
                buildJsonArray {
                    add(JsonPrimitive("get"))
                    add(JsonPrimitive("level"))
                }
            val byLevel =
                buildJsonArray {
                    add(JsonPrimitive("match"))
                    add(level)
                    add(JsonPrimitive("file"))
                    add(c(m.jam))
                    add(JsonPrimitive("druk"))
                    add(c(m.busy))
                    add(c(m.hazard))
                }

            fun geometry(type: String) =
                buildJsonArray {
                    add(JsonPrimitive("=="))
                    add(JsonPrimitive("\$type"))
                    add(JsonPrimitive(type))
                }

            fun legacy(vararg parts: String) = JsonArray(parts.map { JsonPrimitive(it) })

            fun all(vararg filters: JsonElement) = JsonArray(listOf(JsonPrimitive("all")) + filters)
            // Where roadworks and closures run, over the road from start to end: the hazard colour on a casing in
            // the land colour, with a dot at both ends.
            add(
                layer(
                    "stretch-casing",
                    "line",
                    null,
                    source = STRETCH_SOURCE,
                    filter = geometry("LineString"),
                    layout = mapOf("line-cap" to JsonPrimitive("round"), "line-join" to JsonPrimitive("round")),
                    paint = mapOf("line-color" to c(m.land), "line-width" to zoomed(8 to 5.0, 18 to 18.0)),
                ),
            )
            add(
                layer(
                    "stretch",
                    "line",
                    null,
                    source = STRETCH_SOURCE,
                    filter = geometry("LineString"),
                    layout = mapOf("line-cap" to JsonPrimitive("butt"), "line-join" to JsonPrimitive("round")),
                    paint =
                        mapOf(
                            "line-color" to c(m.hazard),
                            "line-width" to zoomed(8 to 3.0, 18 to 12.0),
                            "line-dasharray" to JsonArray(listOf(JsonPrimitive(1.5), JsonPrimitive(0.75))),
                        ),
                ),
            )
            add(
                layer(
                    "stretch-ends",
                    "circle",
                    null,
                    source = STRETCH_SOURCE,
                    filter = geometry("Point"),
                    paint =
                        mapOf(
                            "circle-color" to c(m.hazard),
                            "circle-radius" to zoomed(8 to 3.0, 18 to 8.0),
                            "circle-stroke-color" to c(m.land),
                            "circle-stroke-width" to JsonPrimitive(2),
                        ),
                ),
            )
            // Measured speeds: the slow road itself in the busy or jam colour, solid, as traffic maps draw it.
            add(
                layer(
                    "traffic-flow",
                    "line",
                    null,
                    source = TRAFFIC_SOURCE,
                    filter = legacy("==", "flow", "1"),
                    layout = mapOf("line-cap" to JsonPrimitive("round"), "line-join" to JsonPrimitive("round")),
                    paint =
                        mapOf(
                            "line-color" to byLevel,
                            "line-width" to zoomed(8 to 3.0, 18 to 10.0),
                        ),
                ),
            )
            add(
                layer(
                    "traffic-lines",
                    "line",
                    null,
                    source = TRAFFIC_SOURCE,
                    filter = all(geometry("LineString"), legacy("!=", "flow", "1")),
                    layout = mapOf("line-cap" to JsonPrimitive("butt"), "line-join" to JsonPrimitive("round")),
                    paint =
                        mapOf(
                            "line-color" to byLevel,
                            "line-width" to zoomed(8 to 2.5, 18 to 9.0),
                            "line-dasharray" to JsonArray(listOf(JsonPrimitive(2), JsonPrimitive(1))),
                        ),
                ),
            )
            add(
                layer(
                    "traffic-points",
                    "circle",
                    null,
                    source = TRAFFIC_SOURCE,
                    filter = all(geometry("Point"), legacy("!has", "delay")),
                    paint =
                        mapOf(
                            "circle-color" to byLevel,
                            "circle-radius" to zoomed(8 to 2.5, 18 to 9.0),
                            "circle-stroke-color" to c(m.land),
                            "circle-stroke-width" to JsonPrimitive(1),
                        ),
                ),
            )
            // How long a jam holds you up, beside it: "+6 min".
            add(
                layer(
                    "traffic-delay",
                    "symbol",
                    null,
                    source = TRAFFIC_SOURCE,
                    filter = legacy("has", "delay"),
                    layout =
                        mapOf(
                            "text-field" to JsonPrimitive("{delay}"),
                            "text-font" to JsonArray(listOf(JsonPrimitive(font))),
                            "text-size" to zoomed(8 to 12.0, 16 to 15.0),
                            "text-offset" to JsonArray(listOf(JsonPrimitive(0), JsonPrimitive(-1.2))),
                            "text-allow-overlap" to JsonPrimitive(true),
                        ),
                    paint =
                        mapOf(
                            "text-color" to byLevel,
                            "text-halo-color" to c(m.land),
                            "text-halo-width" to JsonPrimitive(2.5),
                        ),
                ),
            )
            add(
                layer(
                    "road-name",
                    "symbol",
                    "transportation_name",
                    minZoom = 14,
                    layout =
                        mapOf(
                            "symbol-placement" to JsonPrimitive("line"),
                            "text-field" to JsonPrimitive("{name}"),
                            "text-font" to JsonArray(listOf(JsonPrimitive(font))),
                            "text-size" to zoomed(14 to 11.0, 18 to 14.0),
                        ),
                    paint =
                        mapOf(
                            "text-color" to c(m.label),
                            "text-halo-color" to c(m.land),
                            "text-halo-width" to JsonPrimitive(1.5),
                        ),
                ),
            )
            // Road numbers in the shield of their country, the European number beside them.
            addAll(RoadShields.layers(m.roadShields, font))
            add(
                layer(
                    "place",
                    "symbol",
                    "place",
                    filter = inClass("city", "town", "village", "suburb"),
                    layout =
                        mapOf(
                            "text-field" to JsonPrimitive("{name}"),
                            "text-font" to JsonArray(listOf(JsonPrimitive(font))),
                            "text-size" to zoomed(6 to 11.0, 14 to 16.0),
                        ),
                    paint =
                        mapOf(
                            "text-color" to c(m.label),
                            "text-halo-color" to c(m.land),
                            "text-halo-width" to JsonPrimitive(1.5),
                        ),
                ),
            )
        }

    private val motorway = inClass("motorway", "trunk")
    private val major = inClass("primary", "secondary")
    private val minor = inClass("tertiary", "minor", "service")

    private fun road(
        id: String,
        color: Color,
        filter: JsonElement,
        width: JsonElement,
        minZoom: Int? = null,
        opacity: Double = 1.0,
    ) = layer(
        id,
        "line",
        "transportation",
        filter = filter,
        minZoom = minZoom,
        layout = mapOf("line-cap" to JsonPrimitive("round"), "line-join" to JsonPrimitive("round")),
        paint = mapOf("line-color" to c(color), "line-width" to width, "line-opacity" to JsonPrimitive(opacity)),
    )

    internal fun symbolLayer(
        id: String,
        sourceLayer: String,
        minZoom: Int? = null,
        filter: JsonElement? = null,
        layout: Map<String, JsonElement> = emptyMap(),
        paint: Map<String, JsonElement> = emptyMap(),
    ) = layer(id, "symbol", sourceLayer, filter = filter, minZoom = minZoom, layout = layout, paint = paint)

    private fun fill(id: String, sourceLayer: String, color: Color, filter: JsonElement? = null, minZoom: Int? = null) =
        layer(id, "fill", sourceLayer, filter = filter, minZoom = minZoom, paint = mapOf("fill-color" to c(color)))

    /** Halftone dots over an area, from an image (see [Halftone]). */
    private fun dots(id: String, sourceLayer: String, image: String, filter: JsonElement? = null) =
        layer(id, "fill", sourceLayer, filter = filter, paint = mapOf("fill-pattern" to JsonPrimitive(image)))

    /** A drawn line around an area. */
    private fun outline(id: String, sourceLayer: String, color: Color, minZoom: Int = 12, thin: Boolean = false) =
        layer(
            id,
            "line",
            sourceLayer,
            minZoom = minZoom,
            layout = mapOf("line-join" to JsonPrimitive("round")),
            paint =
                mapOf(
                    "line-color" to c(color),
                    "line-width" to if (thin) zoomed(15 to 0.4, 18 to 1.6) else zoomed(12 to 0.8, 18 to 3.0),
                ),
        )

    internal fun layer(
        id: String,
        type: String,
        sourceLayer: String? = null,
        source: String = "omt",
        filter: JsonElement? = null,
        minZoom: Int? = null,
        layout: Map<String, JsonElement> = emptyMap(),
        paint: Map<String, JsonElement> = emptyMap(),
    ): JsonObject =
        buildJsonObject {
            put("id", id)
            put("type", type)
            if (type != "background") put("source", source)
            if (sourceLayer != null) put("source-layer", sourceLayer)
            if (filter != null) put("filter", filter)
            if (minZoom != null) put("minzoom", minZoom)
            if (layout.isNotEmpty()) put("layout", JsonObject(layout))
            if (paint.isNotEmpty()) put("paint", JsonObject(paint))
        }

    private fun inClass(vararg classes: String) =
        buildJsonArray {
            add(JsonPrimitive("in"))
            add(JsonPrimitive("class"))
            classes.forEach { add(JsonPrimitive(it)) }
        }

    /** The route line's width, and its casing's, at every zoom: also for the route line over the lanes. */
    internal fun routeWidth() = zoomed(8 to 4.0, 18 to 16.0)

    internal fun routeCasingWidth() = zoomed(8 to 6.0, 18 to 22.0)

    private fun zoomed(vararg stops: Pair<Int, Double>) =
        buildJsonArray {
            add(JsonPrimitive("interpolate"))
            add(
                buildJsonArray {
                    add(JsonPrimitive("exponential"))
                    add(JsonPrimitive(1.4))
                },
            )
            add(buildJsonArray { add(JsonPrimitive("zoom")) })
            stops.forEach { (z, v) ->
                add(JsonPrimitive(z))
                add(JsonPrimitive(v))
            }
        }

    /** CSS colour string for MapLibre. */
    internal fun c(color: Color): JsonPrimitive {
        val r = (color.red * 255).roundToInt()
        val g = (color.green * 255).roundToInt()
        val b = (color.blue * 255).roundToInt()
        return JsonPrimitive(
            if (color.alpha >=
                0.999f
            ) {
                "#%02X%02X%02X".format(r, g, b)
            } else {
                "rgba($r,$g,$b,${"%.3f".format(java.util.Locale.ROOT, color.alpha)})"
            },
        )
    }

    /** GeoJSON for stretches of roadworks and closures: each line, and a point at both its ends. */
    fun stretchesGeoJson(lines: List<List<app.brumi.core.model.GeoPoint>>): String {
        val drawn = lines.filter { it.size >= 2 }
        val ends = drawn.flatMap { listOf(it.first(), it.last()) }
        val features =
            drawn.map { routeGeoJson(it) } +
                ends.map { p ->
                    """{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${p.lon},${p.lat}]}}"""
                }
        return features.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}")
    }

    /** GeoJSON with one line per route, for the alternatives in the route preview. */
    fun linesGeoJson(lines: List<List<app.brumi.core.model.GeoPoint>>): String =
        lines.filter { it.size >= 2 }.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}") {
            routeGeoJson(it)
        }

    /** GeoJSON for the route line. */
    fun routeGeoJson(points: List<app.brumi.core.model.GeoPoint>): String =
        buildJsonObject {
            put("type", "Feature")
            putJsonObject("properties") {}
            putJsonObject("geometry") {
                put("type", "LineString")
                put(
                    "coordinates",
                    buildJsonArray {
                        points.forEach { p ->
                            add(
                                buildJsonArray {
                                    add(JsonPrimitive(p.lon))
                                    add(JsonPrimitive(p.lat))
                                },
                            )
                        }
                    },
                )
            }
        }.toString()
}
