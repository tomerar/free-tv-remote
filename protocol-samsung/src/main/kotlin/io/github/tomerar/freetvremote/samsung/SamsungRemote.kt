package io.github.tomerar.freetvremote.samsung

import io.github.tomerar.freetvremote.core.Capabilities
import io.github.tomerar.freetvremote.core.ConnectionState
import io.github.tomerar.freetvremote.core.FailureReason
import io.github.tomerar.freetvremote.core.KeyCodes
import io.github.tomerar.freetvremote.core.KeyDirection
import io.github.tomerar.freetvremote.core.TvRemote
import io.github.tomerar.freetvremote.core.TvState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/** Settings of a [SamsungRemote]; tests shorten the timings. */
public data class SamsungRemoteConfig(
    val port: Int = SamsungConnector.SECURE_PORT,
    val clientName: String = DEFAULT_CLIENT_NAME,
    /** How long to wait for the TV's answer when connecting with a saved token (normally instant). */
    val connectTimeoutMs: Long = 12_000,
    /** The TV is asked for its power state this often while connected; two failed answers in a row mean it is gone. */
    val pollMs: Long = 10_000,
    val backoffMs: List<Long> = DEFAULT_BACKOFF_MS,
    /** Where the TV's device info is read (plain HTTP port 8001 on a real TV). */
    val infoUrl: (host: String) -> String = { SamsungRest.infoUrl(it) },
) {
    public companion object {
        public const val DEFAULT_CLIENT_NAME: String = "Free TV Remote"
        public val DEFAULT_BACKOFF_MS: List<Long> = listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 30_000L)
    }
}

/**
 * A live link to a paired Samsung TV (Tizen, 2016+): the remote-control WebSocket on port 8002 with the saved token,
 * the TV's certificate pinned. Like Android TV's `RemoteSession` it reconnects with backoff, keeps [connectionState]
 * and [tvState] up to date, and is driven by `start` / `stop` from the app's scope.
 *
 * Power state comes from the TV's device info (`PowerState`), asked right after connecting and then every
 * [SamsungRemoteConfig.pollMs]; [TvState.isOnFresh] is set only from such an answer on the current connection.
 */
