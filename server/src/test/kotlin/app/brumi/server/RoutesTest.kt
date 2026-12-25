package app.brumi.server

import app.brumi.server.reports.MemoryReportStore
import app.brumi.server.reports.ReportDto
import app.brumi.server.reports.ReportService
import app.brumi.server.traffic.TrafficService
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.basicAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RoutesTest {
    private fun test(block: suspend ApplicationTestBuilder.() -> Unit) =
        testApplication {
            val config = ServerConfig(adminPassword = "geheim", importTraffic = false)
            application { brumi(config, ReportService(MemoryReportStore(), "secret"), TrafficService()) }
            block()
        }

    private fun ApplicationTestBuilder.json() = createClient { install(ContentNegotiation) { json(BrumiJson) } }

    @Test
    fun `config and health`() =
        test {
            assertEquals("ok", client.get("/health").bodyAsText())
            assertTrue(client.get("/v1/config").bodyAsText().contains("tilesUrl"))
        }

    @Test
    fun `report lifecycle over http`() =
        test {
            val http = json()
            val created =
                http.post("/v1/reports") {
                    header(DEVICE_HEADER, "phone-one-1234")
                    contentType(ContentType.Application.Json)
                    setBody("""{"type":"gevaar","subtype":"Object","lat":52.09,"lon":5.12,"heading":90}""")
                }
            assertEquals(HttpStatusCode.Created, created.status)
            val report = created.body<ReportDto>()

            val list = http.get("/v1/reports?bbox=5.0,52.0,5.2,52.2").body<List<ReportDto>>()
            assertEquals(listOf(report.id), list.map { it.id })

            val confirmed = http.post("/v1/reports/${report.id}/confirm") { header(DEVICE_HEADER, "phone-two-1234") }.body<ReportDto>()
            assertEquals(1, confirmed.confirmations)

            val along =
                http.post("/v1/reports/along") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"polyline":"${Polyline.encode(listOf(LatLon(52.09, 5.10), LatLon(52.09, 5.20)))}"}""")
                }
            assertTrue(along.bodyAsText().contains(report.id))

            assertEquals(HttpStatusCode.Forbidden, http.delete("/v1/reports/${report.id}") { header(DEVICE_HEADER, "phone-two-1234") }.status)
            assertEquals(HttpStatusCode.NoContent, http.delete("/v1/reports/${report.id}") { header(DEVICE_HEADER, "phone-one-1234") }.status)
        }

    @Test
    fun `takes a gzipped route`() =
        test {
            val body = """{"polyline":"${Polyline.encode(listOf(LatLon(52.09, 5.10), LatLon(52.09, 5.20)))}"}"""
            val packed =
                java.io.ByteArrayOutputStream().also { out ->
                    java.util.zip.GZIPOutputStream(out).use { it.write(body.toByteArray()) }
                }.toByteArray()
            val answer =
                client.post("/v1/traffic/along") {
                    header("Content-Encoding", "gzip")
                    contentType(ContentType.Application.Json)
                    setBody(packed)
                }
            assertEquals(HttpStatusCode.OK, answer.status)
            assertTrue(answer.bodyAsText().contains("matrixSigns"))
        }

    @Test
    fun `a vote on an incident needs a device and an incident`() =
        test {
            suspend fun vote(device: String?) =
                client.post("/v1/traffic/events/vote") {
                    device?.let { header(DEVICE_HEADER, it) }
                    contentType(ContentType.Application.Json)
                    setBody("""{"id":"R2","stillThere":false}""")
                }
            assertEquals(HttpStatusCode.BadRequest, vote(null).status)
            assertEquals(HttpStatusCode.NotFound, vote("phone-one-1234").status)
        }

    @Test
    fun `refusals have a dutch message`() =
        test {
            val r =
                client.post("/v1/reports") {
                    header(DEVICE_HEADER, "phone-one-1234")
                    contentType(ContentType.Application.Json)
                    setBody("""{"type":"politie","lat":51.2277,"lon":6.7735}""")
                }
            assertEquals(HttpStatusCode.UnprocessableEntity, r.status)
            assertTrue(r.bodyAsText().contains("Duitsland"))
            assertEquals(HttpStatusCode.BadRequest, client.get("/v1/reports").status)
            assertEquals(HttpStatusCode.BadRequest, client.get("/v1/reports?bbox=0,40,10,55").status)
        }

    @Test
    fun `admin needs a password`() =
        test {
            assertEquals(HttpStatusCode.Unauthorized, client.get("/admin").status)
            val page = client.get("/admin") { basicAuth("admin", "geheim") }
            assertEquals(HttpStatusCode.OK, page.status)
            assertTrue(page.bodyAsText().contains("Brumi beheer"))
        }
}
