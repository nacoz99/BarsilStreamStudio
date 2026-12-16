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
import android.widget.FrameLayout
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
 * Bar melayang di bawah layar selama siaran: komentar tampil satu per satu di atas deretan tombol
 * (durasi, mic, jeda, scene, pratinjau, lainnya). Tombol yang jarang dipakai ada di balik "lainnya".
 * Jendelanya di atas aplikasi lain, jadi ikut terlihat bila yang disiarkan adalah layar HP.
 */
class FloatingPanel(
    private val ctx: Context,
    private val canSwitchCamera: Boolean,
    private val preview: FullPreview,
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
    private val paused: Boolean get() = StreamService.paused.value
    private var collapsed = false
    private var micMuted = false
    private var menu: View? = null

    private val panel = LinearLayout(ctx)
    private val commentRow = LinearLayout(ctx)
    private val divider = View(ctx)
    private val photo = ImageView(ctx)
    private val userName = TextView(ctx)
    private val message = TextView(ctx)
    private val bar = LinearLayout(ctx)
    private val status = LinearLayout(ctx)
    private val dot = View(ctx)
    private val time = TextView(ctx)
    private val buttons = mutableListOf<View>()

    private val lp = window(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        x = prefs.getInt("bx", 0); y = prefs.getInt("by", dp(16))
    }

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private fun window(flags: Int) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT)

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), 0x33FFFFFF)
    }

    /** Lebar tetap supaya kotak tidak berubah-ubah mengikuti panjang komentar. */
    private fun panelWidth() = minOf(ctx.resources.displayMetrics.widthPixels - dp(12), dp(380))

    private fun circle(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }

    /** Tombol bulat; tiap tombol mendapat bagian lebar yang sama. */
    private fun button(icon: Int, label: String, onClick: () -> Unit): ImageView {
        val view = ImageView(ctx).apply {
            setImageResource(icon); contentDescription = label
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = circle(IDLE)
            setOnClickListener { closeMenu(); onClick() }
        }
        val cell = FrameLayout(ctx)
        cell.addView(view, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER))
        bar.addView(cell, LinearLayout.LayoutParams(0, dp(38), 1f))
        buttons += cell
        return view
    }

    private fun mark(v: ImageView, on: Boolean) { v.background = circle(if (on) ACTIVE else IDLE) }

    private fun buildCommentRow() {
        photo.scaleType = ImageView.ScaleType.CENTER_CROP
        photo.clipToOutline = true
        photo.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) { o.setOval(0, 0, v.width, v.height) }
        }
        userName.apply { textSize = 11f; setTextColor(0xFF22D3EE.toInt()); setTypeface(typeface, Typeface.BOLD)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        message.apply { textSize = 13f; setTextColor(Color.WHITE); maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        commentRow.gravity = Gravity.CENTER_VERTICAL
        commentRow.setPadding(dp(12), dp(10), dp(12), dp(10))
        commentRow.addView(photo, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(8) })
        commentRow.addView(LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; addView(userName); addView(message) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        commentRow.visibility = View.GONE
        divider.setBackgroundColor(0x1AFFFFFF)
        divider.visibility = View.GONE
    }

    private fun setCollapsed(c: Boolean) {
        collapsed = c; closeMenu()
        buttons.forEach { it.visibility = if (c) View.GONE else View.VISIBLE }
        if (c) hideComment()
        lp.width = if (c) WindowManager.LayoutParams.WRAP_CONTENT else panelWidth()
        runCatching { wm.updateViewLayout(panel, lp) }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        panel.orientation = LinearLayout.VERTICAL
        panel.background = rounded(0xF2101319.toInt(), 20)
        buildCommentRow()
        panel.addView(commentRow)
        panel.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(8), dp(6), dp(8), dp(6))
        panel.addView(bar)

        // Titik status + durasi: merah = live, kuning = menyambung ulang. Seret untuk memindah bar.
        dot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFEF4444.toInt()) }
        time.apply { textSize = 12f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD); maxLines = 1; text = "00:00" }
        status.gravity = Gravity.CENTER
        status.contentDescription = tr("Geser bar", "Move bar")
        status.addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(4) })
        status.addView(time)
        bar.addView(status, LinearLayout.LayoutParams(dp(68), dp(38)))

        val mic = button(R.drawable.fp_mic, "Mic") {
            scope.launch { val a = audioRepo.settings.first(); audioRepo.save(a.copy(micMuted = !a.micMuted)) }
        }
        lateinit var pause: ImageView
        pause = button(R.drawable.fp_pause, tr("Jeda siaran", "Pause stream")) {
            onTogglePause()
        }
        button(R.drawable.fp_layers, tr("Ganti scene", "Switch scene")) { sceneMenu() }
        lateinit var eye: ImageView
        eye = button(R.drawable.fp_visibility, tr("Pratinjau seluruh layar", "Full screen preview")) {
            if (preview.shown) preview.hide() else {
                preview.show { mark(eye, false) }
                if (preview.shown) {
                    bringToFront()
                    if (preview.widgetsOnly) showNotice(tr("Pratinjau alert aktif", "Alert preview on"),
                        tr("Donasi dan widget akan tampil di layar ini.", "Donations and widgets will appear on this screen."))
                }
            }
            mark(eye, preview.shown)
        }
        button(R.drawable.fp_more, tr("Lainnya", "More")) { moreMenu() }

        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        status.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        closeMenu()
                        val scr = ctx.resources.displayMetrics
                        // x dihitung dari tengah, y dari tepi bawah.
                        val side = maxOf(0, (scr.widthPixels - panel.width) / 2)
                        lp.x = (startX + dx.toInt()).coerceIn(-side, side)
                        lp.y = (startY - dy.toInt()).coerceIn(0, maxOf(0, scr.heightPixels - panel.height))
                        runCatching { wm.updateViewLayout(panel, lp) }
                    }
                }
                MotionEvent.ACTION_UP -> if (moved) prefs.edit().putInt("bx", lp.x).putInt("by", lp.y).apply()
                    else if (collapsed) setCollapsed(false)
            }
            true
        }
        lp.width = panelWidth()
        if (runCatching { wm.addView(panel, lp) }.isFailure) return

        scope.launch {
            audioRepo.settings.collect {
                micMuted = it.micMuted
                mic.setImageResource(if (micMuted) R.drawable.fp_mic_off else R.drawable.fp_mic)
                mark(mic, micMuted)
            }
        }
        // Jeda bisa juga datang dari remote, jadi ikon mengikuti status service.
        scope.launch {
            StreamService.paused.collect {
                pause.setImageResource(if (it) R.drawable.fp_play_arrow else R.drawable.fp_pause)
                mark(pause, it)
            }
        }
        scope.launch {
            StreamStateHolder.state.collect {
                (dot.background as GradientDrawable).setColor(if (it.status == StreamStatus.LIVE) 0xFFEF4444.toInt() else 0xFFF59E0B.toInt())
            }
        }
        scope.launch {
            var width = ctx.resources.displayMetrics.widthPixels
            while (isActive) {
                val start = StreamStateHolder.state.value.startedAtMs
                val sec = if (start == null) 0L else ((System.currentTimeMillis() - start) / 1000).coerceAtLeast(0)
                time.text = if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec % 3600 / 60, sec % 60)
                    else "%02d:%02d".format(sec / 60, sec % 60)
                // HP diputar (misalnya masuk game lanskap): lebar bar disesuaikan.
                if (ctx.resources.displayMetrics.widthPixels != width) {
                    width = ctx.resources.displayMetrics.widthPixels
                    lp.x = 0
                    if (!collapsed) lp.width = panelWidth()
                    runCatching { wm.updateViewLayout(panel, lp) }
                }
                delay(1000)
            }
        }
        rotateComments()
    }

    /** Jendela pratinjau baru menutupi bar, jadi bar dipasang ulang supaya kembali paling atas. */
    private fun bringToFront() {
        runCatching { wm.removeViewImmediate(panel); wm.addView(panel, lp) }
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
                val next = if (comments && !collapsed) queue.removeFirstOrNull() else null
                if (next != null) {
                    showComment(next)
                    idle = 0
                    delay(if (queue.size > 5) 1800L else 3500L)
                } else {
                    if (!comments) queue.clear()
                    delay(250)
                    idle += 250
                    if (idle >= 5000) hideComment()
                }
            }
        }
    }

    private fun showComment(line: TtLine) {
        val hue = ((line.user.hashCode() and 0x7fffffff) % 360).toFloat()
        photo.tag = line.id
        photo.setImageDrawable(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.75f))) })
        // Foto bisa datang terlambat: hanya dipasang bila komentarnya masih yang tampil.
        if (line.avatar.isNotBlank()) AvatarCache.load(line.avatar) { if (photo.tag == line.id) photo.setImageBitmap(it) }
        userName.text = line.user; message.text = line.text
        photo.visibility = View.VISIBLE
        commentRow.visibility = View.VISIBLE
        divider.visibility = View.VISIBLE
    }

    private fun showNotice(title: String, text: String) {
        if (collapsed) return
        photo.tag = null
        photo.visibility = View.GONE
        userName.text = title; message.text = text
        commentRow.visibility = View.VISIBLE
        divider.visibility = View.VISIBLE
        scope.launch { delay(4000); if (photo.tag == null) hideComment() }
    }

    private fun hideComment() { commentRow.visibility = View.GONE; divider.visibility = View.GONE }

    /** Kartu kecil berlabel tepat di atas bar. */
    private fun moreMenu() {
        val row = LinearLayout(ctx).apply { setPadding(dp(8), dp(10), dp(8), dp(8)); background = rounded(0xF2101319.toInt(), 20) }
        fun item(icon: Int, label: String, on: Boolean, tap: () -> Unit) {
            val cell = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                contentDescription = label
                setOnClickListener { closeMenu(); tap() }
            }
            cell.addView(ImageView(ctx).apply {
                setImageResource(icon); setPadding(dp(8), dp(8), dp(8), dp(8)); background = circle(if (on) ACTIVE else IDLE)
            }, LinearLayout.LayoutParams(dp(38), dp(38)))
            cell.addView(TextView(ctx).apply {
                text = label; textSize = 10f; setTextColor(0xFFC6CCD8.toInt()); maxLines = 1
                gravity = Gravity.CENTER; ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            })
            row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        val sound = SoundboardOverlayService.running.value
        item(R.drawable.fp_music_note, tr("Suara", "Sounds"), sound) {
            if (sound) SoundboardOverlayService.stop(ctx) else id.barsil.streamstudio.data.ProLock.ifPro(ctx) { SoundboardOverlayService.start(ctx) }
        }
        val chat = ChatOverlayService.running.value
        item(R.drawable.fp_forum, "Chat", chat) {
            if (chat) ChatOverlayService.stop(ctx) else id.barsil.streamstudio.data.ProLock.ifPro(ctx) { ChatOverlayService.start(ctx) }
        }
        item(R.drawable.fp_comment, tr("Komentar", "Comments"), comments) {
            comments = !comments
            prefs.edit().putBoolean("comments", comments).apply()
            if (!comments) hideComment()
        }
        if (SongRequest.settings.value.enabled) item(R.drawable.fp_song, tr("Lagu", "Songs"), SongOverlay.shown) {
            SongOverlay.toggle(ctx)
        }
        if (canSwitchCamera) item(R.drawable.fp_cameraswitch, tr("Kamera", "Camera"), false) { onSwitchCamera() }
        item(R.drawable.fp_chevron_down, tr("Ciutkan", "Collapse"), false) { setCollapsed(true) }
        showMenu(row, panelWidth(), WindowManager.LayoutParams.WRAP_CONTENT)
    }

    private fun showMenu(view: View, width: Int, height: Int) {
        val mlp = window(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).apply {
            this.width = width; this.height = height
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            x = lp.x
            y = lp.y + panel.height + dp(6)
        }
        view.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) closeMenu(); false }
        closeMenu()
        if (runCatching { wm.addView(view, mlp) }.isSuccess) menu = view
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
            val view = ScrollView(ctx).apply { background = rounded(0xF2101319.toInt(), 14); addView(list) }
            showMenu(view, dp(170), if (state.scenes.size > 6) dp(260) else WindowManager.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun closeMenu() {
        menu?.let { runCatching { wm.removeView(it) } }
        menu = null
    }

    fun close() {
        scope.cancel()
        closeMenu()
        preview.hide()
        runCatching { wm.removeView(panel) }
    }

    companion object {
        private const val PREFS = "float_panel"
        private const val IDLE = 0x14FFFFFF
        private const val ACTIVE = 0xFF5B6CFF.toInt()
        fun enabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
        fun setEnabled(c: Context, on: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
        fun allowed(c: Context) = enabled(c) && Settings.canDrawOverlays(c) && id.barsil.streamstudio.data.ProLock.active()
    }
}
