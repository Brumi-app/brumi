package app.brumi.core.data.routing

import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.search.PlaceCategory
import app.brumi.core.data.search.PlaceSearch
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import kotlin.coroutines.cancellation.CancellationException

/**
 * Ends a trip to a shop, restaurant or other venue on a car park near it. The routing server ends a route on the
 * road nearest to the destination's point, and for a shop that is often the service road behind or under the
 * building (the Jumbo in Hoogeveen: the delivery road into the shopping centre). When the destination is a venue
 * ([PlaceSearch.isVenue]) and a car park lies within walking distance, the route goes there instead; the trip's
 * destination stays the venue ([Route.parking]). Without a car park near it, or when the search fails, the route
 * goes to the venue itself, as before.
 */
class VenueParkingRouter(
    private val router: Router,
    private val search: PlaceSearch,
) : Router {
    /** The car park per destination, null for none, so a reroute does not search again and keeps the same one. */
    private val chosen =
        object : LinkedHashMap<GeoPoint, Place?>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<GeoPoint, Place?>) = size > CACHE_SIZE
        }

    override suspend fun routes(
        from: GeoPoint,
        to: Place,
        options: RouteOptions,
        heading: Double?,
        alternates: Int,
    ): List<Route> {
        val parking = parkingFor(to) ?: return router.routes(from, to, options, heading, alternates)
        val routes =
            try {
                router.routes(from, to.copy(point = parking.point), options, heading, alternates)
            } catch (_: ServiceException) {
                return router.routes(from, to, options, heading, alternates)
            }
        return routes.map { it.copy(destination = to, parking = parking) }
    }

    override val hasCurvy: Boolean get() = router.hasCurvy

    override suspend fun roadDistances(from: GeoPoint, to: List<GeoPoint>): List<Int?> = router.roadDistances(from, to)

    private suspend fun parkingFor(to: Place): Place? {
        synchronized(chosen) { if (to.point in chosen) return chosen[to.point] }
        val found =
            try {
                if (search.isVenue(to.point)) {
                    choose(to, search.nearby(PlaceCategory.PARKING, to.point, limit = CANDIDATES))
                } else {
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Not remembered: the next route tries again.
                return null
            }
        synchronized(chosen) { chosen[to.point] = found }
        return found
    }

    internal companion object {
        /** As far as the driver is sent to walk: a few minutes. */
        const val MAX_WALK_M = 250.0
        private const val CANDIDATES = 8
        private const val CACHE_SIZE = 20

        /** Car parks that are not for the venue's visitors, by their name. */
        private val NOT_FOR_VISITORS =
            listOf(
                "priv",
                "personeel",
                "medewerker",
                "vergunning",
                "bewoner",
                "klanten",
                "mitarbeiter",
                "anwohner",
                "kunden",
                "personnel",
                "residents",
            )

        /**
         * The car park for [venue] among [candidates]: one named after it ("Jumbo") first, then the nearest. Only
         * within [MAX_WALK_M], and not one for staff, residents or another shop's customers.
         */
        fun choose(venue: Place, candidates: List<Place>): Place? {
            val own = venue.name.trim().lowercase()

            fun namedAfterVenue(p: Place) = own.length >= 2 && own in p.name.lowercase()
            val near =
                candidates
                    .filter { it.point.distanceTo(venue.point) <= MAX_WALK_M }
                    .filter { p -> namedAfterVenue(p) || NOT_FOR_VISITORS.none { it in p.name.lowercase() } }
                    .sortedBy { it.point.distanceTo(venue.point) }
            return near.firstOrNull(::namedAfterVenue) ?: near.firstOrNull()
        }
    }
}
