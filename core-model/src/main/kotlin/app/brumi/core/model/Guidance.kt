package app.brumi.core.model

/** Manoeuvre shown in instruction cards. Drawn by the theme's icon set. */
enum class Maneuver(val iconKey: String) {
    STRAIGHT("straight"),
    SLIGHT_LEFT("slight_left"),
    SLIGHT_RIGHT("slight_right"),
    LEFT("left"),
    RIGHT("right"),
    SHARP_LEFT("sharp_left"),
    SHARP_RIGHT("sharp_right"),
    U_TURN("u_turn"),
    EXIT_LEFT("exit_left"),
    EXIT_RIGHT("exit_right"),
    ROUNDABOUT("roundabout"),
    ARRIVE("arrive"),

    /** Reaching a stop on the way. */
    WAYPOINT("flag"),
}

/** One instruction for the instruction banner. [thenManeuver] and [thenRoad] describe the action after it. */
data class Instruction(
    val maneuver: Maneuver,
    val distanceMeters: Int,
    val road: String,
    val towards: String? = null,
    val thenManeuver: Maneuver? = null,
    val thenRoad: String? = null,
    /** How far the action after it is beyond this one (with [thenManeuver]). */
    val thenDistanceMeters: Int? = null,
    val exitNumber: String? = null,
    /** On a roundabout: which exit to take (1 = the first). */
    val roundaboutExit: Int? = null,
) {
    /** The same for every distance to the same maneuver; changes when the next maneuver comes up. */
    val maneuverKey: Any get() = listOf(maneuver, road, towards, exitNumber, roundaboutExit)
}

/** Direction a lane allows, as in OSM `turn:lanes`. */
enum class LaneDirection(val iconKey: String) {
    LEFT("lane_left"),
    SLIGHT_LEFT("lane_slight_left"),
    THROUGH("lane_through"),
    SLIGHT_RIGHT("lane_slight_right"),
    RIGHT("lane_right"),
    ;

    /** This direction as a branch off the shared stem of a lane with more directions. */
    val branchKey: String get() = "lane_branch_" + name.lowercase()
}

data class Lane(val directions: List<LaneDirection>, val recommended: Boolean) {
    /**
     * The icons that draw this lane, one over the other. One direction is its own arrow; more directions are one
     * arrow with a shared stem and a branch per direction, as painted on the road, when the icon set has them
     * ([available]). Whole arrows laid over each other would cross.
     */
    fun iconKeys(available: (String) -> Boolean): List<String> =
        if (directions.size > 1 && available(LANE_STEM)) {
            listOf(LANE_STEM) + directions.map { it.branchKey }
        } else {
            directions.map { it.iconKey }
        }

    companion object {
        const val LANE_STEM = "lane_branch_stem"
    }
}

/**
 * The lane layout at one point on the route. Not every one is a [junction]: the map also repeats the lanes of the
 * junction ahead on the road towards it, where there is only one way on.
 */
data class LanePoint(val point: GeoPoint, val lanes: List<Lane>, val junction: Boolean = true)

data class EtaInfo(
    val remainingMinutes: Int,
    val remainingMeters: Int,
    val arrivalTime: String,
    val delayMinutes: Int = 0,
)

/** Speed shown bottom-left: the legal limit and the measured speed. */
data class SpeedInfo(val limitKmh: Int?, val currentKmh: Int, val marginKmh: Int = 2) {
    val isOverLimit: Boolean get() = limitKmh != null && currentKmh > limitKmh + marginKmh

    /** 0 up to the limit, 1 past the limit plus margin; in between one step for every km/h over the limit. */
    val overShare: Float
        get() {
            val over = currentKmh - (limitKmh ?: return 0f)
            return when {
                over <= 0 -> 0f
                over > marginKmh -> 1f
                else -> over.toFloat() / (marginKmh + 1)
            }
        }
}

/** One aspect on a matrix sign above a lane. */
sealed interface MatrixAspect {
    data object Blank : MatrixAspect

