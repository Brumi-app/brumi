package app.brumi.core.data.routing

import app.brumi.core.data.network.ServiceException
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import app.brumi.core.model.VehicleType
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.cos

/** A route the driver can pick in the route preview. */
data class RouteChoice(
    val label: String,
    val route: Route,
    /** Which of the three standard choices this route is; more than one when they are the same route. */
    val preferences: Set<RoutePreference> = emptySet(),
)

/**
 * Plans the choices for the route preview: the fastest, the shortest, the economical and the scenic route (one choice when they
 * are the same route), a route without motorways when it differs and the driver does not
 * already avoid them, and one of the router's own alternatives. Curvy routes are planned apart, per level
 * ([curvy]), and offered only when they really differ from the fastest ([differs]).
 */
class RoutePlanner
    @Inject
    constructor(
        private val router: Router,
    ) {
        suspend fun choices(
            from: GeoPoint,
            to: Place,
            options: RouteOptions,
        ): List<RouteChoice> =
            coroutineScope {
                val main =
                    async {
                        router.routes(
                            from,
                            to,
                            options.copy(preference = RoutePreference.FASTEST),
                            alternates = 2,
                        )
                    }

                fun other(o: RouteOptions) =
                    async {
                        try {
                            router.route(from, to, o)
                        } catch (_: ServiceException) {
                            null
                        }
                    }
                val shortest = other(options.copy(preference = RoutePreference.SHORTEST))
                // No economical route for a lorry: Valhalla's lorry costs with distance weighing in give a longer
                // and slower route.
                val eco =
                    if (options.vehicle?.type ==
                        VehicleType.TRUCK
                    ) {
                        null
                    } else {
                        other(options.copy(preference = RoutePreference.ECO))
                    }
                val tourist = other(options.copy(preference = RoutePreference.TOURIST))
                val noMotorway = if (options.avoidMotorways) null else other(options.copy(avoidMotorways = true))
                combine(
                    main.await(),
                    noMotorway?.await(),
                    shortest.await(),
                    eco?.await(),
                    tourist.await(),
                )
            }

        /** Whether curvy routes can be planned at all (GraphHopper configured). */
        val curvyAvailable: Boolean get() = router.hasCurvy

        /** The curvy route at [level]; null without GraphHopper, for a vehicle with a size, or when it fails. */
        suspend fun curvy(
            from: GeoPoint,
            to: Place,
            options: RouteOptions,
            level: CurvyLevel,
        ): Route? {
            if (!router.hasCurvy || options.vehicle != null) return null
            return try {
                router.route(from, to, options.copy(preference = RoutePreference.CURVY, curvyLevel = level))
            } catch (_: ServiceException) {
                null
            }
        }

        companion object {
            /** Routes whose length differs less than this fraction count as the same route. */
            private const val SAME_ROUTE = 0.02

            /**
             * Kortste and Eco are offered only when they save at least this share of the distance of the fastest;
             * a few hundred metres are not worth a detour through a town (Hoogeveen–Groningen: 0,7 km on 61 km).
             */
            const val MIN_SAVING = 0.05

            /** A point further than this from the other route is on a different road. */
            private const val OFF_ROUTE_M = 60.0
            private const val SAMPLE_M = 100.0

            /** At least this share of the curvy route on other roads, or this much longer, is worth offering. */
            private const val DIFFERENT_SHARE = 0.2
            private const val LONGER_SHARE = 0.15

            /**
             * Whether [curvy] is a real other way than [fastest]: a fifth of it on other roads, or clearly longer.
             * Otherwise the curvy tab would only show the same route under another name.
             */
            fun differs(fastest: Route, curvy: Route): Boolean {
                if (curvy.lengthMeters > fastest.lengthMeters * (1 + LONGER_SHARE)) return true
                val samples = sample(curvy.points)
                if (samples.isEmpty() || fastest.points.size < 2) return false
                val off = samples.count { p -> distanceToLine(p, fastest.points) > OFF_ROUTE_M }
                return off >= samples.size * DIFFERENT_SHARE
            }

            /** Samples this far apart smooth out the small kinks in a road's geometry. */
            private const val CURVE_SAMPLE_M = 25.0

            /** A change of direction smaller than this between samples is a straight road, not a bend. */
            private const val STRAIGHT_DEG = 2.0

            /**
             * More than this between two samples is turning off at a junction, not a road that winds: it does not
             * count, so a detour through the side streets of an industrial estate is not "curvy".
             */
            private const val BEND_MAX_DEG = 40.0

            /** Two samples together turning more than this are a corner at a junction as well. */
            private const val CORNER_DEG = 60.0

            /** A curvy route must wind at least this much more than the fastest to be worth offering. */
            private const val MIN_WINDING_GAIN = 1.3

            /**
             * How winding [route] is: degrees of bend per kilometre, measured every [CURVE_SAMPLE_M]. Only the
             * road's own bends count; turning off at junctions ([BEND_MAX_DEG]) does not.
             */
            fun curviness(route: Route): Double {
                val samples = sample(route.points, CURVE_SAMPLE_M)
                if (samples.size < 3 || route.lengthMeters <= 0) return 0.0
                val bearings = samples.zipWithNext { a, b -> a.bearingTo(b) }
                // Signed: left negative, right positive.
                val turns = bearings.zipWithNext { a, b -> ((b - a) % 360 + 540) % 360 - 180 }

                // A corner can fall between two samples and split over both: together they are still a junction.
                fun sharp(i: Int) =
                    abs(turns[i]) > BEND_MAX_DEG ||
                        (i > 0 && abs(turns[i - 1] + turns[i]) > CORNER_DEG) ||
                        (i < turns.lastIndex && abs(turns[i] + turns[i + 1]) > CORNER_DEG)
                val degrees =
                    turns.indices.sumOf { i ->
                        if (abs(turns[i]) < STRAIGHT_DEG ||
                            sharp(i)
                        ) {
                            0.0
                        } else {
                            abs(turns[i])
                        }
                    }
                return degrees / (route.lengthMeters / 1000.0)
            }

            /** How many times as winding [curvy] is as [fastest]; null when the fastest has no bends at all. */
            private fun windingGain(fastest: Route, curvy: Route): Double? {
                val base = curviness(fastest)
                return if (base > 0) curviness(curvy) / base else null
            }

            /**
             * Whether [curvy] is worth offering next to [fastest]: another way ([differs]) that really winds more.
             * Bends that add nothing (only turns through side streets) are no choice.
             */
            fun worthOffering(fastest: Route, curvy: Route): Boolean {
                if (!differs(fastest, curvy)) return false
                val gain = windingGain(fastest, curvy) ?: return curviness(curvy) > 0
                return gain >= MIN_WINDING_GAIN
            }

            /**
             * "2,1× zo bochtig" against [fastest], or null when [curvy] is hardly more winding.
             */
            fun curvinessLabel(fastest: Route, curvy: Route): String? {
                val ratio = windingGain(fastest, curvy) ?: return null
                if (ratio < 1.1) return null
                return "${"%.1f".format(java.util.Locale.forLanguageTag("nl"), ratio)}× zo bochtig"
            }

            /** A point every [step] metres along [points]. */
            private fun sample(points: List<GeoPoint>, step: Double = SAMPLE_M): List<GeoPoint> {
                val out = mutableListOf<GeoPoint>()
                var next = 0.0
                var along = 0.0
                points.zipWithNext { a, b ->
                    val d = a.distanceTo(b)
                    while (d > 0 && next <= along + d) {
                        out += a.lerp(b, (next - along) / d)
                        next += step
                    }
                    along += d
                }
                return out
            }

            private fun distanceToLine(p: GeoPoint, line: List<GeoPoint>): Double =
                line
                    .zipWithNext { a, b ->
                        val k = cos(Math.toRadians(a.lat))
                        val bx = (b.lon - a.lon) * k
                        val by = b.lat - a.lat
                        val px = (p.lon - a.lon) * k
                        val py = p.lat - a.lat
                        val len2 = bx * bx + by * by
                        val t = if (len2 == 0.0) 0.0 else ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
                        p.distanceTo(a.lerp(b, t))
                    }.minOrNull() ?: Double.MAX_VALUE

            /**
             * Snelste, Kortste, Eco and Toeristisch (falling back to the fastest); standard routes that are the same become one
             * choice under the first name ("Snelste"). Kortste and Eco only count when they save [MIN_SAVING] of the
             * distance. Then the extras that differ from all of them.
             */
            fun combine(
                routes: List<Route>,
                noMotorway: Route?,
                shortest: Route? = null,
                eco: Route? = null,
                tourist: Route? = null,
            ): List<RouteChoice> {
                val fastest = routes.first()
                val result = mutableListOf<RouteChoice>()

                // Shorter by too little (or not at all): no choice of its own, the fastest does it.
                fun saves(r: Route?) = r?.takeIf { it.lengthMeters <= fastest.lengthMeters * (1 - MIN_SAVING) }

                fun same(a: Route, b: Route) = abs(a.lengthMeters - b.lengthMeters) <= a.lengthMeters * SAME_ROUTE

                fun isNew(r: Route) = result.none { same(it.route, r) }
                listOfNotNull(
                    RoutePreference.FASTEST to fastest,
                    RoutePreference.SHORTEST to (saves(shortest) ?: fastest),
                    RoutePreference.ECO to (saves(eco) ?: fastest),
                    RoutePreference.TOURIST to (tourist ?: fastest),
                ).forEach { (preference, route) ->
                    val i = result.indexOfFirst { same(it.route, route) }
                    if (i < 0) {
                        result += RouteChoice(preference.label, route, setOf(preference))
                    } else {
                        val merged = result[i].preferences + preference
                        result[i] = result[i].copy(label = label(merged), preferences = merged)
                    }
                }
                if (noMotorway != null && isNew(noMotorway)) result += RouteChoice("Zonder snelweg", noMotorway)
                routes.drop(1).firstOrNull(::isNew)?.let { result += RouteChoice("Alternatief", it) }
                return result
            }

            /** The first of the standard names: the same route as the fastest is just "Snelste". */
            private fun label(preferences: Set<RoutePreference>): String =
                RoutePreference.entries.first { it in preferences }.label
        }
    }
