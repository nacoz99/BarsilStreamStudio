package id.barsil.streamstudio.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import id.barsil.streamstudio.service.BarsilStream
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.ui.preview.PreviewTargets
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Pratinjau seluruh layar dari bar melayang.
 *
 * Siaran kamera: menampilkan hasil siaran yang sebenarnya; ketuk untuk menutup.
 *
 * Siaran layar HP ([widgetsOnly]): hasil siaran TIDAK boleh ditampilkan penuh, karena akan ikut terekam lagi
 * dan penonton melihat gambar berulang, bukan game-nya. Yang ditempel hanya widget (alert, mediashare) di atas
 * layar, tembus sentuhan sehingga game tetap bisa dimainkan. Suaranya dimatikan; yang bersuara tetap milik siaran.
 */
class FullPreview(
    private val ctx: Context,
    private val stream: BarsilStream,
    private val canvasW: Int,
    private val canvasH: Int,
    val widgetsOnly: Boolean
) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private var layers: OverlayLayers? = null
    private var scope: CoroutineScope? = null
    private var onClosed: () -> Unit = {}

    val shown: Boolean get() = view != null

    private fun params(extra: Int) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or extra,
        PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    fun show(onClosed: () -> Unit) {
        hide()
        this.onClosed = onClosed
        runCatching { if (widgetsOnly) showWidgets() else showOutput() }
    }

    private fun showOutput() {
        val root = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK); setOnClickListener { hide() } }
        val surface = SurfaceView(ctx)
        surface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {}
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
                PreviewTargets.set(stream, holder, width, height)
            override fun surfaceDestroyed(holder: SurfaceHolder) = PreviewTargets.remove(stream, holder)
        })
        root.addView(surface, FrameLayout.LayoutParams(1, 1, Gravity.CENTER))
        // Gambar dipaskan ke layar tanpa melar.
        fitOnResize(root, surface, cover = false)
        wm.addView(root, params(0))
        view = root
    }

    private fun showWidgets() {
        val root = FrameLayout(ctx)
        val canvas = FrameLayout(ctx)
        root.addView(canvas, FrameLayout.LayoutParams(1, 1, Gravity.CENTER))
        // Rekaman layar dipaskan ke kanvas, jadi kanvas di HP lebih besar dari layar pada satu sisi.
        fitOnResize(root, canvas, cover = true)
        val lp = params(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE).apply { alpha = 0.8f }   // Android 12+: batas tembus sentuh
        wm.addView(root, lp)
        view = root
        val l = OverlayLayers(ctx, canvas)
        layers = l
        val run = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = run
        run.launch {
            SceneRepository(ctx.applicationContext).state
                .map { s -> s.scenes.first { it.id == s.activeId }.sources
                    .filter { it.visible && it.type == SourceType.BROWSER }.map { it.copy(muted = true) } }
                .distinctUntilChanged()
                .collect { l.set(it) }
        }
    }

    /** Ukuran [child] mengikuti rasio kanvas: [cover] = menutupi [root], selain itu muat di dalamnya. */
    private fun fitOnResize(root: FrameLayout, child: View, cover: Boolean) {
        root.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val sw = r - l; val sh = b - t
            if (sw <= 0 || sh <= 0 || canvasW <= 0 || canvasH <= 0) return@addOnLayoutChangeListener
            val byW = sw.toFloat() / canvasW; val byH = sh.toFloat() / canvasH
            val k = if (cover) maxOf(byW, byH) else minOf(byW, byH)
            val w = (canvasW * k).toInt(); val h = (canvasH * k).toInt()
            val cur = child.layoutParams as FrameLayout.LayoutParams
            if (cur.width != w || cur.height != h) root.post { child.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.CENTER) }
        }
    }

    fun hide() {
        val v = view ?: return
        view = null
        scope?.cancel(); scope = null
        layers?.clear(); layers = null
        // Immediate: permukaan pratinjau harus sudah lepas sebelum siaran dihentikan.
        runCatching { wm.removeViewImmediate(v) }
        onClosed()
    }
}
