package app.brumi.ui.route

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.brumi.core.data.history.HistoryRepository
import app.brumi.core.data.history.RecentDestination
import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.road.RoadReports
import app.brumi.core.data.road.TrafficFeed
import app.brumi.core.data.routing.CurvyLevel
import app.brumi.core.data.routing.RouteChoice
import app.brumi.core.data.routing.RouteOptions
import app.brumi.core.data.routing.RoutePlanner
import app.brumi.core.data.routing.RoutePreference
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.core.data.settings.routeOptions
import app.brumi.core.map.MapAnchor
import app.brumi.core.map.MapCamera
import app.brumi.core.map.ThemedMap
import app.brumi.core.map.overviewCamera
import app.brumi.core.model.Format
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Germany
import app.brumi.core.model.Hazard
import app.brumi.core.model.MapMark
import app.brumi.core.model.Place
import app.brumi.core.model.ReportType
import app.brumi.core.model.Route
import app.brumi.core.model.RouteReport
import app.brumi.core.model.TrafficAlong
import app.brumi.core.model.Vehicle
import app.brumi.core.model.VehicleType
import app.brumi.core.model.WarningPrefs
import app.brumi.core.model.formatSize
import app.brumi.core.model.parseSize
import app.brumi.core.model.stretchAlong
import app.brumi.core.model.tripPins
import app.brumi.core.model.untilLabel
import app.brumi.core.navigation.RoadAhead
import app.brumi.core.theme.BrumiTheme
import app.brumi.core.theme.components.themedSurface
import app.brumi.core.theme.slots.ActionButtonParams
import app.brumi.core.theme.slots.ButtonEmphasis
import app.brumi.trip.EnergyAdvice
import app.brumi.trip.EnergyStops
import app.brumi.trip.LocationSource
import app.brumi.trip.TripMode
import app.brumi.trip.TripRepository
import app.brumi.trip.VehicleEnergyStore
import app.brumi.ui.components.Busy
import app.brumi.ui.components.ListRow
import app.brumi.ui.components.StopsEditor
import app.brumi.ui.components.TextInputRow
import app.brumi.ui.components.isLandscape
import app.brumi.ui.components.stopsSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.math.roundToInt

/** Planning goes in two steps: first where to (destination and stops), then which way. */
enum class PlanStep { TRIP, ROUTE }

data class RoutePreviewState(
    val step: PlanStep = PlanStep.TRIP,
    val destination: Place? = null,
    val start: GeoPoint = LocationSource.DEMO_START,
    val demoStart: Boolean = false,
    val choices: List<RouteChoice> = emptyList(),
    val selected: Int = 0,
    val loading: Boolean = true,
    val error: String? = null,
    /** A recorded GPS track is loaded (developer setting). */
    val canReplay: Boolean = false,
    /** Speed cameras and roadworks per route choice (index), once the Brumi server answered. */
    val onRoute: Map<Int, OnRoute> = emptyMap(),
    /** Range from the car (Android Auto) and the charging or fuel stops it needs; null without a car. */
    val energy: EnergyAdvice? = null,
    /** Curvy routes differ enough from the fastest to get their own tab. */
    val curvyOffered: Boolean = false,
    /** The curvy tab is open: [route] is the curvy route at [curvyLevel]. */
    val curvyTab: Boolean = false,
    val curvyLevel: CurvyLevel = CurvyLevel.CURVY,
    /** Curvy routes per level, once planned; a level that failed maps to null. */
    val curvyRoutes: Map<CurvyLevel, Route?> = emptyMap(),
    /** "Voor Vrachtwagen · 4 m hoog · 40 t" when the routes are planned for a vehicle's size; null for a car. */
    val vehicleNote: String? = null,
    /** A lorry's weight and height for this trip, to check or change before leaving; null for other vehicles. */
    val tripLoad: TripLoad? = null,
    /** Stops on the way, in driving order. */
    val stops: List<Place> = emptyList(),
    /** The driver's vehicles, to choose from in step 1; the routes keep to the active one. */
    val vehicles: List<Vehicle> = emptyList(),
    val activeVehicleId: String? = null,
) {
    val route: Route?
        get() = if (curvyTab) curvyRoutes[curvyLevel] else choices.getOrNull(selected)?.route
}

/** What a lorry carries on this trip: its actual weight and its height with the load; null is not given. */
data class TripLoad(val weightT: Double?, val heightM: Double?) {
    /** "32 t · 4,1 m hoog", or a prompt when nothing is given. */
    val text: String
        get() =
            listOfNotNull(
                weightT?.let { "${it.formatSize()} t" },
                heightM?.let { "${it.formatSize()} m hoog" },
            ).joinToString(" · ").ifEmpty { "Gewicht en hoogte invullen" }
}

