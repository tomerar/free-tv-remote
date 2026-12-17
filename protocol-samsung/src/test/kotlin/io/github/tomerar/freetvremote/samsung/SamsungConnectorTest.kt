package io.github.tomerar.freetvremote.samsung

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** The connection handshake against a scripted fake TV (plain port, so no TLS is needed here). */
class SamsungConnectorTest {
    private val server = MockWebServer()
    private val received = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private fun tv(firstMessages: List<String>) {
        server.enqueue(
            MockResponse
                .Builder()
                .webSocketUpgrade(
                    object : WebSocketListener() {
                        override fun onOpen(webSocket: WebSocket, response: Response) {
                            firstMessages.forEach { webSocket.send(it) }
                        }

                        override fun onMessage(webSocket: WebSocket, text: String) {
                            received += text
                            webSocket.send("""{"event":"echo"}""")
                        }

                        // Answer the client's close, as a TV does, so the server can shut down cleanly.
                        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                            webSocket.close(code, null)
                        }
                    },
                ).build(),
        )
    }

    private fun connect(timeoutMs: Long = 5_000) =
        runBlocking {
            SamsungConnector(
                OkHttpClient(),
            ).connect(server.hostName, "Test", token = null, port = server.port, allowTimeoutMs = timeoutMs, secure = false)
        }

    @Test
    fun `allow on the TV connects, and keys and events flow both ways`() =
        runBlocking {
            tv(listOf("""{"event":"ed.edenTV.update"}""", """{"event":"ms.channel.connect","data":{"token":"777"}}"""))
            val result = connect() as SamsungConnectResult.Connected
            assertEquals("777", result.token)
            // Listen first: events are not replayed to late listeners.
            val echoed = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(5_000) { result.channel.events.first() } }
            assertTrue(result.channel.send(SamsungMessages.key("KEY_HOME")))
            val echo = echoed.await()
            assertEquals("echo", echo.event)
            assertTrue(received.single().contains("KEY_HOME"))
            result.channel.close()
        }

    @Test
    fun `when the TV closes the channel the reason is kept`() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .webSocketUpgrade(
                        object : WebSocketListener() {
                            override fun onOpen(webSocket: WebSocket, response: Response) {
                                webSocket.send("""{"event":"ms.channel.connect","data":{"token":"1"}}""")
                                webSocket.close(1001, "going away")
                            }
                        },
                    ).build(),
            )
            val result = connect() as SamsungConnectResult.Connected
            assertEquals(null, result.certificatePin) // plain port: no certificate
            withTimeout(5_000) { result.channel.closed.first { it } }
            assertTrue(
                result.channel.closeReason.value
                    .orEmpty(),
                result.channel.closeReason.value
                    .orEmpty()
                    .contains("1001"),
            )
        }

    @Test
    fun `deny on the TV is reported as denied`() {
        tv(listOf("""{"event":"ms.channel.unauthorized"}"""))
        assertEquals(SamsungConnectResult.Denied, connect())
    }

    @Test
    fun `no answer in time is a timeout`() {
        tv(emptyList())
        assertEquals(SamsungConnectResult.TimedOut, connect(timeoutMs = 300))
    }

    @Test
    fun `nothing listening is a failure`() {
        val port = server.port
        server.close()
        val result =
            runBlocking {
                SamsungConnector(
                    OkHttpClient(),
                ).connect("127.0.0.1", "Test", null, port = port, allowTimeoutMs = 3_000, secure = false)
            }
        assertTrue(result.toString(), result is SamsungConnectResult.Failed || result is SamsungConnectResult.TimedOut)
    }
}
