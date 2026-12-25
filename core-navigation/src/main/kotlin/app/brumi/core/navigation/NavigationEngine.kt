package app.brumi.core.navigation

import app.brumi.core.model.EtaInfo
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Instruction
import app.brumi.core.model.Lane
import app.brumi.core.model.LaneDirection
import app.brumi.core.model.LaneGuide
import app.brumi.core.model.LanePoint
import app.brumi.core.model.Maneuver
import app.brumi.core.model.MapMark
import app.brumi.core.model.Route
import app.brumi.core.model.RouteManeuver
import app.brumi.core.model.SpeedInfo
import app.brumi.core.model.SpeedProfile
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** A position from GPS or the simulator. */
data class LocationFix(
    val point: GeoPoint,
    val speedMps: Double,
    val bearing: Double? = null,
    /** Estimated horizontal accuracy (68%), when the provider gives one. */
    val accuracyMeters: Double? = null,
    /** Monotonic time of the fix in milliseconds, when known; used to put fixes from several providers in order. */
    val timeMillis: Long? = null,
)

/** Result of one engine step. [snapped] and [bearing] are used to place the vehicle and camera. */
data class NavigationUpdate(
    val state: NavigationUiState,
    val snapped: GeoPoint,
    val bearing: Double,
    val offRoute: Boolean,
    val arrived: Boolean,
    val distanceAlongMeters: Double,
    /** Index in [Route.maneuvers] of the next maneuver, and the exact distance to it (for voice guidance). */
    val maneuverIndex: Int = 0,
    val distanceToManeuverMeters: Double = 0.0,
    val speedMps: Double = 0.0,
    /** The lanes to draw on the map at the junction ahead, while lane guidance shows; null otherwise. */
    val laneGuide: LaneGuide? = null,
)

data class UpcomingManeuver(
    val maneuver: RouteManeuver,
    val distanceMeters: Double,
)

/**
 * Follows a [Route]: places each fix on the route and works out the next instruction, the remaining
 * distance and time, and whether the driver has left the route or arrived.
 * Pure Kotlin so it is unit-tested and shared by the phone and Android Auto.
 */
