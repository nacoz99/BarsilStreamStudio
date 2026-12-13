package id.barsil.streamstudio.service

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import id.barsil.streamstudio.data.SoundboardRepository
import id.barsil.streamstudio.data.tr
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.abs

/**
 * Soundboard melayang di atas aplikasi lain: bisa digeser, diubah ukurannya, dan diperkecil jadi tombol bulat.
 * Suaranya diputar oleh aplikasi ini, jadi tetap ikut tersiar lewat jalur Alert & Soundboard.
 */
class SoundboardOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var root: View? = null
    private var padsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, 5, notification(), type)
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (root == null) { show(); _running.value = true }
        return START_NOT_STICKY
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color)
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    @SuppressLint("ClickableViewAccessibility")
    private fun show() {
        val wm = getSystemService(WindowManager::class.java)
        val ui = getSharedPreferences("soundboard_overlay", Context.MODE_PRIVATE)
        val repo = SoundboardRepository(applicationContext)
        val scr = resources.displayMetrics
        val minW = dp(130); val minH = dp(140)
        var width = ui.getInt("w", dp(250)).coerceIn(minW, scr.widthPixels)
        var height = ui.getInt("h", dp(260)).coerceIn(minH, scr.heightPixels)

        val lp = WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ui.getInt("x", dp(12)).coerceIn(0, maxOf(0, scr.widthPixels - minW))
            y = ui.getInt("y", dp(120)).coerceIn(0, maxOf(0, scr.heightPixels - minH))
        }

        val cyan = 0xFF22D3EE.toInt()
        val title = label("Soundboard", 13f, cyan).apply { setTypeface(typeface, Typeface.BOLD); maxLines = 1 }
        fun headerButton(text: String) = label(text, 16f).apply { gravity = Gravity.CENTER; minWidth = dp(34); minHeight = dp(32) }
        val stopAll = headerButton("■")
        val minimize = headerButton("—")
        val close = headerButton("✕")
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            addView(stopAll); addView(minimize); addView(close)
        }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(grid) }
        val handle = label("◢", 18f, cyan).apply { gravity = Gravity.END or Gravity.BOTTOM }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(2))
            background = rounded(0xE60B0F19.toInt(), 14).apply { setStroke(dp(1), 0x6622D3EE) }
            addView(header)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(handle, LinearLayout.LayoutParams(-1, dp(28)))
        }
        val bubble = label("🎵", 22f).apply {
            gravity = Gravity.CENTER
            background = rounded(0xE60B0F19.toInt(), 26).apply { setStroke(dp(1), cyan) }
            visibility = View.GONE
        }
        val box = FrameLayout(this).apply {
            addView(panel, FrameLayout.LayoutParams(-1, -1))
            addView(bubble, FrameLayout.LayoutParams(dp(52), dp(52)))
        }

        // ---- tombol suara; jumlah kolom mengikuti lebar jendela ----
        val colors = intArrayOf(0x3B82F6, 0x10B981, 0xF59E0B, 0x8B5CF6, 0xEF4444, 0x14B8A6)
        val backgrounds = mutableMapOf<String, Pair<GradientDrawable, Int>>()
        var columns = 0
        fun paint() {
            val playing = SoundboardPlayer.playing.value
            backgrounds.forEach { (id, pair) ->
                pair.first.setColor((if (id in playing) 0xFF000000.toInt() else 0x66000000) or pair.second)
            }
            stopAll.visibility = if (playing.isEmpty()) View.INVISIBLE else View.VISIBLE
        }
        fun columnsFor(w: Int) = ((w - dp(16)) / dp(78)).coerceIn(1, 6)
        fun buildGrid() {
            columns = columnsFor(width)
            grid.removeAllViews(); backgrounds.clear()
            val pads = repo.load()
            if (pads.isEmpty()) grid.addView(label(tr("Belum ada suara. Tambahkan lewat layar Studio.", "No sounds yet. Add them from the Studio screen."), 12f, 0xFFB0B8C8.toInt()))
            pads.chunked(columns).forEachIndexed { r, items ->
                val row = LinearLayout(this)
                for (c in 0 until columns) {
                    val pad = items.getOrNull(c)
                    val cell: View = if (pad == null) View(this) else label(pad.name, 11f).apply {
                        gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                        setTypeface(typeface, Typeface.BOLD); setPadding(dp(4), dp(2), dp(4), dp(2))
                        val bg = rounded(0, 10)
                        backgrounds[pad.id] = bg to colors[(r * columns + c) % colors.size]
                        background = bg
                        setOnClickListener { SoundboardPlayer.toggle(repo.fileOf(pad), pad.id, pad.volume) }
                    }
                    row.addView(cell, LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
                }
                grid.addView(row)
            }
            paint()
        }

        fun save() = ui.edit().putInt("x", lp.x).putInt("y", lp.y).putInt("w", width).putInt("h", height).apply()
        fun refresh() { if (root != null) wm.updateViewLayout(box, lp) }
        fun setSmall(small: Boolean) {
            panel.visibility = if (small) View.GONE else View.VISIBLE
            bubble.visibility = if (small) View.VISIBLE else View.GONE
            lp.width = if (small) dp(52) else width
            lp.height = if (small) dp(52) else height
            // Saat dibuka lagi, jendela tidak boleh keluar dari layar.
            if (!small) {
                lp.x = lp.x.coerceIn(0, maxOf(0, scr.widthPixels - width))
                lp.y = lp.y.coerceIn(0, maxOf(0, scr.heightPixels - height))
                buildGrid()
            }
            refresh()
        }

        // Geser jendela lewat judul; tombol bulat juga bisa digeser, dan diketuk untuk membuka.
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        fun draggable(view: View, onTap: () -> Unit) {
            var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
            view.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = e.rawX - downX; val dy = e.rawY - downY
                        if (abs(dx) > slop || abs(dy) > slop) moved = true
                        if (moved) {
                            lp.x = (startX + dx.toInt()).coerceIn(0, maxOf(0, scr.widthPixels - lp.width))
                            lp.y = (startY + dy.toInt()).coerceIn(0, maxOf(0, scr.heightPixels - lp.height))
                            refresh()
                        }
                    }
                    MotionEvent.ACTION_UP -> if (moved) save() else onTap()
                }
                true
            }
        }
        draggable(header) {}
        draggable(bubble) { setSmall(false) }

        // Tarik sudut kanan bawah untuk mengubah ukuran.
        var downX = 0f; var downY = 0f; var startW = 0; var startH = 0
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startW = width; startH = height }
                MotionEvent.ACTION_MOVE -> {
                    width = (startW + (e.rawX - downX).toInt()).coerceIn(minW, scr.widthPixels)
                    height = (startH + (e.rawY - downY).toInt()).coerceIn(minH, scr.heightPixels)
                    lp.width = width; lp.height = height
                    if (columnsFor(width) != columns) buildGrid()
                    refresh()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> save()
            }
            true
        }

        stopAll.setOnClickListener { SoundboardPlayer.stopAll() }
        minimize.setOnClickListener { setSmall(true) }
        close.setOnClickListener { stopSelf() }

        buildGrid()
        wm.addView(box, lp)
        root = box

        // Daftar suara ikut berubah bila diedit di layar Studio.
        padsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == "pads") buildGrid() }
        getSharedPreferences("soundboard", Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(padsListener)
        scope.launch { SoundboardPlayer.playing.collect { paint() } }
    }

    override fun onDestroy() {
        scope.cancel()
        padsListener?.let { getSharedPreferences("soundboard", Context.MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(it) }
        root?.let { getSystemService(WindowManager::class.java).removeView(it) }
        root = null
        _running.value = false
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CH, tr("Soundboard melayang", "Floating soundboard"), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0,
            Intent(this, SoundboardOverlayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH).setContentTitle(tr("Soundboard melayang aktif", "Floating soundboard is on"))
            .setSmallIcon(android.R.drawable.ic_media_play).setOngoing(true)
            .addAction(0, tr("Tutup", "Close"), stop).build()
    }

    companion object {
        private const val ACTION_STOP = "id.barsil.streamstudio.SOUNDBOARD_STOP"
        private const val CH = "soundboard_overlay"
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running
        fun start(c: Context) { c.startForegroundService(Intent(c, SoundboardOverlayService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, SoundboardOverlayService::class.java)) }
    }
}
