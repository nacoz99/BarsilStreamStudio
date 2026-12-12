package id.barsil.streamstudio.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.data.TikTokLiveClient
import id.barsil.streamstudio.data.TtLine
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Daftar chat TikTok bawaan (tanpa WebView), disambungkan lewat username. */
@Composable
fun TikTokChatPanel(uniqueId: String, apiKey: String, reloadTick: Int, onEditKey: () -> Unit) {
    val lines = remember(uniqueId) { mutableStateListOf<TtLine>() }
    var status by remember(uniqueId) { mutableStateOf("") }
    val listState = rememberLazyListState()

    DisposableEffect(uniqueId, apiKey, reloadTick) {
        var client: TikTokLiveClient? = null
        if (apiKey.isBlank()) {
            status = "Isi API key Euler Stream dulu (tombol API key)."
        } else {
            var seq = lines.size.toLong()
            val c = TikTokLiveClient(
                onStatus = { status = it },
                onChat = { u, t ->
                    lines.add(TtLine(seq++, u, t))
                    while (lines.size > 300) lines.removeAt(0)
                }
            )
            c.connect(uniqueId, apiKey)
            client = c
        }
        onDispose { client?.close() }
    }
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex) }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(status, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onEditKey) { Text("API key") }
        }
        if (lines.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                Text("Chat akan muncul di sini saat akun @$uniqueId sedang live.", color = BarsilColors.Muted,
                    modifier = Modifier.padding(24.dp))
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(lines, key = { it.id }) { l ->
                    Text(buildAnnotatedString {
                        withStyle(SpanStyle(color = BarsilColors.Cyan, fontWeight = FontWeight.Bold)) { append(l.user) }
                        append("  "); append(l.text)
                    })
                }
            }
        }
    }
}
