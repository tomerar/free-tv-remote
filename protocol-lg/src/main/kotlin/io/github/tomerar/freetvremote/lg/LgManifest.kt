package io.github.tomerar.freetvremote.lg

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * What this app asks the TV for when it registers: our own **unsigned** manifest (spec decision L1). It carries no LG
 * signature; the permissions it lists are what the user approves on the TV. `CONTROL_INPUT_TEXT` and
 * `CONTROL_MOUSE_AND_KEYBOARD` must be here, or newer firmware refuses text and the button socket.
 */
public object LgManifest {
    public val PERMISSIONS: List<String> =
        listOf(
            "LAUNCH",
            "LAUNCH_WEBAPP",
            "APP_TO_APP",
            "CLOSE",
            "CONTROL_AUDIO",
            "CONTROL_DISPLAY",
            "CONTROL_INPUT_JOYSTICK",
            "CONTROL_INPUT_MEDIA_PLAYBACK",
            "CONTROL_INPUT_TV",
            "CONTROL_POWER",
            "CONTROL_TV_SCREEN",
            "READ_APP_STATUS",
            "READ_CURRENT_CHANNEL",
            "READ_INPUT_DEVICE_LIST",
            "READ_NETWORK_STATE",
            "READ_RUNNING_APPS",
            "READ_TV_CHANNEL_LIST",
            "WRITE_NOTIFICATION_TOAST",
            "READ_POWER_STATE",
            "READ_COUNTRY_INFO",
            "READ_INSTALLED_APPS",
            "READ_SETTINGS",
            "CONTROL_INPUT_TEXT",
            "CONTROL_MOUSE_AND_KEYBOARD",
        )

    public val manifest: JsonObject =
        buildJsonObject {
            put("manifestVersion", 1)
            put("appVersion", "1.0")
            put("permissions", JsonArray(PERMISSIONS.map(::JsonPrimitive)))
        }
}
