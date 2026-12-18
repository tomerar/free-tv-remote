package io.github.tomerar.freetvremote.lg

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** A port the TV may listen on: 3001 with TLS (newer firmware), 3000 without (older TVs). */
public data class LgPort(
    val port: Int,
    val secure: Boolean,
) {
    public companion object {
        public val SECURE: LgPort = LgPort(3001, secure = true)
        public val PLAIN: LgPort = LgPort(3000, secure = false)
        public val DEFAULT: List<LgPort> = listOf(SECURE, PLAIN)
    }
}

/** How a connection attempt ended. */
public sealed interface LgConnectResult {
    /** The TV registered this app. Save [clientKey]; [certificatePin] is informational only (spec decision L3). */
    public data class Connected(
        val channel: LgChannel,
        val clientKey: String,
        val port: LgPort,
        val certificatePin: String?,
    ) : LgConnectResult

    /** The user declined on the TV, or the TV refused this app (for example a key it no longer knows). */
    public data class Denied(
        val reason: String,
    ) : LgConnectResult

    /** Nobody answered the question on the TV in time. */
    public data object TimedOut : LgConnectResult

    /** The TV could not be reached or answered with an error; trying again may help. [reason] is for the log only. */
    public data class Failed(
        val reason: String,
    ) : LgConnectResult
}

/**
 * An open, registered main socket to one LG TV. Requests get their reply by id; subscriptions get every update the TV
 * pushes under their id.
 */
public class LgChannel internal constructor(
    /** The port this channel uses (the button socket must use the same kind). */
    public val port: LgPort,
) {
    internal var socket: WebSocket? = null
    private val counter = AtomicInteger()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<LgFrame>>()
    private val subscriptions = ConcurrentHashMap<String, (LgFrame) -> Unit>()
    private val _closed = MutableStateFlow(false)
    private val _closeReason = MutableStateFlow<String?>(null)

    public val closed: StateFlow<Boolean> = _closed.asStateFlow()

    /** Why the channel ended; `null` while open or when this side closed it. */
    public val closeReason: StateFlow<String?> = _closeReason.asStateFlow()

    /** Sends a request without waiting for the reply. `false` when the channel is closed. */
    public fun send(uri: String, payload: JsonObject? = null): Boolean = raw(LgMessages.request(nextId(), uri, payload))

    /** Sends a request and waits for its reply; `null` when the channel closed or the TV did not answer in time. */
    public suspend fun request(uri: String, payload: JsonObject? = null, timeoutMs: Long = REQUEST_TIMEOUT_MS): LgFrame? {
        val id = nextId()
        val reply = CompletableDeferred<LgFrame>()
        pending[id] = reply
        try {
            if (!raw(LgMessages.request(id, uri, payload))) return null
            return withTimeoutOrNull(timeoutMs) { reply.await() }
        } finally {
            pending.remove(id)
        }
    }

    /** Subscribes to [uri]: [onUpdate] gets the first answer and every later update (or the error, if unsupported). */
    public fun subscribe(uri: String, onUpdate: (LgFrame) -> Unit): Boolean {
        val id = nextId()
        subscriptions[id] = onUpdate
        return raw(LgMessages.subscribe(id, uri)).also { if (!it) subscriptions.remove(id) }
    }

    public fun close() {
        socket?.close(NORMAL_CLOSURE, null)
        markClosed()
    }

    private fun nextId(): String = "${counter.incrementAndGet()}"

    private fun raw(text: String): Boolean = !_closed.value && socket?.send(text) == true

    internal fun deliver(frame: LgFrame) {
        val id = frame.id ?: return
        pending[id]?.complete(frame) ?: subscriptions[id]?.invoke(frame)
    }

    internal fun markClosed(reason: String? = null) {
        if (reason != null && !_closed.value) _closeReason.value = reason
        _closed.value = true
        pending.values.forEach { it.cancel() }
    }

    private companion object {
        const val NORMAL_CLOSURE = 1000
        const val REQUEST_TIMEOUT_MS = 5_000L
    }
}

/**
 * Opens the main socket of an LG TV (3001 with TLS, else 3000), says hello and registers. With a saved key the TV
 * answers at once; without one (or with a key it forgot) it asks the user, and the wait is longer.
 */
