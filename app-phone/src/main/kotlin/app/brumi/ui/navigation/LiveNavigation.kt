package app.brumi.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.brumi.core.data.search.PlaceCategory
import app.brumi.core.map.MapCamera
import app.brumi.core.map.navigationTilt
import app.brumi.core.map.overviewCamera
import app.brumi.core.model.Germany
import app.brumi.core.model.Maneuver
import app.brumi.core.model.MapArea
import app.brumi.core.model.MapMark
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.model.ReportType
import app.brumi.core.model.SoundMode
import app.brumi.core.model.ToastMessage
import app.brumi.core.model.toMark
import app.brumi.core.theme.BrumiTheme
import app.brumi.trip.NavigationSession
import app.brumi.trip.TripMode
import app.brumi.trip.TripRepository
import app.brumi.ui.LiveNavigationDest
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/** The phone's view on the shared trip: starts it when the screen opens, lets go when the screen closes. */
@HiltViewModel
class LiveNavigationViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val session: NavigationSession,
        private val trip: TripRepository,
    ) : ViewModel() {
        private val run: NavigationRun?
            get() = session.run.value

        val state: StateFlow<LiveNavigationState> =
            session.state
                .map { it ?: LiveNavigationState() }
                .stateIn(
                    viewModelScope,
                    SharingStarted.Eagerly,
                    session.run.value
                        ?.state
                        ?.value ?: LiveNavigationState(),
                )

        init {
            session.attach(HOLDER)
            session.start(
                TripMode.entries.firstOrNull { it.name == savedState.toRoute<LiveNavigationDest>().mode }
                    ?: TripMode.GPS,
            )
        }

        fun reported(type: ReportType) = run?.reported(type)

        /** A charging location or fuel station tapped on the map becomes a stop; the trip plans again. */
        fun addStop(place: Place) = trip.addStop(place)

        fun removeStop(place: Place) = trip.removeStop(place)

        fun moveStop(place: Place, by: Int) = trip.moveStop(place, by)

        fun toast(message: ToastMessage?) = run?.toast(message)

        fun toastPrimary() = run?.toastPrimary()

        fun toastSecondary() = run?.toastSecondary()

        fun chooseSubtype(subtype: String) = run?.chooseSubtype(subtype)

        fun undoFromPanel() = run?.undoFromPanel()

        fun finishReport() = run?.finishReport()

        fun acceptReroute() = run?.acceptReroute()

        fun dismissReroute() = run?.dismissReroute()

        /** The trip is running (on this phone or started from the car). */
        val active: StateFlow<Boolean> =
            session.run.map { it != null }.stateIn(viewModelScope, SharingStarted.Eagerly, session.run.value != null)

        /** Stop pressed on the phone: the trip ends everywhere, also on the car screen. */
        fun stop() = session.stop()

        val reportAsked: StateFlow<Boolean> = session.reportAsked

        fun reportShown() = session.reportShown()

        override fun onCleared() {
            session.detach(HOLDER)
        }

        private companion object {
            const val HOLDER = "phone"
        }
    }

/**
 * Zoom by speed: close in at walking and town speeds (17), wider the faster the car goes (14.6 at 130 km/h), so the
 * road ahead covers a similar number of seconds; on the motorway a little wider still (14.2 at 130 km/h). Shortly
 * before a turn (250 m, on the motorway 600 m) it comes in a bit, so the exit is easy to see. When the junction with
 * lane guidance is near ([laneAhead] metres; 150 m in town, 350 m on the motorway, coming in from twice that), close
 * enough to see its lanes, which the map then draws on the road: not earlier, when coming in close only hid the road
 * ahead. With another such junction close by ([laneOther]) the nearer of the two counts, so the map does not go out and
 * in again between them.
 */
