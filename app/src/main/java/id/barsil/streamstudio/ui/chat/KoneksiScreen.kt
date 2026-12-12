package id.barsil.streamstudio.ui.chat

import id.barsil.streamstudio.ui.LocalBarInset

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.BuildConfig
import id.barsil.streamstudio.data.ChatPlatform
import id.barsil.streamstudio.data.TikTokChatHub
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import androidx.compose.material.icons.filled.Visibility
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.DockPanel
import id.barsil.streamstudio.ui.theme.HintText
import id.barsil.streamstudio.ui.theme.ScreenHeader
import id.barsil.streamstudio.ui.theme.StatusPill

private class PlatformRow(val p: ChatPlatform, val code: String, val title: String, val color: Color, val onColor: Color)

private val ROWS = listOf(
    PlatformRow(ChatPlatform.TIKTOK, "TT", "TikTok", Color(0xFFE91E4F), Color.White),
    PlatformRow(ChatPlatform.YOUTUBE, "YT", "YouTube", Color(0xFFFF0033), Color.White),
    PlatformRow(ChatPlatform.FACEBOOK, "FB", "Facebook", Color(0xFF1877F2), Color.White),
    PlatformRow(ChatPlatform.KICK, "KI", "Kick", Color(0xFF53FC18), Color.Black),
    PlatformRow(ChatPlatform.TWITCH, "TW", "Twitch", Color(0xFF9146FF), Color.White)
)

internal fun platformColor(p: ChatPlatform): Color = ROWS.firstOrNull { it.p == p }?.color ?: BarsilColors.Panel

@Composable
fun KoneksiScreen(onOpenDock: () -> Unit, vm: ChatViewModel = viewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val s = st ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    var editing by remember { mutableStateOf<ChatPlatform?>(null) }
    val active = s.sources.count { it.enabled }
    val viewers by TikTokChatHub.viewers.collectAsStateWithLifecycle()
    val peak by TikTokChatHub.peak.collectAsStateWithLifecycle()
    val hubOn by TikTokChatHub.activeFlow.collectAsStateWithLifecycle()
    val hubStatus by TikTokChatHub.status.collectAsStateWithLifecycle()
    val stream by StreamStateHolder.state.collectAsStateWithLifecycle()
    val liveNow = stream.status != StreamStatus.OFFLINE && stream.status != StreamStatus.ERROR
    val tiktok = s.sources.firstOrNull { it.platform == ChatPlatform.TIKTOK && it.enabled }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Koneksi", "Chat dari semua platform live") {
            StatusPill("$active aktif", if (active > 0) BarsilColors.Cyan else BarsilColors.Muted)
        }

        DockPanel("Penonton") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE91E4F)), Alignment.Center) {
                    Icon(Icons.Default.Visibility, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(if (viewers != null) "%,d".format(viewers) else "—",
                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                        color = if (viewers != null) BarsilColors.Cyan else BarsilColors.Muted)
                    Text("penonton TikTok sekarang" + if (peak > 0) " · puncak %,d".format(peak) else "",
                        color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
                when {
                    tiktok == null -> {}
                    liveNow -> StatusPill("otomatis", BarsilColors.Cyan)
                    hubOn -> OutlinedButton({ TikTokChatHub.stopMonitoring() }, shape = RoundedCornerShape(10.dp)) { Text("Hentikan") }
                    else -> Button({
                        TikTokChatHub.monitoring = true
                        TikTokChatHub.ensure(tiktok.ref, BuildConfig.EULER_API_KEY)
                    }, shape = RoundedCornerShape(10.dp)) { Text("Pantau") }
                }
            }
            HintText(when {
                tiktok == null -> "Atur dan aktifkan akun TikTok di bawah untuk memantau penonton."
                hubOn && viewers == null -> "Tersambung, menunggu data penonton dari TikTok… ($hubStatus)"
                hubOn -> hubStatus
                liveNow -> "Penonton muncul otomatis selama siaran berjalan."
                hubStatus.isNotBlank() -> hubStatus
                else -> "Tekan Pantau saat akun @${tiktok.ref} sedang live. Pemantauan memakai kuota API harian."
            })
            HintText("Jumlah penonton hanya tersedia untuk TikTok. YouTube, Facebook, Kick, dan Twitch butuh akses resmi dari masing-masing platform.")
        }

        DockPanel("Dock Chat") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1E2440)), Alignment.Center) {
                    Icon(Icons.Default.Forum, null, tint = BarsilColors.Accent, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("Semua chat di satu layar", style = MaterialTheme.typography.titleSmall)
                    Text("Koneksi yang aktif tampil di sini", color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
                Button(onOpenDock, shape = RoundedCornerShape(10.dp)) { Text("Buka") }
            }
        }

        DockPanel("Akun platform") {
            ROWS.forEachIndexed { i, r ->
                val src = s.sources.firstOrNull { it.platform == r.p }
                Row(Modifier.fillMaxWidth().clickable { editing = r.p },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(r.color), Alignment.Center) {
                        Text(r.code, color = r.onColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.titleSmall)
                        val sub = when {
                            src == null -> "Belum diatur"
                            r.p == ChatPlatform.TIKTOK && BuildConfig.EULER_API_KEY.isBlank() -> "@${src.ref} · API key belum dipasang di build"
                            r.p == ChatPlatform.TIKTOK && hubOn && viewers != null -> "@${src.ref} · %,d penonton".format(viewers)
                            r.p == ChatPlatform.YOUTUBE -> "video ${src.ref} · siap"
                            r.p == ChatPlatform.FACEBOOK -> "link live · siap"
                            else -> "@${src.ref} · siap · akun terkunci"
                        }
                        Text(sub, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    if (src != null) Switch(src.enabled, { vm.toggle(r.p, it) })
                    else OutlinedButton({ editing = r.p }, shape = RoundedCornerShape(10.dp)) { Text("Atur") }
                }
                if (i < ROWS.lastIndex) HorizontalDivider(color = BarsilColors.Line)
            }
            HintText("Ketuk baris untuk mengatur akun.")
        }
    }

    editing?.let { p ->
        val cur = s.sources.firstOrNull { it.platform == p }
        var text by remember(p) { mutableStateOf(cur?.ref ?: "") }
        var error by remember(p) { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { editing = null },
            title = { Text("Atur ${p.label.substringBefore(" (")}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(text, { text = it; error = null }, singleLine = true, label = { Text(p.hint) })
                    if (p == ChatPlatform.TIKTOK)
                        Text("Akun harus sedang live agar chat tampil. Chat TikTok memakai layanan tidak resmi.",
                            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                    error?.let { Text(it, color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall) }
                    if (cur != null) TextButton({ vm.remove(p); editing = null }) { Text("Hapus akun ini", color = BarsilColors.Live) }
                }
            },
            confirmButton = { TextButton({ error = vm.set(p, text); if (error == null) editing = null }) { Text("SIMPAN") } },
            dismissButton = { TextButton({ editing = null }) { Text("BATAL") } })
    }
}
