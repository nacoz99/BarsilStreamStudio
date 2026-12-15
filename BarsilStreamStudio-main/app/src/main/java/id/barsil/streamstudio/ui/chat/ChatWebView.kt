package id.barsil.streamstudio.ui.chat

import id.barsil.streamstudio.data.tr
import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import id.barsil.streamstudio.data.isAllowedChatUrl

private const val DESKTOP_UA_TAIL = "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/%s Safari/537.36"

/** User agent mirip Chrome biasa. WebView bawaan memuat "; wv" dan "Version/4.0" yang membuat TikTok/Facebook memberi halaman kosong. */
internal fun chromeUa(webviewUa: String, desktop: Boolean): String {
    val ver = Regex("Chrome/([\\d.]+)").find(webviewUa)?.groupValues?.get(1) ?: "124.0.0.0"
    return if (desktop) "Mozilla/5.0 (X11; Linux x86_64) " + DESKTOP_UA_TAIL.format(ver)
    else webviewUa.replace("; wv", "").replace(Regex("Version/\\d+\\.\\d+ "), "")
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
internal fun ChatWebView(url: String, reloadTick: Int, desktop: Boolean, nested: Boolean = false) {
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
                        // Di dalam layar yang bisa digulir (Studio), sentuhan di chat hanya menggulir chat.
                        if (nested) setOnTouchListener { v, _ -> v.parent?.requestDisallowInterceptTouchEvent(true); false }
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
                                    Toast.makeText(ctx, tr("Login Google tidak didukung di dalam aplikasi. Pakai login nomor HP, email, atau username.", "Google login is not supported inside the app. Use phone number, email, or username login."), Toast.LENGTH_LONG).show()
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
