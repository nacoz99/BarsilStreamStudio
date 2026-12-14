package id.barsil.streamstudio.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import id.barsil.streamstudio.data.*

/** Menyusun layer scene (gambar, teks, widget URL) sebagai View biasa. Dipakai overlay sesi dan Frame. */
class OverlayLayers(private val ctx: Context, private val box: FrameLayout) {
    private var layers = emptyList<Pair<Source, View>>()
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private val feeds = mutableListOf<kotlinx.coroutines.Job>()

    init {
        // Ikut berubah saat ukuran berubah, misalnya HP diputar ke lanskap.
        box.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) box.post { place() }
        }
    }

    fun set(sources: List<Source>) {
        clear()
        // Tiap layer dibungkus kotak seukuran bagian yang terlihat; isinya digeser keluar untuk crop.
        layers = sources.mapNotNull { s -> runCatching { view(s) }.getOrNull()?.let { v ->
            s to FrameLayout(ctx).apply { addView(v, FrameLayout.LayoutParams(1, 1, Gravity.TOP or Gravity.LEFT)) } } }
        layers.forEach { (s, v) -> v.alpha = s.opacity; box.addView(v, FrameLayout.LayoutParams(1, 1, Gravity.TOP or Gravity.LEFT)) }
        place()
    }

    private fun view(s: Source): View? = when (s.type) {
        SourceType.IMAGE, SourceType.LOGO, SourceType.OVERLAY -> if (s.uri.isEmpty()) null else
            ctx.contentResolver.openInputStream(Uri.parse(s.uri))?.use { BitmapFactory.decodeStream(it) }
                ?.let { bmp -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_XY; setImageBitmap(bmp) } }
        SourceType.TEXT -> if (s.text.isBlank()) null else TextView(ctx).apply {
            text = s.text; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setAutoSizeTextTypeUniformWithConfiguration(8, 200, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        SourceType.BROWSER -> normalizeWidgetUrl(s.uri)?.let { web(s, it) }
        else -> null   // kamera, layar, dan video tidak ditempel
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun web(s: Source, url: String): View {
        val w = WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mediaPlaybackRequiresUserGesture = s.muted
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            setBackgroundColor(Color.TRANSPARENT)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: android.webkit.WebResourceRequest) =
                    r.url.scheme != "https"
            }
            pivotX = 0f; pivotY = 0f
            if (ElementFeed.isAsset(url)) ElementFeed.start(this, ctx, url, demo = false, scope = scope)?.let { feeds += it }
            else loadUrl(url)
        }
        return w
    }

    /** Menaruh tiap layer sesuai posisi dan ukurannya di kanvas. */
    private fun place() {
        val sw = box.width; val sh = box.height
        if (sw == 0 || sh == 0) return
        layers.forEach { (s, v) ->
            val w = (s.w * sw).toInt().coerceAtLeast(1); val h = (s.h * sh).toInt().coerceAtLeast(1)
            v.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = (s.x * sw).toInt(); topMargin = (s.y * sh).toInt() }
            val child = (v as FrameLayout).getChildAt(0) ?: return@forEach
            val fw = (s.fullW * sw).toInt().coerceAtLeast(1); val fh = (s.fullH * sh).toInt().coerceAtLeast(1)
            child.translationX = -s.cropL * fw; child.translationY = -s.cropT * fh
            if (child is WebView) {
                val (pw, ph) = widgetPageSize(s, sh > sw)
                child.layoutParams = FrameLayout.LayoutParams(pw, ph, Gravity.TOP or Gravity.LEFT)
                child.scaleX = fw.toFloat() / pw; child.scaleY = fh.toFloat() / ph
            } else child.layoutParams = FrameLayout.LayoutParams(fw, fh, Gravity.TOP or Gravity.LEFT)
        }
    }

    fun clear() {
        feeds.forEach { it.cancel() }; feeds.clear()
        layers.forEach { (_, v) -> ((v as? FrameLayout)?.getChildAt(0) as? WebView)?.let { (v as FrameLayout).removeAllViews(); it.destroy() } }
        layers = emptyList()
        box.removeAllViews()
    }
}
