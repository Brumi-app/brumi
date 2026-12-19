package app.brumi.core.theme.slots

import app.brumi.core.model.Format
import app.brumi.core.model.Hazard
import app.brumi.core.model.Instruction
import app.brumi.core.model.Maneuver
import app.brumi.core.model.SectionCheck
import app.brumi.core.model.capitalized
import app.brumi.core.theme.ResolvedTheme

/**
 * Display texts built from navigation data, with the theme's wording applied. Theme packages can change
 * words through `"words"`; templates use `{label}`, `{label_lc}`, `{LABEL}`, `{distance}`, `{limit}` and `{speed}`.
 */
internal object SlotText {
    /** "Trajectcontrole · 4,2 km" */
    fun sectionTitle(c: SectionCheck): String = "Trajectcontrole · ${Format.distance(c.lengthMeters)}"

    /** " · max. 70 · nog 2,5 km" after the average (or without the leading dot when there is none yet). */
    fun sectionRest(c: SectionCheck): String {
        val parts = listOfNotNull(c.limitKmh?.let { "max. $it" }, "nog ${Format.distance(c.remainingMeters)}")
        return (if (c.averageKmh != null) " · " else "") + parts.joinToString(" · ")
    }

    fun maneuverWord(t: ResolvedTheme, maneuver: Maneuver): String {
        val base = Format.maneuverWord(maneuver)
        val key =
            when (maneuver) {
                Maneuver.LEFT, Maneuver.SLIGHT_LEFT, Maneuver.SHARP_LEFT -> "left"
                Maneuver.RIGHT, Maneuver.SLIGHT_RIGHT, Maneuver.SHARP_RIGHT -> "right"
                else -> return base
            }
        val word = t.spec.words[key] ?: return base
        return base.replace(if (key == "left") "links" else "rechts", word)
    }

    /** "Links · Stationsweg" (or "Afrit 16 · Houten" for exits, "A12 richting Utrecht" when going straight). */
    fun actionLine(t: ResolvedTheme, i: Instruction): String =
        when {
            i.exitNumber != null -> Format.roadLine(i)
            i.roundaboutExit != null -> "Rotonde · ${Format.roadLine(i)}"
            i.maneuver == Maneuver.STRAIGHT -> i.towards?.let { "${i.road} richting $it" } ?: i.road
            else -> "${maneuverWord(t, i.maneuver).capitalized()} · ${i.road}"
        }

    fun thenLine(t: ResolvedTheme, i: Instruction): String? {
        val then = i.thenManeuver ?: return i.towards?.let { "Richting $it" }
        return listOfNotNull("Daarna ${maneuverWord(t, then)}", i.thenRoad).joinToString(" · ")
    }

    fun hazard(t: ResolvedTheme, h: Hazard, limit: Int?, speed: Int, key: String = "hazard"): String =
        fill(t.spec.words[key] ?: "{label} over {distance}", h, limit, speed)

    fun minutes(t: ResolvedTheme, minutes: Int): String =
        if (minutes < 60) "$minutes ${t.spec.word("minutes", "min")}" else Format.minutes(minutes)

    private fun fill(template: String, h: Hazard, limit: Int?, speed: Int): String =
        template
            .replace("{label_lc}", h.label.lowercase())
            .replace("{LABEL}", h.label.uppercase())
            .replace("{label}", h.label)
            .replace("{distance}", Format.distance(h.distanceMeters))
            .replace("{limit}", limit?.toString() ?: "")
            .replace("{speed}", speed.toString())
}
