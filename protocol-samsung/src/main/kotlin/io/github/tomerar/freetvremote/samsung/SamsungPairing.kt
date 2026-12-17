package io.github.tomerar.freetvremote.samsung

import okhttp3.OkHttpClient

/** How pairing with a Samsung TV ended. */
public sealed interface SamsungPairResult {
    /** The user chose Allow. Save [token] (secret) and [pin] (the TV's certificate key) with the TV. */
    public data class Paired(
        val token: String,
        val pin: String,
        val info: SamsungDeviceInfo?,
    ) : SamsungPairResult

    public data object Denied : SamsungPairResult

    public data object TimedOut : SamsungPairResult

    /** The TV could not be reached or answered in a way we cannot use. [reason] is for the log only. */
    public data class Unreachable(
        val reason: String,
    ) : SamsungPairResult
}

/**
 * Pairs with a Samsung TV: connects without a token, the TV shows "Allow", and on Allow it hands out a token. The TV's
 * certificate is accepted this first time and its key is returned for pinning (trust on first use).
 */
public class SamsungPairing(
    private val clientName: String = SamsungRemoteConfig.DEFAULT_CLIENT_NAME,
    private val port: Int = SamsungConnector.SECURE_PORT,
    private val infoUrl: (host: String) -> String = { SamsungRest.infoUrl(it) },
) {
    public suspend fun pair(host: String, allowTimeoutMs: Long = SamsungConnector.ALLOW_TIMEOUT_MS): SamsungPairResult {
        // A fresh client per pairing: a full TLS handshake, so the certificate is always seen by the trust check.
        var seen: String? = null
        val client: OkHttpClient = SamsungTls.probeClient(onCertificate = { seen = it })
        val result = SamsungConnector(client).connect(host, clientName, token = null, port = port, allowTimeoutMs = allowTimeoutMs)
        return when (result) {
            is SamsungConnectResult.Connected -> {
                result.channel.close()
                val token = result.token
                val pin = result.certificatePin ?: seen
                if (token == null || pin == null) {
                    SamsungPairResult.Unreachable("the TV accepted but sent no ${if (token == null) "token" else "certificate"}")
                } else {
                    SamsungPairResult.Paired(token, pin, SamsungRest(client).deviceInfo(infoUrl(host)))
                }
            }

            SamsungConnectResult.Denied -> {
                SamsungPairResult.Denied
            }

            SamsungConnectResult.TimedOut -> {
                SamsungPairResult.TimedOut
            }

            is SamsungConnectResult.Failed -> {
                SamsungPairResult.Unreachable(result.reason)
            }
        }
    }
}
