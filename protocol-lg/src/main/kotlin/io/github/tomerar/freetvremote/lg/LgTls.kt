package io.github.tomerar.freetvremote.lg

import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * TLS for the TV's port 3001. Every LG webOS TV ships the same self-signed certificate and key, so pinning it would
 * prove only "an LG TV", not "this TV" (spec decision L3): the certificate is accepted and its pin is only recorded.
 */
public object LgTls {
    public const val DEFAULT_PING_SECONDS: Long = 10
    private const val CONNECT_TIMEOUT_S = 3L

    /** [onCertificate] gets the pin of each certificate the TV shows in a full handshake (for the record only). */
    public fun client(
        pingIntervalSeconds: Long = DEFAULT_PING_SECONDS,
        onCertificate: (pin: String) -> Unit = {},
    ): OkHttpClient {
        val trust =
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit

                override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
                    chain.firstOrNull()?.let { onCertificate(publicKeyPin(it)) }
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), SecureRandom()) }
        return OkHttpClient
            .Builder()
            .sslSocketFactory(context.socketFactory, trust)
            .hostnameVerifier { _, _ -> true } // the TV is reached by IP address; its certificate names something else
            .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS) // a WebSocket waits for the user to accept on the TV
            .pingInterval(pingIntervalSeconds, TimeUnit.SECONDS)
            .build()
    }

    /** Base64 SHA-256 of a certificate's public key, the same kind of pin the other platforms record. */
    public fun publicKeyPin(certificate: X509Certificate): String =
        Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(certificate.publicKey.encoded))
}
