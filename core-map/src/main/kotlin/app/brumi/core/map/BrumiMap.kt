package app.brumi.core.map

import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Hazard
import app.brumi.core.model.LaneGuide
import app.brumi.core.model.MapArea
import app.brumi.core.model.MapItem
import app.brumi.core.model.MapMark
import app.brumi.core.model.MapPlace
import app.brumi.core.model.PoiKind
import app.brumi.core.model.RoadClosure
import app.brumi.core.model.without
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.ThemedIcon
import app.brumi.core.theme.slots.CALLOUT_DOT
import app.brumi.core.theme.slots.CalloutSide
import app.brumi.core.theme.slots.MapCalloutParams
import app.brumi.core.theme.slots.MapMarkerParams
import app.brumi.core.theme.slots.MapOverlayParams
import app.brumi.core.theme.slots.MapPinParams
import app.brumi.core.theme.slots.MapPlaceParams
import app.brumi.core.theme.slots.MatrixBoardParams
import app.brumi.core.theme.slots.VehicleParams
import app.brumi.core.theme.tokens.MapPalette
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Where the map comes from. Null means: draw the placeholder map (screenshot tests and previews,
 * where the native map cannot run).
 */
val LocalMapSource = staticCompositionLocalOf<MapSource?> { null }

/** What the driver took off the map, on every screen with a map. */
val LocalMapHidden = staticCompositionLocalOf<Set<MapItem>> { emptySet() }

/** The kinds of places from the map data that the driver wants on the map. */
val LocalMapPois = staticCompositionLocalOf<Set<PoiKind>> { emptySet() }

/** Whether a theme may let things move over the map; not in the car, where nothing may distract. */
val LocalMapAnimated = staticCompositionLocalOf { true }

/** Camera wish from the screen. [follow] keeps the vehicle at the anchor; otherwise the user moves the map freely. */
data class MapCamera(
    val target: GeoPoint,
    val zoom: Double = 16.5,
    val bearing: Double = 0.0,
    val tilt: Double = 0.0,
    val follow: Boolean = true,
    /** Where the vehicle is when the camera looks elsewhere (the driver panned away); null: at [target]. */
    val vehicle: GeoPoint? = null,
)

/** How far the map tilts while driving: a little more with 3D buildings, so they stand out. */
fun navigationTilt(map: MapPalette): Double = if (map.buildings3d) 55.0 else 45.0

/** The free map (home, arrival, the car without a trip): flat, or tilted with 3D buildings, else they look flat. */
fun browseTilt(map: MapPalette): Double = if (map.buildings3d) 45.0 else 0.0

/**
 * The map behind every screen: MapLibre with the theme's generated style when a [LocalMapSource] is
 * provided, otherwise the [PlaceholderMap]. The own vehicle is drawn by the theme's vehicle slot.
 */
