package id.barsil.streamstudio.service

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.view.Surface
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Mode video: halaman digambar GPU langsung ke tekstur siaran, jadi video di dalamnya bergerak.
 * Latar halaman hitam; hitam pekat dibuat tembus pandang oleh shader.
 */
class SmoothWidget(
    private val context: Context, private val url: String,
    private val pageW: Int, private val pageH: Int, private val sound: Boolean
) {
    private var display: VirtualDisplay? = null
    private var surface: Surface? = null
    private var window: Presentation? = null
    private var web: WebView? = null

    /** Dipanggil setiap kali filter siaran dibuat ulang (mis. ganti scene); halaman tidak dimuat ulang. */
    fun attach(st: SurfaceTexture) {
        runCatching {
            st.setDefaultBufferSize(pageW, pageH)
            val next = Surface(st)
            val d = display
            if (d == null) create(next) else d.surface = next
            surface?.release()
            surface = next
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(target: Surface) {
        val vd = context.getSystemService(DisplayManager::class.java).createVirtualDisplay(
            "barsil-video-widget", pageW, pageH, 160, target,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION)!!
        display = vd
        val p = Presentation(context, vd.display)
        val w = WebView(p.context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mediaPlaybackRequiresUserGesture = !sound
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            setBackgroundColor(Color.BLACK)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.scheme != "https"
            }
        }
        web = w
        p.window?.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        p.setContentView(w, ViewGroup.LayoutParams(pageW, pageH))
        p.show()
        window = p
        w.loadUrl(url)
    }

    fun destroy() {
        runCatching { window?.dismiss() }
        web?.destroy(); web = null
        display?.release(); display = null
        surface?.release(); surface = null
    }
}
