package io.github.tomerar.freetvremote.core.net

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class WakeOnLanTest {
    @Test
    fun `the magic packet is six 0xFF then the address sixteen times`() {
        val packet = WakeOnLan.packet("AA:bb:CC:00:11:22")!!
        assertEquals(102, packet.size)
        assertArrayEquals(ByteArray(6) { 0xFF.toByte() }, packet.copyOfRange(0, 6))
        val mac = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0x00, 0x11, 0x22)
        for (i in 0 until 16) assertArrayEquals(mac, packet.copyOfRange(6 + i * 6, 12 + i * 6))
        assertArrayEquals(packet, WakeOnLan.packet("aa-bb-cc-00-11-22"))
    }

    @Test
    fun `not an address gives no packet`() {
        assertNull(WakeOnLan.packet("AA:BB:CC"))
        assertNull(WakeOnLan.packet("ZZ:BB:CC:00:11:22"))
    }

    @Test
    fun `wake sends every round for every address`() =
        runBlocking<Unit> {
            DatagramSocket(0, InetAddress.getLoopbackAddress()).use { listener ->
                listener.soTimeout = 2_000
                val sent =
                    WakeOnLan.wake(
                        listOf("AA:BB:CC:00:11:22", "bad"),
                        rounds = 2,
                        gapMs = 1,
                        target = "127.0.0.1",
                        port = listener.localPort,
                    )
                assertEquals(2, sent)
                val packet = DatagramPacket(ByteArray(200), 200)
                listener.receive(packet)
                assertEquals(102, packet.length)
            }
        }
}