public class LgConnector(
    private val client: OkHttpClient,
    private val log: (String) -> Unit = {},
) {
    public suspend fun connect(
        host: String,
        clientKey: String?,
        ports: List<LgPort> = LgPort.DEFAULT,
        /** How long to wait for the TV to answer the registration before it shows a question. */
        answerTimeoutMs: Long = ANSWER_TIMEOUT_MS,
        /** How long to wait once the TV shows the question (it gives up after about 2 minutes). */
        promptTimeoutMs: Long = PROMPT_TIMEOUT_MS,
        onPrompt: () -> Unit = {},
    ): LgConnectResult {
        var last: LgConnectResult = LgConnectResult.Failed("no port to try")
        for (port in ports) {
            val result = attempt(host, port, clientKey, answerTimeoutMs, promptTimeoutMs, onPrompt)
            if (result != null) return result
            last = LgConnectResult.Failed("port ${port.port} did not open")
            log("lg: port ${port.port} did not open")
        }
        return last
    }

    /** `null` when the socket did not open: try the next port. */
    @Suppress("LongParameterList")
    private suspend fun attempt(
        host: String,
        port: LgPort,
        clientKey: String?,
        answerTimeoutMs: Long,
        promptTimeoutMs: Long,
        onPrompt: () -> Unit,
    ): LgConnectResult? {
        val channel = LgChannel(port)
        val opened = CompletableDeferred<Boolean>()
        val prompted = CompletableDeferred<Unit>()
        val outcome = CompletableDeferred<LgConnectResult>()
        var pin: String? = null
        val listener =
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    pin = (response.handshake?.peerCertificates?.firstOrNull() as? X509Certificate)?.let(LgTls::publicKeyPin)
                    opened.complete(true)
                    webSocket.send(LgMessages.hello())
                    webSocket.send(LgMessages.register(clientKey))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val frame = LgFrame.parse(text) ?: return
                    if (outcome.isCompleted) {
                        channel.deliver(frame)
                    } else if (frame.id == LgMessages.REGISTER_ID) {
                        onRegisterReply(frame, channel, clientKey, port, pin, prompted, outcome, onPrompt)
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    outcome.complete(LgConnectResult.Failed("closed by the TV ($code)"))
                    channel.markClosed("closed by the TV (code $code${if (reason.isBlank()) "" else ", $reason"})")
                    webSocket.close(code, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = channel.markClosed()

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    opened.complete(false)
                    outcome.complete(LgConnectResult.Failed(t::class.java.simpleName))
                    channel.markClosed("broken: ${t::class.java.simpleName}${t.message?.let { ": $it" }.orEmpty()}")
                }
            }
        val url = "${if (port.secure) "wss" else "ws"}://${bracketed(host)}:${port.port}/"
        val socket = client.newWebSocket(Request.Builder().url(url).build(), listener)
        channel.socket = socket
        if (withTimeoutOrNull(OPEN_TIMEOUT_MS) { opened.await() } != true) {
            socket.cancel()
            return null
        }
        // Either the answer comes quickly, or the TV says it is asking the user: then wait for the user instead.
        val early: LgConnectResult? =
            withTimeoutOrNull(answerTimeoutMs) {
                select<LgConnectResult?> {
                    outcome.onAwait { it }
                    prompted.onAwait { null }
                }
            }
        val result =
            when {
                early != null -> early
                outcome.isCompleted -> outcome.await()
                prompted.isCompleted -> withTimeoutOrNull(promptTimeoutMs) { outcome.await() } ?: LgConnectResult.TimedOut
                else -> LgConnectResult.TimedOut
            }
        if (result !is LgConnectResult.Connected) socket.cancel()
        // The TV was reachable and asked the user; a connection broken after that means its question went away.
        if (result is LgConnectResult.Failed && prompted.isCompleted) {
            log("lg: the connection ended while the TV was asking (${result.reason})")
            return LgConnectResult.TimedOut
        }
        return result
    }

    @Suppress("LongParameterList")
    private fun onRegisterReply(
        frame: LgFrame,
        channel: LgChannel,
        clientKey: String?,
        port: LgPort,
        pin: String?,
        prompted: CompletableDeferred<Unit>,
        outcome: CompletableDeferred<LgConnectResult>,
        onPrompt: () -> Unit,
    ) {
        when {
            frame.type == "registered" -> {
                val key = frame.payload.string("client-key") ?: clientKey
                outcome.complete(
                    if (key == null) {
                        LgConnectResult.Failed("registered without a key")
                    } else {
                        LgConnectResult.Connected(channel, key, port, pin)
                    },
                )
            }

            frame.type == "error" || frame.error != null -> {
                outcome.complete(classifyError(frame.error.orEmpty(), wasPrompted = prompted.isCompleted))
            }

            frame.payload.string("pairingType") == "PROMPT" -> {
                if (prompted.complete(Unit)) onPrompt()
            }
        }
    }

    public companion object {
        public const val ANSWER_TIMEOUT_MS: Long = 10_000
        public const val PROMPT_TIMEOUT_MS: Long = 130_000
        private const val OPEN_TIMEOUT_MS = 5_000L

        /**
         * A registration error. "Denied", "rejected" or "declined" (and any 403) mean the TV said no. After the question
         * was shown, any other error is the TV giving up on it. Anything else (for example "400 prevent registering"
         * while the TV starts) is worth retrying.
         */
        public fun classifyError(error: String, wasPrompted: Boolean): LgConnectResult {
            val text = error.lowercase()
            return when {
                listOf("denied", "reject", "decline", "403").any { it in text } -> LgConnectResult.Denied(error)
                wasPrompted -> LgConnectResult.TimedOut
                else -> LgConnectResult.Failed(error.ifBlank { "registration error" })
            }
        }

        private fun bracketed(host: String) = if (':' in host && !host.startsWith("[")) "[$host]" else host
    }
}
