package app.brumi.core.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/** Server addresses, set per build (see app-phone/build.gradle.kts). */
data class ServiceEndpoints(
    val tilesUrl: String,
    val glyphsUrl: String,
    val photonUrl: String,
    val valhallaUrl: String,
    /** The Brumi server (reports, traffic); empty when there is none, which turns those features off. */
    val brumiUrl: String = "",
    /** GraphHopper for curvy routes; empty when the server has none, and curvy routes are then scenic ones. */
    val curvyUrl: String = "",
)

/** Thrown when a server cannot be reached or answers with an error. The message is shown to the user. */
class ServiceException(message: String, cause: Throwable? = null, val status: Int? = null) : IOException(message, cause)

/**
 * Small JSON-over-HTTP helper. Sends no personal data: a generic user agent and only the
 * coordinates or text needed for the request.
 */
class JsonHttp(
    private val client: OkHttpClient = defaultClient(),
) {
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): JsonElement =
        call(
            Request
                .Builder()
                .url(url)
                .get()
                .build(),
            headers,
        )

    suspend fun post(url: String, body: String, headers: Map<String, String> = emptyMap()): JsonElement =
        call(
            Request
                .Builder()
                .url(url)
                .post(body.toRequestBody(JSON))
                .build(),
            headers,
        )

    suspend fun delete(url: String, headers: Map<String, String> = emptyMap()): JsonElement =
        call(
            Request
                .Builder()
                .url(url)
                .delete()
                .build(),
            headers,
        )

    private suspend fun call(request: Request, headers: Map<String, String> = emptyMap()): JsonElement {
        val builder = request.newBuilder().header("User-Agent", USER_AGENT)
        headers.forEach { (k, v) -> builder.header(k, v) }
        val response =
            try {
                client.newCall(builder.build()).await()
            } catch (e: IOException) {
                throw ServiceException("Geen verbinding met de server", e)
            }
        return withContext(Dispatchers.IO) {
            response.use {
                val text = it.body.string()
                if (!it.isSuccessful) {
                    // The Brumi server explains a refusal in Dutch: {"error": "..."}.
                    val reason =
                        runCatching {
                            Json
                                .parseToJsonElement(
                                    text,
                                ).jsonObject["error"]
                                ?.jsonPrimitive
                                ?.content
                        }.getOrNull()
                    throw ServiceException(reason ?: "Server antwoordt met fout ${it.code}", status = it.code)
                }
                if (text.isBlank()) return@use JsonNull
                try {
                    Json.parseToJsonElement(text)
                } catch (e: IllegalArgumentException) {
                    throw ServiceException("Onverwacht antwoord van de server", e)
                }
            }
        }
    }

    companion object {
        const val USER_AGENT = "Brumi/0.1 (Android navigation app)"
        private val JSON = "application/json".toMediaType()

        fun defaultClient(): OkHttpClient =
            OkHttpClient
                .Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
    }
}

/**
 * Runs the call without blocking a thread, and cancels it when the coroutine is cancelled: a search replaced by the
 * next letter typed, or a screen that closes, no longer waits for or downloads an answer nobody reads.
 */
internal suspend fun Call.await(): Response =
    suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onResponse(call: Call, response: Response) {
                    cont.resume(response) { _, value, _ -> value.close() }
                }

                override fun onFailure(call: Call, e: IOException) {
                    cont.resumeWithException(e)
                }
            },
        )
    }