@Composable
fun ThemedMap(
    modifier: Modifier = Modifier,
    camera: MapCamera?,
    route: List<GeoPoint> = emptyList(),
    anchor: MapAnchor = MapAnchor(),
    showVehicle: Boolean = true,
    onUserMovedMap: () -> Unit = {},
    placeholderScene: PlaceholderScene = PlaceholderScene.City,
    placeholderRoute: Boolean = false,
    showTraffic: Boolean = false,
    hazard: Hazard? = null,
    zoom: Float = 1f,
    /** A long press on the map; null disables it. */
    onLongPress: ((GeoPoint) -> Unit)? = null,
    /** A chosen location, marked with the theme's pin. */
    pin: GeoPoint? = null,
    /** Other routes to choose from, drawn under the route in the theme's alternative colour. */
    alternatives: List<List<GeoPoint>> = emptyList(),
    /** Live traffic as GeoJSON (lines and points with a "level"), drawn when [showTraffic] is on. */
    traffic: String? = null,
    /** Reports and matrix gantries drawn at their place, in the theme's marker and matrix board slots. */
    marks: List<MapMark> = emptyList(),
    /** Called when the map comes to rest, with the part on screen (to load charging and fuel places for it). */
    onVisibleArea: ((MapArea) -> Unit)? = null,
    /** A tap on a charging location or fuel station; null: not tappable. */
    onPlaceClick: ((MapPlace) -> Unit)? = null,
    /** A tap on a closure or roadworks in the area (its icon on the map); null: not tappable. */
    onClosureClick: ((RoadClosure) -> Unit)? = null,
    /** A tap on one of the [alternatives] (its index); null: not tappable. */
    onAlternativeClick: ((Int) -> Unit)? = null,
    /** Called when the map gets turned away from north, or back. */
    onRotated: ((Boolean) -> Unit)? = null,
    /** Raise to turn the map back to north. */
    northUp: Int = 0,
    /** The lanes of the junction ahead, drawn on the road with the route line in its lane; null: none. */
    lanes: LaneGuide? = null,
) {
    val source = LocalMapSource.current
    val hidden = LocalMapHidden.current
    val shownMarks = remember(marks, hidden) { marks.without(hidden) }
    if (source == null || camera == null) {
        Box(modifier) {
            PlaceholderMap(
                Modifier.fillMaxSize(),
                placeholderScene,
                placeholderRoute,
                showTraffic,
                hazard,
                showVehicle,
                anchor,
                zoom,
            )
            // The placeholder has no real coordinates: show the pin in the middle.
            if (pin != null) PinMarker(Modifier.align(Alignment.Center))
        }
    } else {
        BrumiMap(
            modifier,
            source,
            camera,
            route,
            anchor,
            showVehicle,
            onUserMovedMap,
            onLongPress,
            pin,
            alternatives,
            traffic.takeIf { showTraffic },
            shownMarks,
            onVisibleArea,
            onPlaceClick,
            onClosureClick,
            onAlternativeClick,
            onRotated,
            northUp,
            lanes.takeIf { MapItem.LANES !in hidden },
            hidden,
        )
    }
}

/** The theme's pin, with its point at the bottom centre. */
@Composable
private fun PinMarker(modifier: Modifier) {
    val t = BrumiTheme.current
    Box(modifier.padding(bottom = PIN_SIZE)) {
        ThemedIcon("pin", t.colors.accent, size = PIN_SIZE)
    }
}

private val PIN_SIZE = 40.dp

/** Charging and fuel places appear from this zoom level (a town) and get their card from the next. */
private const val PLACE_ZOOM = 12.5
private const val PLACE_EXPANDED_ZOOM = 15.5

/** Between this and [PLACE_EXPANDED_ZOOM] chargers show their free points next to the disc. */
private const val PLACE_COUNT_ZOOM = 14.0

/** Closures and roadworks off the route: from a regional zoom on, so a zoomed-out map stays clear. */
private const val AMBIENT_ZOOM = 10.5

