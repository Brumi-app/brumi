package app.brumi.core.model

/** A report from a driver, or a fixed camera from open data, as the Brumi server sends it. */
data class RoadReport(
    val id: String,
    val type: ReportType,
    val subtype: String?,
    val point: GeoPoint,
    val heading: Double?,
    val confirmations: Int = 0,
    /** "user" for driver reports; anything else is open data and never asked about. */
    val source: String = "user",
    /** Fixed cameras and sections: the enforced limit. */
    val limitKmh: Int? = null,
    /** Average speed check: where the section ends. */
    val end: GeoPoint? = null,
) {
    val fromDriver: Boolean get() = source == "user"
}

/** Something on the route at [alongMeters] from the start of the route. */
data class RouteReport(val report: RoadReport, val alongMeters: Double, val endAlongMeters: Double? = null)

/** An incident, roadwork or closure from the road authority (NDW) on the route. */
data class TrafficEvent(
    val id: String,
    val type: ReportType,
    val description: String,
    val alongMeters: Double,
    val lengthMeters: Double,
    val point: GeoPoint,
    /** Until when the road authority expects it (epoch ms), when it says so. */
    val until: Long? = null,
    /** Drivers can tell the server it is gone (a stopped vehicle, an obstacle), once they passed it. */
    val votable: Boolean = false,
)

/** A closure or roadworks anywhere on the map, from the road authority (NDW). */
data class RoadClosure(
    val id: String,
    val type: ReportType,
    val description: String,
    val point: GeoPoint,
    /** Until when (epoch ms), when known. */
    val until: Long? = null,
    /** Since when (epoch ms), when known. */
    val since: Long? = null,
    /** How long the stretch is, when known. */
    val lengthMeters: Int? = null,
)

/** One gantry of matrix signs on the route, left lane first. */
data class MatrixPortal(val alongMeters: Double, val point: GeoPoint, val road: String, val aspects: List<MatrixAspect>)

/** A slow stretch on the route. [jam] is a real queue; otherwise it is busy. */
data class JamStretch(
    val startAlongMeters: Double,
    val endAlongMeters: Double,
    val speedKmh: Int,
    val jam: Boolean,
    val delaySeconds: Int,
    /**
     * The queue is in the routing server's live traffic: a route planned there with live traffic
     * ([Route.liveTraffic]) already takes its time.
     */
    val routed: Boolean = false,
)

data class TrafficAlong(
    val events: List<TrafficEvent> = emptyList(),
    val portals: List<MatrixPortal> = emptyList(),
    val jams: List<JamStretch> = emptyList(),
) {
    /** With [fresh] matrix signs, measured from [from], in place of those between [from] and [to] metres. */
    fun withSigns(fresh: List<MatrixPortal>, from: Double, to: Double): TrafficAlong {
        val elsewhere = portals.filter { it.alongMeters < from || it.alongMeters > to }
        val here = fresh.map { it.copy(alongMeters = it.alongMeters + from) }
        return copy(portals = (elsewhere + here).sortedBy { it.alongMeters })
    }

    /**
     * Extra seconds for the jams that are still ahead of [alongMeters]; with [skipRouted] only those the
     * route's own time does not hold yet.
     */
    fun delayAhead(
        alongMeters: Double,
        skipRouted: Boolean = false,
    ): Int =
        jams.filter { it.endAlongMeters > alongMeters && !(skipRouted && it.routed) }.sumOf { jam ->
            val total = (jam.endAlongMeters - jam.startAlongMeters).coerceAtLeast(1.0)
            val left = (jam.endAlongMeters - maxOf(alongMeters, jam.startAlongMeters)).coerceIn(0.0, total)
            (jam.delaySeconds * left / total).toInt()
        }
}

/**
 * "tot 18:00" today, "tot vr 18:00" this week, "tot 14 dec" later; null without an end or when it is years away
 * (a placeholder end, not a real one).
 */
fun untilLabel(
    until: Long?,
    now: Long = System.currentTimeMillis(),
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
): String? {
    if (until == null || until <= now) return null
    val end =
        java.time.Instant
            .ofEpochMilli(until)
            .atZone(zone)
    val today =
        java.time.Instant
            .ofEpochMilli(now)
            .atZone(zone)
            .toLocalDate()
    val days =
        java.time.temporal.ChronoUnit.DAYS
            .between(today, end.toLocalDate())
    val nl = java.util.Locale.forLanguageTag("nl")
    val time =
        end.format(
            java.time.format.DateTimeFormatter
                .ofPattern("HH:mm", nl),
        )
    return when {
        days == 0L -> "tot $time"
        days == 1L -> "tot morgen $time"
        days < 7 -> "tot ${end.format(
            java.time.format.DateTimeFormatter
                .ofPattern("EEE", nl),
        ).trimEnd('.')} $time"
        days < 366 -> "tot ${end.format(
            java.time.format.DateTimeFormatter
                .ofPattern("d MMM", nl),
        ).trimEnd('.')}"
        else -> null
    }
}
