package app.brumi.trip

import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.places.PlacesFeed
import app.brumi.core.data.routing.RouteOptions
import app.brumi.core.data.routing.Router
import app.brumi.core.data.settings.SettingsRepository
import app.brumi.core.model.Connector
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.MapPlace
import app.brumi.core.model.Place
import app.brumi.core.model.PlaceKind
import app.brumi.core.model.Route
import app.brumi.core.model.VehicleEnergy
import app.brumi.core.navigation.EnergyPlanner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The car's energy as Android Auto reports it (battery or tank, range, plugs). Without a car: the developer's
 * pretend electric car, or nothing. Kept in memory only.
 */
@Singleton
class VehicleEnergyStore
    @Inject
    constructor(settings: SettingsRepository) {
        private val reported = MutableStateFlow<VehicleEnergy?>(null)

        /** Called by the car screen whenever the car reports new values; null when it stops reporting. */
        fun report(energy: VehicleEnergy?) {
            reported.value = energy
        }

        val energy: Flow<VehicleEnergy?> =
            combine(reported, settings.settings.map { it.testRangeKm }.distinctUntilChanged()) { car, test ->
                car?.takeIf { it.rangeMeters != null } ?: test.takeIf { it > 0 }?.let(::pretend)
            }.distinctUntilChanged()

        suspend fun now(): VehicleEnergy? = energy.first()

        private fun pretend(km: Int) =
            VehicleEnergy(
                electric = true,
                percent = (km / PRETEND_FULL_KM * 100).coerceAtMost(100.0),
                rangeMeters = km * 1000.0,
                connectors = setOf(Connector.TYPE2, Connector.CCS2),
            )

        private companion object {
            const val PRETEND_FULL_KM = 400.0
        }
    }

/** A planned charging or fuel stop: the place to drive to and what is known about it. */
data class EnergyStop(val place: Place, val info: MapPlace, val alongMeters: Double) {
    /** "Fastned · 300 kW · € 0,59/kWh" or "Shell". */
    val label: String get() = listOfNotNull(place.name, info.summary).joinToString(" · ")
}

/**
 * Plans charging or fuel stops for a route, following [EnergyPlanner]: each stop within the usable range from
 * the last one, the best candidate near the route, and only when its detour is at most 10 minutes (checked with
 * the router).
 */
@Singleton
class EnergyStops
    @Inject
    constructor(
        private val places: PlacesFeed,
        private val router: Router,
    ) {
        /**
         * Stops for [route] from its start, given [energy] there. [userStops] are the driver's own stops, kept in
         * the route. Returns the stops in driving order (empty when none are needed or none fit).
         */
        suspend fun plan(
            route: Route,
            energy: VehicleEnergy,
            options: RouteOptions,
            userStops: List<Place>,
        ): List<EnergyStop> {
            if (!places.available) throw ServiceException("Geen Brumi-server ingesteld")
            val from = route.points.first()
            val stops = mutableListOf<EnergyStop>()
            var at = 0.0
            var e = energy
            var duration = route.durationSeconds
            while (EnergyPlanner.needsStop(e, route.lengthMeters - at) && stops.size < MAX_STOPS) {
                val w = EnergyPlanner.window(e) ?: break
                val window = (at + w.start)..(at + w.endInclusive)
                val kind = if (energy.electric) PlaceKind.CHARGING else PlaceKind.FUEL
                val ranked =
                    EnergyPlanner.rank(
                        places.along(route.points, kind, window.start, window.endInclusive),
                        energy,
                        window,
                    )
                var chosen: Pair<EnergyStop, Double>? = null
                for (c in ranked.take(TRIES)) {
                    val stop = EnergyStop(placeOf(c.place), c.place, c.alongMeters)
                    val via = ordered(route, userStops, stops + stop)
                    val withStop =
                        try {
                            router.route(from, route.destination, options.copy(via = via))
                        } catch (_: ServiceException) {
                            continue
                        }
                    if (withStop.durationSeconds - duration <= EnergyPlanner.MAX_DETOUR_S) {
                        chosen = stop to withStop.durationSeconds
                        break
                    }
                }
                val (stop, d) = chosen ?: break
                stops += stop
                duration = d
                at = stop.alongMeters
                e = EnergyPlanner.afterStop(energy)
            }
            return stops
        }

        companion object {
            private const val MAX_STOPS = 4
            private const val TRIES = 4

            fun placeOf(p: MapPlace): Place =
                Place(
                    name = p.name ?: if (p.kind == PlaceKind.CHARGING) "Laadpunt" else "Tankstation",
                    detail = p.summary ?: if (p.kind == PlaceKind.CHARGING) "Laadstop" else "Tankstop",
                    point = p.point,
                )

            /**
             * The driver's stops in the driver's own order, with each energy stop put in where the route passes it:
             * before the first stop that lies further along.
             */
            fun ordered(route: Route, userStops: List<Place>, energy: List<EnergyStop>): List<Place> {
                val along = alongOf(route)
                val list = userStops.map { it to along(it.point) }.toMutableList()
                energy.sortedBy { it.alongMeters }.forEach { e -> list.insertAlong(e.place, e.alongMeters) }
                return list.map { it.first }
            }

            /** [stops] with [place] put in where [route] passes it, without changing the order of the others. */
            fun withStop(route: Route, stops: List<Place>, place: Place): List<Place> {
                val along = alongOf(route)
                val list = stops.map { it to along(it.point) }.toMutableList()
                list.insertAlong(place, along(place.point))
                return list.map { it.first }
            }

            private fun MutableList<Pair<Place, Double>>.insertAlong(place: Place, at: Double) {
                val i = indexOfFirst { it.second > at }
                add(if (i < 0) size else i, place to at)
            }

            /** The rest of [route] from [along] metres, for planning stops from where the car is now. */
            fun rest(route: Route, along: Double): Route {
                var i = 0
                var d = 0.0
                while (i < route.points.lastIndex && d < along) {
                    d += route.points[i].distanceTo(route.points[i + 1])
                    i++
                }
                val left = (route.lengthMeters - along).coerceAtLeast(0.0)
                val share = if (route.lengthMeters > 0) left / route.lengthMeters else 0.0
                return route.copy(
                    points = route.points.drop(i).ifEmpty { listOf(route.points.last()) },
                    maneuvers = emptyList(),
                    lengthMeters = left,
                    durationSeconds = route.durationSeconds * share,
                )
            }

            /** Distance along [route] of the route point nearest to a place. */
            fun alongOf(route: Route): (GeoPoint) -> Double {
                val cumulative = DoubleArray(route.points.size)
                for (i in 1 until route.points.size) {
                    cumulative[i] =
                        cumulative[i - 1] + route.points[i - 1].distanceTo(route.points[i])
                }
                return { p ->
                    route.points.indices
                        .minByOrNull { route.points[it].distanceTo(p) }
                        ?.let { cumulative[it] }
                        ?: 0.0
                }
            }
        }
    }