@Composable
private fun BrumiMap(
    modifier: Modifier,
    source: MapSource,
    camera: MapCamera,
    route: List<GeoPoint>,
    anchor: MapAnchor,
    showVehicle: Boolean,
    onUserMovedMap: () -> Unit,
    onLongPress: ((GeoPoint) -> Unit)?,
    pin: GeoPoint?,
    alternatives: List<List<GeoPoint>>,
    traffic: String?,
    marks: List<MapMark>,
    onVisibleArea: ((MapArea) -> Unit)?,
    onPlaceClick: ((MapPlace) -> Unit)?,
    onClosureClick: ((RoadClosure) -> Unit)?,
    onAlternativeClick: ((Int) -> Unit)?,
    onRotated: ((Boolean) -> Unit)?,
    northUp: Int,
    lanes: LaneGuide?,
    hidden: Set<MapItem>,
) {
    val theme = BrumiTheme.current
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pois = LocalMapPois.current
    val styleJson =
        remember(theme.map, source, hidden, pois) {
            MapStyle.build(theme.map, source, hidden = hidden, pois = pois)
        }
    val palette = theme.map
    val icons = theme.icons
    val screenDensity = LocalDensity.current.density
    val mapView =
        remember {
            MapLibre.getInstance(context)
            // Texture mode draws the map in the same frame as the overlays on top of it, so they move together.
            MapView(
                context,
                MapLibreMapOptions.createFromAttributes(context).textureMode(true),
            ).apply { onCreate(null) }
        }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val onMoved by rememberUpdatedState(onUserMovedMap)
    val onLong by rememberUpdatedState(onLongPress)
    val onPlace by rememberUpdatedState(onPlaceClick)
    val onClosure by rememberUpdatedState(onClosureClick)
    val onAlternative by rememberUpdatedState(onAlternativeClick)
    val currentAlternatives by rememberUpdatedState(alternatives)
    val currentMarks by rememberUpdatedState(marks)
    val onRotate by rememberUpdatedState(onRotated)
    val rotated = remember { BooleanArray(1) }
    // Bumped on every camera move. Overlays tied to a coordinate read it while being placed, not while being
    // composed: a pan then only moves them, in the same frame as the map, without rebuilding the screen.
    var cameraTick by remember { mutableIntStateOf(0) }
    val currentOnArea = rememberUpdatedState(onVisibleArea)
    val tick = { cameraTick }
    // Whether this map has been put anywhere yet; a fresh map without one starts at zoom 0 (the whole world).
    var positioned by remember { mutableStateOf(false) }
    // When the camera last moved to a followed position; sets the length of the next move.
    // Not state: reading or writing it must not cause a recomposition.
    val lastFollow = remember { LongArray(1) }

    DisposableEffect(lifecycle, mapView) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        mapView.onStart()
                        // Back from the background: jump to the next followed position instead of gliding there.
                        lastFollow[0] = SNAP_NEXT
                    }
                    Lifecycle.Event.ON_RESUME -> mapView.onResume()
                    Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                    Lifecycle.Event.ON_STOP -> mapView.onStop()
                    else -> Unit
                }
            }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            m.uiSettings.isLogoEnabled = false
            m.uiSettings.isAttributionEnabled = false
            m.uiSettings.isCompassEnabled = false
            // A new map (another screen, or the same screen after a theme change) starts where the last one was.
            LastCamera.position?.let {
                m.moveCamera(CameraUpdateFactory.newCameraPosition(it))
                positioned = true
            }
            m.addOnCameraIdleListener {
                LastCamera.position = m.cameraPosition
                val bounds = m.projection.visibleRegion.latLngBounds
                currentOnArea.value?.invoke(
                    MapArea(
                        bounds.longitudeWest,
                        bounds.latitudeSouth,
                        bounds.longitudeEast,
                        bounds.latitudeNorth,
                        m.cameraPosition.zoom,
                    ),
                )
            }
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) onMoved()
            }
            m.addOnCameraMoveListener {
                cameraTick++
                val bearing = m.cameraPosition.bearing
                val now = bearing > NORTH_MARGIN && bearing < 360 - NORTH_MARGIN
                if (now != rotated[0]) {
                    rotated[0] = now
                    onRotate?.invoke(now)
                }
            }
            m.addOnMapClickListener { latLng ->
                val density = context.resources.displayMetrics.density
                // A closure's icon first: it is drawn on top of the places.
                val closure = onClosure?.let { closureAt(m, latLng, currentMarks, density) }
                if (closure != null) {
                    onClosure?.invoke(closure)
                    return@addOnMapClickListener true
                }
                val handler = onPlace
                val hit = handler?.let { placeAt(m, latLng, currentMarks, density) }
                if (hit != null) {
                    handler(hit)
                    return@addOnMapClickListener true
                }
                // Another route to choose: a tap on its line picks it.
                val other = onAlternative?.let { alternativeAt(m, latLng, currentAlternatives, density) }
                other?.let { onAlternative?.invoke(it) }
                other != null
            }
            m.addOnMapLongClickListener { latLng ->
                val handler = onLong ?: return@addOnMapLongClickListener false
                handler(GeoPoint(latLng.latitude, latLng.longitude))
                true
            }
            map = m
        }
    }
    LaunchedEffect(map, styleJson, icons) {
        val m = map ?: return@LaunchedEffect
        style = null
        m.setStyle(Style.Builder().fromJson(styleJson)) { loaded ->
            Halftone.addImages(loaded, palette, screenDensity)
            RoadShields.addImages(loaded, palette.roadShields, screenDensity)
            if (pois.isNotEmpty()) PoiLayers.addImages(loaded, palette, icons, screenDensity)
            style = loaded
        }
    }
    LaunchedEffect(map, northUp) {
        val m = map ?: return@LaunchedEffect
        if (northUp > 0) m.animateCamera(CameraUpdateFactory.bearingTo(0.0), NORTH_MILLIS)
    }
    LaunchedEffect(style, route) {
        style?.getSourceAs<GeoJsonSource>(MapStyle.ROUTE_SOURCE)?.setGeoJson(
            if (route.size >= 2) MapStyle.routeGeoJson(route) else """{"type":"FeatureCollection","features":[]}""",
        )
    }

    LaunchedEffect(style, lanes) {
        style?.getSourceAs<GeoJsonSource>(LaneLayers.SOURCE)?.setGeoJson(LaneLayers.geoJson(lanes))
    }

    LaunchedEffect(style, traffic) {
        style?.getSourceAs<GeoJsonSource>(MapStyle.TRAFFIC_SOURCE)?.setGeoJson(
            traffic ?: MapStyle.linesGeoJson(emptyList()),
        )
    }
    // The marks change with every position (limits, pins); the stretches in them hardly ever. Only a real change
    // sends the map a new line source.
    val stretches = marks.filterIsInstance<MapMark.Stretch>().map { it.points }
    LaunchedEffect(style, stretches) {
        style?.getSourceAs<GeoJsonSource>(MapStyle.STRETCH_SOURCE)?.setGeoJson(MapStyle.stretchesGeoJson(stretches))
    }
    LaunchedEffect(style, alternatives) {
        style?.getSourceAs<GeoJsonSource>(MapStyle.ALTERNATIVES_SOURCE)?.setGeoJson(MapStyle.linesGeoJson(alternatives))
    }

    // Where the vehicle is: the target while following, otherwise where it was last followed (or as given).
    val following = camera.follow && camera.vehicle == null
    // Remembered across maps too, so the vehicle is still there after a theme change or another screen.
    var lastFollowed by remember { mutableStateOf(LastCamera.vehicle) }
    var vehicleBearing by remember { mutableStateOf(LastCamera.vehicleBearing) }
    SideEffect {
        if (following) {
            lastFollowed = camera.target
            vehicleBearing = camera.bearing
            LastCamera.vehicle = camera.target
            LastCamera.vehicleBearing = camera.bearing
        }
    }
    val vehicleAt = camera.vehicle ?: if (following) camera.target else lastFollowed
    // Back to following after the driver moved the map: until the camera is back, the vehicle stays on its place on
    // the map and rides along with it, instead of waiting at the anchor while the map moves on its own.
    val wasFollowing = remember { booleanArrayOf(camera.follow) }
    var catchingUp by remember { mutableStateOf(false) }
    if (camera.follow != wasFollowing[0]) {
        wasFollowing[0] = camera.follow
        catchingUp = camera.follow && positioned
    }

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        LaunchedEffect(map, camera, w, h, anchor) {
            val m = map ?: return@LaunchedEffect
            if (!camera.follow) {
                // The driver moves the map; only a map that has never been placed goes to the screen's camera.
                if (!positioned) {
                    m.moveCamera(
                        CameraUpdateFactory.newCameraPosition(
                            CameraPosition
                                .Builder()
                                .target(LatLng(camera.target.lat, camera.target.lon))
                                .zoom(camera.zoom)
                                .build(),
                        ),
                    )
                    positioned = true
                }
                return@LaunchedEffect
            }
            positioned = true
            // Padding moves the camera's centre to the anchor point.
            val left = ((2 * anchor.x - 1) * w).coerceAtLeast(0f).toDouble()
            val right = ((1 - 2 * anchor.x) * w).coerceAtLeast(0f).toDouble()
            val top = ((2 * anchor.y - 1) * h).coerceAtLeast(0f).toDouble()
            val bottom = ((1 - 2 * anchor.y) * h).coerceAtLeast(0f).toDouble()
            val position =
                CameraPosition
                    .Builder()
                    .target(LatLng(camera.target.lat, camera.target.lon))
                    .zoom(camera.zoom)
                    .bearing(camera.bearing)
                    .tilt(camera.tilt)
                    .padding(left, top, right, bottom)
                    .build()
            // Linear, and as long as the time since the previous position: each move runs straight into the next,
            // so the map glides instead of stopping briefly at every fix.
            val now = SystemClock.elapsedRealtime()
            if (lastFollow[0] == SNAP_NEXT) {
                lastFollow[0] = now
                m.moveCamera(CameraUpdateFactory.newCameraPosition(position))
                catchingUp = false
                return@LaunchedEffect
            }
            val interval =
                if (lastFollow[0] == 0L || catchingUp) FOLLOW_DEFAULT_MILLIS else now - lastFollow[0]
            lastFollow[0] = now
            val duration = (interval * FOLLOW_OVERLAP).toLong().coerceIn(FOLLOW_MIN_MILLIS, FOLLOW_MAX_MILLIS)
            m.easeCamera(
                CameraUpdateFactory.newCameraPosition(position),
                duration.toInt(),
                false,
                object : MapLibreMap.CancelableCallback {
                    // The next fix comes before a move ends and takes over from where the camera is: catching up
                    // is over then too. Waiting only for a finish kept it going for good, and the vehicle jumped
                    // from fix to fix instead of gliding with the map.
                    override fun onCancel() {
                        catchingUp = false
                    }

                    override fun onFinish() {
                        catchingUp = false
                    }
                },
            )
        }
        AndroidView({ mapView }, Modifier.fillMaxSize())
        val m = map
        val ornament = theme.slots.mapDecoration.takeIf { MapItem.DECORATION !in hidden }
        if (m != null && ornament != null) MapOrnaments(m, tick, w, h, ornament)
        if (MapItem.DECORATION !in hidden) {
            theme.slots.mapOverlay?.invoke(MapOverlayParams(LocalMapAnimated.current), Modifier.fillMaxSize())
        }
        if (pin != null && m != null) {
            val pinPx = with(density) { PIN_SIZE.toPx() }
            AtPoint(m, pin, tick, bottom = true, extraLift = -pinPx) { PinMarker(Modifier) }
        }
        if (m != null && marks.isNotEmpty()) {
            // Only the marks on or near the screen; the set changes far less often than the camera.
            val visible by remember(m, marks, w, h) {
                derivedStateOf {
                    tick()
                    val zoom = m.cameraPosition.zoom
                    marks.filter { mark ->
                        // Stretches are lines in the map's own style, not markers.
                        if (mark is MapMark.Stretch) return@filter false
                        if (mark is MapMark.Place && zoom < PLACE_ZOOM) return@filter false
                        if (mark is MapMark.Report && mark.ambient && zoom < AMBIENT_ZOOM) return@filter false
                        val screen = m.projection.toScreenLocation(LatLng(mark.point.lat, mark.point.lon))
                        screen.x in -MARK_MARGIN..w + MARK_MARGIN && screen.y in -MARK_MARGIN..h + MARK_MARGIN
                    }
                }
            }
            visible.forEach { mark ->
                key(mark) {
                    when (mark) {
                        // Reports and new limits stand beside the road with a line to their place (the designs'
                        // tips); a gantry stands above the road, its foot on it.
                        // Off the route: only the icon, in the colour of its kind; the text belongs to the route.
                        is MapMark.Report if mark.ambient ->
                            AtPoint(m, mark.point, tick, bottom = false) {
                                theme.slots.mapMarker(MapMarkerParams(mark.hazard), Modifier)
                            }
                        is MapMark.Report ->
                            AtCallout(
                                m,
                                mark.point,
                                tick,
                                anchor.x * w,
                                screenWidth = w.takeIf { mark.ambient },
                            ) { side ->
                                theme.slots.mapCallout(MapCalloutParams(hazard = mark.hazard, side = side), Modifier)
                            }
                        is MapMark.LimitChange ->
                            AtCallout(m, mark.point, tick, anchor.x * w) { side ->
                                theme.slots.mapCallout(
                                    MapCalloutParams(limitKmh = mark.limitKmh, side = side),
                                    Modifier,
                                )
                            }
                        is MapMark.Place ->
                            AtPoint(m, mark.point, tick, bottom = false) {
                                val zoom by remember(m) { derivedStateOf { tick().let { m.cameraPosition.zoom } } }
                                // Taps come through the map's own click listener: a marker never stops a pan.
                                theme.slots.mapPlace(
                                    MapPlaceParams(
                                        mark.place,
                                        expanded = zoom >= PLACE_EXPANDED_ZOOM,
                                        count = zoom >= PLACE_COUNT_ZOOM,
                                    ),
                                    Modifier,
                                )
                            }
                        is MapMark.Gantry ->
                            AtPoint(m, mark.point, tick, bottom = true) {
                                theme.slots.matrixBoard(
                                    MatrixBoardParams(mark.board),
                                    Modifier.graphicsLayer {
                                        scaleX = GANTRY_SCALE
                                        scaleY = GANTRY_SCALE
                                        transformOrigin = TransformOrigin(0.5f, 1f)
                                    },
                                )
                            }
                        is MapMark.Pin ->
                            AtPoint(m, mark.point, tick, bottom = true) {
                                theme.slots.mapPin(MapPinParams(mark.kind, mark.name, mark.number), Modifier)
                            }
                        is MapMark.Stretch -> Unit
                    }
                }
            }
        }
        // The vehicle stays on its place on the map while the driver drags or pans the map.
        if (showVehicle && (!following || catchingUp) && m != null && vehicleAt != null) {
            // The map keeps its own heading here, so the vehicle turns to its last heading.
            val mapBearing by remember(m) { derivedStateOf { tick().let { m.cameraPosition.bearing } } }
            val heading = if (following) camera.bearing else vehicleBearing
            AtPoint(m, vehicleAt, tick, bottom = false) {
                theme.slots.vehicle(VehicleParams(bearing = (heading - mapBearing).toFloat()), Modifier)
            }
        } else if (showVehicle && camera.follow) {
            // While following, the vehicle stays at the anchor and the map glides underneath it. Drawing it at the
            // new position instead would make it jump ahead at every fix while the camera is still on its way.
            Box(
                Modifier.layout { measurable, constraints ->
                    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        p.place(
                            IntOffset(
                                (constraints.maxWidth * anchor.x - p.width / 2f).roundToInt(),
                                (constraints.maxHeight * anchor.y - p.height / 2f).roundToInt(),
                            ),
                        )
                    }
                },
            ) {
                // The map rotates with the heading, so the vehicle always points up.
                theme.slots.vehicle(VehicleParams(bearing = 0f), Modifier)
            }
        }
    }
}

