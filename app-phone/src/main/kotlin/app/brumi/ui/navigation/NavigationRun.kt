package app.brumi.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.road.RoadReports
import app.brumi.core.data.road.TrafficFeed
import app.brumi.core.data.routing.LaneSource
import app.brumi.core.data.routing.Router
import app.brumi.core.data.routing.SpeedLimits
import app.brumi.core.data.settings.AppSettings
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.core.data.settings.routeOptions
import app.brumi.core.model.Format
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Germany
import app.brumi.core.model.Maneuver
import app.brumi.core.model.MapMark
import app.brumi.core.model.Place
import app.brumi.core.model.ReportType
import app.brumi.core.model.RerouteOffer
import app.brumi.core.model.RoadClosure
import app.brumi.core.model.Route
import app.brumi.core.model.SoundMode
import app.brumi.core.model.ToastMessage
import app.brumi.core.model.TrafficAlong
import app.brumi.core.model.VehicleEnergy
import app.brumi.core.model.WarningSound
import app.brumi.core.model.between
import app.brumi.core.model.capitalized
import app.brumi.core.model.joined
import app.brumi.core.model.part
import app.brumi.core.model.tripPins
import app.brumi.core.navigation.AheadState
import app.brumi.core.navigation.Alert
import app.brumi.core.navigation.AlertSound
import app.brumi.core.navigation.AlternativeAdvice
import app.brumi.core.navigation.AlternativesAhead
import app.brumi.core.navigation.DrivingPace
import app.brumi.core.navigation.EnergyPlanner
import app.brumi.core.navigation.HazardAlerts
import app.brumi.core.navigation.LocationFix
import app.brumi.core.navigation.MatrixAlerts
import app.brumi.core.navigation.NavigationEngine
import app.brumi.core.navigation.NavigationUpdate
import app.brumi.core.navigation.PassedQuestion
import app.brumi.core.navigation.RoadAhead
import app.brumi.core.navigation.RouteSimulator
import app.brumi.core.navigation.TrackReplay
import app.brumi.core.navigation.UpcomingManeuver
import app.brumi.core.navigation.VoiceGuide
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
import kotlin.math.abs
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
    /** A faster route around a jam, or a clearly faster or shorter one found on the way, offered to the driver. */
    val reroute: RerouteOffer? = null,
    /** The route of [reroute], drawn on the map while it is offered. */
    val rerouteLine: List<GeoPoint> = emptyList(),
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

    /** The driver's own pace on this trip, for the arrival time; a new route keeps it. */
    private val pace = DrivingPace()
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
    private var pendingQuestion: PassedQuestion? = null

    /** The next stop, offered to skip: the driver went past it without stopping and the route turns back to it. */
    private var skipOffer: Place? = null

    /** The nearest the driver came to the next stop, in metres; reset when that stop changes. */
    private var closestToStop = Double.MAX_VALUE
    private var closestStop: Place? = null
    private var lastReportId: String? = null

    /** The route of [LiveNavigationState.reroute]; it starts [OfferedRoute.startAlong] metres along the current one. */
    private data class OfferedRoute(val route: Route, val startAlong: Double)

    private var alternative: OfferedRoute? = null
    private var lastAdviceCheck = 0L

    /** Better routes on the stretch ahead, waiting for the place where they leave the route. */
    private val alternativesAhead = AlternativesAhead()

    /** When to look for them again; the first time a while into the trip, the route was only just planned. */
    private var nextAlternativeCheck = System.currentTimeMillis() + ALTERNATIVE_INTERVAL_MS

    /** When the traffic layer around the car was last loaded: it stays while a new route is followed. */
    private var lastTrafficArea = 0L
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
        val e = NavigationEngine(route, pace = pace)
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
        e.inJam = { at -> ahead.traffic.jams.any { at in it.startAlongMeters..it.endAlongMeters } }
        ahead.pointAt = e::pointAlong
        ahead.line = route.points
        ahead.signsAt = { e.speedProfile?.signsAt(it) ?: true }
        ahead.mainMotorwayAt = { e.speedProfile?.mainMotorwayAt(it) ?: false }
        refreshRoad(route)
        _state.update { it.copy(route = route, reroute = null, rerouteLine = emptyList()) }
        alternative = null
        alternativesAhead.clear()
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

    /**
     * What lies along the route while driving: reports and the matrix signs just ahead every minute (a camera or a
     * red cross matters now), the rest of the live traffic every [TRAFFIC_REFRESH_MS]. Without a server: nothing.
     */
    private fun refreshRoad(route: Route) {
        roadJob?.cancel()
        ahead.reports = emptyList()
        ahead.traffic = TrafficAlong()
        includedTraffic = null
        roadJob =
            scope.launch {
                var nextTraffic = 0L
                while (true) {
                    if (reports.available) {
                        try {
                            ahead.reports = reports.along(route)
                        } catch (_: ServiceException) {
                            // Keep the last known reports.
                        }
                    }
                    lastPoint?.let { trafficArea(it) }
                    // After a failed request again in a minute: the last known traffic stays until then.
                    if (System.currentTimeMillis() < nextTraffic) {
                        refreshSigns(route)
                    } else if (refreshTraffic(route)) {
                        nextTraffic = System.currentTimeMillis() + TRAFFIC_REFRESH_MS
                    }
                    adviseReroute(route)
                    findAlternatives(route)
                    delay(ROAD_REFRESH_MS)
                }
            }
    }

    /** Loads the live traffic along [route]; false when that failed. */
    private suspend fun refreshTraffic(route: Route): Boolean {
        if (!trafficFeed.available) return true
        val traffic =
            try {
                trafficFeed.along(route)
            } catch (_: ServiceException) {
                return false
            }
        if (includedTraffic == null) {
            includedTraffic =
                TrafficAlong(jams = if (route.liveTraffic) traffic.jams.filter { it.routed } else emptyList())
        }
        ahead.traffic = traffic
        return true
    }

    /** The matrix signs on the next [SIGNS_AHEAD_M], between two looks at all the traffic. */
    private suspend fun refreshSigns(route: Route) {
        if (!trafficFeed.available) return
        val from = _state.value.update?.distanceAlongMeters ?: return
        val to = from + SIGNS_AHEAD_M
        val line = route.points.between(from, to)
        if (line.size < 2) return
        try {
            ahead.traffic = ahead.traffic.withSigns(trafficFeed.signs(line), from, to)
        } catch (_: ServiceException) {
            // Keep the last known signs; an older server does not have this question.
        }
    }

    /** A warning tone or spoken warning; with the sound off nothing at all, the warning in view stays. */
    private fun sound(alert: Alert) {
        if (current.value.soundMode != SoundMode.OFF) speaker.alert(alert)
    }

    private suspend fun trafficArea(p: GeoPoint) {
        val now = System.currentTimeMillis()
        if (!trafficFeed.available || now - lastTrafficArea < TRAFFIC_REFRESH_MS) return
        lastTrafficArea = now
        try {
            val geo = trafficFeed.area(p.lon - AREA_LON, p.lat - AREA_LAT, p.lon + AREA_LON, p.lat + AREA_LAT)
            _state.update { it.copy(trafficGeoJson = geo) }
            val closures = trafficFeed.closures(p.lon - AREA_LON, p.lat - AREA_LAT, p.lon + AREA_LON, p.lat + AREA_LAT)
            _state.update { it.copy(closures = closures) }
        } catch (_: ServiceException) {
            // Keep the last ones, and try again in a minute.
            lastTrafficArea = 0L
        }
    }

    /** Planned time left from [along] metres (slow streets at the end count as slow), as in the arrival time. */
    private fun remainingSeconds(route: Route, along: Double): Double =
        engine?.plannedSecondsFrom(along)
            ?: (route.durationSeconds * (1 - along / route.lengthMeters.coerceAtLeast(1.0)))

    /**
     * With a real delay ahead, a route around it as soon as the jam appears (or grows), while there are still exits
     * before it: the router's alternatives plus a route that avoids the jams, each with its own live delay.
     * Offered at once, and only when it really helps (see [AlternativeAdvice]).
     */
    private suspend fun adviseReroute(route: Route) {
        val from = lastPoint ?: return
        val along = _state.value.update?.distanceAlongMeters ?: return
        val delay = extraDelay(along)
        val now = System.currentTimeMillis()
        val grown = delay >= lastAdviceDelay + DELAY_GROWTH_S
        if (delay < MIN_DELAY_FOR_ADVICE_S) {
            lastAdviceDelay = 0
            return
        }
        if (_state.value.reroute != null || (now - lastAdviceCheck < ALTERNATIVE_INTERVAL_MS && !grown)) return
        val destination = trip.destination ?: return
        lastAdviceCheck = now
        lastAdviceDelay = delay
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
        val pick = worthwhile(route, along, candidates).firstOrNull() ?: return
        offer(
            OfferedRoute(pick.route, along),
            pick.savedSeconds,
            pick.savedMeters,
            "File op je route (+${(delay + 30) / 60} min)",
        )
    }

    /**
     * Which of [candidates], routes from [along] metres on this route to the destination, really help. The live
     * delay is only looked up for routes that could win without it: a delay never makes one better.
     */
    private suspend fun worthwhile(
        route: Route,
        along: Double,
        candidates: List<Route>,
    ): List<AlternativeAdvice.Pick<Route>> {
        val seconds = (remainingSeconds(route, along) + extraDelay(along)).roundToInt()
        val meters = route.lengthMeters - along
        val options =
            candidates.map { alt ->
                val off = AlternativeAdvice.offShare(alt.points, route.points)
                // The route being driven, planned again: its delay is the one already known.
                val known =
                    if (off < AlternativeAdvice.SAME_ROUTE_SHARE) {
                        ahead.traffic.delayAhead(along, skipRouted = alt.liveTraffic)
                    } else {
                        0
                    }
                AlternativeAdvice.Option(alt, (alt.durationSeconds + known).roundToInt(), alt.lengthMeters, off)
            }
        val promising = AlternativeAdvice.useful(seconds, meters, options).map { it.route }
        val timed =
            options.mapNotNull { o ->
                when {
                    o.offRouteShare < AlternativeAdvice.SAME_ROUTE_SHARE -> o
                    promising.none { it === o.route } -> null
                    !trafficFeed.available -> o
                    else ->
                        try {
                            val delay = trafficFeed.along(o.route).delayAhead(0.0, skipRouted = o.route.liveTraffic)
                            o.copy(seconds = o.seconds + delay)
                        } catch (_: ServiceException) {
                            null
                        }
                }
            }
        return AlternativeAdvice.useful(seconds, meters, timed)
    }

    /**
     * Every [ALTERNATIVE_INTERVAL_MS]: the better routes the driver will come past until the next look. Planned from
     * here and from places further on (up to the next stop), so also those that only leave the route later on.
     * [offerAlternative] offers each one shortly before its junction.
     */
    private suspend fun findAlternatives(route: Route) {
        val now = System.currentTimeMillis()
        val along = _state.value.update?.distanceAlongMeters ?: return
        val e = engine ?: return
        val left = route.lengthMeters - along
        if (now < nextAlternativeCheck || left < ALTERNATIVE_MIN_LEFT_M) return
        val destination = trip.destination ?: return
        nextAlternativeCheck = now + ALTERNATIVE_INTERVAL_MS
        val options = tripOptions()
        val metersPerSecond = left / remainingSeconds(route, along).coerceAtLeast(1.0)
        val nextStop =
            e
                .upcoming(
                    along,
                ).firstOrNull { it.maneuver.maneuver == Maneuver.WAYPOINT }
                ?.let { along + it.distanceMeters }
                ?: route.lengthMeters
        val starts =
            listOf(along) +
                ALTERNATIVE_LOOK_AHEAD_S
                    .map { clearOfTurns(e, along, along + it * metersPerSecond) }
                    .filter { it < nextStop && route.lengthMeters - it > ALTERNATIVE_MIN_LEFT_M }
        val found = mutableListOf<AlternativesAhead.Ahead>()
        for (start in starts) {
            val from = e.pointAlong(start)
            val heading = from.bearingTo(e.pointAlong(start + HEADING_OVER_M))
            val candidates =
                try {
                    router.routes(from, destination, options, heading, alternates = 2)
                } catch (_: ServiceException) {
                    // No connection or a busy server: keep what there is and try again soon, not every minute.
                    nextAlternativeCheck = now + ALTERNATIVE_RETRY_MS
                    break
                }
            worthwhile(route, start, candidates).forEach { pick ->
                val split = AlternativeAdvice.splitMeters(pick.route.points, route.points) ?: return@forEach
                // Planned from another road than ours (a parallel one): it does not join up with this route.
                if (pick.route.points
                        .first()
                        .distanceTo(from) > JOIN_WITHIN_M
                ) {
                    return@forEach
                }
                found +=
                    AlternativesAhead.Ahead(
                        route = route.part(along).joined(start - along, pick.route),
                        startAlong = along,
                        splitAlong = start + split,
                        splitPoint = e.pointAlong(start + split),
                        savedSeconds = pick.savedSeconds,
                        savedMeters = pick.savedMeters,
                    )
            }
        }
        if (found.isNotEmpty() || nextAlternativeCheck == now + ALTERNATIVE_INTERVAL_MS) alternativesAhead.found(found)
    }

    /** [target], or a bit further on when a turn is close by: a route planned from the middle of a junction is odd. */
    private fun clearOfTurns(e: NavigationEngine, along: Double, target: Double): Double =
        e
            .upcoming(along)
            .map { along + it.distanceMeters }
            .fold(target) { at, turn -> if (abs(turn - at) < TURN_CLEARANCE_M) turn + TURN_CLEARANCE_M else at }

    /** Offers the next alternative once its junction comes up, unless a turn or another question asks attention. */
    private fun offerAlternative(update: NavigationUpdate) {
        if (alternativesAhead.pending.isEmpty() || _state.value.reroute != null) return
        val next = alternativesAhead.due(update.distanceAlongMeters, update.speedMps) ?: return
        if (update.distanceToManeuverMeters < QUIET_BEFORE_TURN_M) return
        alternativesAhead.offered(next)
        val faster = next.savedSeconds >= AlternativeAdvice.MIN_SAVED_SECONDS
        offer(
            OfferedRoute(next.route, next.startAlong),
            next.savedSeconds,
            next.savedMeters,
            if (faster) "Snellere route gevonden" else "Kortere route, even snel",
        )
    }

    private fun offer(option: OfferedRoute, savedSeconds: Int, savedMeters: Int, reason: String) {
        val current = engine?.route ?: return
        val currentRoads = current.maneuvers.map { it.road }.toSet()
        val via =
            option.route.maneuvers
                .map { it.road }
                .firstOrNull { it.isNotBlank() && it !in currentRoads } ?: "een andere route"
        alternative = option
        val offer =
            RerouteOffer(
                (savedSeconds / 60.0).roundToInt().coerceAtLeast(0),
                reason,
                via,
                savedMeters = savedMeters.coerceAtLeast(0),
            )
        _state.update { it.copy(reroute = offer, rerouteLine = option.route.points) }
        // No answer: the advice goes away, the driver stays on the route.
        scope.launch {
            delay(ADVICE_TIMEOUT_MS)
            if (_state.value.reroute === offer) dismissReroute()
        }
    }

    fun acceptReroute() {
        val alt = alternative ?: return
        // It was planned a while back: from where the car is now.
        val driven = (_state.value.update?.distanceAlongMeters ?: alt.startAlong) - alt.startAlong
        val route = alt.route.part(driven.coerceAtLeast(0.0))
        trip.route = route
        follow(route)
        toast(ToastMessage("Andere route gekozen"))
    }

    fun dismissReroute() {
        alternative = null
        lastAdviceCheck = System.currentTimeMillis()
        _state.update { it.copy(reroute = null, rerouteLine = emptyList()) }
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
            ).forEach(::sound)
        alerts.finished?.let { toast(ToastMessage(HazardAlerts.sectionSummary(it))) }
        matrixAlerts.next(road.nextSign, u.state.speed.limitKmh)?.let(::sound)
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
        if (over && !wasOverLimit && s.speedWarningSound) sound(Alert(AlertSound.OVERSPEED))
        wasOverLimit = over
        foreground.show(notice(u, route))
        if (u.arrived) {
            arrive(route, u)
        } else if (u.offRoute) {
            reroute(fix.point, fix.bearing)
        } else {
            offerAlternative(u)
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
            // By plan, like the new route: the driver's own pace is no reason to call either one longer.
            _state.value.update?.distanceAlongMeters?.let { along ->
                engine?.route?.let { ((remainingSeconds(it, along) + extraDelay(along)) / 60).roundToInt() }
            }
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
            _state.update { it.copy(toast = ToastMessage("${q.label} nog aanwezig?", "Staat er nog", "Weg")) }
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
                        "${word.capitalized()} niet meer nodig: de actieradius is genoeg",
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
                        "Je actieradius is te klein voor deze rit. ${word.capitalized()} inplannen?",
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
                    ToastMessage("${e.stopWord.capitalized()} plannen lukt niet: ${ex.message}"),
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
                    "${e.stopWord.capitalized()} verplaatst: $first"
                } else {
                    "${e.stopWord.capitalized()} ingepland: $first"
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

    private fun answer(q: PassedQuestion, stillThere: Boolean) {
        pendingQuestion = null
        toast(ToastMessage(if (stillThere) "Bedankt, melding bevestigd" else "Bedankt, we laten het anderen weten"))
        scope.launch {
            try {
                if (q.fromRoadAuthority) trafficFeed.vote(q.id, stillThere) else reports.confirm(q.id, stillThere)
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
                    VoiceGuide.action(it).capitalized()
                }
            } ?: route.destination.name
        val eta = u.state.eta
        return TripNotice(
            title = "${Format.distance(u.state.instruction.distanceMeters)} · $action",
            text = "${route.destination.name} · ${Format.minutes(
                eta.remainingMinutes,
            )} · aankomst ${eta.arrivalTime}",
            iconKey = u.state.instruction.maneuver.iconKey,
            distance = Format.distance(u.state.instruction.distanceMeters),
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
        const val TRAFFIC_REFRESH_MS = 5 * 60_000L

        /** Far more than a car drives between two looks. */
        const val SIGNS_AHEAD_M = 10_000.0
        const val QUIET_BEFORE_TURN_M = 500.0
        const val AREA_LAT = 0.25
        const val AREA_LON = 0.4
        const val MIN_DELAY_FOR_ADVICE_S = 180

        /** A jam that grows by this much is looked at again at once. */
        const val DELAY_GROWTH_S = 120
        const val MIN_JAM_DELAY_S = 60

        /** Jams closer than this are not routed around: the car is already in or at them. */
        const val AVOID_FROM_M = 1_000.0

        /** Better routes are worked out this often, while at least [ALTERNATIVE_MIN_LEFT_M] is left. */
        const val ALTERNATIVE_INTERVAL_MS = 10 * 60_000L
        const val ALTERNATIVE_RETRY_MS = 2 * 60_000L
        const val ALTERNATIVE_MIN_LEFT_M = 5_000.0

        /** Planned from here, and from where the car will be after this many seconds. */
        val ALTERNATIVE_LOOK_AHEAD_S = listOf(5 * 60, 10 * 60)
        const val TURN_CLEARANCE_M = 400.0
        const val HEADING_OVER_M = 30.0
        const val JOIN_WITHIN_M = 30.0
        const val ADVICE_TIMEOUT_MS = 20_000L
    }
}

/** Range is checked a minute after the start, then every five minutes. */
internal const val ENERGY_FIRST_CHECK_MS = 60_000L

internal const val ENERGY_CHECK_MS = 5 * 60_000L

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
internal const val MISSED_STOP_NEAR_M = 400.0

/** ...once the driver is this much further from it again. */
internal const val MISSED_STOP_AWAY_M = 300.0
