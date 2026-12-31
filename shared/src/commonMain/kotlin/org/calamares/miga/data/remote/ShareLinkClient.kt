package org.calamares.miga.data.remote

import kotlin.io.encoding.Base64
import okio.use
import org.calamares.miga.data.local.AppFiles
import org.calamares.miga.data.io.HttpRequest
import org.calamares.miga.data.io.HttpStatus
import org.calamares.miga.data.io.IOException
import org.calamares.miga.data.io.copyTo
import org.calamares.miga.data.io.secureRandom
import org.calamares.miga.data.io.send
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.calamares.miga.data.export.BackupCrypto
import org.calamares.miga.data.io.ReadLimits
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** Encrypted book links (calamares00/miga-stats, shares.js). */
const val SHARE_LINK_HOST = "miga-share.calamares.org"
private const val SHARE_BASE = "https://$SHARE_LINK_HOST"

/** A link to an encrypted book: [id] on the server, [key] only in the link's fragment. */
data class ShareLink(val id: String, val key: String) {
    val url: String get() = "$SHARE_BASE/s/$id#$key"

    companion object {
        private val HTTPS = Regex("https://miga-share\\.calamares\\.org/s/([A-Za-z0-9]{12})/?#([A-Za-z0-9_-]{20,100})")
        private val APP = Regex("miga://share/([A-Za-z0-9]{12})/?#([A-Za-z0-9_-]{20,100})")

        /** From "https://miga-share.calamares.org/s/<id>#<key>" or "miga://share/<id>#<key>"; null otherwise. */
        fun parse(address: String?): ShareLink? {
            val parts = address?.let { HTTPS.matchEntire(it) ?: APP.matchEntire(it) }?.groupValues ?: return null
            return ShareLink(parts[1], parts[2])
        }

        /** A random 256-bit key, URL-safe so it fits in the link. */
        fun newKey(): String = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(secureRandom(32))
    }
}

@Serializable
private data class ShareCreatedDto(val id: String, val deleteToken: String, val expiresAt: Long)

sealed interface ShareUploadResult {
    data class Success(val link: ShareLink, val expiresAt: Long) : ShareUploadResult
    data class Error(val code: Int?) : ShareUploadResult
}

object ShareLinkClient {

    /** The key is random and long, so a slow key derivation adds nothing: keep it quick on the phone. */
    const val KEY_ITERATIONS = 1000
    private const val TIMEOUT_MILLIS = 30_000
    private val json = Json { ignoreUnknownKeys = true }

    /** Encrypts [file] with a new key into [encrypted] (BackupCrypto, readable by the import). */
    fun encrypt(file: String, encrypted: String): String {
        val key = ShareLink.newKey()
        val out = AppFiles.sink(encrypted) ?: throw IOException("No file")
        BackupCrypto.encrypt(out, key.toCharArray(), KEY_ITERATIONS).use { crypto ->
            (AppFiles.source(file) ?: throw IOException("No file")).use { it.copyTo(crypto) }
        }
        return key
    }

    /** Uploads the already encrypted [encrypted] and returns the link with [key]. [onProgress] comes from another thread. */
    suspend fun upload(encrypted: String, key: String, onProgress: (sent: Long, total: Long) -> Unit): ShareUploadResult =
        try {
            val total = AppFiles.size(encrypted)
            val response = send(
                HttpRequest(
                    url = "$SHARE_BASE/v1/shares",
                    method = "POST",
                    headers = mapOf("Content-Type" to "application/octet-stream"),
                    bodyFile = encrypted,
                    onSent = { sent -> onProgress(sent, total) },
                    connectTimeoutMillis = TIMEOUT_MILLIS,
                    maxBytes = ReadLimits.API_JSON_BYTES
                )
            )
            if (response.code != HttpStatus.CREATED) {
                ShareUploadResult.Error(response.code)
            } else {
                val dto = json.decodeFromString(ShareCreatedDto.serializer(), response.body)
                ShareUploadResult.Success(ShareLink(dto.id, key), dto.expiresAt)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            ShareUploadResult.Error(null)
        }

    /** Downloads the encrypted book of [link] to [destination]; false when it is gone or unreachable. */
    suspend fun download(link: ShareLink, destination: String): Boolean =
        try {
            send(
                HttpRequest(
                    url = "$SHARE_BASE/v1/shares/${link.id}",
                    connectTimeoutMillis = TIMEOUT_MILLIS,
                    maxBytes = ReadLimits.SHARED_BOOK_BYTES,
                    saveTo = destination
                )
            ).code == HttpStatus.OK
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            AppFiles.delete(destination)
            false
        }
}
