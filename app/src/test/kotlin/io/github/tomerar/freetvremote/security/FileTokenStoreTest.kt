package io.github.tomerar.freetvremote.security

import io.github.tomerar.freetvremote.protocol.tls.KeyProtector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileTokenStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val file get() = File(tmp.root, "tokens.bin")

    @Test
    fun `tokens are kept per TV, survive a restart, and can be removed`() {
        FileTokenStore(file, KeyProtector.None).apply {
            put("tv1", "11111111")
            put("tv2", "22222222")
            put("tv1", "33333333")
        }
        val again = FileTokenStore(file, KeyProtector.None)
        assertEquals("33333333", again.get("tv1"))
        assertEquals("22222222", again.get("tv2"))
        again.remove("tv1")
        assertNull(FileTokenStore(file, KeyProtector.None).get("tv1"))
    }

    @Test
    fun `an unreadable file counts as empty (the TV will ask to Allow again)`() {
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertNull(FileTokenStore(file, KeyProtector.None).get("tv1"))
    }

    @Test
    fun `the file does not contain the token in clear when a protector is used`() {
        val xor =
            object : KeyProtector {
                override fun wrap(plain: ByteArray) = plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()

                override fun unwrap(wrapped: ByteArray) = wrap(wrapped)
            }
        FileTokenStore(file, xor).put("tv1", "secret-token")
        assertEquals(false, String(file.readBytes(), Charsets.ISO_8859_1).contains("secret-token"))
        assertEquals("secret-token", FileTokenStore(file, xor).get("tv1"))
    }
}
