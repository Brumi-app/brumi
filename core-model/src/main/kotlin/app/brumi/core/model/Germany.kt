package app.brumi.core.model

import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Coarse outline of Germany, to apply StVO § 23 lid 1c: no speed cameras or police checks are shown or
 * reported there. The outline is simplified (a few km accurate), so [enforcementRestricted] adds a margin
 * around it: near the border we rather hide a camera too many than show one in Germany.
 */
object Germany {
    /** Margin around the outline in which the German rules apply as well. */
    const val BORDER_MARGIN_METERS = 5_000.0

    // (lon, lat), clockwise from the Dollart along the Dutch, Belgian, Luxembourg, French, Swiss, Austrian,
    // Czech and Polish borders, then along the Baltic and North Sea coasts.
    private val OUTLINE =
        listOf(
            7.21 to 53.32,
            7.21 to 53.18,
            7.07 to 52.87,
            6.73 to 52.65,
            6.71 to 52.48,
            7.05 to 52.38,
            7.03 to 52.22,
            6.83 to 51.97,
            6.39 to 51.83,
            6.10 to 51.85,
            5.95 to 51.74,
            6.20 to 51.37,
            6.08 to 51.17,
            5.87 to 51.04,
            6.02 to 50.76,
            6.27 to 50.62,
            6.40 to 50.33,
            6.13 to 50.13,
            6.52 to 49.81,
            6.37 to 49.46,
            6.73 to 49.17,
            7.10 to 49.15,
            7.95 to 49.04,
            8.23 to 48.97,
            7.80 to 48.58,
            7.52 to 47.67,
            7.59 to 47.59,
            8.57 to 47.62,
            9.17 to 47.66,
            9.68 to 47.55,
            10.20 to 47.30,
            10.98 to 47.40,
            12.17 to 47.60,
            13.00 to 47.47,
            12.98 to 47.75,
            12.75 to 48.10,
            13.48 to 48.57,
            13.84 to 48.77,
            13.20 to 49.12,
            12.85 to 49.31,
            12.40 to 49.76,
            12.18 to 50.32,
            12.95 to 50.40,
            14.32 to 50.88,
            14.82 to 50.87,
            14.99 to 51.15,
            14.76 to 51.60,
            14.55 to 52.35,
            14.14 to 52.83,
            14.43 to 53.27,
            14.27 to 53.90,
            13.40 to 54.68,
            12.50 to 54.48,
            11.20 to 54.50,
            10.90 to 54.10,
            9.94 to 54.80,
            9.43 to 54.83,
            8.30 to 55.06,
            8.55 to 54.30,
            8.85 to 53.85,
            7.95 to 53.70,
            6.70 to 53.60,
        )

    /** True when [p] lies in Germany or within [BORDER_MARGIN_METERS] of its (simplified) border. */
    fun enforcementRestricted(p: GeoPoint): Boolean = contains(p) || distanceToBorder(p) <= BORDER_MARGIN_METERS

    fun contains(p: GeoPoint): Boolean {
        var inside = false
        var j = OUTLINE.lastIndex
        for (i in OUTLINE.indices) {
            val (xi, yi) = OUTLINE[i]
            val (xj, yj) = OUTLINE[j]
            if ((yi > p.lat) != (yj > p.lat) && p.lon < (xj - xi) * (p.lat - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    private fun distanceToBorder(p: GeoPoint): Double {
        val k = cos(Math.toRadians(p.lat))
        var best = Double.MAX_VALUE
        for (i in OUTLINE.indices) {
            val (ax, ay) = OUTLINE[i]
            val (bx, by) = OUTLINE[(i + 1) % OUTLINE.size]
            val dx = (bx - ax) * k
            val dy = by - ay
            val px = (p.lon - ax) * k
            val py = p.lat - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else ((px * dx + py * dy) / len2).coerceIn(0.0, 1.0)
            val ex = px - t * dx
            val ey = py - t * dy
            best = minOf(best, sqrt(ex * ex + ey * ey) * GeoPoint.METERS_PER_DEGREE)
        }
        return best
    }
}
