package org.calamares.miga.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.calamares.miga.android.BuildConfig
import org.calamares.miga.data.model.SyncConnection
import org.calamares.miga.ui.list.TestMigaApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.Collections

/** Each phone naming its own token (miga-server 1.4.0), against a small fake server. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestMigaApp::class)
class DeviceNameSyncTest {

    private val json = Json { ignoreUnknownKeys = true }
    private var supported = true
    private var name = "Invitación 2026-12-02"
    private val versions: MutableList<String?> = Collections.synchronizedList(mutableListOf())

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            versions += exchange.requestHeaders.getFirst("X-Miga-App")
            val body = exchange.requestBody.readBytes().decodeToString()
            val (code, answer) = when {
                exchange.requestURI.path != "/sync/device" || !supported -> 404 to "{}"
                exchange.requestMethod == "PUT" -> {
                    name = json.decodeFromString(DeviceNameRequest.serializer(), body).label.trim()
                    if (name.isEmpty()) 400 to """{"message":"Escribe un nombre"}""" else 200 to device()
                }
                else -> 200 to device()
            }
            val bytes = answer.toByteArray()
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }

    private fun device() = json.encodeToString(DeviceDto.serializer(), DeviceDto("t1", name, 1000))

    private val connection = SyncConnection(
        id = 1L, label = "Casa", serverUrl = "http://127.0.0.1:${server.address.port}", namespaceId = "casa",
        accessToken = "token", lastSyncedRevision = 0, lastSyncedAt = null, lastSyncError = null
    )

    @After
    fun stop() = server.stop(0)

    @Test
    fun `a phone reads and sets its name, and says which Miga it runs`() = runBlocking {
        assertEquals(SyncDeviceResult.Success("Invitación 2026-12-02"), SyncClient.fetchDeviceName(connection))
        assertEquals(SyncDeviceResult.Success("Marta"), SyncClient.setDeviceName(connection, "Marta"))
        assertEquals(SyncDeviceResult.Success("Marta"), SyncClient.fetchDeviceName(connection))
        assertTrue(SyncClient.setDeviceName(connection, " ") is SyncDeviceResult.Error)
        assertTrue(versions.isNotEmpty() && versions.all { it == BuildConfig.VERSION_NAME })
    }

    @Test
    fun `a server before 1_4_0 cannot keep names`() = runBlocking {
        supported = false
        assertEquals(SyncDeviceResult.Unsupported, SyncClient.fetchDeviceName(connection))
        assertEquals(SyncDeviceResult.Unsupported, SyncClient.setDeviceName(connection, "Marta"))
    }
}
