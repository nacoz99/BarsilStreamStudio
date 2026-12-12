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
import android.widget.LinearLayout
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
        val title = label("Chat TikTok", 12f, 0xFF22D3EE.toInt()).apply { setTypeface(typeface, Typeface.BOLD) }
        val min = label("—", 16f, Color.WHITE).apply { setPadding(dp(12), 0, dp(12), 0) }
        val close = label("✕", 16f, Color.WHITE).apply { setPadding(dp(8), 0, dp(4), 0) }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            addView(min); addView(close)
        }
        val status = label("", 10f, 0xFFB0B8C8.toInt()).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(8))
            background = GradientDrawable().apply { setColor(0xCC0B0F19.toInt()); cornerRadius = dp(12).toFloat() }
            addView(header); addView(status); addView(list)
        }

        val lp = WindowManager.LayoutParams(
            dp(220), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(12); y = dp(90) }

        // Geser jendela dengan menyeret bagian mana saja selain tombol.
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        box.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = startX + (e.rawX - downX).toInt(); lp.y = startY + (e.rawY - downY).toInt()
                    wm.updateViewLayout(box, lp)
                }
            }
            true
        }
        var small = false
        min.setOnClickListener {
            small = !small
            status.visibility = if (small) View.GONE else View.VISIBLE
            list.visibility = status.visibility
            title.text = if (small) "Chat" else "Chat TikTok"
            min.text = if (small) "+" else "—"
            lp.width = dp(if (small) 120 else 220)
            wm.updateViewLayout(box, lp)
        }
        close.setOnClickListener { stopSelf() }

        wm.addView(box, lp)
        root = box

        scope.launch { TikTokChatHub.status.collect { status.text = it } }
        scope.launch {
            TikTokChatHub.lines.collect { all ->
                list.removeAllViews()
                all.takeLast(5).forEach { l ->
                    val t = SpannableStringBuilder(l.user).apply {
                        setSpan(ForegroundColorSpan(0xFF22D3EE.toInt()), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        append("  ").append(l.text)
                    }
                    list.addView(label("", 12f, Color.WHITE).apply {
                        text = t; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                    })
                }
            }
        }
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
            if (s == StreamStatus.OFFLINE || s == StreamStatus.ERROR) TikTokChatHub.stop()
        }
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CH, "Chat melayang", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0,
            Intent(this, ChatOverlayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH).setContentTitle("Chat melayang aktif")
            .setSmallIcon(android.R.drawable.ic_dialog_email).setOngoing(true)
            .addAction(0, "Tutup", stop).build()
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
