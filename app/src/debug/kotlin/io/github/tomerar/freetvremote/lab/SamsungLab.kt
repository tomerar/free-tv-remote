package io.github.tomerar.freetvremote.lab

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.tomerar.freetvremote.FreeTvRemoteApp
import io.github.tomerar.freetvremote.core.net.SsdpProbe
import io.github.tomerar.freetvremote.diagnostics.maskHost
import io.github.tomerar.freetvremote.samsung.SamsungChannel
import io.github.tomerar.freetvremote.samsung.SamsungConnectResult
import io.github.tomerar.freetvremote.samsung.SamsungConnector
import io.github.tomerar.freetvremote.samsung.SamsungDeviceInfo
import io.github.tomerar.freetvremote.samsung.SamsungMessages
import io.github.tomerar.freetvremote.samsung.SamsungRest
import io.github.tomerar.freetvremote.samsung.SamsungTls
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * The Samsung probe (phase P-0): every step writes a line to the screen and to the app's diagnostics log, so the
 * owner can copy one report that answers docs/specs/samsung/04-samsung-protocol.md §4.7. Never logs the token, MAC
 * addresses or the full IP address.
 */
class SamsungLab(
    application: Application,
) : AndroidViewModel(application) {
    private val eventLog = (application as FreeTvRemoteApp).container.eventLog
    private val prefs = application.getSharedPreferences("samsung_lab", Context.MODE_PRIVATE)
    private val client = SamsungTls.probeClient()
    private val connector = SamsungConnector(client)
    private val rest = SamsungRest(client)

    /** One network action at a time: repeated taps while one runs are ignored (the first report had 3 searches at once). */
    private var busy: Job? = null
    private var channel: SamsungChannel? = null
    private var events: Job? = null
    private var textStarted = false

    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines

    private val _found = MutableStateFlow<List<String>>(emptyList())

    /** Addresses that answered the search like a Samsung TV (shown as buttons; never written to the log in full). */
    val found: StateFlow<List<String>> = _found

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected

    val savedHost: String get() = prefs.getString(KEY_HOST, "").orEmpty()

    fun log(message: String) {
        val stamp = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss.SSS"))
        _lines.update { (it + "$stamp $message").takeLast(MAX_LINES) }
        eventLog.log("Samsung lab", message)
    }

    fun report(): String = "Samsung lab report\n" + _lines.value.joinToString("\n")

    /** Runs [block] unless another network action is still running. */
    private fun exclusive(what: String, block: suspend () -> Unit) {
        if (busy?.isActive == true) {
            log("$what ignored: still busy with the previous action")
            return
        }
        busy = viewModelScope.launch { block() }
    }

    fun deviceInfo(host: String) =
        exclusive("device info") {
            remember(host)
            log("device info: GET http://${maskHost(host)}:8001/api/v2/")
            runCatching { rest.deviceInfoJson(host.trim()) }
                .onSuccess { json ->
                    val info = SamsungDeviceInfo.parse(json)
                    log(
                        "device info: model=${info?.modelName ?: info?.model} os=${info?.os} PowerState=${info?.powerState} " +
                            "TokenAuthSupport=${info?.tokenAuthSupport} FrameTVSupport=${info?.frameTv}",
                    )
                    log("device info raw (identifiers removed): ${sanitize(json).take(RAW_LIMIT)}")
                }.onFailure { log("device info failed: ${it::class.java.simpleName}: ${it.message}") }
        }

    fun ssdp() =
        exclusive("search") {
            log("ssdp: searching ${SsdpProbe.SEARCH_TARGETS.size} targets for 4 s")
            runCatching { SsdpProbe.search() }
                .onSuccess { found ->
                    log("ssdp: ${found.size} answers")
                    _found.value =
                        found
                            .filter { it.searchTarget.orEmpty().contains("samsung", true) || it.server.orEmpty().contains("samsung", true) }
                            .map { it.from }
                            .distinct()
                    log("ssdp: ${_found.value.size} look like a Samsung TV")
                    found.forEach {
                        log("ssdp: from=${maskHost(it.from)} st=${it.searchTarget} server=${it.server} location=${maskUrl(it.location)}")
                    }
                }.onFailure { log("ssdp failed: ${it::class.java.simpleName}: ${it.message}") }
        }

    fun connect(host: String, secure: Boolean) =
        exclusive("connect") {
            remember(host)
            disconnect()
            val stored = prefs.getString(KEY_TOKEN, null)
            val port = if (secure) SamsungConnector.SECURE_PORT else SamsungConnector.PLAIN_PORT
            log("connect: port $port, ${if (secure && stored != null) "with the saved token" else "without a token"}; look at the TV")
            when (val result = connector.connect(host.trim(), CLIENT_NAME, if (secure) stored else null, port)) {
                is SamsungConnectResult.Connected -> onConnected(result, stored, secure)
                SamsungConnectResult.Denied -> log("connect: DENIED by the TV")
                SamsungConnectResult.TimedOut -> log("connect: no answer from the TV in time (Allow prompt not answered?)")
                is SamsungConnectResult.Failed -> log("connect: FAILED: ${result.reason}")
            }
        }

    private fun onConnected(result: SamsungConnectResult.Connected, stored: String?, secure: Boolean) {
        val token = result.token
        log(
            "connect: CONNECTED. token=${if (token == null) "none" else "received (${token.length} chars)"}, " +
                "same as saved=${token != null && token == stored}",
        )
        if (secure) {
            val pin = result.certificatePin
            val previousPin = prefs.getString(KEY_PIN, null)
            log("tls: certificate key ${pin?.take(PIN_PREFIX)}…, same as last time=${previousPin?.let { it == pin } ?: "first time"}")
            prefs.edit {
                if (token != null) putString(KEY_TOKEN, token)
                if (pin != null) putString(KEY_PIN, pin)
            }
        }
        channel = result.channel
        _connected.value = true
        textStarted = false
        events =
            viewModelScope.launch {
                result.channel.events.collect { log("event: ${it.event} ${sanitize(it.json.toString()).take(EVENT_LIMIT)}") }
            }
        viewModelScope.launch {
            result.channel.closed.collect { closed ->
                if (closed && _connected.value) {
                    _connected.value = false
                    log("channel closed: ${result.channel.closeReason.value ?: "by this app"}")
                }
            }
        }
    }

    fun disconnect() {
        events?.cancel()
        channel?.close()
        channel = null
        _connected.value = false
    }

    fun forgetToken() {
        prefs.edit {
            remove(KEY_TOKEN)
            remove(KEY_PIN)
        }
        log("saved token and certificate key forgotten")
    }

    fun key(key: String) = send("key $key", SamsungMessages.key(key))

    fun hold(key: String, millis: Long) =
        viewModelScope.launch {
            send("press $key", SamsungMessages.key(key, SamsungMessages.KeyCommand.PRESS))
            delay(millis)
            send("release $key", SamsungMessages.key(key, SamsungMessages.KeyCommand.RELEASE))
        }

    fun text(text: String) {
        if (!textStarted) {
            send("text broadcast", SamsungMessages.textReceivedBroadcast())
            textStarted = true
        }
        send("text (${text.length} chars)", SamsungMessages.text(text))
    }

    fun textEnd() = send("text end", SamsungMessages.textEnd())

    fun launch(name: String, appId: String) = send("launch $name ($appId)", SamsungMessages.launchApp(appId))

    fun installedApps() = send("installed apps request", SamsungMessages.installedApps())

    private fun send(what: String, json: String) {
        val ok = channel?.send(json) == true
        log("send $what: ${if (ok) "sent" else "NOT sent (not connected)"}")
    }

    private fun remember(host: String) = prefs.edit { putString(KEY_HOST, host.trim()) }

    override fun onCleared() {
        disconnect()
    }

    companion object {
        const val CLIENT_NAME = "Free TV Remote"
        private const val KEY_HOST = "host"
        private const val KEY_TOKEN = "token"
        private const val KEY_PIN = "pin"
        private const val MAX_LINES = 400
        private const val RAW_LIMIT = 1500
        private const val EVENT_LIMIT = 600
        private const val PIN_PREFIX = 12

        private val SECRET_KEYS =
            Regex(
                "\"(token|id|duid|udn|wifiMac|mac|ip|deviceId|sid|serialNumber)\"\\s*:\\s*\"[^\"]*\"",
                RegexOption.IGNORE_CASE,
            )
        private val IPV4 = Regex("\\b(\\d{1,3}\\.\\d{1,3}\\.\\d{1,3})\\.\\d{1,3}\\b")

        /** Hides identifiers (token, ids, MAC, IP) so the report can be shared. */
        fun sanitize(text: String): String =
            IPV4.replace(SECRET_KEYS.replace(text) { "\"${it.groupValues[1]}\":\"…\"" }) { "${it.groupValues[1]}.x" }

        private fun maskUrl(url: String?): String? = url?.let { IPV4.replace(it) { m -> "${m.groupValues[1]}.x" } }
    }
}
