package io.github.tomerar.freetvremote.lg

import okhttp3.OkHttpClient

/** How pairing with an LG TV ended. */
public sealed interface LgPairResult {
    /** The user accepted. Save [clientKey] and [macs] (secret, on the phone only) with the TV. */
    public data class Paired(
        val clientKey: String,
        val port: LgPort,
        val certificatePin: String?,
        val model: String?,
        val macs: List<String>,
    ) : LgPairResult

    public data class Denied(
        val reason: String,
    ) : LgPairResult

    public data object TimedOut : LgPairResult

    /** The TV could not be reached or answered with an error. [reason] is for the log only. */
    public data class Unreachable(
        val reason: String,
    ) : LgPairResult
}

/**
 * Pairs with an LG TV: registers without a key, the TV asks the user to accept, and on Accept it hands out a client
 * key. Then the model and the network addresses (for Wake-on-LAN) are read on the same connection.
 */
public class LgPairing(
    private val ports: List<LgPort> = LgPort.DEFAULT,
    private val client: (onCertificate: (String) -> Unit) -> OkHttpClient = { LgTls.client(onCertificate = it) },
    private val log: (String) -> Unit = {},
) {
    public suspend fun pair(
        host: String,
        promptTimeoutMs: Long = LgConnector.PROMPT_TIMEOUT_MS,
        onPrompt: () -> Unit = {},
    ): LgPairResult {
        // A fresh client per pairing: a full TLS handshake, so the certificate is always seen.
        var seen: String? = null
        val result =
            LgConnector(client { seen = it }, log).connect(
                host,
                clientKey = null,
                ports = ports,
                promptTimeoutMs = promptTimeoutMs,
                onPrompt = onPrompt,
            )
        return when (result) {
            is LgConnectResult.Connected -> {
                val channel = result.channel
                try {
                    val model = channel.request(LgUris.SYSTEM_INFO)?.payload?.string("modelName")
                    val macs =
                        channel
                            .request(LgUris.NETWORK_INFO)
                            ?.payload
                            ?.let(LgState::macs)
                            .orEmpty()
                    LgPairResult.Paired(result.clientKey, result.port, result.certificatePin ?: seen, model, macs)
                } finally {
                    channel.close()
                }
            }

            is LgConnectResult.Denied -> {
                LgPairResult.Denied(result.reason)
            }

            LgConnectResult.TimedOut -> {
                LgPairResult.TimedOut
            }

            is LgConnectResult.Failed -> {
                LgPairResult.Unreachable(result.reason)
            }
        }
    }
}
