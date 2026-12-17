package io.github.tomerar.freetvremote.remote

import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.data.SavedTv
import io.github.tomerar.freetvremote.data.TvRepository
import io.github.tomerar.freetvremote.diagnostics.maskHost
import io.github.tomerar.freetvremote.discovery.SamsungTvDiscovery
import io.github.tomerar.freetvremote.samsung.SamsungConnector
import io.github.tomerar.freetvremote.samsung.SamsungPairResult
import io.github.tomerar.freetvremote.security.TokenStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Base64

/** Why pairing with a Samsung TV did not work. */
enum class SamsungPairingFailure {
    /** The user chose Deny on the TV (or the TV blocks this phone in its device list). */
    DENIED,

    /** Nobody answered the Allow question on the TV in time. */
    NO_ANSWER,

    /** The TV could not be reached: off, another Wi-Fi, or not a Samsung TV from 2016 or later. */
    UNREACHABLE,

    /** The pairing could not be saved on this phone. */
    INTERNAL,
}

sealed interface SamsungPairingState {
    data object Idle : SamsungPairingState

    /** Connected (or connecting): the TV is showing, or about to show, the Allow question. */
    data object WaitingForAllow : SamsungPairingState

    data class Success(
        val tv: SavedTv,
    ) : SamsungPairingState

    data class Failed(
        val reason: SamsungPairingFailure,
    ) : SamsungPairingState
}

/** Drives one Samsung pairing: Allow on the TV, then the TV is saved and its token goes to the encrypted store. */
class SamsungPairingCoordinator(
    private val scope: CoroutineScope,
    private val tvs: TvRepository,
    private val tokens: TokenStore,
    private val pair: suspend (host: String) -> SamsungPairResult,
    private val log: (String) -> Unit = {},
) {
    private val _state = MutableStateFlow<SamsungPairingState>(SamsungPairingState.Idle)
    val state: StateFlow<SamsungPairingState> = _state

    private var job: Job? = null

    fun start(name: String, host: String) {
        job?.cancel()
        log("pairing: asking ${maskHost(host)} (Samsung) to allow this phone")
        _state.value = SamsungPairingState.WaitingForAllow
        job =
            scope.launch {
                _state.value =
                    when (val result = pair(host)) {
                        is SamsungPairResult.Paired -> {
                            save(name, host, result)
                        }

                        SamsungPairResult.Denied -> {
                            failed(SamsungPairingFailure.DENIED, "the TV denied this phone")
                        }

                        SamsungPairResult.TimedOut -> {
                            failed(SamsungPairingFailure.NO_ANSWER, "no answer to the Allow question")
                        }

                        is SamsungPairResult.Unreachable -> {
                            failed(
                                SamsungPairingFailure.UNREACHABLE,
                                "unreachable (${result.reason.substringAfterLast('.')})",
                            )
                        }
                    }
            }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = SamsungPairingState.Idle
    }

    private suspend fun save(name: String, host: String, paired: SamsungPairResult.Paired): SamsungPairingState =
        try {
            val label = paired.info?.let(SamsungTvDiscovery::displayName) ?: name
            val saved =
                tvs.savePaired(
                    name = label,
                    host = host,
                    pin = Base64.getDecoder().decode(paired.pin),
                    remotePort = SamsungConnector.SECURE_PORT,
                    pairingPort = SamsungConnector.SECURE_PORT,
                    serviceName = null,
                    platform = TvPlatform.SAMSUNG,
                    model = paired.info?.modelName,
                )
            withContext(Dispatchers.IO) { tokens.put(saved.id, paired.token) }
            log("pairing: the TV allowed this phone; saved (power state reported: ${paired.info?.powerState != null})")
            SamsungPairingState.Success(saved)
        } catch (e: IOException) {
            failed(SamsungPairingFailure.INTERNAL, "could not save: ${e::class.java.simpleName}")
        }

    private fun failed(reason: SamsungPairingFailure, note: String): SamsungPairingState {
        log("pairing: failed ($reason): $note")
        return SamsungPairingState.Failed(reason)
    }
}
