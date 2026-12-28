package io.github.bexonpak.regions.feature.update

import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseClientTest {
    private fun response(tag: String, draft: Boolean = false, prerelease: Boolean = false) =
        """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"html_url":"https://example.invalid/"}"""

    @Test fun higherCodeIdentifiesReleaseAndBuildsTrustedLink() {
        val result = GitHubReleaseClient.parseLatestRelease(response("v12-1.10.0"), 9) as UpdateResult.Available
        assertEquals(12, result.release.versionCode)
        assertEquals("1.10.0", result.release.versionName)
        assertEquals("https://github.com/bexonpak/Regions/releases/tag/v12-1.10.0", result.release.releaseUrl)
    }

    @Test fun sameOrLowerCodeIsNotAnUpdate() {
        assertTrue(GitHubReleaseClient.parseLatestRelease(response("v2-2.0.0"), 2) is UpdateResult.UpToDate)
        assertTrue(GitHubReleaseClient.parseLatestRelease(response("v2-999.0.0"), 3) is UpdateResult.UpToDate)
    }

    @Test fun versionCodeNotLexicographicVersionNameControlsOrdering() {
        assertTrue(GitHubReleaseClient.parseLatestRelease(response("v10-1.0.0"), 9) is UpdateResult.Available)
        assertTrue(GitHubReleaseClient.parseLatestRelease(response("v9-9.9.9"), 10) is UpdateResult.UpToDate)
    }

    @Test fun malformedUnexpectedAndUnstableReleaseMetadataAreRejected() {
        for (tag in listOf("v1.0.0", "v0-1.0.0", "v2147483648-1.0.0", "v2-1.0.0/path", "v2-")) {
            assertEquals(UpdateResult.Failed, GitHubReleaseClient.parseLatestRelease(response(tag), 1))
        }
        for (json in listOf("not json", "[]", "{}", """{"tag_name":2,"draft":false,"prerelease":false}""",
            response("v2-1.0.1", draft = true), response("v2-1.0.1", prerelease = true))) {
            assertEquals(UpdateResult.Failed, GitHubReleaseClient.parseLatestRelease(json, 1))
        }
    }

    @Test fun httpSuccessSetsHeadersTimeoutsAndClosesConnection() = runBlocking {
        val connection = TestConnection(200, response("v1-1.0.0"))
        val client = GitHubReleaseClient { url ->
            assertEquals(GitHubReleaseClient.LATEST_RELEASE_URL, url.toString())
            connection
        }
        assertTrue(client.check(1) is UpdateResult.UpToDate)
        assertEquals("GET", connection.requestMethod)
        assertEquals("Regions", connection.getRequestProperty("User-Agent"))
        assertEquals("application/vnd.github+json", connection.getRequestProperty("Accept"))
        assertTrue(connection.readTimeout > 0 && connection.connectTimeout > 0)
        assertFalse(connection.instanceFollowRedirects)
        assertTrue(connection.disconnected)
    }

    @Test fun noReleaseAndHttpErrorsAreNotReportedAsCurrent() = runBlocking {
        val missing = TestConnection(404, "")
        assertEquals(UpdateResult.NoRelease, GitHubReleaseClient { missing }.check(1))
        assertTrue(missing.disconnected)
        for (code in listOf(301, 403, 429, 500)) {
            val c = TestConnection(code, "")
            assertEquals(UpdateResult.Failed, GitHubReleaseClient { c }.check(1))
            assertTrue(c.disconnected)
        }
    }

    @Test fun networkFailureAndOversizedResponseAreHandled() = runBlocking {
        assertEquals(UpdateResult.Failed, GitHubReleaseClient { throw IOException("offline") }.check(1))
        val huge = TestConnection(200, "x".repeat(1_048_577))
        assertEquals(UpdateResult.Failed, GitHubReleaseClient { huge }.check(1))
        assertTrue(huge.disconnected)
    }

    private class TestConnection(private val status: Int, private val body: String) :
        HttpURLConnection(URL(GitHubReleaseClient.LATEST_RELEASE_URL)) {
        var disconnected = false
        override fun getResponseCode(): Int = status
        override fun getInputStream() = ByteArrayInputStream(body.toByteArray())
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun connect() = Unit
    }
}
