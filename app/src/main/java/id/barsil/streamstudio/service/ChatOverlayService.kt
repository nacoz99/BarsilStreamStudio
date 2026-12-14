package id.barsil.streamstudio.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.graphics.Outline
import android.view.ViewOutlineProvider
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import id.barsil.streamstudio.BuildConfig
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Jendela chat TikTok kecil yang melayang di atas aplikasi lain. */
class ChatOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var root: View? = null
    private var started = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, 2, notification(), type)
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (!started) {
            started = true
            TikTokChatHub.overlayOn = true
            _running.value = true
            show()
            keepConnected()
        }
        return START_NOT_STICKY
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float, color: Int) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color)
    }

    private fun show() {
        val wm = getSystemService(WindowManager::class.java)
        val prefs = getSharedPreferences("chat_overlay", Context.MODE_PRIVATE)
        val scr = resources.displayMetrics
        val title = label(tr("Chat TikTok", "TikTok Chat"), 12f, 0xFF22D3EE.toInt()).apply { setTypeface(typeface, Typeface.BOLD) }
        val viewerTv = label("👁 —", 12f, 0xFF22D3EE.toInt()).apply { setTypeface(typeface, Typeface.BOLD); setPadding(dp(6), 0, 0, 0) }
        val min = label("—", 16f, Color.WHITE).apply { setPadding(dp(12), 0, dp(12), 0) }
        val close = label("✕", 16f, Color.WHITE).apply { setPadding(dp(8), 0, dp(4), 0) }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            addView(viewerTv); addView(min); addView(close)
        }
        val status = label("", 10f, 0xFFB0B8C8.toInt()).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(list) }
        // Lebar area tepi untuk mengubah ukuran. Sisi atas tipis supaya tombol — dan ✕ tetap bisa diketuk.
        val edgeX = dp(14); val edgeTop = dp(8); val edgeBot = dp(22)
        var edgeDown = false
        fun inEdge(v: View, e: MotionEvent) = e.x < edgeX || e.x > v.width - edgeX || e.y < edgeTop || e.y > v.height - edgeBot
        val box = object : LinearLayout(this) {
            // Sentuhan di tepi tidak boleh ditelan daftar chat yang bisa digulir.
            override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) edgeDown = inEdge(this, e)
                return edgeDown
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply {
                setColor(0xCC0B0F19.toInt()); cornerRadius = dp(12).toFloat(); setStroke(dp(1), 0x6622D3EE)
            }
            addView(header); addView(status); addView(scroll, LinearLayout.LayoutParams(-1, -2))
        }

        val minW = dp(150); val minH = dp(100)
        val lp = WindowManager.LayoutParams(
            prefs.getInt("w", dp(220)).coerceIn(minW, scr.widthPixels),
            prefs.getInt("h", WindowManager.LayoutParams.WRAP_CONTENT).let { if (it > 0) it.coerceIn(minH, scr.heightPixels) else it },
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = prefs.getInt("x", dp(12)); y = prefs.getInt("y", dp(90)) }

        var lines: List<TtLine> = emptyList()
        fun render() {
            val tall = lp.height > 0
            list.removeAllViews()
            lines.takeLast(if (tall) 60 else 5).forEach { l ->
                val t = SpannableStringBuilder(l.user).apply {
                    setSpan(ForegroundColorSpan(0xFF22D3EE.toInt()), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    append("  ").append(l.text)
                }
                val hue = ((l.user.hashCode() and 0x7fffffff) % 360).toFloat()
                val photo = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageDrawable(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.75f))) })
                    clipToOutline = true
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(v: View, o: Outline) { o.setOval(0, 0, v.width, v.height) }
                    }
                }
                if (l.avatar.isNotBlank()) AvatarCache.load(l.avatar) { b -> photo.setImageBitmap(b) }
                val msg = label("", 12f, Color.WHITE).apply {
                    text = t; maxLines = if (tall) 4 else 2; ellipsize = TextUtils.TruncateAt.END
                }
                list.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(photo, LinearLayout.LayoutParams(dp(20), dp(20)).apply { setMargins(0, dp(1), dp(6), 0) })
                    addView(msg, LinearLayout.LayoutParams(0, -2, 1f))
                })
            }
            if (tall) scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
        // Tinggi tetap: daftar chat mengisi sisa ruang. Tinggi otomatis: ikut isi.
        fun applyHeightMode() {
            val sl = scroll.layoutParams as LinearLayout.LayoutParams
            if (lp.height > 0) { sl.height = 0; sl.weight = 1f } else { sl.height = -2; sl.weight = 0f }
            scroll.layoutParams = sl
            render()
        }
        applyHeightMode()

        // Seret bagian dalam/judul = geser jendela. Seret tepi atau sudut = ubah ukuran.
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var startW = 0; var startH = 0
        var mode = 0   // bit 1 kiri, 2 kanan, 4 atas, 8 bawah; 0 = geser
        box.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; startW = v.width; startH = v.height
                    mode = 0
                    if (e.x < edgeX) mode = mode or 1
                    if (e.x > v.width - edgeX) mode = mode or 2
                    if (e.y < edgeTop) mode = mode or 4
                    if (e.y > v.height - edgeBot) mode = mode or 8
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - downX).toInt(); val dy = (e.rawY - downY).toInt()
                    if (mode == 0) { lp.x = startX + dx; lp.y = startY + dy }
                    else {
                        var w = startW; var h = startH
                        if (mode and 2 != 0) w = startW + dx
                        if (mode and 1 != 0) w = startW - dx
                        if (mode and 8 != 0) h = startH + dy
                        if (mode and 4 != 0) h = startH - dy
                        w = w.coerceIn(minW, scr.widthPixels); h = h.coerceIn(minH, scr.heightPixels)
                        if (mode and 1 != 0) lp.x = startX + (startW - w)   // tepi kiri: sisi kanan tetap
                        if (mode and 4 != 0) lp.y = startY + (startH - h)   // tepi atas: sisi bawah tetap
                        val wasWrap = lp.height <= 0
                        lp.width = w
                        if (mode and (4 or 8) != 0) lp.height = h
                        if (wasWrap && lp.height > 0) applyHeightMode()
                    }
                    wm.updateViewLayout(box, lp)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    edgeDown = false
                    prefs.edit().putInt("w", lp.width).putInt("h", lp.height).putInt("x", lp.x).putInt("y", lp.y).apply()
                }
            }
            true
        }
        var small = false
        var bigW = lp.width; var bigH = lp.height
        min.setOnClickListener {
            small = !small
            if (small) { bigW = lp.width; bigH = lp.height }
            status.visibility = if (small) View.GONE else View.VISIBLE
            scroll.visibility = status.visibility
            title.text = if (small) "Chat" else tr("Chat TikTok", "TikTok Chat")
            min.text = if (small) "+" else "—"
            lp.width = if (small) dp(170) else bigW
            lp.height = if (small) WindowManager.LayoutParams.WRAP_CONTENT else bigH
            applyHeightMode()
            wm.updateViewLayout(box, lp)
        }
        close.setOnClickListener { stopSelf() }

        wm.addView(box, lp)
        root = box

        scope.launch { TikTokChatHub.status.collect { status.text = it } }
        scope.launch { TikTokChatHub.viewers.collect { n -> viewerTv.text = "👁 " + (n?.let { "%,d".format(it) } ?: "—") } }
        scope.launch { TikTokChatHub.lines.collect { all -> lines = all; render() } }
    }

    private fun keepConnected() {
        scope.launch {
            ChatRepository(applicationContext).state
                .map { c -> c.sources.firstOrNull { it.platform == ChatPlatform.TIKTOK && it.enabled }?.ref }
                .distinctUntilChanged()
                .collectLatest { user ->
                    if (user == null) { TikTokChatHub.stop(); return@collectLatest }
                    TikTokChatHub.ensure(user, BuildConfig.EULER_API_KEY)
                    var tries = 0
                    while (tries < 20) {
                        delay(30_000)
                        if (!TikTokChatHub.active) { tries++; TikTokChatHub.ensure(user, BuildConfig.EULER_API_KEY) }
                    }
                }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        root?.let { getSystemService(WindowManager::class.java).removeView(it) }
        root = null
        if (started) {
            TikTokChatHub.overlayOn = false
            _running.value = false
            // Tanpa siaran dan tanpa jendela melayang, koneksi chat tidak perlu dipertahankan.
            val s = StreamStateHolder.state.value.status
            if (s == StreamStatus.OFFLINE || s == StreamStatus.ERROR) TikTokChatHub.release()
        }
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CH, tr("Chat melayang", "Floating chat"), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0,
            Intent(this, ChatOverlayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH).setContentTitle(tr("Chat melayang aktif", "Floating chat is on"))
            .setSmallIcon(android.R.drawable.ic_dialog_email).setOngoing(true)
            .addAction(0, tr("Tutup", "Close"), stop).build()
    }

    companion object {
        private const val ACTION_STOP = "id.barsil.streamstudio.OVERLAY_STOP"
        private const val CH = "chat_overlay"
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running
        fun start(c: Context) { c.startForegroundService(Intent(c, ChatOverlayService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, ChatOverlayService::class.java)) }
    }
}
