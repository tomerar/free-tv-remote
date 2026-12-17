package io.github.tomerar.freetvremote.samsung

import io.github.tomerar.freetvremote.core.KeyCodes

/**
 * The app's key codes ([KeyCodes], Android `KeyEvent` codes) mapped to Samsung remote key names. Keys verified on the
 * test TV (UE65RU7100) are marked; the rest follow public key lists and are listed for hardware checks in TESTING.md.
 * A code missing here has no Samsung equivalent: its key is shown disabled.
 */
public object SamsungKeys {
    /** Play/pause has no single Samsung key: [SamsungRemote] alternates between these two. */
    public const val PLAY: String = "KEY_PLAY"
    public const val PAUSE: String = "KEY_PAUSE"

    public val MAP: Map<Int, String> =
        mapOf(
            KeyCodes.HOME to "KEY_HOME", // verified
            KeyCodes.BACK to "KEY_RETURN",
            KeyCodes.DPAD_UP to "KEY_UP",
            KeyCodes.DPAD_DOWN to "KEY_DOWN",
            KeyCodes.DPAD_LEFT to "KEY_LEFT", // verified
            KeyCodes.DPAD_RIGHT to "KEY_RIGHT",
            KeyCodes.DPAD_CENTER to "KEY_ENTER",
            KeyCodes.ENTER to "KEY_ENTER",
            KeyCodes.VOLUME_UP to "KEY_VOLUP", // verified (press / release)
            KeyCodes.VOLUME_DOWN to "KEY_VOLDOWN", // verified
            KeyCodes.VOLUME_MUTE to "KEY_MUTE",
            KeyCodes.POWER to "KEY_POWER",
            // Android TV's Menu is a context menu: Samsung's Tools key. Android TV's Settings is Samsung's Menu.
            KeyCodes.MENU to "KEY_TOOLS",
            KeyCodes.SETTINGS to "KEY_MENU",
            KeyCodes.TV_INPUT to "KEY_SOURCE",
            KeyCodes.INFO to "KEY_INFO",
            KeyCodes.GUIDE to "KEY_GUIDE",
            KeyCodes.CHANNEL_UP to "KEY_CHUP",
            KeyCodes.CHANNEL_DOWN to "KEY_CHDOWN",
            KeyCodes.MEDIA_PLAY to PLAY,
            KeyCodes.MEDIA_PAUSE to PAUSE,
            KeyCodes.MEDIA_STOP to "KEY_STOP",
            KeyCodes.MEDIA_REWIND to "KEY_REWIND",
            KeyCodes.MEDIA_FAST_FORWARD to "KEY_FF",
        )

    /** Codes the shell may send that are handled specially or not at all. */
    public val UNSUPPORTED: Set<Int> =
        setOf(KeyCodes.DEL, KeyCodes.SEARCH, KeyCodes.MEDIA_NEXT, KeyCodes.MEDIA_PREVIOUS)
}
