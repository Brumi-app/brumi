package app.brumi.core.navigation

import app.brumi.core.model.Format
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Hazard
import app.brumi.core.model.JamStretch
import app.brumi.core.model.MIN_STRETCH_METERS
import app.brumi.core.model.MapMark
import app.brumi.core.model.MatrixAspect
import app.brumi.core.model.MatrixBoardInfo
import app.brumi.core.model.ReportType
import app.brumi.core.model.RoadReport
import app.brumi.core.model.RouteReport
import app.brumi.core.model.SectionCheck
import app.brumi.core.model.TrafficAlong
import app.brumi.core.model.capitalized
import app.brumi.core.model.stretchAlong
import app.brumi.core.model.untilLabel
import kotlin.math.roundToInt

/** A matrix sign ahead: [key] tells signs apart, [limitKmh] is what it shows (null: no speed). */
data class NextSign(val key: String, val limitKmh: Int?)

/** Something just passed that may be gone by now: a driver's report, or an incident from the road authority. */
data class PassedQuestion(
    val id: String,
    val label: String,
    val fromRoadAuthority: Boolean = false,
)

/** What the screen shows about the road ahead at one moment. */
data class AheadState(
    val hazard: Hazard? = null,
    /** Identifies [hazard], to announce each one only once. */
    val hazardId: String? = null,
    val matrixBoard: MatrixBoardInfo? = null,
    /**
     * The binding limit on the last matrix sign we drove under (the Dutch dynamic limit), or null when that sign
     * shows none: then the road's own limit holds.
     */
    val signedLimitKmh: Int? = null,
    /** The next matrix sign ahead with the limit it shows (lowest over the lanes), for the warning tone. */
    val nextSign: NextSign? = null,
    val sectionCheck: SectionCheck? = null,
    /** A report or incident we just passed: ask whether it is still there. */
    val question: PassedQuestion? = null,
    val delayMinutes: Int = 0,
    /** Reports, incidents and gantries a little ahead, to draw on the map where they are. */
    val marks: List<MapMark> = emptyList(),
)

/**
 * Decides which reports, incidents, matrix signs and delays are relevant at the current position on the route.
 * This is behaviour, so it lives here and not in a theme; themes only draw the result.
 */
