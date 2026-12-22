package app.brumi.core.navigation

import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Route
import kotlin.math.max

/**
 * The better routes found for the stretch ahead, each with the place where it leaves the current route. They are
 * worked out together, now and then, and offered one by one shortly before the driver gets to that place: early
 * enough to choose calmly, not twenty minutes ahead.
 */
class AlternativesAhead {
    /** [route] starts [startAlong] metres along the current route and leaves it at [splitAlong]. */
    data class Ahead(
        val route: Route,
        val startAlong: Double,
        val splitAlong: Double,
        val splitPoint: GeoPoint,
        val savedSeconds: Int,
        val savedMeters: Int,
    )

    private var waiting: List<Ahead> = emptyList()
    private val turnedDown = mutableListOf<GeoPoint>()

    val pending: List<Ahead> get() = waiting

    /** Replaces what was found before. One route per place to leave: the one that saves most. */
    fun found(options: List<Ahead>) {
        val kept = mutableListOf<Ahead>()
        val best = compareByDescending<Ahead> { it.savedSeconds }.thenByDescending { it.savedMeters }
        for (o in options.sortedWith(best)) {
            val known = kept.any { it.splitPoint.distanceTo(o.splitPoint) < SAME_SPLIT_M }
            val refused = turnedDown.any { it.distanceTo(o.splitPoint) < SAME_SPLIT_M }
            if (!known && !refused) kept += o
        }
        waiting = kept.sortedBy { it.splitAlong }
    }

    /** The alternative to offer now, or null. Those whose split is too close to still choose calmly are dropped. */
    fun due(along: Double, speedMps: Double): Ahead? {
        waiting = waiting.filter { it.splitAlong - along >= latest(speedMps) }
        return waiting.firstOrNull()?.takeIf { it.splitAlong - along <= earliest(speedMps) }
    }

    /** Offered: no longer waiting, and not offered again at this place during the trip. */
    fun offered(option: Ahead) {
        waiting = waiting - option
        turnedDown += option.splitPoint
    }

    /** Another route is followed now: what was found belonged to the old one. */
    fun clear() {
        waiting = emptyList()
    }

    companion object {
        /** Two routes leaving the current one within this distance of each other leave it at the same junction. */
        const val SAME_SPLIT_M = 400.0

        private const val EARLIEST_S = 180
        private const val EARLIEST_M = 2_000.0
        private const val LATEST_S = 40
        private const val LATEST_M = 500.0

        fun earliest(speedMps: Double) = max(EARLIEST_M, speedMps * EARLIEST_S)

        /** The offer stays up for 20 seconds, and then there must be time to get in lane. */
        fun latest(speedMps: Double) = max(LATEST_M, speedMps * LATEST_S)
    }
}
