package org.calamares.miga.data.remote

import org.calamares.miga.data.io.send
import org.calamares.miga.data.io.HttpRequest
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.calamares.miga.data.io.ReadLimits

/** A published version of Miga: its version name ("1.0.6") and its GitHub page. */
data class AppRelease(val versionName: String, val pageUrl: String)

@Serializable
private data class GithubReleaseDto(
    @SerialName("tag_name") val tagName: String,
    @SerialName("html_url") val htmlUrl: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false
)

/**
 * Finds out whether a newer Miga exists, without Google libraries (used by the fdroid build). CI
 * publishes a GitHub Release ("v1.0.6") with every version; versions only in the closed beta are
 * prereleases, skipped by the API, until they reach production.
 */
object AppUpdateClient {

    private const val LATEST_RELEASE_URL = "https://api.github.com/repos/calamares00/miga-app/releases/latest"
    private const val TIMEOUT_MILLIS = 8000
    private val json = Json { ignoreUnknownKeys = true }

    /** The latest stable release, or null when it cannot be read (offline, rate limit...). */
    suspend fun fetchLatest(): AppRelease? = try {
        val response = send(
            HttpRequest(
                LATEST_RELEASE_URL, headers = mapOf("Accept" to "application/vnd.github+json"),
                connectTimeoutMillis = TIMEOUT_MILLIS, readTimeoutMillis = TIMEOUT_MILLIS, maxBytes = ReadLimits.API_JSON_BYTES
            )
        )
        response.takeIf { it.code == 200 }
            ?.let { json.decodeFromString(GithubReleaseDto.serializer(), it.body) }
            ?.takeIf { !it.draft && !it.prerelease }
            ?.let { AppRelease(versionName = it.tagName.removePrefix("v"), pageUrl = it.htmlUrl) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Whether version name [candidate] ("1.0.10") is newer than [current] ("1.0.9"). Pure logic. */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(version: String) = version.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val difference = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (difference != 0) return difference > 0
        }
        return false
    }
}
