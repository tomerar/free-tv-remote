package io.github.tomerar.freetvremote.samsung

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What the TV says about itself at `http://host:8001/api/v2/`. Fields the TV does not send are `null`. */
public data class SamsungDeviceInfo(
    val name: String?,
    val model: String?,
    val modelName: String?,
    val os: String?,
    /** `on` / `standby` on models that report it; HA prefers it because opening a socket can wake some TVs. */
    val powerState: String?,
    val tokenAuthSupport: Boolean?,
    val frameTv: Boolean?,
    /** `Samsung SmartTV` for a TV (other Samsung devices answer the same search). */
    val type: String? = null,
) {
    /** A TV, or a device that does not say what it is (older TVs). */
    val isTv: Boolean get() = type == null || type.contains("TV", ignoreCase = true)

    public companion object {
        public fun parse(json: String): SamsungDeviceInfo? =
            runCatching {
                val root = Json.parseToJsonElement(json).jsonObject
                val device = root["device"]?.jsonObject ?: JsonObject(emptyMap())

                fun text(key: String) = device[key]?.jsonPrimitive?.contentOrNull

                fun flag(key: String) = text(key)?.let { it.equals("true", ignoreCase = true) }
                SamsungDeviceInfo(
                    name = text("name"),
                    model = text("model"),
                    modelName = text("modelName"),
                    os = text("OS"),
                    powerState = text("PowerState"),
                    tokenAuthSupport = flag("TokenAuthSupport"),
                    frameTv = flag("FrameTVSupport"),
                    type = text("type") ?: root["type"]?.jsonPrimitive?.contentOrNull,
                )
            }.getOrNull()
    }
}

/** The TV's small REST API on the plain port. */
public class SamsungRest(
    client: OkHttpClient,
) {
    // The WebSocket client waits without a read timeout (for the Allow prompt); a REST call must not.
    private val client = client.newBuilder().callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS).build()

    /** Device info from [url] (default the plain port), or `null` when the TV does not answer or the JSON is unusable. */
    public suspend fun deviceInfo(url: String): SamsungDeviceInfo? =
        runCatching { get(url) }.getOrNull()?.let(SamsungDeviceInfo::parse)

    private suspend fun get(url: String): String =
        withContext(Dispatchers.IO) {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                response.body.string()
            }
        }

    /** The raw JSON of `/api/v2/`. Throws [IOException] when the TV cannot be reached or answers with an error. */
    public suspend fun deviceInfoJson(host: String, port: Int = SamsungConnector.PLAIN_PORT): String = get(infoUrl(host, port))

    public companion object {
        private const val CALL_TIMEOUT_S = 5L

        public fun infoUrl(host: String, port: Int = SamsungConnector.PLAIN_PORT): String = "http://$host:$port/api/v2/"
    }
}
