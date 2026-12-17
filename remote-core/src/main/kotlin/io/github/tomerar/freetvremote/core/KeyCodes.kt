package io.github.tomerar.freetvremote.core

/**
 * Android `KeyEvent` key codes: the key vocabulary of the whole app. Android TV understands them as they are; other
 * platforms map them to their own keys (for example Samsung `KEY_*` names).
 */
public object KeyCodes {
    public const val HOME: Int = 3
    public const val BACK: Int = 4
    public const val DPAD_UP: Int = 19
    public const val DPAD_DOWN: Int = 20
    public const val DPAD_LEFT: Int = 21
    public const val DPAD_RIGHT: Int = 22
    public const val DPAD_CENTER: Int = 23
    public const val VOLUME_UP: Int = 24
    public const val VOLUME_DOWN: Int = 25
    public const val POWER: Int = 26
    public const val ENTER: Int = 66
    public const val DEL: Int = 67
    public const val MENU: Int = 82
    public const val SEARCH: Int = 84
    public const val MEDIA_PLAY_PAUSE: Int = 85
    public const val MEDIA_STOP: Int = 86
    public const val MEDIA_NEXT: Int = 87
    public const val MEDIA_PREVIOUS: Int = 88
    public const val MEDIA_REWIND: Int = 89
    public const val MEDIA_FAST_FORWARD: Int = 90
    public const val MEDIA_PLAY: Int = 126
    public const val MEDIA_PAUSE: Int = 127
    public const val VOLUME_MUTE: Int = 164
    public const val INFO: Int = 165
    public const val CHANNEL_UP: Int = 166
    public const val CHANNEL_DOWN: Int = 167
    public const val GUIDE: Int = 172
    public const val SETTINGS: Int = 176
    public const val TV_INPUT: Int = 178
}
