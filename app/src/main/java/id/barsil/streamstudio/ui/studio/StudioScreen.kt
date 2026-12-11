package id.barsil.streamstudio.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.service.*
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlinx.coroutines.delay

@Composable
fun StudioScreen() {
    val state by StreamStateHolder.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.startedAtMs) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val live = state.status == StreamStatus.LIVE
    val dur = state.startedAtMs?.let { ((now - it) / 1000).coerceAtLeast(0) }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("BARSIL STREAM STUDIO", style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan)
            Spacer(Modifier.weight(1f))
            Text(if (live) "● LIVE" else "○ OFFLINE",
                color = if (live) BarsilColors.Live else BarsilColors.Muted)
        }
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))
            .background(BarsilColors.Panel), Alignment.Center) {
            Text("Preview belum aktif (kamera/screen capture: Tahap 2–3)", color = BarsilColors.Muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("FPS", state.fps?.toString() ?: "—", Modifier.weight(1f))
            Stat("Bitrate", state.bitrateKbps?.let { "$it kbps" } ?: "—", Modifier.weight(1f))
            Stat("Durasi", dur?.let { "%02d:%02d:%02d".format(it / 3600, it % 3600 / 60, it % 60) } ?: "00:00:00", Modifier.weight(1f))
        }
        Stat("Koneksi", state.message ?: state.status.name, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ /* Tahap 2: validasi settings lalu mulai StreamService */ }, Modifier.weight(1f), enabled = false) { Text("START STREAM") }
            OutlinedButton({ }, Modifier.weight(1f), enabled = state.status != StreamStatus.OFFLINE) { Text("STOP STREAM") }
        }
        Text("START dinonaktifkan sampai engine RTMP selesai dibangun (Tahap 2).", color = BarsilColors.Muted,
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) =
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(12.dp)) {
        Text(label, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
