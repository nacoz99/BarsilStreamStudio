package id.barsil.streamstudio.ui.chat

import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.LocalBarInset

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.BuildConfig
import id.barsil.streamstudio.data.ChatPlatform
import id.barsil.streamstudio.data.TikTokChatHub
import id.barsil.streamstudio.data.chatUrl
import id.barsil.streamstudio.ui.theme.BarsilColors

@Composable
fun DockScreen(onBack: () -> Unit, vm: ChatViewModel = viewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val s = st ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    val enabled = s.sources.filter { it.enabled }
    val current = enabled.firstOrNull { it.platform == s.selected } ?: enabled.firstOrNull()
    var reload by remember { mutableIntStateOf(0) }
    var desktop by remember(current?.platform) { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Kembali", "Back")) }
            Text(tr("Dock Chat", "Chat Dock"), style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan, modifier = Modifier.weight(1f))
            if (current != null) {
                if (current.platform != ChatPlatform.TIKTOK) TextButton({ desktop = !desktop }) { Text(if (desktop) "Mobile" else "Desktop") }
                IconButton({
                    if (current.platform == ChatPlatform.TIKTOK) TikTokChatHub.reconnect(current.ref, BuildConfig.EULER_API_KEY)
                    else reload++
                }) { Icon(Icons.Default.Refresh, tr("Muat ulang", "Reload")) }
            }
        }
        ViewerBar(enabled.firstOrNull { it.platform == ChatPlatform.TIKTOK }?.ref)
        if (enabled.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                enabled.forEach { src ->
                    FilterChip(src.platform == current?.platform, { vm.select(src.platform) },
                        { Text(src.platform.label.substringBefore(" (")) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = platformColor(src.platform),
                            selectedLabelColor = if (src.platform == ChatPlatform.KICK) Color.Black else Color.White))
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                current == null -> Text(tr("Belum ada koneksi aktif. Atur dan aktifkan akun di layar Koneksi.", "No active connection. Set up and enable an account on the Connect screen."),
                    color = BarsilColors.Muted, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                current.platform == ChatPlatform.TIKTOK -> TikTokChatPanel(current.ref)
                else -> ChatWebView(chatUrl(current.platform, current.ref), reload, desktop)
            }
        }
    }
}

/** Jumlah penonton TikTok (hanya TikTok yang menyediakannya) beserta tombol pantau di luar siaran. */
@Composable
private fun ViewerBar(tiktokRef: String?) {
    val viewers by TikTokChatHub.viewers.collectAsStateWithLifecycle()
    val peak by TikTokChatHub.peak.collectAsStateWithLifecycle()
    val hubOn by TikTokChatHub.activeFlow.collectAsStateWithLifecycle()
    val hubStatus by TikTokChatHub.status.collectAsStateWithLifecycle()
    val stream by StreamStateHolder.state.collectAsStateWithLifecycle()
    val liveNow = stream.status != StreamStatus.OFFLINE && stream.status != StreamStatus.ERROR
    val hint = when {
        tiktokRef == null -> tr("Aktifkan akun TikTok di layar Koneksi untuk melihat jumlah penonton.", "Enable a TikTok account on the Connect screen to see the viewer count.")
        hubOn && viewers == null -> tr("Tersambung, menunggu data penonton… ($hubStatus)", "Connected, waiting for viewer data… ($hubStatus)")
        hubOn -> ""
        liveNow -> tr("Penonton muncul otomatis selama siaran berjalan.", "The viewer count appears automatically while you are streaming.")
        hubStatus.isNotBlank() -> hubStatus
        else -> tr("Tekan Pantau saat @$tiktokRef sedang live. Pemantauan memakai kuota API harian.", "Tap Monitor while @$tiktokRef is live. Monitoring uses the daily API quota.")
    }
    Surface(shape = RoundedCornerShape(12.dp), color = BarsilColors.Panel) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Visibility, null, Modifier.size(20.dp),
                    tint = if (viewers != null) BarsilColors.Cyan else BarsilColors.Muted)
                Text(if (viewers != null) "%,d".format(viewers) else "—", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, color = if (viewers != null) BarsilColors.Cyan else BarsilColors.Muted)
                Text("penonton" + if (peak > 0) tr(" · puncak %,d", " · peak %,d").format(peak) else "",
                    Modifier.weight(1f), color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                val pad = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
                when {
                    tiktokRef == null -> {}
                    liveNow -> Text(tr("otomatis", "auto"), color = BarsilColors.Cyan, style = MaterialTheme.typography.labelMedium)
                    hubOn -> OutlinedButton({ TikTokChatHub.stopMonitoring() }, Modifier.height(32.dp),
                        shape = RoundedCornerShape(10.dp), contentPadding = pad) { Text(tr("Hentikan", "Stop")) }
                    else -> Button({
                        TikTokChatHub.monitoring = true
                        TikTokChatHub.ensure(tiktokRef, BuildConfig.EULER_API_KEY)
                    }, Modifier.height(32.dp), shape = RoundedCornerShape(10.dp), contentPadding = pad) { Text(tr("Pantau", "Monitor")) }
                }
            }
            if (hint.isNotBlank()) Text(hint, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall,
                maxLines = 2, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
