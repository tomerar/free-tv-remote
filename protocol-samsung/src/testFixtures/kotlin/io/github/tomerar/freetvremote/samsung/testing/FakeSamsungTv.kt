package io.github.tomerar.freetvremote.samsung.testing

import io.github.tomerar.freetvremote.samsung.SamsungTls
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * A simulated Samsung TV for tests: the remote-control WebSocket and the device-info page over TLS with its own
 * certificate, the "Allow" prompt (answered by [allow]), tokens, and a record of everything received. Written from
 * the behaviour observed on a real UE65RU7100 (docs/specs/samsung/04-samsung-protocol.md).
 */
public class FakeSamsungTv : AutoCloseable {
    public enum class Allow { ACCEPT, DENY, IGNORE }

    private val certificate = HeldCertificate.Builder().commonName("SmartViewSDK").build()
    private val server = MockWebServer()
    private val sockets = CopyOnWriteArrayList<WebSocket>()

    /** What the user does with the Allow prompt when a client connects without a valid token. */
    @Volatile
    public var allow: Allow = Allow.ACCEPT

    /** The token the TV accepts without asking. */
    @Volatile
    public var validToken: String = "12345678"

    /** `on`, `standby`, or `null` for a TV that does not report its power state. */
    @Volatile
    public var powerState: String? = "on"

    /** When `false` the device-info page fails (a TV that went away). */
    @Volatile
    public var answersInfo: Boolean = true

    /** (Cmd, key) of every remote key received, e.g. ("Click", "KEY_HOME"). */
    public val keys: CopyOnWriteArrayList<Pair<String, String>> = CopyOnWriteArrayList()
    public val texts: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()
    public val launches: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()
    public val connections: AtomicInteger = AtomicInteger()
    public val prompts: AtomicInteger = AtomicInteger()

    public val host: String get() = server.hostName
    public val port: Int get() = server.port

    /** The key the app must pin for this TV. */
    public val pin: String get() = SamsungTls.publicKeyPin(certificate.certificate)

    public val infoUrl: String get() = "https://$host:$port/api/v2/"

    init {
        server.useHttps(
            HandshakeCertificates
                .Builder()
                .heldCertificate(certificate)
                .build()
                .sslSocketFactory(),
        )
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = answer(request)
            }
        server.start()
    }

    private fun answer(request: RecordedRequest): MockResponse {
        val url = request.url
        return when {
            url.encodedPath.startsWith("/api/v2/channels/samsung.remote.control") -> channel(url.queryParameter("token"))
            url.encodedPath == "/api/v2/" && answersInfo -> MockResponse.Builder().body(deviceInfo()).build()
            else -> MockResponse.Builder().code(SERVER_ERROR).build()
        }
    }

    private fun deviceInfo(): String {
        val power = powerState?.let { ""","PowerState":"$it"""" }.orEmpty()
        return """{"device":{"modelName":"UE65RU7100UXMI","name":"[TV] Samsung 7 Series (65)","OS":"Tizen",""" +
            """"TokenAuthSupport":"true","FrameTVSupport":"false"$power},"type":"Samsung SmartTV"}"""
    }

    private fun channel(token: String?): MockResponse {
        val firstMessage =
            when {
                token != null && token == validToken -> {
                    connect(token)
                }

                else -> {
                    prompts.incrementAndGet()
                    when (allow) {
                        Allow.ACCEPT -> connect(validToken)
                        Allow.DENY -> """{"event":"ms.channel.unauthorized"}"""
                        Allow.IGNORE -> null
                    }
                }
            }
        return MockResponse
            .Builder()
            .webSocketUpgrade(
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        sockets += webSocket
                        connections.incrementAndGet()
                        webSocket.send("""{"event":"ed.edenTV.update","data":{"update_type":"ed.edenApp.update"}}""")
                        firstMessage?.let { webSocket.send(it) }
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) = record(text)

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        sockets -= webSocket
                        webSocket.close(code, null)
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        sockets -= webSocket
                    }
                },
            ).build()
    }

    private fun connect(token: String) = """{"event":"ms.channel.connect","data":{"id":"x","token":"$token"}}"""

    private fun record(text: String) {
        val json = Json.parseToJsonElement(text).jsonObject
        val params = json["params"]?.jsonObject ?: return

        fun field(o: JsonObject, name: String) = o[name]?.jsonPrimitive?.contentOrNull
        when (field(json, "method")) {
            "ms.remote.control" -> {
                when (field(params, "TypeOfRemote")) {
                    "SendRemoteKey" -> keys += field(params, "Cmd").orEmpty() to field(params, "DataOfCmd").orEmpty()
                    "SendInputString" -> texts += String(Base64.getDecoder().decode(field(params, "Cmd").orEmpty()), Charsets.UTF_8)
                }
            }

            "ms.channel.emit" -> {
                if (field(params, "event") == "ed.apps.launch") {
                    params["data"]?.jsonObject?.let { launches += field(it, "appId").orEmpty() }
                }
            }
        }
    }

    /** Sends an event to every open connection, e.g. `ms.remote.imeStart`. */
    public fun sendEvent(event: String) {
        sockets.forEach { it.send("""{"event":"$event"}""") }
    }

    /** Closes every open connection from the TV's side. */
    public fun dropConnections() {
        sockets.forEach { it.close(GOING_AWAY, "going away") }
    }

    override fun close() {
        sockets.forEach { runCatching { it.close(GOING_AWAY, null) } }
        runCatching { server.close() }
    }

    private companion object {
        const val SERVER_ERROR = 500
        const val GOING_AWAY = 1001
    }
}
