package io.github.tomerar.freetvremote.core.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/** One answer to an SSDP search: who answered ([from]) and the headers that identify the device. */
public data class SsdpResponse(
    val from: String,
    val searchTarget: String?,
    val server: String?,
    val location: String?,
    val usn: String?,
)

/** Sends SSDP M-SEARCH requests on the local network and collects the unicast answers. */
public object SsdpProbe {
    public val SEARCH_TARGETS: List<String> =
        listOf(
            "urn:samsung.com:device:RemoteControlReceiver:1",
            "urn:dial-multiscreen-org:service:dial:1",
            "urn:schemas-upnp-org:device:MediaRenderer:1",
        )

    private const val GROUP = "239.255.255.250"
    private const val PORT = 1900
    private const val RECEIVE_SLICE_MS = 250
    private const val BUFFER = 4096

    public suspend fun search(targets: List<String> = SEARCH_TARGETS, durationMs: Long = 4_000): List<SsdpResponse> =
        withContext(Dispatchers.IO) {
            DatagramSocket().use { socket ->
                socket.soTimeout = RECEIVE_SLICE_MS
                val group = InetAddress.getByName(GROUP)
                targets.forEach { target ->
                    val request = mSearch(target).toByteArray(Charsets.US_ASCII)
                    socket.send(DatagramPacket(request, request.size, group, PORT))
                }
                val found = LinkedHashMap<String, SsdpResponse>()
                val deadline = System.currentTimeMillis() + durationMs
                val buffer = ByteArray(BUFFER)
                while (System.currentTimeMillis() < deadline) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    parse(text, packet.address.hostAddress)?.let { found["${it.from}|${it.searchTarget}|${it.usn}"] = it }
                }
                found.values.toList()
            }
        }

    public fun mSearch(target: String): String =
        "M-SEARCH * HTTP/1.1\r\nHOST: $GROUP:$PORT\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $target\r\n\r\n"

    /** Parses an SSDP answer; `null` if it is not an HTTP 200 answer. */
    public fun parse(text: String, from: String): SsdpResponse? {
        val lines = text.split("\r\n", "\n")
        if (!lines.firstOrNull().orEmpty().startsWith("HTTP/1.1 200")) return null
        val headers =
            lines
                .drop(1)
                .mapNotNull { line ->
                    line.indexOf(':').takeIf { it > 0 }?.let {
                        line.substring(0, it).trim().uppercase() to
                            line.substring(it + 1).trim()
                    }
                }.toMap()
        return SsdpResponse(from, headers["ST"], headers["SERVER"], headers["LOCATION"], headers["USN"])
    }
}
