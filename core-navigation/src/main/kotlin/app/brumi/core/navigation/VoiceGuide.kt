package app.brumi.core.navigation

import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Lane
import app.brumi.core.model.LaneDirection
import app.brumi.core.model.Maneuver
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import app.brumi.core.model.RouteManeuver
import app.brumi.core.model.StreetSide
import app.brumi.core.model.VoiceDetail
import app.brumi.core.model.capitalized
import kotlin.math.max

/**
 * Decides when to speak and what to say, in Dutch. Off the motorway the moments follow the speed, so a prompt
 * comes when it helps: "now" a few seconds before the turn, a prompt about 12 seconds before it (150 m at 50 km/h,
 * 250 m at 80 km/h) and, only at 65 km/h or more, an early one about 30 seconds before (700 m at 80 km/h). In town
 * there is no "over 900 meter" for a turn that is a minute away. On the motorway: at 5 km (only after a long
 * stretch without any), 2 km, 1 km and 300 m, which is the last. Prompts that were overtaken are skipped; a maneuver that
 * follows soon after the previous one is first announced at its real distance.
 * Every distance is said in fifties or hundreds, and a prompt starts just before its mark, so the distance heard is
 * the distance left.
 * Pure Kotlin: the app hands the text to the platform text-to-speech.
 */
