package id.barsil.streamstudio.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.data.StreamSettings
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.update.UpdateCard
import id.barsil.streamstudio.update.UpdateViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(updater: UpdateViewModel, vm: SettingsViewModel = viewModel()) {
    val saved by vm.saved.collectAsStateWithLifecycle()
    val loaded = saved ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    var s by remember(loaded) { mutableStateOf(loaded) }
    var info by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Pengaturan Streaming", style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan)
        OutlinedTextField(s.rtmpUrl, { s = s.copy(rtmpUrl = it) }, Modifier.fillMaxWidth(),
            label = { Text("RTMP Server URL") }, singleLine = true)
        OutlinedTextField(s.streamKey, { s = s.copy(streamKey = it) }, Modifier.fillMaxWidth(),
            label = { Text("Stream Key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation())
        Label("Resolusi")
        Chips(listOf(480, 720, 1080), s.height, { "${it}p" }) { s = s.copy(height = it) }
        Label("FPS")
        Chips(listOf(24, 30, 60), s.fps, { "$it" }) { s = s.copy(fps = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(s.videoKbps.toString(), { s = s.copy(videoKbps = it.toIntOrNull() ?: 0) },
                Modifier.weight(1f), label = { Text("Video kbps") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(s.audioKbps.toString(), { s = s.copy(audioKbps = it.toIntOrNull() ?: 0) },
                Modifier.weight(1f), label = { Text("Audio kbps") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Orientasi portrait", Modifier.weight(1f))
            Switch(s.portrait, { s = s.copy(portrait = it) })
        }
        Button({ info = vm.save(s) ?: "Tersimpan." }, Modifier.fillMaxWidth()) { Text("SIMPAN") }
        info?.let { Text(it, color = if (it == "Tersimpan.") BarsilColors.Cyan else BarsilColors.Live) }
        UpdateCard(updater)
    }
}

@Composable private fun Label(t: String) = Text(t, color = BarsilColors.Muted, style = MaterialTheme.typography.labelMedium)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(opts: List<Int>, sel: Int, label: (Int) -> String, onPick: (Int) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        opts.forEach { FilterChip(sel == it, { onPick(it) }, { Text(label(it)) }) }
    }