internal fun followZoom(
    onMotorway: Boolean,
    toManeuver: Double,
    maneuver: Maneuver,
    speedKmh: Int,
    laneAhead: Double? = null,
    laneOther: Double? = null,
): Double {
    val fast = ((speedKmh - SLOW_KMH) / (FAST_KMH - SLOW_KMH)).coerceIn(0.0, 1.0)
    val base = CLOSE_ZOOM - fast * (CLOSE_ZOOM - WIDE_ZOOM) - if (onMotorway) MOTORWAY_ZOOM_OUT else 0.0
    val turnAhead = maneuver != Maneuver.STRAIGHT && maneuver != Maneuver.ARRIVE
    val near = if (onMotorway) 600.0 else 250.0
    val usual = if (turnAhead && toManeuver < near) (base + TURN_ZOOM_IN).coerceAtMost(CLOSE_ZOOM) else base
    if (laneAhead == null) return usual
    // Coming in gradually over the stretch before (twice the distance), not in one jump; past the junction
    // (negative) going back out as gradually.
    val reach = if (onMotorway) LANE_ZOOM_MOTORWAY_M else LANE_ZOOM_TOWN_M

    fun closeTo(meters: Double) =
        (if (meters >= 0) (2 * reach - meters) / reach else 1 + meters / reach).coerceIn(0.0, 1.0)
    val close = maxOf(closeTo(laneAhead), laneOther?.let(::closeTo) ?: 0.0)
    val lanes = if (onMotorway) LANE_ZOOM_MOTORWAY else LANE_ZOOM
    return usual + close * (lanes - usual).coerceAtLeast(0.0)
}

internal const val SLOW_KMH = 30.0

internal const val FAST_KMH = 130.0

internal const val CLOSE_ZOOM = 17.0

internal const val WIDE_ZOOM = 14.6

internal const val MOTORWAY_ZOOM_OUT = 0.4

internal const val TURN_ZOOM_IN = 0.8

/** Close enough for lanes of 3.5 m to be about 30 pixels wide in town, 20 on the motorway (more road ahead). */
internal const val LANE_ZOOM = 18.6

internal const val LANE_ZOOM_MOTORWAY = 18.0

internal const val LANE_ZOOM_TOWN_M = 150.0

internal const val LANE_ZOOM_MOTORWAY_M = 350.0

/**
 * Whether the instruction may fold small: only while the next real action is still far away
 * (2 km on the motorway, 500 m elsewhere). Close to a turn or exit it is always shown large.
 */
internal fun instructionFoldable(onMotorway: Boolean, toManeuver: Double): Boolean =
    toManeuver > if (onMotorway) 2_000.0 else 500.0

/** The overview sheet covers the lower half, so the whole route has to fit in the top part. */
internal const val OVERVIEW_ZOOM_OUT = 0.8

