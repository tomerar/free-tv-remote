package io.github.tomerar.freetvremote.core

/** What the TV told us about itself. `null` means "not reported yet". */
public data class TvState(
    val isOn: Boolean? = null,
    /**
     * [isOn] was reported by the TV during the current connection. `false` right after (re)connecting and
     * whenever the TV could not be reached: then [isOn] may be a leftover and must not be used to decide
     * anything irreversible, such as sending a power toggle.
     */
    val isOnFresh: Boolean = false,
    val volumeLevel: Int? = null,
    val volumeMax: Int? = null,
    val isMuted: Boolean? = null,
    val currentApp: String? = null,
    /** The readable name of [currentApp] as the TV reports it (for example "Netflix"), when it sends one. */
    val currentAppLabel: String? = null,
    /** The TV asked for text input (its on-screen keyboard is up). Best effort: reset on reconnect and on app change. */
    val textFieldActive: Boolean = false,
    val deviceModel: String? = null,
    val deviceVendor: String? = null,
)

public enum class FailureReason {
    /** The TV closed the connection straight after TLS: this phone is not (or no longer) paired. */
    NOT_PAIRED,

    /** The TV presented a different certificate than the one pinned at pairing time. */
    CERTIFICATE_MISMATCH,
}

public sealed interface ConnectionState {
    public data object Idle : ConnectionState

    public data object Connecting : ConnectionState

    public data object Connected : ConnectionState

    /** Connection lost; the next attempt happens in [retryInMs]. */
    public data class Reconnecting(
        val attempt: Int,
        val retryInMs: Long,
    ) : ConnectionState

    /** Retrying cannot help; the user has to act (usually re-pair). */
    public data class Failed(
        val reason: FailureReason,
    ) : ConnectionState
}
