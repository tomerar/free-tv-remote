package io.github.tomerar.freetvremote.lab

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tomerar.freetvremote.data.ThemeMode
import io.github.tomerar.freetvremote.ui.theme.FreeTvRemoteTheme

/** Debug-only screen to probe a Samsung TV (phase P-0). Plain English on purpose: it is a lab, not a product screen. */
class SamsungLabActivity : ComponentActivity() {
    private val lab: SamsungLab by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FreeTvRemoteTheme(ThemeMode.SYSTEM, dynamicColor = true) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    LabScreen(lab, onCopy = ::copyReport)
                }
            }
        }
    }

    private fun copyReport() {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("Samsung lab report", lab.report()))
        lab.log("report copied to the clipboard")
    }
}

private val KEYS =
    listOf(
        "KEY_POWER",
        "KEY_HOME",
        "KEY_RETURN",
        "KEY_UP",
        "KEY_DOWN",
        "KEY_LEFT",
        "KEY_RIGHT",
        "KEY_ENTER",
        "KEY_VOLUP",
        "KEY_VOLDOWN",
        "KEY_MUTE",
        "KEY_CHUP",
        "KEY_CHDOWN",
        "KEY_SOURCE",
        "KEY_MENU",
        "KEY_TOOLS",
        "KEY_INFO",
        "KEY_GUIDE",
        "KEY_PLAY",
        "KEY_PAUSE",
        "KEY_PLAY_BACK",
        "KEY_FF",
        "KEY_REWIND",
        "KEY_EXIT",
    )

/** App ids from public lists; unverified on this TV, which is what the lab is for. */
private val APPS =
    listOf(
        "YouTube" to "111299001912",
        "Netflix" to "3201907018807",
        "Netflix (old id)" to "11101200001",
        "Prime Video" to "3201910019365",
        "Disney+" to "3201901017640",
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabScreen(lab: SamsungLab, onCopy: () -> Unit) {
    val lines by lab.lines.collectAsStateWithLifecycle()
    val connected by lab.connected.collectAsStateWithLifecycle()
    val found by lab.found.collectAsStateWithLifecycle()
    var host by rememberSaveable { mutableStateOf(lab.savedHost) }
    // The first TV the search finds fills the address by itself.
    LaunchedEffect(found) { if (host.isBlank()) found.firstOrNull()?.let { host = it } }
    var text by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Samsung lab", style = MaterialTheme.typography.headlineSmall)
        Text(
            "0 Find TV  1 Device info  2 Connect (8002) and press Allow on the TV  3 try keys, text, apps  4 Copy report.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = lab::ssdp, modifier = Modifier.fillMaxWidth()) { Text("0 Find TV (search the network)") }
        if (found.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                found.forEach { address -> OutlinedButton(onClick = { host = address }) { Text("Samsung at $address") } }
            }
        }
        OutlinedTextField(
            host,
            { host = it.trim() },
            label = { Text("TV IP address") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { lab.deviceInfo(host) }) { Text("1 Device info") }
            Button(onClick = { lab.connect(host, secure = true) }) { Text("2 Connect 8002") }
            OutlinedButton(onClick = { lab.connect(host, secure = false) }) { Text("Connect 8001") }
            OutlinedButton(onClick = lab::disconnect) { Text("Disconnect") }
            OutlinedButton(onClick = lab::forgetToken) { Text("Forget token") }
        }
        Text(if (connected) "Connected" else "Not connected", color = MaterialTheme.colorScheme.primary)
        HorizontalDivider()
        Text("Keys (KEY_POWER toggles the TV)", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KEYS.forEach { key -> FilledTonalButton(onClick = { lab.key(key) }) { Text(key.removePrefix("KEY_")) } }
            OutlinedButton(onClick = { lab.hold("KEY_VOLUP", HOLD_MS) }) { Text("Hold VOL+ 2 s") }
            OutlinedButton(onClick = { lab.hold("KEY_RIGHT", HOLD_MS) }) { Text("Hold RIGHT 2 s") }
        }
        HorizontalDivider()
        Text("Text (open a search field on the TV first)", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(text, { text = it }, label = { Text("Text") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { lab.text(text) }) { Text("Send text") }
            OutlinedButton(onClick = lab::textEnd) { Text("End text") }
        }
        HorizontalDivider()
        Text("Apps", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            APPS.forEach { (name, id) -> FilledTonalButton(onClick = { lab.launch(name, id) }) { Text(name) } }
            OutlinedButton(onClick = lab::installedApps) { Text("List apps") }
        }
        HorizontalDivider()
        Button(onClick = onCopy, modifier = Modifier.fillMaxWidth()) { Text("Copy report") }
        Text("Log", style = MaterialTheme.typography.titleSmall)
        lines.asReversed().forEach { line ->
            Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
}

private const val HOLD_MS = 2_000L
