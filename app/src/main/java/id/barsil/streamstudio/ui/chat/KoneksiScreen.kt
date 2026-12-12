package id.barsil.streamstudio.ui.chat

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
import id.barsil.streamstudio.ui.theme.BarsilColors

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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Koneksi", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            Surface(shape = RoundedCornerShape(50), color = BarsilColors.Panel) {
                Text("$active aktif", color = BarsilColors.Cyan, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }

        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF15204A))) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Default.Bolt, null, tint = BarsilColors.Accent)
                Text("Koneksi yang aktif di sini tampil di Dock Chat. Ketuk baris untuk mengatur akun.",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }

        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = BarsilColors.Panel)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1E2440)), Alignment.Center) {
                    Icon(Icons.Default.Forum, null, tint = BarsilColors.Accent)
                }
                Column(Modifier.weight(1f)) {
                    Text("Dock Chat", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Semua chat di satu layar", color = BarsilColors.Muted, style = MaterialTheme.typography.bodyMedium)
                }
                Button(onOpenDock) { Text("Buka") }
            }
        }

        Spacer(Modifier.height(4.dp))
        ROWS.forEach { r ->
            val src = s.sources.firstOrNull { it.platform == r.p }
            Row(Modifier.fillMaxWidth().clickable { editing = r.p }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(r.color), Alignment.Center) {
                    Text(r.code, color = r.onColor, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Column(Modifier.weight(1f)) {
                    Text(r.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val sub = when {
                        src == null -> "Belum diatur"
                        r.p == ChatPlatform.TIKTOK && BuildConfig.EULER_API_KEY.isBlank() -> "@${src.ref} · API key belum dipasang di build"
                        r.p == ChatPlatform.YOUTUBE -> "video ${src.ref} · siap"
                        r.p == ChatPlatform.FACEBOOK -> "link live · siap"
                        else -> "@${src.ref} · siap · akun terkunci"
                    }
                    Text(sub, color = BarsilColors.Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
                if (src != null) Switch(src.enabled, { vm.toggle(r.p, it) })
                else OutlinedButton({ editing = r.p }) { Text("Atur") }
            }
            HorizontalDivider(color = BarsilColors.Panel)
        }
        Spacer(Modifier.height(8.dp))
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
