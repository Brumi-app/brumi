package app.brumi.core.model

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A WGS84 position in degrees. */
data class GeoPoint(val lat: Double, val lon: Double) {
    /** Great-circle distance in metres. */
    fun distanceTo(other: GeoPoint): Double {
        val dLat = (other.lat - lat).toRad()
        val dLon = (other.lon - lon).toRad()
        val a =
            sin(dLat / 2).let { it * it } + cos(lat.toRad()) * cos(other.lat.toRad()) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS * atan2(sqrt(a), sqrt(1 - a))
    }

    /** Initial bearing towards [other] in degrees, 0 = north, clockwise. */
    fun bearingTo(other: GeoPoint): Double {
        val y = sin((other.lon - lon).toRad()) * cos(other.lat.toRad())
        val x =
            cos(lat.toRad()) * sin(other.lat.toRad()) -
                sin(lat.toRad()) * cos(other.lat.toRad()) * cos((other.lon - lon).toRad())
        return (atan2(y, x).toDeg() + 360) % 360
    }

    /** The point [fraction] of the way towards [other] (linear; fine for short segments). */
    fun lerp(other: GeoPoint, fraction: Double) =
        GeoPoint(
            lat + (other.lat - lat) * fraction,
            lon + (other.lon - lon) * fraction,
        )

    /** The point [northMeters] north and [eastMeters] east of this one (flat approximation; fine for short moves). */
    fun offset(
        northMeters: Double,
        eastMeters: Double,
    ) = GeoPoint(lat + northMeters / METERS_PER_DEGREE, lon + eastMeters / (METERS_PER_DEGREE * cos(lat.toRad())))

    /**
     * Where the foot of this point lies on the segment [a]–[b]: 0 at [a], 1 at [b], clamped to the segment. A local
     * flat approximation, accurate enough for road segments.
     */
    fun fractionAlong(
        a: GeoPoint,
        b: GeoPoint,
    ): Double {
        val k = cos(a.lat.toRad())
        val bx = (b.lon - a.lon) * k
        val by = b.lat - a.lat
        val px = (lon - a.lon) * k
        val py = lat - a.lat
        val len2 = bx * bx + by * by
        return if (len2 == 0.0) 0.0 else ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
    }

    companion object {
        const val EARTH_RADIUS = 6_371_000.0

        /** Metres in one degree of latitude (and of longitude at the equator). */
        const val METERS_PER_DEGREE = EARTH_RADIUS * PI / 180
    }
}

/** The part of this line from [from] to [to] metres along it, cut at both ends. */
fun List<GeoPoint>.between(
    from: Double,
    to: Double,
): List<GeoPoint> {
    val out = mutableListOf<GeoPoint>()
    var along = 0.0
    for (i in 1 until size) {
        val a = this[i - 1]
        val b = this[i]
        val d = a.distanceTo(b)
        val end = along + d
        if (end >= from && along <= to && d > 0) {
            if (out.isEmpty()) out += a.lerp(b, ((from - along) / d).coerceIn(0.0, 1.0))
            out += if (end <= to) b else a.lerp(b, (to - along) / d)
        }
        along = end
        if (along > to) break
    }
    return out
}

private fun Double.toRad() = this * PI / 180

private fun Double.toDeg() = this * 180 / PI

/** Country codes of the v1 region. Germany matters for the speed camera rule (StVO § 23 lid 1c). */
enum class Country { NL, BE, LU, DE, OTHER }

/** A search result or saved place. */
data class Place(
    val name: String,
    val detail: String,
    val point: GeoPoint,
    val country: Country = Country.OTHER,
)

/** One manoeuvre on a route. [shapeIndex] is the index in [Route.points] where it happens. */
data class RouteManeuver(
    val maneuver: Maneuver,
    val shapeIndex: Int,
    /** Road the driver turns onto, or a description such as "Afrit 16". */
    val road: String,
    val towards: String? = null,
    val exitNumber: String? = null,
    /** Spoken and written instruction text from the routing engine. */
    val text: String = "",
    /** Length of the stretch after this manoeuvre, in metres. */
    val lengthMeters: Double = 0.0,
    /** Expected time for that stretch, in seconds. */
    val durationSeconds: Double = 0.0,
    val onMotorway: Boolean = false,
    /** Turning onto a motorway via its on-ramp: [road] is the motorway ("A28"), [towards] its signed destinations. */
    val entersMotorway: Boolean = false,
    /** On a roundabout: which exit to take (1 = the first). */
    val roundaboutExit: Int? = null,
    /**
     * On a roundabout: the point index where it is left. The instruction stays until there, so "neem de 2e afslag"
     * is still shown while driving round, not only up to the entry.
     */
    val exitShapeIndex: Int? = null,
    /** On arrival: the side of the road the destination is on, when the routing engine knows it. */
    val side: StreetSide? = null,
    /** All names of the road after this manoeuvre, numbers included ("N371", "Hoogeveenseweg"). */
    val streetNames: List<String> = emptyList(),
) {
    /**
     * The road you are on after this manoeuvre, for the bottom of the screen: its number and its name
     * ("N371 · Hoogeveenseweg", "Stationsweg", "A28"), or null when unknown. Exit and direction signs are not a
     * road name.
     */
    val roadLabel: String?
        get() {
            val names =
                streetNames.map { it.trim() }.filter {
                    it.isNotEmpty() &&
                        !it.startsWith("Afrit")
                }
            val number = names.firstOrNull { ROAD_NUMBER.matches(it) }
            val name = names.firstOrNull { !ROAD_NUMBER.matches(it) }
            return listOfNotNull(number, name).joinToString(" · ").ifEmpty { null }
        }

    private companion object {
        /** A road number: A28, N371, E 40, B 56, R0, CR 101. */
        val ROAD_NUMBER = Regex("""^[A-Z]{1,3} ?\d+[a-z]?$""")
    }
}

enum class StreetSide { LEFT, RIGHT }

data class Route(
    val points: List<GeoPoint>,
    val maneuvers: List<RouteManeuver>,
    val lengthMeters: Double,
    val durationSeconds: Double,
    val destination: Place,
    /** Planned with the routing server's live traffic: [durationSeconds] includes the queues it knew. */
    val liveTraffic: Boolean = false,
    /**
     * The car park the route ends on when [destination] is a shop or other venue that is no place to drive into:
     * the route stops there, the destination stays the venue, a short walk away.
     */
    val parking: Place? = null,
)
