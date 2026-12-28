"""Build a test-only APK with a controllable GitHub HTTP response. Never merge this transport."""
from pathlib import Path

source = Path("fixture-src/app/src/main/java/io/github/bexonpak/regions/feature/update/GitHubReleaseClient.kt")
content = source.read_text()
original = "it.openConnection() as HttpURLConnection"
assert content.count(original) == 1
source.write_text(content.replace(original, "FixtureReleaseConnection(it)"))
source.with_name("FixtureReleaseConnection.kt").write_text("""
package io.github.bexonpak.regions.feature.update

import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

internal class FixtureReleaseConnection(url: URL) : HttpURLConnection(url) {
    private val response = File("/data/data/io.github.bexonpak.regions/files/update-test-response").readText()
    override fun disconnect() = Unit
    override fun usingProxy() = false
    override fun connect() = Unit
    override fun getResponseCode() = if (response.startsWith("HTTP ")) response.substringAfter("HTTP ").trim().toInt() else 200
    override fun getInputStream() = ByteArrayInputStream(response.toByteArray(Charsets.UTF_8))
}
""".lstrip())
