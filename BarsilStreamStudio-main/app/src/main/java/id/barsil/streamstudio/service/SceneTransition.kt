package id.barsil.streamstudio.service

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.os.SystemClock
import com.pedro.encoder.input.gl.render.filters.`object`.BaseObjectFilterRender
import com.pedro.encoder.input.gl.render.filters.`object`.ImageObjectFilterRender
import com.pedro.library.view.GlStreamInterface
import id.barsil.streamstudio.data.*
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

    /**
     * Transisi Move. Potret scene lama menutupi pergantian; setelah layer scene baru terpasang, tiap layer
     * diletakkan di posisi awalnya, penutup dilepas, lalu semuanya digerakkan ke tempat akhirnya.
     * Elemen yang tidak ada di scene baru digambar dari potongan potret dan digerakkan keluar.
     *
     * @param layers filter tiap sumber setelah [swap]. @param above jumlah filter scene (tempat menyisipkan potongan).
     * @param needMain dipanggil bila sumber utama berpindah, supaya ia digambar lewat filter yang bisa digerakkan.
     */
    suspend fun move(
        style: Int, ms: Int, from: Scene, to: Scene, needMain: () -> Unit, swap: () -> Long,
        layers: () -> Map<String, BaseObjectFilterRender>, above: () -> Int
    ) {
        val photo = snapshot() ?: run { swap(); return }
        val oldLayers = from.moveLayers()
        val newLayers = to.moveLayers()
        val pairs = movePairs(oldLayers, newLayers)
        val gone = oldLayers.filter { old -> pairs.values.none { it.id == old.id } }
        val oldMain = from.mainSource()
        val newMain = to.mainSource()
        val mainMoves = oldMain != null && newMain != null && oldMain.moveBox != newMain.moveBox
        val moving = mainMoves || gone.isNotEmpty() || newLayers.any { pairs[it.id]?.moveBox != it.moveBox }

        // Potongan dibuat sebelum potret diserahkan ke filter (filter akan me-recycle bitmapnya).
        val pieces = if (moving) gone.mapNotNull { s -> piece(photo, s)?.let { s to it } } else emptyList()
        val cover = GuardedImageFilter()
        cover.setImage(photo)
        cover.setScale(100f, 100f)
        cover.setPosition(0f, 0f)
        cover.setAlpha(1f)
        gl.addFilter(cover)
        var covered = true
        val ghosts = mutableListOf<BaseObjectFilterRender>()
        try {
            delay(frameMs() * 2)
            if (mainMoves) needMain()
            delay(swap())
            if (!moving) {   // tidak ada yang bisa digerakkan: cukup memudar
                animate(ms) { cover.setAlpha(1f - it) }
                return
            }
            class Item(val filter: BaseObjectFilterRender, val start: MoveBox, val end: MoveBox, val opacity: Float)
            val items = mutableListOf<Item>()
            val now = layers()
            if (mainMoves) now[newMain!!.id]?.let { items += Item(it, oldMain!!.moveBox, newMain.moveBox, if (newMain.type == SourceType.SCREEN) 1f else newMain.opacity) }
            newLayers.forEach { s ->
                val f = now[s.id] ?: return@forEach
                val start = pairs[s.id]?.moveBox ?: flipped(s.moveBox, moveHidden(s.moveBox, style, true))
                items += Item(f, start, s.moveBox, s.opacity)
            }
            pieces.forEach { (s, bmp) ->
                val g = GuardedImageFilter()
                gl.addFilter(above() + ghosts.size, g)
                g.setImage(bmp)
                ghosts += g
                items += Item(g, s.moveBox, flipped(s.moveBox, moveHidden(s.moveBox, style, false)), 1f)
            }
            fun draw(t: Float) = items.forEachIndexed { i, it ->
                val b = it.start.to(it.end, moveEase(style, t, i, items.size))
                it.filter.setScale(b.w * 100f, b.h * 100f)
                it.filter.setPosition(b.x * 100f, b.y * 100f)
                it.filter.setAlpha(b.alpha * it.opacity)
            }
            draw(0f)
            // Library memasang satu filter per frame: tunggu potongan terpasang sebelum penutup dilepas.
            delay(frameMs() * (2 + ghosts.size))
            draw(0f)
            gl.removeFilter(cover)
            covered = false
            val begin = SystemClock.uptimeMillis()
            while (true) {
                val t = ((SystemClock.uptimeMillis() - begin).toFloat() / ms.coerceAtLeast(1)).coerceAtMost(1f)
                draw(t)
                if (t >= 1f) break
                delay(16)
            }
            delay(frameMs())
        } finally {
            if (covered) gl.removeFilter(cover)
            ghosts.forEach { gl.removeFilter(it) }
        }
    }

    /** Arah masuk/keluar dibalik bila keluaran siaran dicerminkan. */
    private fun flipped(home: MoveBox, away: MoveBox) = away.copy(
        x = if (flipX) 2f * home.x - away.x else away.x, y = if (flipY) 2f * home.y - away.y else away.y)

    private fun piece(photo: Bitmap, s: Source): Bitmap? = runCatching {
        val l = (s.x * photo.width).toInt().coerceIn(0, photo.width - 1)
        val t = (s.y * photo.height).toInt().coerceIn(0, photo.height - 1)
        val r = ((s.x + s.w) * photo.width).toInt().coerceIn(l + 1, photo.width)
        val b = ((s.y + s.h) * photo.height).toInt().coerceIn(t + 1, photo.height)
        val out = Bitmap.createBitmap(photo, l, t, r - l, b - t)
        if (out === photo) photo.copy(Bitmap.Config.ARGB_8888, false) else out
    }.getOrNull()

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
