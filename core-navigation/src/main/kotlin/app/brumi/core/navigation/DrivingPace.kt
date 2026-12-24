package app.brumi.core.navigation

/**
 * How the driver's own pace compares with the planned times, on the motorway and elsewhere apart: who drives
 * through town quickly does not go faster on the motorway. Lives as long as the trip, on the phone only.
 *
 * On the safe side, as the driver would rather arrive a little early than late: time lost counts in full, time won
 * only for a part ([WON_SHARE]), and both within bounds. The plan itself keeps weighing in ([PLAN_SECONDS]), so the
 * arrival time does not jump about at the start or after one red light.
 */
class DrivingPace {
    private class Track {
        var planned = 0.0
        var actual = 0.0
    }

    private val motorway = Track()
    private val elsewhere = Track()

    private fun track(onMotorway: Boolean) = if (onMotorway) motorway else elsewhere

    /** A stretch planned at [plannedSeconds] took [actualSeconds]. */
    fun drove(
        plannedSeconds: Double,
        actualSeconds: Double,
        onMotorway: Boolean,
    ) {
        if (plannedSeconds < 0 || actualSeconds <= 0) return
        val t = track(onMotorway)
        t.planned += plannedSeconds
        t.actual += actualSeconds
        // What was long ago fades, so the last [MEMORY_SECONDS] or so count.
        if (t.planned > MEMORY_SECONDS) {
            t.actual *= MEMORY_SECONDS / t.planned
            t.planned = MEMORY_SECONDS
        }
    }

    /** What to multiply the planned time ahead with: 1 is as planned, 1.1 is 10% slower. */
    fun factor(onMotorway: Boolean): Double {
        val t = track(onMotorway)
        val ratio = (t.actual + PLAN_SECONDS) / (t.planned + PLAN_SECONDS)
        val careful = if (ratio < 1) 1 - (1 - ratio) * WON_SHARE else ratio
        return careful.coerceIn(FASTEST, SLOWEST)
    }

    companion object {
        /** The plan weighs as much as this many seconds of driving. */
        const val PLAN_SECONDS = 300.0
        const val MEMORY_SECONDS = 1_200.0
        const val WON_SHARE = 0.6
        const val FASTEST = 0.85
        const val SLOWEST = 1.3
    }
}
