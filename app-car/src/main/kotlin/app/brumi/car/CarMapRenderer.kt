package app.brumi.car

import android.app.Presentation
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Bundle
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.versioning.CarAppApiLevels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.brumi.core.map.LocalMapAnimated
import app.brumi.core.map.LocalMapHidden
import app.brumi.core.map.LocalMapPois
import app.brumi.core.map.LocalMapSource
import app.brumi.core.map.MapAnchor
import app.brumi.core.map.MapCamera
import app.brumi.core.map.ThemedMap
import app.brumi.core.map.browseTilt
import app.brumi.core.map.navigationTilt
import app.brumi.core.map.overviewCamera
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Germany
import app.brumi.core.model.MapMark
import app.brumi.core.model.Route
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import app.brumi.core.theme.slots.NavigationHudActions
import app.brumi.core.theme.slots.NavigationHudParams

/** What the car map shows: free browsing, the route choices before the trip, or the trip itself. */
sealed interface CarMapMode {
    data object Browse : CarMapMode

    data class Preview(val routes: List<Route>, val selected: Int) : CarMapMode

    data object Navigate : CarMapMode
}

/**
 * Draws the theme's map on the car's surface. MapLibre needs a View, so the map is composed in a
 * [Presentation] on a virtual display that renders into the car's surface: the same [ThemedMap], vehicle,
 * report markers and speed sign as on the phone. Day or night follows the car ([CarContext.isDarkMode]).
 */
