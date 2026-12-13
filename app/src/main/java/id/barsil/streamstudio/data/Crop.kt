package id.barsil.streamstudio.data

import android.graphics.Bitmap
import kotlin.math.roundToInt

// Crop: cropL/T/R/B = bagian sumber asli yang dibuang. x/y/w/h = kotak yang TERLIHAT di kanvas.
// Sisi di layar: 0 = kiri, 1 = atas, 2 = kanan, 3 = bawah.

/** Teks tidak bisa dipotong; ukurannya cukup diatur lewat kotaknya. */
val Source.canCrop: Boolean get() = type != SourceType.TEXT

val Source.isCropped: Boolean get() = cropL > 0f || cropT > 0f || cropR > 0f || cropB > 0f

/** Sisi sumber asli yang tampil di sisi layar [side]. Hanya kamera yang bisa diputar atau dibalik. */
private fun Source.sourceSide(side: Int): Int {
    if (type != SourceType.CAMERA_USB && type != SourceType.CAMERA_FRONT && type != SourceType.CAMERA_BACK) return side
    var s = (side - (((rotation % 360) + 360) % 360) / 90 + 4) % 4
    if (mirror && s % 2 == 0) s = 2 - s
    if (flipV && s % 2 == 1) s = 4 - s
    return s
}

fun Source.edge(side: Int): Float = when (sourceSide(side)) { 0 -> cropL; 1 -> cropT; 2 -> cropR; else -> cropB }

fun Source.withEdge(side: Int, v: Float): Source = when (sourceSide(side)) {
    0 -> copy(cropL = v); 1 -> copy(cropT = v); 2 -> copy(cropR = v); else -> copy(cropB = v)
}

/** Bagian yang masih terlihat (0..1) secara mendatar dan tegak, menurut arah layar. */
val Source.keepW: Float get() = (1f - edge(0) - edge(2)).coerceAtLeast(0.1f)
val Source.keepH: Float get() = (1f - edge(1) - edge(3)).coerceAtLeast(0.1f)

/** Ukuran kotak seandainya tidak dipotong. Dibulatkan agar tidak berubah hanya karena sisa hitungan desimal. */
val Source.fullW: Float get() = (w / keepW * 1000f).roundToInt() / 1000f
val Source.fullH: Float get() = (h / keepH * 1000f).roundToInt() / 1000f

/** Kembalikan seluruh gambar; kotaknya membesar lagi dan tetap di dalam kanvas. */
fun Source.uncropped(): Source {
    val nw = (w / keepW).coerceAtMost(maxSize); val nh = (h / keepH).coerceAtMost(maxSize)
    var nx = x - w / keepW * edge(0); var ny = y - h / keepH * edge(1)
    if (maxSize <= 1f) { nx = nx.coerceIn(0f, maxOf(0f, 1f - nw)); ny = ny.coerceIn(0f, maxOf(0f, 1f - nh)) }
    return copy(x = nx, y = ny, w = nw, h = nh, cropL = 0f, cropT = 0f, cropR = 0f, cropB = 0f)
}

/** Geser sisi [side] sejauh [d] (bagian kanvas; positif = ke arah dalam, artinya memotong). */
fun Source.cropEdge(side: Int, d: Float): Source {
    val across = side % 2 == 0
    val size = if (across) w else h
    val full = size / (if (across) keepW else keepH)
    val old = edge(side)
    // Ruang untuk membuka lagi potongan, supaya kotak tidak keluar dari kanvas.
    val room = if (maxSize > 1f) full else maxOf(0f, when (side) { 0 -> x; 1 -> y; 2 -> 1f - x - w; else -> 1f - y - h })
    val lo = maxOf(0f, old - room / full)
    val hi = maxOf(lo, minOf(0.45f, old + (size - 0.05f) / full))
    val next = (old + d / full).coerceIn(lo, hi)
    val moved = (next - old) * full
    return withEdge(side, next).let {
        when (side) {
            0 -> it.copy(x = x + moved, w = w - moved)
            1 -> it.copy(y = y + moved, h = h - moved)
            2 -> it.copy(w = w - moved)
            else -> it.copy(h = h - moved)
        }
    }
}

/** Potong bitmap sesuai crop. Bitmap asal di-recycle bila dibuat yang baru. Untuk sumber yang tidak diputar. */
fun Bitmap.cropTo(s: Source): Bitmap {
    if (!s.isCropped) return this
    val l = (width * s.cropL).toInt().coerceIn(0, width - 1); val t = (height * s.cropT).toInt().coerceIn(0, height - 1)
    val cw = (width * s.keepW).toInt().coerceIn(1, width - l); val ch = (height * s.keepH).toInt().coerceIn(1, height - t)
    val out = Bitmap.createBitmap(this, l, t, cw, ch)
    if (out !== this) recycle()
    return out
}