class VoiceGuide(
    private val route: Route,
    /** How much each prompt says; may change during the trip. */
    var detail: VoiceDetail = VoiceDetail.NORMAL,
) {
    private var maneuver = -1
    private var stage = Stage.NONE
    private var started = false
    private var arrived = false

    /** A maneuver already announced as "en daarna ..." only gets its final "now" prompt. */
    private var chained = -1

    private enum class Stage { NONE, FAR, EARLY, MID, NEAR, NOW }

    /** Returns the sentence to speak for this update, or null when nothing new has to be said. */
    fun next(update: NavigationUpdate): String? {
        // Also with "alleen meldingen" the guide keeps track, so switching back mid-trip picks up where it is.
        val sentence = prompt(update)
        return sentence.takeIf { detail != VoiceDetail.ALERTS || update.arrived }
    }

    private fun prompt(update: NavigationUpdate): String? {
        if (update.arrived) {
            if (arrived) return null
            arrived = true
            val side = route.maneuvers.lastOrNull()?.side
            route.parking?.let { return parked(it) }
            if (detail == VoiceDetail.SHORT) {
                return "Je hebt je bestemming bereikt." + (side?.let { " Je bestemming ligt ${sideWord(it)}." } ?: "")
            }
            // "Je bent gearriveerd bij Domplein 4. Je bestemming bevindt zich aan de linkerkant."
            val where =
                listOf(route.destination.name, route.destination.detail)
                    .firstOrNull { it.isNotBlank() }
                    ?.let { " bij $it" } ?: ""
            return "Je bent gearriveerd$where." + (side?.let { " Je bestemming bevindt zich ${sideWord(it)}." } ?: "")
        }
        val index = update.maneuverIndex
        val m = route.maneuvers.getOrNull(index) ?: return null
        if (index != maneuver) {
            maneuver = index
            stage = if (index == chained) Stage.NEAR else Stage.NONE
        }
        val d = update.distanceToManeuverMeters
        val wanted = stageFor(m, index, d, update.speedMps)
        if (!started) {
            // First prompt: always say what comes next, with the distance unless it is right here.
            started = true
            // The opening prompt replaces an early one that would follow right after it; on the motorway the
            // 5 km one still follows.
            stage =
                if (wanted != Stage.NONE) {
                    wanted
                } else if (motorway(m, index) || d > earlyMeters(update.speedMps) * OPENING_SHARE) {
                    Stage.NONE
                } else {
                    Stage.EARLY
                }
            return "Volg de route. " +
                say(m, index, d, stage, update.state.lanes, mark(m, index, stage, update.speedMps))
        }
        if (wanted <= stage) return null
        stage = wanted
        return say(m, index, d, wanted, update.state.lanes, mark(m, index, wanted, update.speedMps))
    }

    private fun stageFor(
        m: RouteManeuver,
        index: Int,
        d: Double,
        speedMps: Double,
    ): Stage {
        // A prompt starts a little before its mark, so "300 meter" is heard where it is 300 metres.
        val lead = max(speedMps, 0.0) * LEAD_SECONDS
        if (motorway(m, index)) {
            return when {
                d <= NEAR_MOTORWAY + lead -> Stage.NEAR
                d <= MID_MOTORWAY + lead && d > NEAR_MOTORWAY * GAP -> Stage.MID
                d <= EARLY_MOTORWAY + lead && d > MID_MOTORWAY * GAP -> Stage.EARLY
                d <= FAR_MOTORWAY + lead && d > EARLY_MOTORWAY * GAP -> Stage.FAR
                else -> Stage.NONE
            }
        }
        val now = max(NOW_MIN_METERS, speedMps * NOW_SECONDS)
        val near = roundDistance(nearMeters(speedMps))
        val early = earlyMeters(speedMps).takeIf { it > 0 }?.let(::roundDistance) ?: 0.0
        return when {
            d <= now -> Stage.NOW
            d <= near + lead -> Stage.NEAR
            d <= early + lead && d > near * 2 -> Stage.EARLY
            else -> Stage.NONE
        }
    }

    /** Distance of the prompt before the turn off the motorway, from the speed. */
    private fun nearMeters(speedMps: Double): Double {
        // Standing at a light or just setting off still counts as town speed.
        val v = max(speedMps, TOWN_MPS)
        return (v * NEAR_SECONDS).coerceIn(NEAR_MIN_METERS, NEAR_MAX_METERS)
    }

    /** The round distance a prompt at [stage] is given at, as [stageFor] times it; null for "now". */
    private fun mark(
        m: RouteManeuver,
        index: Int,
        stage: Stage,
        speedMps: Double,
    ): Double? =
        if (motorway(m, index)) {
            when (stage) {
                Stage.FAR -> FAR_MOTORWAY
                Stage.EARLY -> EARLY_MOTORWAY
                Stage.MID -> MID_MOTORWAY
                Stage.NEAR -> NEAR_MOTORWAY
                else -> null
            }
        } else {
            when (stage) {
                Stage.NEAR -> roundDistance(nearMeters(speedMps))
                Stage.EARLY -> earlyMeters(speedMps).takeIf { it > 0 }?.let(::roundDistance)
                else -> null
            }
        }

    /** Distance of the early prompt off the motorway; 0 in town, where there is none. */
    private fun earlyMeters(speedMps: Double): Double {
        val v = max(speedMps, TOWN_MPS)
        return if (v >= EARLY_FROM_MPS) (v * EARLY_SECONDS).coerceIn(EARLY_MIN_METERS, EARLY_MAX_METERS) else 0.0
    }

    /** Driving on the motorway towards [m], or taking an exit: the motorway distances apply. */
    private fun motorway(
        m: RouteManeuver,
        index: Int,
    ): Boolean =
        m.maneuver == Maneuver.EXIT_LEFT ||
            m.maneuver == Maneuver.EXIT_RIGHT ||
            route.maneuvers.getOrNull(index - 1)?.onMotorway == true

    private fun say(
        m: RouteManeuver,
        index: Int,
        d: Double,
        stage: Stage,
        lanes: List<Lane> = emptyList(),
        mark: Double? = null,
    ): String {
        // A prompt at its mark says that round distance ("over 1 kilometer", not "990 meter"); one that comes
        // late, after a turn close before it, says the real distance in fifties or hundreds.
        val spoken = mark?.takeIf { d >= it * MARK_SHARE } ?: roundDistance(d)
        val withDistance = stage != Stage.NOW
        val main = phrase(m, spoken, withDistance)
        val after = route.maneuvers.getOrNull(index + 1)
        val chain =
            stage >= Stage.NEAR &&
                after != null &&
                m.maneuver != Maneuver.ARRIVE &&
                m.lengthMeters <= CHAIN_METERS
        if (chain) chained = index + 1
        if (chain) {
            return if (detail ==
                VoiceDetail.SHORT
            ) {
                "$main, daarna ${shortAction(after)}."
            } else {
                "$main, en daarna ${action(after)}."
            }
        }
        if (detail != VoiceDetail.FULL || !withDistance || m.maneuver == Maneuver.ARRIVE) return "$main."
        // Uitgebreid: the lanes to take and what follows after the turn.
        val lane = lanePhrase(lanes)?.let { ", $it" } ?: ""
        val then =
            when {
                after == null -> ""
                after.maneuver == Maneuver.ARRIVE -> " Daarna nog ${distance(m.lengthMeters)} tot je bestemming."
                else -> " Daarna na ${distance(m.lengthMeters)} ${shortAction(after)}."
            }
        return "$main$lane.$then"
    }

    private fun phrase(
        m: RouteManeuver,
        d: Double,
        withDistance: Boolean,
    ): String {
        val stop = m.maneuver == Maneuver.ARRIVE || m.maneuver == Maneuver.WAYPOINT
        if (detail == VoiceDetail.SHORT && !stop) {
            val short = shortAction(m)
            val text =
                when {
                    withDistance -> "Over ${distance(d)} $short"
                    // A turn is already an order on its own ("rechts afslaan"); an exit needs the "now".
                    m.maneuver == Maneuver.ROUNDABOUT || m.maneuver in SELF_EVIDENT -> short
                    else -> "Nu $short"
                }
            return text.capitalized()
        }
        val prefix = if (withDistance) "Over ${distance(d)}, " else ""
        val action = if (detail == VoiceDetail.FULL) fullAction(m) else action(m)
        val text =
            when {
                m.maneuver == Maneuver.ARRIVE && !withDistance && route.parking != null ->
                    "je nadert de parkeerplaats" + (m.side?.let { ", ${sideWord(it)}" } ?: "")
                m.maneuver == Maneuver.ARRIVE && !withDistance ->
                    "je nadert je bestemming" + (m.side?.let { ", ${sideWord(it)}" } ?: "")
                withDistance -> action
                else -> nowPhrase(action)
            }
        return (prefix + text).capitalized()
    }

    /** "Je bent bij parkeerplaats Markt Zuid. Jumbo ligt op 70 meter lopen." */
    private fun parked(parking: Place): String {
        val walk = distance(parking.point.distanceTo(route.destination.point))
        val name = route.destination.name.ifBlank { "Je bestemming" }
        return "Je bent bij parkeerplaats ${parking.name}. $name ligt op $walk lopen."
    }

    /** "Sla rechtsaf" becomes "Sla nu rechtsaf". */
    private fun nowPhrase(text: String): String {
        val space = text.indexOf(' ')
        return if (space > 0) text.substring(0, space) + " nu" + text.substring(space) else text
    }

    companion object {
        /** Where the destination lies: "aan de linkerkant". */
        internal fun sideWord(side: StreetSide): String =
            when (side) {
                StreetSide.LEFT -> "aan de linkerkant"
                StreetSide.RIGHT -> "aan de rechterkant"
            }

        /**
         * Sample prompts for the settings screen, made by the guide itself: a right turn with lanes, then a
         * roundabout, so the driver hears the difference between the levels before choosing one.
         */
        fun examples(detail: VoiceDetail): List<String> {
            if (detail == VoiceDetail.ALERTS) {
                // Said by the hazard alerts, which speak with every level.
                return listOf(
                    "Let op: werkzaamheden over 500 meter.",
                    "Let op: file over 1,2 kilometer.",
                    "Flitser, maximum snelheid 80 kilometer per uur.",
                )
            }
            val turn =
                RouteManeuver(Maneuver.RIGHT, 0, "Domstraat", towards = "Centrum", lengthMeters = 1_200.0)
            val roundabout =
                RouteManeuver(Maneuver.ROUNDABOUT, 1, "Stationsweg", roundaboutExit = 2, lengthMeters = 400.0)
            val arrive = RouteManeuver(Maneuver.ARRIVE, 2, "")
            val sample =
                Route(
                    points = emptyList(),
                    maneuvers = listOf(turn, roundabout, arrive),
                    lengthMeters = 1_600.0,
                    durationSeconds = 0.0,
                    destination = Place("", "", GeoPoint(0.0, 0.0)),
                )
            val guide = VoiceGuide(sample, detail)
            val lanes =
                listOf(
                    Lane(listOf(LaneDirection.THROUGH), recommended = false),
                    Lane(listOf(LaneDirection.RIGHT), recommended = true),
                )
            return listOf(
                guide.say(turn, 0, 190.0, Stage.NEAR, lanes),
                guide.say(turn, 0, 30.0, Stage.NOW),
                guide.say(roundabout, 1, 200.0, Stage.NEAR),
            )
        }

        /**
         * A spoken distance: fifties below 500 m ("over 150 meter"), hundreds below 1 km, then as [distance] says it.
         */
        internal fun roundDistance(d: Double): Double =
            when {
                d < 500 -> max(50.0, Math.round(d / 50) * 50.0)
                d < 1_000 -> Math.round(d / 100) * 100.0
                else -> d
            }

        /** How long before its mark a prompt starts: the words before the distance take about this long. */
        const val LEAD_SECONDS = 1.5

        const val NOW_SECONDS = 6.0
        const val NOW_MIN_METERS = 40.0

        /** Off the motorway: the prompt before the turn, in seconds of driving, within these distances. */
        const val NEAR_SECONDS = 12.0
        const val NEAR_MIN_METERS = 120.0
        const val NEAR_MAX_METERS = 300.0

        /** The early prompt only from this speed (65 km/h): outside town, where a turn comes up fast. */
        const val EARLY_FROM_MPS = 65 / 3.6
        const val EARLY_SECONDS = 30.0
        const val EARLY_MIN_METERS = 500.0
        const val EARLY_MAX_METERS = 1_000.0

        /** An opening prompt this much further away than the early mark leaves the early prompt to follow. */
        const val OPENING_SHARE = 1.5

        /** The lowest speed the moments are worked out for (50 km/h). */
        const val TOWN_MPS = 50 / 3.6
        const val NEAR_MOTORWAY = 300.0
        const val MID_MOTORWAY = 1_000.0
        const val EARLY_MOTORWAY = 2_000.0
        const val FAR_MOTORWAY = 5_000.0

        /** A motorway prompt only when the next one is still well away ([GAP] times its distance). */
        const val GAP = 1.3

        /** Within this share of a motorway mark, the prompt says the mark itself. */
        const val MARK_SHARE = 0.9
        const val CHAIN_METERS = 150.0

        /** The action in words; [withNames] false leaves out road and direction (for short list titles). */
        fun action(
            m: RouteManeuver,
            withNames: Boolean = true,
        ): String {
            val road = m.road.takeIf { withNames && it.isNotBlank() && !it.startsWith("Afrit") }
            val towards = m.towards?.takeIf { withNames && it.isNotBlank() }
            val onto = road?.let { " naar $it" } ?: ""
            if (m.entersMotorway) return motorwayEntry(m.maneuver, road, towards)
            return when (m.maneuver) {
                Maneuver.STRAIGHT -> "ga rechtdoor" + (road?.let { " op $it" } ?: "")
                Maneuver.SLIGHT_LEFT -> "houd links aan" + (towards?.let { " richting $it" } ?: onto)
                Maneuver.SLIGHT_RIGHT -> "houd rechts aan" + (towards?.let { " richting $it" } ?: onto)
                Maneuver.LEFT -> "sla linksaf$onto"
                Maneuver.RIGHT -> "sla rechtsaf$onto"
                Maneuver.SHARP_LEFT -> "sla scherp linksaf"
                Maneuver.SHARP_RIGHT -> "sla scherp rechtsaf"
                Maneuver.U_TURN -> "keer om"
                Maneuver.EXIT_LEFT, Maneuver.EXIT_RIGHT ->
                    "neem afrit" + (m.exitNumber?.let { " $it" } ?: "") + (towards?.let { " richting $it" } ?: "")
                Maneuver.ROUNDABOUT ->
                    m.roundaboutExit?.let { "neem op de rotonde de ${ordinal(it)} afslag$onto" }
                        ?: "ga de rotonde op$onto"
                Maneuver.ARRIVE -> "bereik je je bestemming"
                Maneuver.WAYPOINT -> "bereik je je tussenstop"
            }
        }

        /** Short actions that need no "now" in front: they are an order on their own. */
        private val SELF_EVIDENT =
            setOf(
                Maneuver.STRAIGHT,
                Maneuver.SLIGHT_LEFT,
                Maneuver.SLIGHT_RIGHT,
                Maneuver.LEFT,
                Maneuver.RIGHT,
                Maneuver.SHARP_LEFT,
                Maneuver.SHARP_RIGHT,
                Maneuver.U_TURN,
            )

        /** The bare action, for "kort" and for what follows: "rechts afslaan", "rotonde, tweede afslag", "afrit 12". */
        fun shortAction(m: RouteManeuver): String {
            if (m.entersMotorway) {
                return m.road.takeIf { it.isNotBlank() && !it.startsWith("Afrit") }?.let { "de $it op" }
                    ?: "de oprit op"
            }
            return when (m.maneuver) {
                Maneuver.STRAIGHT -> "rechtdoor"
                Maneuver.SLIGHT_LEFT -> "links aanhouden"
                Maneuver.SLIGHT_RIGHT -> "rechts aanhouden"
                Maneuver.LEFT -> "links afslaan"
                Maneuver.RIGHT -> "rechts afslaan"
                Maneuver.SHARP_LEFT -> "scherp links afslaan"
                Maneuver.SHARP_RIGHT -> "scherp rechts afslaan"
                Maneuver.U_TURN -> "omkeren"
                Maneuver.EXIT_LEFT -> m.exitNumber?.let { "afrit $it" } ?: "afrit links"
                Maneuver.EXIT_RIGHT -> m.exitNumber?.let { "afrit $it" } ?: "afrit rechts"
                Maneuver.ROUNDABOUT -> m.roundaboutExit?.let { "rotonde, ${ordinal(it)} afslag" } ?: "de rotonde op"
                Maneuver.ARRIVE -> "bereik je je bestemming"
                Maneuver.WAYPOINT -> "bereik je je tussenstop"
            }
        }

        /** The action with the signposted direction also for turns and roundabouts ("uitgebreid"). */
        private fun fullAction(m: RouteManeuver): String {
            val base = action(m)
            val towards = m.towards?.takeIf { it.isNotBlank() } ?: return base
            return if (base.contains("richting")) base else "$base, richting $towards"
        }

        /** "houd de rechterrijstrook aan", "houd de linker twee rijstroken aan"; null when it is not one side. */
        internal fun lanePhrase(lanes: List<Lane>): String? {
            val picked = lanes.indices.filter { lanes[it].recommended }
            if (picked.isEmpty() || picked.size == lanes.size) return null
            val count = listOf("", "", "twee", "drie", "vier").getOrNull(picked.size) ?: return null
            val side =
                when {
                    picked.first() == 0 && picked.last() == picked.size - 1 -> "linker"
                    picked.last() == lanes.lastIndex && picked.first() == lanes.size - picked.size -> "rechter"
                    else -> return null
                }
            return if (picked.size == 1) "houd de ${side}rijstrook aan" else "houd de $side $count rijstroken aan"
        }

        /** "sla rechtsaf de A28 richting Assen / Groningen op", or "neem de oprit rechts" without a road. */
        private fun motorwayEntry(
            maneuver: Maneuver,
            road: String?,
            towards: String?,
        ): String {
            val toward = towards?.let { " richting $it" } ?: ""
            val side =
                when (maneuver) {
                    Maneuver.LEFT, Maneuver.SLIGHT_LEFT, Maneuver.SHARP_LEFT -> "links"
                    Maneuver.RIGHT, Maneuver.SLIGHT_RIGHT, Maneuver.SHARP_RIGHT -> "rechts"
                    else -> null
                }
            return when {
                road == null -> "neem de oprit" + (side?.let { " $it" } ?: "") + toward
                side == null -> "rijd de $road$toward op"
                else -> "sla ${side}af de $road$toward op"
            }
        }

        private fun ordinal(n: Int) =
            listOf("eerste", "tweede", "derde", "vierde", "vijfde", "zesde").getOrElse(n - 1) { "${n}e" }

        /** Spoken distance: "300 meter", "1 kilometer", "1,5 kilometer". */
        fun distance(m: Double): String {
            val r = NavigationEngine.roundDistance(m)
            return when {
                r < 1_000 -> "${max(r, 10)} meter"
                r % 1_000 == 0 -> "${r / 1_000} kilometer"
                else -> "${r / 1_000},${(r / 100) % 10} kilometer"
            }
        }
    }
}