/**
 * The charging or fuel place drawn where the map was tapped: within reach of its disc, or of its card when zoomed
 * in far enough for cards. The nearest wins.
 */
private fun placeAt(m: MapLibreMap, at: LatLng, marks: List<MapMark>, density: Float): MapPlace? {
    val zoom = m.cameraPosition.zoom
    if (zoom < PLACE_ZOOM) return null
    val tap = m.projection.toScreenLocation(at)
    val halfWidth =
        when {
            zoom >= PLACE_EXPANDED_ZOOM -> CARD_HALF_WIDTH_DP
            zoom >= PLACE_COUNT_ZOOM -> COUNT_HALF_WIDTH_DP
            else -> DISC_REACH_DP
        } * density
    val halfHeight = (if (zoom >= PLACE_EXPANDED_ZOOM) CARD_HALF_HEIGHT_DP else DISC_REACH_DP) * density
    return marks
        .filterIsInstance<MapMark.Place>()
        .map { it to m.projection.toScreenLocation(LatLng(it.point.lat, it.point.lon)) }
        .filter { (_, p) -> kotlin.math.abs(p.x - tap.x) <= halfWidth && kotlin.math.abs(p.y - tap.y) <= halfHeight }
        .minByOrNull { (_, p) -> (p.x - tap.x) * (p.x - tap.x) + (p.y - tap.y) * (p.y - tap.y) }
        ?.first
        ?.place
}

