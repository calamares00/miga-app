package org.calamares.miga.data.sync

import org.calamares.miga.AppLocale
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.android.BuildConfig
import org.calamares.miga.data.model.SyncConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import org.calamares.miga.data.io.ReadLimits
import org.calamares.miga.data.io.readBytesAtMost
import org.calamares.miga.data.io.readTextAtMost
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import org.calamares.miga.data.support.AppDispatchers

sealed interface SyncPingResult {
    data object Success : SyncPingResult
    data class Error(val reason: String) : SyncPingResult
}

/** This device's name on the server; [Unsupported] for servers before 1.4.0, which cannot store it. */
sealed interface SyncDeviceResult {
    data class Success(val name: String) : SyncDeviceResult
    data object Unsupported : SyncDeviceResult
    data class Error(val reason: String) : SyncDeviceResult
}

sealed interface SyncInvitationResult {
    data class Success(val invitation: InvitationDto) : SyncInvitationResult
    data class Error(val reason: String) : SyncInvitationResult
}

/**
 * Result of downloading a photo: its bytes, "not on the server" (permanent), or a transient failure
 * (network, timeout, 5xx) worth retrying.
 */
sealed interface PhotoDownloadResult {
    class Success(val bytes: ByteArray) : PhotoDownloadResult
    data object NotFound : PhotoDownloadResult
    data class Error(val reason: String) : PhotoDownloadResult
}

/** The server's books for this device; [Unsupported] for servers before 1.3.0, which sync them all. */
sealed interface BookCatalogResult {
    data class Success(val catalog: BookCatalogDto) : BookCatalogResult
    data object Unsupported : BookCatalogResult
    data class Error(val reason: String) : BookCatalogResult
}

sealed interface BookContentResult {
    data class Success(val content: BookContentDto) : BookContentResult
    data object NotFound : BookContentResult
    data class Error(val reason: String) : BookContentResult
}

sealed interface SyncFetchResult {
    data class Success(val changes: ChangesResponseDto) : SyncFetchResult
    data class Error(val reason: String) : SyncFetchResult
}

/**
 * Result of uploading or deleting a book, recipe or photo: applied (new revision), conflict (the
 * server had a newer version, returned as is so it can be applied locally) or a network/server
 * error.
 */
sealed interface SyncPushResult<T> {
    data class Applied<T>(val revision: Long) : SyncPushResult<T>
    data class Conflict<T>(val serverCopy: T) : SyncPushResult<T>
    data class Error<T>(val reason: String) : SyncPushResult<T>
}

/**
 * Result of a call to the online books API (miga-server 1.10.0): the answer, "not there" (the book
 * or recipe left the server, or the server is older), or a failure. [Error.offline] tells a
 * network failure (no connection, server unreachable) from an answer with an error.
 */
sealed interface OnlineResult<out T> {
    data class Success<T>(val value: T) : OnlineResult<T>
    data object NotFound : OnlineResult<Nothing>
    data class Error(val reason: String, val offline: Boolean) : OnlineResult<Nothing>
}

private const val TIMEOUT_MILLIS = 8000
/** Changes asked for in one request; servers before 1.1.0 ignore it and send them all. */
private const val CHANGES_PAGE_SIZE = 500
private const val PHOTO_TIMEOUT_MILLIS = 30000

/**
 * HTTP client for the self-hosted sync server (see miga-server). Uses HttpURLConnection and
 * kotlinx.serialization, without retries.
 */

/** Header with the app's version on every sync call (miga-server 1.4.0 shows it in the web admin). */
private const val APP_VERSION_HEADER = "X-Miga-App"

/** Longest member name the server keeps (miga-server 1.4.0). */
const val DEVICE_NAME_MAX = 100

/** Header with the phone's make and model (miga-server 1.12.0 shows it next to each device). */
private const val DEVICE_HEADER = "X-Miga-Device"

/** Longest person name the server keeps (miga-server 1.12.0). */
const val PERSON_NAME_MAX = 120

/** Who this device is on the server; [Unsupported] for servers before 1.12.0, which have no people. */
sealed interface SyncMeResult {
    data class Success(val me: SyncMeDto) : SyncMeResult
    data object Unsupported : SyncMeResult
    data class Error(val reason: String) : SyncMeResult
}

/**
 * The phone's make and model as the [DEVICE_HEADER] sends it ("Google Pixel 8"): no serial number
 * or any other identifier, only printable ASCII, at most 60 characters. The make is left out when
 * the model already starts with it.
 */
