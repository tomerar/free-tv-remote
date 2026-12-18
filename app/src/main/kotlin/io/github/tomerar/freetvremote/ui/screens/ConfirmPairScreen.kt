package io.github.tomerar.freetvremote.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomerar.freetvremote.R
import io.github.tomerar.freetvremote.core.TvPlatform
import io.github.tomerar.freetvremote.remote.ConfirmPairingFailure
import io.github.tomerar.freetvremote.remote.ConfirmPairingState
import io.github.tomerar.freetvremote.ui.ConfirmPairViewModel
import io.github.tomerar.freetvremote.ui.LocalAppContainer
import io.github.tomerar.freetvremote.ui.simpleFactory

/** The words of the confirm-on-the-TV pairing for one TV type. */
private data class ConfirmPairCopy(
    val button: Int,
    val waiting: Int,
    val hint: Int,
    val denied: Int,
    val noAnswer: Int,
    val unreachable: Int,
) {
    companion object {
        fun forPlatform(platform: TvPlatform): ConfirmPairCopy =
            when (platform) {
                TvPlatform.LG_WEBOS -> {
                    ConfirmPairCopy(
                        R.string.lg_accept_button,
                        R.string.lg_pair_waiting,
                        R.string.lg_pair_waiting_hint,
                        R.string.lg_pair_denied,
                        R.string.lg_pair_no_answer,
                        R.string.lg_pair_unreachable,
                    )
                }

                else -> {
                    ConfirmPairCopy(
                        R.string.samsung_allow_button,
                        R.string.samsung_pair_waiting,
                        R.string.samsung_pair_waiting_hint,
                        R.string.samsung_pair_denied,
                        R.string.samsung_pair_no_answer,
                        R.string.samsung_pair_unreachable,
                    )
                }
            }
    }
}

/** Pairing a Samsung or LG TV: no code, the user confirms on the TV (Allow / Accept). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmPairScreen(platform: TvPlatform, host: String, name: String, onBack: () -> Unit, onPaired: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: ConfirmPairViewModel =
        viewModel(
            key = "confirm-pair-${platform.name}-$host",
            factory = simpleFactory { ConfirmPairViewModel(container, platform, host, name) },
        )
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(state) {
        if (state is ConfirmPairingState.Success) onPaired()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pair_title, name)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.pair_cancel))
                    }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            ConfirmPairContent(platform, state, onRetry = vm::retry, onBack = onBack)
        }
    }
}

/** The screen's content without the view model, for screenshots and tests. */
@Composable
internal fun ConfirmPairContent(platform: TvPlatform, state: ConfirmPairingState, onRetry: () -> Unit, onBack: () -> Unit) {
    val copy = ConfirmPairCopy.forPlatform(platform)
    when (state) {
        ConfirmPairingState.Idle, ConfirmPairingState.WaitingForConfirm -> WaitingForConfirm(copy)
        is ConfirmPairingState.Success -> Paired()
        is ConfirmPairingState.Failed -> Failed(copy, state.reason, onRetry, onBack)
    }
}

@Composable
private fun WaitingForConfirm(copy: ConfirmPairCopy) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // A small TV with the question on it: where to look.
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(horizontal = 32.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Tv, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(
                        stringResource(copy.button),
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
            }
        }
        Text(
            stringResource(copy.waiting),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        CircularProgressIndicator()
        Text(
            stringResource(copy.hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Paired() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.pair_success), style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun Failed(copy: ConfirmPairCopy, reason: ConfirmPairingFailure, onRetry: () -> Unit, onBack: () -> Unit) {
    val message =
        when (reason) {
            ConfirmPairingFailure.DENIED -> copy.denied
            ConfirmPairingFailure.NO_ANSWER -> copy.noAnswer
            ConfirmPairingFailure.UNREACHABLE -> copy.unreachable
            ConfirmPairingFailure.INTERNAL -> R.string.pair_failed_internal
        }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(message),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.error,
        )
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_retry)) }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_back)) }
    }
}
