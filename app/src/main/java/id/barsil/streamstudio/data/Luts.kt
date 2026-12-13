package id.barsil.streamstudio.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * LUT warna dalam bentuk peta 512x512 (8x8 kotak, tiap kotak 64x64; merah ke kanan, hijau ke bawah, biru antar-kotak).
 * Sumber: preset bawaan (dibuat lewat kode), file .cube (LUT 3D), atau PNG 512x512 format standar.
 */
object Luts {
    const val SIZE = 512
    private const val GRID = 64

    private class Preset(val name: String, val fn: (Float, Float, Float) -> FloatArray)

    private fun lum(r: Float, g: Float, b: Float) = 0.299f * r + 0.587f * g + 0.114f * b
    private fun cl(v: Float) = if (v < 0f) 0f else if (v > 1f) 1f else v
    private fun curve(v: Float, k: Float): Float = cl(0.5f + (v - 0.5f) * k)

    private val presets = listOf(
        Preset("Sinematik") { r, g, b ->   // teal di bayangan, oranye di terang
            val l = lum(r, g, b)
            floatArrayOf(curve(r + 0.10f * l - 0.04f, 1.12f), curve(g + 0.01f, 1.10f), curve(b + 0.08f * (1f - l) - 0.04f, 1.10f))
        },
        Preset("Hangat") { r, g, b -> floatArrayOf(cl(r * 1.06f + 0.02f), cl(g * 1.01f), cl(b * 0.90f)) },
        Preset("Dingin") { r, g, b -> floatArrayOf(cl(r * 0.92f), cl(g * 1.00f), cl(b * 1.08f + 0.02f)) },
        Preset("Hitam putih") { r, g, b -> val l = curve(lum(r, g, b), 1.1f); floatArrayOf(l, l, l) },
        Preset("Vintage") { r, g, b ->
            val l = lum(r, g, b)
            floatArrayOf(cl(0.10f + 0.85f * (r * 0.8f + l * 0.2f) + 0.04f), cl(0.08f + 0.85f * (g * 0.85f + l * 0.15f)),
                cl(0.12f + 0.70f * (b * 0.8f + l * 0.2f)))
        },
        Preset("Pudar") { r, g, b ->
            val l = lum(r, g, b)
            floatArrayOf(cl(0.08f + 0.84f * (r * 0.7f + l * 0.3f)), cl(0.08f + 0.84f * (g * 0.7f + l * 0.3f)), cl(0.08f + 0.84f * (b * 0.7f + l * 0.3f)))
        },
        Preset("Cerah") { r, g, b ->
            val l = lum(r, g, b)
            floatArrayOf(curve(l + (r - l) * 1.25f, 1.08f), curve(l + (g - l) * 1.25f, 1.08f), curve(l + (b - l) * 1.25f, 1.08f))
        },
        Preset("Kontras tajam") { r, g, b -> floatArrayOf(curve(r, 1.35f), curve(g, 1.35f), curve(b, 1.35f)) },
        Preset("Kulit halus") { r, g, b ->   // lembutkan kontras dan hangatkan sedikit
            floatArrayOf(cl(0.04f + 0.94f * r + 0.02f), cl(0.04f + 0.94f * g), cl(0.04f + 0.92f * b))
        }
    )

    val presetNames: List<String> get() = presets.map { it.name }
    fun presetRef(name: String) = "preset:$name"
    fun display(name: String): String = tr(name, when (name) {
        "Sinematik" -> "Cinematic"
        "Hangat" -> "Warm"
        "Dingin" -> "Cool"
        "Hitam putih" -> "Black & white"
        "Pudar" -> "Faded"
        "Cerah" -> "Vivid"
        "Kontras tajam" -> "High contrast"
        "Kulit halus" -> "Smooth skin"
        else -> name
    })
    fun labelOf(ref: String): String = when {
        ref.isEmpty() -> tr("Tanpa LUT", "No LUT")
        ref.startsWith("preset:") -> display(ref.removePrefix("preset:"))
        else -> tr("File LUT", "LUT file")
    }

    private val cache = HashMap<String, Bitmap>()

    /** Memuat LUT. Hasil null berarti file tidak bisa dipakai. Panggil dari thread latar. */
    @Synchronized
    fun load(ctx: Context, ref: String): Bitmap? {
        if (ref.isEmpty()) return null
        cache[ref]?.let { return it }
        val bmp = runCatching {
            if (ref.startsWith("preset:")) buildPreset(ref.removePrefix("preset:"))
            else loadFile(ctx, Uri.parse(ref))
        }.getOrNull() ?: return null
        if (cache.size > 6) cache.clear()
        cache[ref] = bmp
        return bmp
    }

    private fun buildPreset(name: String): Bitmap? {
        val p = presets.firstOrNull { it.name == name } ?: return null
        val px = IntArray(SIZE * SIZE)
        for (bi in 0 until GRID) for (gi in 0 until GRID) for (ri in 0 until GRID) {
            val o = p.fn(ri / 63f, gi / 63f, bi / 63f)
            px[((bi / 8) * GRID + gi) * SIZE + (bi % 8) * GRID + ri] = pack(o[0], o[1], o[2])
        }
        return Bitmap.createBitmap(px, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }

    private fun pack(r: Float, g: Float, b: Float): Int =
        (0xFF shl 24) or ((cl(r) * 255f + 0.5f).toInt() shl 16) or ((cl(g) * 255f + 0.5f).toInt() shl 8) or (cl(b) * 255f + 0.5f).toInt()

    private fun loadFile(ctx: Context, uri: Uri): Bitmap? {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (bytes.size > 40_000_000) return null
        val isPng = bytes.size > 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()
        val isJpg = bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
        if (isPng || isJpg) {
            val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            if (b.width != SIZE || b.height != SIZE) return null
            return if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false)
        }
        return parseCube(String(bytes, Charsets.UTF_8))
    }