    data object LaneClosed : MatrixAspect

    data object MoveLeft : MatrixAspect

    data object MoveRight : MatrixAspect

    data object EndOfRestrictions : MatrixAspect

    /** [redRing]: a binding limit; without the ring it is only advice. */
    data class SpeedLimit(val kmh: Int, val flashing: Boolean = false, val redRing: Boolean = true) : MatrixAspect
}

/** Driving through an average speed check: shown as a bar for as long as the section lasts. */
data class SectionCheck(
    val lengthMeters: Int,
    val limitKmh: Int?,
    /** Average so far; null in the first seconds. */
    val averageKmh: Int?,
    val remainingMeters: Int,
) {
    val progress: Float get() =
        if (lengthMeters <=
            0
        ) {
            1f
        } else {
            (1f - remainingMeters.toFloat() / lengthMeters).coerceIn(0f, 1f)
        }
    val tooFast: Boolean get() = averageKmh != null && limitKmh != null && averageKmh > limitKmh
}

data class MatrixBoardInfo(val aspects: List<MatrixAspect>, val advice: String?)

data class RerouteOffer(
    val savedMinutes: Int,
    val reason: String,
    val viaRoad: String,
    /** How much shorter the other route is, in metres; 0 when it is about as long. */
    val savedMeters: Int = 0,
) {
    /** "4 min sneller via N33", "6 km korter via N33" or both, for the card and the car. */
    val headline: String
        get() {
            val km = (savedMeters + 500) / 1_000
            val gains =
                listOfNotNull(
                    "$savedMinutes min sneller".takeIf { savedMinutes > 0 },
                    "$km km korter".takeIf { km > 0 },
                ).ifEmpty { listOf("Andere route") }
            return gains.joinToString(", ") + " via $viaRoad"
        }
}

/** A situation ahead on the map: shown as a tooltip pointing at the road. */
data class Hazard(
    val type: ReportType,
    val label: String,
    val distanceMeters: Int,
    /** For example "Vast", "Rood licht en snelheid". */
    val subtype: String? = null,
    /** Cameras and sections: the enforced limit. */
    val limitKmh: Int? = null,
    /** Closures and roadworks: until when, as "tot vr 18:00". */
    val until: String? = null,
)

/** Something drawn on the map at its own place: a report or incident, or a gantry of matrix signs. */
sealed interface MapMark {
    val point: GeoPoint

    /** [focus]: the nearest one ahead, which gets the tooltip. */
    data class Report(
        override val point: GeoPoint,
        val hazard: Hazard,
        val focus: Boolean = false,
        /** Not on the route but in the area (closures, roadworks): only from a regional zoom level on. */
        val ambient: Boolean = false,
        /** The closure or roadworks it shows, for its details on a tap. */
        val closure: RoadClosure? = null,
    ) : MapMark

    data class Gantry(override val point: GeoPoint, val board: MatrixBoardInfo) : MapMark

    /** Where the trip starts, a stop on the way ([number] in driving order) or where it ends: a pin. */
    data class Pin(
        override val point: GeoPoint,
        val kind: PinKind,
        val name: String,
        val number: Int? = null,
    ) : MapMark

    /** Where the speed limit changes ahead: a small sign, no text. */
    data class LimitChange(override val point: GeoPoint, val limitKmh: Int) : MapMark

    /** A charging location or fuel station; shown from a city zoom level on. */
    data class Place(override val point: GeoPoint, val place: MapPlace) : MapMark

    /** Where roadworks or a closure of [type] run along the road, from start to end; drawn as a line, not a marker. */
    data class Stretch(val points: List<GeoPoint>, val type: ReportType) : MapMark {
        override val point: GeoPoint get() = points.first()
    }
}

enum class PinKind { START, STOP, DESTINATION }

/**
 * The pins of a trip: its start (when given), its stops numbered in driving order, and its destination. Stops that
 * are not the driver's own (planned charging or fuel stops) are left to their own marks.
 */
