package app.brumi.server

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * The server's own Valhalla, reached inside the machine (not through the public address), for work the server
 * does itself: matching measurement sites and road data to Valhalla's edges and OSM ways.
 */
class Valhalla(
    private val baseUrl: String,
) {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

    /** One matched edge: Valhalla's GraphId, the OSM way, its length in metres and Valhalla's own speed. */
    data class Edge(val id: Long, val wayId: Long, val meters: Double, val kmh: Int)

    fun post(
        path: String,
        body: JsonObject,
    ): JsonObject? {
        val request =
            HttpRequest
                .newBuilder(URI("${baseUrl.trimEnd('/')}$path"))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) return null
        return Json.parseToJsonElement(response.body()).jsonObject
    }

    /** When the tiles were built (seconds), or null when Valhalla does not answer. */
    fun tilesetModified(): Long? {
        val request = HttpRequest.newBuilder(URI("${baseUrl.trimEnd('/')}/status")).timeout(Duration.ofSeconds(10)).build()
        val response = runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }.getOrNull() ?: return null
        if (response.statusCode() != 200) return null
        return runCatching {
            Json.parseToJsonElement(response.body()).jsonObject["tileset_last_modified"]?.jsonPrimitive?.longOrNull
        }.getOrNull()
    }

    /**
     * The car route from [from] to [to] (with headings when known, so it keeps to the right carriageway), as
     * an encoded polyline (precision 6).
     */
    fun route(
        from: LatLon,
        to: LatLon,
        fromHeading: Double? = null,
        toHeading: Double? = null,
    ): String? {
        fun loc(
            p: LatLon,
            heading: Double?,
        ) = buildJsonObject {
            put("lat", p.lat)
            put("lon", p.lon)
            heading?.let {
                put("heading", it.toInt())
                put("heading_tolerance", HEADING_TOLERANCE)
            }
        }
        val response =
            post(
                "/route",
                buildJsonObject {
                    put("locations", JsonArray(listOf(loc(from, fromHeading), loc(to, toHeading))))
                    put("costing", "auto")
                    put("directions_type", "none")
                },
            ) ?: return null
        return response["trip"]
            ?.jsonObject
            ?.get("legs")
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("shape")
            ?.jsonPrimitive
            ?.content
    }

    /**
     * The edges under a line. [exact] for a line Valhalla drew itself (`edge_walk`); otherwise the line is
     * map-matched (`map_snap`), for road data from another source.
     */
    fun edges(
        line: List<LatLon>,
        exact: Boolean,
    ): List<Edge>? {
        val body =
            buildJsonObject {
                put("shape", JsonArray(line.map { buildJsonObject { put("lat", it.lat); put("lon", it.lon) } }))
                put("costing", "auto")
                put("shape_match", if (exact) "edge_walk" else "map_snap")
                if (!exact) {
                    putJsonObject("trace_options") {
                        put("search_radius", SEARCH_RADIUS)
                    }
                }
                putJsonObject("filters") {
                    put(
                        "attributes",
                        JsonArray(listOf("edge.id", "edge.way_id", "edge.length", "edge.speed").map(::JsonPrimitive)),
                    )
                    put("action", "include")
                }
            }
        val response = runCatching { post("/trace_attributes", body) }.getOrNull() ?: return null
        return response["edges"]?.jsonArray?.mapNotNull { e ->
            val o = e.jsonObject
            Edge(
                id = o["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null,
                wayId = o["way_id"]?.jsonPrimitive?.longOrNull ?: 0,
                meters = (o["length"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0) * 1_000,
                kmh = o["speed"]?.jsonPrimitive?.content?.toDoubleOrNull()?.toInt() ?: 0,
            )
        }
    }

    private companion object {
        const val HEADING_TOLERANCE = 45
        const val SEARCH_RADIUS = 25
    }
}
