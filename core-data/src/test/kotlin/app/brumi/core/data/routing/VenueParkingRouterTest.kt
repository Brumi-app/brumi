package app.brumi.core.data.routing

import app.brumi.core.data.network.ServiceException
import app.brumi.core.data.search.PlaceCategory
import app.brumi.core.data.search.PlaceSearch
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import app.brumi.core.model.Route
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VenueParkingRouterTest {
    /** The Jumbo in Hoogeveen, and the car parks around it as the search finds them. */
    private val jumbo = Place("Jumbo", "Tamboerpassage 1, Hoogeveen", GeoPoint(52.7271236, 6.4795981))
    private val marktZuid = Place("Markt Zuid", "Markt", GeoPoint(52.7277411, 6.4799927))
    private val marktNoord = Place("Markt Noord", "Markt", GeoPoint(52.7284744, 6.4801573))
    private val far = Place("P+R Stationsplein", "", GeoPoint(52.732433, 6.4719452))
    private val home = Place("Thuis", "Schutstraat 3", GeoPoint(52.72, 6.47))
    private val from = GeoPoint(52.735, 6.46)

    private class FakeRouter : Router {
        val asked = mutableListOf<GeoPoint>()

        override suspend fun routes(
            from: GeoPoint,
            to: Place,
            options: RouteOptions,
            heading: Double?,
            alternates: Int,
        ): List<Route> {
            asked += to.point
            return listOf(Route(listOf(from, to.point), emptyList(), 1_000.0, 120.0, to))
        }
    }

    private class FakeSearch(
        val venues: Set<GeoPoint>,
        val parking: List<Place>,
        val fail: Boolean = false,
    ) : PlaceSearch {
        var lookups = 0

        override suspend fun search(query: String, near: GeoPoint?) = emptyList<Place>()

        override suspend fun nearby(category: PlaceCategory, near: GeoPoint, limit: Int): List<Place> {
            lookups++
            if (fail) throw ServiceException("Zoeken lukt niet")
            return parking
        }

        override suspend fun reverse(point: GeoPoint): Place? = null

        override suspend fun isVenue(point: GeoPoint) = point in venues
    }

    @Test
    fun `a trip to a shop ends on the car park in front of it, the shop stays the destination`() =
        runBlocking {
            val inner = FakeRouter()
            val router = VenueParkingRouter(inner, FakeSearch(setOf(jumbo.point), listOf(far, marktNoord, marktZuid)))

            val route = router.route(from, jumbo)

            assertEquals(listOf(marktZuid.point), inner.asked)
            assertEquals(jumbo, route.destination)
            assertEquals(marktZuid, route.parking)
        }

    @Test
    fun `a reroute keeps the same car park without searching again`() =
        runBlocking {
            val search = FakeSearch(setOf(jumbo.point), listOf(marktZuid))
            val router = VenueParkingRouter(FakeRouter(), search)

            router.route(from, jumbo)
            router.route(GeoPoint(52.73, 6.47), jumbo, heading = 90.0)

            assertEquals(1, search.lookups)
        }

    @Test
    fun `an address, a venue without a car park near it, or a failed search go to the point itself`() =
        runBlocking {
            val inner = FakeRouter()
            VenueParkingRouter(inner, FakeSearch(setOf(jumbo.point), listOf(marktZuid))).route(from, home)
            VenueParkingRouter(inner, FakeSearch(setOf(jumbo.point), listOf(far))).route(from, jumbo)
            val failed = VenueParkingRouter(inner, FakeSearch(setOf(jumbo.point), emptyList(), fail = true))
            val route = failed.route(from, jumbo)

            assertEquals(listOf(home.point, jumbo.point, jumbo.point), inner.asked)
            assertNull(route.parking)
        }

    @Test
    fun `a car park named after the venue comes first, one for staff or other customers never`() {
        val own = Place("Parkeerplaats Jumbo", "", GeoPoint(52.7280, 6.4790))
        val staff = Place("Personeel", "", GeoPoint(52.7272, 6.4796))
        val other = Place("Klanten Jumper", "", GeoPoint(52.7272, 6.4797))

        assertEquals(own, VenueParkingRouter.choose(jumbo, listOf(marktZuid, own, staff)))
        assertEquals(marktZuid, VenueParkingRouter.choose(jumbo, listOf(staff, other, marktZuid)))
        assertNull(VenueParkingRouter.choose(jumbo, listOf(staff, far)))
    }
}