    /** Membaca LUT 3D format .cube lalu mengubahnya jadi peta 512x512. */
    fun parseCube(text: String): Bitmap? {
        var n = 0
        var data = FloatArray(0)
        var count = 0
        var dmin = 0f; var dmax = 1f
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line[0] == '#') continue
            val first = line[0]
            if (first.isLetter()) {
                val parts = line.split(Regex("\\s+"))
                when (parts[0].uppercase()) {
                    "LUT_3D_SIZE" -> { n = parts.getOrNull(1)?.toIntOrNull() ?: return null; if (n < 2 || n > 129) return null; data = FloatArray(n * n * n * 3) }
                    "LUT_1D_SIZE" -> return null
                    "DOMAIN_MIN" -> dmin = parts.getOrNull(1)?.toFloatOrNull() ?: 0f
                    "DOMAIN_MAX" -> dmax = parts.getOrNull(1)?.toFloatOrNull() ?: 1f
                }
                continue
            }
            if (n == 0) return null
            val v = line.split(Regex("\\s+"))
            if (v.size < 3 || count + 3 > data.size) continue
            val r = v[0].toFloatOrNull() ?: continue
            val g = v[1].toFloatOrNull() ?: continue
            val b = v[2].toFloatOrNull() ?: continue
            data[count++] = r; data[count++] = g; data[count++] = b
        }
        if (n == 0 || count != data.size) return null
        val span = if (dmax - dmin > 1e-6f) dmax - dmin else 1f
        fun at(ri: Int, gi: Int, bi: Int, c: Int) = (data[((bi * n + gi) * n + ri) * 3 + c] - dmin) / span
        val px = IntArray(SIZE * SIZE)
        val s = (n - 1).toFloat()
        for (bi in 0 until GRID) for (gi in 0 until GRID) for (ri in 0 until GRID) {
            val fr = ri / 63f * s; val fg = gi / 63f * s; val fb = bi / 63f * s
            val r0 = min(floor(fr).toInt(), n - 1); val g0 = min(floor(fg).toInt(), n - 1); val b0 = min(floor(fb).toInt(), n - 1)
            val r1 = min(r0 + 1, n - 1); val g1 = min(g0 + 1, n - 1); val b1 = min(b0 + 1, n - 1)
            val tr = fr - r0; val tg = fg - g0; val tb = fb - b0
            val out = FloatArray(3)
            for (c in 0..2) {
                val c00 = at(r0, g0, b0, c) * (1 - tr) + at(r1, g0, b0, c) * tr
                val c10 = at(r0, g1, b0, c) * (1 - tr) + at(r1, g1, b0, c) * tr
                val c01 = at(r0, g0, b1, c) * (1 - tr) + at(r1, g0, b1, c) * tr
                val c11 = at(r0, g1, b1, c) * (1 - tr) + at(r1, g1, b1, c) * tr
                out[c] = (c00 * (1 - tg) + c10 * tg) * (1 - tb) + (c01 * (1 - tg) + c11 * tg) * tb
            }
            px[((bi / 8) * GRID + gi) * SIZE + (bi % 8) * GRID + ri] = pack(out[0], out[1], out[2])
        }
        return Bitmap.createBitmap(px, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }

    /**
     * Pratinjau di HP: terapkan koreksi warna + LUT ke bitmap kecil (versi CPU dari shader siaran).
     * [src] tidak diubah; hasilnya bitmap baru.
     */
    fun applyCpu(src: Bitmap, s: Source, lut: Bitmap?): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h); src.getPixels(px, 0, w, 0, 0, w, h)
        val table = IntArray(SIZE * SIZE)
        val useLut = lut != null && s.lutStrength > 0f
        if (useLut) lut!!.getPixels(table, 0, SIZE, 0, 0, SIZE, SIZE)
        for (i in px.indices) {
            val c = px[i]
            var r = ((c shr 16) and 0xFF) / 255f; var g = ((c shr 8) and 0xFF) / 255f; var b = (c and 0xFF) / 255f
            r += s.brightness; g += s.brightness; b += s.brightness
            r = (r - 0.5f) * s.contrast + 0.5f; g = (g - 0.5f) * s.contrast + 0.5f; b = (b - 0.5f) * s.contrast + 0.5f
            val l = 0.299f * r + 0.587f * g + 0.114f * b
            r = l + (r - l) * s.saturation; g = l + (g - l) * s.saturation; b = l + (b - l) * s.saturation
            r += s.warmth * 0.1f; b -= s.warmth * 0.1f
            r = cl(r); g = cl(g); b = cl(b)
            if (useLut) {
                val bi = (b * 63f + 0.5f).toInt(); val ri = (r * 63f + 0.5f).toInt(); val gi = (g * 63f + 0.5f).toInt()
                val t = table[((bi / 8) * GRID + gi) * SIZE + (bi % 8) * GRID + ri]
                val k = s.lutStrength
                r += (((t shr 16) and 0xFF) / 255f - r) * k; g += (((t shr 8) and 0xFF) / 255f - g) * k; b += ((t and 0xFF) / 255f - b) * k
            }
            px[i] = pack(r, g, b)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}
