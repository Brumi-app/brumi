package app.brumi.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.road.RoadReports
import app.brumi.core.data.road.TrafficFeed
import app.brumi.core.data.routing.LaneSource
import app.brumi.core.data.routing.Router
import app.brumi.core.data.routing.SpeedLimits
import app.brumi.core.data.search.PlaceCategory
import app.brumi.core.data.settings.AppSettings
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.core.data.settings.routeOptions
import app.brumi.core.map.MapCamera
import app.brumi.core.map.navigationTilt
import app.brumi.core.map.overviewCamera
import app.brumi.core.model.Format
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Germany
import app.brumi.core.model.Maneuver
import app.brumi.core.model.MapArea
import app.brumi.core.model.MapMark
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.model.ReportType
import app.brumi.core.model.RerouteOffer
import app.brumi.core.model.RoadClosure
import app.brumi.core.model.RoadReport
import app.brumi.core.model.Route
import app.brumi.core.model.SoundMode
import app.brumi.core.model.ToastMessage
import app.brumi.core.model.TrafficAlong
import app.brumi.core.model.VehicleEnergy
import app.brumi.core.model.WarningSound
import app.brumi.core.model.toMark
import app.brumi.core.model.tripPins
import app.brumi.core.navigation.AheadState
import app.brumi.core.navigation.EnergyPlanner
import app.brumi.core.navigation.HazardAlerts
import app.brumi.core.navigation.LocationFix
import app.brumi.core.navigation.MatrixAlerts
import app.brumi.core.navigation.NavigationEngine
import app.brumi.core.navigation.NavigationUpdate
import app.brumi.core.navigation.RoadAhead
import app.brumi.core.navigation.RouteSimulator
import app.brumi.core.navigation.TrackReplay
import app.brumi.core.navigation.UpcomingManeuver
import app.brumi.core.navigation.VoiceGuide
import app.brumi.core.theme.BrumiTheme
import app.brumi.trip.EnergyStops
import app.brumi.trip.LocationSource
import app.brumi.trip.NavigationSession
import app.brumi.trip.StopEdit
import app.brumi.trip.TripForeground
import app.brumi.trip.TripMode
import app.brumi.trip.TripNotice
import app.brumi.trip.TripRepository
import app.brumi.trip.TripSummary
import app.brumi.trip.VehicleEnergyStore
import app.brumi.trip.VoiceSpeaker
import app.brumi.ui.LiveNavigationDest
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.math.roundToInt

data class LiveNavigationState(
    val route: Route? = null,
    /** The trip was lost (the app was ended in the background): the screen goes back to the start. */
    val lost: Boolean = false,
    val update: NavigationUpdate? = null,
    val toast: ToastMessage? = null,
    val arrived: Boolean = false,
    /** Maneuvers still ahead, refreshed with each position. */
    val ahead: List<UpcomingManeuver> = emptyList(),
    val error: String? = null,
    /** A faster route around a jam, offered to the driver. */
    val reroute: RerouteOffer? = null,
    /** Traffic layer around the car. */
    val trafficGeoJson: String? = null,
    /** Just reported: the panel with subtypes, undo and a countdown. */
    val reportDone: ReportDone? = null,
    /** Reports and gantries ahead, for the map. */
    val mapMarks: List<MapMark> = emptyList(),
    /** Closures and roadworks around, also off the route. */
    val closures: List<RoadClosure> = emptyList(),
)

/** A report that was just sent; [id] is null while it is on its way. */
data class ReportDone(val type: ReportType, val id: String?, val subtype: String?)

/**
 * One trip of real turn-by-turn navigation: follows the planned route with GPS fixes (or the simulator),
 * recalculates when the driver leaves the route and detects arrival. Owned by [app.brumi.trip.NavigationSession],
 * so the phone and the car screen show the same trip; [scope] ends with the trip.
 */
