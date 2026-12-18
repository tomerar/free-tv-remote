package io.github.tomerar.freetvremote.lg

import io.github.tomerar.freetvremote.core.KeyCodes
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What one key does on an LG TV: a button on the pointer socket, or a request on the main socket. */
public sealed interface LgAction {
    public data class Button(
        val name: String,
    ) : LgAction

    public data class Ssap(
        val uri: String,
        val payload: JsonObject? = null,
    ) : LgAction
}

/** The SSAP addresses the app uses (docs/specs/lg/04-lg-protocol.md). */
public object LgUris {
    public const val SYSTEM_INFO: String = "ssap://system/getSystemInfo"
    public const val NETWORK_INFO: String = "ssap://com.webos.service.connectionmanager/getinfo"
    public const val LAUNCH_POINTS: String = "ssap://com.webos.applicationManager/listLaunchPoints"
    public const val POINTER_SOCKET: String = "ssap://com.webos.service.networkinput/getPointerInputSocket"
    public const val VOLUME_UP: String = "ssap://audio/volumeUp"
    public const val VOLUME_DOWN: String = "ssap://audio/volumeDown"
    public const val TURN_OFF: String = "ssap://system/turnOff"
    public const val LAUNCH: String = "ssap://system.launcher/launch"
    public const val INSERT_TEXT: String = "ssap://com.webos.service.ime/insertText"
    public const val ENTER_KEY: String = "ssap://com.webos.service.ime/sendEnterKey"
    public const val DELETE_CHARACTERS: String = "ssap://com.webos.service.ime/deleteCharacters"
    public const val POWER_STATE: String = "ssap://com.webos.service.tvpower/power/getPowerState"
    public const val VOLUME: String = "ssap://audio/getVolume"
    public const val FOREGROUND_APP: String = "ssap://com.webos.applicationManager/getForegroundAppInfo"
    public const val KEYBOARD: String = "ssap://com.webos.service.ime/registerRemoteKeyboard"
}

/**
 * The app's key codes ([KeyCodes]) mapped to LG. Buttons follow the names several clients agree on; the ones marked
 * `?` in the spec (Menu, Settings, Input) are checked on the first hardware run. Power, play/pause and the keyboard's
 * Enter are handled by [LgRemote] because they depend on state.
 */
public object LgKeys {
    public const val PLAY: String = "PLAY"
    public const val PAUSE: String = "PAUSE"

    public val MAP: Map<Int, LgAction> =
        mapOf(
            KeyCodes.HOME to LgAction.Button("HOME"),
            KeyCodes.BACK to LgAction.Button("BACK"),
            KeyCodes.DPAD_UP to LgAction.Button("UP"),
            KeyCodes.DPAD_DOWN to LgAction.Button("DOWN"),
            KeyCodes.DPAD_LEFT to LgAction.Button("LEFT"),
            KeyCodes.DPAD_RIGHT to LgAction.Button("RIGHT"),
            KeyCodes.DPAD_CENTER to LgAction.Button("ENTER"),
            KeyCodes.ENTER to LgAction.Button("ENTER"),
            // Volume over SSAP: the TV answers, and it also works when the button socket is refused.
            KeyCodes.VOLUME_UP to LgAction.Ssap(LgUris.VOLUME_UP),
            KeyCodes.VOLUME_DOWN to LgAction.Ssap(LgUris.VOLUME_DOWN),
            KeyCodes.VOLUME_MUTE to LgAction.Button("MUTE"),
            KeyCodes.CHANNEL_UP to LgAction.Button("CHANNELUP"),
            KeyCodes.CHANNEL_DOWN to LgAction.Button("CHANNELDOWN"),
            KeyCodes.MEDIA_PLAY to LgAction.Button(PLAY),
            KeyCodes.MEDIA_PAUSE to LgAction.Button(PAUSE),
            KeyCodes.MEDIA_STOP to LgAction.Button("STOP"),
            KeyCodes.MEDIA_REWIND to LgAction.Button("REWIND"),
            KeyCodes.MEDIA_FAST_FORWARD to LgAction.Button("FASTFORWARD"),
            KeyCodes.INFO to LgAction.Button("INFO"),
            KeyCodes.GUIDE to LgAction.Button("GUIDE"),
            KeyCodes.MENU to LgAction.Button("MENU"),
            KeyCodes.SETTINGS to LgAction.Button("QMENU"),
            KeyCodes.TV_INPUT to LgAction.Button("INPUT_HUB"),
            KeyCodes.DEL to LgAction.Ssap(LgUris.DELETE_CHARACTERS, buildJsonObject { put("count", 1) }),
        )

    /** The keyboard's Enter while a text field is open on the TV. */
    public val ENTER_IN_TEXT: LgAction = LgAction.Ssap(LgUris.ENTER_KEY)

    /** Codes with no LG equivalent: their keys are shown disabled. */
    public val UNSUPPORTED: Set<Int> = setOf(KeyCodes.SEARCH, KeyCodes.MEDIA_NEXT, KeyCodes.MEDIA_PREVIOUS)
}