/** The closure or roadworks whose icon is under the tap, when the map shows them. */
private fun closureAt(m: MapLibreMap, at: LatLng, marks: List<MapMark>, density: Float): RoadClosure? {
    if (m.cameraPosition.zoom < AMBIENT_ZOOM) return null
    val tap = m.projection.toScreenLocation(at)
    val reach = DISC_REACH_DP * density
    return marks
        .filterIsInstance<MapMark.Report>()
        .mapNotNull { mark ->
            mark.closure?.let {
                it to
                    m.projection.toScreenLocation(LatLng(mark.point.lat, mark.point.lon))
            }
        }.filter { (_, p) -> kotlin.math.abs(p.x - tap.x) <= reach && kotlin.math.abs(p.y - tap.y) <= reach }
        .minByOrNull { (_, p) -> (p.x - tap.x) * (p.x - tap.x) + (p.y - tap.y) * (p.y - tap.y) }
        ?.first
}

/** The index of the alternative route whose line passes within reach of the tap, the nearest one. */
private fun alternativeAt(m: MapLibreMap, at: LatLng, lines: List<List<GeoPoint>>, density: Float): Int? {
    val tap = m.projection.toScreenLocation(at)
    val reach = LINE_REACH_DP * density
    return lines
        .mapIndexedNotNull { i, line ->
            val screen = line.map { m.projection.toScreenLocation(LatLng(it.lat, it.lon)) }
            val d =
                screen
                    .zipWithNext { a, b -> segmentDistance(tap.x, tap.y, a.x, a.y, b.x, b.y) }
                    .minOrNull() ?: return@mapIndexedNotNull null
            (i to d).takeIf { d <= reach }
        }.minByOrNull { it.second }
        ?.first
}