class NavigationRun(
    private val mode: TripMode,
    private val scope: CoroutineScope,
    private val trip: TripRepository,
    private val router: Router,
    private val speedLimits: SpeedLimits,
    private val laneSource: LaneSource,
    private val location: LocationSource,
    private val speaker: VoiceSpeaker,
    private val foreground: TripForeground,
    private val settings: SettingsRepository,
    private val reports: RoadReports,
    private val trafficFeed: TrafficFeed,
    private val energyStore: VehicleEnergyStore,
    private val energyStops: EnergyStops,
) {
    private val current =
        settings.settings.stateIn(scope, SharingStarted.Eagerly, AppSettings())
    private val _state = MutableStateFlow(LiveNavigationState(route = trip.route))

    /** Where the trip started, for its pin: a new route after a detour starts where the vehicle is. */
    private val tripStart = trip.route?.points?.firstOrNull()
    val state: StateFlow<LiveNavigationState> = _state
    private var fixJob: Job? = null

    /** Speed limits and lanes being fetched for the route followed now. */
    private val routeJobs = mutableListOf<Job>()
    private var engine: NavigationEngine? = null
    private var voice: VoiceGuide? = null
    private var rerouting = false

    /** A change to the stops that came in while a route was being planned: planned right after it. */
    private var pendingEdit: StopEdit? = null
    private var lastReroute = 0L

    /** Reroutes that failed in a row (no network): they are tried less often, and only the first says so. */
    private var rerouteFailures = 0
    private var wasOverLimit = false

    // Reports, incidents and matrix signs along the route.
    private val ahead = RoadAhead(Germany::enforcementRestricted)
    private var roadJob: Job? = null
    private val alerts = HazardAlerts()
    private val matrixAlerts = MatrixAlerts()
    private var pendingQuestion: RoadReport? = null

    /** The next stop, offered to skip: the driver went past it without stopping and the route turns back to it. */
    private var skipOffer: Place? = null

    /** The nearest the driver came to the next stop, in metres; reset when that stop changes. */
    private var closestToStop = Double.MAX_VALUE
    private var closestStop: Place? = null
    private var lastReportId: String? = null
    private var alternative: Route? = null
    private var lastAdviceCheck = 0L
    private var lastAdviceDelay = 0

    // Trip statistics for the arrival screen.
    private val startedAt = System.currentTimeMillis()
    private var drivenMeters = 0.0
    private var lastPoint: GeoPoint? = null
    private var lastBearing: Double? = null
    private var passedStops = 0

    // Range: asked once whether to plan a stop (twice when the destination is out of reach altogether).
    private var energyAsks = 0
    private var energyQuestion: VehicleEnergy? = null

    init {
        trip.reportsMade = 0
        // A lost trip keeps its offer to resume on the start screen.
        if (trip.route != null) trip.markUnfinished(null)
        scope.launch {
            settings.settings.collect { if (!it.spokenInstructions) speaker.stop() }
        }
        scope.launch {
            trip.stopsEdited.collect { edit -> lastPoint?.let { p -> reroute(p, lastBearing, force = true, edit) } }
        }
        scope.launch {
            delay(ENERGY_FIRST_CHECK_MS)
            while (isActive) {
                checkEnergy()
                delay(ENERGY_CHECK_MS)
            }
        }
        val route = trip.route
        if (route == null) {
            // Android ended the app during a trip and opened it again here: back to the start, where it resumes.
            _state.value = LiveNavigationState(error = "Geen route", lost = true)
        } else {
            trip.markActive(trip.destination)
            follow(route)
            // GPS and a recorded track keep running across reroutes; the simulator drives the route itself.
            if (mode != TripMode.SIMULATE) collect(if (mode == TripMode.REPLAY) replay() else location.fixes())
        }
    }

    private fun follow(route: Route) {
        passedStops = 0
        val e = NavigationEngine(route)
        engine = e
        voice = VoiceGuide(route, current.value.voiceDetail)
        // Limits and lanes of a route that was just replaced are no longer worth waiting for.
        routeJobs.forEach { it.cancel() }
        routeJobs.clear()
        routeJobs +=
            scope.launch {
                // Without limits or lanes the trip simply shows no sign or lane arrows. A lorry, bus or caravan sees
                // its own limit where that is lower than the road's.
                e.speedProfile =
                    try {
                        speedLimits.along(route).forVehicle(current.value.activeVehicle)
                    } catch (_: ServiceException) {
                        null
                    }
            }
        routeJobs +=
            scope.launch {
                try {
                    e.setLanes(laneSource.along(route))
                } catch (_: ServiceException) {
                    // No lanes.
                }
            }
        e.delayAhead = ::extraDelay
        ahead.pointAt = e::pointAlong
        ahead.line = route.points
        refreshRoad(route)
        _state.update { it.copy(route = route, reroute = null) }
        alternative = null
        if (mode == TripMode.SIMULATE) {
            collect(RouteSimulator(route, speedUp = current.value.simulationSpeed.toDouble()).fixes())
        }
    }

    /**
     * The queues the route's own time already holds: those in the routing server's live traffic when the
     * route was planned (see [Route.liveTraffic]). Taken from the first traffic answer for the route.
     */
    private var includedTraffic: TrafficAlong? = null

    /** Delay ahead on top of the route's own time. */
    private fun extraDelay(along: Double): Int =
        (ahead.traffic.delayAhead(along) - (includedTraffic?.delayAhead(along) ?: 0)).coerceAtLeast(0)

    /** Reports and traffic along the route, every minute while driving. Without a server: nothing. */
    private fun refreshRoad(route: Route) {
        roadJob?.cancel()
        ahead.reports = emptyList()
        ahead.traffic = TrafficAlong()
        includedTraffic = null
        if (!reports.available && !trafficFeed.available) return
        roadJob =
            scope.launch {
                while (true) {
                    try {
                        ahead.reports = reports.along(route)
                    } catch (_: ServiceException) {
                        // Keep the last known reports.
                    }
                    lastPoint?.let { trafficArea(it) }
                    try {
                        val traffic = trafficFeed.along(route)
                        if (includedTraffic == null) {
                            includedTraffic =
                                TrafficAlong(
                                    jams = if (route.liveTraffic) traffic.jams.filter { it.routed } else emptyList(),
                                )
                        }
                        ahead.traffic = traffic
                        adviseReroute(route)
                    } catch (_: ServiceException) {
                        // Keep the last known traffic.
                    }
                    delay(ROAD_REFRESH_MS)
                }
            }
    }

    private suspend fun trafficArea(p: GeoPoint) {
        if (!trafficFeed.available) return
        try {
            val geo = trafficFeed.area(p.lon - AREA_LON, p.lat - AREA_LAT, p.lon + AREA_LON, p.lat + AREA_LAT)
            _state.update { it.copy(trafficGeoJson = geo) }
        } catch (_: ServiceException) {
            // Keep the last layer.
        }
        try {
            val closures = trafficFeed.closures(p.lon - AREA_LON, p.lat - AREA_LAT, p.lon + AREA_LON, p.lat + AREA_LAT)
            _state.update { it.copy(closures = closures) }
        } catch (_: ServiceException) {
            // Keep the last ones.
        }
    }

    /**
     * With a real delay ahead, look for a route around it as soon as it appears (or grows), while there are still
     * exits before it: the router's alternatives plus a route that avoids the jams, each with its own live delay.
     * Offered when it saves at least [MIN_SAVING_MINUTES].
     */
    private suspend fun adviseReroute(route: Route) {
        val from = lastPoint ?: return
        val along = _state.value.update?.distanceAlongMeters ?: return
        val delay = extraDelay(along)
        val now = System.currentTimeMillis()
        val grown = delay >= lastAdviceDelay + DELAY_GROWTH_S
        if (delay < MIN_DELAY_FOR_ADVICE_S ||
            _state.value.reroute != null ||
            (now - lastAdviceCheck < ADVICE_INTERVAL_MS && !grown)
        ) {
            if (delay < MIN_DELAY_FOR_ADVICE_S) lastAdviceDelay = 0
            return
        }
        val destination = trip.destination ?: return
        lastAdviceCheck = now
        lastAdviceDelay = delay
        val engine = this.engine
        // Planned time per stretch still ahead (slow streets at the end count as slow), as the arrival time.
        val remaining =
            engine?.plannedSecondsFrom(along)
                ?: route.durationSeconds * (1 - along / route.lengthMeters.coerceAtLeast(1.0))
        val options = tripOptions()
        // Around the jams still well ahead: a point in each, never right where the car is.
        val avoid =
            ahead.traffic.jams
                .filter { it.delaySeconds >= MIN_JAM_DELAY_S && it.startAlongMeters - along > AVOID_FROM_M }
                .mapNotNull { j -> engine?.pointAlong((j.startAlongMeters + j.endAlongMeters) / 2) }
        val candidates =
            try {
                router.routes(from, destination, options, lastBearing, alternates = 2)
            } catch (_: ServiceException) {
                return
            } +
                if (avoid.isEmpty()) {
                    emptyList()
                } else {
                    try {
                        listOf(router.route(from, destination, options.copy(avoid = avoid), lastBearing))
                    } catch (_: ServiceException) {
                        emptyList()
                    }
                }
        val best =
            candidates
                .mapNotNull { alt ->
                    val altDelay =
                        try {
                            trafficFeed.along(alt).delayAhead(0.0, skipRouted = alt.liveTraffic)
                        } catch (_: ServiceException) {
                            return@mapNotNull null
                        }
                    alt to alt.durationSeconds + altDelay
                }.minByOrNull { it.second } ?: return
        val savedMinutes = ((remaining + delay - best.second) / 60).roundToInt()
        if (savedMinutes < MIN_SAVING_MINUTES) return
        val currentRoads = route.maneuvers.map { it.road }.toSet()
        val via =
            best.first.maneuvers
                .map { it.road }
                .firstOrNull { it.isNotBlank() && it !in currentRoads } ?: "een andere route"
        alternative = best.first
        val offer = RerouteOffer(savedMinutes, "File op je route (+${(delay + 30) / 60} min)", via)
        _state.update { it.copy(reroute = offer) }
        // No answer: the advice goes away, the driver stays on the route.
        scope.launch {
            delay(ADVICE_TIMEOUT_MS)
            if (_state.value.reroute == offer) dismissReroute()
        }
    }

    fun acceptReroute() {
        val alt = alternative ?: return
        trip.route = alt
        follow(alt)
        toast(ToastMessage("Snellere route gekozen"))
    }

    fun dismissReroute() {
        alternative = null
        lastAdviceCheck = System.currentTimeMillis() + ADVICE_INTERVAL_MS
        _state.update { it.copy(reroute = null) }
    }

    private fun replay(): Flow<LocationFix> =
        TrackReplay(trip.replayTrack.orEmpty(), speedUp = current.value.simulationSpeed.toDouble()).fixes()

    private fun collect(fixes: Flow<LocationFix>) {
        fixJob?.cancel()
        fixJob = scope.launch { fixes.collect(::onFix) }
    }

    private fun onFix(fix: LocationFix) {
        val e = engine ?: return
        val route = e.route
        if (lastPoint == null) scope.launch { trafficArea(fix.point) }
        lastPoint?.let { drivenMeters += it.distanceTo(fix.point) }
        lastPoint = fix.point
        trip.lastPosition = fix.point
        lastBearing = fix.bearing
        val raw = e.update(fix)
        trip.stops.value.firstOrNull().let { next ->
            if (next != closestStop) {
                closestStop = next
                closestToStop = Double.MAX_VALUE
            }
            if (next != null) closestToStop = minOf(closestToStop, fix.point.distanceTo(next.point))
        }
        // A stop on the way that is now behind us is done.
        val behind = route.maneuvers.take(raw.maneuverIndex).count { it.maneuver == Maneuver.WAYPOINT }
        while (passedStops < behind) {
            passedStops++
            trip.stopReached()
            _state.update { it.copy(toast = ToastMessage("Tussenstop bereikt")) }
        }
        val s = current.value
        val road = ahead.at(raw.distanceAlongMeters, raw.state.onMotorway, s.askReportConfirmation)
        val u =
            raw.copy(
                state =
                    raw.state.copy(
                        // A matrix sign overrides the map's limit until the next sign (dynamic limit).
                        speed =
                            raw.state.speed.copy(
                                limitKmh = road.signedLimitKmh ?: raw.state.speed.limitKmh,
                                marginKmh = s.speedMarginKmh,
                            ),
                        // A kind the driver chose no sound for is not important to them: no warning in view either.
                        hazardAhead = road.hazard?.takeIf { s.warnings[it.type].sound != WarningSound.NONE },
                        matrixBoard = road.matrixBoard,
                        lanes = if (s.laneGuidance) raw.state.lanes else emptyList(),
                        sectionCheck = road.sectionCheck,
                    ),
            )
        // No question just before a turn: the driver needs their attention there.
        val turnNear =
            raw.state.instruction.maneuver != Maneuver.STRAIGHT &&
                raw.distanceToManeuverMeters < QUIET_BEFORE_TURN_M
        alerts
            .next(
                road.hazardId,
                road.hazard,
                road.sectionCheck,
                speedKmh = u.state.speed.currentKmh,
                roadLimitKmh = u.state.speed.limitKmh,
                marginKmh = s.speedMarginKmh,
                speakAll = s.spokenInstructions,
                sectionTone = s.speedWarningSound,
                warnings = s.warnings,
            ).forEach(speaker::alert)
        alerts.finished?.let { toast(ToastMessage(HazardAlerts.sectionSummary(it))) }
        // Like the other warning tones: always, also with spoken instructions off.
        matrixAlerts.next(road.nextSign, u.state.speed.limitKmh)?.let(speaker::alert)
        ask(road, askNow = !turnNear)
        _state.update {
            it.copy(
                update = u,
                ahead = e.upcoming(u.distanceAlongMeters),
                mapMarks =
                    road.marks.filter { m ->
                        when (m) {
                            is MapMark.Report -> s.warnings[m.hazard.type].onMap
                            is MapMark.Stretch -> s.warnings[m.type].onMap
                            else -> true
                        }
                    } +
                        listOfNotNull(limitMark(e.upcomingLimit(u.distanceAlongMeters), road.marks)) +
                        tripPins(tripStart, trip.stops.value, trip.destination),
            )
        }
        voice?.detail = s.voiceDetail
        // Off the route: its turns no longer apply, so they are not spoken until a new route is there.
        voice?.next(u)?.let { if (s.spokenInstructions && !u.offRoute) speaker.speak(it) }
        val over = u.state.speed.isOverLimit
        if (over && !wasOverLimit && s.speedWarningSound) speaker.beep()
        wasOverLimit = over
        foreground.show(notice(u, route))
        if (u.arrived) {
            arrive(route, u)
        } else if (u.offRoute) {
            reroute(fix.point, fix.bearing)
        }
    }

    /** No separate limit sign where a gantry stands: the matrix board already shows it, and the two would overlap. */
    private fun limitMark(
        limit: MapMark.LimitChange?,
        marks: List<MapMark>,
    ): MapMark.LimitChange? =
        limit?.takeIf { l -> marks.none { it is MapMark.Gantry && it.point.distanceTo(l.point) < GANTRY_LIMIT_METERS } }

    private fun arrive(route: Route, u: NavigationUpdate) {
        fixJob?.cancel()
        foreground.stop()
        trip.lastSummary =
            TripSummary(
                destination = route.destination,
                arrivalTime = LocalTime.now().format(TIME),
                drivenMeters = drivenMeters.roundToInt().coerceAtLeast(u.distanceAlongMeters.roundToInt()),
                drivingMinutes = ((System.currentTimeMillis() - startedAt) / 60_000).toInt(),
                reportsMade = trip.reportsMade,
            )
        trip.markActive(null)
        _state.update { it.copy(arrived = true) }
    }

    /**
     * Plans the route again from [from]. A change to the stops ([edit]) is never dropped: when a route is being
     * planned already, it is planned once more afterwards, through the new stops.
     */
    private fun reroute(
        from: GeoPoint,
        heading: Double?,
        force: Boolean = false,
        edit: StopEdit? = null,
    ) {
        val now = System.currentTimeMillis()
        val destination = trip.destination ?: return
        if (rerouting) {
            if (edit != null) pendingEdit = edit
            return
        }
        if (!force && now - lastReroute < rerouteWait(rerouteFailures)) return
        rerouting = true
        lastReroute = now
        val minutesBefore =
            _state.value.update
                ?.state
                ?.eta
                ?.remainingMinutes
        scope.launch {
            try {
                val options = tripOptions()
                val route = router.route(from, destination, options, heading)
                trip.route = route
                rerouteFailures = 0
                val missed = missedStop(from)
                if (missed != null && edit == null) {
                    // Driven past the stop: the new route turns back to it. Perhaps the driver no longer wants it.
                    skipOffer = missed
                    _state.update {
                        it.copy(
                            toast =
                                ToastMessage(
                                    "Tussenstop ${missed.name} overslaan?",
                                    undoLabel = "Overslaan",
                                    secondaryLabel = "Erheen",
                                ),
                        )
                    }
                } else {
                    _state.update { it.copy(toast = ToastMessage(rerouteText(edit, minutesBefore, route))) }
                }
                follow(route)
            } catch (e: ServiceException) {
                // Said once; after that the app keeps trying quietly, less and less often.
                if (rerouteFailures == 0) {
                    _state.update {
                        it.copy(
                            toast =
                                ToastMessage(
                                    "Nieuwe route lukt nu niet (${e.message}). Brumi blijft het proberen.",
                                ),
                        )
                    }
                }
                rerouteFailures++
            } finally {
                rerouting = false
                pendingEdit?.let { next ->
                    pendingEdit = null
                    lastPoint?.let { p -> reroute(p, lastBearing, force = true, next) }
                }
            }
        }
    }

    /** Asks about a report just passed. */
    private fun ask(road: AheadState, askNow: Boolean) {
        val q = road.question
        if (q != null && askNow && pendingQuestion == null && _state.value.toast == null) {
            pendingQuestion = q
            ahead.answered += q.id
            _state.update { it.copy(toast = ToastMessage("${q.type.label} nog aanwezig?", "Staat er nog", "Weg")) }
        }
    }

    fun reported(type: ReportType) {
        val at = lastPoint
        if (!reports.available || at == null) {
            toast(ToastMessage("Melden lukt nu niet: geen verbinding met de Brumi-server"))
            return
        }
        // Sent straight away; the subtype can follow in the panel that opens now.
        _state.update { it.copy(reportDone = ReportDone(type, null, type.subtypes.firstOrNull())) }
        scope.launch {
            try {
                val r = reports.report(type, null, at, lastBearing)
                ahead.own += r.id
                lastReportId = r.id
                trip.reportsMade++
                _state.update { s ->
                    s.copy(reportDone = s.reportDone?.takeIf { it.type == type }?.copy(id = r.id))
                }
                _state.value.route?.let(::refreshRoad)
            } catch (e: ServiceException) {
                _state.update { it.copy(reportDone = null) }
                toast(ToastMessage("Melden lukt niet: ${e.message}"))
            }
        }
    }

    fun chooseSubtype(subtype: String) {
        _state.update { s -> s.copy(reportDone = s.reportDone?.copy(subtype = subtype)) }
    }

    /** "Klaar" or the countdown ran out: send the chosen subtype and thank the driver. */
    fun finishReport() {
        val done = _state.value.reportDone ?: return
        _state.update { it.copy(reportDone = null) }
        val sub = done.subtype
        toast(
            ToastMessage(
                if (sub !=
                    null
                ) {
                    "${done.type.label} (${sub.lowercase()}) gemeld. Bedankt!"
                } else {
                    "${done.type.label} gemeld. Bedankt!"
                },
                undoLabel = "Ongedaan maken",
            ),
        )
        val id = done.id ?: return
        if (sub == null) return
        scope.launch {
            try {
                reports.setSubtype(id, sub)
            } catch (_: ServiceException) {
                // The report itself is there; the subtype is a detail.
            }
        }
    }

    /** "Ongedaan" in the panel. */
    fun undoFromPanel() {
        _state.update { it.copy(reportDone = null) }
        withdrawLast()
    }

    /**
     * Every five minutes: with charging or fuel stops planned, move them when the range changed so much that the
     * next one is out of reach (or drop them when they are no longer needed); without, ask the driver to plan
     * one when the destination cannot be reached within the rules of [EnergyPlanner].
     */
    private suspend fun checkEnergy() {
        val e = energyStore.now() ?: return
        val route = _state.value.route ?: return
        val update = _state.value.update ?: return
        val here = update.distanceAlongMeters
        // As with report questions: nothing to read just before a turn; the next check asks.
        if (update.state.instruction.maneuver != Maneuver.STRAIGHT &&
            update.distanceToManeuverMeters < QUIET_BEFORE_TURN_M
        ) {
            return
        }
        val remaining = route.lengthMeters - here
        val planned = trip.energyStops.value
        val word = e.stopWord
        if (planned.isNotEmpty()) {
            if (!EnergyPlanner.needsStop(e, remaining)) {
                trip.setEnergyStops(emptyList(), trip.ownStops)
                toast(
                    ToastMessage(
                        "${word.replaceFirstChar { it.uppercase() }} niet meer nodig: de actieradius is genoeg",
                    ),
                )
                return
            }
            val toNext = EnergyStops.alongOf(route)(planned.first().place.point) - here
            if (!EnergyPlanner.needsStop(e, toNext)) return
            planEnergy(e, route, here, moved = true)
            return
        }
        if (!EnergyPlanner.needsStop(e, remaining)) return
        val outOfReach = (e.rangeMeters ?: Double.MAX_VALUE) < remaining
        if (energyAsks >= (if (outOfReach) 2 else 1)) return
        if (pendingQuestion != null || _state.value.toast != null) return
        energyAsks = if (outOfReach) 2 else energyAsks + 1
        energyQuestion = e
        _state.update {
            it.copy(
                toast =
                    ToastMessage(
                        "Je actieradius is te klein voor deze rit. ${word.replaceFirstChar { c ->
                            c.uppercase()
                        }} inplannen?",
                        "Inplannen",
                        "Nee",
                    ),
            )
        }
    }

    private suspend fun planEnergy(
        e: VehicleEnergy,
        route: Route,
        here: Double,
        moved: Boolean,
    ) {
        val stops =
            try {
                energyStops.plan(EnergyStops.rest(route, here), e, current.value.routeOptions, trip.ownStops)
            } catch (ex: ServiceException) {
                toast(
                    ToastMessage("${e.stopWord.replaceFirstChar { it.uppercase() }} plannen lukt niet: ${ex.message}"),
                )
                return
            }
        if (stops.isEmpty()) {
            toast(ToastMessage("Geen geschikte ${e.stopWord} binnen 10 minuten van de route gevonden"))
            return
        }
        // The new stops lie on the rest of the route: their distance counts from here.
        val rest = EnergyStops.rest(route, here)
        trip.setEnergyStops(stops, EnergyStops.ordered(rest, trip.ownStops, stops))
        val first = stops.first().label
        toast(
            ToastMessage(
                if (moved) {
                    "${e.stopWord.replaceFirstChar {
                        it.uppercase()
                    }} verplaatst: $first"
                } else {
                    "${e.stopWord.replaceFirstChar {
                        it
                            .uppercase()
                    }} ingepland: $first"
                },
            ),
        )
    }

    /** The next stop when the driver came close to it and drives away now: a reroute would turn back to it. */
    private fun missedStop(here: GeoPoint): Place? {
        val next = trip.stops.value.firstOrNull() ?: return null
        val came = closestToStop.takeIf { closestStop == next } ?: return null
        return next.takeIf { came < MISSED_STOP_NEAR_M && here.distanceTo(next.point) > came + MISSED_STOP_AWAY_M }
    }

    /** The main button of the message: answer the question ("Staat er nog") or take a report back. */
    fun toastPrimary() {
        skipOffer?.let { stop ->
            skipOffer = null
            toast(null)
            // Taken off the trip: the stops-edited flow plans the route again without it.
            trip.removeStop(stop)
            return
        }
        energyQuestion?.let { e ->
            energyQuestion = null
            val route = _state.value.route ?: return
            val here = _state.value.update?.distanceAlongMeters ?: 0.0
            toast(null)
            scope.launch { planEnergy(e, route, here, moved = false) }
            return
        }
        val q = pendingQuestion
        if (q != null) return answer(q, stillThere = true)
        withdrawLast()
    }

    private fun withdrawLast() {
        val id = lastReportId ?: return
        lastReportId = null
        scope.launch {
            try {
                reports.withdraw(id)
                trip.reportsMade = (trip.reportsMade - 1).coerceAtLeast(0)
                toast(ToastMessage("Melding ingetrokken"))
                _state.value.route?.let(::refreshRoad)
            } catch (e: ServiceException) {
                toast(ToastMessage("Intrekken lukt niet: ${e.message}"))
            }
        }
    }

    fun toastSecondary() {
        if (skipOffer != null) {
            skipOffer = null
            toast(null)
            return
        }
        if (energyQuestion != null) {
            energyQuestion = null
            toast(null)
            return
        }
        pendingQuestion?.let { answer(it, stillThere = false) }
    }

    private fun answer(q: RoadReport, stillThere: Boolean) {
        pendingQuestion = null
        toast(ToastMessage(if (stillThere) "Bedankt, melding bevestigd" else "Bedankt, we laten het anderen weten"))
        scope.launch {
            try {
                reports.confirm(q.id, stillThere)
            } catch (_: ServiceException) {
                // A lost vote is not worth bothering the driver with.
            }
        }
    }

    fun toast(message: ToastMessage?) {
        // An unanswered question disappears with its message: no vote.
        if (message == null) {
            pendingQuestion = null
            energyQuestion = null
            skipOffer = null
        }
        _state.update { it.copy(toast = message) }
    }

    /** The trip ends (stopped or arrived and closed): stop sound and the notification. */
    fun close() {
        // After arriving "Je hebt je bestemming bereikt" may still be speaking: let it finish.
        if (!_state.value.arrived) speaker.stop()
        foreground.stop()
        // Stopped before arriving: offer to resume from the start screen.
        if (!_state.value.arrived && trip.destination != null) trip.markUnfinished(trip.destination)
        trip.markActive(null)
        trip.clearStops(notify = false)
    }

    /** "300 m · Sla rechtsaf de Domstraat op", with the arrival below. */
    private fun notice(
        u: NavigationUpdate,
        route: Route,
    ): TripNotice {
        val action =
            route.maneuvers.getOrNull(u.maneuverIndex)?.let {
                if (it.maneuver == Maneuver.ARRIVE) {
                    "Bestemming"
                } else {
                    VoiceGuide.action(it).replaceFirstChar { c -> c.uppercase() }
                }
            } ?: route.destination.name
        val eta = u.state.eta
        return TripNotice(
            title = "${Format.distance(u.state.instruction.distanceMeters)} · $action",
            text = "${route.destination.name} · ${Format.minutes(
                eta.remainingMinutes,
            )} · aankomst ${eta.arrivalTime}",
            iconKey = u.state.instruction.maneuver.iconKey,
        )
    }

    /** The settings' options, with the kind of route this trip started with, through the stops still ahead. */
    private fun tripOptions() =
        current.value.routeOptions
            .let { o -> trip.preference?.let { o.copy(preference = it) } ?: o }
            .copy(via = trip.stops.value)

    private companion object {
        const val GANTRY_LIMIT_METERS = 150.0

        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        const val ROAD_REFRESH_MS = 60_000L
        const val QUIET_BEFORE_TURN_M = 500.0
        const val AREA_LAT = 0.25
        const val AREA_LON = 0.4
        const val MIN_DELAY_FOR_ADVICE_S = 180

        /** A jam that grows by this much is looked at again at once. */
        const val DELAY_GROWTH_S = 120
        const val MIN_JAM_DELAY_S = 60

        /** Jams closer than this are not routed around: the car is already in or at them. */
        const val AVOID_FROM_M = 1_000.0
        const val MIN_SAVING_MINUTES = 3
        const val ADVICE_INTERVAL_MS = 5 * 60_000L
        const val ADVICE_TIMEOUT_MS = 20_000L
    }
}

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

        override fun onCleared() {
            session.detach(HOLDER)
        }

        private companion object {
            const val HOLDER = "phone"
        }
    }

