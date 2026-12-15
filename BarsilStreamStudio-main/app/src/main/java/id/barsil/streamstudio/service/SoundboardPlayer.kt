package id.barsil.streamstudio.service

import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/**
 * Memutar suara soundboard di dalam aplikasi ini. Karena diputar oleh aplikasi sendiri, suaranya
 * otomatis ikut tertangkap jalur "Alert" (berdasarkan UID aplikasi) dan tersiar ke penonton.
 * Dipanggil dari thread utama.
 */
object SoundboardPlayer {
    private val players = HashMap<String, MediaPlayer>()
    /** Id tombol yang sedang berbunyi. */
    val playing = MutableStateFlow<Set<String>>(emptySet())

    /** Ketuk sekali memutar; ketuk lagi saat berbunyi menghentikan. */
    fun toggle(file: File, id: String, volume: Float) {
        if (players.containsKey(id)) { stop(id); return }
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            mp.setDataSource(file.absolutePath)
            mp.setVolume(volume, volume)
            mp.setOnPreparedListener { it.start() }
            mp.setOnCompletionListener { stop(id) }
            mp.setOnErrorListener { _, _, _ -> stop(id); true }
            players[id] = mp
            playing.value = players.keys.toSet()
            mp.prepareAsync()
        } catch (e: Exception) {
            players.remove(id)
            runCatching { mp.release() }
            playing.value = players.keys.toSet()
        }
    }

    fun stop(id: String) {
        players.remove(id)?.let { runCatching { it.stop() }; runCatching { it.release() } }
        playing.value = players.keys.toSet()
    }

    fun stopAll() = players.keys.toList().forEach { stop(it) }
}
