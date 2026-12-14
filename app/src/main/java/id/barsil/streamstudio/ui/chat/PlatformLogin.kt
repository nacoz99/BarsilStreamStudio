package id.barsil.streamstudio.ui.chat

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceResponse
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.barsil.streamstudio.data.ChatPlatform
import id.barsil.streamstudio.data.isAllowedChatUrl
import id.barsil.streamstudio.data.normalizeChatRef
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlinx.coroutines.delay

/**
 * Halaman login resmi tiap platform. YouTube tidak ada: Google menolak login di dalam aplikasi.
 * Sesi login tersimpan sebagai cookie WebView, jadi Dock Chat ikut masuk. Kata sandi tidak disimpan aplikasi.
 */
internal fun loginUrl(p: ChatPlatform): String? = when (p) {
    ChatPlatform.TIKTOK -> "https://www.tiktok.com/login"
    ChatPlatform.TWITCH -> "https://www.twitch.tv/login"
    ChatPlatform.KICK -> "https://kick.com/"
    ChatPlatform.FACEBOOK -> "https://m.facebook.com/login"
    else -> null
}

/** Skrip pembaca nama akun yang sedang login, hanya dijalankan di domain platformnya sendiri. */
private fun usernameScript(p: ChatPlatform): String? = when (p) {
    ChatPlatform.TIKTOK -> """(function(){try{var e=document.getElementById('__UNIVERSAL_DATA_FOR_REHYDRATION__');
        return JSON.parse(e.textContent).__DEFAULT_SCOPE__['webapp.app-context'].user.uniqueId||''}catch(x){return ''}})()"""
    ChatPlatform.KICK -> """(function(){var n=Date.now();if(!window.__bkAt||n-window.__bkAt>4000){window.__bkAt=n;
        var m=document.cookie.match(/session_token=([^;]+)/);
        fetch('/api/v1/user',{headers:m?{Authorization:'Bearer '+decodeURIComponent(m[1])}:{}})
        .then(function(r){return r.ok?r.json():null})
        .then(function(j){window.__bk=(j&&((j.streamer_channel&&j.streamer_channel.slug)||j.username))||''})
        .catch(function(){})}return window.__bk||''})()"""
    else -> null
}

private fun domainOf(p: ChatPlatform) = when (p) {
    ChatPlatform.TIKTOK -> "tiktok.com"
    ChatPlatform.TWITCH -> "twitch.tv"
    ChatPlatform.KICK -> "kick.com"
    else -> "facebook.com"
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun PlatformLoginDialog(p: ChatPlatform, onUsername: (String) -> Unit, onClose: () -> Unit) {
    val start = loginUrl(p) ?: return
    val ctx = LocalContext.current
    val name = p.label.substringBefore(" (")
    var web by remember { mutableStateOf<WebView?>(null) }
    var found by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    var desktop by remember { mutableStateOf(false) }
    var mobileUa by remember { mutableStateOf("") }

    fun accept(raw: String) { normalizeChatRef(p, raw)?.let { found = it } }

    // Periksa tiap 1,5 detik apakah sudah login dan nama akunnya terbaca.
    LaunchedEffect(web) {
        val w = web ?: return@LaunchedEffect
        while (true) {
            delay(1500)
            val host = android.net.Uri.parse(w.url ?: "").host.orEmpty()
            if (host != domainOf(p) && !host.endsWith("." + domainOf(p))) continue
            if (p == ChatPlatform.TWITCH) {
                CookieManager.getInstance().getCookie("https://www.twitch.tv")?.split(';')
                    ?.map { it.trim() }?.firstOrNull { it.startsWith("login=") }?.let { accept(it.substringAfter('=')) }
            } else usernameScript(p)?.let { js -> w.evaluateJavascript(js) { r -> accept(r.trim('"')) } }
        }
    }

    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler { val w = web; if (w?.canGoBack() == true) w.goBack() else onClose() }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Login $name", "Log in to $name"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    // Sebagian halaman login hanya tampil dalam salah satu mode.
                    TextButton({
                        web?.let { w ->
                            desktop = !desktop; problem = null
                            w.settings.userAgentString = chromeUa(mobileUa, desktop)
                            w.loadUrl(if (desktop) start.replace("//m.facebook", "//www.facebook") else start)
                        }
                    }) { Text(if (desktop) tr("MODE HP", "MOBILE") else "DESKTOP") }
                    TextButton({ problem = null; web?.reload() }) { Text(tr("MUAT ULANG", "RELOAD")) }
                    TextButton(onClose) { Text(tr("SELESAI", "DONE")) }
                }
                found?.let { u ->
                    Button({ onUsername(u); onClose() }, Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        Text(tr("PAKAI AKUN @$u", "USE ACCOUNT @$u"))
                    }
                }
                if (p == ChatPlatform.FACEBOOK) Text(tr("Setelah login, tekan SELESAI lalu isi link video live.",
                    "After logging in, tap DONE and enter the live video link."),
                    Modifier.padding(horizontal = 12.dp), color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                if (progress < 100) LinearProgressIndicator(Modifier.fillMaxWidth())
                problem?.let { Text(it, Modifier.padding(12.dp), color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall) }
                AndroidView(
                    factory = { c ->
                        WebView(c).apply {
                            // Tanpa ukuran penuh yang eksplisit, halaman login bisa tampil putih kosong.
                            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.databaseEnabled = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(v: WebView, newProgress: Int) { progress = newProgress }
                            }
                            mobileUa = settings.userAgentString
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.userAgentString = chromeUa(settings.userAgentString, false)
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                                    if (!r.isForMainFrame) return false
                                    if (r.url.host?.lowercase() == "accounts.google.com") {
                                        Toast.makeText(ctx, tr("Login Google tidak didukung. Pakai nomor HP, email, atau username.",
                                            "Google login is not supported. Use phone, email, or username."), Toast.LENGTH_LONG).show()
                                        return true
                                    }
                                    return !isAllowedChatUrl(r.url.toString())
                                }
                                override fun onPageFinished(v: WebView, url: String) { CookieManager.getInstance().flush() }
                                override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                                    if (r.isForMainFrame) problem = tr("Halaman gagal dimuat: ", "Page failed to load: ") + e.description
                                }
                                override fun onReceivedHttpError(v: WebView, r: WebResourceRequest, e: WebResourceResponse) {
                                    if (r.isForMainFrame) problem = tr("Platform menolak halaman ini (kode ${e.statusCode}).",
                                        "The platform rejected this page (code ${e.statusCode}).")
                                }
                            }
                            loadUrl(start)
                            web = this
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    onRelease = { CookieManager.getInstance().flush(); it.stopLoading(); it.destroy() }
                )
            }
        }
    }
}