/**
 * Zoom by speed: close in at walking and town speeds (17), wider the faster the car goes (about 15.1 at
 * 130 km/h), so the road ahead covers a similar number of seconds. Just before a turn it zooms in on the
 * junction so the exit is easy to see, and while lane guidance shows, closer still so the lanes are visible.
 */
internal fun followZoom(
    onMotorway: Boolean,
    toManeuver: Double,
    maneuver: Maneuver,
    speedKmh: Int,
    lanesShown: Boolean = false,
): Double {
    // With lane guidance on screen the map comes in close enough to see the lanes themselves.
    if (lanesShown) return LANE_ZOOM
    val fast = ((speedKmh - SLOW_KMH) / (FAST_KMH - SLOW_KMH)).coerceIn(0.0, 1.0)
    val base = CLOSE_ZOOM - fast * (CLOSE_ZOOM - WIDE_ZOOM)
    val turnAhead = maneuver != Maneuver.STRAIGHT && maneuver != Maneuver.ARRIVE
    val near = if (onMotorway) 800.0 else 250.0
    return if (turnAhead && toManeuver < near) (base + 0.8).coerceAtMost(CLOSE_ZOOM) else base
}

private const val SLOW_KMH = 30.0
private const val FAST_KMH = 130.0
private const val CLOSE_ZOOM = 17.0
private const val WIDE_ZOOM = 15.1
private const val LANE_ZOOM = 18.2

