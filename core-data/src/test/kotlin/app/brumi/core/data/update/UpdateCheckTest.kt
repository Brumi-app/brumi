package app.brumi.core.data.update

import app.brumi.core.data.network.JsonHttp
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {
    private val server = MockWebServer()
    private val check by lazy { GitHubUpdateCheck("Brumi-app/brumi", JsonHttp(), server.url("/").toString()) }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `compares version numbers`() {
        assertTrue(GitHubUpdateCheck.isNewer("v0.1.5", "0.1.4"))
        assertTrue(GitHubUpdateCheck.isNewer("v0.2.0", "0.1.12"))
        assertTrue(GitHubUpdateCheck.isNewer("v0.1.10", "0.1.9"))
        assertTrue(GitHubUpdateCheck.isNewer("v1.0", "0.9.9"))
        assertFalse(GitHubUpdateCheck.isNewer("v0.1.4", "0.1.4"))
        assertFalse(GitHubUpdateCheck.isNewer("v0.1.3", "0.1.4"))
        assertFalse(GitHubUpdateCheck.isNewer("v0.1.4", "0.1.4-debug"))
        assertFalse(GitHubUpdateCheck.isNewer("main-latest", "0.1.4"))
        assertFalse(GitHubUpdateCheck.isNewer("v0.1.5", "onbekend"))
    }

    @Test
    fun `offers the apk of the newest release with the notes since the installed one`() =
        runTest {
            server.enqueue(
                MockResponse().setBody(
                    """[
                      {"tag_name":"v0.1.6","html_url":"https://r/v0.1.6","assets":[],
                       "body":"## What's Changed\n* GPS verspringt niet meer by @JerVoo in https://github.com/Brumi-app/brumi/pull/21\n"},
                      {"tag_name":"v0.1.7","html_url":"https://r/v0.1.7","draft":false,
                       "body":"## What's Changed\n* Eigen positie vloeiend by @JerVoo in https://github.com/Brumi-app/brumi/pull/22\n\n**Full Changelog**: https://x",
                       "assets":[{"name":"notes.txt","browser_download_url":"https://x/notes.txt"},
                                 {"name":"Brumi-0.1.7.apk","browser_download_url":"https://x/Brumi-0.1.7.apk"}]},
                      {"tag_name":"v0.2.0-rc1","prerelease":true,"html_url":"https://r/rc","assets":[]},
                      {"tag_name":"v0.1.5","html_url":"https://r/v0.1.5","assets":[],"body":"* Oud"}
                    ]""",
                ),
            )
            assertEquals(
                AvailableUpdate(
                    "0.1.7",
                    "https://x/Brumi-0.1.7.apk",
                    "https://r/v0.1.7",
                    listOf(
                        ReleaseNotes("0.1.7", listOf("Eigen positie vloeiend")),
                        ReleaseNotes("0.1.6", listOf("GPS verspringt niet meer")),
                    ),
                ),
                check.newerThan("0.1.5"),
            )
            assertEquals("/repos/Brumi-app/brumi/releases?per_page=20", server.takeRequest().path)
        }

    @Test
    fun `without an apk only the release page`() =
        runTest {
            server.enqueue(
                MockResponse().setBody("""[{"tag_name":"v0.2.0","html_url":"https://r/v0.2.0","assets":[]}]"""),
            )
            assertEquals(
                AvailableUpdate("0.2.0", null, "https://r/v0.2.0", listOf(ReleaseNotes("0.2.0", emptyList()))),
                check.newerThan("0.1.4"),
            )
        }

    @Test
    fun `nothing when up to date or unreachable`() =
        runTest {
            server.enqueue(MockResponse().setBody("""[{"tag_name":"v0.1.4","html_url":"https://r","assets":[]}]"""))
            assertNull(check.newerThan("0.1.4"))
            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"message":"rate limited"}"""))
            assertNull(check.newerThan("0.1.4"))
        }
}
