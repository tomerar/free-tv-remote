package io.github.tomerar.freetvremote.security

import io.github.tomerar.freetvremote.data.AppJson
import io.github.tomerar.freetvremote.protocol.tls.KeyProtector
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/** Secrets a TV handed out (the Samsung token), kept per saved TV id. */
interface TokenStore {
    fun get(tvId: String): String?

    fun put(tvId: String, token: String)

    fun remove(tvId: String)
}

/**
 * Keeps tokens in one app-private, not backed up file, encrypted with a Keystore key (like the TLS identity). A token is
 * never logged. If the file cannot be read (for example the Keystore key was lost) it is treated as empty: the TV then
 * asks to Allow this phone again.
 */
class FileTokenStore(
    private val file: File,
    private val protector: KeyProtector,
) : TokenStore {
    private val lock = Any()
    private val serializer = MapSerializer(String.serializer(), String.serializer())

    override fun get(tvId: String): String? = synchronized(lock) { read()[tvId] }

    override fun put(tvId: String, token: String) = synchronized(lock) { write(read() + (tvId to token)) }

    override fun remove(tvId: String) =
        synchronized(lock) {
            val all = read()
            if (tvId in all) write(all - tvId)
        }

    private fun read(): Map<String, String> =
        try {
            if (!file.exists()) {
                emptyMap()
            } else {
                AppJson.decodeFromString(
                    serializer,
                    String(protector.unwrap(file.readBytes()), Charsets.UTF_8),
                )
            }
        } catch (_: IOException) {
            emptyMap()
        } catch (_: GeneralSecurityException) {
            emptyMap()
        } catch (_: IllegalArgumentException) {
            emptyMap()
        }

    private fun write(tokens: Map<String, String>) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeBytes(protector.wrap(AppJson.encodeToString(serializer, tokens).toByteArray(Charsets.UTF_8)))
        if (!temp.renameTo(file)) {
            file.delete()
            temp.renameTo(file)
        }
    }
}

/** The TV's network addresses for Wake-on-LAN (LG), kept as privately as its key. */
fun TokenStore.wakeAddresses(tvId: String): List<String> =
    get(wakeKey(tvId))
        ?.split(',')
        ?.filter { it.isNotBlank() }
        .orEmpty()

fun TokenStore.putWakeAddresses(tvId: String, macs: List<String>) {
    if (macs.isEmpty()) remove(wakeKey(tvId)) else put(wakeKey(tvId), macs.joinToString(","))
}

/** Everything kept for a TV: its key and its addresses. */
fun TokenStore.removeTv(tvId: String) {
    remove(tvId)
    remove(wakeKey(tvId))
}

private fun wakeKey(tvId: String) = "$tvId.wake"
