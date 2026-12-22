package id.barsil.streamstudio.data

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import kotlin.math.atan

/**
 * Lensa ultra lebar kamera belakang. Ada dua cara HP menyediakannya untuk aplikasi pihak ketiga:
 * lewat zoom di bawah 1x pada kamera belakang utama (HP baru), atau sebagai kamera terpisah di daftar kamera.
 * HP yang menyembunyikan lensa itu dari aplikasi pihak ketiga tidak bisa dipakai: hasilnya null.
 */
object UltraWide {
    /** [cameraId] terisi = kamera terpisah; kosong = pakai zoom [minZoom] (kurang dari 1) pada [mainId]. */
    data class Info(val cameraId: String?, val mainId: String, val minZoom: Float)

    private var done = false
    private var cached: Info? = null

    fun detect(ctx: Context): Info? {
        if (!done) { cached = runCatching { find(ctx.applicationContext) }.getOrNull(); done = true }
        return cached
    }

    /** Sudut pandang mendatar (derajat) dari panjang fokus terpendek dan ukuran sensor. */
    private fun fov(c: CameraCharacteristics): Double? {
        val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() ?: return null
        val size = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
        return Math.toDegrees(2.0 * atan(size.width / (2.0 * focal)))
    }

    private fun find(ctx: Context): Info? {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val backs = cm.cameraIdList.filter {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        }
        val mainId = backs.firstOrNull() ?: return null
        val main = cm.getCameraCharacteristics(mainId)
        if (Build.VERSION.SDK_INT >= 30) {
            val range = main.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            if (range != null && range.lower < 0.9f) return Info(null, mainId, range.lower)
        }
        val mainFov = fov(main) ?: return null
        var best: String? = null
        var bestFov = mainFov
        for (id in backs) {
            val f = fov(cm.getCameraCharacteristics(id)) ?: continue
            if (f > bestFov) { best = id; bestFov = f }
        }
        return if (best != null && bestFov >= mainFov + 25 && bestFov >= 90) Info(best, mainId, 1f) else null
    }
}
