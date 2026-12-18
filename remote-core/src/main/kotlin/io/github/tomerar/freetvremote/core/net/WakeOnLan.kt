package io.github.tomerar.freetvremote.core.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Wake-on-LAN: the "magic packet" that turns on a device whose network card listens while it is off (6 × `0xFF`, then
 * its MAC address 16 times), sent as a UDP broadcast. A TV only reacts when its own setting allows it.
 */
public object WakeOnLan {
    public const val PORT: Int = 9
    private const val BROADCAST = "255.255.255.255"
    private const val MAC_BYTES = 6
    private const val REPEATS = 16
    private const val HEX = 16

    /** The packet for [mac] (`AA:BB:CC:DD:EE:FF`, `-` or no separator), or `null` if it is not a MAC address. */
    public fun packet(mac: String): ByteArray? {
        val hex = mac.filter { it.isLetterOrDigit() }
        if (hex.length != MAC_BYTES * 2 || !hex.all { it.digitToIntOrNull(HEX) != null }) return null
        val address = ByteArray(MAC_BYTES) { hex.substring(it * 2, it * 2 + 2).toInt(HEX).toByte() }
        return ByteArray(MAC_BYTES) { 0xFF.toByte() } + ByteArray(MAC_BYTES * REPEATS) { address[it % MAC_BYTES] }
    }

    /**
     * Sends the packet for every address in [macs], [rounds] times [gapMs] apart (a TV in deep standby or a dozing Wi‑Fi
     * access point can miss one). Returns how many packets went out; 0 when none could be sent.
     */
    public suspend fun wake(
        macs: Collection<String>,
        rounds: Int = 3,
        gapMs: Long = 100,
        target: String = BROADCAST,
        port: Int = PORT,
    ): Int {
        val packets = macs.mapNotNull(::packet)
        if (packets.isEmpty()) return 0
        return withContext(Dispatchers.IO) {
            var sent = 0
            try {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    val address = InetAddress.getByName(target)
                    repeat(rounds) { round ->
                        packets.forEach {
                            socket.send(DatagramPacket(it, it.size, address, port))
                            sent++
                        }
                        if (round < rounds - 1) delay(gapMs)
                    }
                }
            } catch (_: IOException) {
                // no network or broadcast not allowed: report what went out
            }
            sent
        }
    }
}
