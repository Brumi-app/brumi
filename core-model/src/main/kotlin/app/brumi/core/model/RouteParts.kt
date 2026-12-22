package app.brumi.core.model

/** Metres from the start of the line to each of its points. */
private fun List<GeoPoint>.cumulative(): DoubleArray =
    DoubleArray(size).also { c -> for (i in 1 until size) c[i] = c[i - 1] + this[i - 1].distanceTo(this[i]) }

/**
 * The part of this route from [from] to [to] metres along it, with the maneuvers in it. It starts with the maneuver
 * already in effect there, so the road and its remaining time are known from the first metre.
 */
fun Route.part(from: Double, to: Double = Double.MAX_VALUE): Route {
    val along = points.cumulative()
    val total = along.last()
    val end = to.coerceIn(0.0, total)
    val start = from.coerceIn(0.0, end)
    val inside = points.indices.filter { along[it] > start && along[it] < end }

    fun at(meters: Double): GeoPoint {
        val i = along.indexOfFirst { it >= meters }
        if (i < 0) return points.last()
        if (i == 0) return points.first()
        val span = along[i] - along[i - 1]
        return points[i - 1].lerp(points[i], if (span > 0) (meters - along[i - 1]) / span else 0.0)
    }
    val line = listOf(at(start)) + inside.map { points[it] } + at(end)

    fun position(index: Int) = along[index.coerceIn(0, along.lastIndex)]

    fun moved(index: Int): Int {
        val meters = position(index)
        return when {
            meters <= start -> 0
            meters >= end -> line.lastIndex
            else -> index - inside.first() + 1
        }
    }
    val current = maneuvers.indexOfLast { position(it.shapeIndex) <= start }.coerceAtLeast(0)
    val legs =
        maneuvers.mapIndexedNotNull { i, m ->
            val legStart = position(m.shapeIndex)
            val legEnd = maneuvers.getOrNull(i + 1)?.let { position(it.shapeIndex) } ?: total
            // The arrival belongs to the end of the route, not to a part that stops there earlier.
            if (i < current || (i > current && legStart >= end && end < total)) return@mapIndexedNotNull null
            val length = legEnd - legStart
            val left = (minOf(legEnd, end) - maxOf(legStart, start)).coerceAtLeast(0.0)
            val share = if (length > 0) left / length else 1.0
            m.copy(
                shapeIndex = moved(m.shapeIndex),
                exitShapeIndex = m.exitShapeIndex?.takeIf { position(it) > start }?.let(::moved),
                lengthMeters = m.lengthMeters * share,
                durationSeconds = m.durationSeconds * share,
            )
        }
    val timed = legs.any { it.durationSeconds > 0 }
    return copy(
        points = line,
        maneuvers = legs,
        lengthMeters = end - start,
        durationSeconds =
            if (timed) {
                legs.sumOf { it.durationSeconds }
            } else if (total > 0) {
                durationSeconds * (end - start) / total
            } else {
                0.0
            },
    )
}

/**
 * This route up to [at] metres, then [other], a route planned from that point on: one route to follow, without the
 * "depart" of [other] in the middle.
 */
fun Route.joined(at: Double, other: Route): Route {
    val head = part(0.0, at)
    val offset = head.points.size
    val depart = other.maneuvers.first()
    val last = head.maneuvers.last()
    return other.copy(
        points = head.points + other.points,
        maneuvers =
            head.maneuvers.dropLast(1) +
                last.copy(
                    lengthMeters = last.lengthMeters + depart.lengthMeters,
                    durationSeconds = last.durationSeconds + depart.durationSeconds,
                ) +
                other.maneuvers.drop(1).map { m ->
                    m.copy(shapeIndex = m.shapeIndex + offset, exitShapeIndex = m.exitShapeIndex?.plus(offset))
                },
        lengthMeters = head.lengthMeters + other.lengthMeters,
        durationSeconds = head.durationSeconds + other.durationSeconds,
        liveTraffic = liveTraffic && other.liveTraffic,
    )
}
