package id.barsil.streamstudio.ui.chat

import id.barsil.streamstudio.ui.LocalBarInset

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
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
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
            Text("Dock Chat", style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan, modifier = Modifier.weight(1f))
            if (current != null) {
                if (current.platform != ChatPlatform.TIKTOK) TextButton({ desktop = !desktop }) { Text(if (desktop) "Mobile" else "Desktop") }
                IconButton({
                    if (current.platform == ChatPlatform.TIKTOK) TikTokChatHub.reconnect(current.ref, BuildConfig.EULER_API_KEY)
                    else reload++
                }) { Icon(Icons.Default.Refresh, "Muat ulang") }
            }
        }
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
                current == null -> Text("Belum ada koneksi aktif. Atur dan aktifkan akun di layar Koneksi.",
                    color = BarsilColors.Muted, modifier = Modifier.align(Alignment.Center).padding(24.dp))
                current.platform == ChatPlatform.TIKTOK -> TikTokChatPanel(current.ref)
                else -> ChatWebView(chatUrl(current.platform, current.ref), reload, desktop)
            }
        }
    }
}
