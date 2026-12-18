package io.github.tomerar.freetvremote.lg

import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.core.net.SsdpResponse
import io.github.tomerar.freetvremote.discovery.LgTvDiscovery
import io.github.tomerar.freetvremote.discovery.UpnpDescription
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LgTvDiscoveryTest {
    private val lg =
        SsdpResponse(
            "192.168.1.30",
            LgTvDiscovery.SEARCH_TARGET,
            "WebOS/1.5 UPnP/1.0 webOSTV/1.0",
            "http://192.168.1.30:1477/",
            "uuid:1",
        )
    private val router = SsdpResponse("192.168.1.1", "urn:schemas-upnp-org:device:MediaRenderer:1", "Linux UPnP/1.0 MiniUPnPd", null, null)

    @Test
    fun `an LG TV is listed with the name and model from its description`() =
        runBlocking {
            val discovery =
                LgTvDiscovery(
                    search = { listOf(lg, router) },
                    describe = { UpnpDescription("[LG] webOS TV OLED55C1PVB", "OLED55C1PVB") },
                    pauseMs = 10,
                )
            val found = withTimeout(5_000) { discovery.discover().first { it.isNotEmpty() && it.first().model != null } }
            assertEquals(1, found.size)
            val tv = found.single()
            assertEquals("webOS TV OLED55C1PVB", tv.name)
            assertEquals("192.168.1.30", tv.host)
            assertEquals(TvPlatform.LG_WEBOS, tv.platform)
            assertEquals(3001, tv.port)
        }

    @Test
    fun `a TV whose description does not answer is still listed`() =
        runBlocking {
            val discovery = LgTvDiscovery(search = { listOf(lg) }, describe = { null }, pauseMs = 10)
            val found = withTimeout(5_000) { discovery.discover().first { it.isNotEmpty() } }
            assertEquals(LgTvDiscovery.DEFAULT_NAME, found.single().name)
        }

    @Test
    fun `only webOS answers count`() {
        assertTrue(LgTvDiscovery.looksLikeLg(lg))
        assertFalse(LgTvDiscovery.looksLikeLg(router))
    }

    @Test
    fun `the description XML is read, entities included`() {
        val xml =
            """<?xml version="1.0"?><root><device><friendlyName>Living &amp; Room</friendlyName>""" +
                "<modelName>OLED55C1PVB</modelName></device></root>"
        assertEquals(UpnpDescription("Living & Room", "OLED55C1PVB"), UpnpDescription.parse(xml))
        assertNull(UpnpDescription.parse("<root/>"))
        assertEquals("LG 43UP7500", LgTvDiscovery.displayName(UpnpDescription(null, "43UP7500")))
    }
}