fun tripPins(start: GeoPoint?, stops: List<Place>, destination: Place?): List<MapMark.Pin> =
    listOfNotNull(start?.let { MapMark.Pin(it, PinKind.START, "Vertrek") }) +
        stops.mapIndexed { i, s -> MapMark.Pin(s.point, PinKind.STOP, s.name, i + 1) } +
        listOfNotNull(destination?.let { MapMark.Pin(it.point, PinKind.DESTINATION, it.name) })

/** Shorter than this, a stretch is only its marker: a line of a few metres says nothing. */
const val MIN_STRETCH_METERS = 50.0

/**
 * The stretch of a [type] event from [fromMeters] along [line] for [lengthMeters], or null when it is too short to
 * draw.
 */
fun stretchAlong(
    line: List<GeoPoint>,
    fromMeters: Double,
    lengthMeters: Double,
    type: ReportType,
): MapMark.Stretch? {
    if (lengthMeters < MIN_STRETCH_METERS) return null
    val points = line.between(fromMeters, fromMeters + lengthMeters)
    return if (points.size >= 2) MapMark.Stretch(points, type) else null
}

/**
 * A short message at the bottom of the screen. [undoLabel] is its main action ("Ongedaan maken",
 * "Staat er nog"); [secondaryLabel] an optional second one ("Weg").
 */
data class ToastMessage(val text: String, val undoLabel: String? = null, val secondaryLabel: String? = null)

/** A closure or roadworks in the area as a callout on the map. */
fun RoadClosure.toMark(now: Long = System.currentTimeMillis()): MapMark.Report =
    MapMark.Report(point, Hazard(type, description, 0, until = untilLabel(until, now)), ambient = true, closure = this)

/**
 * The lanes of the junction ahead, for the map: the stretch of road to draw them on (along the route, ending just
 * past the junction), the lanes from left to right, the lane the route line follows, and how far away the
 * junction still is (negative once passed: the lanes stay on the map until they are out of sight).
 */
data class LaneGuide(
    val points: List<GeoPoint>,
    val lanes: List<Lane>,
    /** Index in [lanes] of the lane the route line runs in: one of the recommended ones. */
    val follow: Int,
    val distanceMeters: Double,
    val onMotorway: Boolean,
    /** How far [points] run on past the junction: there the lanes narrow back into the route line. */
    val afterMeters: Double = 0.0,
    /**
     * How far away the neighbouring junction with lanes is, when two follow each other closely: the one just passed
     * (negative), or the next one while this one is still in view. The map stays close in from one to the other.
     */
    val otherMeters: Double? = null,
) {
    companion object {
        /**
         * After the junction the lanes stay on the map for this far (town, motorway): by then they are behind the
         * screen and the map has zoomed back out (the same distances as the zoom in before the junction).
         */
        const val KEEP_PAST_TOWN_M = 150.0
        const val KEEP_PAST_MOTORWAY_M = 350.0

        /** A lane as wide as a Dutch or German motorway lane, in metres. */
        const val LANE_WIDTH_M = 3.5

        /**
         * Which recommended lane the route line follows: for a turn or exit to the right the rightmost, to the left
         * the leftmost, otherwise the middle one.
         */
        fun followLane(lanes: List<Lane>, maneuver: Maneuver): Int {
            val picks = lanes.indices.filter { lanes[it].recommended }
            if (picks.isEmpty()) return lanes.size / 2
            return when (maneuver) {
                Maneuver.RIGHT, Maneuver.SHARP_RIGHT, Maneuver.SLIGHT_RIGHT, Maneuver.EXIT_RIGHT -> picks.last()
                Maneuver.LEFT, Maneuver.SHARP_LEFT, Maneuver.SLIGHT_LEFT, Maneuver.EXIT_LEFT, Maneuver.U_TURN ->
                    picks
                        .first()
                else -> picks[picks.size / 2]
            }
        }
    }
}
