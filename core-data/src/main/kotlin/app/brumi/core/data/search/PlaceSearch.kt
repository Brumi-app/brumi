package app.brumi.core.data.search

import app.brumi.core.data.network.JsonHttp
import app.brumi.core.data.network.ServiceException
import app.brumi.core.model.Country
import app.brumi.core.model.GeoPoint
import app.brumi.core.model.Place
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.text.Normalizer

/** Place categories for the quick picks and stops along the route. */
enum class PlaceCategory(val label: String, val iconKey: String, internal val osmTag: String) {
    FUEL("Tanken", "fuel", "amenity.fuel"),
    CHARGING("Laden", "charge", "amenity.charging_station"),
    PARKING("Parkeren", "parking", "amenity.parking"),
}

interface PlaceSearch {
    /** Places matching [query], nearest to [near] first when given. */
    suspend fun search(query: String, near: GeoPoint?): List<Place>

    /** Places of [category] near [near], nearest first. */
    suspend fun nearby(category: PlaceCategory, near: GeoPoint, limit: Int = 10): List<Place>

    /** The address at [point] ("Stationsweg 12"), or null when nothing is known there. */
    suspend fun reverse(point: GeoPoint): Place?

    /**
     * Whether [point] is a shop, restaurant, office or other venue (as a search result gives it): a place to walk
     * into, not to drive into, so a trip there ends on a car park near it.
     */
    suspend fun isVenue(point: GeoPoint): Boolean = false
}

/** Search with a Photon server (OpenStreetMap data), limited to the v1 region. */
class PhotonPlaceSearch(
    private val baseUrl: String,
    private val http: JsonHttp,
) : PlaceSearch {
    /**
     * Two searches at once: the usual one, which finds a city or a well-known place however far, and one close to
     * [near], which finds the supermarket around the corner that a nationwide search misses among its namesakes.
     * The answers are ranked by how well the name matches, and within that by distance ([rank]).
     */
    override suspend fun search(query: String, near: GeoPoint?): List<Place> {
        if (query.isBlank()) return emptyList()
        val base = "${baseUrl.trimEnd('/')}/api?q=${URLEncoder.encode(query.trim(), "UTF-8")}&bbox=$REGION_BBOX"
        return coroutineScope {
            val wide = async { hits("$base&limit=$WIDE_LIMIT" + (near?.let { "&lat=${it.lat}&lon=${it.lon}" } ?: "")) }
            val local =
                near?.let {
                    async {
                        try {
                            hits(
                                "$base&limit=$LOCAL_LIMIT&lat=${it.lat}&lon=${it.lon}" +
                                    "&zoom=$LOCAL_ZOOM&location_bias_scale=$LOCAL_BIAS",
                            )
                        } catch (_: ServiceException) {
                            emptyList()
                        }
                    }
                }
            rank(query, local?.await().orEmpty() + wide.await(), near)
                .distinctBy { it.name + it.detail }
                .take(MAX_RESULTS)
        }
    }

    private suspend fun hits(url: String): List<Hit> =
        http
            .get(url)
            .jsonObject["features"]
            ?.jsonArray
            .orEmpty()
            .mapNotNull { f -> parse(f.jsonObject)?.let { Hit(it, settlement = kind(f.jsonObject).isSettlement) } }

    override suspend fun nearby(category: PlaceCategory, near: GeoPoint, limit: Int): List<Place> {
        val url =
            "${baseUrl.trimEnd('/')}/api?include=osm.${category.osmTag}&limit=$limit" +
                "&lat=${near.lat}&lon=${near.lon}&location_bias_scale=0.1&zoom=15&bbox=$REGION_BBOX"
        val features = http.get(url).jsonObject["features"]?.jsonArray ?: return emptyList()
        return features
            .mapNotNull { parse(it.jsonObject, fallbackName = category.label) }
            .sortedBy { it.point.distanceTo(near) }
    }

    override suspend fun reverse(point: GeoPoint): Place? {
        val url = "${baseUrl.trimEnd('/')}/reverse?limit=1&lat=${point.lat}&lon=${point.lon}"
        val feature =
            http
                .get(url)
                .jsonObject["features"]
                ?.jsonArray
                ?.firstOrNull() ?: return null
        // Keep the chosen point itself: the nearest address may be a few metres away.
        return parse(feature.jsonObject)?.copy(point = point)
    }

    override suspend fun isVenue(point: GeoPoint): Boolean {
        val url = "${baseUrl.trimEnd('/')}/reverse?limit=1&radius=$VENUE_RADIUS_KM&lat=${point.lat}&lon=${point.lon}"
        val feature =
            http
                .get(url)
                .jsonObject["features"]
                ?.jsonArray
                ?.firstOrNull()
                ?.jsonObject ?: return false
        // Only the object itself, as search gave it: a home next to a shop is no shop.
        val at = parse(feature)?.point ?: return false
        return at.distanceTo(point) <= SAME_OBJECT_M && kind(feature).isVenue
    }

    /** The OpenStreetMap key and value of a result ("shop", "supermarket"). */
    private fun kind(feature: JsonObject): OsmKind {
        val p = feature["properties"]?.jsonObject
        return OsmKind(
            p
                ?.get("osm_key")
                ?.jsonPrimitive
                ?.contentOrNull
                .orEmpty(),
            p
                ?.get("osm_value")
                ?.jsonPrimitive
                ?.contentOrNull
                .orEmpty(),
        )
    }

    private fun parse(feature: JsonObject, fallbackName: String? = null): Place? {
        val coords = feature["geometry"]?.jsonObject?.get("coordinates")?.jsonArray ?: return null
        val p = feature["properties"]?.jsonObject ?: return null

        fun prop(name: String) = p[name]?.jsonPrimitive?.contentOrNull
        val street = listOfNotNull(prop("street"), prop("housenumber")).joinToString(" ").ifBlank { null }
        val name = prop("name") ?: street ?: fallbackName ?: return null
        val detail =
            listOfNotNull(
                street.takeIf { it != name },
                listOfNotNull(prop("postcode"), prop("city")).joinToString(" ").ifBlank { null }.takeIf { it != name },
                prop("country"),
            ).joinToString(", ")
        val country =
            when (prop("countrycode")?.uppercase()) {
                "NL" -> Country.NL
                "BE" -> Country.BE
                "LU" -> Country.LU
                "DE" -> Country.DE
                else -> Country.OTHER
            }
        return Place(name, detail, GeoPoint(coords[1].jsonPrimitive.double, coords[0].jsonPrimitive.double), country)
    }

    companion object {
        /** Netherlands, Belgium, Luxembourg and Germany: minLon,minLat,maxLon,maxLat. */
        const val REGION_BBOX = "2.5,49.4,15.1,55.1"

        private const val WIDE_LIMIT = 10

        /** Enough for every branch of a chain in the region around the driver. */
        private const val LOCAL_LIMIT = 20

        /** Photon's radius around the point: zoom 12 is a town and its villages (about 20 km). */
        private const val LOCAL_ZOOM = 12

        /** How much prominence still counts in the local search (0: none, Photon's default 0.2). */
        private const val LOCAL_BIAS = 0.1
        private const val MAX_RESULTS = 15

        private const val VENUE_RADIUS_KM = 0.05

        /** A search result's point and the reverse answer for it are the same object. */
        private const val SAME_OBJECT_M = 5.0
    }
}

