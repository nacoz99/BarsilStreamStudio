package id.barsil.streamstudio.service

import id.barsil.streamstudio.data.tr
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
import android.webkit.WebResourceError
import android.webkit.WebResourceResponse
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Keadaan tiap widget saat siaran (nama -> keterangan), ditampilkan di tab Studio untuk mencari masalah. */
object WidgetStatus {
    private val _state = MutableStateFlow<Map<String, String>>(emptyMap())
    val state: StateFlow<Map<String, String>> = _state
    fun set(name: String, info: String) { _state.value = _state.value + (name to info) }
    fun remove(name: String) { _state.value = _state.value - name }
}

/**
 * Sumber "browser" seperti di OBS: halaman overlay (alert donasi, mediashare, target, running text)
 * dimuat di WebView tersembunyi, lalu gambarnya dikirim ke [onFrame] hanya saat berubah.
 * Latar halaman tetap transparan. Video di dalam halaman tidak ikut tergambar.
 * Semua fungsi harus dipanggil dari thread utama.
 */
class WebWidget(
    context: Context, private val url: String,
    private val pxW: Int, private val pxH: Int,           // ukuran gambar hasil
    private val pageW: Int, private val pageH: Int,       // ukuran halaman; lebih besar = isinya tampak lebih kecil
    private val name: String,
    private val sound: Boolean = true,
    private val tracked: Boolean = true                   // false untuk pratinjau: tidak ditulis ke status siaran
) {
    /**
     * true = tidak digambar ke bitmap (halamannya tetap berjalan, jadi suara alert tidak terputus).
     * Dipakai pratinjau saat tidak ada layar pratinjau yang terlihat: menggambar WebView memakai thread utama.
     */
    @Volatile var paused = false
    // Pratinjau cukup sekitar 11 gambar per detik; siaran tetap sekitar 25.
    private val frameGap = if (tracked) 40L else 90L
    private var page = tr("memuat halaman…", "loading page…")
    private var changes = 0
    private var virtualScreen = true

    /** Bitmap yang diterima menjadi milik penerima (filter GL akan me-recycle-nya). */
    var onFrame: ((Bitmap) -> Unit)? = null
        set(value) { field = value; last?.let { value?.invoke(it.copy(Bitmap.Config.ARGB_8888, false)) } }

    private var last: Bitmap? = null
    private val work = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(work).apply { scale(pxW.toFloat() / pageW, pxH.toFloat() / pageH) }
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var window: Presentation? = null
    private var web: WebView? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val appCtx = context.applicationContext

    init {
        // WebView ditempel ke layar virtual supaya animasi halaman tetap berjalan walau aplikasi di latar belakang.
        runCatching {
            val r = ImageReader.newInstance(pageW, pageH, PixelFormat.RGBA_8888, 2)
            reader = r
            r.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(Looper.getMainLooper()))
            val vd = context.getSystemService(DisplayManager::class.java).createVirtualDisplay(
                "barsil-widget", pageW, pageH, 160, r.surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION)!!
            display = vd
            val p = Presentation(context, vd.display)
            val w = create(p.context)
            web = w
            p.setContentView(w, ViewGroup.LayoutParams(pageW, pageH))
            p.show()
            window = p
        }
        if (window == null) {
            virtualScreen = false
            // Cadangan bila perangkat menolak layar virtual: WebView tanpa jendela.
            web?.destroy()
            val cfg = Configuration(context.resources.configuration).apply { densityDpi = 160 }
            web = create(context.createConfigurationContext(cfg))
        }
        report()
        val w0 = web
        // Elemen bawaan (asset://el/...) dimuat dari dalam aplikasi dan diberi data langsung; pratinjau boleh menampilkan contoh.
        if (w0 != null && ElementFeed.isAsset(url)) {
            if (ElementFeed.start(w0, appCtx, url, demo = !tracked, scope = scope) == null)
                { page = tr("elemen tidak ditemukan", "element not found"); report() }
        } else w0?.loadUrl(url)
        // Selagi gambar bergerak (alert, mediashare) digambar sampai sekitar 25x per detik; saat diam jarang.
        // Jeda tidak pernah lebih pendek dari lama menggambar, supaya thread utama tidak penuh.
        scope.launch {
            var idle = 0
            while (isActive) {
                if (paused) { idle = 25; delay(400); continue }
                val before = changes
                val start = android.os.SystemClock.uptimeMillis()
                capture()
                val cost = android.os.SystemClock.uptimeMillis() - start
                idle = if (changes != before) 0 else idle + 1
                delay(if (idle < 25) maxOf(frameGap - cost, cost, 8L) else maxOf(150L, cost))
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(c: Context) = WebView(c).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        // Alert boleh bunyi sendiri hanya bila suara diizinkan; widget tidak pernah disentuh, jadi selain itu ia senyap.
        settings.mediaPlaybackRequiresUserGesture = !sound
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        setBackgroundColor(Color.TRANSPARENT)
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)        // agar bisa digambar ke bitmap
        webViewClient = object : WebViewClient() {
            // Widget hanya boleh berpindah ke halaman https; skema lain diabaikan.
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.scheme != "https"
            override fun onPageFinished(v: WebView, u: String) {
                if (page.startsWith(tr("memuat", "loading"))) { page = tr("halaman termuat", "page loaded"); report() }
            }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                if (r.isForMainFrame) { page = tr("gagal memuat: ${e.description}", "failed to load: ${e.description}"); report() }
            }
            override fun onReceivedHttpError(v: WebView, r: WebResourceRequest, e: WebResourceResponse) {
                if (r.isForMainFrame) { page = tr("link ditolak server (kode ${e.statusCode})", "link rejected by server (code ${e.statusCode})"); report() }
            }
        }
        measure(View.MeasureSpec.makeMeasureSpec(pageW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(pageH, View.MeasureSpec.EXACTLY))
        layout(0, 0, pageW, pageH)
    }

    // Link tidak pernah dimasukkan ke status karena memuat token rahasia.
    private fun report() {
        if (tracked) WidgetStatus.set(name,
            tr("$page · gambar berubah ${changes}x", "$page · image changed ${changes}x") + if (virtualScreen) "" else tr(" · tanpa layar virtual", " · no virtual display"))
    }

    private fun capture() {
        val w = web ?: return
        work.eraseColor(Color.TRANSPARENT)
        runCatching { w.draw(canvas) }.onFailure { page = tr("gagal digambar: ${it.javaClass.simpleName}", "draw failed: ${it.javaClass.simpleName}"); report(); return }
        if (last?.let { work.sameAs(it) } == true) return
        // Potret pertama biasanya kosong, jadi tidak dihitung sebagai perubahan.
        if (last != null) { changes++; if (changes % 25 == 1) report() }
        last?.recycle()
        last = work.copy(Bitmap.Config.ARGB_8888, false)
        onFrame?.invoke(work.copy(Bitmap.Config.ARGB_8888, false))
    }

    fun destroy() {
        scope.cancel()
        if (tracked) WidgetStatus.remove(name)
        onFrame = null
        runCatching { window?.dismiss() }
        web?.destroy(); web = null
        display?.release(); display = null
        reader?.close(); reader = null
        last?.recycle(); last = null
        work.recycle()
    }
}
