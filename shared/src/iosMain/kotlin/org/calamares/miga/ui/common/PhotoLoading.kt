package org.calamares.miga.ui.common

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.Uri
import coil3.annotation.ExperimentalCoilApi
import coil3.map.Mapper
import coil3.network.NetworkClient
import coil3.network.NetworkFetcher
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.NetworkResponseBody
import okio.Buffer
import org.calamares.miga.data.io.HttpRequest
import org.calamares.miga.data.io.ReadLimits
import org.calamares.miga.data.io.send
import org.calamares.miga.data.local.AppFiles

/** What Coil brings by itself on Android: the app's own photos and those of the internet. */
fun setUpPhotos() = SingletonImageLoader.setSafe(::photoLoader)

@OptIn(ExperimentalCoilApi::class)
internal fun photoLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
    .components {
        add(Mapper<String, Uri> { address, _ -> AppFiles.path(address)?.let { Uri(scheme = "file", path = it) } })
        add(NetworkFetcher.Factory(networkClient = { PhotoDownloads }))
    }
    .build()

/** Coil's downloads, with the calls of the rest of the app. */
@OptIn(ExperimentalCoilApi::class)
private object PhotoDownloads : NetworkClient {
    override suspend fun <T> executeRequest(request: NetworkRequest, block: suspend (NetworkResponse) -> T): T {
        val response = send(
            HttpRequest(
                url = request.url,
                method = request.method,
                headers = request.headers.asMap().mapValues { (_, values) -> values.joinToString(", ") },
                connectTimeoutMillis = TIMEOUT_MILLIS,
                maxBytes = ReadLimits.SYNC_BINARY_BYTES
            )
        )
        return block(NetworkResponse(code = response.code, body = NetworkResponseBody(Buffer().write(response.bytes))))
    }

    private const val TIMEOUT_MILLIS = 15_000
}
