package io.github.tomerar.freetvremote.samsung

import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.core.net.SsdpResponse
import io.github.tomerar.freetvremote.discovery.SamsungTvDiscovery
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SamsungTvDiscoveryTest {
    private val samsungTv =
        SsdpResponse(
            "192.168.68.53",
            "urn:dial-multiscreen-org:service:dial:1",
            "Samsung-Linux/4.1, UPnP/1.0, Samsung_UPnP_SDK/1.0",
            null,
            null,
        )
    private val soundbar = SsdpResponse("192.168.68.60", "urn:schemas-upnp-org:device:MediaRenderer:1", "Samsung-Linux/4.1", null, null)
    private val router = SsdpResponse("192.168.68.1", "urn:schemas-upnp-org:device:MediaRenderer:1", "Linux UPnP/1.0 MiniUPnPd", null, null)

    private fun info(name: String?, type: String?) =
        SamsungDeviceInfo(
            name = name,
            model = null,
            modelName = "UE65RU7100UXMI",
            os = "Tizen",
            powerState = "on",
            tokenAuthSupport = true,
            frameTv = false,
            type = type,
        )

    @Test
    fun `finds Samsung TVs with their name and model, and skips other devices`() =
        runBlocking {
            val asked = mutableListOf<String>()
            val discovery =
                SamsungTvDiscovery(
                    search = { listOf(samsungTv, soundbar, router) },
                    deviceInfo = { host ->
                        asked += host
                        if (host ==
                            samsungTv.from
                        ) {
                            info("[TV] Samsung 7 Series (65)", "Samsung SmartTV")
                        } else {
                            info("Soundbar", "Samsung Speaker")
                        }
                    },
                    pauseMs = 10,
                )
            val found = withTimeout(5_000) { discovery.discover().first { it.isNotEmpty() } }
            assertEquals(1, found.size)
            val tv = found.single()
            assertEquals("Samsung 7 Series (65)", tv.name)
            assertEquals("192.168.68.53", tv.host)
            assertEquals(8002, tv.port)
            assertEquals(TvPlatform.SAMSUNG, tv.platform)
            assertEquals("UE65RU7100UXMI", tv.model)
            assertEquals(listOf("192.168.68.53", "192.168.68.60"), asked) // the router is not asked at all
        }

    @Test
    fun `a TV whose page did not answer is asked again on the next round`() =
        runBlocking {
            val calls = AtomicInteger()
            val discovery =
                SamsungTvDiscovery(
                    search = { listOf(samsungTv) },
                    deviceInfo = { if (calls.incrementAndGet() < 3) null else info(null, null) },
                    pauseMs = 10,
                )
            val found = withTimeout(5_000) { discovery.discover().first { it.isNotEmpty() } }
            assertEquals("UE65RU7100UXMI", found.single().name) // the page gave no name: the model is used
        }
}
