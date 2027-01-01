package org.calamares.miga.data.remote

import org.calamares.miga.data.io.send
import org.calamares.miga.data.io.HttpStatus
import org.calamares.miga.data.io.HttpRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.calamares.miga.data.io.ReadLimits
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import org.calamares.miga.data.support.AppDispatchers

/** Install counter of the official pack catalogue (calamares00/miga-stats). */
const val PACK_STATS_URL = "https://miga-stats.calamares.org"

/** Installs of a pack family (its Spanish and English versions together): in total and in the last 30 days. */
data class PackInstallStats(val installs: Int, val recent: Int)

@Serializable
private data class StatsDto(val families: Map<String, FamilyStatsDto> = emptyMap())

@Serializable
private data class FamilyStatsDto(val installs: Int = 0, val recent: Int = 0)

/** Counter key of a pack: its family, or its id for catalogues without families. */
val PackEntryDto.statsKey: String get() = family?.takeIf { it.isNotBlank() } ?: id

/**
 * Reads and feeds the anonymous install counter. Only the pack id is sent, never anything about the
 * user or the device; failures are ignored, the counter is just a nicety.
 */
object PackStatsClient {

    private const val TIMEOUT_MILLIS = 8000
    private val json = Json { ignoreUnknownKeys = true }

    /** Installs by family, or null when the counter cannot be read. */
    suspend fun fetchStats(): Map<String, PackInstallStats>? = withContext(AppDispatchers.io) {
        try {
            val response = send(HttpRequest("$PACK_STATS_URL/v1/stats", connectTimeoutMillis = TIMEOUT_MILLIS, maxBytes = ReadLimits.CATALOG_BYTES))
            if (response.code != HttpStatus.OK) return@withContext null
            json.decodeFromString(StatsDto.serializer(), response.body).families
                .mapValues { (_, f) -> PackInstallStats(f.installs, f.recent) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            null
        }
    }

    /** Adds one install of [packId]; true when the counter answered. */
    suspend fun reportInstall(packId: String): Boolean = withContext(AppDispatchers.io) {
        if (!packId.matches(Regex("[a-z0-9-]{1,64}"))) return@withContext false
        try {
            send(
                HttpRequest("$PACK_STATS_URL/v1/packs/$packId/install", "POST", connectTimeoutMillis = TIMEOUT_MILLIS, maxBytes = ReadLimits.CATALOG_BYTES)
            ).isSuccessful
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            false
        }
    }
}
