package io.github.tomerar.freetvremote.lg

import io.github.tomerar.freetvremote.core.ConnectionState
import io.github.tomerar.freetvremote.core.FailureReason
import io.github.tomerar.freetvremote.core.KeyCodes
import io.github.tomerar.freetvremote.lg.testing.FakeLgTv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList

/** The LG remote against the simulated TV: keys, buttons, holds, text, apps, state, power, reconnects. */
class LgRemoteTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tvs = CopyOnWriteArrayList<FakeLgTv>()
    private val newKeys = CopyOnWriteArrayList<String>()
    private val savedMacs = CopyOnWriteArrayList<List<String>>()
    private val woken = CopyOnWriteArrayList<List<String>>()

    @After
    fun tearDown() {
        scope.cancel()
        tvs.forEach { it.close() }
    }

    private fun tv(secure: Boolean = true) = FakeLgTv(secure).also { tvs += it }

    private fun remote(
        tv: FakeLgTv,
        key: String? = tv.validKey,
        macs: List<String> = emptyList(),
        ports: List<LgPort> = listOf(LgPort(tv.port, tv.secure)),
    ) = LgRemote(
        scope,
        tv.host,
        key,
        macs,
        LgRemoteConfig(ports = ports, answerTimeoutMs = 2_000, promptTimeoutMs = 2_000, repeatMs = 30, backoffMs = listOf(50, 100)),
        onClientKey = { newKeys += it },
        onMacs = { savedMacs += it },
        wake = {
            woken += it
            it.size
        },
    )

    private suspend fun <T> Flow<T>.await(predicate: (T) -> Boolean): T = withTimeout(10_000) { first(predicate) }

    private suspend fun until(condition: () -> Boolean) = withTimeout(10_000) { while (!condition()) delay(10) }

    private suspend fun connected(r: LgRemote) = r.connectionState.await { it == ConnectionState.Connected }

    @Test
    fun `connects with the saved key without asking, and reports what the TV pushes`() =
        runBlocking<Unit> {
            val tv = tv()
            val r = remote(tv).also { it.start() }
            connected(r)
            val state = r.tvState.await { it.isOnFresh && it.deviceModel != null && it.currentAppLabel != null && it.volumeLevel != null }
            assertEquals(true, state.isOn)
            assertEquals("OLED55C1PVB", state.deviceModel)
            assertEquals("LG", state.deviceVendor)
            assertEquals(12, state.volumeLevel)
            assertEquals(false, state.isMuted)
            assertEquals("Home", state.currentAppLabel)
            assertEquals(0, tv.prompts.get())
            until { savedMacs.isNotEmpty() }
            assertEquals(tv.macs, savedMacs.last())
            r.stop()
        }

    @Test
    fun `buttons go to the button socket, volume and delete over SSAP`() =
        runBlocking<Unit> {
            val tv = tv()
            val r = remote(tv).also { it.start() }
            connected(r)
            assertTrue(r.pressKey(KeyCodes.HOME))
            assertTrue(r.pressKey(KeyCodes.DPAD_UP))
            assertTrue(r.pressKey(KeyCodes.DPAD_CENTER))
            assertTrue(r.pressKey(KeyCodes.BACK))
            assertTrue(r.pressKey(KeyCodes.SETTINGS))
            until { tv.buttons.size == 5 }
            assertEquals(listOf("HOME", "UP", "ENTER", "BACK", "QMENU"), tv.buttons.toList())
            assertTrue(r.pressKey(KeyCodes.VOLUME_UP))
            until { "ssap://audio/volumeUp" in tv.requests }
            r.tvState.await { it.volumeLevel == 13 }
            assertFalse("no LG search key", r.pressKey(KeyCodes.SEARCH))
            r.stop()
        }

    @Test
    fun `a held key repeats until it is released`() =
        runBlocking<Unit> {
            val tv = tv()
            val r = remote(tv).also { it.start() }
            connected(r)
            assertTrue(r.keyDown(KeyCodes.DPAD_DOWN))
            until { tv.buttons.size >= 4 }
            assertTrue(r.keyUp(KeyCodes.DPAD_DOWN))
            delay(100)
            val after = tv.buttons.size
            delay(200)
            assertEquals("stopped after release", after, tv.buttons.size)
            assertTrue(tv.buttons.all { it == "DOWN" })
            r.stop()
        }

    @Test
    fun `play and pause alternate`() =
        runBlocking<Unit> {
            val tv = tv()
            val r = remote(tv).also { it.start() }
            connected(r)
            r.pressKey(KeyCodes.MEDIA_PLAY_PAUSE)
            r.pressKey(KeyCodes.MEDIA_PLAY_PAUSE)
            until { tv.buttons.size == 2 }
            assertEquals(listOf("PAUSE", "PLAY"), tv.buttons.toList())
            r.stop()
        }

    @Test
    fun `text, enter in a text field, and delete`() =
        runBlocking<Unit> {
            val tv = tv()
            val r = remote(tv).also { it.start() }
            connected(r)
            assertTrue(r.sendText("שלום abc"))
            tv.showKeyboard(true)
            r.tvState.await { it.textFieldActive }
            assertTrue(r.pressKey(KeyCodes.ENTER))
            assertTrue(r.pressKey(KeyCodes.DEL))
            until { tv.texts.size == 3 }
            assertEquals(listOf("שלום abc", "<enter>", "<delete 1>"), tv.texts.toList())
            tv.showKeyboard(false)
            r.tvState.await { !it.textFieldActive }
            r.stop()
        }

    @Test
    fun `apps open by id and the current app follows`() =
        runBlocking<Unit> {
            val tv = tv()
            val r = remote(tv).also { it.start() }
            connected(r)
            r.tvState.await { it.currentAppLabel == "Home" }
            assertTrue(r.launchApp("netflix"))
            assertEquals(listOf("netflix"), tv.launches.toList())
            val state = r.tvState.await { it.currentApp == "netflix" }
            assertEquals("Netflix", state.currentAppLabel)
            r.stop()
        }

    @Test
    fun `power turns the TV off and it is reported off`() =
        runBlocking<Unit> {
            val tv = tv()
            val r = remote(tv).also { it.start() }
            connected(r)
            r.tvState.await { it.isOnFresh && it.isOn == true }
            assertTrue(r.pressKey(KeyCodes.POWER))
            until { "ssap://system/turnOff" in tv.requests }
            r.tvState.await { it.isOn == false && it.isOnFresh }
            assertTrue("never woken while connected", woken.isEmpty())
            r.stop()
        }

    @Test
    fun `power while not connected wakes the TV by its addresses`() =
        runBlocking<Unit> {
            val closed = ServerSocket(0).use { it.localPort }
            val r =
                LgRemote(
                    scope,
                    "127.0.0.1",
                    "key",
                    listOf("AA:BB:CC:00:11:22"),
                    LgRemoteConfig(ports = listOf(LgPort(closed, false)), backoffMs = listOf(5_000)),
                    wake = {
                        woken += it
                        1
                    },
                )
            assertTrue(r.pressKey(KeyCodes.POWER))
            assertEquals(listOf(listOf("AA:BB:CC:00:11:22")), woken.toList())
            r.stop()
            val unknown = LgRemote(scope, "127.0.0.1", "key", emptyList(), wake = { 1 })
            assertFalse("no addresses known yet", unknown.pressKey(KeyCodes.POWER))
        }

    @Test
    fun `an older TV without power service is on while an app is open`() =
        runBlocking<Unit> {
            val tv = tv().apply { powerState = null }
            val r = remote(tv).also { it.start() }
            connected(r)
            val state = r.tvState.await { it.isOnFresh }
            assertEquals(true, state.isOn)
            r.stop()
        }

    @Test
    fun `falls back to plain port 3000 when 3001 is closed`() =
        runBlocking<Unit> {
            val tv = tv(secure = false)
            val closed = ServerSocket(0).use { it.localPort }
            val r = remote(tv, ports = listOf(LgPort(closed, true), LgPort(tv.port, false))).also { it.start() }
            connected(r)
            assertTrue(r.pressKey(KeyCodes.HOME))
            until { tv.buttons == listOf("HOME") }
            r.stop()
        }

    @Test
    fun `a key the TV no longer accepts fails as not paired`() =
        runBlocking<Unit> {
            val tv = tv().apply { prompt = FakeLgTv.Prompt.DENY }
            val r = remote(tv, key = "forgotten").also { it.start() }
            assertEquals(ConnectionState.Failed(FailureReason.NOT_PAIRED), r.connectionState.await { it is ConnectionState.Failed })
        }

    @Test
    fun `a new key from the TV is handed to the app`() =
        runBlocking<Unit> {
            val tv = tv()
            val r = remote(tv, key = "old").also { it.start() }
            connected(r)
            assertEquals(listOf(tv.validKey), newKeys.toList())
            r.stop()
        }

    @Test
    fun `reconnects by itself after the TV drops the connection`() =
        runBlocking<Unit> {
            val tv = tv()
            val r = remote(tv).also { it.start() }
            connected(r)
            tv.dropConnections()
            r.connectionState.await { it != ConnectionState.Connected }
            connected(r)
            until { tv.connections.get() >= 2 }
            assertTrue(r.pressKey(KeyCodes.HOME))
            until { "HOME" in tv.buttons }
            r.stop()
        }

    @Test
    fun `nothing is sent while disconnected`() =
        runBlocking<Unit> {
            val tv = tv()
            val r = remote(tv)
            assertFalse(r.pressKey(KeyCodes.HOME))
            assertFalse(r.sendText("x"))
            assertFalse(r.launchApp("netflix"))
        }
}
