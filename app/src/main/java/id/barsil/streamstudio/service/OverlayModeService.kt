package id.barsil.streamstudio.service

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/**
 * Mode tanpa stream key: layer scene aktif (gambar, teks, alert, mediashare) ditempel di atas layar HP,
 * sehingga ikut tersiar oleh mode "Game seluler" milik TikTok.
 * Semuanya dalam SATU jendela: beberapa jendela yang bertumpuk akan membuat Android memblokir sentuhan ke game.
 */
class OverlayModeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var root: FrameLayout? = null
    private var layers = emptyList<Pair<Source, View>>()

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { stopSelf(); return START_NOT_STICKY }
        ServiceCompat.startForeground(this, 3, notification(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (root == null) runCatching { show() }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    private fun show() {
        val box = FrameLayout(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT)
        // Android 12+ hanya meneruskan sentuhan ke game bila jendela maksimal 80% pekat.
        lp.alpha = 0.8f
        if (Build.VERSION.SDK_INT >= 28)
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        getSystemService(WindowManager::class.java).addView(box, lp)
        root = box
        _running.value = true
        // Ikut berubah saat HP diputar ke lanskap.
        box.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) box.post { place() }
        }
        val repo = SceneRepository(applicationContext)
        scope.launch {
            repo.state.map { s -> s.scenes.first { it.id == s.activeId }.sources.filter { it.visible } }
                .distinctUntilChanged().collect { build(it) }
        }
    }

    private fun build(sources: List<Source>) {
        val box = root ?: return
        clear()
        layers = sources.mapNotNull { s -> runCatching { view(s) }.getOrNull()?.let { s to it } }
        layers.forEach { (s, v) -> v.alpha = s.opacity; box.addView(v, FrameLayout.LayoutParams(1, 1, Gravity.TOP or Gravity.LEFT)) }
        place()
    }

    private fun view(s: Source): View? = when (s.type) {
        SourceType.IMAGE, SourceType.LOGO, SourceType.OVERLAY -> if (s.uri.isEmpty()) null else
            contentResolver.openInputStream(Uri.parse(s.uri))?.use { BitmapFactory.decodeStream(it) }
                ?.let { bmp -> ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY; setImageBitmap(bmp) } }
        SourceType.TEXT -> if (s.text.isBlank()) null else TextView(this).apply {
            text = s.text; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setAutoSizeTextTypeUniformWithConfiguration(8, 200, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        SourceType.BROWSER -> normalizeWidgetUrl(s.uri)?.let { web(s, it) }
        else -> null   // kamera, layar, dan video tidak ditempel
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun web(s: Source, url: String): View {
        val w = WebView(this).apply {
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
            loadUrl(url)
        }
        return FrameLayout(this).apply { addView(w, FrameLayout.LayoutParams(1, 1, Gravity.TOP or Gravity.LEFT)) }
    }

    /** Menaruh tiap layer sesuai posisi dan ukurannya di kanvas. */
    private fun place() {
        val box = root ?: return
        val sw = box.width; val sh = box.height
        if (sw == 0 || sh == 0) return
        layers.forEach { (s, v) ->
            val w = (s.w * sw).toInt().coerceAtLeast(1); val h = (s.h * sh).toInt().coerceAtLeast(1)
            v.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = (s.x * sw).toInt(); topMargin = (s.y * sh).toInt() }
            val web = (v as? FrameLayout)?.getChildAt(0) as? WebView ?: return@forEach
            val (pw, ph) = widgetPageSize(s, sh > sw)
            web.layoutParams = FrameLayout.LayoutParams(pw, ph, Gravity.TOP or Gravity.LEFT)
            web.scaleX = w.toFloat() / pw; web.scaleY = h.toFloat() / ph
        }
    }

    private fun clear() {
        layers.forEach { (_, v) -> ((v as? FrameLayout)?.getChildAt(0) as? WebView)?.let { (v as FrameLayout).removeAllViews(); it.destroy() } }
        layers = emptyList()
        root?.removeAllViews()
    }

    override fun onDestroy() {
        scope.cancel()
        clear()
        root?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        root = null
        _running.value = false
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("overlay_mode", "Overlay game", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 3,
            Intent(this, OverlayModeService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "overlay_mode").setContentTitle("Overlay game aktif")
            .setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true).addAction(0, "Matikan", stop).build()
    }

    companion object {
        private const val STOP = "id.barsil.streamstudio.OVERLAY_MODE_STOP"
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running
        fun start(c: Context) { c.startForegroundService(Intent(c, OverlayModeService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, OverlayModeService::class.java)) }
    }
}
