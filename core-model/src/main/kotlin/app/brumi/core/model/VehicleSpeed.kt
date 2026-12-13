package app.brumi.core.model

/** The kind of road, as far as the speed limits for vehicles go. */
enum class RoadKind {
    /** Autosnelweg, Autobahn, autoroute. */
    MOTORWAY,

    /** Autoweg, Kraftfahrstraße, a road with two lanes each way and separated carriageways (OSM trunk). */
    EXPRESSWAY,

    /** Every other road; in town the road's own limit (50 or lower) is always the lower one. */
    OTHER,
}

/** The classes of vehicle that have their own limits in Nederland, België, Luxemburg and Duitsland. */
internal enum class SpeedClass {
    /** A car, van or camper up to 3.5 t pulling a trailer or caravan. */
    TRAILER,

    /** Over 3.5 t up to 7.5 t: a light lorry, a heavy camper, a heavy car-and-caravan combination. */
    MEDIUM,

    /** Over 7.5 t; a lorry whose weight is not given counts as one. */
    HEAVY,
    BUS,
}

/**
 * The legal maximum for this vehicle on [road] in [country] (ISO code), as a limit for the driver: null where it
 * may drive as fast as a car. The lower of this and the road's own limit applies. The values, per country and
 * for motorway / expressway / other roads outside town:
 *
 * - NL (RVV 1990 art. 21): car with trailer 90/90/80; over 3.5 t 80/80/80 (a van or camper up to 3.5 t counts
 *   as a car); bus 80/80/80, with the 100 km/h approval 100/100/80.
 * - DE (StVO § 3 lid 3 and § 18 lid 5): car with trailer 80/80/80, with a Tempo-100 plate 100/100/80; 3.5–7.5 t
 *   80/80/80, a camper of that weight 100/100/80 (Ausnahmeverordnung); over 7.5 t 80/80/60; over 3.5 t with a
 *   trailer 80/80/60; bus 80/80/80, with Tempo 100 100/100/80.
 * - BE (Wegcode art. 11): a light combination drives as a car; 3.5–7.5 t 90/90/90; over 7.5 t 90/90/60; bus
 *   90/90/75, 100 on the motorway for a bus approved for it (belts and limiter).
 * - LU (Code de la route art. 139): car with trailer, over 3.5 t and bus 90/90/75.
 */
fun Vehicle.speedCap(country: String?, road: RoadKind): Int? =
    speedClasses().mapNotNull { capFor(it, country, road) }.minOrNull()

internal fun Vehicle.speedClasses(): Set<SpeedClass> {
    val weight = weightT ?: if (type == VehicleType.TRUCK) Double.MAX_VALUE else 0.0
    val classes = mutableSetOf<SpeedClass>()
    when {
        type == VehicleType.BUS -> classes += SpeedClass.BUS
        weight > HEAVY_T -> classes += SpeedClass.HEAVY
        weight > LIGHT_T -> classes += SpeedClass.MEDIUM
    }
    if (trailer) classes += SpeedClass.TRAILER
    return classes
}

private fun Vehicle.capFor(c: SpeedClass, country: String?, road: RoadKind): Int? {
    val fast = road != RoadKind.OTHER
    val withTrailer = trailer && c != SpeedClass.TRAILER
    return when (country) {
        "NL" ->
            when (c) {
                SpeedClass.TRAILER -> if (fast) 90 else 80
                SpeedClass.MEDIUM, SpeedClass.HEAVY -> 80
                SpeedClass.BUS -> if (fast && tempo100) 100 else 80
            }
        "DE" ->
            when (c) {
                SpeedClass.TRAILER -> if (fast && tempo100) 100 else 80
                SpeedClass.MEDIUM ->
                    when {
                        fast && type == VehicleType.CAMPER && !trailer -> 100
                        fast -> 80
                        withTrailer -> 60
                        else -> 80
                    }
                SpeedClass.HEAVY -> if (fast) 80 else 60
                SpeedClass.BUS -> if (fast && tempo100) 100 else 80
            }
        "BE" ->
            when (c) {
                SpeedClass.TRAILER -> null
                SpeedClass.MEDIUM -> 90
                SpeedClass.HEAVY -> if (fast) 90 else 60
                SpeedClass.BUS ->
                    when (road) {
                        RoadKind.MOTORWAY -> if (tempo100) 100 else 90
                        RoadKind.EXPRESSWAY -> 90
                        RoadKind.OTHER -> 75
                    }
            }
        "LU" -> if (fast) 90 else 75
        else -> null
    }
}

private const val LIGHT_T = 3.5
private const val HEAVY_T = 7.5