/** Distance in pixels from point (px, py) to the segment a–b. */
private fun segmentDistance(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax
    val dy = by - ay
    val len = dx * dx + dy * dy
    val t = if (len == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / len).coerceIn(0f, 1f)
    val x = ax + t * dx - px
    val y = ay + t * dy - py
    return kotlin.math.sqrt(x * x + y * y)
}

/** How far from a route line a tap still picks it. */
private const val LINE_REACH_DP = 18f

/** Degrees from north before the map counts as turned. */
private const val NORTH_MARGIN = 1.0
private const val NORTH_MILLIS = 400

private const val DISC_REACH_DP = 22f
private const val CARD_HALF_WIDTH_DP = 70f
private const val COUNT_HALF_WIDTH_DP = 36f
private const val CARD_HALF_HEIGHT_DP = 22f

/** The last camera of any map, so a new map continues where the previous one was. */
private object LastCamera {
    var position: CameraPosition? = null

    /** Where the vehicle was last followed, and its heading. */
    var vehicle: GeoPoint? = null
    var vehicleBearing: Double = 0.0
}

/**
 * Places [content] with its centre (or, with [bottom], its bottom centre) on [point], [extraLift] px higher.
 * The map position is worked out while placing, so a camera move ([tick]) only moves the content.
 */
