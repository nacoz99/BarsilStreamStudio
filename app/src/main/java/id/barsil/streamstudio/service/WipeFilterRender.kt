package id.barsil.streamstudio.service

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLUtils
import com.pedro.encoder.input.gl.render.filters.`object`.BaseObjectFilterRender
import id.barsil.streamstudio.R

/** Transisi wipe: potret scene lama disapu sehingga scene baru di bawahnya terlihat, dihitung di GPU. */
class WipeFilterRender(
    private var old: Bitmap?, private val shape: Int, private val aspect: Float,
    private val flipX: Boolean, private val flipY: Boolean
) : BaseObjectFilterRender() {
    override fun draw() { try { super.draw() } catch (e: RuntimeException) { GlGuard.swallow(e) } }

    @Volatile var progress = 0f
    private var tex = -1

    override fun initGlFilter(context: Context) {
        fragment = R.raw.wipe_fragment
        super.initGlFilter(context)
        setScale(100f, 100f)
        setPosition(0f, 0f)
    }

    override fun drawFilter() {
        super.drawFilter()
        val cur = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_CURRENT_PROGRAM, cur, 0)
        fun u(n: String) = GLES20.glGetUniformLocation(cur[0], n)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE5)
        old?.let { bmp ->
            // Potret diunggah sekali, di thread GL.
            val id = IntArray(1); GLES20.glGenTextures(1, id, 0); tex = id[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
            old = null
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glUniform1i(u("uOld"), 5)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1f(u("uProgress"), progress)
        GLES20.glUniform1f(u("uShape"), shape.toFloat())
        GLES20.glUniform1f(u("uAspect"), aspect)
        GLES20.glUniform1f(u("uFlipX"), if (flipX) 1f else 0f)
        GLES20.glUniform1f(u("uFlipY"), if (flipY) 1f else 0f)
    }

    override fun release() {
        super.release()
        if (tex != -1) { GLES20.glDeleteTextures(1, intArrayOf(tex), 0); tex = -1 }
    }
}
