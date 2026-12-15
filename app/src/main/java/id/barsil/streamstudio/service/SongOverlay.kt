package id.barsil.streamstudio.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import id.barsil.streamstudio.R
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine

/**
 * Pemutar Song Request melayang di atas aplikasi lain: sampul, judul, progres, tombol Sebelumnya /
 * Putar-Jeda / Berikutnya / Stop, dan daftar tunggu. Ikut terlihat penonton bila yang disiarkan layar HP.
 */
@SuppressLint("StaticFieldLeak")   // hanya memegang applicationContext, dilepas saat ditutup
object SongOverlay {
    private var scope: CoroutineScope? = null
    private var root: View? = null

    val shown get() = root != null

    fun toggle(context: Context) { if (shown) hide() else show(context) }

    fun hide() {
        scope?.cancel(); scope = null
        val v = root ?: return
        root = null
        runCatching { v.context.getSystemService(WindowManager::class.java).removeView(v) }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(context: Context) {
        if (shown) return
        val ctx = context.applicationContext
        if (!Settings.canDrawOverlays(ctx)) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val wm = ctx.getSystemService(WindowManager::class.java)
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        fun text(size: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
            textSize = size; setTextColor(color); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply { setColor(0xF2101319.toInt()); cornerRadius = dp(18).toFloat(); setStroke(dp(1), 0x33FFFFFF) }
        }
        val cover = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, dp(10).toFloat()) }
            }
        }
        val title = text(14f, Color.WHITE, true)
        val artist = text(12f, 0xFFC6CCD8.toInt())
        val who = text(11f, 0xFF22D3EE.toInt())
        val bar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progressTintList = ColorStateList.valueOf(0xFF22D3EE.toInt())
            progressBackgroundTintList = ColorStateList.valueOf(0x40FFFFFF)
        }
        val time = text(10f, 0xFF9AA3B5.toInt())
        val list = text(11f, 0xFFC6CCD8.toInt()).apply { maxLines = 4; setLineSpacing(0f, 1.15f) }

        fun icon(res: Int, label: String, size: Int, onClick: () -> Unit) = ImageView(ctx).apply {
            setImageResource(res); contentDescription = label
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x14FFFFFF) }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)).apply { marginStart = dp(5); marginEnd = dp(5) }
        }

        val head = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(cover, LinearLayout.LayoutParams(dp(58), dp(58)).apply { marginEnd = dp(10) })
        head.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; addView(title); addView(artist); addView(who)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(icon(R.drawable.fp_close, tr("Tutup pemutar", "Close player"), 32) { hide() })

        val buttons = LinearLayout(ctx).apply { gravity = Gravity.CENTER }
        val play = icon(R.drawable.fp_play_arrow, tr("Putar atau jeda", "Play or pause"), 42) { SongRequest.playPause() }
        buttons.addView(icon(R.drawable.fp_skip_previous, tr("Sebelumnya", "Previous"), 38) { SongRequest.previous() })
        buttons.addView(play)
        buttons.addView(icon(R.drawable.fp_skip_next, tr("Berikutnya", "Next"), 38) { SongRequest.next() })
        buttons.addView(icon(R.drawable.fp_stop, "Stop", 38) { SongRequest.stop() })

        panel.addView(head)
        panel.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8)).apply { topMargin = dp(6) })
        panel.addView(time)
        panel.addView(buttons)
        panel.addView(list)

        val lp = WindowManager.LayoutParams(minOf(ctx.resources.displayMetrics.widthPixels - dp(16), dp(300)),
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(80)
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        head.setOnTouchListener { _, e ->   // seret bagian atas untuk memindah
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = startX + (e.rawX - downX).toInt(); lp.y = (startY + (e.rawY - downY).toInt()).coerceAtLeast(0)
                    runCatching { wm.updateViewLayout(panel, lp) }
                }
            }
            true
        }
        if (runCatching { wm.addView(panel, lp) }.isFailure) return
        root = panel

        val sc = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = sc
        var coverUrl: String? = null
        fun clock(ms: Int) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
        sc.launch {
            combine(SongRequest.state, SongRequest.youtubeTrack, SongRequest.youtubePositionMs, SongRequest.youtubeDurationMs) { s, yt, ytPos, ytDur ->
                arrayOf(s, yt, ytPos, ytDur)
            }.collect { values ->
                val s = values[0] as SongState
                val yt = values[1] as YouTubeTrack?
                val ytPos = values[2] as Int
                val ytDur = values[3] as Int
                val item = s.current
                val isYouTube = SongRequest.settings.value.source == "youtube" && yt != null
                title.text = if (isYouTube) yt!!.title else item?.track?.title ?: tr("Belum ada lagu", "No song yet")
                artist.text = if (isYouTube) yt!!.channel else item?.track?.artist ?: tr("Ketik !play judul lagu", "Type !play song title")
                who.text = if (isYouTube) "YouTube · Video dipilih" else if (item == null) SongRequest.phaseLabel(s.phase) else "@${item.requester} · ${SongRequest.phaseLabel(s.phase)}"
                val url = if (isYouTube) "https://i.ytimg.com/vi/${yt!!.id}/hqdefault.jpg" else item?.track?.cover.orEmpty()
                if (url != coverUrl) {
                    coverUrl = url
                    cover.setImageResource(R.drawable.fp_music_note)
                    if (url.isNotEmpty()) AvatarCache.load(url) { if (coverUrl == url) cover.setImageBitmap(it) }
                }
                val position = if (isYouTube) ytPos else s.positionMs
                val duration = if (isYouTube) ytDur else s.durationMs
                bar.progress = if (duration > 0) (position * 1000L / duration).toInt() else 0
                time.text = "${clock(position)} / ${clock(duration)}"
                play.setImageResource(if (s.phase == SongPhase.PLAYING || s.phase == SongPhase.LOADING) R.drawable.fp_pause else R.drawable.fp_play_arrow)
                val waiting = s.queue.take(3).mapIndexed { i, q -> "${i + 1}. ${q.track.title} · @${q.requester}" }
                list.text = (listOf(tr("Antrean: ${s.queue.size}", "Queue: ${s.queue.size}")) + waiting).joinToString("\n")
            }
        }
    }
}
