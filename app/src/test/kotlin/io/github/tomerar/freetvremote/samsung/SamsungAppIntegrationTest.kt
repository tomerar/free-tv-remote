package io.github.tomerar.freetvremote.samsung

import io.github.tomerar.freetvremote.awaitUntil
import io.github.tomerar.freetvremote.awaitValue
import io.github.tomerar.freetvremote.core.ConnectionState
import io.github.tomerar.freetvremote.core.KeyCodes
import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.data.SavedTv
import io.github.tomerar.freetvremote.data.TvRepository
import io.github.tomerar.freetvremote.remote.ConfirmPairingCoordinator
import io.github.tomerar.freetvremote.remote.ConfirmPairingFailure
import io.github.tomerar.freetvremote.remote.ConfirmPairingState
import io.github.tomerar.freetvremote.remote.PlatformSessionFactory
import io.github.tomerar.freetvremote.remote.RemoteController
import io.github.tomerar.freetvremote.remote.SamsungSessionFactory
import io.github.tomerar.freetvremote.remote.SessionFactory
import io.github.tomerar.freetvremote.remote.TvShutdownUseCase
import io.github.tomerar.freetvremote.remote.toOutcome
import io.github.tomerar.freetvremote.samsung.testing.FakeSamsungTv
import io.github.tomerar.freetvremote.security.TokenStore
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.ConcurrentHashMap

/** The app side of Samsung support against the simulated TV: pair, save, connect, keys, sleep timer. */
class SamsungAppIntegrationTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tv = FakeSamsungTv()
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

    private val samsungFactory =
        SamsungSessionFactory(
            tokens,
            config = {
                SamsungRemoteConfig(
                    port = tv.port,
                    connectTimeoutMs = 2_000,
                    pollMs = 300,
                    backoffMs = listOf(50, 100),
                    infoUrl = { tv.infoUrl },
                )
            },
        )
    private val factory =
        PlatformSessionFactory(
            androidTv =
                SessionFactory {
                    _,
                    _,
                    ->
                    error("no Android TV here")
                },
            samsung = samsungFactory,
            lg = SessionFactory { _, _ -> error("no LG here") },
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
        ConfirmPairingCoordinator(
            scope,
            repo,
            tokens,
            TvPlatform.SAMSUNG,
            pair = { SamsungPairing(port = tv.port, infoUrl = { tv.infoUrl }).pair(it, 3_000).toOutcome() },
        )

    private suspend fun pairedTv(): SavedTv {
        val c = coordinator()
        c.start("Samsung", tv.host)
        val done = c.state.awaitValue { it is ConfirmPairingState.Success } as ConfirmPairingState.Success
        return done.tv
    }

    @Test
    fun `pairing saves a Samsung TV with its pin, model and encrypted token`() =
        runBlocking {
            val saved = pairedTv()
            assertEquals(TvPlatform.SAMSUNG, saved.platform)
            assertEquals(tv.pin, saved.pin)
            assertEquals("UE65RU7100UXMI", saved.model)
            assertEquals("Samsung 7 Series (65)", saved.name)
            assertEquals(tv.validToken, tokens.get(saved.id))
            assertEquals(saved.id, repo.lastUsedId.first())
        }

    @Test
    fun `deny on the TV is explained and nothing is saved`() =
        runBlocking {
            tv.allow = FakeSamsungTv.Allow.DENY
            val c = coordinator().also { it.start("Samsung", tv.host) }
            assertEquals(ConfirmPairingState.Failed(ConfirmPairingFailure.DENIED), c.state.awaitValue { it is ConfirmPairingState.Failed })
            assertTrue(repo.tvs.first().isEmpty())
            assertTrue(tokens.map.isEmpty())
        }

    @Test
    fun `the remote connects to a paired Samsung with no new Allow and sends keys`() =
        runBlocking {
            pairedTv()
            val prompts = tv.prompts.get()
            val controller = RemoteController(scope, repo, factory, backgroundGraceMs = 300, quickConnectTimeoutMs = 3_000)
            controller.start()
            controller.onAppForeground()
            controller.connection.awaitValue { it == ConnectionState.Connected }
            assertEquals(prompts, tv.prompts.get())
            assertTrue(controller.pressKey(KeyCodes.VOLUME_UP))
            awaitUntil { tv.keys.isNotEmpty() }
            assertEquals("Click" to "KEY_VOLUP", tv.keys.first())
            assertEquals(true, controller.tvState.awaitValue { it.isOnFresh }.isOn)
        }

    @Test
    fun `the sleep timer switches a Samsung TV off when it reports on`() =
        runBlocking {
            val saved = pairedTv()
            val controller = RemoteController(scope, repo, factory)
            val shutdown =
                TvShutdownUseCase(
                    scope,
                    repo,
                    controller,
                    factory,
                    connectTimeoutMs = 3_000,
                    reportTimeoutMs = 2_000,
                    offReportTimeoutMs = 300,
                )
            assertEquals(SleepOutcome.SENT, shutdown.run(saved.id))
            assertEquals(listOf("Click" to "KEY_POWER"), tv.keys.toList())
        }

    @Test
    fun `the sleep timer leaves a Samsung TV in standby alone`() =
        runBlocking {
            val saved = pairedTv()
            tv.powerState = "standby"
            val controller = RemoteController(scope, repo, factory)
            val shutdown = TvShutdownUseCase(scope, repo, controller, factory, connectTimeoutMs = 3_000, reportTimeoutMs = 2_000)
            assertEquals(SleepOutcome.ALREADY_OFF, shutdown.run(saved.id))
            delay(200)
            assertTrue(tv.keys.isEmpty())
        }

    @Test
    fun `a Samsung that does not report its power gets no power key`() =
        runBlocking {
            val saved = pairedTv()
            tv.powerState = null
            val controller = RemoteController(scope, repo, factory)
            val shutdown = TvShutdownUseCase(scope, repo, controller, factory, connectTimeoutMs = 3_000, reportTimeoutMs = 800)
            assertEquals(SleepOutcome.UNKNOWN_STATE, shutdown.run(saved.id))
            assertTrue(tv.keys.isEmpty())
        }
}
