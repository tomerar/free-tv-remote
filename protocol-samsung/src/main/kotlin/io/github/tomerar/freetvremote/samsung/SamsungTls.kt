package io.github.tomerar.freetvremote.samsung

import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** TLS for the TV's secure port, whose certificate is the TV's own (no public authority signs it). */
public object SamsungTls {
    private const val CONNECT_TIMEOUT_S = 5L

    /**
     * A client that accepts only the TV whose certificate key matches [pin] (as recorded at pairing). The check runs
     * inside the TLS handshake, so nothing (not even the token in the URL) is sent to another device. [onMismatch] is
     * called when a different key is presented.
     */
    public fun pinnedClient(pin: String, onMismatch: () -> Unit = {}): OkHttpClient {
        val pinned =
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit

                override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
                    val leaf = chain.firstOrNull() ?: throw CertificateException("no certificate")
                    if (publicKeyPin(leaf) != pin) {
                        onMismatch()
                        throw CertificateException("the TV's certificate key changed")
                    }
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        return build(pinned, pingIntervalSeconds = 0)
    }

    /** Base64 SHA-256 of a certificate's public key: the same kind of pin the Android TV side keeps. */
    public fun publicKeyPin(certificate: X509Certificate): String =
        Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(certificate.publicKey.encoded))

    /**
     * A client for the **probe only**: it accepts whatever certificate the TV shows and reports its pin through
     * [onCertificate], so we can learn whether the pin stays the same. The real client (phase P-2) pins it instead.
     */
    public fun probeClient(
        /** WebSocket pings; 0 turns them off (the probe tests whether the TV answers them). */
        pingIntervalSeconds: Long = 0,
        onCertificate: (pin: String) -> Unit = {},
    ): OkHttpClient {
        val recorder =
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit

                override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
                    chain.firstOrNull()?.let { onCertificate(publicKeyPin(it)) }
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        return build(recorder, pingIntervalSeconds)
    }

    /**
     * For pairing: the first time, there is nothing to compare the TV's certificate with (it is the TV's own, signed by
     * no public authority), so it is accepted and its key is read from the handshake and saved (trust on first use).
     */
    public fun firstUseClient(): OkHttpClient = probeClient()

    private fun build(trust: X509TrustManager, pingIntervalSeconds: Long): OkHttpClient {
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), SecureRandom()) }
        return OkHttpClient
            .Builder()
            .sslSocketFactory(context.socketFactory, trust)
            .hostnameVerifier { _, _ -> true } // the TV is reached by IP address; its certificate names something else
            .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS) // a WebSocket waits for the user to press Allow
            .pingInterval(pingIntervalSeconds, TimeUnit.SECONDS)
            .build()
    }
}
