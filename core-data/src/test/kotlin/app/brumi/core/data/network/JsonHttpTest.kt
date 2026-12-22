package app.brumi.core.data.network

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import okio.GzipSink
import okio.GzipSource
import okio.buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class JsonHttpTest {
    private val server = MockWebServer()
    private val http = JsonHttp()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun answer() = server.enqueue(MockResponse(body = "{}"))

    private val url get() = server.url("/x").toString()

    @Test
    fun `a large body goes gzipped to a server that takes it`() =
        runTest {
            val body = """{"polyline":"${"abcdef".repeat(500)}"}"""
            answer()
            http.post(url, body, compress = true)
            val sent = server.takeRequest()
            assertEquals("gzip", sent.headers["Content-Encoding"])
            assertTrue(sent.bodySize < body.length / 2)
            val unpacked = GzipSource(Buffer().write(sent.body!!)).buffer().readUtf8()
            assertEquals(body, unpacked)
        }

    @Test
    fun `a small body, or one for another server, goes as it is`() =
        runTest {
            answer()
            http.post(url, "{}", compress = true)
            assertNull(server.takeRequest().headers["Content-Encoding"])
            answer()
            http.post(url, "x".repeat(5_000))
            assertNull(server.takeRequest().headers["Content-Encoding"])
        }

    @Test
    fun `asks for a gzipped answer and unpacks it`() =
        runTest {
            val packed = Buffer()
            GzipSink(packed).buffer().use { it.writeUtf8("""{"ok":"ja"}""") }
            server.enqueue(
                MockResponse
                    .Builder()
                    .addHeader("Content-Encoding", "gzip")
                    .body(packed)
                    .build(),
            )
            val answer = http.get(url)
            assertEquals("gzip", server.takeRequest().headers["Accept-Encoding"])
            assertEquals("ja", answer.jsonObject["ok"]!!.jsonPrimitive.content)
        }
}
