package io.github.tomerar.freetvremote

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.data.SettingsRepository
import io.github.tomerar.freetvremote.data.ShortcutsRepository
import io.github.tomerar.freetvremote.data.TvRepository
import io.github.tomerar.freetvremote.diagnostics.EventLog
import io.github.tomerar.freetvremote.discovery.CombinedTvDiscovery
import io.github.tomerar.freetvremote.discovery.LgTvDiscovery
import io.github.tomerar.freetvremote.discovery.NsdTvDiscovery
import io.github.tomerar.freetvremote.discovery.SamsungTvDiscovery
import io.github.tomerar.freetvremote.discovery.TvDiscovery
import io.github.tomerar.freetvremote.discovery.UpnpDescription
import io.github.tomerar.freetvremote.lg.LgPairing
import io.github.tomerar.freetvremote.protocol.tls.IdentityStore
import io.github.tomerar.freetvremote.remote.ConfirmPairOutcome
import io.github.tomerar.freetvremote.remote.DefaultSessionFactory
import io.github.tomerar.freetvremote.remote.IdentityProvider
import io.github.tomerar.freetvremote.remote.LgSessionFactory
import io.github.tomerar.freetvremote.remote.PlatformSessionFactory
import io.github.tomerar.freetvremote.remote.RemoteController
import io.github.tomerar.freetvremote.remote.SamsungSessionFactory
import io.github.tomerar.freetvremote.remote.SessionFactory
import io.github.tomerar.freetvremote.remote.StoredIdentityProvider
import io.github.tomerar.freetvremote.remote.TvShutdownUseCase
import io.github.tomerar.freetvremote.remote.toOutcome
import io.github.tomerar.freetvremote.samsung.SamsungPairing
import io.github.tomerar.freetvremote.samsung.SamsungRest
import io.github.tomerar.freetvremote.security.FileTokenStore
import io.github.tomerar.freetvremote.security.KeystoreKeyProtector
import io.github.tomerar.freetvremote.security.TokenStore
import io.github.tomerar.freetvremote.timer.AlarmSleepTimerScheduler
import io.github.tomerar.freetvremote.timer.SleepTimerClock
import io.github.tomerar.freetvremote.timer.SleepTimerManager
import io.github.tomerar.freetvremote.timer.SleepTimerNotifier
import io.github.tomerar.freetvremote.timer.SleepTimerRepository
import io.github.tomerar.freetvremote.timer.SleepTimerWatchdog
import io.github.tomerar.freetvremote.timer.describePowerState
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File

private val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "free_tv_remote")