public class SamsungRemote(
    private val scope: CoroutineScope,
    private val host: String,
    private var token: String?,
    pin: String,
    private val config: SamsungRemoteConfig = SamsungRemoteConfig(),
    /** Called when the TV hands out a new token (it asked the user to Allow again); the app saves it. */
    private val onToken: (String) -> Unit = {},
    private val log: (String) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    client: OkHttpClient? = null,
) : TvRemote {
    @Volatile
    private var certificateChanged = false
    private val http: OkHttpClient = client ?: SamsungTls.pinnedClient(pin) { certificateChanged = true }
    private val connector = SamsungConnector(http)
    private val rest = SamsungRest(http)

    private val lock = Any()
    private var generation = 0L
    private var job: Job? = null
    private var channel: SamsungChannel? = null
    private var textStarted = false
    private var playing = true // play/pause alternates; assume something is playing at first

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    private val _tvState = MutableStateFlow(TvState())
    private val _connectedSince = MutableStateFlow<Long?>(null)

    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()
    override val tvState: StateFlow<TvState> = _tvState.asStateFlow()
    override val connectedSince: StateFlow<Long?> = _connectedSince.asStateFlow()
    override val capabilities: Capabilities =
        Capabilities(
            text = true,
            textRequestSignal = true,
            appLaunch = true,
            unsupportedKeys = SamsungKeys.UNSUPPORTED,
        )

    override fun start() {
        synchronized(lock) {
            if (job?.isActive == true) return
            val gen = ++generation
            publish(ConnectionState.Connecting)
            job = scope.launch { supervise(gen) }
        }
    }

    override fun stop() {
        synchronized(lock) {
            generation++
            job?.cancel()
            job = null
            channel?.close()
            channel = null
            publish(ConnectionState.Idle)
        }
    }

    private fun publish(state: ConnectionState) {
        _connectedSince.value = if (state == ConnectionState.Connected) _connectedSince.value ?: clock() else null
        _connectionState.value = state
    }

    private inline fun ifCurrent(gen: Long, block: () -> Unit) {
        synchronized(lock) { if (gen == generation) block() }
    }

    private suspend fun supervise(gen: Long) {
        var attempt = 0
        while (true) {
            _tvState.update { it.copy(isOnFresh = false, textFieldActive = false) }
            val result = connector.connect(host, config.clientName, token, config.port, config.connectTimeoutMs)
            when (result) {
                is SamsungConnectResult.Connected -> {
                    attempt = 0
                    runConnection(gen, result)
                }

                SamsungConnectResult.Denied -> {
                    log("samsung: the TV refused this phone")
                    return fail(gen, FailureReason.NOT_PAIRED)
                }

                is SamsungConnectResult.Failed -> {
                    if (certificateChanged) {
                        log("samsung: the TV presented a different certificate")
                        return fail(gen, FailureReason.CERTIFICATE_MISMATCH)
                    }
                    log("samsung: could not connect (${result.reason.substringAfterLast('.')})")
                    ifCurrent(gen) { _tvState.update { it.copy(isOn = false, isOnFresh = false) } }
                }

                SamsungConnectResult.TimedOut -> {
                    log("samsung: no answer (the TV may be asking to Allow this phone)")
                }
            }
            val wait = config.backoffMs[attempt.coerceAtMost(config.backoffMs.lastIndex)]
            attempt++
            ifCurrent(gen) { publish(ConnectionState.Reconnecting(attempt, wait)) }
            delay(wait)
            ifCurrent(gen) { publish(ConnectionState.Connecting) }
        }
    }

    private fun fail(gen: Long, reason: FailureReason) {
        ifCurrent(gen) { publish(ConnectionState.Failed(reason)) }
    }

    /** Runs one accepted connection until the TV closes it or stops answering. */
    private suspend fun runConnection(gen: Long, connected: SamsungConnectResult.Connected) {
        val mine = connected.channel
        connected.token?.takeIf { it != token }?.let {
            token = it
            onToken(it)
        }
        var current = false
        ifCurrent(gen) {
            current = true
            channel = mine
            textStarted = false
            publish(ConnectionState.Connected)
        }
        if (!current) {
            mine.close()
            return
        }
        log("samsung: connected")
        val events = scope.launch { mine.events.collect { onEvent(gen, it) } }
        try {
            var misses = 0
            while (!mine.closed.value && misses < MAX_POLL_MISSES) {
                misses = if (pollPower(gen)) 0 else misses + 1
                withTimeoutOrNull(config.pollMs) { mine.closed.first { it } }
            }
            log("samsung: connection ended (${mine.closeReason.value ?: "the TV stopped answering"})")
        } finally {
            events.cancel()
            mine.close()
            synchronized(lock) { if (channel === mine) channel = null }
        }
    }

    /** Asks the TV for its power state; `true` when it answered. */
    private suspend fun pollPower(gen: Long): Boolean {
        val info = rest.deviceInfo(config.infoUrl(host)) ?: return false
        ifCurrent(gen) {
            _tvState.update {
                it.copy(
                    isOn = info.powerState?.let { power -> power.equals("on", ignoreCase = true) } ?: it.isOn,
                    isOnFresh = info.powerState != null,
                    deviceModel = info.modelName ?: it.deviceModel,
                    deviceVendor = "Samsung",
                )
            }
        }
        return true
    }

    private fun onEvent(gen: Long, event: SamsungEvent) {
        when (event.event) {
            IME_START -> ifCurrent(gen) { _tvState.update { it.copy(textFieldActive = true) } }
            IME_END -> ifCurrent(gen) { _tvState.update { it.copy(textFieldActive = false) } }
            else -> Unit
        }
    }

    override suspend fun sendKey(code: Int, direction: KeyDirection): Boolean {
        val name =
            if (code == KeyCodes.MEDIA_PLAY_PAUSE) {
                if (direction != KeyDirection.SHORT) return false
                (if (playing) SamsungKeys.PAUSE else SamsungKeys.PLAY).also { playing = !playing }
            } else {
                SamsungKeys.MAP[code] ?: return false
            }
        val command =
            when (direction) {
                KeyDirection.SHORT -> SamsungMessages.KeyCommand.CLICK
                KeyDirection.START_LONG -> SamsungMessages.KeyCommand.PRESS
                KeyDirection.END_LONG -> SamsungMessages.KeyCommand.RELEASE
            }
        return send(SamsungMessages.key(name, command))
    }

    override suspend fun launchApp(target: String): Boolean = send(SamsungMessages.launchApp(target))

    override suspend fun sendText(text: String): Boolean {
        if (text.isEmpty()) return true
        if (!textStarted) {
            if (!send(SamsungMessages.textReceivedBroadcast())) return false
            textStarted = true
        }
        return send(SamsungMessages.text(text))
    }

    private fun send(json: String): Boolean {
        val open = synchronized(lock) { channel } ?: return false
        return open.send(json)
    }

    private companion object {
        const val IME_START = "ms.remote.imeStart"
        const val IME_END = "ms.remote.imeEnd"
        const val MAX_POLL_MISSES = 2
    }
}
