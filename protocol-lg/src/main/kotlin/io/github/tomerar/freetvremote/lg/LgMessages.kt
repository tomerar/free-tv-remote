package io.github.tomerar.freetvremote.lg

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The SSAP messages of an LG webOS TV: JSON frames on the main WebSocket, and the plain-text button frames of the
 * pointer socket. Written from public descriptions and several open-source clients read as documentation
 * (docs/research/lg-webos.md); no code was copied.
 */
public object LgMessages {
    internal val json: Json = Json { ignoreUnknownKeys = true }

    public const val HELLO_ID: String = "hello_0"
    public const val REGISTER_ID: String = "register_0"

    public fun hello(): String = frame("hello", HELLO_ID, uri = null, payload = JsonObject(emptyMap()))

    /** Registers this app: with a saved [clientKey] the TV accepts at once, without one it asks the user. */
    public fun register(clientKey: String?, manifest: JsonObject = LgManifest.manifest): String =
        frame(
            "register",
            REGISTER_ID,
            uri = null,
            payload =
                buildJsonObject {
                    put("forcePairing", false)
                    put("pairingType", "PROMPT")
                    if (clientKey != null) put("client-key", clientKey)
                    put("manifest", manifest)
                },
        )

    public fun request(id: String, uri: String, payload: JsonObject? = null): String = frame("request", id, uri, payload)

    public fun subscribe(id: String, uri: String, payload: JsonObject? = null): String = frame("subscribe", id, uri, payload)

    /** A remote button for the pointer socket, for example `HOME`. */
    public fun button(name: String): String = "type:button\nname:$name\n\n"

    private fun frame(type: String, id: String, uri: String?, payload: JsonObject?): String =
        buildJsonObject {
            put("id", id)
            put("type", type)
            if (uri != null) put("uri", uri)
            if (payload != null) put("payload", payload)
        }.toString()
}

/** One frame from the TV: a reply to a request (same [id]), a subscription update, or an error. */
public data class LgFrame(
    val type: String?,
    val id: String?,
    val error: String?,
    val payload: JsonObject,
) {
    val isError: Boolean get() = type == "error" || error != null || payload.bool("returnValue") == false

    public companion object {
        /** `null` when [text] is not a JSON object. */
        public fun parse(text: String): LgFrame? {
            val root =
                try {
                    LgMessages.json.parseToJsonElement(text) as? JsonObject
                } catch (_: IllegalArgumentException) {
                    null
                } ?: return null
            return LgFrame(
                type = root.string("type"),
                id = root["id"]?.let { (it as? JsonPrimitive)?.contentOrNull },
                error = root.string("error"),
                payload = root["payload"] as? JsonObject ?: JsonObject(emptyMap()),
            )
        }
    }
}

internal fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.bool(name: String): Boolean? = (this[name] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.int(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull

internal fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject

internal fun JsonObject.array(name: String): List<JsonElement> = (this[name] as? JsonArray).orEmpty()

internal fun JsonElement.asObject(): JsonObject? = runCatching { jsonObject }.getOrNull()

internal fun JsonElement.asText(): String? = runCatching { jsonPrimitive.contentOrNull }.getOrNull()