/** Hand-rolled dependency container; everything lives as long as the process. */
class AppContainer(
    context: Context,
    val eventLog: EventLog = EventLog(File(context.applicationContext.noBackupFilesDir, "logs")),
    val crashReporter: CrashReporter = CrashReporter(eventLog),
) {
    private val appContext = context.applicationContext

    /** Process-wide scope: the remote session must outlive any Activity or Composable. */
    val appScope =
        CoroutineScope(
            SupervisorJob() + Dispatchers.Default +
                // An unexpected error in a background job must not take the whole app down; it is recorded instead.
                CoroutineExceptionHandler { _, error -> runCatching { crashReporter.record("app-scope", error, fatal = false) } },
        )

    private val dataStore = appContext.appDataStore

    val tvRepository = TvRepository(dataStore)
    val settingsRepository = SettingsRepository(dataStore)
    val shortcutsRepository = ShortcutsRepository(dataStore)

    val identityProvider: IdentityProvider =
        StoredIdentityProvider(
            IdentityStore(File(appContext.noBackupFilesDir, "client_identity.bin"), KeystoreKeyProtector()),
        )

    /** Android TV / Google TV search (mDNS). */
    val discovery: TvDiscovery = NsdTvDiscovery(appContext)

    /** The TV's own device-info page (Samsung): name, model, power state. Plain HTTP on the TV's port 8001. */
    val samsungRest = SamsungRest(OkHttpClient())

    /** Samsung search (SSDP, then the device-info page for name and model). */
    val samsungDiscovery: TvDiscovery = SamsungTvDiscovery(deviceInfo = { samsungRest.deviceInfo(SamsungRest.infoUrl(it)) })

    private val localHttp = OkHttpClient()

    /** LG search (SSDP for webOS TVs, then their UPnP description for name and model). */
    val lgDiscovery: TvDiscovery = LgTvDiscovery(describe = { UpnpDescription.fetch(localHttp, it) })

    /** The search for the type of TV the user picked; `null` ("I'm not sure") searches for every type at once. */
    fun discoveryFor(platform: TvPlatform?): TvDiscovery =
        when (platform) {
            TvPlatform.ANDROID_TV -> discovery
            TvPlatform.SAMSUNG -> samsungDiscovery
            TvPlatform.LG_WEBOS -> lgDiscovery
            null -> CombinedTvDiscovery(listOf(discovery, samsungDiscovery, lgDiscovery)) { eventLog.log("Discovery", it) }
        }

    /** Pairs with a Samsung TV (the Allow question on the TV). */
    val samsungPairing = SamsungPairing()

    /** Pairs with an LG TV (the Accept question on the TV). */
    val lgPairing = LgPairing(log = { eventLog.log("Pairing", it) })

    /** Pairing for the TV types where the user confirms on the TV. */
    suspend fun confirmPair(platform: TvPlatform, host: String): ConfirmPairOutcome =
        when (platform) {
            TvPlatform.SAMSUNG -> {
                samsungPairing.pair(host).toOutcome()
            }

            TvPlatform.LG_WEBOS -> {
                lgPairing
                    .pair(
                        host,
                        onPrompt = { eventLog.log("Pairing", "the TV is showing its question") },
                    ).toOutcome()
            }

            TvPlatform.ANDROID_TV -> {
                error("Android TV pairs with a code")
            }
        }

    val volumeKeys = VolumeKeyRouter()

    /** Tokens handed out by Samsung TVs: encrypted, not backed up, never logged. */
    val tokenStore: TokenStore = FileTokenStore(File(appContext.noBackupFilesDir, "tv_tokens.bin"), KeystoreKeyProtector(TOKENS_KEY_ALIAS))

    val sessionFactory: SessionFactory =
        PlatformSessionFactory(
            androidTv = DefaultSessionFactory(identityProvider, log = { eventLog.log("Connection", it) }),
            samsung = SamsungSessionFactory(tokenStore, log = { eventLog.log("Connection", it) }),
            lg = LgSessionFactory(tokenStore, log = { eventLog.log("Connection", it) }),
        )

    val remoteController =
        RemoteController(
            appScope,
            tvRepository,
            sessionFactory,
            log = { eventLog.log("Connection", it) },
        )

    val sleepTimerNotifier = SleepTimerNotifier(appContext)

    val sleepTimerScheduler = AlarmSleepTimerScheduler(appContext)

    /** The sleep timer: its state is stored, its deadline is an alarm, so it keeps running when the app is closed. */
    val sleepTimer =
        SleepTimerManager(
            repository = SleepTimerRepository(dataStore),
            scheduler = sleepTimerScheduler,
            notifications = sleepTimerNotifier,
            shutdown =
                TvShutdownUseCase(
                    appScope,
                    tvRepository,
                    remoteController,
                    sessionFactory,
                    log = { eventLog.log("Sleep timer", it) },
                ),
            clock =
                SleepTimerClock(
                    elapsedRealtimeMs = SystemClock::elapsedRealtime,
                    wallClockMs = System::currentTimeMillis,
                    bootCount = { Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, 0) },
                ),
            log = { eventLog.log("Sleep timer", it) },
            environment = { describePowerState(appContext) },
        )

    /** Backup for the alarm while the process is alive. */
    val sleepTimerWatchdog =
        SleepTimerWatchdog(
            appScope,
            sleepTimer.state,
            sleepTimer,
            SystemClock::elapsedRealtime,
            log = { eventLog.log("Sleep timer", it) },
        )

    private companion object {
        const val TOKENS_KEY_ALIAS = "free_tv_remote_tokens"
    }
}