class NavigationEngine(
    val route: Route,
    private val now: () -> LocalTime = { LocalTime.now() },
    /** The driver's own pace; kept over a new route within the trip. */
    private val pace: DrivingPace = DrivingPace(),
) {
    private val cumulative: DoubleArray =
        DoubleArray(route.points.size).also { c ->
            for (i in 1 until route.points.size) c[i] = c[i - 1] + route.points[i - 1].distanceTo(route.points[i])
        }
    private val total = cumulative.last()
    private var segment = 0
    private var lastAlong = 0.0
    private var offRouteCount = 0

    /**
     * Per maneuver whether the road after it is motorway. The routing server does not count the connecting roads of an
     * interchange as such; from one motorway to the next they are, or the map would switch to town and back halfway.
     */
    private val motorwayLegs: BooleanArray =
        BooleanArray(route.maneuvers.size) { route.maneuvers[it].onMotorway }.also { legs ->
            var i = 1
            while (i < legs.size) {
                val end = (i until legs.size).firstOrNull { legs[it] } ?: break
                val link = i until end
                val smooth = (i..end).all { route.maneuvers[it].maneuver in FLOWING }
                if (legs[i - 1] && smooth && link.sumOf { route.maneuvers[it].lengthMeters } <= LINK_MAX_METERS) {
                    link.forEach { legs[it] = true }
                }
                i = end + 1
            }
        }

    /** Speed limits along the route; arrives a moment after the route itself, until then no sign is shown. */
    @Volatile
    var speedProfile: SpeedProfile? = null

    /** The next change of the speed limit within [reach] metres, as a mark at its place on the route. */
    fun upcomingLimit(along: Double, reach: Double = LIMIT_SIGN_REACH): MapMark.LimitChange? {
        val (at, limit) = speedProfile?.nextChange(along, reach) ?: return null
        return MapMark.LimitChange(pointAlong(at), limit)
    }

    /** The point at [along] metres from the start of the route. */
    fun pointAlong(along: Double): GeoPoint {
        val meters = along.coerceAtMost(total)
        val i = cumulative.indexOfFirst { it >= meters }.let { if (it <= 0) return route.points[maxOf(it, 0)] else it }
        val a = route.points[i - 1]
        val b = route.points[i]
        val span = cumulative[i] - cumulative[i - 1]
        val f = if (span > 0) (meters - cumulative[i - 1]) / span else 0.0
        return GeoPoint(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
    }

    /** Extra travel time from jams still ahead (live traffic); added to the arrival time. */
    var delayAhead: (alongMeters: Double) -> Int = { 0 }

    /** Whether a queue from the live traffic lies here: its delay is counted already, not once more as the driver's pace. */
    var inJam: (alongMeters: Double) -> Boolean = { false }

    /** The last fix on the route: its time and place, to see how long a stretch took. */
    private var lastTimed: Pair<Long, Double>? = null
    private var standingSeconds = 0.0

    /** Compares the stretch since the last fix with its planned time. The simulator gives no times: nothing learnt. */
    private fun learnPace(
        fix: LocationFix,
        along: Double,
    ) {
        val time = fix.timeMillis
        val before = lastTimed
        lastTimed = if (time != null && offRouteCount == 0) time to along else null
        if (time == null || before == null || offRouteCount > 0) return
        val seconds = (time - before.first) / 1_000.0
        val meters = along - before.second
        // A tunnel, a jump along the route or a fix just behind the last one says nothing about the pace.
        if (seconds <= 0 || seconds > PACE_MAX_GAP_S || meters < -PACE_JITTER_M) return
        if (meters > seconds * PACE_MAX_MPS) return
        // Traffic lights are part of the journey; filling up or a break is not.
        standingSeconds = if (fix.speedMps < PACE_STANDING_MPS) standingSeconds + seconds else 0.0
        if (standingSeconds > PACE_MAX_STOP_S || inJam(along)) return
        val leg = route.maneuvers.indexOfLast { it.shapeIndex <= segment }
        val planned = (plannedSecondsFrom(before.second) - plannedSecondsFrom(along)).coerceAtLeast(0.0)
        pace.drove(planned, seconds, motorwayLegs.getOrElse(leg) { false })
    }

    /** Lane layouts placed on the route (distance along it); also arrive a moment after the route. */
    @Volatile
    private var laneSpots: List<Pair<Double, List<Lane>>> = emptyList()

    fun setLanes(points: List<LanePoint>) {
        val placed =
            points
                .mapNotNull { lp ->
                    var best: Snap? = null
                    for (i in 0 until route.points.lastIndex) {
                        val s = project(lp.point, i)
                        if (best == null || s.offsetMeters < best.offsetMeters) best = s
                    }
                    best?.takeIf { it.offsetMeters < LANE_SNAP_METERS }?.let { it.along to lp }
                }.sortedBy { it.first }
        // Lanes repeated on the way to a junction belong to that junction: only there they are drawn, not three times
        // in a row further along the road.
        laneSpots =
            placed
                .filterIndexed { i, (at, lp) ->
                    lp.junction ||
                        placed.drop(i + 1).none { (next, other) ->
                            other.junction && next - at <= LANE_REPEAT_METERS && choice(other.lanes)
                        }
                }.map { (at, lp) -> at to lp.lanes }
    }

    private fun choice(lanes: List<Lane>) =
        lanes.size >= 2 && lanes.any { it.recommended } && lanes.any { !it.recommended }

    /**
     * Lanes to show, only when there is a choice to make. First the next maneuver: from [LANES_TOWN_METERS]
     * (motorway [LANES_MOTORWAY_METERS]) before it, using the junction just before the maneuver point, but only
     * once no other junction with a lane choice lies in between (until then, that junction's lanes). Otherwise,
     * off the motorway, the next junction you cross straight on (a crossing with turn lanes at traffic lights)
     * from [LANES_THROUGH_METERS] before it. Junctions already passed never count.
     */
    private fun lanesFor(
        next: RouteManeuver,
        toNext: Double,
        maneuverAlong: Double,
        along: Double,
        motorway: Boolean,
    ): Pair<Double, List<Lane>>? {
        val ahead = laneSpots.filter { it.first >= along - LANE_PASSED_METERS }
        val turning = next.maneuver != Maneuver.STRAIGHT && next.maneuver != Maneuver.ARRIVE
        val window = (maneuverAlong - LANE_BEFORE_METERS)..(maneuverAlong + LANE_AFTER_METERS)
        if (turning && toNext <= if (motorway) LANES_MOTORWAY_METERS else LANES_TOWN_METERS) {
            // Another junction with lanes comes first (at a cloverleaf, the exit for the other direction just
            // before yours): its lanes, so the driver gets past it; the maneuver's own lanes only after it. Shown
            // early, "keep right" for the second exit sends the driver off at the first.
            ahead
                .firstOrNull { (at, lanes) -> at < window.start && choice(lanes) }
                ?.let { return it }
            val spot =
                ahead
                    .filter { it.first in window }
                    .minByOrNull { kotlin.math.abs(it.first - maneuverAlong) }
            if (spot != null && choice(spot.second) && fits(next.maneuver, spot.second)) return spot
        }
        if (motorway) return null
        return ahead
            .firstOrNull { (at, lanes) ->
                at - along <= LANES_THROUGH_METERS &&
                    at < window.start &&
                    choice(lanes) &&
                    lanes.filter { it.recommended }.all { LaneDirection.THROUGH in it.directions }
            }
    }

    /** The junction whose lanes are on the map: kept there after it is passed, until it is out of sight. */
    private data class HeldLanes(val at: Double, val lanes: List<Lane>, val motorway: Boolean, val maneuver: Maneuver) {
        val keep get() = if (motorway) LaneGuide.KEEP_PAST_MOTORWAY_M else LaneGuide.KEEP_PAST_TOWN_M
    }

    private var heldLanes: HeldLanes? = null

    /** The junction before [heldLanes], when that one followed closely. */
    private var passedLanes: HeldLanes? = null

    /**
     * The lanes for the map. A fixed stretch of road, from well before the junction to just past it: it does not
     * shrink as the car drives over it, and after the junction it stays until it is far behind (out of sight, by
     * then the map has zoomed back out), so nothing vanishes under the car. When the next junction with lanes comes
     * before that, its lanes take over once it is nearer than the one passed.
     */
    private fun lanesOnMap(
        spot: Pair<Double, List<Lane>>?,
        along: Double,
        motorway: Boolean,
        next: Maneuver,
    ): LaneGuide? {
        val before = heldLanes
        var other: Double? = null
        // The same junction keeps the way it was first drawn (the motorway flag can flip at an exit).
        if (spot != null && before?.at != spot.first) {
            val past = before?.let { along - it.at }?.takeIf { it in 0.0..before.keep }
            if (past != null && past < spot.first - along) {
                other = spot.first - along
            } else {
                passedLanes = before.takeIf { past != null }
                heldLanes = HeldLanes(spot.first, spot.second, motorway, next)
            }
        }
        val held = heldLanes ?: return null
        if (spot == null && along > held.at + held.keep) {
            heldLanes = null
            passedLanes = null
            return null
        }
        passedLanes = passedLanes?.takeIf { along <= it.at + it.keep }
        return laneGuide(held, along, other ?: passedLanes?.let { it.at - along })
    }

    /** The lanes at [HeldLanes.at] metres along the route, drawn from before the junction until just past it. */
    private fun laneGuide(held: HeldLanes, along: Double, other: Double?): LaneGuide {
        val at = held.at
        val from = max(0.0, at - if (held.motorway) LANE_GUIDE_MOTORWAY_METERS else LANE_GUIDE_TOWN_METERS)
        val to = (at + LANE_GUIDE_AFTER_METERS).coerceAtMost(total)
        val inside =
            route.points.indices
                .filter { cumulative[it] > from && cumulative[it] < to }
                .map { route.points[it] }
        return LaneGuide(
            points = listOf(pointAlong(from)) + inside + pointAlong(to),
            lanes = held.lanes,
            follow = LaneGuide.followLane(held.lanes, held.maneuver),
            distanceMeters = at - along,
            onMotorway = held.motorway,
            afterMeters = to - at,
            otherMeters = other,
        )
    }

    /** The recommended lanes must point the way of the turn; data that disagrees is not shown. */
    private fun fits(maneuver: Maneuver, lanes: List<Lane>): Boolean {
        val left = setOf(LaneDirection.LEFT, LaneDirection.SLIGHT_LEFT)
        val right = setOf(LaneDirection.RIGHT, LaneDirection.SLIGHT_RIGHT)
        val side =
            when (maneuver) {
                Maneuver.LEFT, Maneuver.SHARP_LEFT, Maneuver.U_TURN -> left
                Maneuver.RIGHT, Maneuver.SHARP_RIGHT -> right
                else -> return true
            }
        return lanes.filter { it.recommended }.all { lane -> lane.directions.any { it in side } }
    }

    fun update(fix: LocationFix): NavigationUpdate {
        val snap = snap(fix)
        segment = snap.segment
        lastAlong = snap.along
        // An imprecise fix (a network position) can say nothing about being off the route: it neither counts nor resets.
        val imprecise = (fix.accuracyMeters ?: 0.0) > OFF_ROUTE_METERS
        offRouteCount =
            when {
                snap.offsetMeters <= OFF_ROUTE_METERS -> 0
                imprecise -> offRouteCount
                else -> offRouteCount + 1
            }
        val along = snap.along
        learnPace(fix, along)
        val remaining = max(0.0, total - along)

        val current = route.maneuvers.lastOrNull { it.shapeIndex <= segment }
        // Driving round a roundabout: its instruction ("neem de 2e afslag") stays until the exit is taken.
        val onRoundabout =
            current?.takeIf { it.maneuver == Maneuver.ROUNDABOUT && (it.exitShapeIndex ?: -1) > segment }
        val next = onRoundabout ?: route.maneuvers.firstOrNull { it.shapeIndex > segment } ?: route.maneuvers.last()
        val nextIndex = route.maneuvers.indexOf(next)
        val after = route.maneuvers.getOrNull(nextIndex + 1)
        // On the roundabout the distance counts down to its exit.
        val maneuverPoint = onRoundabout?.exitShapeIndex ?: next.shapeIndex
        val maneuverAlong = cumulative[maneuverPoint.coerceIn(0, cumulative.lastIndex)]
        val toNext = max(0.0, maneuverAlong - along)
        val showThen = after != null && next.maneuver != Maneuver.ARRIVE && next.lengthMeters <= THEN_WITHIN_METERS

        val motorway = current != null && motorwayLegs[route.maneuvers.indexOf(current)]
        val laneSpot = if (onRoundabout != null) null else lanesFor(next, toNext, maneuverAlong, along, motorway)
        val delaySeconds = delayAhead(along)
        val remainingSeconds = plannedSecondsFrom(along, atOwnPace = true) + delaySeconds
        val arrival = now().plusSeconds(remainingSeconds.toLong()).format(TIME)
        val state =
            NavigationUiState(
                destinationName = route.destination.name,
                instruction =
                    Instruction(
                        maneuver = next.maneuver,
                        distanceMeters = roundDistance(toNext),
                        road =
                            if (next.maneuver == Maneuver.ARRIVE) {
                                route.parking?.let { "Parkeren: ${it.name}" } ?: route.destination.name
                            } else {
                                next.road
                            },
                        towards = next.towards,
                        thenManeuver = if (showThen) after.maneuver else null,
                        thenRoad = if (showThen) after.road.ifBlank { null } else null,
                        thenDistanceMeters = if (showThen) roundDistance(next.lengthMeters) else null,
                        exitNumber = next.exitNumber,
                        roundaboutExit = next.roundaboutExit,
                    ),
                lanes = laneSpot?.second.orEmpty(),
                speed =
                    SpeedInfo(
                        limitKmh = speedProfile?.limitAt(along),
                        currentKmh = (fix.speedMps * 3.6).roundToInt(),
                    ),
                eta =
                    EtaInfo(
                        // Rounded up: still driving is never "0 min".
                        remainingMinutes = if (remaining < ARRIVED_METERS) 0 else ceil(remainingSeconds / 60).toInt(),
                        remainingMeters = remaining.roundToInt(),
                        arrivalTime = arrival,
                        delayMinutes = (delaySeconds + 30) / 60,
                    ),
                progress = if (total > 0) (along / total).toFloat() else 1f,
                onMotorway = motorway,
                currentRoad = current?.roadLabel,
            )
        val a = route.points[segment]
        val b = route.points[(segment + 1).coerceAtMost(route.points.lastIndex)]
        // Heading towards a point a little further along the route, so the map turns smoothly through bends
        // instead of in steps at every corner of the route line.
        val ahead = pointAlong(along + BEARING_LOOK_AHEAD_METERS)
        val bearing =
            when {
                offRouteCount >= OFF_ROUTE_FIXES -> fix.bearing ?: a.bearingTo(b)
                snap.point.distanceTo(ahead) >= 1.0 -> snap.point.bearingTo(ahead)
                a != b -> a.bearingTo(b)
                else -> fix.bearing ?: 0.0
            }
        return NavigationUpdate(
            state = state,
            // The vehicle stays on the route until it is really off it; a single stray fix no longer moves it aside.
            snapped = if (offRouteCount >= OFF_ROUTE_FIXES) fix.point else snap.point,
            bearing = bearing,
            offRoute = offRouteCount >= OFF_ROUTE_FIXES,
            arrived = remaining < ARRIVED_METERS || speedProfile?.parkingFromMeters?.let { along >= it } == true,
            distanceAlongMeters = along,
            maneuverIndex = nextIndex,
            distanceToManeuverMeters = toNext,
            laneGuide = lanesOnMap(laneSpot, along, motorway, next.maneuver),
            speedMps = fix.speedMps,
        )
    }

    /**
     * The planned time for the rest of the route from [along]: the stretches still ahead with their own expected
     * time, and the part of the current one still to drive. Slow streets near the end count as slow, instead of
     * at the average speed of the whole route (which put "0 min" on the screen for the last minutes in town).
     * Without times per stretch, the share of the route's time.
     */
    fun plannedSecondsFrom(
        along: Double,
        atOwnPace: Boolean = false,
    ): Double {
        val legs = route.maneuvers
        if (legs.none { it.durationSeconds > 0 }) {
            val factor = if (atOwnPace) pace.factor(onMotorway = false) else 1.0
            return if (total > 0) route.durationSeconds * factor * max(0.0, total - along) / total else 0.0
        }
        var seconds = 0.0
        legs.forEachIndexed { i, leg ->
            val start = cumulative[leg.shapeIndex.coerceIn(0, cumulative.lastIndex)]
            val end =
                legs.getOrNull(i + 1)?.let { cumulative[it.shapeIndex.coerceIn(0, cumulative.lastIndex)] } ?: total
            val length = end - start
            val planned = leg.durationSeconds * if (atOwnPace) pace.factor(motorwayLegs[i]) else 1.0
            when {
                along <= start -> seconds += planned
                along < end && length > 0 -> seconds += planned * (end - along) / length
            }
        }
        return seconds
    }

    /** The maneuvers still ahead with their distance, for the route overview. Plain "go straight" steps are left out. */
    fun upcoming(alongMeters: Double): List<UpcomingManeuver> =
        route.maneuvers
            .filter { it.maneuver != Maneuver.STRAIGHT }
            .map { UpcomingManeuver(it, cumulative[it.shapeIndex.coerceIn(0, cumulative.lastIndex)] - alongMeters) }
            .filter { it.distanceMeters > 0 || it.maneuver.maneuver == Maneuver.ARRIVE }

    private data class Snap(val segment: Int, val point: GeoPoint, val along: Double, val offsetMeters: Double)

    /**
     * Nearest point on the route, searched in a window ahead of the last known segment. Where the route comes back
     * along the same road (out to a roundabout to turn, and back), both stretches are equally near: then the one in
     * the driving direction and closest to the last position along the route wins, so the car does not jump to the
     * way back and seem to drive backwards.
     */
    private fun snap(fix: LocationFix): Snap {
        val p = fix.point
        val heading = fix.bearing?.takeIf { fix.speedMps >= HEADING_MIN_MPS }
        var best: Snap? = null
        var bestCost = Double.MAX_VALUE
        val from = (segment - 2).coerceAtLeast(0)
        val to = (segment + SEARCH_WINDOW).coerceAtMost(route.points.lastIndex - 1)
        for (i in from..max(from, to)) {
            val s = project(p, i)
            val against =
                heading != null &&
                    angleBetween(heading, route.points[i].bearingTo(route.points[i + 1])) > AGAINST_DEGREES
            val cost =
                s.offsetMeters +
                    (if (against) AGAINST_PENALTY_METERS else 0.0) +
                    max(0.0, s.along - lastAlong - JUMP_FREE_METERS) * JUMP_PENALTY
            if (cost < bestCost) {
                best = s
                bestCost = cost
            }
        }
        // Lost: search the whole route.
        if (best == null || best.offsetMeters > OFF_ROUTE_METERS * 4) {
            for (i in 0 until route.points.lastIndex) {
                val s = project(p, i)
                if (best == null || s.offsetMeters < best.offsetMeters) best = s
            }
        }
        return best ?: Snap(0, route.points.first(), 0.0, p.distanceTo(route.points.first()))
    }

    /** Projects [p] on segment [i] in a local flat approximation (accurate enough for road segments). */
    private fun project(p: GeoPoint, i: Int): Snap {
        val a = route.points[i]
        val b = route.points[i + 1]
        val t = p.fractionAlong(a, b)
        val point = a.lerp(b, t)
        return Snap(i, point, cumulative[i] + (cumulative[i + 1] - cumulative[i]) * t, p.distanceTo(point))
    }

    companion object {
        const val LIMIT_SIGN_REACH = 1_000.0

        /** How far ahead along the route the heading looks. */
        const val BEARING_LOOK_AHEAD_METERS = 30.0

        /** Fixes further apart than this say nothing about the pace. */
        private const val PACE_MAX_GAP_S = 15.0
        private const val PACE_JITTER_M = 5.0
        private const val PACE_MAX_MPS = 70.0
        private const val PACE_STANDING_MPS = 1.0

        /** Standing still longer than this is a break, no traffic light. */
        private const val PACE_MAX_STOP_S = 90.0

        const val OFF_ROUTE_METERS = 50.0
        const val OFF_ROUTE_FIXES = 3
        const val ARRIVED_METERS = 25.0
        const val THEN_WITHIN_METERS = 1_000.0
        const val LANES_TOWN_METERS = 400.0
        const val LANES_MOTORWAY_METERS = 1_500.0
        const val LANES_THROUGH_METERS = 250.0

        /** Lanes this far before a junction with lanes are those of that junction. */
        private const val LANE_REPEAT_METERS = 2_500.0

        /** The connecting roads of an interchange together are no longer than this. */
        private const val LINK_MAX_METERS = 5_000.0

        /** Maneuvers of an interchange; a turn at a crossing is none of these. */
        private val FLOWING =
            setOf(
                Maneuver.STRAIGHT,
                Maneuver.SLIGHT_LEFT,
                Maneuver.SLIGHT_RIGHT,
                Maneuver.EXIT_LEFT,
                Maneuver.EXIT_RIGHT,
            )
        private const val LANE_PASSED_METERS = 5.0
        private const val LANE_SNAP_METERS = 20.0
        private const val LANE_BEFORE_METERS = 120.0
        private const val LANE_AFTER_METERS = 15.0

        /** The lanes on the map start this far before the junction, and end this far past it. */
        private const val LANE_GUIDE_TOWN_METERS = 120.0
        private const val LANE_GUIDE_MOTORWAY_METERS = 300.0
        private const val LANE_GUIDE_AFTER_METERS = 25.0
        private const val SEARCH_WINDOW = 60

        /** Below this speed the GPS heading is too unreliable to choose between two stretches. */
        private const val HEADING_MIN_MPS = 2.0
        private const val AGAINST_DEGREES = 100.0
        private const val AGAINST_PENALTY_METERS = 40.0

        /** A jump ahead along the route beyond this costs extra, as if the car were further from that point. */
        private const val JUMP_FREE_METERS = 60.0
        private const val JUMP_PENALTY = 0.1

        private fun angleBetween(a: Double, b: Double): Double {
            val d = ((a - b) % 360 + 360) % 360
            return if (d > 180) 360 - d else d
        }

        private val TIME = DateTimeFormatter.ofPattern("HH:mm")

        /** Rounds like spoken guidance: 10 m steps below 1 km, 100 m steps above. */
        fun roundDistance(m: Double): Int =
            when {
                m < 1_000 -> ((m / 10).roundToInt() * 10)
                else -> ((m / 100).roundToInt() * 100)
            }
    }
}
