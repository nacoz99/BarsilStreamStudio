package id.barsil.streamstudio.service

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLUtils
import com.pedro.encoder.input.gl.render.filters.`object`.BaseObjectFilterRender
import id.barsil.streamstudio.R

/**
 * Koreksi warna + LUT untuk kamera HP (video utama). Dipasang sebagai filter paling bawah, sehingga
 * hanya gambar kamera yang berubah, bukan overlay di atasnya.
 */
class CameraColorFilterRender : BaseObjectFilterRender() {
    override fun draw() { try { super.draw() } catch (e: RuntimeException) { GlGuard.swallow(e) } }

    private var prog = -1
    private var uLut = -1; private var uBright = -1; private var uContrast = -1
    private var uSat = -1; private var uWarm = -1; private var uLutAmt = -1
    private var lutTex = -1
    private var uOff = -1; private var uSize = -1; private var uCrop = -1; private var uRot = -1; private var uFlip = -1
    private var lutReady = false
    @Volatile private var pendingLut: Bitmap? = null
    @Volatile private var dropLut = false
    @Volatile private var look = WebcamLook()

    fun setLook(l: WebcamLook) { look = l }
    /** Bitmap 512x512 (lihat Luts). null = lepas LUT. */
    fun setLut(bmp: Bitmap?) { if (bmp == null) { pendingLut = null; dropLut = true } else { dropLut = false; pendingLut = bmp } }

    override fun initGlFilter(context: Context) {
        fragment = R.raw.camera_color_fragment
        super.initGlFilter(context)
    }

    override fun drawFilter() {
        super.drawFilter()
        val cur = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_CURRENT_PROGRAM, cur, 0)
        if (cur[0] != prog) {
            prog = cur[0]
            fun u(n: String) = GLES20.glGetUniformLocation(prog, n)
            uOff = u("uOff"); uSize = u("uSize"); uCrop = u("uCrop"); uRot = u("uRotCS"); uFlip = u("uFlip")
            uLut = u("uLut"); uBright = u("uBright"); uContrast = u("uContrast")
            uSat = u("uSat"); uWarm = u("uWarm"); uLutAmt = u("uLutAmt")
        }
        // LUT diunggah di thread GL.
        if (dropLut) { dropLut = false; lutReady = false }
        pendingLut?.let { b ->
            pendingLut = null
            if (lutTex == -1) {
                val id = IntArray(1); GLES20.glGenTextures(1, id, 0); lutTex = id[0]
            }
            GLES20.glActiveTexture(GLES20.GL_TEXTURE5)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTex)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0)
            lutReady = true
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE5)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, if (lutReady) lutTex else 0)
        GLES20.glUniform1i(uLut, 5)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

        val l = look
        val rad = l.rotation * Math.PI.toFloat() / 180f
        GLES20.glUniform2f(uCrop, l.cropX, l.cropY)
        GLES20.glUniform2f(uRot, kotlin.math.cos(rad), kotlin.math.sin(rad))
        GLES20.glUniform2f(uFlip, if (l.mirror) -1f else 1f, if (l.flipV) -1f else 1f)
        GLES20.glUniform2f(uOff, l.trimX, l.trimY)
        GLES20.glUniform2f(uSize, l.trimW, l.trimH)
        GLES20.glUniform1f(uBright, l.brightness)
        GLES20.glUniform1f(uContrast, l.contrast)
        GLES20.glUniform1f(uSat, l.saturation)
        GLES20.glUniform1f(uWarm, l.warmth)
        GLES20.glUniform1f(uLutAmt, if (lutReady) l.lutStrength else 0f)
    }

    override fun release() {
        super.release()
        if (lutTex != -1) { GLES20.glDeleteTextures(1, intArrayOf(lutTex), 0); lutTex = -1 }
        lutReady = false
    }
}