class CarMapRenderer(
    private val carContext: CarContext,
    private val bridge: CarBridge,
) : SurfaceCallback {
    var mode by mutableStateOf<CarMapMode>(CarMapMode.Browse)

    /** Browsing: where the map looks and how far it is zoomed in; null follows the own position. */
    private var browseCenter by mutableStateOf<GeoPoint?>(null)
    private var browseZoom by mutableStateOf(BROWSE_ZOOM)
    private var visible by mutableStateOf<Rect?>(null)

    /** For tests: the car API level of a pretend host. */
    internal var hostLevelForTest: Int? = null

    /** The level agreed with the host; null while not yet agreed (the first screen can come before that). */
    internal fun hostLevelOrNull(): Int? = hostLevelForTest ?: runCatching { carContext.carAppApiLevel }.getOrNull()

    /** The level agreed with the host; unknown counts as the oldest. */
    internal fun hostLevel(): Int = hostLevelOrNull() ?: CarAppApiLevels.LEVEL_1

    /** A list or the report tiles the theme draws over the map (see [CarPanelScreen]). */
    var panel by mutableStateOf<CarPanel?>(null)
        private set

    /** The buttons of the screen that shows [panel]. */
    private var panelButtons by mutableStateOf<List<CarButton>>(emptyList())

    fun showPanel(
        p: CarPanel,
        buttons: List<CarButton> = emptyList(),
    ) {
        panel = p
        panelButtons = buttons
    }

    /** Removes the panel of [owner]; a panel another screen put up in the meantime stays. */
    fun hidePanel(owner: Any) {
        if (panel?.owner === owner) {
            panel = null
            panelButtons = emptyList()
        }
    }

    /** The part that stays free when the host shows or hides its buttons; the theme's display lives here. */
    private var stable by mutableStateOf<Rect?>(null)
    private var size by mutableStateOf(0 to 0)
    private var night by mutableStateOf(carContext.isDarkMode)

    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var composeView: ComposeView? = null
    private val owner = PresentationOwner()

    fun register() {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(this)
    }

    /** While navigating: zoom steps on top of the automatic zoom, and where the driver panned to (null follows). */
    private var navZoomOffset by mutableStateOf(0.0)
    private var navPanCenter by mutableStateOf<GeoPoint?>(null)

    /** What the buttons of the theme's navigation display do; set by the navigation screen. */
    var hudActions by mutableStateOf(NavigationHudActions())

    /** Where the vehicle is while navigating, so panning starts there. */
    private var navPosition: GeoPoint? = null

    fun onDarkModeChanged() {
        night = carContext.isDarkMode
    }

    /** "Centreren": follow the own position (or the vehicle while navigating) again. */
    fun recenter() {
        browseCenter = null
        browseZoom = BROWSE_ZOOM
        navPanCenter = null
        navZoomOffset = 0.0
    }

    fun zoom(by: Double) {
        if (mode == CarMapMode.Navigate) {
            navZoomOffset = (navZoomOffset + by).coerceIn(-NAV_ZOOM_RANGE, NAV_ZOOM_RANGE)
        } else {
            browseZoom = (browseZoom + by).coerceIn(MIN_ZOOM, MAX_ZOOM)
        }
    }

    override fun onSurfaceAvailable(container: SurfaceContainer) {
        val surface = container.surface ?: return
        release()
        size = container.width to container.height
        val dm = carContext.getSystemService(DisplayManager::class.java)
        val vd =
            dm.createVirtualDisplay(
                "brumi-car-map",
                container.width,
                container.height,
                container.dpi,
                surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
            )
        display = vd
        val p = Presentation(carContext, vd.display)
        val view =
            ComposeView(p.context).apply {
                setContent { CarMap() }
            }
        p.setContentView(view)
        composeView = view
        p.window?.decorView?.let {
            it.setViewTreeLifecycleOwner(owner)
            it.setViewTreeSavedStateRegistryOwner(owner)
        }
        owner.resume()
        p.show()
        presentation = p
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        visible = visibleArea
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        stable = stableArea
        if (visible == null) visible = stableArea
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        val navigating = mode == CarMapMode.Navigate
        if (mode != CarMapMode.Browse && !navigating) return
        val center =
            if (navigating) {
                navPanCenter ?: navPosition ?: bridge.position.value
            } else {
                browseCenter
                    ?: bridge.position.value
            }
        val zoom = if (navigating) NAV_ZOOM + navZoomOffset else browseZoom
        // Metres per pixel at this zoom (512 px tiles), roughly; enough for panning.
        val metersPerPx = 78_271.5 / Math.pow(2.0, zoom) * Math.cos(Math.toRadians(center.lat)) / 2
        val moved = center.offset(northMeters = distanceY * metersPerPx, eastMeters = distanceX * metersPerPx)
        if (navigating) navPanCenter = moved else browseCenter = moved
    }

    /**
     * A tap on the map: passed on to the composition, so the buttons the theme draws on the car screen work
     * like on the phone (hosts from car API level 5 report taps).
     */
    override fun onClick(x: Float, y: Float) {
        val root = composeView?.getChildAt(0) as? ViewRootForTest ?: return
        topClickableAt(root.semanticsOwner.rootSemanticsNode, Offset(x, y))
            ?.config
            ?.get(SemanticsActions.OnClick)
            ?.action
            ?.invoke()
    }

    /** The last drawn (topmost) element under [point] that reacts to a click. */
    private fun topClickableAt(
        node: SemanticsNode,
        point: Offset,
    ): SemanticsNode? {
        node.children.asReversed().forEach { child -> topClickableAt(child, point)?.let { return it } }
        return node.takeIf { SemanticsActions.OnClick in it.config && it.boundsInRoot.contains(point) }
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        zoom(Math.log(scaleFactor.toDouble()) / Math.log(2.0))
    }

    override fun onSurfaceDestroyed(container: SurfaceContainer) {
        release()
    }

    private fun release() {
        presentation?.dismiss()
        presentation = null
        composeView = null
        display?.release()
        display = null
    }

    @Composable
    private fun CarMap() {
        val spec by bridge.theme.collectAsState()
        val position by bridge.position.collectAsState()
        val trip by bridge.trip.collectAsState(null)
        val places by bridge.places.collectAsState(emptyList())
        val hidden by bridge.mapHidden.collectAsState(emptySet())
        val pois by bridge.mapPois.collectAsState(emptySet())
        BrumiTheme(spec, night) {
            CompositionLocalProvider(
                LocalMapSource provides bridge.mapSource,
                LocalMapHidden provides hidden,
                LocalMapAnimated provides false,
                LocalMapPois provides pois,
            ) {
                val (w, h) = size
                val shown = panel
                val density = LocalDensity.current.density
                // The map's free part: right of the theme's panel when one is shown.
                val area =
                    visible?.let { v ->
                        val s = stable
                        if (shown != null && s != null) {
                            Rect(
                                maxOf(v.left, s.left + ((PANEL_WIDTH_DP + PANEL_GAP_DP) * density).toInt()),
                                v.top,
                                v.right,
                                v.bottom,
                            )
                        } else {
                            v
                        }
                    }
                // The vehicle sits low in the part of the screen the template leaves free.
                // While navigating the theme's display takes the left, as on a phone in landscape.
                val anchor =
                    when {
                        mode == CarMapMode.Navigate -> MapAnchor(0.66f, 0.8f)
                        area != null && w > 0 && h > 0 ->
                            MapAnchor(area.exactCenterX() / w, (area.top + area.height() * 0.72f) / h)
                        else -> MapAnchor(0.5f, 0.7f)
                    }
                val m = mode
                val u = trip?.update
                // A route overview fits the free area next to the route list, not the whole screen.
                val previewAnchor =
                    if (area != null &&
                        w > 0 &&
                        h > 0
                    ) {
                        MapAnchor(area.exactCenterX() / w, area.exactCenterY() / h)
                    } else {
                        MapAnchor()
                    }
                val camera =
                    when {
                        m is CarMapMode.Preview && m.routes.isNotEmpty() ->
                            if (area != null) {
                                overviewCamera(
                                    m.routes.flatMap { it.points },
                                    area.width() / density,
                                    area.height() / density,
                                )
                            } else {
                                overviewCamera(m.routes[m.selected].points)
                            }
                        m == CarMapMode.Navigate && u != null -> {
                            navPosition = u.snapped
                            val auto = if (u.state.onMotorway) NAV_ZOOM_MOTORWAY else NAV_ZOOM
                            val pan = navPanCenter
                            if (pan != null) {
                                // Panned away: north up and flat until "Centreren".
                                MapCamera(pan, zoom = auto + navZoomOffset, vehicle = u.snapped)
                            } else {
                                MapCamera(
                                    u.snapped,
                                    zoom = auto + navZoomOffset,
                                    bearing = u.bearing,
                                    tilt = navigationTilt(BrumiTheme.current.map),
                                )
                            }
                        }
                        // Panned away: the vehicle stays where it is on the map.
                        else ->
                            MapCamera(
                                browseCenter ?: position,
                                zoom = browseZoom,
                                tilt = browseTilt(BrumiTheme.current.map),
                                vehicle = browseCenter?.let { position },
                            )
                    }
                val previewRoutes = (m as? CarMapMode.Preview)?.routes.orEmpty()
                Box(Modifier.fillMaxSize()) {
                    ThemedMap(
                        Modifier.fillMaxSize(),
                        camera = camera,
                        route =
                            when (m) {
                                is CarMapMode.Preview -> previewRoutes.getOrNull(m.selected)?.points.orEmpty()
                                CarMapMode.Navigate -> trip?.route?.points.orEmpty()
                                CarMapMode.Browse -> emptyList()
                            },
                        alternatives =
                            if (m is CarMapMode.Preview) {
                                previewRoutes
                                    .filterIndexed {
                                        i,
                                        _,
                                        ->
                                        i != m.selected
                                    }.map { it.points }
                            } else {
                                emptyList()
                            },
                        anchor = if (m is CarMapMode.Preview) previewAnchor else anchor,
                        showVehicle = m !is CarMapMode.Preview,
                        showTraffic = trip?.showTraffic ?: false,
                        traffic = trip?.traffic,
                        // Charging and fuel places first, so warnings on the route are drawn over them.
                        marks =
                            places.map { MapMark.Place(it.point, it) } +
                                if (m == CarMapMode.Navigate) trip?.marks.orEmpty() else emptyList(),
                        onVisibleArea = bridge::mapArea,
                    )
                    val room = stable ?: visible
                    if (room != null) {
                        val navigating = shown == null && m == CarMapMode.Navigate
                        when {
                            shown != null -> CarPanelView(shown, Modifier.inside(room))
                            navigating && u != null -> NavigationDisplay(room, u)
                        }
                        MapButtons(room, navigating)
                    }
                }
            }
        }
    }

    /**
     * The theme's own navigation display (instruction, lanes, warnings, speed, arrival, buttons), the same slot
     * as on the phone in landscape, inside the part of the screen the host leaves free. Reroute advice and
     * messages go through the host's alerts, which the driver can answer with the car's controls.
     */
    @Composable
    private fun NavigationDisplay(
        area: Rect,
        u: app.brumi.core.navigation.NavigationUpdate,
    ) {
        val t = BrumiTheme.current
        val d = LocalDensity.current
        val sound by bridge.sound.collectAsState()
        val s = u.state
        // No speed cameras or police on the screen in Germany (StVO § 23 lid 1c).
        val hazard = s.hazardAhead?.takeUnless { it.type.isEnforcement && Germany.enforcementRestricted(u.snapped) }
        t.slots.navigationHud(
            NavigationHudParams(
                instruction = s.instruction,
                hazard = hazard,
                speed = s.speed,
                eta = s.eta,
                progress = s.progress,
                lanes = s.lanes,
                matrixBoard = s.matrixBoard,
                sectionCheck = s.sectionCheck,
                reroute = null,
                toast = null,
                sound = sound,
                landscape = true,
                currentRoad = s.currentRoad,
                actions = hudActions,
            ),
            Modifier.fillMaxSize().inside(area),
        )
    }

    /**
     * The map buttons in the theme's own button slot: the screen's buttons, then centre and zoom (as on the
     * phone). While driving the theme's display has its own buttons; only "centre" appears, after panning.
     */
    @Composable
    private fun MapButtons(
        room: Rect,
        navigating: Boolean,
    ) {
        val t = BrumiTheme.current
        val moved = navPanCenter != null || navZoomOffset != 0.0
        Box(Modifier.fillMaxSize().inside(room).padding(8.dp)) {
            if (navigating) {
                if (moved) {
                    t.slots.actionButton(
                        ActionButtonParams("Centreren", "locate", ::recenter, emphasis = ButtonEmphasis.Primary),
                        Modifier.align(Alignment.TopCenter),
                    )
                }
                return@Box
            }
            Column(
                Modifier.align(Alignment.TopEnd),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val labelled = panelButtons.filter { it.label != null }
                if (labelled.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        labelled.forEach { b ->
                            t.slots.actionButton(
                                ActionButtonParams(
                                    b.label,
                                    b.iconKey,
                                    b.onClick,
                                    emphasis = if (b.primary) ButtonEmphasis.Primary else ButtonEmphasis.Secondary,
                                ),
                                Modifier,
                            )
                        }
                    }
                }
                val icons =
                    panelButtons.filter { it.label == null } +
                        listOf(
                            CarButton(null, "locate", "Centreren") { recenter() },
                            CarButton(null, "zoom_in", "Inzoomen") { zoom(1.0) },
                            CarButton(null, "zoom_out", "Uitzoomen") { zoom(-1.0) },
                        )
                icons.forEach { b ->
                    t.slots.actionButton(
                        ActionButtonParams(null, b.iconKey, b.onClick, contentDescription = b.description),
                        Modifier,
                    )
                }
            }
        }
    }

    /** Keeps content inside [area] of the car screen. */
    @Composable
    private fun Modifier.inside(area: Rect): Modifier {
        val d = LocalDensity.current
        return padding(
            start = with(d) { area.left.toDp() },
            top = with(d) { area.top.toDp() },
            end = with(d) { (size.first - area.right).coerceAtLeast(0).toDp() },
            bottom = with(d) { (size.second - area.bottom).coerceAtLeast(0).toDp() },
        )
    }

    /** Lifecycle and saved state for the composition in the presentation. */
    private class PresentationOwner :
        LifecycleOwner,
        SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)

        init {
            saved.performRestore(Bundle())
        }

        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

        fun resume() {
            registry.currentState = Lifecycle.State.RESUMED
        }
    }

    private companion object {
        const val BROWSE_ZOOM = 14.5
        const val MIN_ZOOM = 6.0
        const val MAX_ZOOM = 18.0
        const val NAV_ZOOM = 16.3
        const val NAV_ZOOM_MOTORWAY = 15.0
        const val NAV_ZOOM_RANGE = 5.0
    }
}
