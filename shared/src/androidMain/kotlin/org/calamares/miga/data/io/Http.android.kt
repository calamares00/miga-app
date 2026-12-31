package org.calamares.miga.data.io

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import org.calamares.miga.bestEffort
import org.calamares.miga.data.support.AppDispatchers

actual typealias IOException = java.io.IOException

/** From this size a body goes out as it is, without the copy HttpURLConnection keeps to send it again. */
private const val STREAMED_BODY_BYTES = 1024 * 1024

actual suspend fun send(request: HttpRequest): HttpResponse {
    val connection = URL(request.url).openConnection() as HttpURLConnection
    return suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { bestEffort { connection.disconnect() } }
        AppDispatchers.io.asExecutor().execute {
            val result = runCatching { connection.exchange(request) }
            connection.disconnect()
            // After a cancellation the continuation is already resumed; these are then ignored.
            if (continuation.isActive) result.fold({ continuation.resume(it) }, { continuation.resumeWithException(it) })
        }
    }
}

private fun HttpURLConnection.exchange(request: HttpRequest): HttpResponse {
    requestMethod = request.method
    connectTimeout = request.connectTimeoutMillis
    readTimeout = request.readTimeoutMillis
    request.headers.forEach { (name, value) -> setRequestProperty(name, value) }
    request.body?.let { body ->
        doOutput = true
        if (body.size >= STREAMED_BODY_BYTES) setFixedLengthStreamingMode(body.size)
        outputStream.use { it.write(body) }
    }
    val code = responseCode
    if (contentLengthLong > request.maxBytes) throw TooLargeException(request.maxBytes)
    val stream = if (code in 200..299) inputStream else errorStream
    return HttpResponse(code, stream?.use { it.readBytesAtMost(request.maxBytes) } ?: ByteArray(0), getHeaderField("Retry-After"))
}

/** Reads the whole stream, throwing [TooLargeException] when it is longer than [limit] bytes. */
fun InputStream.readBytesAtMost(limit: Long): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val read = read(buffer)
        if (read < 0) return out.toByteArray()
        if (out.size() + read > limit) throw TooLargeException(limit)
        out.write(buffer, 0, read)
    }
}
