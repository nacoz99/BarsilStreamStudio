package id.barsil.streamstudio.ui.preview

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.MotionEvent
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import id.barsil.streamstudio.data.*

/** WebView asli (video bergerak) yang tidak mengambil sentuhan, supaya kotaknya tetap bisa digeser. */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
private class Holder(c: Context, url: String, private val page: Pair<Int, Int>, sound: Boolean) : FrameLayout(c) {
    val web = WebView(c).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mediaPlaybackRequiresUserGesture = !sound
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        setBackgroundColor(Color.TRANSPARENT)
        webViewClient = WebViewClient()
        pivotX = 0f; pivotY = 0f
        loadUrl(url)
    }
    init { addView(web, LayoutParams(page.first, page.second, Gravity.TOP or Gravity.LEFT)) }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        web.scaleX = w.toFloat() / page.first; web.scaleY = h.toFloat() / page.second
    }
    override fun onInterceptTouchEvent(ev: MotionEvent) = true
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent) = false
}

@Composable
fun SmoothPreview(url: String, src: Source, portrait: Boolean) {
    val page = widgetPageSize(src, portrait)
    key(url, page, src.muted) {
        AndroidView({ Holder(it, url, page, !src.muted) }, Modifier.fillMaxSize(),
            onRelease = { it.web.destroy() })
    }
}
