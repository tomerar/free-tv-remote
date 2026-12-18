package io.github.tomerar.freetvremote.lg

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * The TV's second socket, for remote buttons. Its address is asked on the main socket; it is opened on first use and
 * again after it closed. The TV sends nothing back on it.
 */
internal class LgInputSocket(
    private val client: OkHttpClient,
    private val log: (String) -> Unit,
) {
    private val mutex = Mutex()

    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    private var open = false

    suspend fun send(channel: LgChannel, text: String): Boolean {
        val target = mutex.withLock { if (open) socket else connect(channel) } ?: return false
        return target.send(text)
    }

    fun close() {
        socket?.close(NORMAL_CLOSURE, null)
        socket = null
        open = false
    }

    private suspend fun connect(channel: LgChannel): WebSocket? {
        val reply = channel.request(LgUris.POINTER_SOCKET)
        val path = reply?.payload?.string("socketPath")
        if (reply == null || reply.isError || path == null) {
            log("lg: the TV did not give a button socket (${reply?.error ?: if (reply == null) "no answer" else "no address"})")
            return null
        }
        val opened = CompletableDeferred<Boolean>()
        val listener =
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    open = true
                    opened.complete(true)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    open = false
                    webSocket.close(code, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    open = false
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    open = false
                    opened.complete(false)
                    log("lg: button socket broke (${t::class.java.simpleName})")
                }
            }
        val created = client.newWebSocket(Request.Builder().url(normalize(path, channel.port)).build(), listener)
        if (withTimeoutOrNull(OPEN_TIMEOUT_MS) { opened.await() } != true) {
            created.cancel()
            log("lg: button socket did not open")
            return null
        }
        socket = created
        return created
    }

    companion object {
        private const val NORMAL_CLOSURE = 1000
        private const val OPEN_TIMEOUT_MS = 5_000L
        private const val HOST_GROUP = 2
        private const val PORT_GROUP = 3
        private const val PATH_GROUP = 4
        private val URL = Regex("""^(wss?)://(\[[^\]]+]|[^/:]+)(?::(\d+))?(/.*)?$""")

        /**
         * The TV may hand out a `wss://…:3001/…` address while the main socket uses plain port 3000 (or the other way
         * round): use the same kind as the main socket. Other addresses are kept as they are.
         */
        fun normalize(path: String, main: LgPort): String {
            val match = URL.matchEntire(path) ?: return path
            val groups = match.groupValues
            val known = groups[PORT_GROUP].toIntOrNull() in setOf(LgPort.SECURE.port, LgPort.PLAIN.port)
            if (!known) return path
            return "${if (main.secure) "wss" else "ws"}://${groups[HOST_GROUP]}:${main.port}${groups[PATH_GROUP]}"
        }
    }
}