/**
 * Whether the instruction may fold small: only while the next real action is still far away
 * (2 km on the motorway, 500 m elsewhere). Close to a turn or exit it is always shown large.
 */
internal fun instructionFoldable(onMotorway: Boolean, toManeuver: Double): Boolean =
    toManeuver > if (onMotorway) 2_000.0 else 500.0

/** Range is checked a minute after the start, then every five minutes. */
private const val ENERGY_FIRST_CHECK_MS = 60_000L
private const val ENERGY_CHECK_MS = 5 * 60_000L

/** The overview sheet covers the lower half, so the whole route has to fit in the top part. */
private const val OVERVIEW_ZOOM_OUT = 0.8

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
    viewModel: LiveNavigationViewModel = hiltViewModel(),
) {
    val live by viewModel.state.collectAsStateWithLifecycle()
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
    var wasActive by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active) {
            wasActive = true
        } else if (wasActive && !live.arrived) {
            onStop()
        }
    }
    val update = live.update ?: return LoadingNavigation(live.error, stop)
    val nav = update.state.copy(reroute = live.reroute)
    val foldable = instructionFoldable(nav.onMotorway, update.distanceToManeuverMeters)
    val instructionKey = nav.instruction.let { "${it.maneuver}|${it.road}|${it.exitNumber}" }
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
                                    lanesShown = nav.lanes.isNotEmpty(),
                                ),
                            bearing = update.bearing,
                            tilt = navigationTilt(BrumiTheme.current.map),
                            follow = follow,
                        ),
                routePoints = live.route?.points.orEmpty(),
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
                instructionCollapsed = foldable && unfolded != instructionKey,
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

