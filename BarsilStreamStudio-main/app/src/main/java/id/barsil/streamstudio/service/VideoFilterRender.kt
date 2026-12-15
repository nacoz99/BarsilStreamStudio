package id.barsil.streamstudio.service

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import com.pedro.encoder.input.gl.render.filters.`object`.BaseObjectFilterRender
import com.pedro.encoder.utils.gl.GlUtil
import id.barsil.streamstudio.R

/** Pengaturan tampilan video yang dibaca thread GL. Diganti utuh supaya aman antar-thread. */
data class VideoLook(
    /** Bagian kotak yang terisi video (video tampil utuh, sisanya tembus). */
    val fitX: Float = 1f, val fitY: Float = 1f,
    val chroma: Boolean = false, val keyR: Float = 0f, val keyG: Float = 1f, val keyB: Float = 0f,
    val similarity: Float = 0.3f, val smooth: Float = 0.08f, val spill: Float = 0.1f,
    /** Crop: awal (kiri, atas) dan ukuran bagian yang tampil dari kotak penuh. */
    val offX: Float = 0f, val offY: Float = 0f, val sizeX: Float = 1f, val sizeY: Float = 1f
)

/** Layer video di kanvas siaran dengan chroma key. Teksturnya diisi MediaPlayer lewat SurfaceTexture. */
class VideoFilterRender(private val onSurface: (SurfaceTexture) -> Unit) : BaseObjectFilterRender() {
    override fun draw() { try { super.draw() } catch (e: RuntimeException) { GlGuard.swallow(e) } }

    private var tex: SurfaceTexture? = null
    private var prog = -1
    private var uTexM = -1; private var uFit = -1; private var uKey = -1; private var uKeyOn = -1
    private var uOff = -1; private var uSize = -1
    private var uSim = -1; private var uSmooth = -1; private var uSpill = -1
    private val matrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    @Volatile private var frames = false
    @Volatile private var look = VideoLook()

    fun setLook(l: VideoLook) { look = l }

    override fun initGlFilter(context: Context) {
        fragment = R.raw.video_fragment
        super.initGlFilter(context)
        GlUtil.createExternalTextures(streamObjectTextureId.size, streamObjectTextureId, 0)
        val t = SurfaceTexture(streamObjectTextureId[0])
        t.setOnFrameAvailableListener { frames = true }
        tex = t
        Handler(Looper.getMainLooper()).post { onSurface(t) }
    }

    override fun drawFilter() {
        runCatching { tex?.updateTexImage(); tex?.getTransformMatrix(matrix) }
        super.drawFilter()
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, streamObjectTextureId[0])
        val cur = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_CURRENT_PROGRAM, cur, 0)
        if (cur[0] != prog) {
            prog = cur[0]
            fun u(n: String) = GLES20.glGetUniformLocation(prog, n)
            uTexM = u("uTexM"); uFit = u("uFit"); uKey = u("uKey"); uKeyOn = u("uKeyOn")
            uOff = u("uOff"); uSize = u("uSize"); uSim = u("uSim"); uSmooth = u("uSmooth"); uSpill = u("uSpill")
        }
        val l = look
        // Sebelum gambar pertama datang, layer dibuat tembus supaya tidak muncul kotak hitam.
        GLES20.glUniform1f(uAlphaHandle, if (frames) alpha else 0f)
        GLES20.glUniformMatrix4fv(uTexM, 1, false, matrix, 0)
        GLES20.glUniform2f(uFit, l.fitX, l.fitY)
        GLES20.glUniform2f(uOff, l.offX, l.offY)
        GLES20.glUniform2f(uSize, l.sizeX, l.sizeY)
        GLES20.glUniform3f(uKey, l.keyR, l.keyG, l.keyB)
        GLES20.glUniform1f(uKeyOn, if (l.chroma) 1f else 0f)
        GLES20.glUniform1f(uSim, l.similarity)
        GLES20.glUniform1f(uSmooth, l.smooth)
        GLES20.glUniform1f(uSpill, l.spill)
    }

    override fun release() {
        super.release()
        runCatching { tex?.release() }
        tex = null
    }
}
