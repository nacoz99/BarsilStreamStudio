package id.barsil.streamstudio.ui.chat

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.ui.theme.BarsilColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(vm: ChatViewModel = viewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val s = st ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    var addDialog by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val selected = s.sources.firstOrNull { it.id == s.selectedId }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Chat", style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan, modifier = Modifier.weight(1f))
            if (selected != null) {
                IconButton({ reload++ }) { Icon(Icons.Default.Refresh, "Muat ulang") }
                IconButton({ vm.remove(selected.id) }) { Icon(Icons.Default.Delete, "Hapus") }
            }
            Button({ addDialog = true }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Tambah") }
        }
        if (s.sources.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.sources.forEach { src -> FilterChip(src.id == s.selectedId, { vm.select(src.id) }, { Text(src.name, maxLines = 1) }) }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (selected == null) Text("Belum ada chat. Tekan Tambah, lalu pilih platform (YouTube, Twitch, Kick, Trovo, TikTok, Facebook).",
                color = BarsilColors.Muted, modifier = Modifier.align(Alignment.Center).padding(24.dp))
            else ChatWebView(chatUrl(selected.platform, selected.ref), reload)
        }
        Text("Chat dibuka dari halaman resmi tiap platform. Untuk membalas chat, login di halaman itu. Satu platform ditampilkan sekali; ganti lewat chip di atas.",
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
    }

    if (addDialog) {
        var platform by remember { mutableStateOf(ChatPlatform.YOUTUBE) }
        var text by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { addDialog = false }, title = { Text("Tambah chat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChatPlatform.values().forEach { p ->
                            FilterChip(platform == p, { platform = p; error = null }, { Text(p.label.substringBefore(" (")) })
                        }
                    }
                    OutlinedTextField(text, { text = it; error = null }, singleLine = true, label = { Text(platform.hint) })
                    if (platform == ChatPlatform.TIKTOK)
                        Text("TikTok tidak punya chat resmi untuk dipasang. Halaman live-nya mungkin meminta login atau membuka aplikasi.",
                            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                    error?.let { Text(it, color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton({ error = vm.add(platform, text); if (error == null) addDialog = false }) { Text("TAMBAH") } },
            dismissButton = { TextButton({ addDialog = false }) { Text("BATAL") } })
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ChatWebView(url: String, reloadTick: Int) {
    val ctx = LocalContext.current
    var web by remember(url) { mutableStateOf<WebView?>(null) }
    BackHandler(enabled = web?.canGoBack() == true) { web?.goBack() }
    LaunchedEffect(reloadTick) { if (reloadTick > 0) web?.reload() }
    key(url) {
        AndroidView(
            factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true            // dibutuhkan halaman chat
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.setSupportMultipleWindows(false)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    setBackgroundColor(0xFF0B0F19.toInt())
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                            if (isAllowedChatUrl(r.url.toString())) return false
                            // Domain di luar daftar tidak dibuka di dalam dock; buka di browser bila diketuk.
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, r.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            return true
                        }
                    }
                    loadUrl(url)
                    web = this
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.stopLoading(); it.destroy() }
        )
    }
}