/**
 * What the driver hears after a new route: for an added stop "Via Shell Breukelen · 6 min langer", for a stop
 * taken off "Shell Breukelen van de route gehaald · 4 min korter"; otherwise just that there is a new route.
 */
internal fun rerouteText(edit: StopEdit?, minutesBefore: Int?, route: Route): String {
    val place = edit?.place ?: return "Nieuwe route berekend"
    val after = (route.durationSeconds / 60).roundToInt()
    val diff = minutesBefore?.let { after - it }
    val change =
        when {
            diff == null -> null
            diff > 0 -> "$diff min langer"
            diff < 0 -> "${-diff} min korter"
            else -> "even snel"
        }
    val head =
        when {
            edit.moved -> "Nieuwe volgorde"
            edit.added -> "Via ${place.name}"
            else -> "${place.name} van de route gehaald"
        }
    return listOfNotNull(head, change).joinToString(" · ")
}

/** Time between reroutes: 10 s, and after failures 20, 40 and then 60 s. */
internal fun rerouteWait(failures: Int): Long = (10_000L shl failures.coerceAtMost(3)).coerceAtMost(60_000L)

/** A stop the driver came this close to without stopping counts as passed by... */
private const val MISSED_STOP_NEAR_M = 400.0

/** ...once the driver is this much further from it again. */
private const val MISSED_STOP_AWAY_M = 300.0
