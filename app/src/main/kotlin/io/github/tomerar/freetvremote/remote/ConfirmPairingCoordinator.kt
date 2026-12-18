package io.github.tomerar.freetvremote.remote

import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.data.SavedTv
import io.github.tomerar.freetvremote.data.TvRepository
import io.github.tomerar.freetvremote.diagnostics.maskHost
import io.github.tomerar.freetvremote.discovery.SamsungTvDiscovery
import io.github.tomerar.freetvremote.lg.LgPairResult
import io.github.tomerar.freetvremote.samsung.SamsungConnector
import io.github.tomerar.freetvremote.samsung.SamsungPairResult
import io.github.tomerar.freetvremote.security.TokenStore
import io.github.tomerar.freetvremote.security.putWakeAddresses
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Base64

/** Why pairing by confirming on the TV (Samsung "Allow", LG "Accept") did not work. */
enum class ConfirmPairingFailure {
    /** The user declined on the TV (or the TV blocks this phone). */
    DENIED,

    /** Nobody answered the question on the TV in time. */
    NO_ANSWER,

    /** The TV could not be reached: off, another Wi-Fi, or not a TV of this type. */
    UNREACHABLE,

    /** The pairing could not be saved on this phone. */
    INTERNAL,
}

sealed interface ConfirmPairingState {
    data object Idle : ConfirmPairingState

    /** Connected (or connecting): the TV is showing, or about to show, its question. */
    data object WaitingForConfirm : ConfirmPairingState

    data class Success(
        val tv: SavedTv,
    ) : ConfirmPairingState

    data class Failed(
        val reason: ConfirmPairingFailure,
    ) : ConfirmPairingState
}

/** What a platform's pairing returned, in the shape the app saves. */
sealed interface ConfirmPairOutcome {
    class Paired(
        /** The secret the TV handed out (Samsung token, LG client key): goes to the encrypted store only. */
        val secret: String,
        val pin: ByteArray,
        val port: Int,
        val model: String? = null,
        /** A better name than the one the search showed, when the TV gave one. */
        val name: String? = null,
        /** Network addresses for Wake-on-LAN (LG): encrypted store only, never logged. */
        val wakeAddresses: List<String> = emptyList(),
    ) : ConfirmPairOutcome

    data object Denied : ConfirmPairOutcome

    data object TimedOut : ConfirmPairOutcome

    data class Unreachable(
        val reason: String,
    ) : ConfirmPairOutcome
}

fun SamsungPairResult.toOutcome(): ConfirmPairOutcome =
    when (this) {
        is SamsungPairResult.Paired -> {
            ConfirmPairOutcome.Paired(
                secret = token,
                pin = Base64.getDecoder().decode(pin),
                port = SamsungConnector.SECURE_PORT,
                model = info?.modelName,
                name = info?.let(SamsungTvDiscovery::displayName),
            )
        }

        SamsungPairResult.Denied -> {
            ConfirmPairOutcome.Denied
        }

        SamsungPairResult.TimedOut -> {
            ConfirmPairOutcome.TimedOut
        }

        is SamsungPairResult.Unreachable -> {
            ConfirmPairOutcome.Unreachable(reason)
        }
    }

fun LgPairResult.toOutcome(): ConfirmPairOutcome =
    when (this) {
        is LgPairResult.Paired -> {
            ConfirmPairOutcome.Paired(
                secret = clientKey,
                // Informational only: every LG TV has the same certificate (docs/specs/lg, decision L3).
                pin = certificatePin?.let { Base64.getDecoder().decode(it) } ?: ByteArray(0),
                port = port.port,
                model = model,
                wakeAddresses = macs,
            )
        }

        is LgPairResult.Denied -> {
            ConfirmPairOutcome.Denied
        }

        LgPairResult.TimedOut -> {
            ConfirmPairOutcome.TimedOut
        }

        is LgPairResult.Unreachable -> {
            ConfirmPairOutcome.Unreachable(reason)
        }
    }

/**
 * Drives one pairing where the user confirms on the TV (Samsung, LG): the TV is then saved and its secret goes to the
 * encrypted store.
 */
class ConfirmPairingCoordinator(
    private val scope: CoroutineScope,
    private val tvs: TvRepository,
    private val tokens: TokenStore,
    private val platform: TvPlatform,
    private val pair: suspend (host: String) -> ConfirmPairOutcome,
    private val log: (String) -> Unit = {},
) {
    private val _state = MutableStateFlow<ConfirmPairingState>(ConfirmPairingState.Idle)
    val state: StateFlow<ConfirmPairingState> = _state

    private var job: Job? = null

    fun start(name: String, host: String) {
        job?.cancel()
        log("pairing: asking ${maskHost(host)} ($platform) to accept this phone")
        _state.value = ConfirmPairingState.WaitingForConfirm
        job =
            scope.launch {
                _state.value =
                    when (val result = pair(host)) {
                        is ConfirmPairOutcome.Paired -> {
                            save(name, host, result)
                        }

                        ConfirmPairOutcome.Denied -> {
                            failed(ConfirmPairingFailure.DENIED, "the TV declined this phone")
                        }

                        ConfirmPairOutcome.TimedOut -> {
                            failed(ConfirmPairingFailure.NO_ANSWER, "no answer on the TV")
                        }

                        is ConfirmPairOutcome.Unreachable -> {
                            failed(ConfirmPairingFailure.UNREACHABLE, "unreachable (${result.reason.substringAfterLast('.')})")
                        }
                    }
            }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = ConfirmPairingState.Idle
    }

    private suspend fun save(name: String, host: String, paired: ConfirmPairOutcome.Paired): ConfirmPairingState =
        try {
            val saved =
                tvs.savePaired(
                    name = paired.name ?: name,
                    host = host,
                    pin = paired.pin,
                    remotePort = paired.port,
                    pairingPort = paired.port,
                    serviceName = null,
                    platform = platform,
                    model = paired.model,
                )
            withContext(Dispatchers.IO) {
                tokens.put(saved.id, paired.secret)
                tokens.putWakeAddresses(saved.id, paired.wakeAddresses)
            }
            log(
                "pairing: the TV accepted this phone; saved (model reported: ${paired.model != null}, " +
                    "addresses for turning on: ${paired.wakeAddresses.size})",
            )
            ConfirmPairingState.Success(saved)
        } catch (e: IOException) {
            failed(ConfirmPairingFailure.INTERNAL, "could not save: ${e::class.java.simpleName}")
        }

    private fun failed(reason: ConfirmPairingFailure, note: String): ConfirmPairingState {
        log("pairing: failed ($reason): $note")
        return ConfirmPairingState.Failed(reason)
    }
}
