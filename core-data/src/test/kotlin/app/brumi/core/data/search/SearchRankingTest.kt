package app.brumi.core.data.search

import app.brumi.core.data.network.JsonHttp
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRankingTest {
    private val hoogeveen = GeoPoint(52.7234, 6.4757)

    private fun hit(name: String, detail: String, lat: Double, lon: Double, settlement: Boolean = false) =
        Hit(Place(name, detail, GeoPoint(lat, lon)), settlement)

    @Test
    fun `a chain lists its nearest branch first`() {
        val places =
            rank(
                "jumbo",
                listOf(
                    hit("Jumbo", "Zuidwolde", 52.6757755, 6.4282976),
                    hit("Jumbo", "Meppel", 52.697298, 6.1956876),
                    hit("Jumbo", "Hoogeveen", 52.7271236, 6.4795981),
                ),
                hoogeveen,
            )

        assertEquals(listOf("Hoogeveen", "Zuidwolde", "Meppel"), places.map { it.detail })
    }

    @Test
    fun `a city comes before a street named after it around the corner`() {
        val places =
            rank(
                "Utrecht",
                listOf(
                    hit("Utrechtselaan", "Stadskanaal", 52.99, 6.95),
                    hit("Utrecht", "Borculo", 52.11, 6.52),
                    hit("Utrecht Centraal", "Utrecht", 52.0894, 5.1100),
                    hit("Utrecht", "Nederland", 52.0907, 5.1214, settlement = true),
                ),
                hoogeveen,
            )

        assertEquals(
            listOf(
                "Utrecht" to "Nederland",
                "Utrecht" to "Borculo",
                "Utrecht Centraal" to "Utrecht",
                "Utrechtselaan" to "Stadskanaal",
            ),
            places.map { it.name to it.detail },
        )
    }

    @Test
    fun `a name and a town together find the branch in that town`() {
        val places =
            rank(
                "Jumbo Hoogeveen",
                listOf(
                    hit("Hoogeveenseweg", "Pesse", 52.77, 6.45),
                    hit("Jumbo", "Tamboerpassage 1, 7902 GK Hoogeveen", 52.7271236, 6.4795981),
                ),
                hoogeveen,
            )

        assertEquals("Jumbo", places.first().name)
    }

    @Test
    fun `names compare without case, accents or punctuation`() {
        assertEquals("gualtherie van weezel", normalized("Gualthérie-van  Weezel"))
    }

    @Test
    fun `shops and restaurants are venues, fuel stations, car parks and addresses not`() {
        assertTrue(OsmKind("shop", "supermarket").isVenue)
        assertTrue(OsmKind("amenity", "restaurant").isVenue)
        assertFalse(OsmKind("amenity", "fuel").isVenue)
        assertFalse(OsmKind("amenity", "parking").isVenue)
        assertFalse(OsmKind("place", "house").isVenue)
        assertFalse(OsmKind("highway", "residential").isVenue)
    }

    @Test
    fun `a venue is only the object at the point itself`() =
        runTest {
            MockWebServer().use { server ->
                server.start()
                val search = PhotonPlaceSearch(server.url("/").toString(), JsonHttp())
                server.enqueue(
                    MockResponse.Builder().body(feature(6.4795981, 52.7271236, "shop", "supermarket")).build(),
                )
                assertTrue(search.isVenue(GeoPoint(52.7271236, 6.4795981)))
                // The shop next door is no reason to park a home elsewhere.
                server.enqueue(
                    MockResponse.Builder().body(feature(6.4795981, 52.7271236, "shop", "supermarket")).build(),
                )
                assertFalse(search.isVenue(GeoPoint(52.7272, 6.4797)))
                server.enqueue(MockResponse.Builder().body(feature(6.4795981, 52.7271236, "place", "house")).build())
                assertFalse(search.isVenue(GeoPoint(52.7271236, 6.4795981)))
            }
        }

    private fun feature(lon: Double, lat: Double, key: String, value: String) =
        """
        {"type":"FeatureCollection","features":[{"geometry":{"type":"Point","coordinates":[$lon,$lat]},
         "properties":{"name":"Jumbo","osm_key":"$key","osm_value":"$value","countrycode":"NL"}}]}
        """.trimIndent()
}
