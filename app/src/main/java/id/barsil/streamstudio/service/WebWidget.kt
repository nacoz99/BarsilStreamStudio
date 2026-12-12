package id.barsil.streamstudio.service

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.*

/**
 * Sumber "browser" seperti di OBS: halaman overlay (alert donasi, mediashare, target, running text)
 * dimuat di WebView tersembunyi, lalu gambarnya dikirim ke [onFrame] hanya saat berubah.
 * Latar halaman tetap transparan. Video di dalam halaman tidak ikut tergambar.
 * Semua fungsi harus dipanggil dari thread utama.
 */
class WebWidget(context: Context, private val url: String, private val pxW: Int, private val pxH: Int) {
    /** Bitmap yang diterima menjadi milik penerima (filter GL akan me-recycle-nya). */
    var onFrame: ((Bitmap) -> Unit)? = null
        set(value) { field = value; last?.let { value?.invoke(it.copy(Bitmap.Config.ARGB_8888, false)) } }

    private var last: Bitmap? = null
    private val work = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(work)
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var window: Presentation? = null
    private var web: WebView? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    init {
        // WebView ditempel ke layar virtual supaya animasi halaman tetap berjalan walau aplikasi di latar belakang.
        runCatching {
            val r = ImageReader.newInstance(pxW, pxH, PixelFormat.RGBA_8888, 2)
            reader = r
            r.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(Looper.getMainLooper()))
            val vd = context.getSystemService(DisplayManager::class.java).createVirtualDisplay(
                "barsil-widget", pxW, pxH, 160, r.surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION)!!
            display = vd
            val p = Presentation(context, vd.display)
            val w = create(p.context)
            web = w
            p.setContentView(w, ViewGroup.LayoutParams(pxW, pxH))
            p.show()
            window = p
        }
        if (window == null) {
            // Cadangan bila perangkat menolak layar virtual: WebView tanpa jendela.
            web?.destroy()
            val cfg = Configuration(context.resources.configuration).apply { densityDpi = 160 }
            web = create(context.createConfigurationContext(cfg))
        }
        web?.loadUrl(url)
        scope.launch { while (isActive) { capture(); delay(100) } }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(c: Context) = WebView(c).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mediaPlaybackRequiresUserGesture = false   // supaya suara alert bisa bunyi
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        setBackgroundColor(Color.TRANSPARENT)
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)        // agar bisa digambar ke bitmap
        webViewClient = object : WebViewClient() {
            // Widget hanya boleh berpindah ke halaman https; skema lain diabaikan.
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.scheme != "https"
        }
        measure(View.MeasureSpec.makeMeasureSpec(pxW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(pxH, View.MeasureSpec.EXACTLY))
        layout(0, 0, pxW, pxH)
    }

    private fun capture() {
        val w = web ?: return
        work.eraseColor(Color.TRANSPARENT)
        runCatching { w.draw(canvas) }.onFailure { return }
        if (last?.let { work.sameAs(it) } == true) return
        last?.recycle()
        last = work.copy(Bitmap.Config.ARGB_8888, false)
        onFrame?.invoke(work.copy(Bitmap.Config.ARGB_8888, false))
    }

    fun destroy() {
        scope.cancel()
        onFrame = null
        runCatching { window?.dismiss() }
        web?.destroy(); web = null
        display?.release(); display = null
        reader?.close(); reader = null
        last?.recycle(); last = null
        work.recycle()
    }
}
