package id.barsil.streamstudio.service

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.os.SystemClock
import com.pedro.encoder.input.gl.render.filters.`object`.ImageObjectFilterRender
import com.pedro.library.view.GlStreamInterface
import id.barsil.streamstudio.data.TransitionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Transisi antar scene pada gambar siaran. Sebuah lapisan penutup diletakkan paling atas,
 * scene diganti di bawahnya ([swap]), lalu lapisan itu dianimasikan sampai hilang.
 * Fade, Geser, dan Zoom memakai potret frame scene lama; Fade hitam dan Kilat memakai warna polos.
 *
 * @param flipX / [flipY] true bila keluaran siaran dicerminkan mendatar / tegak, supaya potret dan arah geser tetap benar.
 */
class SceneTransition(
    private val gl: GlStreamInterface, private val fps: Int,
    private val flipX: Boolean, private val flipY: Boolean, private val aspect: Float = 9f / 16f
) {
    /** @param swap mengganti isi scene dan mengembalikan perkiraan waktu (ms) sampai scene baru siap tampil. */
    suspend fun run(type: TransitionType, ms: Int, swap: () -> Long) {
        val solid = type == TransitionType.FADE_BLACK || type == TransitionType.FLASH
        val bitmap = when {
            type == TransitionType.CUT -> null
            solid -> Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
                eraseColor(if (type == TransitionType.FLASH) Color.WHITE else Color.BLACK) }
            else -> snapshot()
        }
        if (bitmap == null) { swap(); return }

        if (type.wipeShape >= 0) return wipe(bitmap, type.wipeShape, ms, swap)

        val cover = GuardedImageFilter()
        cover.setImage(bitmap)
        cover.setScale(100f, 100f)
        cover.setPosition(0f, 0f)
        cover.setAlpha(if (solid) 0f else 1f)
        gl.addFilter(cover)
        try {
            delay(frameMs() * 2)   // tunggu penutup benar-benar terpasang
            if (solid) animate(ms / 2) { cover.setAlpha(it) }
            delay(swap())
            animate(if (solid) ms / 2 else ms) { p -> step(cover, type, p) }
        } finally {
            gl.removeFilter(cover)
        }
    }

    private suspend fun wipe(old: Bitmap, shape: Int, ms: Int, swap: () -> Long) {
        val cover = WipeFilterRender(old, shape, aspect, flipX, flipY)
        gl.addFilter(cover)
        try {
            delay(frameMs() * 2)
            delay(swap())   // scene baru disiapkan dulu di balik potret
            animate(ms) { cover.progress = it }
            delay(frameMs())
        } finally {
            gl.removeFilter(cover)
        }
    }

    private fun step(cover: ImageObjectFilterRender, type: TransitionType, p: Float) {
        when (type) {
            TransitionType.SLIDE_LEFT -> cover.setPosition(if (flipX) 100f * p else -100f * p, 0f)
            TransitionType.SLIDE_UP -> cover.setPosition(0f, if (flipY) 100f * p else -100f * p)
            TransitionType.ZOOM -> {
                val size = 100f + 60f * p
                cover.setScale(size, size)
                cover.setPosition((100f - size) / 2f, (100f - size) / 2f)
                cover.setAlpha(1f - p)
            }
            else -> cover.setAlpha(1f - p)
        }
    }

    private fun frameMs() = 1000L / fps.coerceAtLeast(1) + 1

    private suspend fun animate(ms: Int, frame: (Float) -> Unit) {
        val start = SystemClock.uptimeMillis()
        while (true) {
            val t = ((SystemClock.uptimeMillis() - start).toFloat() / ms.coerceAtLeast(1)).coerceAtMost(1f)
            frame(t * t * (3f - 2f * t))   // halus di awal dan akhir
            if (t >= 1f) return
            delay(16)
        }
    }

    /** Potret frame yang sedang disiarkan; null kalau tidak didapat (transisi jadi Cut). */
    private suspend fun snapshot(): Bitmap? = withTimeoutOrNull(600) {
        suspendCancellableCoroutine { c ->
            gl.takePhoto { photo -> if (c.isActive) c.resume(photo) }
        }
    }?.let { photo ->
        // Potret diperkecil setengah dan diolah di luar thread utama: lebih ringan untuk GPU dan encoder.
        withContext(Dispatchers.Default) {
            val m = Matrix().apply { setScale(if (flipX) -0.5f else 0.5f, if (flipY) -0.5f else 0.5f) }
            Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, m, true)
        }
    }
}
