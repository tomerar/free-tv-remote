package io.github.tomerar.freetvremote.lg

import io.github.tomerar.freetvremote.awaitUntil
import io.github.tomerar.freetvremote.awaitValue
import io.github.tomerar.freetvremote.core.ConnectionState
import io.github.tomerar.freetvremote.core.KeyCodes
import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.data.SavedTv
import io.github.tomerar.freetvremote.data.TvRepository
import io.github.tomerar.freetvremote.lg.testing.FakeLgTv
import io.github.tomerar.freetvremote.remote.ConfirmPairingCoordinator
import io.github.tomerar.freetvremote.remote.ConfirmPairingFailure
import io.github.tomerar.freetvremote.remote.ConfirmPairingState
import io.github.tomerar.freetvremote.remote.LgSessionFactory
import io.github.tomerar.freetvremote.remote.PlatformSessionFactory
import io.github.tomerar.freetvremote.remote.RemoteController
import io.github.tomerar.freetvremote.remote.SessionFactory
import io.github.tomerar.freetvremote.remote.TvShutdownUseCase
import io.github.tomerar.freetvremote.remote.toOutcome
import io.github.tomerar.freetvremote.security.TokenStore
import io.github.tomerar.freetvremote.security.removeTv
import io.github.tomerar.freetvremote.security.wakeAddresses
import io.github.tomerar.freetvremote.testDataStore
import io.github.tomerar.freetvremote.timer.SleepOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.ConcurrentHashMap

/** The app side of LG support against the simulated TV: pair, save, connect, keys, apps, sleep timer, remove. */
class LgAppIntegrationTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tv = FakeLgTv()
    private lateinit var repo: TvRepository
    private val tokens =
        object : TokenStore {
            val map = ConcurrentHashMap<String, String>()

            override fun get(tvId: String) = map[tvId]

            override fun put(tvId: String, token: String) {
                map[tvId] = token
            }

            override fun remove(tvId: String) {
                map.remove(tvId)
            }
        }

    private val ports = listOf(LgPort(tv.port, secure = true))
    private val factory =
        PlatformSessionFactory(
            androidTv = SessionFactory { _, _ -> error("no Android TV here") },
            samsung = SessionFactory { _, _ -> error("no Samsung here") },
            lg = LgSessionFactory(tokens, config = { LgRemoteConfig(ports = ports, answerTimeoutMs = 2_000, backoffMs = listOf(50, 100)) }),
        )

    @Before
    fun setUp() {
        repo = TvRepository(testDataStore(scope, tmp.root))
    }

    @After
    fun tearDown() {
        scope.cancel()
        tv.close()
    }

    private fun coordinator() =
        ConfirmPairingCoordinator(scope, repo, tokens, TvPlatform.LG_WEBOS, pair = { LgPairing(ports).pair(it, 2_000).toOutcome() })

    private suspend fun pairedTv(): SavedTv {
        val c = coordinator()
        c.start("LG TV", tv.host)
        return (c.state.awaitValue { it is ConfirmPairingState.Success } as ConfirmPairingState.Success).tv
    }

    @Test
    fun `pairing saves an LG TV with its model, and its key and addresses encrypted`() =
        runBlocking {
            val saved = pairedTv()
            assertEquals(TvPlatform.LG_WEBOS, saved.platform)
            assertEquals("OLED55C1PVB", saved.model)
            assertEquals("LG TV", saved.name)
            assertEquals(tv.validKey, tokens.get(saved.id))
            assertEquals(tv.macs, tokens.wakeAddresses(saved.id))
            assertEquals(saved.id, repo.lastUsedId.first())
            tokens.removeTv(saved.id)
            assertTrue("removing a TV leaves no secret", tokens.map.isEmpty())
        }

    @Test
    fun `declining on the TV is explained and nothing is saved`() =
        runBlocking {
            tv.prompt = FakeLgTv.Prompt.DENY
            val c = coordinator().also { it.start("LG TV", tv.host) }
            assertEquals(ConfirmPairingState.Failed(ConfirmPairingFailure.DENIED), c.state.awaitValue { it is ConfirmPairingState.Failed })
            assertTrue(repo.tvs.first().isEmpty())
            assertTrue(tokens.map.isEmpty())
        }

    @Test
    fun `the remote connects to a paired LG without a new question and sends keys and apps`() =
        runBlocking {
            pairedTv()
            val prompts = tv.prompts.get()
            val controller = RemoteController(scope, repo, factory, backgroundGraceMs = 300, quickConnectTimeoutMs = 3_000)
            controller.start()
            controller.onAppForeground()
            controller.connection.awaitValue { it == ConnectionState.Connected }
            assertEquals(prompts, tv.prompts.get())
            assertTrue(controller.pressKey(KeyCodes.HOME))
            awaitUntil { tv.buttons.isNotEmpty() }
            assertEquals("HOME", tv.buttons.first())
            val state = controller.tvState.awaitValue { it.isOnFresh && it.currentAppLabel != null }
            assertEquals(true, state.isOn)
            assertEquals("Home", state.currentAppLabel)
        }

    @Test
    fun `the sleep timer switches an LG TV off, and the TV reports it`() =
        runBlocking {
            val saved = pairedTv()
            val controller = RemoteController(scope, repo, factory)
            val shutdown = TvShutdownUseCase(scope, repo, controller, factory, connectTimeoutMs = 3_000, reportTimeoutMs = 2_000)
            assertEquals(SleepOutcome.TURNED_OFF, shutdown.run(saved.id))
            assertEquals(1, tv.requests.count { it == "ssap://system/turnOff" })
        }

    @Test
    fun `the sleep timer leaves an LG TV in standby alone`() =
        runBlocking {
            val saved = pairedTv()
            tv.powerState = "Active Standby"
            val controller = RemoteController(scope, repo, factory)
            val shutdown = TvShutdownUseCase(scope, repo, controller, factory, connectTimeoutMs = 3_000, reportTimeoutMs = 2_000)
            assertEquals(SleepOutcome.ALREADY_OFF, shutdown.run(saved.id))
            delay(200)
            assertFalse(tv.requests.contains("ssap://system/turnOff"))
        }
}
