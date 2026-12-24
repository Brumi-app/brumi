package app.brumi.ui.route

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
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
import app.brumi.core.model.stretchAlong
import app.brumi.core.model.untilLabel
import app.brumi.core.navigation.RoadAhead
import app.brumi.trip.EnergyAdvice
import app.brumi.trip.EnergyStops
import app.brumi.trip.LocationSource
import app.brumi.trip.TripRepository
import app.brumi.trip.VehicleEnergyStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime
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

                // Two long routes point by point: too much for the main thread, which has the map to move.
                suspend fun worthIt(level: CurvyLevel) =
                    withContext(Dispatchers.Default) {
                        found[level]?.let { RoutePlanner.worthOffering(fastest, it) } == true
                    }
                var differs = worthIt(level)
                if (!differs && level != CurvyLevel.EXTREME) {
                    found[CurvyLevel.EXTREME] = planner.curvy(from, to, options, CurvyLevel.EXTREME)
                    differs = worthIt(CurvyLevel.EXTREME)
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

internal val DELAY_TYPES =
    setOf(ReportType.ROAD_CLOSED, ReportType.ROADWORK, ReportType.ACCIDENT, ReportType.TRAFFIC_JAM)

internal const val MIN_SHOWN_DELAY_S = 60

/** A start this far from where the phone turns out to be gets its routes planned again. */
internal const val REPLAN_METERS = 300.0

/** The point [meters] along [points]. */
internal fun pointAlong(points: List<GeoPoint>, meters: Double): GeoPoint {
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
