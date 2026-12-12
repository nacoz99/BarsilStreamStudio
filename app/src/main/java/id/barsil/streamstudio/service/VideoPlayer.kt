package id.barsil.streamstudio.service

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface

/**
 * Pemutar satu layer video. Tetap hidup saat layer diterapkan ulang, jadi video tidak mulai dari awal.
 * Suaranya diputar aplikasi ini sendiri sehingga masuk ke jalur "Alert". Dipanggil dari thread utama.
 */
class VideoPlayer(context: Context, val uri: String, private val onAspect: () -> Unit, onError: () -> Unit) {
    private var mp: MediaPlayer? = MediaPlayer()
    private var surface: Surface? = null
    private var prepared = false
    var aspect = 16f / 9f
        private set

    init {
        try {
            mp?.apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                setDataSource(context, Uri.parse(uri))
                setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) { aspect = w.toFloat() / h; onAspect() } }
                setOnPreparedListener { prepared = true; it.start() }
                setOnErrorListener { _, _, _ -> onError(); true }
                prepareAsync()
            }
        } catch (e: Exception) { release(); onError() }
    }

    fun setOptions(loop: Boolean, muted: Boolean) {
        val p = mp ?: return
        p.isLooping = loop
        val v = if (muted) 0f else 1f
        p.setVolume(v, v)
        // Video yang sudah selesai lalu "Ulangi" dinyalakan: putar lagi.
        if (loop && prepared && !p.isPlaying) p.start()
    }

    fun attach(t: SurfaceTexture) {
        detach()
        val s = Surface(t)
        surface = s
        runCatching { mp?.setSurface(s) }
    }

    fun detach() {
        runCatching { mp?.setSurface(null) }
        surface?.release(); surface = null
    }

    fun release() {
        detach()
        runCatching { mp?.release() }
        mp = null
    }
}
