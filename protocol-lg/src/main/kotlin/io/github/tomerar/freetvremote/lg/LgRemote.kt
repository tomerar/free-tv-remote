package io.github.tomerar.freetvremote.lg

import io.github.tomerar.freetvremote.core.Capabilities
import io.github.tomerar.freetvremote.core.ConnectionState
import io.github.tomerar.freetvremote.core.FailureReason
import io.github.tomerar.freetvremote.core.KeyCodes
import io.github.tomerar.freetvremote.core.KeyDirection
import io.github.tomerar.freetvremote.core.TvRemote
import io.github.tomerar.freetvremote.core.TvState
import io.github.tomerar.freetvremote.core.net.WakeOnLan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient

/** Settings of an [LgRemote]; tests shorten the timings. */
public data class LgRemoteConfig(
    val ports: List<LgPort> = LgPort.DEFAULT,
    /** How long to wait for the TV to accept the saved key (normally instant). */
    val answerTimeoutMs: Long = LgConnector.ANSWER_TIMEOUT_MS,
    /** If the TV asks the user again (it forgot the key), how long to wait for an answer. */
    val promptTimeoutMs: Long = LgConnector.PROMPT_TIMEOUT_MS,
    /** A held key is sent again this often (the TV has no press / release, spec decision L6). */
    val repeatMs: Long = 150,
    /** A hold stops by itself after this many repeats, in case the release never comes. */
    val maxRepeats: Int = 100,
    val backoffMs: List<Long> = DEFAULT_BACKOFF_MS,
    val pingSeconds: Long = LgTls.DEFAULT_PING_SECONDS,
) {
    public companion object {
        public val DEFAULT_BACKOFF_MS: List<Long> = listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 30_000L)
    }
}

/**
 * A live link to a paired LG webOS TV: the main SSAP socket with the saved client key, plus the button socket. Like the
 * other platforms it reconnects with backoff and keeps [connectionState] and [tvState] up to date. The TV pushes its
 * power state, volume, current app and keyboard focus, so [TvState.isOnFresh] comes from the TV itself.
 *
 * Power: when connected, the power key sends `system/turnOff`, which only ever turns off. When not connected it sends
 * Wake-on-LAN to the TV's addresses (spec decision L7).
 */
