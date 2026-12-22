package app.brumi.core.model

import java.time.LocalDateTime

/**
 * Speed limits along a route: limit [limits] applies from [startsMeters] (distance along the route) up to the
 * next start. A null limit means unknown or no limit; then no sign is shown. [conditional] holds, per section,
 * the time-dependent limits that replace the plain one while they apply (empty: none).
 */
class SpeedProfile(
    private val startsMeters: DoubleArray,
    private val limits: List<Int?>,
    private val conditional: List<List<TimedLimit>> = emptyList(),
    /**
     * Where the route drives onto the destination's parking lot (metres along it), when it ends on one:
     * entering the lot counts as arriving.
     */
    val parkingFromMeters: Double? = null,
    /** Per section the country (ISO code) and kind of road, for the limits of a lorry or caravan; may be empty. */
    private val roads: List<Pair<String?, RoadKind>> = emptyList(),
    /** Per section the vehicle's own legal maximum there ([forVehicle]); empty for an ordinary car. */
    private val caps: List<Int?> = emptyList(),
    /** Per section whether matrix signs can hang above it: a motorway, an expressway or a ramp; may be empty. */
    private val signed: List<Boolean> = emptyList(),
    /** Per section whether it is the main carriageway of a motorway (no ramp); may be empty. */
    private val mainMotorway: List<Boolean> = emptyList(),
) {
    init {
        require(startsMeters.size == limits.size)
        require(conditional.isEmpty() || conditional.size == limits.size)
        require(roads.isEmpty() || roads.size == limits.size)
        require(caps.isEmpty() || caps.size == limits.size)
        require(signed.isEmpty() || signed.size == limits.size)
        require(mainMotorway.isEmpty() || mainMotorway.size == limits.size)
    }

    /**
     * The limits for [vehicle]: everywhere the lower of the road's limit and the vehicle's own maximum there. On a
     * motorway without a limit (the Autobahn) the vehicle's maximum is the limit. Unchanged for an ordinary car.
     */
    fun forVehicle(vehicle: Vehicle?): SpeedProfile {
        if (vehicle == null || roads.isEmpty()) return this
        val capped = roads.map { (country, kind) -> vehicle.speedCap(country, kind) }
        if (capped.all { it == null }) return this
        return SpeedProfile(startsMeters, limits, conditional, parkingFromMeters, roads, capped, signed, mainMotorway)
    }

    /** Whether matrix signs can hang above the road at [meters]; true when the kind of road is not known. */
    fun signsAt(meters: Double): Boolean = signed.isEmpty() || signed[sectionAt(meters)]

    /** Whether the road at [meters] is the main carriageway of a motorway; false when that is not known. */
    fun mainMotorwayAt(meters: Double): Boolean = mainMotorway.isNotEmpty() && mainMotorway[sectionAt(meters)]

    fun limitAt(
        meters: Double,
        time: LocalDateTime = LocalDateTime.now(),
    ): Int? {
        if (startsMeters.isEmpty()) return null
        return limitOf(sectionAt(meters), time)
    }

    private fun sectionAt(meters: Double): Int {
        var lo = 0
        var hi = startsMeters.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (startsMeters[mid] <= meters) lo = mid else hi = mid - 1
        }
        return lo
    }

    /** The first change to another known limit after [meters] and no further than [within]: where, and to what. */
    fun nextChange(
        meters: Double,
        within: Double,
        time: LocalDateTime = LocalDateTime.now(),
    ): Pair<Double, Int>? {
        val now = limitAt(meters, time)
        for (i in startsMeters.indices) {
            val at = startsMeters[i]
            if (at <= meters) continue
            if (at > meters + within) return null
            val limit = limitOf(i, time) ?: continue
            if (limit != now) return at to limit
        }
        return null
    }

    private fun limitOf(
        i: Int,
        time: LocalDateTime,
    ): Int? {
        val road = conditional.getOrNull(i)?.firstOrNull { it.appliesAt(time) }?.kmh ?: limits[i]
        val cap = caps.getOrNull(i) ?: return road
        return when {
            road != null -> minOf(road, cap)
            roads[i].second == RoadKind.MOTORWAY -> cap
            else -> null
        }
    }
}
