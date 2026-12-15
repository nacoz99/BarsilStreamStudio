package id.barsil.streamstudio.service

import android.opengl.GLES20
import android.util.Log
import com.pedro.encoder.input.gl.render.filters.`object`.ImageObjectFilterRender
import com.pedro.encoder.input.gl.render.filters.`object`.TextObjectFilterRender

/**
 * Pelindung error OpenGL. Pustaka siaran memeriksa glGetError() di akhir setiap layer, dan bila ada
 * error ia melempar RuntimeException yang mematikan seluruh siaran ("drawFilter end. GL error: 1281").
 * Pemeriksaan itu adalah langkah paling akhir, jadi gambar layer sudah selesai; error yang tersisa
 * cukup dibersihkan supaya siaran tetap jalan, bukan dilempar.
 */
object GlGuard {
    private const val TAG = "BarsilGL"
    @Volatile var faults = 0
        private set

    /** Dipanggil dari catch di draw(). Error selain "GL error" tetap dilempar apa adanya. */
    fun swallow(e: RuntimeException) {
        if (e.message?.contains("GL error") != true) throw e
        faults++
        if (faults <= 5 || faults % 300 == 0) Log.w(TAG, "Error GL diabaikan (#$faults): ${e.message}")
        var n = 0
        while (GLES20.glGetError() != GLES20.GL_NO_ERROR && n++ < 16) { /* kuras */ }
    }
}

/** Filter gambar (widget, logo, penutup transisi) yang kebal terhadap error GL sesaat. */
class GuardedImageFilter : ImageObjectFilterRender() {
    override fun draw() { try { super.draw() } catch (e: RuntimeException) { GlGuard.swallow(e) } }
}

/** Filter teks yang kebal terhadap error GL sesaat. */
class GuardedTextFilter : TextObjectFilterRender() {
    override fun draw() { try { super.draw() } catch (e: RuntimeException) { GlGuard.swallow(e) } }
}