public class LgRemote(
    private val scope: CoroutineScope,
    private val host: String,
    private var clientKey: String?,
    private var macs: List<String> = emptyList(),
    private val config: LgRemoteConfig = LgRemoteConfig(),
    /** The TV issued a new key (the user accepted again); the app saves it. */
    private val onClientKey: (String) -> Unit = {},
    /** The TV reported its network addresses (for Wake-on-LAN); the app saves them. */
    private val onMacs: (List<String>) -> Unit = {},
    private val log: (String) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    client: OkHttpClient? = null,
    private val wake: suspend (List<String>) -> Int = { WakeOnLan.wake(it) },
) : TvRemote {
    private val http: OkHttpClient = client ?: LgTls.client(config.pingSeconds)
    private val connector = LgConnector(http, log)
    private val input = LgInputSocket(http, log)

    private val lock = Any()
    private var generation = 0L
    private var job: Job? = null
    private var channel: LgChannel? = null
    private var repeat: Job? = null
    private var playing = true // play/pause alternates; assume something is playing at first

    @Volatile
    private var appNames: Map<String, String> = emptyMap()

    @Volatile
    private var powerReported = false

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    private val _tvState = MutableStateFlow(TvState(deviceVendor = VENDOR))
    private val _connectedSince = MutableStateFlow<Long?>(null)

    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()
    override val tvState: StateFlow<TvState> = _tvState.asStateFlow()
    override val connectedSince: StateFlow<Long?> = _connectedSince.asStateFlow()
    override val capabilities: Capabilities =
        Capabilities(text = true, textRequestSignal = true, appLaunch = true, unsupportedKeys = LgKeys.UNSUPPORTED)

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
            stopRepeat()
            input.close()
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
            val result =
                connector.connect(
                    host,
                    clientKey,
                    config.ports,
                    config.answerTimeoutMs,
                    config.promptTimeoutMs,
                    onPrompt = { log("lg: the TV is asking to accept this phone again") },
                )
            when (result) {
                is LgConnectResult.Connected -> {
                    attempt = 0
                    runConnection(gen, result)
                }

                is LgConnectResult.Denied -> {
                    log("lg: the TV refused this phone (${result.reason})")
                    return ifCurrent(gen) { publish(ConnectionState.Failed(FailureReason.NOT_PAIRED)) }
                }

                is LgConnectResult.Failed -> {
                    log("lg: could not connect (${result.reason})")
                    ifCurrent(gen) { _tvState.update { it.copy(isOn = false, isOnFresh = false) } }
                }

                LgConnectResult.TimedOut -> {
                    log("lg: no answer from the TV")
                }
            }
            val wait = config.backoffMs[attempt.coerceAtMost(config.backoffMs.lastIndex)]
            attempt++
            ifCurrent(gen) { publish(ConnectionState.Reconnecting(attempt, wait)) }
            delay(wait)
            ifCurrent(gen) { publish(ConnectionState.Connecting) }
        }
    }

    /** Runs one registered connection until the TV closes it or stops answering pings. */
    private suspend fun runConnection(gen: Long, connected: LgConnectResult.Connected) {
        val mine = connected.channel
        if (connected.clientKey != clientKey) {
            clientKey = connected.clientKey
            onClientKey(connected.clientKey)
        }
        var current = false
        ifCurrent(gen) {
            current = true
            channel = mine
            powerReported = false
            publish(ConnectionState.Connected)
        }
        if (!current) {
            mine.close()
            return
        }
        log("lg: connected on port ${connected.port.port}")
        val setup = scope.launch { setUp(gen, mine) }
        try {
            mine.closed.first { it }
            log("lg: connection ended (${mine.closeReason.value ?: "closed"})")
        } finally {
            setup.cancel()
            synchronized(lock) {
                stopRepeat()
                if (channel === mine) channel = null
            }
            input.close()
            mine.close()
        }
    }

    /** Subscribes to what the TV reports and asks for its model, app names and addresses. */
    private suspend fun setUp(gen: Long, mine: LgChannel) {
        mine.subscribe(LgUris.POWER_STATE) { frame ->
            if (frame.isError) {
                log("lg: this TV does not report its power state; using the current app instead")
            } else {
                powerReported = true
                val on = LgState.isOn(frame.payload)
                ifCurrent(gen) { _tvState.update { it.copy(isOn = on, isOnFresh = true) } }
            }
        }
        mine.subscribe(LgUris.VOLUME) { frame ->
            val volume = LgState.volume(frame.payload) ?: return@subscribe
            ifCurrent(gen) {
                _tvState.update {
                    it.copy(
                        volumeLevel = volume.first ?: it.volumeLevel,
                        volumeMax = VOLUME_MAX,
                        isMuted =
                            volume.second ?: it.isMuted,
                    )
                }
            }
        }
        mine.subscribe(LgUris.FOREGROUND_APP) { frame ->
            if (frame.isError) return@subscribe
            val app = frame.payload.string("appId")?.takeIf { it.isNotEmpty() }
            ifCurrent(gen) {
                _tvState.update {
                    val fallback = !powerReported // older webOS: an app in the foreground means the TV is on
                    it.copy(
                        currentApp = app,
                        currentAppLabel = app?.let(appNames::get),
                        textFieldActive = if (app != it.currentApp) false else it.textFieldActive,
                        isOn = if (fallback) app != null else it.isOn,
                        isOnFresh = if (fallback) true else it.isOnFresh,
                    )
                }
            }
        }
        mine.subscribe(LgUris.KEYBOARD) { frame ->
            val focus = frame.payload.obj("currentWidget")?.bool("focus") ?: return@subscribe
            ifCurrent(gen) { _tvState.update { it.copy(textFieldActive = focus) } }
        }
        mine.request(LgUris.SYSTEM_INFO)?.payload?.string("modelName")?.let { model ->
            ifCurrent(gen) { _tvState.update { it.copy(deviceModel = model) } }
        }
        mine.request(LgUris.NETWORK_INFO)?.let { reply ->
            val found = LgState.macs(reply.payload)
            if (found.isNotEmpty() && found != macs) {
                macs = found
                onMacs(found)
            }
        }
        mine.request(LgUris.LAUNCH_POINTS)?.let { reply ->
            appNames = LgState.appNames(reply.payload)
            ifCurrent(gen) { _tvState.update { it.copy(currentAppLabel = it.currentApp?.let(appNames::get)) } }
        }
    }

    override suspend fun sendKey(code: Int, direction: KeyDirection): Boolean =
        when {
            code == KeyCodes.POWER -> {
                direction == KeyDirection.END_LONG || power()
            }

            direction == KeyDirection.END_LONG -> {
                synchronized(lock) { stopRepeat() }
                true
            }

            else -> {
                val action = actionFor(code, direction)
                val sent = action != null && perform(action)
                if (sent && action != null && direction == KeyDirection.START_LONG) startRepeat(action)
                sent
            }
        }

    private fun actionFor(code: Int, direction: KeyDirection): LgAction? =
        when (code) {
            KeyCodes.MEDIA_PLAY_PAUSE -> {
                if (direction != KeyDirection.SHORT) return null
                LgAction.Button(if (playing) LgKeys.PAUSE else LgKeys.PLAY).also { playing = !playing }
            }

            KeyCodes.ENTER -> {
                if (_tvState.value.textFieldActive) LgKeys.ENTER_IN_TEXT else LgKeys.MAP[code]
            }

            else -> {
                LgKeys.MAP[code]
            }
        }

    /** Off when connected (never a toggle); otherwise Wake-on-LAN to the addresses learned from the TV. */
    private suspend fun power(): Boolean {
        val open = synchronized(lock) { channel }
        if (open != null) {
            log("lg: turning the TV off")
            return open.send(LgUris.TURN_OFF)
        }
        if (macs.isEmpty()) {
            log("lg: cannot turn the TV on: its addresses are not known yet")
            return false
        }
        val sent = wake(macs)
        log("lg: Wake-on-LAN sent ($sent packets)")
        if (sent > 0) reconnectNow()
        return sent > 0
    }

    /** Starts the connection loop again from its shortest wait, so a TV that was just woken is found quickly. */
    private fun reconnectNow() {
        synchronized(lock) {
            if (channel != null) return
            generation++
            job?.cancel()
            job = null
        }
        start()
    }

    private suspend fun perform(action: LgAction): Boolean {
        val open = synchronized(lock) { channel } ?: return false
        return when (action) {
            is LgAction.Button -> input.send(open, LgMessages.button(action.name))
            is LgAction.Ssap -> open.send(action.uri, action.payload)
        }
    }

    private fun startRepeat(action: LgAction) {
        synchronized(lock) {
            stopRepeat()
            repeat =
                scope.launch {
                    repeat(config.maxRepeats) {
                        delay(config.repeatMs)
                        if (!perform(action)) return@launch
                    }
                }
        }
    }

    private fun stopRepeat() {
        repeat?.cancel()
        repeat = null
    }

    override suspend fun launchApp(target: String): Boolean {
        val open = synchronized(lock) { channel } ?: return false
        val reply = open.request(LgUris.LAUNCH, buildJsonObject { put("id", target) })
        if (reply == null || reply.isError) log("lg: the TV did not open the app (${reply?.error ?: "no answer"})")
        return reply != null && !reply.isError
    }

    override suspend fun sendText(text: String): Boolean {
        if (text.isEmpty()) return true
        val open = synchronized(lock) { channel } ?: return false
        return open.send(
            LgUris.INSERT_TEXT,
            buildJsonObject {
                put("text", text)
                put("replace", 0)
            },
        )
    }

    private companion object {
        const val VENDOR = "LG"
        const val VOLUME_MAX = 100
    }
}