@Composable
private fun AtPoint(
    map: MapLibreMap,
    point: GeoPoint,
    tick: () -> Int,
    bottom: Boolean,
    extraLift: Float = 0f,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier.layout { measurable, constraints ->
            val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            layout(constraints.maxWidth, constraints.maxHeight) {
                tick()
                val screen = map.projection.toScreenLocation(LatLng(point.lat, point.lon))
                val up = if (bottom) p.height.toFloat() else p.height / 2f
                p.place(IntOffset((screen.x - p.width / 2f).roundToInt(), (screen.y - up - extraLift).roundToInt()))
            }
        },
    ) { content() }
}

/**
 * Places a map callout so its dot is on [point]. It stands on the right of the road, unless the place is clearly
 * left of the vehicle ([vehicleX]): then on the left, pointing away from the route.
 */
@Composable
private fun AtCallout(
    map: MapLibreMap,
    point: GeoPoint,
    tick: () -> Int,
    vehicleX: Float,
    /**
     * Marks off the route ([screenWidth] given): the callout stays right of its place while the map is panned and
     * only goes left when it would run under the buttons on the right, so it does not jump at the vehicle.
     */
    screenWidth: Float? = null,
    content: @Composable (CalloutSide) -> Unit,
) {
    val density = LocalDensity.current
    val dot = with(density) { CALLOUT_DOT.toPx() }
    val leftMargin = with(density) { CALLOUT_SIDE_MARGIN.toPx() }
    val edge = with(density) { CALLOUT_EDGE_INSET.toPx() }
    val hysteresis = with(density) { CALLOUT_SIDE_MARGIN.toPx() * 2 }
    val width = remember { floatArrayOf(0f) }
    val last = remember { arrayOf(CalloutSide.RIGHT) }
    val side by remember(map, point, vehicleX, screenWidth) {
        derivedStateOf {
            tick()
            val x = map.projection.toScreenLocation(LatLng(point.lat, point.lon)).x
            val next =
                if (screenWidth == null) {
                    if (x < vehicleX - leftMargin) CalloutSide.LEFT else CalloutSide.RIGHT
                } else {
                    val room = screenWidth - edge - (if (last[0] == CalloutSide.LEFT) hysteresis else 0f)
                    if (x + width[0] > room) CalloutSide.LEFT else CalloutSide.RIGHT
                }
            last[0] = next
            next
        }
    }
    Box(
        Modifier.layout { measurable, constraints ->
            val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            width[0] = p.width.toFloat()
            layout(constraints.maxWidth, constraints.maxHeight) {
                tick()
                val screen = map.projection.toScreenLocation(LatLng(point.lat, point.lon))
                val x = if (side == CalloutSide.RIGHT) screen.x - dot / 2 else screen.x - p.width + dot / 2
                p.place(IntOffset(x.roundToInt(), (screen.y - p.height / 2f).roundToInt()))
            }
        },
    ) { content(side) }
}