class RoadAhead(
    /** True where speed cameras and police may not be shown (Germany, StVO § 23 lid 1c). */
    private val enforcementRestricted: (GeoPoint) -> Boolean,
) {
    var reports: List<RouteReport> = emptyList()
    var traffic: TrafficAlong = TrafficAlong()

    /** Where a distance along the route is on the map (set with the route); jams are drawn there. */
    var pointAt: (Double) -> GeoPoint? = { null }

    /** The route's line (set with the route): roadworks and closures are drawn along it from start to end. */
    var line: List<GeoPoint> = emptyList()

    /**
     * Whether matrix signs can hang above the route at a distance along it (set with the route). On an ordinary
     * street they belong to the motorway beside it.
     */
    var signsAt: (Double) -> Boolean = { true }

    /** Whether the route is on the main carriageway of a motorway at a distance along it (set with the route). */
    var mainMotorwayAt: (Double) -> Boolean = { false }

    /** Reports placed by this device (no question about those) and reports already answered. */
    val own = mutableSetOf<String>()
    val answered = mutableSetOf<String>()

    /** Where and when we entered the current average speed section. */
    private var section: Triple<String, Long, Double>? = null

    /**
     * A red light camera beside a motorway that goes on: it stands at the lights of a ramp or a crossing road. Where
     * the motorway ends at traffic lights the camera does count.
     */
    private fun besideMotorway(r: RouteReport): Boolean =
        r.report.type == ReportType.SPEED_CAMERA &&
            r.report.subtype?.startsWith("rood licht", ignoreCase = true) == true &&
            mainMotorwayAt(r.alongMeters) &&
            mainMotorwayAt(r.alongMeters + MOTORWAY_GOES_ON)

    fun at(
        alongMeters: Double,
        onMotorway: Boolean,
        askConfirmation: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
    ): AheadState {
        val reach = if (onMotorway) MOTORWAY_REACH else TOWN_REACH
        val visibleReports =
            reports
                .filterNot { it.report.type.isEnforcement && enforcementRestricted(it.report.point) }
                .filterNot(::besideMotorway)

        val inside =
            visibleReports.firstOrNull { r ->
                val end = r.endAlongMeters
                r.report.type == ReportType.AVERAGE_SPEED_CHECK && end != null && alongMeters in r.alongMeters..end
            }
        val check =
            inside?.let { r ->
                val entry =
                    section?.takeIf { it.first == r.report.id }
                        ?: Triple(r.report.id, nowMillis, alongMeters).also { section = it }
                val seconds = (nowMillis - entry.second) / 1000.0
                val average =
                    if (seconds >=
                        MIN_AVERAGE_SECONDS
                    ) {
                        ((alongMeters - entry.third) / seconds * 3.6).roundToInt()
                    } else {
                        null
                    }
                val end = r.endAlongMeters ?: alongMeters
                SectionCheck(
                    lengthMeters = (end - r.alongMeters).roundToInt(),
                    limitKmh = r.report.limitKmh,
                    averageKmh = average,
                    remainingMeters = (end - alongMeters).roundToInt(),
                )
            }
        if (inside == null) section = null

        val reportAhead =
            visibleReports
                .filter { it.alongMeters - alongMeters in 0.0..reach }
                .minByOrNull { it.alongMeters }
                ?.let { r ->
                    Triple(
                        r.alongMeters,
                        r.report.id,
                        Hazard(
                            r.report.type,
                            label(r.report),
                            (r.alongMeters - alongMeters).toInt(),
                            subtype = r.report.subtype,
                            limitKmh = r.report.limitKmh,
                        ),
                    )
                }
        val eventAhead =
            traffic.events
                .filter { it.alongMeters - alongMeters in 0.0..reach }
                .minByOrNull { it.alongMeters }
                ?.let { e ->
                    Triple(e.alongMeters, e.id, Hazard(e.type, e.description, (e.alongMeters - alongMeters).toInt()))
                }
        // The start of a jam on the route, with how long it holds you up.
        val jamsAhead =
            traffic.jams.filter {
                it.startAlongMeters >= alongMeters - MARK_BEHIND &&
                    it.delaySeconds >= MIN_JAM_DELAY_S
            }
        val jamAhead =
            jamsAhead
                .firstOrNull { it.startAlongMeters - alongMeters in 0.0..reach }
                ?.let { j -> Triple(j.startAlongMeters, jamId(j), jamHazard(j, alongMeters)) }
        val nearest = listOfNotNull(reportAhead, eventAhead, jamAhead).minByOrNull { it.first }

        val portals = traffic.portals.filter { signsAt(it.alongMeters) }
        // In view, and for the limit and the tone, only once on a road that has them: still on a street in town, the
        // signs of the motorway further on say nothing yet about the road here.
        val here = if (signsAt(alongMeters)) portals else emptyList()
        val portal =
            here
                .filter { it.alongMeters - alongMeters in -PORTAL_PASSED..PORTAL_REACH }
                .minByOrNull { it.alongMeters }
        val board = portal?.let { MatrixBoardInfo(it.aspects, advice(it.aspects)) }
        val signed =
            here
                .filter { alongMeters - it.alongMeters in 0.0..SIGN_VALID }
                .maxByOrNull { it.alongMeters }
                ?.let { signedLimit(it.aspects) }

        val question =
            if (!askConfirmation) {
                null
            } else {
                val passed = QUESTION_FROM..QUESTION_TO
                val fromDrivers =
                    visibleReports
                        .filter { alongMeters - it.alongMeters in passed && it.report.fromDriver }
                        .map { PassedQuestion(it.report.id, it.report.type.label) }
                val incidents =
                    traffic.events
                        .filter { alongMeters - it.alongMeters in passed && it.votable }
                        .map { PassedQuestion(it.id, it.description, fromRoadAuthority = true) }
                (fromDrivers + incidents).firstOrNull { it.id !in own && it.id !in answered }
            }

        val ahead = { at: Double, reachMeters: Double -> at - alongMeters in -MARK_BEHIND..reachMeters }
        val marks =
            visibleReports
                .filter { ahead(it.alongMeters, MARK_REACH) }
                .map { r ->
                    MapMark.Report(
                        r.report.point,
                        Hazard(
                            r.report.type,
                            mapLabel(r),
                            (r.alongMeters - alongMeters).coerceAtLeast(0.0).toInt(),
                        ),
                        focus = r.report.id == nearest?.second,
                    )
                } +
                traffic.events
                    .filter { ahead(it.alongMeters, MARK_REACH) }
                    .flatMap { e ->
                        listOfNotNull(
                            MapMark.Report(
                                e.point,
                                Hazard(
                                    e.type,
                                    eventLabel(e.type, e.description, e.lengthMeters),
                                    (e.alongMeters - alongMeters).coerceAtLeast(0.0).toInt(),
                                    until = untilLabel(e.until),
                                ),
                                focus = e.id == nearest?.second,
                            ),
                            e.takeIf { it.type in STRETCH_TYPES }?.let {
                                stretchAlong(line, it.alongMeters, it.lengthMeters, it.type)
                            },
                        )
                    } +
                sectionMarks(visibleReports, alongMeters) +
                jamsAhead
                    .filter { ahead(it.startAlongMeters, MARK_REACH) }
                    .mapNotNull { j ->
                        pointAt(j.startAlongMeters)?.let { p ->
                            MapMark.Report(p, jamHazard(j, alongMeters), focus = jamId(j) == nearest?.second)
                        }
                    } +
                portals
                    .filter { ahead(it.alongMeters, PORTAL_REACH) }
                    .sortedBy { it.alongMeters }
                    .take(MAX_GANTRIES)
                    .map { MapMark.Gantry(it.point, MatrixBoardInfo(it.aspects, null)) }

        return AheadState(
            marks = marks,
            hazard = nearest?.third,
            hazardId = nearest?.second,
            matrixBoard = board,
            signedLimitKmh = signed,
            nextSign =
                here
                    .filter { it.alongMeters - alongMeters in 0.0..PORTAL_REACH }
                    .minByOrNull { it.alongMeters }
                    ?.let { p ->
                        NextSign(
                            "${p.point.lat},${p.point.lon}",
                            p.aspects.filterIsInstance<MatrixAspect.SpeedLimit>().minOfOrNull { it.kmh },
                        )
                    },
            sectionCheck = check,
            question = question,
            delayMinutes = (traffic.delayAhead(alongMeters) + 30) / 60,
        )
    }

    /**
     * An average speed check whose start is near or passed and whose end is still ahead: the section as a line along
     * the road, and a callout "Einde trajectcontrole" where it ends, so the driver sees how far it runs.
     */
    private fun sectionMarks(
        visible: List<RouteReport>,
        alongMeters: Double,
    ): List<MapMark> =
        visible
            .filter { it.report.type == ReportType.AVERAGE_SPEED_CHECK }
            .mapNotNull { r -> r.endAlongMeters?.let { end -> r to end } }
            .filter { (r, end) -> end - alongMeters >= -MARK_BEHIND && r.alongMeters - alongMeters <= MARK_REACH }
            .flatMap { (r, end) ->
                listOfNotNull(
                    stretchAlong(line, r.alongMeters, end - r.alongMeters, ReportType.AVERAGE_SPEED_CHECK),
                    (pointAt(end) ?: r.report.end)?.let { p ->
                        MapMark.Report(
                            p,
                            Hazard(
                                ReportType.AVERAGE_SPEED_CHECK,
                                SECTION_END,
                                (end - alongMeters).coerceAtLeast(0.0).toInt(),
                            ),
                        )
                    },
                )
            }

    companion object {
        /** The callout where an average speed check ends. */
        const val SECTION_END = "Einde trajectcontrole"

        const val MOTORWAY_REACH = 2_000.0
        const val TOWN_REACH = 800.0
        const val MOTORWAY_GOES_ON = 300.0
        const val PORTAL_REACH = 1_200.0
        const val PORTAL_PASSED = 20.0
        const val QUESTION_FROM = 40.0
        const val QUESTION_TO = 300.0
        const val MIN_AVERAGE_SECONDS = 5.0
        const val MARK_REACH = 3_000.0
        const val MARK_BEHIND = 50.0
        const val MAX_GANTRIES = 2

        /** Shorter holdups get no mark of their own; the arrival time still counts them. */
        const val MIN_JAM_DELAY_S = 60

        /** A queue grows at its tail; its head stays put, so that names it. */
        private fun jamId(j: JamStretch) = "jam-${(j.endAlongMeters / 2_000).toInt()}"

        private fun jamHazard(
            j: JamStretch,
            alongMeters: Double,
        ) = Hazard(
            ReportType.TRAFFIC_JAM,
            "Vertraging +${(j.delaySeconds + 30) / 60} min",
            (j.startAlongMeters - alongMeters).coerceAtLeast(0.0).toInt(),
        )

        /** How far a matrix sign's limit holds when no next sign follows. */
        const val SIGN_VALID = 2_500.0

        /** The limit a gantry sets: the lowest binding (red-ringed) speed over the lanes, or null without one. */
        fun signedLimit(aspects: List<MatrixAspect>): Int? =
            aspects.filterIsInstance<MatrixAspect.SpeedLimit>().filter { it.redRing }.minOfOrNull { it.kmh }

        /** Roadworks and closures are drawn over their whole length on the map. */
        val STRETCH_TYPES = setOf(ReportType.ROADWORK, ReportType.ROAD_CLOSED)

        /** An incident's line on the map, with its length for roadworks and closures: "Werkzaamheden · 2,3 km". */
        fun eventLabel(
            type: ReportType,
            description: String,
            lengthMeters: Double,
        ): String =
            if (type in STRETCH_TYPES && lengthMeters >= MIN_STRETCH_METERS) {
                "$description · ${Format.distance(lengthMeters.roundToInt())}"
            } else {
                description
            }

        /** A report's callout on the map; an average speed check with its length: "Trajectcontrole · 4,2 km". */
        fun mapLabel(r: RouteReport): String {
            val end = r.endAlongMeters
            return if (r.report.type == ReportType.AVERAGE_SPEED_CHECK && end != null && end > r.alongMeters) {
                "${label(r.report)} · ${Format.distance((end - r.alongMeters).roundToInt())}"
            } else {
                label(r.report)
            }
        }

        fun label(r: RoadReport): String = r.subtype?.let { "${r.type.fullName} · $it" } ?: r.type.fullName

        /** A short line under the matrix board: which lanes are closed, and the limit. */
        fun advice(aspects: List<MatrixAspect>): String? {
            val limit = aspects.filterIsInstance<MatrixAspect.SpeedLimit>().minOfOrNull { it.kmh }
            return listOfNotNull(closedLanes(aspects), limit?.let { "max $it" }).joinToString(" · ").ifEmpty { null }
        }

        /**
         * "Linkerrijstrook gesloten": the lanes with a cross or, on the gantries before those, the lanes with an arrow
         * that sends traffic away.
         */
        private fun closedLanes(aspects: List<MatrixAspect>): String? {
            fun lanes(vararg shown: MatrixAspect) = aspects.indices.filter { aspects[it] in shown }
            val closed =
                lanes(MatrixAspect.LaneClosed)
                    .ifEmpty { lanes(MatrixAspect.MoveLeft, MatrixAspect.MoveRight) }
                    .ifEmpty { return null }
            val count = closed.size
            val side =
                when {
                    count == aspects.size -> null
                    closed == aspects.indices.take(count) -> "Linker"
                    closed == aspects.indices.toList().takeLast(count) -> "Rechter"
                    else -> null
                }
            val lane = if (count == 1) "rijstrook" else "rijstroken"
            return (side?.plus(lane) ?: lane.capitalized()) + " gesloten"
        }
    }
}
