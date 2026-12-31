package org.calamares.miga.data.search

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Downloading pages and photos, against a server on this machine. */
class PageFetchTest {

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val base = "http://127.0.0.1:${server.address.port}"

    @After
    fun stop() = server.stop(0)

    private fun answer(path: String, code: Int, type: String, body: ByteArray, location: String? = null) {
        server.createContext(path) { exchange ->
            exchange.responseHeaders.add("Content-Type", type)
            location?.let { exchange.responseHeaders.add("Location", it) }
            exchange.sendResponseHeaders(code, if (body.isEmpty()) -1 else body.size.toLong())
            runCatching { exchange.responseBody.use { it.write(body) } }
        }
    }

    private fun page(path: String) = runBlocking { RecipeUrlFetcher.fetchPage(base + path) }

    @Test
    fun `a redirect is followed and the final address kept`() {
        answer("/old", 301, "text/html", ByteArray(0), location = "new?id=1")
        answer("/new", 200, "text/html; charset=iso-8859-1", "<p>pi\u00F1a</p>".toByteArray(Charsets.ISO_8859_1))
        assertEquals(PageFetchResult.Success("<p>pi\u00F1a</p>", "$base/new?id=1"), page("/old"))
    }

    @Test
    fun `redirects in circles and missing pages are errors`() {
        answer("/loop", 302, "text/html", ByteArray(0), location = "/loop")
        assertTrue(page("/loop") is PageFetchResult.Error)
        assertTrue(page("/missing") is PageFetchResult.Error)
        assertTrue(runBlocking { RecipeUrlFetcher.fetchPage("not a page") } is PageFetchResult.Error)
    }

    @Test
    fun `a page too long is cut`() {
        answer("/long", 200, "text/html", ByteArray(4 * 1024 * 1024) { 'a'.code.toByte() })
        assertEquals(3 * 1024 * 1024, (page("/long") as PageFetchResult.Success).html.length)
    }

    @Test
    fun `only images are taken as photos`() {
        answer("/photo", 200, "image/jpeg", byteArrayOf(1, 2, 3))
        answer("/page", 200, "text/html", byteArrayOf(1, 2, 3))
        assertArrayEquals(byteArrayOf(1, 2, 3), runBlocking { RecipeUrlFetcher.fetchImage("$base/photo") })
        assertNull(runBlocking { RecipeUrlFetcher.fetchImage("$base/page") })
        assertNull(runBlocking { RecipeUrlFetcher.fetchImage("$base/missing") })
    }
}
