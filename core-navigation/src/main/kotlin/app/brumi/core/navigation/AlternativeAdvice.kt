package app.brumi.core.navigation

import app.brumi.core.model.GeoPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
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

    /** The best of [useful], or null when none is worth it. */
    fun <T> choose(currentSeconds: Int, currentMeters: Double, options: List<Option<T>>): Pick<T>? =
        useful(currentSeconds, currentMeters, options).firstOrNull()

    /** Every option worth offering, best first: the faster ones by time, then the shorter ones by distance. */
    fun <T> useful(currentSeconds: Int, currentMeters: Double, options: List<Option<T>>): List<Pick<T>> {
        val same = options.filter { it.offRouteShare < SAME_ROUTE_SHARE }.minByOrNull { it.seconds }
        val seconds = same?.seconds ?: currentSeconds
        val meters = same?.meters ?: currentMeters
        val others = options.filter { it.offRouteShare >= SAME_ROUTE_SHARE }
        val faster =
            others
                .filter { seconds - it.seconds >= max(MIN_SAVED_SECONDS.toDouble(), seconds * MIN_SAVED_SHARE) }
                .sortedBy { it.seconds }
        val shorter =
            others
                .filter {
                    meters - it.meters >= max(MIN_SHORTER_METERS, meters * MIN_SHORTER_SHARE) &&
                        it.seconds - seconds <= SHORTER_SLOWER_SECONDS
                }.sortedBy { it.meters }
        return (faster + shorter)
            .distinct()
            .map { Pick(it.route, seconds - it.seconds, (meters - it.meters).toInt()) }
    }

    /** The share of [route] that runs further than [TOLERANCE_M] from [line]: checked every [STEP_M]. */
    fun offShare(route: List<GeoPoint>, line: List<GeoPoint>): Double {
        if (route.size < 2 || line.size < 2) return 1.0
        val near = Nearby(line, TOLERANCE_M)
        val samples = samples(route)
        return samples.count { (_, p) -> p !in near }.toDouble() / samples.size
    }

    /** How far along [route] it leaves [line], in metres; null when it stays on it. */
    fun splitMeters(route: List<GeoPoint>, line: List<GeoPoint>): Double? {
        if (route.size < 2 || line.size < 2) return null
        val near = Nearby(line, TOLERANCE_M)
        // The last point still on the line: a slip road runs beside the motorway before it is clearly off it.
        val samples = samples(route)
        val off = samples.indexOfFirst { (_, p) -> p !in near }
        return if (off < 0) null else samples[(off - 1).coerceAtLeast(0)].first
    }

    /** Points on the line every [STEP_M], also halfway a long straight, with their distance along it. */
    private fun samples(line: List<GeoPoint>): List<Pair<Double, GeoPoint>> {
        val out = mutableListOf(0.0 to line.first())
        var along = 0.0
        var next = STEP_M
        for ((a, b) in line.zipWithNext()) {
            val d = a.distanceTo(b)
            while (d > 0 && next <= along + d) {
                out += next to a.lerp(b, (next - along) / d)
                next += STEP_M
            }
            along += d
        }
        return out
    }

    /** The surroundings of a line, its segments in a grid, so a long trip is quick to check. */
    private class Nearby(private val line: List<GeoPoint>, private val tolerance: Double) {
        private val kx = METERS_PER_DEGREE * cos(line.first().lat * PI / 180)
        private val grid = HashMap<Pair<Int, Int>, MutableList<Int>>()

        init {
            for (i in 0 until line.lastIndex) {
                val a = line[i]
                val b = line[i + 1]
                for (cx in cell(minOf(x(a), x(b)) - tolerance)..cell(maxOf(x(a), x(b)) + tolerance)) {
                    for (cy in cell(minOf(y(a), y(b)) - tolerance)..cell(maxOf(y(a), y(b)) + tolerance)) {
                        grid.getOrPut(cx to cy) { mutableListOf() } += i
                    }
                }
            }
        }

        private fun x(p: GeoPoint) = p.lon * kx

        private fun y(p: GeoPoint) = p.lat * METERS_PER_DEGREE

        private fun cell(v: Double) = floor(v / CELL_M).toInt()

        operator fun contains(p: GeoPoint): Boolean =
            grid[cell(x(p)) to cell(y(p))].orEmpty().any { i ->
                val a = line[i]
                val b = line[i + 1]
                p.distanceTo(a.lerp(b, p.fractionAlong(a, b))) <= tolerance
            }
    }

    private const val TOLERANCE_M = 40.0
    private const val STEP_M = 100.0
    private const val METERS_PER_DEGREE = 111_195.0
    private const val CELL_M = 500.0
}
