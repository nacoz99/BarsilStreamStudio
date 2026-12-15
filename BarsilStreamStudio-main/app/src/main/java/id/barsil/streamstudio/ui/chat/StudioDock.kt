package id.barsil.streamstudio.ui.chat

import id.barsil.streamstudio.data.tr
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.BuildConfig
import id.barsil.streamstudio.data.ChatPlatform
import id.barsil.streamstudio.data.TikTokChatHub
import id.barsil.streamstudio.data.chatUrl
import id.barsil.streamstudio.service.ChatOverlayService
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Dock Chat versi kecil untuk layar Studio. Yang lengkap tetap ada di layar Koneksi. */
@Composable
fun StudioDock(onClose: () -> Unit, vm: ChatViewModel = viewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val s = st ?: return
    val enabled = s.sources.filter { it.enabled }
    val current = enabled.firstOrNull { it.platform == s.selected } ?: enabled.firstOrNull()
    val viewers by TikTokChatHub.viewers.collectAsStateWithLifecycle()
    val floating by ChatOverlayService.running.collectAsStateWithLifecycle()
    var reload by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current

    Surface(shape = RoundedCornerShape(10.dp), color = BarsilColors.Panel) {
        Column(Modifier.fillMaxWidth().height(300.dp).padding(start = 12.dp, end = 4.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val count = if (current?.platform == ChatPlatform.TIKTOK) " · 👁 " + (viewers?.let { "%,d".format(it) } ?: "—") else ""
                Text(tr("Dock Chat$count", "Chat Dock$count"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    color = BarsilColors.Cyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (current != null) IconButton({
                    if (current.platform == ChatPlatform.TIKTOK) TikTokChatHub.reconnect(current.ref, BuildConfig.EULER_API_KEY)
                    else reload++
                }) { Icon(Icons.Default.Refresh, tr("Muat ulang", "Reload"), Modifier.size(20.dp)) }
                if (current?.platform == ChatPlatform.TIKTOK) IconButton({ toggleFloatingChat(ctx, floating) }) {
                    Icon(Icons.Default.PictureInPicture, tr("Chat melayang", "Floating chat"), Modifier.size(20.dp),
                        tint = if (floating) BarsilColors.Cyan else BarsilColors.Muted)
                }
                IconButton(onClose) { Icon(Icons.Default.Close, tr("Tutup dock chat", "Close chat dock"), Modifier.size(20.dp)) }
            }
            if (enabled.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    enabled.forEach { src ->
                        FilterChip(src.platform == current?.platform, { vm.select(src.platform) },
                            { Text(src.platform.label.substringBefore(" (")) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = platformColor(src.platform),
                                selectedLabelColor = if (src.platform == ChatPlatform.KICK) Color.Black else Color.White))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(end = 8.dp)) {
                when {
                    current == null -> Text(tr("Belum ada koneksi aktif. Atur dan aktifkan akun di layar Koneksi.", "No active connection. Set up and enable an account on the Connect screen."),
                        color = BarsilColors.Muted, modifier = Modifier.align(Alignment.Center).padding(16.dp))
                    current.platform == ChatPlatform.TIKTOK -> TikTokChatPanel(current.ref, compact = true)
                    else -> ChatWebView(chatUrl(current.platform, current.ref), reload, desktop = false, nested = true)
                }
            }
        }
    }
}
