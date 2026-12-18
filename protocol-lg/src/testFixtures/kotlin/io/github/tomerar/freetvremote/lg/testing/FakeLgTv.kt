package io.github.tomerar.freetvremote.lg.testing

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * A simulated LG webOS TV for tests: the SSAP main socket (TLS like port 3001, or plain like 3000), the "accept this
 * app" prompt (answered by [prompt]), client keys, subscriptions with pushed updates, the button socket, and a record of
 * everything received. Written from the protocol as described in docs/specs/lg/04-lg-protocol.md.
 */
public class FakeLgTv(
    public val secure: Boolean = true,
) : AutoCloseable {
    /** DROP: the question is shown, then the TV breaks the connection (seen on a real TV). */
    public enum class Prompt { ACCEPT, DENY, IGNORE, DROP }

    private val certificate = HeldCertificate.Builder().commonName("LGE TV SSG").build()
    private val server = MockWebServer()
    private val mainSockets = CopyOnWriteArrayList<WebSocket>()
    private val registered = ConcurrentHashMap.newKeySet<WebSocket>()

    /** uri → (socket, subscription id) of every live subscription. */
    private val subscriptions = ConcurrentHashMap<String, CopyOnWriteArrayList<Pair<WebSocket, String>>>()

    @Volatile public var prompt: Prompt = Prompt.ACCEPT

    /** The key the TV knows; a client registering with it is accepted without a question. */
    @Volatile public var validKey: String = "0123456789abcdef0123456789abcdef"

    /** The TV's power state, or `null` for an older TV without the power service. */
    @Volatile public var powerState: String? = "Active"

    @Volatile public var volume: Int = 12

    @Volatile public var muted: Boolean = false

    @Volatile public var foregroundApp: String = "com.webos.app.home"

    @Volatile public var keyboardFocus: Boolean = false

    /** When `false` the TV refuses the button socket (as newer firmware does without the right permission). */
    @Volatile public var allowsButtons: Boolean = true

    public val macs: List<String> = listOf("AA:BB:CC:00:11:22", "AA:BB:CC:00:11:33")

    public val buttons: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()
    public val requests: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()
    public val texts: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()
    public val launches: CopyOnWriteArrayList<String> = CopyOnWriteArrayList()
    public val prompts: AtomicInteger = AtomicInteger()
    public val connections: AtomicInteger = AtomicInteger()

    /** Every register message's manifest, as sent. */
    public val manifests: CopyOnWriteArrayList<JsonObject> = CopyOnWriteArrayList()

    public val host: String get() = server.hostName
    public val port: Int get() = server.port

    init {
        if (secure) {
            server.useHttps(
                HandshakeCertificates
                    .Builder()
                    .heldCertificate(certificate)
                    .build()
                    .sslSocketFactory(),
            )
        }
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    when (request.url.encodedPath) {
                        "/" -> MockResponse.Builder().webSocketUpgrade(MainListener()).build()
                        BUTTON_PATH -> MockResponse.Builder().webSocketUpgrade(ButtonListener()).build()
                        else -> MockResponse.Builder().code(NOT_FOUND).build()
                    }
            }
        server.start()
    }

    private inner class MainListener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            mainSockets += webSocket
            connections.incrementAndGet()
        }

        override fun onMessage(webSocket: WebSocket, text: String) = handle(webSocket, Json.parseToJsonElement(text).jsonObject)

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            forget(webSocket)
            webSocket.close(code, null)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = forget(webSocket)
    }

    private inner class ButtonListener : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            text.lines().firstOrNull { it.startsWith("name:") }?.let { buttons += it.removePrefix("name:") }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, null)
        }
    }

    private fun forget(socket: WebSocket) {
        mainSockets -= socket
        registered -= socket
        subscriptions.values.forEach { list -> list.removeAll { it.first === socket } }
    }

    private fun handle(socket: WebSocket, message: JsonObject) {
        val type = message.text("type")
        val id = message.text("id").orEmpty()
        val payload = message["payload"] as? JsonObject ?: JsonObject(emptyMap())
        when (type) {
            "hello" -> {
                reply(socket, "hello", id, buildJsonObject { put("deviceOS", "webOS") })
            }

            "register" -> {
                register(socket, id, payload)
            }

            "request", "subscribe" -> {
                if (socket !in registered) return error(socket, id, "401 insufficient permissions")
                val uri = message.text("uri").orEmpty()
                requests += uri
                if (type == "subscribe") subscribe(socket, id, uri) else request(socket, id, uri, payload)
            }
        }
    }

    private fun register(socket: WebSocket, id: String, payload: JsonObject) {
        (payload["manifest"] as? JsonObject)?.let { manifests += it }
        if (payload.text("client-key") == validKey) return accept(socket, id)
        prompts.incrementAndGet()
        reply(socket, "response", id, buildJsonObject { put("pairingType", "PROMPT") })
        when (prompt) {
            Prompt.ACCEPT -> {
                accept(socket, id)
            }

            Prompt.DENY -> {
                error(socket, id, "403 User denied access")
            }

            Prompt.IGNORE -> {
                Unit
            }

            Prompt.DROP -> {
                // Like a real TV: the question stays up a moment, then the connection breaks. Cancelling at once
                // could discard the question before it is sent.
                Thread {
                    Thread.sleep(DROP_AFTER_MS)
                    socket.cancel()
                }.apply { isDaemon = true }.start()
            }
        }
    }

    private fun accept(socket: WebSocket, id: String) {
        registered += socket
        reply(socket, "registered", id, buildJsonObject { put("client-key", validKey) })
    }

    @Suppress("CyclomaticComplexMethod")
    private fun request(socket: WebSocket, id: String, uri: String, payload: JsonObject) {
        val name = uri.removePrefix("ssap://")
        when (name) {
            "system/getSystemInfo" -> {
                ok(socket, id) { put("modelName", "OLED55C1PVB") }
            }

            "com.webos.service.connectionmanager/getinfo" -> {
                ok(socket, id) {
                    put("wiredInfo", buildJsonObject { put("macAddress", macs[0]) })
                    put("wifiInfo", buildJsonObject { put("macAddress", macs[1]) })
                }
            }

            "com.webos.applicationManager/listLaunchPoints" -> {
                ok(socket, id) {
                    put(
                        "launchPoints",
                        buildJsonArray {
                            add(point("netflix", "Netflix"))
                            add(point("youtube.leanback.v4", "YouTube"))
                            add(point("com.webos.app.home", "Home"))
                        },
                    )
                }
            }

            "com.webos.service.networkinput/getPointerInputSocket" -> {
                if (!allowsButtons) return error(socket, id, "401 insufficient permissions")
                ok(socket, id) { put("socketPath", "${if (secure) "wss" else "ws"}://$host:$port$BUTTON_PATH") }
            }

            "audio/volumeUp", "audio/volumeDown" -> {
                volume += if (name.endsWith("Up")) 1 else -1
                ok(socket, id) {}
                push("ssap://audio/getVolume", volumePayload())
            }

            "system/turnOff" -> {
                ok(socket, id) {}
                setPower("Active Standby", processing = "Request Active Standby")
            }

            "system.launcher/launch" -> {
                val app = payload.text("id").orEmpty()
                launches += app
                ok(socket, id) { put("id", app) }
                openApp(app)
            }

            "com.webos.service.ime/insertText" -> {
                texts += payload.text("text").orEmpty()
                ok(socket, id) {}
            }

            "com.webos.service.ime/sendEnterKey" -> {
                texts += "<enter>"
                ok(socket, id) {}
            }

            "com.webos.service.ime/deleteCharacters" -> {
                texts += "<delete ${(payload["count"] as? JsonPrimitive)?.intOrNull}>"
                ok(socket, id) {}
            }

            else -> {
                error(socket, id, "404 no such service or method")
            }
        }
    }

    private fun subscribe(socket: WebSocket, id: String, uri: String) {
        val first =
            when (uri) {
                "ssap://com.webos.service.tvpower/power/getPowerState" -> powerState?.let { powerPayload(it, null) }
                "ssap://audio/getVolume" -> volumePayload()
                "ssap://com.webos.applicationManager/getForegroundAppInfo" -> appPayload()
                "ssap://com.webos.service.ime/registerRemoteKeyboard" -> keyboardPayload()
                else -> null
            } ?: return error(socket, id, "404 no such service or method")
        subscriptions.getOrPut(uri) { CopyOnWriteArrayList() } += socket to id
        reply(socket, "response", id, first)
    }

    /** The TV changes its power state (and tells every subscriber). */
    public fun setPower(state: String, processing: String? = null) {
        powerState = state
        push("ssap://com.webos.service.tvpower/power/getPowerState", powerPayload(state, processing))
    }

    public fun openApp(app: String) {
        foregroundApp = app
        push("ssap://com.webos.applicationManager/getForegroundAppInfo", appPayload())
    }

    public fun showKeyboard(focus: Boolean) {
        keyboardFocus = focus
        push("ssap://com.webos.service.ime/registerRemoteKeyboard", keyboardPayload())
    }

    /** Closes every main connection from the TV's side. */
    public fun dropConnections() {
        mainSockets.forEach { it.close(GOING_AWAY, "going away") }
    }

    private fun push(uri: String, payload: JsonObject) {
        subscriptions[uri].orEmpty().forEach { (socket, id) -> reply(socket, "response", id, payload) }
    }

    private fun powerPayload(state: String, processing: String?) =
        buildJsonObject {
            put("returnValue", true)
            put("state", state)
            if (processing != null) put("processing", processing)
        }

    private fun volumePayload() =
        buildJsonObject {
            put("returnValue", true)
            put(
                "volumeStatus",
                buildJsonObject {
                    put("volume", volume)
                    put("muteStatus", muted)
                },
            )
        }

    private fun appPayload() =
        buildJsonObject {
            put("returnValue", true)
            put("appId", foregroundApp)
        }

    private fun keyboardPayload() =
        buildJsonObject { put("currentWidget", buildJsonObject { put("focus", keyboardFocus) }) }

    private fun point(id: String, title: String) =
        buildJsonObject {
            put("id", id)
            put("title", title)
        }

    private fun ok(socket: WebSocket, id: String, fields: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) =
        reply(
            socket,
            "response",
            id,
            buildJsonObject {
                put("returnValue", true)
                fields()
            },
        )

    private fun reply(socket: WebSocket, type: String, id: String, payload: JsonObject) {
        socket.send(
            buildJsonObject {
                put("type", type)
                put("id", id)
                put("payload", payload)
            }.toString(),
        )
    }

    private fun error(socket: WebSocket, id: String, error: String) {
        socket.send(
            buildJsonObject {
                put("type", "error")
                put("id", id)
                put("error", error)
                put("payload", JsonObject(emptyMap()))
            }.toString(),
        )
    }

    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    override fun close() {
        mainSockets.forEach { runCatching { it.close(GOING_AWAY, null) } }
        runCatching { server.close() }
    }

    private companion object {
        const val BUTTON_PATH = "/resources/test/netinput.pointer.sock"
        const val NOT_FOUND = 404
        const val GOING_AWAY = 1001
        const val DROP_AFTER_MS = 200L
    }
}
