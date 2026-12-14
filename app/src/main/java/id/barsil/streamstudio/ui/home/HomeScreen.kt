package id.barsil.streamstudio.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import id.barsil.streamstudio.ui.LocalBarInset
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.StatusPill

/** Beranda: tombol mulai dan pintasan ke semua bagian aplikasi. */
@Composable
fun HomeScreen(open: (String) -> Unit) {
    val state by StreamStateHolder.state.collectAsState()
    val busy = state.status != StreamStatus.OFFLINE && state.status != StreamStatus.ERROR

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp + LocalBarInset.current),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("B", color = BarsilColors.Cyan, fontSize = 40.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("BARSTREAM", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Live Streaming Made Easy", color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
            if (busy) StatusPill(if (state.recordOnly) "REC" else "LIVE", BarsilColors.Live)
        }
        Hero(busy, state.recordOnly) { open("studio") }
        val tiles = listOf(
            Triple(Icons.Default.Sensors, "Streaming", "studio"),
            Triple(Icons.Default.Tune, "Audio Mixer", "audio"),
            Triple(Icons.Default.RadioButtonChecked, tr("Rekaman", "Recording"), "studio"),
            Triple(Icons.Default.Layers, "Overlay", "sources"),
            Triple(Icons.Default.Movie, "Scene", "scenes"),
            Triple(Icons.Default.Forum, tr("Koneksi & Remote", "Connect & Remote"), "koneksi"),
            Triple(Icons.Default.VolunteerActivism, tr("Donasi", "Donations"), "donasi"),
            Triple(Icons.Default.Settings, tr("Pengaturan", "Settings"), "settings"))
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (icon, label, route) -> Tile(icon, label, Modifier.weight(1f)) { open(route) } }
            }
        }
    }
}

@Composable
private fun Hero(busy: Boolean, recording: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val accent = BarsilColors.Accent
    val glow = BarsilColors.Cyan
    Box(Modifier.fillMaxWidth().clip(shape).background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.55f), BarsilColors.Panel)))
        .border(1.dp, BarsilColors.Line, shape)) {
        // Garis gelombang sebagai hiasan.
        Canvas(Modifier.matchParentSize()) {
            repeat(5) { i ->
                val y = size.height * (0.08f + i * 0.045f)
                val wave = Path().apply {
                    moveTo(0f, y + size.height * 0.16f)
                    cubicTo(size.width * 0.3f, y - size.height * 0.12f, size.width * 0.6f, y + size.height * 0.24f, size.width, y - size.height * 0.04f)
                }
                drawPath(wave, glow.copy(alpha = 0.35f - i * 0.06f), style = Stroke(1.5.dp.toPx()))
            }
        }
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 56.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(when { recording && busy -> tr("Sedang merekam", "Recording"); busy -> tr("Anda sedang LIVE", "You are LIVE"); else -> tr("Siap untuk Live?", "Ready to go live?") },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(if (busy) tr("Buka Studio untuk mengatur siaran.", "Open Studio to control the stream.")
                else tr("Mulai streaming sekarang dan ajak lebih banyak penonton!", "Start streaming now and bring in more viewers!"),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
            Spacer(Modifier.height(4.dp))
            Button(onClick, Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(8.dp))
                Text(if (busy) tr("Buka Studio", "Open Studio") else tr("Mulai Streaming", "Start Streaming"), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Tile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.clip(shape).background(BarsilColors.Panel).border(1.dp, BarsilColors.Line.copy(alpha = 0.6f), shape)
        .clickable(onClick = onClick).padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(30.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}
