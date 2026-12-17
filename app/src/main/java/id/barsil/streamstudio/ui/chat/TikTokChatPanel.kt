package id.barsil.streamstudio.ui.chat

import id.barsil.streamstudio.data.tr
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalContext
import id.barsil.streamstudio.service.ChatOverlayService
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.BuildConfig
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.barsil.streamstudio.data.TikTokChatHub
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Daftar chat TikTok bawaan (tanpa WebView), disambungkan lewat username. */
@Composable
fun TikTokChatPanel(uniqueId: String, compact: Boolean = false) {
    val lines by TikTokChatHub.feed.collectAsStateWithLifecycle()
    val eventsOn by TikTokChatHub.eventsOn.collectAsStateWithLifecycle()
    val status by TikTokChatHub.status.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    DisposableEffect(uniqueId) {
        TikTokChatHub.ensure(uniqueId, BuildConfig.EULER_API_KEY)
        onDispose {
            // Saat tidak sedang siaran, putuskan supaya kuota tidak terpakai.
            val s = StreamStateHolder.state.value.status
            if (s == StreamStatus.OFFLINE || s == StreamStatus.ERROR) TikTokChatHub.release()
        }
    }
    LaunchedEffect(lines.lastOrNull()?.id) { if (lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex) }

    val ctx = LocalContext.current
    val floating by ChatOverlayService.running.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        if (!compact) OutlinedButton({ toggleFloatingChat(ctx, floating) }, Modifier.fillMaxWidth()) {
            Text(if (floating) tr("Tutup chat melayang", "Close floating chat") else tr("Tampilkan chat melayang", "Show floating chat"))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(status, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Tampilkan ketuk layar dan yang bergabung", "Show taps and joins"), color = BarsilColors.Muted,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(eventsOn, { TikTokChatHub.setEventsOn(it) }, Modifier.scale(0.8f))
        }
        if (lines.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                Text(tr("Chat akan muncul di sini saat akun @$uniqueId sedang live.", "Chat will appear here when @$uniqueId is live."), color = BarsilColors.Muted,
                    modifier = Modifier.padding(24.dp))
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(lines, key = { it.id }) { l ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AvatarImage(l.avatar, l.user, 26.dp)
                        Text(buildAnnotatedString {
                            withStyle(SpanStyle(color = BarsilColors.Cyan, fontWeight = FontWeight.Bold)) { append(l.user) }
                            append("  ")
                            if (l.kind == 0) append(l.text) else withStyle(SpanStyle(color = BarsilColors.Muted)) { append(l.text) }
                        }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Buka/tutup jendela chat melayang; minta izin tampil di atas aplikasi lain bila belum ada. */
internal fun toggleFloatingChat(ctx: Context, floating: Boolean) {
    when {
        floating -> ChatOverlayService.stop(ctx)
        Settings.canDrawOverlays(ctx) -> id.barsil.streamstudio.data.ProLock.ifPro(ctx) { ChatOverlayService.start(ctx) }
        else -> {
            Toast.makeText(ctx, tr("Aktifkan \"Tampilkan di atas aplikasi lain\", lalu kembali dan tekan tombol ini lagi.", "Enable \"Display over other apps\", then come back and tap this button again."),
                Toast.LENGTH_LONG).show()
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
        }
    }
}
