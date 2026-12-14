package id.barsil.streamstudio.service

import id.barsil.streamstudio.data.*

// Hitungan transisi Move, dipakai siaran (SceneTransition) dan pratinjau di menu Scene.
// Gaya: 0 zoom, 1 menyebar, 2 samping, 3 bawah, 4 pantul, 5 bergiliran.

/** Kotak pada kanvas dalam pecahan layar (0..1). */
data class MoveBox(val x: Float, val y: Float, val w: Float, val h: Float, val alpha: Float = 1f) {
    fun to(o: MoveBox, p: Float) = MoveBox(x + (o.x - x) * p, y + (o.y - y) * p,
        (w + (o.w - w) * p).coerceAtLeast(0.001f), (h + (o.h - h) * p).coerceAtLeast(0.001f),
        (alpha + (o.alpha - alpha) * p).coerceIn(0f, 1f))
}

val Source.moveBox: MoveBox get() = MoveBox(x, y, w, h)

/** Tempat "sembunyi" sebuah elemen: asal saat masuk ([entering]) atau tujuan saat keluar. */
fun moveHidden(b: MoveBox, style: Int, entering: Boolean): MoveBox {
    // Elemen seukuran layar (bingkai, latar) cukup memudar; meluncurkannya akan terlihat aneh.
    if (b.w * b.h >= 0.9f) return b.copy(alpha = 0f)
    return when (style) {
        1 -> {
            var dx = b.x + b.w / 2 - 0.5f; var dy = b.y + b.h / 2 - 0.5f
            val len = kotlin.math.sqrt(dx * dx + dy * dy)
            if (len < 0.02f) { dx = 0f; dy = 1f } else { dx /= len; dy /= len }
            b.copy(x = b.x + dx * 1.4f, y = b.y + dy * 1.4f)
        }
        2 -> b.copy(x = if (entering) 1.05f else -b.w - 0.05f)
        3 -> b.copy(y = 1.05f)
        else -> MoveBox(b.x + b.w * 0.475f, b.y + b.h * 0.475f, b.w * 0.05f, b.h * 0.05f, 0f)
    }
}

/** Kemajuan elemen ke-[index] dari [count] saat waktu transisi [t] (0..1). */
fun moveEase(style: Int, t: Float, index: Int = 0, count: Int = 1): Float {
    var p = t
    if (style == 5 && count > 1) {
        val step = minOf(0.15f, 0.55f / (count - 1))
        p = ((t - index * step) / (1f - (count - 1) * step)).coerceIn(0f, 1f)
    }
    return if (style >= 4) {   // sedikit melewati tujuan lalu kembali
        val u = p - 1f
        1f + u * u * (2.7f * u + 1.7f)
    } else if (p < 0.5f) 4f * p * p * p else { val u = -2f * p + 2f; 1f - u * u * u / 2f }
}

/** Elemen yang benar-benar digambar sebagai layer (tanpa sumber video utama). */
fun Scene.moveLayers(): List<Source> {
    val usb = usbSource()?.id
    return sources.filter { s ->
        s.visible && when (s.type) {
            SourceType.TEXT -> s.text.isNotBlank()
            SourceType.CAMERA_USB -> s.id == usb
            SourceType.IMAGE, SourceType.LOGO, SourceType.OVERLAY, SourceType.VIDEO, SourceType.BROWSER -> s.uri.isNotEmpty()
            else -> false
        }
    }
}

/** Elemen dianggap sama bila id-nya sama, atau isinya sama (hasil salin ke scene lain). */
fun movePairs(from: List<Source>, to: List<Source>): Map<String, Source> {
    fun content(s: Source) = when (s.type) {
        SourceType.TEXT -> "T:" + s.text
        SourceType.CAMERA_USB -> "USB"
        else -> s.type.name + ":" + s.uri
    }
    val left = from.toMutableList()
    val pairs = mutableMapOf<String, Source>()
    to.forEach { n -> left.firstOrNull { it.id == n.id }?.let { pairs[n.id] = it; left.remove(it) } }
    to.filter { it.id !in pairs }.forEach { n -> left.firstOrNull { content(it) == content(n) }?.let { pairs[n.id] = it; left.remove(it) } }
    return pairs
}
