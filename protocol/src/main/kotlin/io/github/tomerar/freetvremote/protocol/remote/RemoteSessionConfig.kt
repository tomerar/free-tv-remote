package io.github.tomerar.freetvremote.protocol.remote

import io.github.tomerar.freetvremote.core.FailureReason

public data class RemoteSessionConfig(
    val port: Int = DEFAULT_PORT,
    val connectTimeoutMs: Int = 5_000,
    /** The TV pings every few seconds; silence for this long means it is gone (asleep, unplugged, Wi-Fi lost). */
    val idleTimeoutMs: Int = 20_000,
    val backoffMs: List<Long> = DEFAULT_BACKOFF_MS,
    /** Connections closed before the handshake completed, in a row, before giving up as [FailureReason.NOT_PAIRED]. */
    val maxEarlyCloses: Int = 2,
    val deviceModel: String = "Free TV Remote",
    val deviceVendor: String = "Free TV Remote",
    val appVersion: String = "1",
) {
    public companion object {
        public const val DEFAULT_PORT: Int = 6466
        public val DEFAULT_BACKOFF_MS: List<Long> = listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 30_000L)
    }
}
