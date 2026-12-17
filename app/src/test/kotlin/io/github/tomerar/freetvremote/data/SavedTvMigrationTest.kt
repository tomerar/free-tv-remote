package io.github.tomerar.freetvremote.data

import io.github.tomerar.freetvremote.core.TvPlatform
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** TVs saved by v0.3.2 and earlier (no platform field) must load as Android TVs, unchanged. */
class SavedTvMigrationTest {
    private val v032 =
        """[{"id":"a1","name":"Living Room TV","host":"10.0.0.15","pin":"AAEC","remotePort":6466,""" +
            """"pairingPort":6467,"serviceName":"Living Room TV"}]"""

    @Test
    fun `old saved TVs load as Android TV with every field kept`() {
        val tv = AppJson.decodeFromString(ListSerializer(SavedTv.serializer()), v032).single()
        assertEquals(TvPlatform.ANDROID_TV, tv.platform)
        assertEquals("Living Room TV", tv.name)
        assertEquals("10.0.0.15", tv.host)
        assertEquals("AAEC", tv.pin)
        assertEquals(6466, tv.remotePort)
        assertEquals(6467, tv.pairingPort)
        assertEquals("Living Room TV", tv.serviceName)
        assertNull(tv.model)
    }

    @Test
    fun `a Samsung TV survives a round trip`() {
        val tv =
            SavedTv("s1", "Samsung", "192.168.68.53", "AAEC", remotePort = 8002, platform = TvPlatform.SAMSUNG, model = "UE65RU7100UXMI")
        val json = AppJson.encodeToString(SavedTv.serializer(), tv)
        assertEquals(tv, AppJson.decodeFromString(SavedTv.serializer(), json))
    }
}