/** A search result with what [rank] needs to know about it. */
internal class Hit(val place: Place, val settlement: Boolean = false)

internal data class OsmKind(val key: String, val value: String) {
    val isSettlement: Boolean get() = key == "place" && value in SETTLEMENTS

    /**
     * Places to walk into: shops, restaurants, offices, doctors, museums. Not what you drive onto yourself: a
     * fuel or charging station, a car park, a car wash, a ferry, a campsite.
     */
    val isVenue: Boolean
        get() =
            when (key) {
                "shop", "office", "craft", "healthcare" -> true
                "amenity" -> value !in DRIVE_IN_AMENITIES
                "tourism" -> value !in DRIVE_IN_TOURISM
                "leisure" -> value !in setOf("marina", "slipway", "nature_reserve", "park")
                else -> false
            }

    private companion object {
        val SETTLEMENTS = setOf("city", "town", "village", "hamlet", "suburb", "borough", "quarter", "municipality")
        val DRIVE_IN_AMENITIES =
            setOf(
                "parking",
                "parking_entrance",
                "parking_space",
                "fuel",
                "charging_station",
                "car_wash",
                "car_rental",
                "car_sharing",
                "vehicle_inspection",
                "ferry_terminal",
                "motorcycle_parking",
                "bicycle_parking",
                "recycling",
                "waste_disposal",
            )
        val DRIVE_IN_TOURISM = setOf("camp_site", "caravan_site", "picnic_site", "viewpoint")
    }
}

/**
 * Search results in the order the driver wants them: first how well the name matches [query] (the name itself, a
 * city before anything else of that name; then a name that starts with it as a word, then one that starts with it,
 * then one where every word appears in the name or address), and within each of those the nearest to [near]
 * first. So "Jumbo" lists the nearest Jumbo first, while "Utrecht" still finds the city before the Utrechtseweg
 * around the corner. Without [near], the server's order stays within each step.
 */
internal fun rank(query: String, hits: List<Hit>, near: GeoPoint?): List<Place> {
    val q = normalized(query)
    val words = q.split(' ').filter { it.isNotEmpty() }

    fun step(h: Hit): Int {
        val name = normalized(h.place.name)
        return when {
            name == q && h.settlement -> 0
            name == q -> 1
            name.startsWith("$q ") -> 2
            name.startsWith(q) -> 3
            words.all { it in normalized(h.place.name + " " + h.place.detail) } -> 4
            else -> 5
        }
    }
    return hits
        .withIndex()
        .sortedWith(
            compareBy<IndexedValue<Hit>> { step(it.value) }
                .thenBy {
                    near?.let { n ->
                        it.value.place.point
                            .distanceTo(n)
                    } ?: it.index.toDouble()
                },
        ).map { it.value.place }
}

/** Lower case, without accents or punctuation, single spaces: "Gualthérie-van  Weezel" is "gualtherie van weezel". */
internal fun normalized(text: String): String =
    Normalizer
        .normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(ACCENTS, "")
        .replace(NOT_WORD, " ")
        .trim()
        .replace(SPACES, " ")

private val ACCENTS = Regex("\\p{Mn}+")
private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
private val SPACES = Regex(" +")
