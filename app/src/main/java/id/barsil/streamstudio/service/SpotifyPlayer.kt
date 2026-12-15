package id.barsil.streamstudio.service

import id.barsil.streamstudio.data.*
import kotlinx.coroutines.*

/**
 * Pemutar yang menyuruh aplikasi Spotify di HP memutar satu lagu. Antrean tetap milik Barsil (SongController),
 * Spotify hanya memutar lagu yang sedang giliran. Selesainya lagu dibaca dengan memeriksa status tiap detik.
 */
class SpotifyPlayer(private val scope: CoroutineScope) : SongPlayer {
    private var job: Job? = null
    private var uri = ""
    private var pos = 0
    private var at = 0L
    private var running = false
    private var active = false

    private fun fail(e: Exception, onError: () -> Unit) {
        val r = e as? SpotifyException
        android.util.Log.w("BarsilStream", "Spotify call failed: ${r?.code ?: e.javaClass.simpleName}")
        onError()
    }

    override fun load(url: String, onReady: (Int) -> Unit, onDone: () -> Unit, onError: () -> Unit) {
        job?.cancel()
        uri = url; pos = 0; running = false; active = true
        val id = url.substringAfterLast(':')
        job = scope.launch {
            try {
                SpotifyApi.play(url)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { fail(e, onError); return@launch }
            at = System.currentTimeMillis(); running = true
            onReady(0)
            var misses = 0
            var seenOurs = false
            while (isActive) {
                delay(1000)
                val s = try { SpotifyApi.playback() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                if (s == null) { if (++misses >= 6 && seenOurs) { onDone(); return@launch }; continue }
                misses = 0
                if (s.trackId != id) { if (seenOurs) { onDone(); return@launch } else continue }   // belum berpindah ke lagu kita
                seenOurs = true
                pos = s.progressMs; at = System.currentTimeMillis(); running = s.playing
                // Selesai bila sisa waktu tinggal sebentar, sebelum Spotify melompat ke lagu lain sendiri.
                if (s.durationMs > 0 && s.progressMs >= s.durationMs - 1500) { onDone(); return@launch }
            }
        }
    }

    private fun cmd(f: suspend () -> Unit) { scope.launch { try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { } } }
    override fun play() { running = true; at = System.currentTimeMillis(); if (active) cmd { SpotifyApi.resume() } }
    override fun pause() { pos = positionMs(); running = false; if (active) cmd { SpotifyApi.pause() } }
    override fun restart() { pos = 0; at = System.currentTimeMillis(); cmd { SpotifyApi.seekStart() } }
    override fun positionMs(): Int = if (running) pos + (System.currentTimeMillis() - at).toInt() else pos
    override fun setVolume(v: Float) {}   // volume diatur di mixer "Suara HP" dan di Spotify
    override fun release() {
        job?.cancel(); job = null
        running = false; pos = 0
        if (active) { active = false; cmd { SpotifyApi.pause() } }   // Stop benar-benar menghentikan Spotify
    }
}
