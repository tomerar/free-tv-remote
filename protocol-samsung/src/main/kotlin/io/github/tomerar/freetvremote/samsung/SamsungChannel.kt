package io.github.tomerar.freetvremote.samsung

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.security.cert.X509Certificate
import java.util.Base64

/** How a connection attempt ended. */
public sealed interface SamsungConnectResult {
    /** The TV accepted this client. [token] is what it handed out (on the secure port), to send next time. */
    public data class Connected(
        val channel: SamsungChannel,
        val token: String?,
        /** Pin of the TV's certificate, read from this connection's handshake (`null` on the plain port). */
        val certificatePin: String? = null,
    ) : SamsungConnectResult

    /** The user chose Deny on the TV, or the TV refused this client. */
    public data object Denied : SamsungConnectResult

    /** Nobody answered the "Allow" prompt in time. */
    public data object TimedOut : SamsungConnectResult

    /** The TV could not be reached, or the connection broke before the TV answered. */
    public data class Failed(
        val reason: String,
    ) : SamsungConnectResult
}

/** An open remote-control channel to one Samsung TV. */
public class SamsungChannel internal constructor() {
    internal var socket: WebSocket? = null
    private val _events = MutableSharedFlow<SamsungEvent>(extraBufferCapacity = EVENT_BUFFER)
    private val _closed = MutableStateFlow(false)
    private val _closeReason = MutableStateFlow<String?>(null)

    /** Everything the TV sends after the connection was accepted. */
    public val events: SharedFlow<SamsungEvent> = _events.asSharedFlow()

    /** Becomes `true` once the TV or this side closed the channel. */
    public val closed: StateFlow<Boolean> = _closed.asStateFlow()

    /** Why the channel ended: the TV's close code, or the error that broke it. `null` while open or closed by us. */
    public val closeReason: StateFlow<String?> = _closeReason.asStateFlow()

    /** Queues [json] for sending. `false` when the channel is closed. */
    public fun send(json: String): Boolean = !_closed.value && socket?.send(json) == true

    public fun close() {
        socket?.close(NORMAL_CLOSURE, null)
        _closed.value = true
    }

    internal fun deliver(event: SamsungEvent) {
        _events.tryEmit(event)
    }

    internal fun markClosed(reason: String? = null) {
        if (reason != null && !_closed.value) _closeReason.value = reason
        _closed.value = true
    }

    private companion object {
        const val EVENT_BUFFER = 64
        const val NORMAL_CLOSURE = 1000
    }
}

/**
 * Opens the remote-control WebSocket of a Samsung TV. On the secure port the TV asks the user to Allow this client
 * the first time and then hands out a token; sending that token later skips the question (if the TV is set to ask
 * only the first time).
 */
public class SamsungConnector(
    private val client: OkHttpClient,
) {
    public suspend fun connect(
        host: String,
        clientName: String,
        token: String?,
        port: Int = SECURE_PORT,
        allowTimeoutMs: Long = ALLOW_TIMEOUT_MS,
        secure: Boolean = port != PLAIN_PORT,
    ): SamsungConnectResult {
        val channel = SamsungChannel()
        val outcome = CompletableDeferred<SamsungConnectResult>()
        var pin: String? = null
        val socket =
            client.newWebSocket(
                Request.Builder().url(channelUrl(host, port, clientName, token, secure)).build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        // From the handshake itself: also correct when TLS resumed a session and skipped the trust check.
                        pin = (response.handshake?.peerCertificates?.firstOrNull() as? X509Certificate)?.let(SamsungTls::publicKeyPin)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val event = SamsungEvent.parse(text) ?: return
                        if (outcome.isCompleted) {
                            channel.deliver(event)
                            return
                        }
                        when (event.event) {
                            SamsungEvent.CONNECT -> outcome.complete(SamsungConnectResult.Connected(channel, event.token ?: token, pin))
                            SamsungEvent.UNAUTHORIZED -> outcome.complete(SamsungConnectResult.Denied)
                            SamsungEvent.TIMEOUT -> outcome.complete(SamsungConnectResult.TimedOut)
                            else -> Unit // other start-up events: keep waiting for the answer
                        }
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        outcome.complete(SamsungConnectResult.Failed("closed by the TV ($code)"))
                        channel.markClosed("closed by the TV (code $code${if (reason.isBlank()) "" else ", $reason"})")
                        webSocket.close(code, null)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        channel.markClosed()
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        outcome.complete(SamsungConnectResult.Failed(t::class.java.name))
                        channel.markClosed("broken: ${t::class.java.simpleName}${t.message?.let { ": $it" }.orEmpty()}")
                    }
                },
            )
        channel.socket = socket
        val result = withTimeoutOrNull(allowTimeoutMs) { outcome.await() } ?: SamsungConnectResult.TimedOut
        if (result !is SamsungConnectResult.Connected) socket.cancel()
        return result
    }

    public companion object {
        public const val PLAIN_PORT: Int = 8001
        public const val SECURE_PORT: Int = 8002
        public const val ALLOW_TIMEOUT_MS: Long = 35_000

        /**
         * `ws[s]://host:port/api/v2/channels/samsung.remote.control?name=<base64 name>[&token=…]`. Everything but the plain
         * port 8001 is TLS, and the token is only ever sent over TLS.
         */
        public fun channelUrl(host: String, port: Int, clientName: String, token: String?, secure: Boolean = port != PLAIN_PORT): HttpUrl =
            HttpUrl
                .Builder()
                .scheme(if (secure) "https" else "http") // OkHttp maps these to wss / ws
                .host(host)
                .port(port)
                .addPathSegments("api/v2/channels/samsung.remote.control")
                .addQueryParameter("name", Base64.getEncoder().encodeToString(clientName.toByteArray(Charsets.UTF_8)))
                .apply { if (secure && token != null) addQueryParameter("token", token) }
                .build()
    }
}
