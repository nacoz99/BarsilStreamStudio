package id.barsil.streamstudio.ui.chat

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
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
    var desktop by remember(selected?.id) { mutableStateOf(false) }
    var keyDialog by remember { mutableStateOf(false) }
    val isTikTok = selected?.platform == ChatPlatform.TIKTOK

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Chat", style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan, modifier = Modifier.weight(1f))
            if (selected != null) {
                if (!isTikTok) TextButton({ desktop = !desktop }) { Text(if (desktop) "Mobile" else "Desktop") }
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
            else if (isTikTok) TikTokChatPanel(selected.ref, s.eulerKey, reload) { keyDialog = true }
            else ChatWebView(chatUrl(selected.platform, selected.ref), reload, desktop)
        }
        Text("Chat dibuka dari halaman resmi tiap platform. Untuk membalas chat, login di halaman itu. Satu platform ditampilkan sekali; ganti lewat chip di atas.",
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
    }

    if (addDialog) {
        var platform by remember { mutableStateOf(ChatPlatform.YOUTUBE) }
        var text by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        var apiKey by remember { mutableStateOf(s.eulerKey) }
        AlertDialog(onDismissRequest = { addDialog = false }, title = { Text("Tambah chat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChatPlatform.values().forEach { p ->
                            FilterChip(platform == p, { platform = p; error = null }, { Text(p.label.substringBefore(" (")) })
                        }
                    }
                    OutlinedTextField(text, { text = it; error = null }, singleLine = true, label = { Text(platform.hint) })
                    if (platform == ChatPlatform.TIKTOK) {
                        OutlinedTextField(apiKey, { apiKey = it; error = null }, singleLine = true, label = { Text("API key Euler Stream") })
                        Text("Chat TikTok memakai layanan tidak resmi (Euler Stream). Buat akun gratis di eulerstream.com, salin API key-nya ke sini. Akun harus sedang live.",
                            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    error?.let { Text(it, color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton({ error = vm.add(platform, text, apiKey); if (error == null) addDialog = false }) { Text("TAMBAH") } },
            dismissButton = { TextButton({ addDialog = false }) { Text("BATAL") } })
    }
    if (keyDialog) EulerKeyDialog(s.eulerKey, { vm.setKey(it); keyDialog = false }, { keyDialog = false })
}

@Composable
private fun EulerKeyDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var k by remember { mutableStateOf(current) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("API key Euler Stream") },
        text = { OutlinedTextField(k, { k = it }, singleLine = true, label = { Text("API key") }) },
        confirmButton = { TextButton({ onSave(k) }) { Text("SIMPAN") } },
        dismissButton = { TextButton(onDismiss) { Text("BATAL") } })
}

private const val DESKTOP_UA_TAIL = "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/%s Safari/537.36"

/** User agent mirip Chrome biasa. WebView bawaan memuat "; wv" dan "Version/4.0" yang membuat TikTok/Facebook memberi halaman kosong. */
private fun chromeUa(webviewUa: String, desktop: Boolean): String {
    val ver = Regex("Chrome/([\\d.]+)").find(webviewUa)?.groupValues?.get(1) ?: "124.0.0.0"
    return if (desktop) "Mozilla/5.0 (X11; Linux x86_64) " + DESKTOP_UA_TAIL.format(ver)
    else webviewUa.replace("; wv", "").replace(Regex("Version/\\d+\\.\\d+ "), "")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ChatWebView(url: String, reloadTick: Int, desktop: Boolean) {
    val ctx = LocalContext.current
    var web by remember(url, desktop) { mutableStateOf<WebView?>(null) }
    var loading by remember(url, desktop) { mutableStateOf(true) }
    BackHandler(enabled = web?.canGoBack() == true) { web?.goBack() }
    LaunchedEffect(reloadTick) { if (reloadTick > 0) web?.reload() }
    Column(Modifier.fillMaxSize()) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        key(url, desktop) {
            AndroidView(
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true            // dibutuhkan halaman chat
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        settings.setSupportMultipleWindows(false)
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.userAgentString = chromeUa(settings.userAgentString, desktop)
                        if (desktop) {
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                        }
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        setBackgroundColor(0xFF0B0F19.toInt())
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(v: WebView, newProgress: Int) { loading = newProgress < 100 }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                                val u = r.url.toString()
                                // Google menolak login di WebView ("Browser atau aplikasi ini mungkin tidak aman").
                                // Jangan buka halaman buntu itu; beri tahu pengguna dan tetap di halaman sebelumnya.
                                if (r.url.host?.lowercase() == "accounts.google.com") {
                                    Toast.makeText(ctx, "Login Google tidak didukung di dalam aplikasi. Pakai login nomor HP, email, atau username.", Toast.LENGTH_LONG).show()
                                    return true
                                }
                                if (isAllowedChatUrl(u)) return false
                                // Hanya tautan https di luar daftar yang dibuka di browser; skema lain (tiktok://, intent://) diabaikan
                                // supaya halaman tidak melempar pengguna ke aplikasi lain.
                                if (r.url.scheme == "https")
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
}
