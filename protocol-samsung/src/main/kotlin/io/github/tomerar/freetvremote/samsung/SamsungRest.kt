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
) {
    public companion object {
        public fun parse(json: String): SamsungDeviceInfo? =
            runCatching {
                val device = Json.parseToJsonElement(json).jsonObject["device"]?.jsonObject ?: JsonObject(emptyMap())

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
                )
            }.getOrNull()
    }
}

/** The TV's small REST API on the plain port. */
public class SamsungRest(
    private val client: OkHttpClient,
) {
    /** The raw JSON of `/api/v2/`. Throws [IOException] when the TV cannot be reached or answers with an error. */
    public suspend fun deviceInfoJson(host: String, port: Int = SamsungConnector.PLAIN_PORT): String =
        withContext(Dispatchers.IO) {
            client.newCall(Request.Builder().url("http://$host:$port/api/v2/").build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                response.body.string()
            }
        }
}
