package org.calamares.miga.ui.components

import coil3.compose.LocalPlatformContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest

/** What AsyncImage takes to load a photo of a sync server: its [url] with the [headers] it asks for. */
@Composable
fun rememberOnlinePhoto(url: String, headers: Map<String, String>): ImageRequest {
    val context = LocalPlatformContext.current
    return remember(context, url, headers) {
        ImageRequest.Builder(context).data(url)
            .httpHeaders(NetworkHeaders.Builder().apply { headers.forEach { (key, value) -> set(key, value) } }.build())
            .build()
    }
}