@HiltViewModel
class RoutePreviewViewModel
    @Inject
    constructor(
        private val planner: RoutePlanner,
        private val location: LocationSource,
        private val trip: TripRepository,
        private val history: HistoryRepository,
        private val settings: SettingsRepository,
        private val reports: RoadReports,
        private val traffic: TrafficFeed,
        private val energyStore: VehicleEnergyStore,
        private val energyStops: EnergyStops,
    ) : ViewModel() {
        private val _state = MutableStateFlow(RoutePreviewState(destination = trip.destination))
        val state: StateFlow<RoutePreviewState> = _state

        /** Levels being planned now, so a level is never asked twice at once. Above init: compute() uses it. */
        private val planning = mutableSetOf<CurvyLevel>()

        /** Counts the plannings, so a curvy route for an earlier trip (other stops, other load) is dropped. */
        private var generation = 0

        /** The planning running now: a newer one (a stop added, moved) cancels it, so an old answer never wins. */
        private var computing: Job? = null

        init {
            compute()
            viewModelScope.launch { trip.stops.collect { s -> _state.update { it.copy(stops = s) } } }
            viewModelScope.launch {
                settings.settings
                    .map { it.vehicles to it.activeVehicleId }
                    .distinctUntilChanged()
                    .collect { (all, active) -> _state.update { it.copy(vehicles = all, activeVehicleId = active) } }
            }
            // A stop added or taken off here: the routes are planned again through the stops. (Planned charging
            // and fuel stops plan again themselves.)
            viewModelScope.launch { trip.stopsEdited.collect { if (it.place != null) compute() } }
        }

        /**
         * The start was an old position: once the phone knows where it is now (within half a minute) and that is
         * somewhere else, the routes are planned again from there.
         */
        private fun replanFromFix(old: GeoPoint) {
            viewModelScope.launch {
                val now = withTimeoutOrNull(30_000) { location.fixes().first() } ?: return@launch
                if (LocationSource.inRegion(now.point) && now.point.distanceTo(old) > REPLAN_METERS) compute()
            }
        }

        fun removeStop(place: Place) = trip.removeStop(place)

        fun moveStop(place: Place, by: Int) = trip.moveStop(place, by)

        fun compute() {
            val destination =
                trip.destination
                    ?: return run {
                        _state.value =
                            RoutePreviewState(
                                loading = false,
                                error = "Geen bestemming gekozen",
                            )
                    }
            val start = location.startPoint()
            // Curvy routes still on their way were planned for the trip as it was.
            generation++
            val asked = generation
            planning.clear()
            computing?.cancel()
            if (!start.fresh) replanFromFix(start.point)
            _state.value =
                RoutePreviewState(
                    step = _state.value.step,
                    destination = destination,
                    start = start.point,
                    demoStart = start.isDemo,
                    loading = true,
                    canReplay =
                        trip.replayTrack != null,
                    stops = trip.stops.value,
                    vehicles = _state.value.vehicles,
                    activeVehicleId = _state.value.activeVehicleId,
                )
            computing =
                viewModelScope.launch {
                    _state.value =
                        try {
                            val options =
                                settings.settings
                                    .first()
                                    .routeOptions
                                    .copy(via = trip.stops.value)
                            val choices = planner.choices(start.point, destination, options)
                            if (asked != generation) return@launch
                            // The driver's standard kind of route is chosen first; never a curvy one (its own tab).
                            val first = choices.indexOfFirst { options.preference in it.preferences }.coerceAtLeast(0)
                            trip.route = choices[first].route
                            countOnRoute(choices, asked)
                            val advice =
                                energyStore.now()?.let {
                                    EnergyAdvice(
                                        it,
                                        choices[first].route.lengthMeters,
                                        trip.energyStops.value,
                                    )
                                }
                            trip.preference = choices[first].preferences.firstOrNull()
                            planCurvy(start.point, destination, options, choices.first().route)
                            _state.value.copy(
                                choices = choices,
                                selected = first,
                                loading = false,
                                energy = advice,
                                vehicleNote = options.vehicle?.let(::vehicleNote),
                                tripLoad =
                                    options.vehicle
                                        ?.takeIf { it.type == VehicleType.TRUCK }
                                        ?.let { TripLoad(it.routeWeightT, it.routeHeightM) },
                            )
                        } catch (e: ServiceException) {
                            _state.value.copy(loading = false, error = e.message)
                        }
                }
        }

        /**
         * The curvy route at the driver's level, apart from the other choices: its tab only appears when it goes
         * another way than the fastest. A level that keeps to the same roads is tried once more at the top level.
         */
        private fun planCurvy(
            from: GeoPoint,
            to: Place,
            options: RouteOptions,
            fastest: Route,
        ) {
            if (!planner.curvyAvailable) return
            viewModelScope.launch {
                val level = options.curvyLevel
                val found = mutableMapOf(level to planner.curvy(from, to, options, level))
                var differs = found[level]?.let { RoutePlanner.worthOffering(fastest, it) } == true
                if (!differs && level != CurvyLevel.EXTREME) {
                    found[CurvyLevel.EXTREME] = planner.curvy(from, to, options, CurvyLevel.EXTREME)
                    differs = found[CurvyLevel.EXTREME]?.let { RoutePlanner.worthOffering(fastest, it) } == true
                }
                if (!differs) return@launch
                // Only offered: the preview stays on the ordinary choices until the driver opens the tab.
                _state.update { it.copy(curvyOffered = true, curvyLevel = level, curvyRoutes = it.curvyRoutes + found) }
            }
        }

        /** Drives this trip with another vehicle (or none): it stays the active one, and the routes are planned again. */
        fun selectVehicle(id: String?) {
            if (id == _state.value.activeVehicleId) return
            _state.update { it.copy(activeVehicleId = id) }
            viewModelScope.launch {
                settings.setActiveVehicle(id)
                compute()
            }
        }

        /** A lorry's weight and height for this trip: remembered for the next trip too, and the routes again. */
        fun setTripLoad(load: TripLoad) {
            viewModelScope.launch {
                val id = settings.settings.first().activeVehicleId ?: return@launch
                settings.setTripLoad(id, load.weightT, load.heightM)
                compute()
            }
        }

        /** Goes to a step; leaving the route choice keeps what was chosen. */
        fun goTo(step: PlanStep) = _state.update { it.copy(step = step) }

        /** Opens or leaves the curvy tab; opening it plans all four levels, so they are all on the map. */
        fun showCurvy(open: Boolean) {
            _state.update { it.copy(curvyTab = open) }
            if (open) {
                selectLevel(_state.value.curvyLevel)
                CurvyLevel.entries.forEach(::planLevel)
            } else {
                select(_state.value.selected)
            }
        }

        /** Plans the curvy route at [level] when it is not known yet; shows it when it is the chosen level. */
        private fun planLevel(level: CurvyLevel) {
            val s = _state.value
            val destination = s.destination ?: return
            if (level in s.curvyRoutes || !planning.add(level)) return
            val asked = generation
            viewModelScope.launch {
                try {
                    val options =
                        settings.settings
                            .first()
                            .routeOptions
                            .copy(via = trip.stops.value)
                    // Any failure is "none found", never a row that keeps on calculating.
                    val route =
                        try {
                            planner.curvy(s.start, destination, options, level)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    if (asked != generation) return@launch
                    _state.update { it.copy(curvyRoutes = it.curvyRoutes + (level to route)) }
                    if (_state.value.curvyTab && _state.value.curvyLevel == level) useCurvy(route)
                } finally {
                    if (asked == generation) planning.remove(level)
                }
            }
        }

        /** Shows the curvy route at [level], planned now when it was not yet; the level is remembered. */
        fun selectLevel(level: CurvyLevel) {
            _state.update { it.copy(curvyLevel = level, curvyTab = true) }
            viewModelScope.launch { settings.setCurvyLevel(level) }
            val known = _state.value.curvyRoutes
            if (level in known) useCurvy(known[level]) else planLevel(level)
        }

        private fun useCurvy(route: Route?) {
            route ?: return
            trip.route = route
            trip.preference = RoutePreference.CURVY
            _state.update { it.copy(energy = it.energy?.copy(routeMeters = route.lengthMeters)) }
        }

        /** Cameras (not where they may not be shown) and roadworks along each choice; without a server: nothing. */
        private fun countOnRoute(
            choices: List<RouteChoice>,
            asked: Int,
        ) {
            if (!reports.available && !traffic.available) return
            choices.forEachIndexed { i, c ->
                viewModelScope.launch {
                    val enforcement =
                        runCatching { if (reports.available) reports.along(c.route) else emptyList() }
                            .getOrDefault(emptyList())
                            .filter { it.report.type.isEnforcement && !Germany.enforcementRestricted(it.report.point) }
                    val cameras = enforcement.size
                    val along = runCatching { if (traffic.available) traffic.along(c.route) else null }.getOrNull()
                    val works = along?.events.orEmpty().count { it.type == ReportType.ROADWORK }
                    val warnings = settings.settings.first().warnings
                    val marks =
                        along?.let { delayMarks(c.route, it) }.orEmpty() +
                            enforcementMarks(c.route, enforcement, warnings)
                    // Queues in the route's own time (live traffic of the routing server) are not added again.
                    val delay = (along?.delayAhead(0.0, skipRouted = c.route.liveTraffic) ?: 0) / 60
                    // Counted for an earlier list of choices: its places would land on the wrong routes.
                    if (asked != generation) return@launch
                    _state.update { it.copy(onRoute = it.onRoute + (i to OnRoute(cameras, works, delay, marks))) }
                }
            }
        }

        fun select(index: Int) {
            val choice = _state.value.choices.getOrNull(index) ?: return
            trip.route = choice.route
            trip.preference = choice.preferences.firstOrNull()
            _state.update {
                it.copy(
                    curvyTab = false,
                    selected = index,
                    energy = it.energy?.copy(routeMeters = choice.route.lengthMeters),
                )
            }
        }

        /** Plans charging or fuel stops on the chosen route, then plans the route again through them. */
        fun planEnergyStops() {
            val s = _state.value
            val route = s.route ?: return
            val advice = s.energy ?: return
            _state.update { it.copy(energy = advice.copy(planning = true, problem = null)) }
            viewModelScope.launch {
                val options = settings.settings.first().routeOptions
                val own = trip.ownStops
                val stops =
                    try {
                        energyStops.plan(route, advice.energy, options, own)
                    } catch (e: ServiceException) {
                        _state.update {
                            it.copy(
                                energy = advice.copy(problem = "Stops plannen lukt niet: ${e.message}"),
                            )
                        }
                        return@launch
                    }
                if (stops.isEmpty()) {
                    _state.update {
                        it.copy(
                            energy =
                                advice.copy(
                                    problem = "Geen geschikte ${advice.energy.stopWord} binnen 10 min van de route",
                                ),
                        )
                    }
                    return@launch
                }
                trip.setEnergyStops(stops, EnergyStops.ordered(route, own, stops))
                compute()
            }
        }

        /** Remembers the destination on this device (never on the server). */
        fun started() {
            val s = _state.value
            val d = s.destination ?: return
            viewModelScope.launch {
                history.add(
                    RecentDestination(
                        name = d.name,
                        address = d.detail,
                        latitude = d.point.lat,
                        longitude = d.point.lon,
                        visitedAtEpochMillis = System.currentTimeMillis(),
                        distanceMeters = s.route?.lengthMeters?.roundToInt() ?: 0,
                    ),
                )
            }
        }
    }

@Composable
fun RoutePreviewRoute(
    showSimulate: Boolean,
    onBack: () -> Unit,
    onAddStop: () -> Unit = {},
    onStart: (TripMode) -> Unit,
    satellite: Boolean = false,
    onToggleSatellite: () -> Unit = {},
    viewModel: RoutePreviewViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    RoutePreviewScreen(
        state = state,
        showSimulate = showSimulate,
        onBack = onBack,
        onRetry = viewModel::compute,
        onStep = viewModel::goTo,
        onVehicle = viewModel::selectVehicle,
        onSelect = viewModel::select,
        onCurvyTab = viewModel::showCurvy,
        onCurvyLevel = viewModel::selectLevel,
        onTripLoad = viewModel::setTripLoad,
        onAddStop = onAddStop,
        onRemoveStop = viewModel::removeStop,
        onMoveStop = viewModel::moveStop,
        onPlanEnergy = viewModel::planEnergyStops,
        satellite = satellite,
        onToggleSatellite = onToggleSatellite,
        onStart = { mode ->
            viewModel.started()
            onStart(mode)
        },
    )
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm")

/** Speed cameras and roadworks on one route choice. */
data class OnRoute(
    val cameras: Int,
    val roadworks: Int,
    /** Minutes lost in jams along the route now. */
    val delayMinutes: Int = 0,
    /** Jams, closures, roadworks and accidents on the route, for the map. */
    val marks: List<MapMark> = emptyList(),
) {
    /** "2 flitsers · 1 werkvak"; empty when there are none. */
    val text: String
        get() =
            listOfNotNull(
                cameras.takeIf { it > 0 }?.let { if (it == 1) "1 flitser" else "$it flitsers" },
                roadworks.takeIf { it > 0 }?.let { if (it == 1) "1 werkvak" else "$it werkvakken" },
                delayMinutes.takeIf { it > 0 }?.let { "+$it min file" },
            ).joinToString(" · ")
}

/** "16 min · 4,0 km · aankomst 07:53", with cameras and roadworks when known. */
private fun summary(
    route: Route,
    onRoute: OnRoute? = null,
    now: LocalTime = LocalTime.now(),
): String {
    val minutes = (route.durationSeconds / 60).roundToInt()
    val arrival = now.plusSeconds(route.durationSeconds.toLong()).format(TIME)
    val base = "${Format.minutes(minutes)} · ${Format.distance(route.lengthMeters.roundToInt())} · aankomst $arrival"
    return onRoute?.text?.takeIf { it.isNotEmpty() }?.let { "$base\n$it" } ?: base
}

@Composable
fun RoutePreviewScreen(
    state: RoutePreviewState,
    showSimulate: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onStart: (TripMode) -> Unit,
    onStep: (PlanStep) -> Unit = {},
    onVehicle: (String?) -> Unit = {},
    onSelect: (Int) -> Unit = {},
    onPlanEnergy: () -> Unit = {},
    onCurvyTab: (Boolean) -> Unit = {},
    onCurvyLevel: (CurvyLevel) -> Unit = {},
    onTripLoad: (TripLoad) -> Unit = {},
    onAddStop: () -> Unit = {},
    onRemoveStop: (Place) -> Unit = {},
    onMoveStop: (Place, Int) -> Unit = { _, _ -> },
    satellite: Boolean = false,
    onToggleSatellite: () -> Unit = {},
    /** The time the arrival is counted from; fixed in screenshot tests. */
    now: LocalTime = LocalTime.now(),
) {
    val t = BrumiTheme.current
    val choosing = state.step == PlanStep.ROUTE
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = isLandscape
        val panelMax = maxHeight * if (landscape) 0.85f else 0.62f
        val route = state.route
        // Every route that is on the map: the three choices, or the curvy routes at all four levels.
        val shown =
            if (choosing && state.curvyTab) {
                CurvyLevel.entries.mapNotNull { state.curvyRoutes[it] }
            } else {
                state.choices.map { it.route }
            }
        val camera =
            shown
                .flatMap { it.points }
                .takeIf { it.isNotEmpty() }
                ?.let { points -> overviewCamera(points).let { c -> c.copy(zoom = c.zoom - 0.4) } }
                ?: MapCamera(state.destination?.point ?: state.start, zoom = 13.0)
        val others = shown.filter { it !== route }
        ThemedMap(
            Modifier.fillMaxSize(),
            camera = camera,
            route = route?.points.orEmpty(),
            alternatives = others.map { it.points },
            // A tap on another route chooses it, as its row in the list does.
            onAlternativeClick =
                { i: Int ->
                    val picked = others.getOrNull(i)
                    if (picked != null) {
                        if (choosing && state.curvyTab) {
                            CurvyLevel.entries.firstOrNull { state.curvyRoutes[it] === picked }?.let(onCurvyLevel)
                        } else {
                            state.choices
                                .indexOfFirst { it.route === picked }
                                .takeIf { it >= 0 }
                                ?.let(onSelect)
                        }
                    }
                }.takeIf { choosing },
            anchor = if (landscape) MapAnchor(0.68f, 0.5f) else MapAnchor(0.5f, 0.36f),
            showVehicle = false,
            placeholderRoute = true,
            // Where the chosen route is held up: jams with their delay, closures, roadworks, accidents.
            marks =
                (if (choosing && !state.curvyTab) state.onRoute[state.selected]?.marks.orEmpty() else emptyList()) +
                    tripPins(state.start, state.stops, state.destination),
        )
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
            t.slots.actionButton(
                ActionButtonParams(
                    null,
                    "back",
                    { if (choosing) onStep(PlanStep.TRIP) else onBack() },
                    contentDescription = "Terug",
                ),
                Modifier.align(Alignment.TopStart),
            )
            // As on the home screen: judge the route by what the roads really look like.
            t.slots.actionButton(
                ActionButtonParams(
                    null,
                    "satellite",
                    onToggleSatellite,
                    contentDescription = "Satellietweergave",
                    selected = satellite,
                ),
                Modifier.align(Alignment.TopEnd),
            )
            Column(
                Modifier
                    .align(if (landscape) Alignment.BottomStart else Alignment.BottomCenter)
                    .then(if (landscape) Modifier.width(380.dp) else Modifier.fillMaxWidth())
                    .heightIn(max = panelMax)
                    .themedSurface()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    t.typography.transform(state.destination?.name ?: "Route"),
                    style = t.typography.headline,
                    color = t.colors.onPanel,
                )
                if (choosing) {
                    RouteStep(state, now, onSelect, onCurvyTab, onCurvyLevel, onPlanEnergy)
                } else {
                    TripStep(state, now, onVehicle, onTripLoad, onAddStop, onRemoveStop, onMoveStop)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when {
                        state.error != null ->
                            t.slots.actionButton(
                                ActionButtonParams("Opnieuw", null, onRetry, ButtonEmphasis.Primary),
                                Modifier,
                            )
                        !choosing && state.choices.isNotEmpty() ->
                            t.slots.actionButton(
                                ActionButtonParams(
                                    "Route kiezen",
                                    null,
                                    { onStep(PlanStep.ROUTE) },
                                    ButtonEmphasis.Primary,
                                    prominent = true,
                                ),
                                Modifier,
                            )
                        choosing && route != null -> {
                            t.slots.actionButton(
                                ActionButtonParams("Start", null, {
                                    onStart(TripMode.GPS)
                                }, ButtonEmphasis.Primary, prominent = true),
                                Modifier,
                            )
                            if (showSimulate) {
                                t.slots.actionButton(
                                    ActionButtonParams("Simuleer rit", null, { onStart(TripMode.SIMULATE) }),
                                    Modifier,
                                )
                                if (state.canReplay) {
                                    t.slots.actionButton(
                                        ActionButtonParams("Spoor", null, { onStart(TripMode.REPLAY) }),
                                        Modifier,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        BackHandler(choosing) { onStep(PlanStep.TRIP) }
    }
}

/**
 * Step 1, where to: the destination, the stops on the way (sorted by dragging) and a lorry's load. The routes are
 * already planned and on the map; which one is chosen in step 2.
 */
@Composable
private fun TripStep(
    state: RoutePreviewState,
    now: LocalTime,
    onVehicle: (String?) -> Unit,
    onTripLoad: (TripLoad) -> Unit,
    onAddStop: () -> Unit,
    onRemoveStop: (Place) -> Unit,
    onMoveStop: (Place, Int) -> Unit,
) {
    val t = BrumiTheme.current
    state.destination?.detail?.takeIf { it.isNotBlank() }?.let {
        Text(it, style = t.typography.caption, color = t.colors.onPanelMuted)
    }
    when {
        state.loading -> Busy("Routes berekenen…")
        state.error != null -> Text(state.error, style = t.typography.body, color = t.colors.onPanel)
        else ->
            Text(
                t.typography.transform(routesSummary(state.choices, now)),
                style = t.typography.title,
                color = t.colors.positiveText,
            )
    }
    if (state.stops.isEmpty()) {
        t.slots.actionButton(
            ActionButtonParams("Tussenstop toevoegen", "pin_add", onAddStop),
            Modifier.fillMaxWidth(),
        )
    } else {
        StopsEditor(state.stops, onMoveStop, onRemoveStop, onAddStop)
    }
    if (state.vehicles.isNotEmpty()) VehicleRow(state.vehicles, state.activeVehicleId, onVehicle)
    if (state.error == null) state.tripLoad?.let { TripLoadRow(it, onTripLoad) }
    if (state.demoStart) {
        Text(
            "Start vanaf Utrecht Centraal: je eigen locatie is niet bekend of ligt buiten Nederland, België, Luxemburg en Duitsland.",
            style = t.typography.caption,
            color = t.colors.onPanelMuted,
        )
    }
}

/** Step 2, which way: the usual choices or, in their own tab, the curvy routes; the range; then Start. */
@Composable
private fun RouteStep(
    state: RoutePreviewState,
    now: LocalTime,
    onSelect: (Int) -> Unit,
    onCurvyTab: (Boolean) -> Unit,
    onCurvyLevel: (CurvyLevel) -> Unit,
    onPlanEnergy: () -> Unit,
) {
    val t = BrumiTheme.current
    stopsSummary(state.stops).takeIf { it.isNotEmpty() }?.let {
        Text("Via $it", style = t.typography.caption, color = t.colors.onPanelMuted)
    }
    state.vehicleNote?.let { Text(it, style = t.typography.caption, color = t.colors.onPanelMuted) }
    if (state.curvyOffered && !state.loading && state.error == null) {
        // Two tabs: the usual choices, and curvy roads with their four levels.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            t.slots.actionButton(
                ActionButtonParams("Routes", null, { onCurvyTab(false) }, selected = !state.curvyTab),
                Modifier.weight(1f),
            )
            t.slots.actionButton(
                ActionButtonParams("Bochtig", null, { onCurvyTab(true) }, selected = state.curvyTab),
                Modifier.weight(1f),
            )
        }
    }
    val route = state.route
    when {
        state.loading -> Busy("Routes berekenen…")
        state.error != null -> Text(state.error, style = t.typography.body, color = t.colors.onPanel)
        state.curvyTab -> {
            if (state.curvyLevel !in state.curvyRoutes) Busy("Bochtige routes berekenen…")
            CurvyLevel.entries.forEach { level ->
                val planned = state.curvyRoutes[level]
                ListRow(
                    title = level.label,
                    subtitle =
                        when {
                            level !in state.curvyRoutes -> "Berekenen…"
                            planned == null -> "Geen bochtige route gevonden"
                            else -> summary(planned, now = now)
                        },
                    trailing =
                        planned?.let { r ->
                            state.choices.firstOrNull()?.let { RoutePlanner.curvinessLabel(it.route, r) }
                        },
                    selected = level == state.curvyLevel,
                    onClick = { onCurvyLevel(level) },
                )
            }
        }
        state.choices.size > 1 -> {
            state.choices.forEachIndexed { i, c ->
                ListRow(
                    title = c.label,
                    subtitle = summary(c.route, now = now),
                    trailing = state.onRoute[i]?.text?.ifEmpty { null },
                    selected = i == state.selected,
                    onClick = { onSelect(i) },
                )
            }
        }
        route != null ->
            Text(
                t.typography.transform(summary(route, state.onRoute[state.selected], now)),
                style = t.typography.title,
                color = t.colors.positiveText,
            )
    }
    state.energy?.let { advice ->
        Text(
            advice.text,
            style = t.typography.body,
            color = if (advice.needsStop) t.colors.danger else t.colors.onPanel,
        )
        advice.stops.forEach { stop ->
            Text(
                (if (advice.energy.electric) "Laadstop: " else "Tankstop: ") + stop.label,
                style = t.typography.caption,
                color = t.colors.onPanelMuted,
            )
        }
        advice.problem?.let { Text(it, style = t.typography.caption, color = t.colors.onPanelMuted) }
        if (advice.needsStop) {
            t.slots.actionButton(
                ActionButtonParams(
                    if (advice.planning) "Bezig met plannen…" else advice.action,
                    if (advice.energy.electric) "charge" else "fuel",
                    { if (!advice.planning) onPlanEnergy() },
                ),
                Modifier,
            )
        }
    }
}

/** "48 min · 46 km · aankomst 09:18" for one route; "3 routes · 48–55 min · aankomst vanaf 09:18" for more. */
internal fun routesSummary(choices: List<RouteChoice>, now: LocalTime = LocalTime.now()): String {
    if (choices.size <= 1) return choices.firstOrNull()?.let { summary(it.route, now = now) }.orEmpty()
    val minutes = choices.map { (it.route.durationSeconds / 60).roundToInt() }
    val (low, high) = minutes.min() to minutes.max()
    val time =
        when {
            low == high -> Format.minutes(low)
            high < 60 -> "$low–$high min"
            else -> "${Format.minutes(low)} – ${Format.minutes(high)}"
        }
    val arrival = now.plusSeconds(choices.minOf { it.route.durationSeconds }.toLong()).format(TIME)
    return "${choices.size} routes · $time · aankomst vanaf $arrival"
}

/**
 * Cameras, police and average speed checks along [route] (already without Germany), as during the trip: a section
 * with its length, its line and its end. Kinds the driver keeps off the map stay off here too.
 */
internal fun enforcementMarks(route: Route, along: List<RouteReport>, warnings: WarningPrefs): List<MapMark> =
    along.filter { warnings[it.report.type].onMap }.flatMap { r ->
        val start =
            MapMark.Report(
                r.report.point,
                Hazard(r.report.type, RoadAhead.mapLabel(r), 0, limitKmh = r.report.limitKmh),
            )
        val end = r.endAlongMeters?.takeIf { r.report.type == ReportType.AVERAGE_SPEED_CHECK && it > r.alongMeters }
        if (end == null) {
            listOf(start)
        } else {
            listOfNotNull(
                start,
                stretchAlong(route.points, r.alongMeters, end - r.alongMeters, r.report.type),
                MapMark.Report(
                    pointAlong(route.points, end),
                    Hazard(r.report.type, RoadAhead.SECTION_END, 0),
                ),
            )
        }
    }

/** Jams (with the minutes they cost), closures, roadworks and accidents along [route], as callouts. */
internal fun delayMarks(route: Route, along: TrafficAlong): List<MapMark> {
    val events =
        along.events.filter { it.type in DELAY_TYPES }.flatMap { e ->
            listOfNotNull(
                MapMark.Report(
                    e.point,
                    Hazard(
                        e.type,
                        RoadAhead.eventLabel(e.type, e.description, e.lengthMeters),
                        0,
                        until = untilLabel(e.until),
                    ),
                ),
                e.takeIf { it.type in RoadAhead.STRETCH_TYPES }?.let {
                    stretchAlong(route.points, it.alongMeters, it.lengthMeters, it.type)
                },
            )
        }
    val jams =
        along.jams.filter { it.jam || it.delaySeconds >= MIN_SHOWN_DELAY_S }.map { j ->
            val minutes = (j.delaySeconds + 30) / 60
            val label = if (minutes > 0) "File +$minutes min" else "Druk"
            MapMark.Report(pointAlong(route.points, j.startAlongMeters), Hazard(ReportType.TRAFFIC_JAM, label, 0))
        }
    return jams + events
}

private val DELAY_TYPES =
    setOf(ReportType.ROAD_CLOSED, ReportType.ROADWORK, ReportType.ACCIDENT, ReportType.TRAFFIC_JAM)

private const val MIN_SHOWN_DELAY_S = 60

/** A start this far from where the phone turns out to be gets its routes planned again. */
private const val REPLAN_METERS = 300.0

/** The point [meters] along [points]. */
private fun pointAlong(points: List<GeoPoint>, meters: Double): GeoPoint {
    var left = meters
    for (i in 1 until points.size) {
        val step = points[i - 1].distanceTo(points[i])
        if (left <= step && step > 0) {
            val f = left / step
            return GeoPoint(
                points[i - 1].lat + (points[i].lat - points[i - 1].lat) * f,
                points[i - 1].lon + (points[i].lon - points[i - 1].lon) * f,
            )
        }
        left -= step
    }
    return points.last()
}

/**
 * Which vehicle the routes keep to: its name or kind, and its size. A lorry's weight and height are in the row
 * for this trip below it.
 */
internal fun vehicleNote(v: Vehicle): String =
    listOf(
        "Voor " + v.description.ifBlank { v.type?.label ?: "je voertuig" },
        if (v.type == VehicleType.TRUCK) "" else v.sizeSummary,
    ).filter { it.isNotBlank() }.joinToString(" · ")

/**
 * "Voertuig: Golf · Wissel"; tap to see the driver's vehicles and pick another (or none) for this trip. The routes
 * are planned again for it.
 */
@Composable
private fun VehicleRow(vehicles: List<Vehicle>, activeId: String?, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val active = vehicles.firstOrNull { it.id == activeId }
    // Open, the row makes way for the choices: the active vehicle is then only the highlighted one among them.
    ListRow(
        title = if (open) "Kies je voertuig" else "Voertuig",
        subtitle = if (open) null else active?.title?.ifEmpty { null } ?: "Geen voertuig",
        trailing = if (open) "Sluit" else "Wissel",
        onClick = { open = !open },
    )
    if (!open) return
    vehicles.forEach { v ->
        ListRow(
            title = v.title.ifEmpty { "Voertuig" },
            subtitle = v.summary.ifEmpty { null },
            selected = v.id == activeId,
            onClick = {
                open = false
                onSelect(v.id)
            },
        )
    }
    ListRow(
        title = "Geen voertuig",
        subtitle = "Gewone auto, zonder voertuiggegevens",
        selected = active == null,
        onClick = {
            open = false
            onSelect(null)
        },
    )
}

/** "Deze rit: 32 t · 4,1 m hoog"; tap to change the weight and height, and the routes are planned again. */
@Composable
private fun TripLoadRow(load: TripLoad, onChange: (TripLoad) -> Unit) {
    val t = BrumiTheme.current
    var editing by remember { mutableStateOf(false) }
    ListRow(
        title = "Deze rit",
        subtitle = load.text,
        trailing = if (editing) null else "Wijzig",
        selected = editing,
        onClick = { editing = !editing },
    )
    if (!editing) return
    val weight = rememberTextFieldState(load.weightT?.formatSize().orEmpty())
    val height = rememberTextFieldState(load.heightM?.formatSize().orEmpty())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextInputRow("Gewicht nu in ton", weight, Modifier.weight(1f), placeholder = "32", decimal = true)
        TextInputRow("Hoogte met lading in m", height, Modifier.weight(1f), placeholder = "4", decimal = true)
    }
    t.slots.actionButton(
        ActionButtonParams(
            "Route aanpassen",
            "check",
            {
                editing = false
                onChange(TripLoad(parseSize(weight.text, 1.0..60.0), parseSize(height.text, 1.0..5.0)))
            },
            ButtonEmphasis.Primary,
        ),
        Modifier.fillMaxWidth(),
    )
}