@Composable
fun LiveNavigationRoute(
    sound: SoundMode,
    showTraffic: Boolean,
    onToggleSound: () -> Unit,
    onOpenMenu: () -> Unit,
    onStop: () -> Unit,
    onArrived: () -> Unit,
    onAddStop: () -> Unit,
    onNearDestination: (PlaceCategory) -> Unit = {},
    charges: Boolean = false,
    places: List<MapPlace> = emptyList(),
    onMapArea: (MapArea) -> Unit = {},
    brightInstructions: Boolean = true,
    viewModel: LiveNavigationViewModel = hiltViewModel(),
) {
    val live by viewModel.state.collectAsStateWithLifecycle()
    // The phone is the navigation: the screen stays on for as long as the trip is on screen.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    var follow by rememberSaveable { mutableStateOf(true) }
    var reportOpen by rememberSaveable { mutableStateOf(false) }
    var overviewOpen by rememberSaveable { mutableStateOf(false) }
    var selectedPlace by remember { mutableStateOf<MapPlace?>(null) }
    // The instruction the driver unfolded by tapping; a new instruction folds again.
    var unfolded by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(live.toast) {
        if (live.toast != null) {
            // A question needs time to read and answer while driving.
            val t = live.toast
            delay(
                when {
                    t?.secondaryLabel != null -> 10_000
                    t?.undoLabel != null -> 6_000
                    else -> 3_500
                },
            )
            viewModel.toast(null)
        }
    }
    LaunchedEffect(live.arrived) { if (live.arrived) onArrived() }
    LaunchedEffect(live.lost) { if (live.lost) onStop() }
    val active by viewModel.active.collectAsStateWithLifecycle()
    val stop = {
        viewModel.stop()
        onStop()
    }
    // Stopped from the car screen: leave the trip here as well.
    // Kept while the menu lies on top: the trip may be stopped from the notification or the car in the meantime.
    var wasActive by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active) {
            wasActive = true
        } else if (wasActive && !live.arrived) {
            onStop()
        }
    }
    val reportAsked by viewModel.reportAsked.collectAsStateWithLifecycle()
    LaunchedEffect(reportAsked) {
        if (reportAsked) {
            overviewOpen = false
            selectedPlace = null
            reportOpen = true
            viewModel.reportShown()
        }
    }
    val update = live.update ?: return LoadingNavigation(live.error, stop)
    val nav = update.state.copy(reroute = live.reroute)
    val foldable = instructionFoldable(nav.onMotorway, update.distanceToManeuverMeters)
    val instructionKey = nav.instruction.let { "${it.maneuver}|${it.road}|${it.exitNumber}" }
    val collapsed = foldable && unfolded != instructionKey
    InstructionLight(on = brightInstructions && !collapsed)
    NavigationScreen(
        state =
            NavigationScreenState(
                nav = nav,
                sound = sound,
                showTraffic = showTraffic,
                reportOpen = reportOpen,
                toast = live.toast,
                camera =
                    live.route?.takeIf { overviewOpen }?.let { r ->
                        overviewCamera(r.points).let {
                            it.copy(
                                zoom =
                                    it.zoom - OVERVIEW_ZOOM_OUT,
                            )
                        }
                    }
                        ?: MapCamera(
                            target = update.snapped,
                            zoom =
                                followZoom(
                                    nav.onMotorway,
                                    update.distanceToManeuverMeters,
                                    nav.instruction.maneuver,
                                    nav.speed.currentKmh,
                                    laneAhead = update.laneGuide?.distanceMeters,
                                    laneOther = update.laneGuide?.otherMeters,
                                ),
                            bearing = update.bearing,
                            tilt = navigationTilt(BrumiTheme.current.map),
                            follow = follow,
                        ),
                routePoints = live.route?.points.orEmpty(),
                laneGuide = update.laneGuide,
                rerouteLine = live.rerouteLine,
                enforcementRestricted = Germany.enforcementRestricted(update.snapped),
                trafficGeoJson = live.trafficGeoJson,
                reportDone = live.reportDone,
                // Places first, so reports ahead are drawn on top of them.
                // Places first, so reports ahead are drawn on top; closures off the route between them, the ones on
                // the route already come with the road ahead.
                mapMarks =
                    places.map { MapMark.Place(it.point, it) } +
                        remember(live.closures, live.mapMarks) {
                            val onRoute =
                                live.mapMarks
                                    .filterIsInstance<MapMark.Report>()
                                    .map { it.point }
                                    .toSet()
                            live.closures.filter { it.point !in onRoute }.map { it.toMark() }
                        } + live.mapMarks,
                selectedPlace = selectedPlace,
                charges = charges,
                instructionCollapsed = collapsed,
                overview =
                    if (overviewOpen) {
                        RouteOverview.of(
                            live.route
                                ?.destination
                                ?.name
                                .orEmpty(),
                            nav.eta,
                            live.ahead,
                        )
                    } else {
                        null
                    },
            ),
        actions =
            NavigationActions(
                onReport = { reportOpen = true },
                onReportType = { type: ReportType ->
                    reportOpen = false
                    viewModel.reported(type)
                },
                onCloseReport = { reportOpen = false },
                onToggleSound = onToggleSound,
                onLocate = { follow = true },
                onEta = { overviewOpen = true },
                onAddStop = onAddStop,
                onNearDestination = onNearDestination,
                onToggleInstruction = {
                    if (foldable) unfolded = if (unfolded == instructionKey) null else instructionKey
                },
                onCloseOverview = { overviewOpen = false },
                onMapMoved = { follow = false },
                onOpenMenu = onOpenMenu,
                onStop = stop,
                onUndoToast = viewModel::toastPrimary,
                onToastSecondary = viewModel::toastSecondary,
                reportDone =
                    ReportDoneActions(
                        onSubtype = viewModel::chooseSubtype,
                        onUndo = viewModel::undoFromPanel,
                        onDone = viewModel::finishReport,
                    ),
                onAcceptReroute = viewModel::acceptReroute,
                onDismissReroute = viewModel::dismissReroute,
                onMapArea = onMapArea,
                onPlaceClick = { selectedPlace = it },
                onAddStopAt = viewModel::addStop,
            ),
    )
}