fun deviceModelName(manufacturer: String?, model: String?): String {
    val make = manufacturer.orEmpty().trim().replaceFirstChar { it.uppercase() }
    val name = model.orEmpty().trim()
    val full = when {
        name.isEmpty() -> make
        make.isEmpty() || name.startsWith(make, ignoreCase = true) -> name
        else -> "$make $name"
    }
    return full.filter { it in ' '..'~' }.replace(Regex(" +"), " ").trim().take(60)
}

/** This phone's make and model (see [deviceModelName]). */
val deviceModel: String by lazy { deviceModelName(android.os.Build.MANUFACTURER, android.os.Build.MODEL) }

object SyncClient {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun ping(connection: SyncConnection): SyncPingResult = withContext(AppDispatchers.io) {
        try {
            val result = request(connection, "GET", "/sync/ping", body = null)
            when {
                result.code == HttpURLConnection.HTTP_OK -> SyncPingResult.Success
                result.code == HttpURLConnection.HTTP_UNAUTHORIZED -> SyncPingResult.Error(L10n.str(R.string.invalid_revoked_access_token))
                else -> SyncPingResult.Error(L10n.str(R.string.server_responded_code_x, result.code))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            SyncPingResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.couldnt_connect_server))
        }
    }

    suspend fun fetchChanges(connection: SyncConnection, since: Long): SyncFetchResult = withContext(AppDispatchers.io) {
        try {
            val result = request(connection, "GET", "/sync/changes?since=$since&limit=$CHANGES_PAGE_SIZE", body = null)
            if (result.code != HttpURLConnection.HTTP_OK) {
                return@withContext SyncFetchResult.Error(errorMessageFor(result))
            }
            SyncFetchResult.Success(json.decodeFromString(ChangesResponseDto.serializer(), result.body))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            SyncFetchResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
        }
    }

    /** The server's books, which of them this device syncs and their sizes. */
    suspend fun fetchBookCatalog(connection: SyncConnection): BookCatalogResult = catalogCall(connection, "GET", "/sync/books", null)

    /** The books this device syncs from now on; answers with the catalogue. */
    suspend fun putBookSelection(connection: SyncConnection, books: Collection<String>, followNewBooks: Boolean): BookCatalogResult =
        catalogCall(
            connection, "PUT", "/sync/selection",
            json.encodeToString(BookSelectionRequest.serializer(), BookSelectionRequest(books.distinct(), followNewBooks)).toByteArray()
        )

    private suspend fun catalogCall(connection: SyncConnection, method: String, path: String, body: ByteArray?): BookCatalogResult =
        withContext(AppDispatchers.io) {
            try {
                val result = request(connection, method, path, body)
                when (result.code) {
                    HttpURLConnection.HTTP_OK -> BookCatalogResult.Success(json.decodeFromString(BookCatalogDto.serializer(), result.body))
                    // Servers before 1.3.0 do not have the route: they sync every book.
                    HttpURLConnection.HTTP_NOT_FOUND, HttpURLConnection.HTTP_BAD_METHOD -> BookCatalogResult.Unsupported
                    else -> BookCatalogResult.Error(errorMessageFor(result))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                BookCatalogResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
            }
        }

    /** A whole book with its recipes and photo details, to start following it. */
    suspend fun fetchBookContent(connection: SyncConnection, uid: String): BookContentResult = withContext(AppDispatchers.io) {
        try {
            val result = request(connection, "GET", "/sync/books/$uid/content", body = null)
            when (result.code) {
                HttpURLConnection.HTTP_OK -> BookContentResult.Success(json.decodeFromString(BookContentDto.serializer(), result.body))
                HttpURLConnection.HTTP_NOT_FOUND -> BookContentResult.NotFound
                else -> BookContentResult.Error(errorMessageFor(result))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            BookContentResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
        }
    }

    // --- Online books (miga-server 1.10.0) ---

    /**
     * A page of recipes of [bookUid] matching [query]; with a null [bookUid], across every book of
     * the namespace.
     */
    suspend fun fetchOnlineRecipes(connection: SyncConnection, bookUid: String?, query: OnlineQuery, offset: Int, limit: Int = ONLINE_PAGE_SIZE): OnlineResult<OnlineRecipePageDto> {
        val base = if (bookUid != null) "/sync/online/books/${OnlineQuery.encode(bookUid)}/recipes" else "/sync/online/recipes"
        return onlineGet(connection, "$base?${query.toQueryString(offset, limit)}", OnlineRecipePageDto.serializer())
    }

    /** The counts for the filter chips of [bookUid] (or every book) with [query] applied. */
    suspend fun fetchOnlineFacets(connection: SyncConnection, bookUid: String?, query: OnlineQuery): OnlineResult<OnlineFacetsDto> {
        val base = if (bookUid != null) "/sync/online/books/${OnlineQuery.encode(bookUid)}/facets" else "/sync/online/facets"
        val params = query.toQueryString()
        return onlineGet(connection, if (params.isEmpty()) base else "$base?$params", OnlineFacetsDto.serializer())
    }

    /** A whole recipe with its photos' details. */
    suspend fun fetchOnlineRecipe(connection: SyncConnection, uid: String): OnlineResult<OnlineRecipeDto> =
        onlineGet(connection, "/sync/online/recipes/${OnlineQuery.encode(uid)}", OnlineRecipeDto.serializer())

    /** A photo resized by the server (see [onlinePhotoPath]). */
    suspend fun downloadOnlinePhoto(connection: SyncConnection, recipeUid: String, photoUid: String, size: OnlinePhotoSize, version: Long?): PhotoDownloadResult =
        withContext(AppDispatchers.io) {
            try {
                val result = requestBinary(connection, "GET", onlinePhotoPath(recipeUid, photoUid, size, version), timeoutMillis = PHOTO_TIMEOUT_MILLIS)
                when {
                    result == null -> PhotoDownloadResult.Error(L10n.str(R.string.no_response_server))
                    result.code == HttpURLConnection.HTTP_OK -> PhotoDownloadResult.Success(result.bytes)
                    result.code == HttpURLConnection.HTTP_NOT_FOUND -> PhotoDownloadResult.NotFound
                    else -> PhotoDownloadResult.Error(L10n.str(R.string.server_responded_code_x, result.code))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                PhotoDownloadResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
            }
        }

    /** Headers an image loader needs to fetch photos of [connection] itself (see [onlinePhotoPath]). */
    fun photoHeaders(connection: SyncConnection): Map<String, String> = mapOf(
        "Authorization" to "Bearer ${connection.accessToken}",
        APP_VERSION_HEADER to BuildConfig.VERSION_NAME,
        DEVICE_HEADER to deviceModel
    ).filterValues { it.isNotEmpty() }

    private suspend fun <T> onlineGet(connection: SyncConnection, path: String, serializer: DeserializationStrategy<T>): OnlineResult<T> =
        withContext(AppDispatchers.io) {
            try {
                val result = request(connection, "GET", path, body = null)
                when (result.code) {
                    HttpURLConnection.HTTP_OK -> OnlineResult.Success(json.decodeFromString(serializer, result.body))
                    HttpURLConnection.HTTP_NOT_FOUND, HttpURLConnection.HTTP_BAD_METHOD -> OnlineResult.NotFound
                    else -> OnlineResult.Error(errorMessageFor(result), offline = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                coroutineContext.ensureActive()
                OnlineResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.couldnt_connect_server), offline = true)
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                OnlineResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error), offline = false)
            }
        }

    suspend fun pushShoppingItem(connection: SyncConnection, dto: ShoppingItemSyncDto): SyncPushResult<ShoppingItemSyncDto> =
        pushJson(connection, "PUT", "/sync/shopping/${dto.uid}", ShoppingItemSyncDto.serializer(), dto, ShoppingItemSyncDto.serializer())

    suspend fun pushShoppingList(connection: SyncConnection, dto: ShoppingListSyncDto): SyncPushResult<ShoppingListSyncDto> =
        pushJson(connection, "PUT", "/sync/shopping-lists/${dto.uid}", ShoppingListSyncDto.serializer(), dto, ShoppingListSyncDto.serializer())

    suspend fun deleteShoppingList(connection: SyncConnection, uid: String, at: Long): SyncPushResult<ShoppingListSyncDto> = withContext(AppDispatchers.io) {
        try {
            val result = request(connection, "DELETE", "/sync/shopping-lists/$uid?at=$at", body = null)
            if (result.code == HttpURLConnection.HTTP_NOT_FOUND) {
                SyncPushResult.Applied(0)
            } else {
                interpretPushResponse(result, ShoppingListSyncDto.serializer())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            SyncPushResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
        }
    }

    /**
     * A 404 (the server never knew the item) counts as an applied deletion: there is nothing to
     * delete there.
     */
    suspend fun deleteShoppingItem(connection: SyncConnection, uid: String, at: Long): SyncPushResult<ShoppingItemSyncDto> = withContext(AppDispatchers.io) {
        try {
            val result = request(connection, "DELETE", "/sync/shopping/$uid?at=$at", body = null)
            if (result.code == HttpURLConnection.HTTP_NOT_FOUND) {
                SyncPushResult.Applied(0)
            } else {
                interpretPushResponse(result, ShoppingItemSyncDto.serializer())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            SyncPushResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
        }
    }

    /** The name of this device's token on the server, how the other members and the web admin see it. */
    suspend fun fetchDeviceName(connection: SyncConnection): SyncDeviceResult =
        deviceRequest(connection, "GET", null)

    /** Names this device's token on the server (trimmed to one line of up to [DEVICE_NAME_MAX] characters there). */
    suspend fun setDeviceName(connection: SyncConnection, name: String): SyncDeviceResult =
        deviceRequest(connection, "PUT", json.encodeToString(DeviceNameRequest.serializer(), DeviceNameRequest(name)).toByteArray())

    private suspend fun deviceRequest(connection: SyncConnection, method: String, body: ByteArray?): SyncDeviceResult =
        withContext(AppDispatchers.io) {
            try {
                val result = request(connection, method, "/sync/device", body = body)
                when (result.code) {
                    HttpURLConnection.HTTP_OK -> SyncDeviceResult.Success(json.decodeFromString(DeviceDto.serializer(), result.body).name)
                    HttpURLConnection.HTTP_NOT_FOUND, HttpURLConnection.HTTP_BAD_METHOD -> SyncDeviceResult.Unsupported
                    else -> SyncDeviceResult.Error(errorMessageFor(result))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                SyncDeviceResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
            }
        }

    /** Who this device is on the server: its person and name (miga-server 1.12.0). */
    suspend fun fetchMe(connection: SyncConnection): SyncMeResult = withContext(AppDispatchers.io) {
        try {
            val result = request(connection, "GET", "/sync/me", body = null)
            when (result.code) {
                HttpURLConnection.HTTP_OK -> SyncMeResult.Success(json.decodeFromString(SyncMeDto.serializer(), result.body))
                HttpURLConnection.HTTP_NOT_FOUND, HttpURLConnection.HTTP_BAD_METHOD -> SyncMeResult.Unsupported
                else -> SyncMeResult.Error(errorMessageFor(result))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            SyncMeResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
        }
    }

    /**
     * Names the person this device belongs to (the server creates one if the device has none) and
     * answers with who the device is now.
     */
    suspend fun setPersonName(connection: SyncConnection, name: String): SyncMeResult = withContext(AppDispatchers.io) {
        try {
            val body = json.encodeToString(PersonNameRequest.serializer(), PersonNameRequest(name.trim().take(PERSON_NAME_MAX))).toByteArray()
            val result = request(connection, "PUT", "/sync/me/person", body = body)
            when (result.code) {
                // The answer's shape is not needed: /sync/me says who the device is now.
                in 200..299 -> fetchMe(connection)
                HttpURLConnection.HTTP_NOT_FOUND, HttpURLConnection.HTTP_BAD_METHOD -> SyncMeResult.Unsupported
                else -> SyncMeResult.Error(errorMessageFor(result))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            SyncMeResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
        }
    }

    /**
     * Asks the server for a new token for the same namespace to invite another device (see
     * SyncInviteCodec).
     */
    suspend fun createInvitation(connection: SyncConnection, label: String): SyncInvitationResult = withContext(AppDispatchers.io) {
        try {
            val body = json.encodeToString(CreateInvitationRequest.serializer(), CreateInvitationRequest(label)).toByteArray()
            val result = request(connection, "POST", "/sync/invitations", body = body)
            if (result.code == HttpURLConnection.HTTP_CREATED || result.code == HttpURLConnection.HTTP_OK) {
                SyncInvitationResult.Success(json.decodeFromString(InvitationDto.serializer(), result.body))
            } else if (result.code == HttpURLConnection.HTTP_NOT_FOUND || result.code == HttpURLConnection.HTTP_BAD_METHOD) {
                SyncInvitationResult.Error(L10n.str(R.string.server_doesnt_support_invitations_update))
            } else {
                SyncInvitationResult.Error(errorMessageFor(result))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            SyncInvitationResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
        }
    }

    suspend fun pushBook(connection: SyncConnection, dto: BookSyncDto): SyncPushResult<BookSyncDto> =
        pushJson(connection, "PUT", "/sync/books/${dto.uid}", BookSyncDto.serializer(), dto, BookSyncDto.serializer())

    suspend fun deleteBook(connection: SyncConnection, uid: String, at: Long): SyncPushResult<BookSyncDto> =
        pushJson<Unit, BookSyncDto>(connection, "DELETE", "/sync/books/$uid?at=$at", null, null, BookSyncDto.serializer())

    suspend fun pushRecipe(connection: SyncConnection, dto: RecipeSyncDto): SyncPushResult<RecipeSyncDto> =
        pushJson(connection, "PUT", "/sync/recipes/${dto.uid}", RecipeSyncDto.serializer(), dto, RecipeSyncDto.serializer())

    suspend fun deleteRecipe(connection: SyncConnection, uid: String, at: Long): SyncPushResult<RecipeSyncDto> =
        pushJson<Unit, RecipeSyncDto>(connection, "DELETE", "/sync/recipes/$uid?at=$at", null, null, RecipeSyncDto.serializer())

    suspend fun uploadBookCover(connection: SyncConnection, bookUid: String, bytes: ByteArray): Boolean =
        withContext(AppDispatchers.io) {
            try {
                val result = request(connection, "PUT", "/sync/books/$bookUid/cover", body = bytes, contentType = "image/jpeg", timeoutMillis = PHOTO_TIMEOUT_MILLIS)
                result.code == HttpURLConnection.HTTP_NO_CONTENT
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                false
            }
        }

    suspend fun downloadBookCover(connection: SyncConnection, bookUid: String): ByteArray? = withContext(AppDispatchers.io) {
        try {
            val result = requestBinary(connection, "GET", "/sync/books/$bookUid/cover", timeoutMillis = PHOTO_TIMEOUT_MILLIS)
            if (result?.code == HttpURLConnection.HTTP_OK) result.bytes else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            null
        }
    }

    suspend fun uploadPhoto(
        connection: SyncConnection,
        recipeUid: String,
        photoUid: String,
        bytes: ByteArray,
        contentType: String,
        isCover: Boolean,
        position: Int,
        updatedAt: Long
    ): SyncPushResult<PhotoMetaDto> = withContext(AppDispatchers.io) {
        try {
            val path = "/sync/recipes/$recipeUid/photos/$photoUid?isCover=$isCover&position=$position&updatedAt=$updatedAt"
            val result = request(connection, "PUT", path, body = bytes, contentType = contentType, timeoutMillis = PHOTO_TIMEOUT_MILLIS)
            interpretPushResponse(result, PhotoMetaDto.serializer())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            SyncPushResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
        }
    }

    suspend fun downloadPhoto(connection: SyncConnection, recipeUid: String, photoUid: String): PhotoDownloadResult = withContext(AppDispatchers.io) {
        try {
            val result = requestBinary(connection, "GET", "/sync/recipes/$recipeUid/photos/$photoUid", timeoutMillis = PHOTO_TIMEOUT_MILLIS)
            when {
                result == null -> PhotoDownloadResult.Error(L10n.str(R.string.no_response_server))
                result.code == HttpURLConnection.HTTP_OK -> PhotoDownloadResult.Success(result.bytes)
                result.code == HttpURLConnection.HTTP_NOT_FOUND -> PhotoDownloadResult.NotFound
                else -> PhotoDownloadResult.Error(L10n.str(R.string.server_responded_code_x, result.code))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            PhotoDownloadResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
        }
    }

    suspend fun deletePhoto(connection: SyncConnection, recipeUid: String, photoUid: String, at: Long): SyncPushResult<PhotoMetaDto> =
        pushJson<Unit, PhotoMetaDto>(connection, "DELETE", "/sync/recipes/$recipeUid/photos/$photoUid?at=$at", null, null, PhotoMetaDto.serializer())

    private suspend fun <Req, Res> pushJson(
        connection: SyncConnection,
        method: String,
        path: String,
        requestSerializer: SerializationStrategy<Req>?,
        requestBody: Req?,
        conflictSerializer: DeserializationStrategy<Res>
    ): SyncPushResult<Res> = withContext(AppDispatchers.io) {
        try {
            val bodyBytes = if (requestSerializer != null && requestBody != null) {
                json.encodeToString(requestSerializer, requestBody).toByteArray()
            } else {
                null
            }
            val result = request(connection, method, path, body = bodyBytes, contentType = "application/json")
            interpretPushResponse(result, conflictSerializer)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            SyncPushResult.Error(e.message ?: e::class.simpleName ?: L10n.str(R.string.unknown_error))
        }
    }

    private fun <T> interpretPushResponse(result: TextResponse, conflictSerializer: DeserializationStrategy<T>): SyncPushResult<T> =
        when (result.code) {
            HttpURLConnection.HTTP_OK -> SyncPushResult.Applied(json.decodeFromString(RevisionDto.serializer(), result.body).revision)
            HttpURLConnection.HTTP_CONFLICT -> SyncPushResult.Conflict(json.decodeFromString(conflictSerializer, result.body))
            else -> SyncPushResult.Error(errorMessageFor(result))
        }

    private data class TextResponse(val code: Int, val body: String)
    private data class BinaryResponse(val code: Int, val bytes: ByteArray)

    private fun request(
        connection: SyncConnection,
        method: String,
        path: String,
        body: ByteArray?,
        contentType: String = "application/json",
        timeoutMillis: Int = TIMEOUT_MILLIS
    ): TextResponse {
        val httpConnection = URL("${connection.serverUrl}$path").openConnection() as HttpURLConnection
        try {
            httpConnection.requestMethod = method
            httpConnection.setRequestProperty("Authorization", "Bearer ${connection.accessToken}")
            // Error messages and server texts come back in the app's language.
            httpConnection.setRequestProperty("Accept-Language", AppLocale.locale().language)
            // The web admin shows which Miga each member runs (miga-server 1.4.0) and on which phone (1.12.0).
            httpConnection.setRequestProperty(APP_VERSION_HEADER, BuildConfig.VERSION_NAME)
            if (deviceModel.isNotEmpty()) httpConnection.setRequestProperty(DEVICE_HEADER, deviceModel)
            httpConnection.connectTimeout = timeoutMillis
            httpConnection.readTimeout = timeoutMillis
            if (body != null) {
                httpConnection.doOutput = true
                httpConnection.setRequestProperty("Content-Type", contentType)
                httpConnection.outputStream.use { it.write(body) }
            }
            val code = httpConnection.responseCode
            val stream = if (code in 200..299) httpConnection.inputStream else httpConnection.errorStream
            val text = stream?.use { it.readTextAtMost(ReadLimits.SYNC_JSON_BYTES) } ?: ""
            return TextResponse(code, text)
        } finally {
            httpConnection.disconnect()
        }
    }

    private fun requestBinary(connection: SyncConnection, method: String, path: String, timeoutMillis: Int): BinaryResponse? {
        val httpConnection = URL("${connection.serverUrl}$path").openConnection() as HttpURLConnection
        try {
            httpConnection.requestMethod = method
            httpConnection.setRequestProperty("Authorization", "Bearer ${connection.accessToken}")
            // Error messages and server texts come back in the app's language.
            httpConnection.setRequestProperty("Accept-Language", AppLocale.locale().language)
            // The web admin shows which Miga each member runs (miga-server 1.4.0) and on which phone (1.12.0).
            httpConnection.setRequestProperty(APP_VERSION_HEADER, BuildConfig.VERSION_NAME)
            if (deviceModel.isNotEmpty()) httpConnection.setRequestProperty(DEVICE_HEADER, deviceModel)
            httpConnection.connectTimeout = timeoutMillis
            httpConnection.readTimeout = timeoutMillis
            val code = httpConnection.responseCode
            val bytes = if (code == HttpURLConnection.HTTP_OK) httpConnection.inputStream.use { it.readBytesAtMost(ReadLimits.SYNC_BINARY_BYTES) } else ByteArray(0)
            return BinaryResponse(code, bytes)
        } finally {
            httpConnection.disconnect()
        }
    }

    private fun errorMessageFor(result: TextResponse): String =
        runCatching { json.decodeFromString(SyncErrorDto.serializer(), result.body).message }
            .getOrNull()
            ?: L10n.str(R.string.server_responded_code_x, result.code)
}
