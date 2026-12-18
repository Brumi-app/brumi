package app.brumi.trip

import app.brumi.core.model.Format
import app.brumi.core.model.VehicleEnergy
import app.brumi.core.model.capitalized
import app.brumi.core.navigation.EnergyPlanner
import kotlin.math.roundToInt

/** What the route preview says about range: enough, or a stop is needed, or the planned stops. */
data class EnergyAdvice(
    val energy: VehicleEnergy,
    val routeMeters: Double,
    val stops: List<EnergyStop> = emptyList(),
    val planning: Boolean = false,
    val problem: String? = null,
) {
    /** A stop is needed and none is planned yet. */
    val needsStop: Boolean get() = stops.isEmpty() && EnergyPlanner.needsStop(energy, routeMeters)

    /** "Actieradius 312 km · bij aankomst nog 34 %". */
    val text: String
        get() {
            val range =
                energy.rangeMeters?.let { "Actieradius ${Format.distance(it.roundToInt())}" } ?: "Actieradius onbekend"
            if (stops.isNotEmpty()) return range
            val left = EnergyPlanner.leftPercent(energy, routeMeters)?.takeIf { it > 0 }
            return when {
                needsStop -> "$range: te weinig voor deze rit"
                left != null -> "$range · bij aankomst nog ${left.roundToInt()} %"
                else -> range
            }
        }

    /** "Laadstop inplannen" or "Tankstop inplannen". */
    val action: String get() = energy.stopWord.capitalized() + " inplannen"
}
