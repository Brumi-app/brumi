package app.brumi.core.navigation

import app.brumi.core.model.GeoPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max

/**
 * Which other route, found on the way, is worth offering: only one that really helps. Clearly faster (at least
 * [MIN_SAVED_SECONDS] and [MIN_SAVED_SHARE] of the time left), or clearly shorter ([MIN_SHORTER_METERS] and
 * [MIN_SHORTER_SHARE] of the distance left) while no slower than [SHORTER_SLOWER_SECONDS]. A route that is
 * mostly the one being driven is no alternative; when the router returns it, its time is what the others are
 * measured against, so both come from the same router with the same traffic.
 */
object AlternativeAdvice {
    const val MIN_SAVED_SECONDS = 180
    const val MIN_SAVED_SHARE = 0.05
    const val MIN_SHORTER_METERS = 3_000.0
    const val MIN_SHORTER_SHARE = 0.1
    const val SHORTER_SLOWER_SECONDS = 60

    /** A route that leaves the current one for less than this share of its length is the same route. */
    const val SAME_ROUTE_SHARE = 0.1

    /** A route found now: its time (live delay included), its length, and how much of it is off the current route. */
    data class Option<T>(val route: T, val seconds: Int, val meters: Double, val offRouteShare: Double)

    data class Pick<T>(val route: T, val savedSeconds: Int, val savedMeters: Int)

    fun <T> choose(currentSeconds: Int, currentMeters: Double, options: List<Option<T>>): Pick<T>? {
        val same = options.filter { it.offRouteShare < SAME_ROUTE_SHARE }.minByOrNull { it.seconds }
        val seconds = same?.seconds ?: currentSeconds
        val meters = same?.meters ?: currentMeters
        val others = options.filter { it.offRouteShare >= SAME_ROUTE_SHARE }
        val faster =
            others
                .filter { seconds - it.seconds >= max(MIN_SAVED_SECONDS.toDouble(), seconds * MIN_SAVED_SHARE) }
                .minByOrNull { it.seconds }
        val shorter =
            others
                .filter {
                    meters - it.meters >= max(MIN_SHORTER_METERS, meters * MIN_SHORTER_SHARE) &&
                        it.seconds - seconds <= SHORTER_SLOWER_SECONDS
                }.minByOrNull { it.meters }
        val pick = faster ?: shorter ?: return null
        return Pick(pick.route, seconds - pick.seconds, (meters - pick.meters).toInt())
    }

    /**
     * The share of [route] that runs further than [toleranceMeters] from [line]: checked every [stepMeters]. The
     * line's segments are put in a grid first, so a long trip is quick to check.
     */
    fun offShare(
        route: List<GeoPoint>,
        line: List<GeoPoint>,
        toleranceMeters: Double = 40.0,
        stepMeters: Double = 100.0,
    ): Double {
        if (route.size < 2 || line.size < 2) return 1.0
        val lat0 = line.first().lat
        val kx = METERS_PER_DEGREE * cos(lat0 * PI / 180)

        fun x(p: GeoPoint) = p.lon * kx

        fun y(p: GeoPoint) = p.lat * METERS_PER_DEGREE

        fun cell(v: Double) = floor(v / CELL_M).toLong()
        val grid = HashMap<Long, MutableList<Int>>()
        for (i in 0 until line.lastIndex) {
            val a = line[i]
            val b = line[i + 1]
            for (cx in cell(minOf(x(a), x(b)) - toleranceMeters)..cell(maxOf(x(a), x(b)) + toleranceMeters)) {
                for (cy in cell(minOf(y(a), y(b)) - toleranceMeters)..cell(maxOf(y(a), y(b)) + toleranceMeters)) {
                    grid.getOrPut(cx * 1_000_003L + cy) { mutableListOf() } += i
                }
            }
        }

        fun near(p: GeoPoint): Boolean {
            val px = x(p)
            val py = y(p)
            val segments = grid[cell(px) * 1_000_003L + cell(py)] ?: return false
            return segments.any { i ->
                val ax = x(line[i])
                val ay = y(line[i])
                val dx = x(line[i + 1]) - ax
                val dy = y(line[i + 1]) - ay
                val len2 = dx * dx + dy * dy
                val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
                hypot(px - (ax + t * dx), py - (ay + t * dy)) <= toleranceMeters
            }
        }
        var checked = 0
        var off = 0
        var sinceLast = stepMeters
        for (i in route.indices) {
            if (i > 0) sinceLast += route[i - 1].distanceTo(route[i])
            if (sinceLast < stepMeters && i != route.lastIndex) continue
            sinceLast = 0.0
            checked++
            if (!near(route[i])) off++
        }
        return off.toDouble() / checked
    }

    private const val METERS_PER_DEGREE = 111_195.0
    private const val CELL_M = 500.0
}
