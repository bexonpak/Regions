package io.github.bexonpak.regions.feature.update

import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class GitHubRelease(
    val tag: String,
    val versionCode: Int,
    val versionName: String
) {
    // Build the link from the validated tag instead of trusting a URL from the response.
    val releaseUrl: String
        get() = "https://github.com/bexonpak/Regions/releases/tag/$tag"
}

internal sealed class UpdateResult {
    data class Available(val release: GitHubRelease) : UpdateResult()
    data class UpToDate(val release: GitHubRelease) : UpdateResult()
    object NoRelease : UpdateResult()
    object Failed : UpdateResult()
}

internal class GitHubReleaseClient(
    private val openConnection: (URL) -> HttpURLConnection = {
        it.openConnection() as HttpURLConnection
    }
) {
    suspend fun check(currentVersionCode: Int): UpdateResult = withContext(Dispatchers.IO) {
        try {
            val connection = openConnection(URL(LATEST_RELEASE_URL))
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.setRequestProperty("User-Agent", "Regions")
                when (connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        val json = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                            val text = StringBuilder()
                            val buffer = CharArray(4096)
                            while (true) {
                                val count = reader.read(buffer)
                                if (count == -1) break
                                if (text.length + count > MAX_RESPONSE_CHARS) {
                                    throw IOException("Release response exceeds limit")
                                }
                                text.append(buffer, 0, count)
                            }
                            text.toString()
                        }
                        parseLatestRelease(json, currentVersionCode)
                    }
                    HttpURLConnection.HTTP_NOT_FOUND -> UpdateResult.NoRelease
                    else -> UpdateResult.Failed
                }
            } finally {
                connection.disconnect()
            }
        } catch (_: IOException) {
            UpdateResult.Failed
        } catch (_: SecurityException) {
            UpdateResult.Failed
        }
    }

    companion object {
        internal const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/bexonpak/Regions/releases/latest"
        private const val TIMEOUT_MS = 8_000
        private const val MAX_RESPONSE_CHARS = 1_048_576
        private val releaseTagPattern = Regex("""v([1-9][0-9]*)-([0-9]+(?:\.[0-9]+)*(?:[-+][A-Za-z0-9.-]+)?)""")

        internal fun parseLatestRelease(json: String, currentVersionCode: Int): UpdateResult {
            return try {
                val parsed = JsonParser.parseString(json)
                if (!parsed.isJsonObject) return UpdateResult.Failed
                val release = parsed.asJsonObject
                if (release.get("draft")?.let { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean && !it.asBoolean } != true ||
                    release.get("prerelease")?.let { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean && !it.asBoolean } != true) {
                    return UpdateResult.Failed
                }
                val tag = release.get("tag_name")
                    ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                    ?.asString ?: return UpdateResult.Failed
                val match = releaseTagPattern.matchEntire(tag) ?: return UpdateResult.Failed
                val code = match.groupValues[1].toIntOrNull() ?: return UpdateResult.Failed
                val latest = GitHubRelease(tag, code, match.groupValues[2])
                if (code > currentVersionCode) UpdateResult.Available(latest)
                else UpdateResult.UpToDate(latest)
            } catch (_: JsonParseException) {
                UpdateResult.Failed
            }
        }
    }
}
