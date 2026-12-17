package io.github.tomerar.freetvremote.samsung

import io.github.tomerar.freetvremote.core.ConnectionState
import io.github.tomerar.freetvremote.core.FailureReason
import io.github.tomerar.freetvremote.core.KeyCodes
import io.github.tomerar.freetvremote.core.KeyDirection
import io.github.tomerar.freetvremote.samsung.testing.FakeSamsungTv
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
import java.util.concurrent.CopyOnWriteArrayList

/** The Samsung remote against the simulated TV: tokens, certificate pinning, keys, text, apps, power, reconnects. */
class SamsungRemoteTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tv = FakeSamsungTv()
    private val newTokens = CopyOnWriteArrayList<String>()

    @After
    fun tearDown() {
        scope.cancel()
        tv.close()
    }

    private fun remote(token: String? = tv.validToken, pin: String = tv.pin, pollMs: Long = 200) =
        SamsungRemote(
            scope,
            tv.host,
            token,
            pin,
            SamsungRemoteConfig(
                port = tv.port,
                connectTimeoutMs = 2_000,
                pollMs = pollMs,
                backoffMs = listOf(50, 100),
                infoUrl = { tv.infoUrl },
            ),
            onToken = { newTokens += it },
        )

    private suspend fun <T> Flow<T>.await(predicate: (T) -> Boolean): T = withTimeout(10_000) { first(predicate) }

    private suspend fun until(condition: () -> Boolean) = withTimeout(10_000) { while (!condition()) delay(10) }

    @Test
    fun `connects with the saved token without asking, and reports power and model`() =
        runBlocking<Unit> {
            val r = remote().also { it.start() }
            r.connectionState.await { it == ConnectionState.Connected }
            val state = r.tvState.await { it.isOnFresh }
            assertEquals(true, state.isOn)
            assertEquals("UE65RU7100UXMI", state.deviceModel)
            assertEquals(0, tv.prompts.get())
            r.stop()
        }

    @Test
    fun `keys map to Samsung keys, holds become press and release`() =
        runBlocking<Unit> {
            val r = remote().also { it.start() }
            r.connectionState.await { it == ConnectionState.Connected }
            assertTrue(r.pressKey(KeyCodes.HOME))
            assertTrue(r.pressKey(KeyCodes.BACK))
            assertTrue(r.keyDown(KeyCodes.VOLUME_UP))
            assertTrue(r.keyUp(KeyCodes.VOLUME_UP))
            assertTrue(r.pressKey(KeyCodes.SETTINGS))
            until { tv.keys.size == 5 }
            assertEquals(
                listOf(
                    "Click" to "KEY_HOME",
                    "Click" to "KEY_RETURN",
                    "Press" to "KEY_VOLUP",
                    "Release" to "KEY_VOLUP",
                    "Click" to "KEY_MENU",
                ),
                tv.keys.toList(),
            )
        }

    @Test
    fun `play-pause alternates, and keys without a Samsung equivalent are refused`() =
        runBlocking<Unit> {
            val r = remote().also { it.start() }
            r.connectionState.await { it == ConnectionState.Connected }
            r.pressKey(KeyCodes.MEDIA_PLAY_PAUSE)
            r.pressKey(KeyCodes.MEDIA_PLAY_PAUSE)
            assertFalse(r.pressKey(KeyCodes.DEL))
            until { tv.keys.size == 2 }
            assertEquals(listOf("KEY_PAUSE", "KEY_PLAY"), tv.keys.map { it.second })
        }

    @Test
    fun `text arrives on the TV, hebrew included`() =
        runBlocking<Unit> {
            val r = remote().also { it.start() }
            r.connectionState.await { it == ConnectionState.Connected }
            assertTrue(r.sendText("שלום world"))
            until { tv.texts.isNotEmpty() }
            assertEquals("שלום world", tv.texts.single())
        }

    @Test
    fun `apps open by their Samsung id`() =
        runBlocking<Unit> {
            val r = remote().also { it.start() }
            r.connectionState.await { it == ConnectionState.Connected }
            assertTrue(r.launchApp("3201907018807"))
            until { tv.launches.isNotEmpty() }
            assertEquals("3201907018807", tv.launches.single())
        }

    @Test
    fun `the TV asking for text lights the keyboard`() =
        runBlocking<Unit> {
            val r = remote().also { it.start() }
            r.connectionState.await { it == ConnectionState.Connected }
            tv.sendEvent("ms.remote.imeStart")
            r.tvState.await { it.textFieldActive }
            tv.sendEvent("ms.remote.imeEnd")
            r.tvState.await { !it.textFieldActive }
        }

    @Test
    fun `standby is reported as off`() =
        runBlocking<Unit> {
            tv.powerState = "standby"
            val r = remote().also { it.start() }
            val state = r.tvState.await { it.isOnFresh }
            assertEquals(false, state.isOn)
        }

    @Test
    fun `a TV that does not report its power never claims a fresh power state`() =
        runBlocking<Unit> {
            tv.powerState = null
            val r = remote().also { it.start() }
            r.connectionState.await { it == ConnectionState.Connected }
            delay(500)
            assertFalse(r.tvState.value.isOnFresh)
        }

    @Test
    fun `a refused token means the phone is no longer paired`() =
        runBlocking<Unit> {
            tv.allow = FakeSamsungTv.Allow.DENY
            val r = remote(token = "wrong").also { it.start() }
            assertEquals(ConnectionState.Failed(FailureReason.NOT_PAIRED), r.connectionState.await { it is ConnectionState.Failed })
        }

    @Test
    fun `another certificate is refused before anything is sent`() =
        runBlocking<Unit> {
            val r = remote(pin = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=").also { it.start() }
            assertEquals(
                ConnectionState.Failed(FailureReason.CERTIFICATE_MISMATCH),
                r.connectionState.await { it is ConnectionState.Failed },
            )
            assertEquals(0, tv.connections.get())
        }

    @Test
    fun `a new token from the TV is handed to the app`() =
        runBlocking<Unit> {
            tv.validToken = "99999999"
            val r = remote(token = "old").also { it.start() } // the TV asks again and the user allows
            r.connectionState.await { it == ConnectionState.Connected }
            until { newTokens.isNotEmpty() }
            assertEquals("99999999", newTokens.single())
        }

    @Test
    fun `when the TV drops the connection it reconnects by itself`() =
        runBlocking<Unit> {
            val r = remote(pollMs = 5_000).also { it.start() }
            r.connectionState.await { it == ConnectionState.Connected }
            tv.dropConnections()
            r.connectionState.await { it is ConnectionState.Reconnecting }
            r.connectionState.await { it == ConnectionState.Connected }
            assertTrue(tv.connections.get() >= 2)
        }

    @Test
    fun `a TV that stops answering is treated as gone and reconnected`() =
        runBlocking<Unit> {
            val r = remote(pollMs = 100).also { it.start() }
            r.connectionState.await { it == ConnectionState.Connected }
            tv.answersInfo = false
            r.connectionState.await { it is ConnectionState.Reconnecting }
            tv.answersInfo = true
            r.connectionState.await { it == ConnectionState.Connected }
        }

    @Test
    fun `nothing is sent while not connected`() =
        runBlocking<Unit> {
            assertFalse(remote().pressKey(KeyCodes.HOME))
        }

    @Test
    fun `pairing returns the token, the certificate key and the model`() =
        runBlocking<Unit> {
            val result = SamsungPairing(port = tv.port, infoUrl = { tv.infoUrl }).pair(tv.host, allowTimeoutMs = 3_000)
            check(result is SamsungPairResult.Paired) { result.toString() }
            assertEquals(tv.validToken, result.token)
            assertEquals(tv.pin, result.pin)
            assertEquals("UE65RU7100UXMI", result.info?.modelName)
            assertEquals(1, tv.prompts.get())
        }

    @Test
    fun `pairing reports deny and no answer`() =
        runBlocking<Unit> {
            tv.allow = FakeSamsungTv.Allow.DENY
            assertEquals(SamsungPairResult.Denied, SamsungPairing(port = tv.port, infoUrl = { tv.infoUrl }).pair(tv.host, 3_000))
            tv.allow = FakeSamsungTv.Allow.IGNORE
            assertEquals(SamsungPairResult.TimedOut, SamsungPairing(port = tv.port, infoUrl = { tv.infoUrl }).pair(tv.host, 500))
        }
}
