package id.barsil.streamstudio.ui.preview

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.pedro.library.generic.GenericStream

/**
 * Engine hanya punya satu tempat pratinjau. Kalau ada beberapa (mis. layar biasa dan mode besar),
 * yang terbaru dipakai; saat ditutup, kembali ke yang sebelumnya.
 * Memakai SurfaceView: surface-nya dilepas saat aplikasi di latar belakang, jadi siaran tidak ikut tertahan.
 */
internal object PreviewTargets {
    private val targets = LinkedHashMap<SurfaceHolder, Pair<Int, Int>>()

    fun set(stream: GenericStream, h: SurfaceHolder, width: Int, height: Int) {
        val known = h in targets
        targets[h] = width to height
        if (!known) show(stream)
        else if (targets.keys.last() === h) stream.getGlInterface().setPreviewResolution(width, height)
    }

    fun remove(stream: GenericStream, h: SurfaceHolder) {
        if (targets.remove(h) != null) show(stream)
    }

    private fun show(stream: GenericStream) {
        runCatching {
            if (stream.isOnPreview) stream.stopPreview()
            val (h, size) = targets.entries.lastOrNull() ?: return
            // Engine yang sudah berhenti tidak boleh dinyalakan lagi lewat pratinjau.
            if ((stream.isStreaming || stream.isRecording) && h.surface.isValid) stream.startPreview(h.surface, size.first, size.second)
        }
    }
}

/** Hasil siaran yang sedang dikirim (kamera/layar + semua layer). */
@Composable
fun LivePreview(stream: GenericStream) {
    key(stream) {
        AndroidView({ ctx ->
            SurfaceView(ctx).also { v ->
                v.holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {}
                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
                        PreviewTargets.set(stream, holder, width, height)
                    override fun surfaceDestroyed(holder: SurfaceHolder) = PreviewTargets.remove(stream, holder)
                })
            }
        }, Modifier.fillMaxSize())
    }
}
