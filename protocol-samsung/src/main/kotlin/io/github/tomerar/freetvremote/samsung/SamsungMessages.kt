package io.github.tomerar.freetvremote.samsung

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.Base64

/**
 * The JSON messages a Samsung (Tizen, 2016+) TV understands on its remote-control channel. Written from public
 * descriptions of the protocol (see docs/specs/samsung/04-samsung-protocol.md); no code was copied.
 */
public object SamsungMessages {
    public enum class KeyCommand(
        internal val wire: String,
    ) {
        CLICK("Click"),
        PRESS("Press"),
        RELEASE("Release"),
    }

    /** A remote key such as `KEY_VOLUP`: a tap, or the start / end of a hold. */
    public fun key(key: String, command: KeyCommand = KeyCommand.CLICK): String =
        remoteControl(
            buildJsonObject {
                put("Cmd", command.wire)
                put("DataOfCmd", key)
                put("Option", "false")
                put("TypeOfRemote", "SendRemoteKey")
            },
        )

    /** Text for the TV's focused field, sent as base64 of its UTF-8 bytes. */
    public fun text(text: String): String =
        remoteControl(
            buildJsonObject {
                put("Cmd", Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8)))
                put("DataOfCmd", "base64")
                put("TypeOfRemote", "SendInputString")
            },
        )

    /** Ends text input (the TV closes its keyboard). */
    public fun textEnd(): String = remoteControl(buildJsonObject { put("TypeOfRemote", "SendInputEnd") })

    /** Some TVs only accept text after this broadcast. */
    public fun textReceivedBroadcast(): String = emit("custom.remote.textReceived", to = "broadcast", data = null)

    /** Opens an app by its Samsung app id; [deepLink] false launches it natively. */
    public fun launchApp(appId: String, deepLink: Boolean = true, metaTag: String = ""): String =
        emit(
            "ed.apps.launch",
            to = "host",
            data =
                buildJsonObject {
                    put("action_type", if (deepLink) "DEEP_LINK" else "NATIVE_LAUNCH")
                    put("appId", appId)
                    put("metaTag", metaTag)
                },
        )

    /** Asks for the installed apps (not every TV answers). */
    public fun installedApps(): String = emit("ed.installedApp.get", to = "host", data = null)

    private fun remoteControl(params: JsonObject): String =
        buildJsonObject {
            put("method", "ms.remote.control")
            put("params", params)
        }.toString()

    private fun emit(event: String, to: String, data: JsonObject?): String =
        buildJsonObject {
            put("method", "ms.channel.emit")
            put(
                "params",
                buildJsonObject {
                    put("event", event)
                    put("to", to)
                    if (data != null) put("data", data)
                },
            )
        }.toString()
}

/** A message from the TV. [event] is its `event` field (for example `ms.channel.connect`), [json] the whole message. */
public data class SamsungEvent(
    val event: String,
    val json: JsonObject,
) {
    public companion object {
        public const val CONNECT: String = "ms.channel.connect"
        public const val UNAUTHORIZED: String = "ms.channel.unauthorized"
        public const val TIMEOUT: String = "ms.channel.timeOut"

        /** Parses one message; `null` for anything that is not a JSON object. */
        public fun parse(text: String): SamsungEvent? =
            runCatching {
                val json = Json.parseToJsonElement(text).jsonObject
                SamsungEvent(json["event"]?.jsonPrimitive?.contentOrNull.orEmpty(), json)
            }.getOrNull()
    }

    /** The token the TV hands out when the user allowed this client (in `data.token` of the connect event). */
    public val token: String?
        get() =
            runCatching {
                json["data"]
                    ?.jsonObject
                    ?.get("token")
                    ?.jsonPrimitive
                    ?.contentOrNull
            }.getOrNull()
}
