package id.barsil.streamstudio.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import id.barsil.streamstudio.R
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/**
 * Panel tombol melayang selama siaran, plus gelembung yang menampilkan komentar satu per satu.
 * Keduanya jendela di atas aplikasi lain, jadi ikut terlihat bila yang disiarkan adalah layar HP.
 */
class FloatingPanel(
    private val ctx: Context,
    private val canSwitchCamera: Boolean,
    private val onSwitchCamera: () -> Unit,
    /** Jeda/lanjutkan siaran; mengembalikan true bila sekarang dijeda. */
    private val onTogglePause: () -> Boolean
) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val audioRepo = AudioRepository(ctx.applicationContext)
    private val sceneRepo = SceneRepository(ctx.applicationContext)

    private var comments = prefs.getBoolean("comments", true)
    private var paused = false
    private var collapsed = false
    private var micMuted = false
    private var menu: View? = null
    private var bubble: View? = null

    private val panel = LinearLayout(ctx)
    private val body = LinearLayout(ctx)
    private val dot = View(ctx)

    private val lp = window(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).apply {
        gravity = Gravity.TOP or Gravity.END
        x = prefs.getInt("x", dp(8)); y = prefs.getInt("y", dp(120))
    }

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private fun window(flags: Int) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT)

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), 0x33FFFFFF)
    }

    private fun button(icon: Int, label: String, onClick: () -> Unit) = ImageView(ctx).apply {
        setImageResource(icon); contentDescription = label
        setPadding(dp(8), dp(8), dp(8), dp(8))
        setOnClickListener { closeMenu(); onClick() }
        body.addView(this, LinearLayout.LayoutParams(dp(38), dp(38)).apply { setMargins(0, dp(1), 0, dp(1)) })
    }

    private fun mark(v: ImageView, on: Boolean) {
        v.background = if (on) GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF5B6CFF.toInt()) } else null
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        panel.orientation = LinearLayout.VERTICAL
        panel.gravity = Gravity.CENTER_HORIZONTAL
        panel.setPadding(dp(3), dp(3), dp(3), dp(3))
        panel.background = rounded(0xE60E1016.toInt(), 24)
        body.orientation = LinearLayout.VERTICAL

        // Titik status: merah = live, kuning = menyambung ulang. Seret untuk memindah panel.
        dot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFEF4444.toInt()) }
        val handle = android.widget.FrameLayout(ctx).apply {
            contentDescription = tr("Geser panel", "Move panel")
            addView(dot, android.widget.FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER))
        }
        panel.addView(handle, LinearLayout.LayoutParams(dp(38), dp(30)))
        panel.addView(body)

        button(R.drawable.fp_layers, tr("Ganti scene", "Switch scene")) { sceneMenu() }
        val sound = button(R.drawable.fp_music_note, "Soundboard") {
            if (SoundboardOverlayService.running.value) SoundboardOverlayService.stop(ctx) else SoundboardOverlayService.start(ctx)
        }
        val mic = button(R.drawable.fp_mic, "Mic") {
            scope.launch { val a = audioRepo.settings.first(); audioRepo.save(a.copy(micMuted = !a.micMuted)) }
        }
        val chat = button(R.drawable.fp_forum, tr("Jendela chat", "Chat window")) {
            if (ChatOverlayService.running.value) ChatOverlayService.stop(ctx) else ChatOverlayService.start(ctx)
        }
        lateinit var eye: ImageView
        fun paintEye() {
            eye.setImageResource(if (comments) R.drawable.fp_visibility else R.drawable.fp_visibility_off)
            mark(eye, !comments)
        }
        eye = button(R.drawable.fp_visibility, tr("Komentar bergantian", "Rotating comments")) {
            comments = !comments
            prefs.edit().putBoolean("comments", comments).apply()
            if (!comments) hideBubble()
            paintEye()
        }
        paintEye()
        lateinit var pause: ImageView
        pause = button(R.drawable.fp_pause, tr("Jeda siaran", "Pause stream")) {
            paused = onTogglePause()
            pause.setImageResource(if (paused) R.drawable.fp_play_arrow else R.drawable.fp_pause)
            mark(pause, paused)
        }
        val cam = button(R.drawable.fp_cameraswitch, tr("Ganti kamera", "Switch camera")) { if (canSwitchCamera) onSwitchCamera() }
        cam.alpha = if (canSwitchCamera) 1f else 0.3f

        val fold = ImageView(ctx).apply {
            setImageResource(R.drawable.fp_chevron_right); contentDescription = tr("Ciutkan", "Collapse")
            alpha = 0.6f; setPadding(dp(9), dp(5), dp(9), dp(5))
        }
        panel.addView(fold, LinearLayout.LayoutParams(dp(38), dp(30)))
        fun setCollapsed(c: Boolean) {
            collapsed = c; closeMenu()
            body.visibility = if (c) View.GONE else View.VISIBLE
            fold.visibility = body.visibility
        }
        fold.setOnClickListener { setCollapsed(true) }

        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        closeMenu(); hideBubble()
                        val scr = ctx.resources.displayMetrics
                        // Posisi dihitung dari tepi kanan, jadi geser ke kanan mengurangi x.
                        lp.x = (startX - dx.toInt()).coerceIn(0, maxOf(0, scr.widthPixels - panel.width))
                        lp.y = (startY + dy.toInt()).coerceIn(0, maxOf(0, scr.heightPixels - panel.height))
                        runCatching { wm.updateViewLayout(panel, lp) }
                    }
                }
                MotionEvent.ACTION_UP -> if (moved) prefs.edit().putInt("x", lp.x).putInt("y", lp.y).apply()
                    else if (collapsed) setCollapsed(false)
            }
            true
        }
        if (runCatching { wm.addView(panel, lp) }.isFailure) return

        scope.launch {
            audioRepo.settings.collect {
                micMuted = it.micMuted
                mic.setImageResource(if (micMuted) R.drawable.fp_mic_off else R.drawable.fp_mic)
                mark(mic, micMuted)
            }
        }
        scope.launch { SoundboardOverlayService.running.collect { mark(sound, it) } }
        scope.launch { ChatOverlayService.running.collect { mark(chat, it) } }
        scope.launch {
            StreamStateHolder.state.collect {
                (dot.background as GradientDrawable).setColor(if (it.status == StreamStatus.LIVE) 0xFFEF4444.toInt() else 0xFFF59E0B.toInt())
            }
        }
        rotateComments()
    }

    /** Komentar baru antre lalu tampil satu per satu; saat antrean panjang gantinya dipercepat. */
    private fun rotateComments() {
        val queue = ArrayDeque<TtLine>()
        var seen = TikTokChatHub.lines.value.lastOrNull()?.id ?: -1L
        scope.launch {
            TikTokChatHub.lines.collect { list ->
                list.filter { it.id > seen }.forEach { queue.addLast(it) }
                list.lastOrNull()?.let { seen = maxOf(seen, it.id) }
                while (queue.size > 20) queue.removeFirst()
            }
        }
        scope.launch {
            var idle = 0L
            while (isActive) {
                val next = if (comments) queue.removeFirstOrNull() else null
                if (next != null) {
                    showBubble(next)
                    idle = 0
                    delay(if (queue.size > 5) 1800L else 3500L)
                } else {
                    if (!comments) queue.clear()
                    delay(250)
                    idle += 250
                    if (idle >= 5000) hideBubble()
                }
            }
        }
    }

    private fun showBubble(line: TtLine) {
        hideBubble()
        val scr = ctx.resources.displayMetrics
        val hue = ((line.user.hashCode() and 0x7fffffff) % 360).toFloat()
        val photo = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageDrawable(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.75f))) })
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) { o.setOval(0, 0, v.width, v.height) }
            }
        }
        if (line.avatar.isNotBlank()) AvatarCache.load(line.avatar) { photo.setImageBitmap(it) }
        val textWidth = minOf(dp(220), scr.widthPixels - dp(130))
        val name = TextView(ctx).apply {
            text = line.user; textSize = 11f; setTextColor(0xFF22D3EE.toInt()); setTypeface(typeface, Typeface.BOLD)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = textWidth
        }
        val message = TextView(ctx).apply {
            text = line.text; textSize = 13f; setTextColor(Color.WHITE)
            maxLines = 3; ellipsize = TextUtils.TruncateAt.END; maxWidth = textWidth
        }
        val view = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(12), dp(6))
            background = rounded(0xE60E1016.toInt(), 16)
            addView(photo, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(8) })
            addView(LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; addView(name); addView(message) })
        }
        val blp = window(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE).apply {
            // Di sisi panel yang lebih lapang.
            val panelOnRight = lp.x < scr.widthPixels / 2
            gravity = Gravity.TOP or if (panelOnRight) Gravity.END else Gravity.START
            x = if (panelOnRight) lp.x + dp(50) else scr.widthPixels - lp.x + dp(6)
            y = lp.y
            alpha = 0.8f   // Android 12+: jendela tembus sentuh tidak boleh terlalu pekat
        }
        if (runCatching { wm.addView(view, blp) }.isSuccess) bubble = view
    }

    private fun hideBubble() {
        bubble?.let { runCatching { wm.removeView(it) } }
        bubble = null
    }

    private fun sceneMenu() {
        if (paused) return   // selagi dijeda scene tidak diganti dari panel
        scope.launch {
            val state = sceneRepo.state.first()
            val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            state.scenes.forEach { sc ->
                list.addView(TextView(ctx).apply {
                    text = sc.name; textSize = 14f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    setTextColor(if (sc.id == state.activeId) 0xFF22D3EE.toInt() else Color.WHITE)
                    setPadding(dp(16), dp(10), dp(16), dp(10))
                    setOnClickListener { closeMenu(); scope.launch { sceneRepo.setActive(sc.id) } }
                })
            }
            val view = ScrollView(ctx).apply { background = rounded(0xF20E1016.toInt(), 14); addView(list) }
            val scr = ctx.resources.displayMetrics
            val mlp = window(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).apply {
                width = dp(170)
                if (state.scenes.size > 6) height = dp(260)
                val panelOnRight = lp.x < scr.widthPixels / 2
                gravity = Gravity.TOP or if (panelOnRight) Gravity.END else Gravity.START
                x = if (panelOnRight) lp.x + dp(50) else scr.widthPixels - lp.x + dp(6)
                y = lp.y
            }
            view.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) closeMenu(); false }
            closeMenu(); hideBubble()
            if (runCatching { wm.addView(view, mlp) }.isSuccess) menu = view
        }
    }

    private fun closeMenu() {
        menu?.let { runCatching { wm.removeView(it) } }
        menu = null
    }

    fun close() {
        scope.cancel()
        closeMenu(); hideBubble()
        runCatching { wm.removeView(panel) }
    }

    companion object {
        private const val PREFS = "float_panel"
        fun enabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
        fun setEnabled(c: Context, on: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
        fun allowed(c: Context) = enabled(c) && Settings.canDrawOverlays(c)
    }
}
