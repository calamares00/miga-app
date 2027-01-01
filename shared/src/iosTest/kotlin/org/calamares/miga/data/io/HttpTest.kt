package org.calamares.miga.data.io

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.calamares.miga.data.local.AppFiles
import platform.posix.AF_INET
import platform.posix.SOCK_STREAM
import platform.posix.accept
import platform.posix.bind
import platform.posix.close
import platform.posix.getsockname
import platform.posix.listen
import platform.posix.recv
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar

/** The iPhone side of [send], against a server of this same process. Android's is tested in app/. */
@OptIn(ExperimentalForeignApi::class)
class HttpTest {

    /** Answers one connection with [answer] (nothing when null) and gives what it received. */
    private fun exchange(answer: String?, call: suspend (url: String) -> Unit): String = runBlocking {
        memScoped {
            val server = socket(AF_INET, SOCK_STREAM, 0)
            val address = alloc<sockaddr_in>()
            address.sin_family = AF_INET.convert()
            address.sin_addr.s_addr = 0x0100007Fu // 127.0.0.1
            bind(server, address.ptr.reinterpret(), sizeOf<sockaddr_in>().convert())
            listen(server, 1)
            val length = alloc<socklen_tVar>().apply { value = sizeOf<sockaddr_in>().convert() }
            getsockname(server, address.ptr.reinterpret(), length.ptr)
            val port = address.sin_port.toInt().let { ((it and 0xFF) shl 8) or (it shr 8) }

            val done = CompletableDeferred<Unit>()
            val received = async(Dispatchers.IO) {
                val client = accept(server, null, null)
                val buffer = ByteArray(8192)
                var text = ""
                while (!text.contains("\r\n\r\n") || text.substringAfter("\r\n\r\n").length < bodyLength(text)) {
                    val read = buffer.usePinned { recv(client, it.addressOf(0), buffer.size.convert(), 0) }.toInt()
                    if (read <= 0) break
                    text += buffer.decodeToString(0, read)
                }
                answer?.encodeToByteArray()?.let { bytes -> bytes.usePinned { platform.posix.send(client, it.addressOf(0), bytes.size.convert(), 0) } }
                if (answer == null) done.await()
                close(client)
                text
            }
            try {
                call("http://127.0.0.1:$port/path?q=1")
            } finally {
                done.complete(Unit)
            }
            received.await().also { close(server) }
        }
    }

    private fun bodyLength(text: String) =
        Regex("(?i)content-length: (\\d+)").find(text)?.groupValues?.get(1)?.toInt() ?: 0

    private fun request(url: String, body: String? = null, maxBytes: Long = 1000) = HttpRequest(
        url, if (body == null) "GET" else "PUT", mapOf("X-Miga-App" to "1.0"), body?.encodeToByteArray(),
        connectTimeoutMillis = 5000, maxBytes = maxBytes
    )

    @Test
    fun `a call sends its method headers and body and reads the answer`() {
        val received = exchange("HTTP/1.1 429 Too Many\r\nRetry-After: 7\r\nContent-Length: 7\r\nConnection: close\r\n\r\nespaña") { url ->
            val response = send(request(url, body = "hola"))
            assertEquals(429, response.code)
            assertEquals("españa", response.body)
            assertEquals("7", response.retryAfter)
        }
        assertTrue(received.startsWith("PUT /path?q=1 HTTP/1.1"), received)
        assertTrue(received.contains("X-Miga-App: 1.0", ignoreCase = true), received)
        assertTrue(received.endsWith("\r\n\r\nhola"), received)
    }

    @Test
    fun `an answer over the limit fails`() {
        exchange("HTTP/1.1 200 OK\r\nContent-Length: 20\r\nConnection: close\r\n\r\n" + "x".repeat(20)) { url ->
            assertFailsWith<TooLargeException> { send(request(url, maxBytes = 10)) }
        }
        // Without saying its length.
        exchange("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n" + "x".repeat(20)) { url ->
            assertFailsWith<TooLargeException> { send(request(url, maxBytes = 10)) }
        }
    }

    @Test
    fun `an answer that may be cut stops at the limit`() {
        listOf("Content-Length: 20\r\n", "").forEach { length ->
            exchange("HTTP/1.1 200 OK\r\n${length}Connection: close\r\n\r\n" + "x".repeat(20)) { url ->
                val response = send(HttpRequest(url, connectTimeoutMillis = 5000, maxBytes = 10, cutAtMaxBytes = true))
                assertEquals("x".repeat(10), response.body)
            }
        }
    }

    @Test
    fun `a redirect is the answer when it is not followed`() {
        exchange("HTTP/1.1 302 Found\r\nLocation: /other\r\nContent-Length: 0\r\nConnection: close\r\n\r\n") { url ->
            val response = send(HttpRequest(url, connectTimeoutMillis = 5000, maxBytes = 10, followRedirects = false))
            assertEquals(302, response.code)
            assertEquals("/other", response.location)
        }
    }

    @Test
    fun `files are sent and received without loading them`() {
        val file = AppFiles.cached("exports", "sent.txt")
        AppFiles.write(file, "hola".encodeToByteArray())
        var sent = 0L
        val received = exchange("HTTP/1.1 201 Created\r\nContent-Length: 6\r\nConnection: close\r\n\r\nadiós") { url ->
            val request = HttpRequest(url, "POST", bodyFile = file, onSent = { sent = it }, saveTo = "$file.back", connectTimeoutMillis = 5000, maxBytes = 10)
            assertEquals(201, send(request).code)
        }
        assertTrue(received.endsWith("\r\n\r\nhola"), received)
        assertEquals(4, sent)
        assertEquals("adiós", AppFiles.read("$file.back")?.decodeToString())
        exchange("HTTP/1.1 200 OK\r\nConnection: close\r\n\r\n" + "x".repeat(20)) { url ->
            assertFailsWith<TooLargeException> { send(HttpRequest(url, saveTo = "$file.back", connectTimeoutMillis = 5000, maxBytes = 10)) }
        }
        AppFiles.delete(file)
        AppFiles.delete("$file.back")
    }

    @Test
    fun `without a server it is a network failure`() = runBlocking<Unit> {
        assertFailsWith<IOException> { send(request("http://127.0.0.1:1/")) }
        assertFailsWith<IOException> { send(request("not an address")) }
    }

    @Test
    fun `cancelling does not wait for the server`() {
        val start = TimeSource.Monotonic.markNow()
        exchange(answer = null) { url -> assertEquals(null, withTimeoutOrNull(300.milliseconds) { send(request(url)) }) }
        assertTrue(start.elapsedNow() < 3000.milliseconds)
    }
}
