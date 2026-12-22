package id.barsil.streamstudio.data

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.Build
import kotlin.math.atan

/**
 * Lensa ultra lebar kamera belakang. Ada dua cara HP menyediakannya untuk aplikasi pihak ketiga:
 * lewat zoom di bawah 1x pada kamera belakang utama (HP baru), atau sebagai kamera terpisah.
 * Kamera terpisah dicari di daftar resmi, di kamera fisik milik kamera gabungan, dan di id 0-9 yang
 * tidak didaftarkan (sebagian HP menyembunyikan lensanya tetapi masih mau membukanya).
 */
object UltraWide {
    /**
     * [cameraId] terisi = buka kamera itu; kosong = pakai kamera utama [mainId]. Bila [minZoom] kurang dari 1,
     * zoom diturunkan ke nilai itu setelah kamera terbuka (kamera gabungan: zoom 0,6x = lensa ultra lebar).
     */
    data class Info(val cameraId: String?, val mainId: String, val minZoom: Float)

    private var done = false
    private var cached: Info? = null

    fun detect(ctx: Context): Info? {
        if (!done) { cached = runCatching { find(ctx.applicationContext) }.getOrNull(); done = true }
        return cached
    }

    private fun failedPrefs(ctx: Context) = ctx.getSharedPreferences("ultrawide", Context.MODE_PRIVATE)

    /** Lensa yang ternyata tidak bisa dibuka dicatat, supaya tidak dicoba lagi. */
    fun markFailed(ctx: Context, id: String) {
        val p = failedPrefs(ctx)
        p.edit().putStringSet("failed", (p.getStringSet("failed", emptySet()).orEmpty() + id)).apply()
        done = false
    }

    /** Sudut pandang mendatar (derajat) dari panjang fokus terpendek dan ukuran sensor. */
    private fun fov(c: CameraCharacteristics): Double? {
        val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() ?: return null
        val size = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
        return Math.toDegrees(2.0 * atan(size.width / (2.0 * focal)))
    }

    private fun candidates(cm: CameraManager): Map<String, CameraCharacteristics> {
        val out = LinkedHashMap<String, CameraCharacteristics>()
        fun add(id: String) { if (id !in out) runCatching { out[id] = cm.getCameraCharacteristics(id) } }
        cm.cameraIdList.forEach(::add)
        if (Build.VERSION.SDK_INT >= 28) cm.cameraIdList.forEach { id -> out[id]?.physicalCameraIds?.forEach(::add) }
        for (i in 0..9) add(i.toString())   // id yang tidak didaftarkan tetapi mungkin masih terbaca
        return out
    }

    private fun isBack(c: CameraCharacteristics) = c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK

    private fun find(ctx: Context): Info? {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val failed = failedPrefs(ctx).getStringSet("failed", emptySet()).orEmpty()
        val all = candidates(cm)
        val mainId = cm.cameraIdList.firstOrNull { all[it]?.let(::isBack) == true } ?: return null
        val main = all.getValue(mainId)
        if (Build.VERSION.SDK_INT >= 30) {
            val range = main.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            if (range != null && range.lower < 0.9f) return Info(null, mainId, range.lower)
        }
        // Kamera gabungan (logis) yang tersembunyi tetapi punya zoom di bawah 1x: dibuka lalu di-zoom ke batas
        // bawahnya, itulah lensa ultra lebar. Cara ini yang paling mungkin berhasil di HP yang menyembunyikan lensanya.
        if (Build.VERSION.SDK_INT >= 30) {
            for ((id, c) in all) {
                if (id in failed || id == mainId || !isBack(c)) continue
                val range = c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE) ?: continue
                if (range.lower < 0.9f) return Info(id, mainId, range.lower)
            }
        }
        val mainFov = fov(main) ?: return null
        var best: String? = null
        var bestFov = mainFov
        for ((id, c) in all) {
            if (id in failed || !isBack(c)) continue
            val f = fov(c) ?: continue
            if (f > bestFov) { best = id; bestFov = f }
        }
        return if (best != null && bestFov >= mainFov + 25 && bestFov >= 90) Info(best, mainId, 1f) else null
    }

    /** Laporan semua kamera yang terbaca, untuk dikirim ke pengembang bila lensa ultra lebar tidak ditemukan. */
    fun report(ctx: Context): String = buildString {
        runCatching {
            val cm = ctx.getSystemService(CameraManager::class.java)
            appendLine("Android ${Build.VERSION.SDK_INT} · ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Daftar resmi: " + cm.cameraIdList.joinToString())
            for ((id, c) in candidates(cm)) {
                val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_BACK -> "belakang"
                    CameraCharacteristics.LENS_FACING_FRONT -> "depan"
                    else -> "lain"
                }
                val listed = if (id in cm.cameraIdList) "resmi" else "tersembunyi"
                val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.joinToString { "%.2f".format(it) } ?: "?"
                val width = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.width?.let { "%.2f".format(it) } ?: "?"
                val angle = fov(c)?.let { "%.0f".format(it) + "°" } ?: "?"
                val zoom = if (Build.VERSION.SDK_INT >= 30) c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { "${it.lower}-${it.upper}" } ?: "?" else "-"
                val multi = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    ?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA) == true
                val physical = if (Build.VERSION.SDK_INT >= 28) c.physicalCameraIds.joinToString() else ""
                appendLine("• id $id ($listed, $facing): fokus $focal mm, sensor $width mm, sudut $angle, zoom $zoom" +
                    (if (multi) ", gabungan[$physical]" else ""))
            }
            val d = detect(ctx)
            appendLine("Hasil deteksi: " + when {
                d == null -> "lensa ultra lebar tidak ditemukan"
                d.cameraId != null -> "kamera terpisah id ${d.cameraId}"
                else -> "zoom ${d.minZoom}x pada id ${d.mainId}"
            })
        }.onFailure { appendLine("Gagal membaca kamera: ${it.message}") }
    }
}
