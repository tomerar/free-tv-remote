package io.github.tomerar.freetvremote.core

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** The kind of TV, stored with each saved TV. New platforms are added here and as a unit in the app. */
@Serializable
public enum class TvPlatform {
    ANDROID_TV,
    SAMSUNG,
    LG_WEBOS,
}

/** A key tap, or the start / end of a hold (the TV then repeats or long-presses by itself). */
public enum class KeyDirection { SHORT, START_LONG, END_LONG }

/** What a connected TV can do and report. The UI hides what is missing instead of pretending. */
public data class Capabilities(
    /** Typing into the TV's focused text field. */
    val text: Boolean = true,
    /** The TV says when a text field wants input (the keyboard key lights up). */
    val textRequestSignal: Boolean = true,
    /** Opening apps by link or id. */
    val appLaunch: Boolean = true,
    /** Key codes ([KeyCodes]) this TV has no equivalent for; their keys are shown disabled. */
    val unsupportedKeys: Set<Int> = emptySet(),
)

/**
 * One live link to one TV, whatever its platform: it connects, keeps itself connected while started, and sends
 * keys, text and app launches. Android TV's `RemoteSession` and the Samsung remote implement it; everything above
 * (remote screen, sleep timer, tile, widget) uses only this.
 */
public interface TvRemote {
    public val connectionState: StateFlow<ConnectionState>
    public val tvState: StateFlow<TvState>

    /** When the current connection became usable (epoch milliseconds), or `null` while not connected. */
    public val connectedSince: StateFlow<Long?>
    public val capabilities: Capabilities

    /** Starts connecting and staying connected. Idempotent while running. */
    public fun start()

    /** Disconnects and stops reconnecting; can be started again. */
    public fun stop()

    /** Sends [code] (an Android key code). `false` when not connected or the TV has no such key. */
    public suspend fun sendKey(code: Int, direction: KeyDirection): Boolean

    public suspend fun pressKey(code: Int): Boolean = sendKey(code, KeyDirection.SHORT)

    public suspend fun keyDown(code: Int): Boolean = sendKey(code, KeyDirection.START_LONG)

    public suspend fun keyUp(code: Int): Boolean = sendKey(code, KeyDirection.END_LONG)

    /** Opens an app: a deep link on Android TV, an app id on Samsung. */
    public suspend fun launchApp(target: String): Boolean

    public suspend fun sendText(text: String): Boolean
}