/** How far left of the vehicle a place must be before its callout goes to the left. */
private val CALLOUT_SIDE_MARGIN = 24.dp

/** Room kept free on the right for the map buttons. */
private val CALLOUT_EDGE_INSET = 72.dp

private const val MARK_MARGIN = 200f

/** Marks [lastFollow]-style timestamps: the next followed position is jumped to, not eased. */
private const val SNAP_NEXT = -1L

/** Camera moves while following: a little longer than the time between fixes, so they join up. */
private const val FOLLOW_OVERLAP = 1.1
private const val FOLLOW_DEFAULT_MILLIS = 1_000L
private const val FOLLOW_MIN_MILLIS = 300L
private const val FOLLOW_MAX_MILLIS = 1_600L

private const val GANTRY_SCALE = 0.55f

/** Camera that shows the whole route. */
fun overviewCamera(points: List<GeoPoint>): MapCamera {
    val minLat = points.minOf { it.lat }
    val maxLat = points.maxOf { it.lat }
    val minLon = points.minOf { it.lon }
    val maxLon = points.maxOf { it.lon }
    val center = GeoPoint((minLat + maxLat) / 2, (minLon + maxLon) / 2)
    val spanMeters =
        maxOf(
            GeoPoint(minLat, minLon).distanceTo(GeoPoint(maxLat, minLon)),
            GeoPoint(minLat, minLon).distanceTo(GeoPoint(minLat, maxLon)) * 0.6,
            300.0,
        )
    // At zoom 15 about 1.5 m per dp (512 px tiles) at our latitudes; a phone shows about 360 dp of map next to the panel.
    val metersPerDpAt15 = metersPerDpAt15(center.lat)
    val zoom = 15 - ln(spanMeters * 1.5 / (metersPerDpAt15 * 360)) / ln(2.0)
    return MapCamera(center, zoom = zoom.coerceIn(5.0, 16.0))
}

/**
 * The whole route in a free area of [widthDp] x [heightDp] (the car screen next to its cards), with a
 * margin. Put the map's anchor in the middle of that area.
 */
fun overviewCamera(
    points: List<GeoPoint>,
    widthDp: Float,
    heightDp: Float,
): MapCamera {
    val minLat = points.minOf { it.lat }
    val maxLat = points.maxOf { it.lat }
    val minLon = points.minOf { it.lon }
    val maxLon = points.maxOf { it.lon }
    val center = GeoPoint((minLat + maxLat) / 2, (minLon + maxLon) / 2)
    val northSouth = GeoPoint(minLat, center.lon).distanceTo(GeoPoint(maxLat, center.lon))
    val eastWest = GeoPoint(center.lat, minLon).distanceTo(GeoPoint(center.lat, maxLon))
    val metersPerDpAt15 = metersPerDpAt15(center.lat)
    // 80 % of the area, so the route does not touch the cards.
    val needed = maxOf(northSouth / (heightDp * 0.8), eastWest / (widthDp * 0.8), 300.0 / widthDp) / metersPerDpAt15
    val zoom = 15 - ln(needed) / ln(2.0)
    return MapCamera(center, zoom = zoom.coerceIn(5.0, 16.0))
}

/** Metres per dp at zoom 15 (512 px tiles) at latitude [lat]: about 1.5 m at our latitudes. */
private fun metersPerDpAt15(lat: Double): Double = 78_271.5 * cos(Math.toRadians(lat)) / 32_768.0
