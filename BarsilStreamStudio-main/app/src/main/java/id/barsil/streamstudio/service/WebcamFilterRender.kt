package id.barsil.streamstudio.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Handler
import android.os.Looper
import com.pedro.encoder.input.gl.render.filters.`object`.BaseObjectFilterRender
import com.pedro.encoder.utils.gl.GlUtil
import id.barsil.streamstudio.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Pengaturan tampilan webcam yang dibaca thread GL. Diganti utuh (immutable) supaya aman antar-thread. */
data class WebcamLook(
    val brightness: Float = 0f, val contrast: Float = 1f, val saturation: Float = 1f, val warmth: Float = 0f,
    val lutStrength: Float = 0f, val rotation: Int = 0, val mirror: Boolean = false, val flipV: Boolean = false,
    /** Pemotongan agar gambar memenuhi kotak tanpa melar (1 = tidak dipotong). */
    val cropX: Float = 1f, val cropY: Float = 1f,
    /** Potongan pilihan pengguna: awal (kiri, atas) dan ukuran bagian yang dipakai. */
    val trimX: Float = 0f, val trimY: Float = 0f, val trimW: Float = 1f, val trimH: Float = 1f,
    /** true = hitam pekat dibuat tembus pandang. */
    val keyBlack: Boolean = false
)

/**
 * Menggambar webcam USB sebagai layer di kanvas siaran (bisa diposisikan seperti gambar), lengkap dengan
 * koreksi warna, LUT, rotasi, dan cermin. Teksturnya berasal dari SurfaceTexture yang diisi webcam.
 */
class WebcamFilterRender(private val onSurface: (SurfaceTexture) -> Unit) : BaseObjectFilterRender() {
    override fun draw() { try { super.draw() } catch (e: RuntimeException) { GlGuard.swallow(e) } }

    private var tex: SurfaceTexture? = null
    private var prog = -1
    private var uKey = -1
    private var uOff = -1; private var uSize = -1
    private var uLut = -1; private var uCrop = -1; private var uRot = -1; private var uFlip = -1
    private var uBright = -1; private var uContrast = -1; private var uSat = -1; private var uWarm = -1; private var uLutAmt = -1
    private var lutTex = -1
    private var lutReady = false
    @Volatile private var pendingLut: Bitmap? = null
    @Volatile private var dropLut = false
    @Volatile private var look = WebcamLook()

    fun setLook(l: WebcamLook) { look = l }
    /** Bitmap harus 512x512 (peta LUT 8x8 kotak, masing-masing 64x64). null = lepas LUT. */
    fun setLut(bmp: Bitmap?) { if (bmp == null) { pendingLut = null; dropLut = true } else { dropLut = false; pendingLut = bmp } }

    override fun initGlFilter(context: Context) {
        fragment = R.raw.webcam_fragment
        super.initGlFilter(context)
        GlUtil.createExternalTextures(streamObjectTextureId.size, streamObjectTextureId, 0)
        val t = SurfaceTexture(streamObjectTextureId[0])
        t.setDefaultBufferSize(getWidth(), getHeight())
        tex = t
        Handler(Looper.getMainLooper()).post { onSurface(t) }
    }

    override fun drawFilter() {
        runCatching { tex?.updateTexImage() }
        super.drawFilter()
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, streamObjectTextureId[0])

        val cur = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_CURRENT_PROGRAM, cur, 0)
        if (cur[0] != prog) {
            prog = cur[0]
            fun u(n: String) = GLES20.glGetUniformLocation(prog, n)
            uKey = u("uKey"); uOff = u("uOff"); uSize = u("uSize"); uLut = u("uLut"); uCrop = u("uCrop"); uRot = u("uRotCS"); uFlip = u("uFlip")
            uBright = u("uBright"); uContrast = u("uContrast"); uSat = u("uSat"); uWarm = u("uWarm"); uLutAmt = u("uLutAmt")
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
        val rad = (l.rotation % 360) * PI.toFloat() / 180f
        GLES20.glUniform1f(uAlphaHandle, alpha)
        GLES20.glUniform1f(uKey, if (l.keyBlack) 1f else 0f)
        GLES20.glUniform2f(uCrop, l.cropX, l.cropY)
        GLES20.glUniform2f(uOff, l.trimX, l.trimY)
        GLES20.glUniform2f(uSize, l.trimW, l.trimH)
        GLES20.glUniform2f(uRot, cos(rad), sin(rad))
        GLES20.glUniform2f(uFlip, if (l.mirror) -1f else 1f, if (l.flipV) -1f else 1f)
        GLES20.glUniform1f(uBright, l.brightness)
        GLES20.glUniform1f(uContrast, l.contrast)
        GLES20.glUniform1f(uSat, l.saturation)
        GLES20.glUniform1f(uWarm, l.warmth)
        GLES20.glUniform1f(uLutAmt, if (lutReady) l.lutStrength else 0f)
    }

    override fun release() {
        super.release()
        runCatching { tex?.release() }
        tex = null
        if (lutTex != -1) { GLES20.glDeleteTextures(1, intArrayOf(lutTex), 0); lutTex = -1 }
        lutReady = false
    }
}
