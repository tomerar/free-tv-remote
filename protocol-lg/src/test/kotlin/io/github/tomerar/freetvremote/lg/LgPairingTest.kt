package io.github.tomerar.freetvremote.lg

import io.github.tomerar.freetvremote.lg.testing.FakeLgTv
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

/** Pairing against the simulated TV: accept, decline, no answer, unreachable. */
class LgPairingTest {
    private val tv = FakeLgTv()

    @After
    fun tearDown() = tv.close()

    private fun pairing(ports: List<LgPort> = listOf(LgPort(tv.port, true))) = LgPairing(ports)

    @Test
    fun `accepting on the TV gives the key, model and addresses`() =
        runBlocking<Unit> {
            var prompted = false
            val result = pairing().pair(tv.host, promptTimeoutMs = 2_000, onPrompt = { prompted = true }) as LgPairResult.Paired
            assertEquals(tv.validKey, result.clientKey)
            assertEquals("OLED55C1PVB", result.model)
            assertEquals(tv.macs, result.macs)
            assertNotNull("the certificate is recorded", result.certificatePin)
            assertTrue(prompted)
            assertEquals(1, tv.prompts.get())
        }

    @Test
    fun `declining on the TV`() =
        runBlocking<Unit> {
            tv.prompt = FakeLgTv.Prompt.DENY
            assertTrue(pairing().pair(tv.host, promptTimeoutMs = 2_000) is LgPairResult.Denied)
        }

    @Test
    fun `nobody answers`() =
        runBlocking<Unit> {
            tv.prompt = FakeLgTv.Prompt.IGNORE
            assertEquals(LgPairResult.TimedOut, pairing().pair(tv.host, promptTimeoutMs = 300))
        }

    @Test
    fun `the TV breaks the connection while asking is a missed answer, not unreachable`() =
        runBlocking<Unit> {
            tv.prompt = FakeLgTv.Prompt.DROP
            var asked = false
            assertEquals(LgPairResult.TimedOut, pairing().pair(tv.host, promptTimeoutMs = 2_000) { asked = true })
            assertTrue(asked)
        }

    @Test
    fun `nothing listening`() =
        runBlocking<Unit> {
            val closed = ServerSocket(0).use { it.localPort }
            assertTrue(pairing(listOf(LgPort(closed, true), LgPort(closed, false))).pair("127.0.0.1") is LgPairResult.Unreachable)
        }
}
