package id.barsil.streamstudio.service

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.PowerManager
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * MediaPlayer untuk satu lagu. Suaranya keluar sebagai media milik aplikasi ini, sehingga tertangkap
 * jalur "Alert" di MixSource dan ikut tersiar, dengan volume sendiri.
 */
private class MediaSongPlayer(private val ctx: Context) : SongPlayer {
    private var mp: MediaPlayer? = null
    private var ready = false
    private var volume = 0.5f

    override fun load(url: String, onReady: (Int) -> Unit, onDone: () -> Unit, onError: () -> Unit) {
        release()
        val p = MediaPlayer()
        mp = p
        try {
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            p.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK)
            p.setVolume(volume, volume)
            p.setOnPreparedListener { if (mp === p) { ready = true; onReady(it.duration.coerceAtLeast(0)) } }
            p.setOnCompletionListener { if (mp === p) onDone() }
            p.setOnErrorListener { _, _, _ -> if (mp === p) onError(); true }
            p.setDataSource(url)
            p.prepareAsync()
        } catch (e: Exception) {
            android.util.Log.e("BarsilStream", "Song load failed", e)
            onError()
        }
    }

    override fun play() { if (ready) runCatching { mp?.start() } }
    override fun pause() { if (ready) runCatching { mp?.pause() } }
    override fun restart() { if (ready) runCatching { mp?.seekTo(0) } }
    override fun positionMs(): Int = if (ready) runCatching { mp?.currentPosition }.getOrNull() ?: 0 else 0
    override fun setVolume(v: Float) { volume = v; runCatching { mp?.setVolume(v, v) } }
    override fun release() {
        val p = mp ?: return
        mp = null; ready = false
        runCatching { p.reset() }
        p.release()
    }
}

/**
 * Song Request untuk seluruh aplikasi: membaca komentar dari [TikTokChatHub] (koneksi chat yang sama,
 * tidak membuat koneksi baru) dan memutar lagu lewat [SongController]. Panggil dari thread utama.
 */
object SongRequest {
    private const val PREFS = "song_request"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var app: Context? = null
    private lateinit var controller: SongController
    private val _settings = MutableStateFlow(SongSettings())
    val settings: StateFlow<SongSettings> = _settings
    /** Metadata video YouTube yang dipilih; terpisah dari antrean audio Audius/Spotify. */
    private val _youtubeTrack = MutableStateFlow<YouTubeTrack?>(null)
    val youtubeTrack: StateFlow<YouTubeTrack?> = _youtubeTrack
    data class YouTubeRequest(val track: YouTubeTrack, val requester: String)
    private val _youtubeQueue = MutableStateFlow<List<YouTubeRequest>>(emptyList())
    val youtubeQueue: StateFlow<List<YouTubeRequest>> = _youtubeQueue
    private val _youtubePositionMs = MutableStateFlow(0)
    val youtubePositionMs: StateFlow<Int> = _youtubePositionMs
    private val _youtubeDurationMs = MutableStateFlow(0)
    val youtubeDurationMs: StateFlow<Int> = _youtubeDurationMs
    private val _youtubePlaying = MutableStateFlow(false)
    val youtubePlaying: StateFlow<Boolean> = _youtubePlaying
    private val youtubeCooldown = HashMap<String, Long>()
    private var youtubeSeq = 0L
    private val _ytHidden = MutableStateFlow(true)
    /** true = kotak pemutar YouTube disembunyikan dari layar; lagunya tetap berputar. */
    val ytHidden: StateFlow<Boolean> = _ytHidden
    fun setYtHidden(hidden: Boolean) {
        _ytHidden.value = hidden
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean("yt_hidden", hidden)?.apply()
    }

    fun selectYouTube(track: YouTubeTrack?) {
        _youtubeTrack.value = track
        _youtubePositionMs.value = 0
        _youtubeDurationMs.value = 0
        _youtubePlaying.value = false
        val c = app
        if (c != null) {
            if (track != null) runCatching { ContextCompat.startForegroundService(c, Intent(c, SongPlaybackService::class.java)) }
            else runCatching { c.stopService(Intent(c, SongPlaybackService::class.java)) }
        }
    }
    fun updateYouTubeProgress(positionMs: Int, durationMs: Int) {
        _youtubePositionMs.value = positionMs.coerceAtLeast(0)
        _youtubeDurationMs.value = durationMs.coerceAtLeast(0)
    }
    fun updateYouTubePlaying(playing: Boolean) { _youtubePlaying.value = playing }
    fun onYouTubeEnded() {
        _youtubePlaying.value = false
        val next = _youtubeQueue.value.firstOrNull()
        _youtubeQueue.value = _youtubeQueue.value.drop(1)
        selectYouTube(next?.track)
    }
    private suspend fun requestYouTube(query: String, requester: String, host: Boolean = false) {
        val c = app ?: return
        val q = query.trim().take(80)
        if (q.length < 2) return
        if (!host) {
            val until = (youtubeCooldown[requester] ?: 0L) - System.currentTimeMillis()
            if (until > 0) { setYouTubeNotice("@$requester tunggu ${(until + 999) / 1000} detik lagi", true); return }
            youtubeCooldown[requester] = System.currentTimeMillis() + _settings.value.cooldownSec * 1000L
        }
        if (_youtubeQueue.value.size >= _settings.value.maxQueue) { setYouTubeNotice("Antrean YouTube penuh.", true); return }
        try {
            val found = YouTubeApi.search(c, q)
            if (found.isEmpty()) { setYouTubeNotice("Lagu/video '$q' tidak ditemukan atau tidak boleh diputar di luar YouTube.", true); return }
            val maxSec = _settings.value.maxDurationSec
            val track = found.firstOrNull { it.durationSec in 1..maxSec } ?: run { setYouTubeNotice("'$q' terlalu panjang.", true); return }
            val others = found.filter { it.id != track.id && it.durationSec in 1..maxSec }.take(4)
            if (others.isNotEmpty()) youtubeAlts[track.id] = others
            if (_youtubeTrack.value?.id == track.id || _youtubeQueue.value.any { it.track.id == track.id }) {
                setYouTubeNotice("${track.title} sudah ada di antrean.", true); return
            }
            if (_youtubeTrack.value == null) selectYouTube(track)
            else _youtubeQueue.value = _youtubeQueue.value + YouTubeRequest(track, requester)
            setYouTubeNotice("✓ ${track.title} · @$requester", false)
        } catch (e: Exception) {
            setYouTubeNotice(e.message ?: "Pencarian YouTube gagal.", true)
        }
    }
    private var youtubeNoticeAt = 0L
    private fun setYouTubeNotice(message: String, error: Boolean) {
        youtubeNoticeAt = System.currentTimeMillis()
        _youtubeNotice.value = message
    }
    /** YouTube menolak memutar video ini (mis. kode 150/152/153): beri tahu lalu lanjut ke lagu berikutnya. */
    private val youtubeAlts = HashMap<String, List<YouTubeTrack>>()
    fun onYouTubeError(code: Int) {
        val cur = _youtubeTrack.value
        // Coba hasil pencarian lain untuk permintaan yang sama dulu, baru dilewati.
        val alts = cur?.let { youtubeAlts.remove(it.id) }.orEmpty()
        if (cur != null && alts.isNotEmpty()) {
            youtubeAlts[alts.first().id] = alts.drop(1)
            selectYouTube(alts.first())
            return
        }
        val title = cur?.title.orEmpty()
        setYouTubeNotice("\"$title\" tidak bisa diputar di luar YouTube (kode $code), dilewati.", true)
        onYouTubeEnded()
    }
    private val _youtubeNotice = MutableStateFlow("")
    val youtubeNotice: StateFlow<String> = _youtubeNotice
    val state: StateFlow<SongState> get() = controller.state

    fun init(context: Context) {
        if (app != null) return
        val c = context.applicationContext
        app = c
        SpotifyApi.init(c)
        _settings.value = load(c)
        _ytHidden.value = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("yt_hidden", true)
        val audius = MediaSongPlayer(c)
        val spotify = SpotifyPlayer(scope)
        val route = object : SongPlayer {
            private val cur get() = if (_settings.value.source == "spotify") spotify else audius
            override fun load(url: String, onReady: (Int) -> Unit, onDone: () -> Unit, onError: () -> Unit) = cur.load(url, onReady, onDone, onError)
            override fun play() = cur.play()
            override fun pause() = cur.pause()
            override fun restart() = cur.restart()
            override fun positionMs() = cur.positionMs()
            override fun setVolume(v: Float) = audius.setVolume(v)
            override fun release() { audius.release(); spotify.release() }
        }
        controller = SongController(route, { q -> if (_settings.value.source == "spotify") SpotifyApi.search(q) else AudiusApi.search(q) },
            scope, text = { id, en -> tr(id, en) })
        controller.apply(_settings.value)
        scope.launch {
            var seen = -1L
            TikTokChatHub.lines.collect { lines ->
                lines.forEach { if (it.id > seen) {
                    seen = it.id
                    if (_settings.value.source == "youtube") {
                        if (_settings.value.enabled) when (val command = parseSongCommand(it.text)) {
                            is SongCommand.Play -> requestYouTube(command.query, it.user)
                            SongCommand.Queue -> setYouTubeNotice("Antrean YouTube: ${_youtubeQueue.value.size} lagu", false)
                            SongCommand.Current -> setYouTubeNotice(_youtubeTrack.value?.let { track -> "♪ ${track.title} — ${track.channel}" } ?: "Belum ada video diputar.", false)
                            null -> Unit
                        }
                    } else controller.onChat(it.user, it.text, it.avatar)
                } }
            }
        }
        scope.launch {
            // Musik (Audius/Spotify atau video YouTube) sedang bunyi: mic jangan sampai diredam terus.
            combine(controller.state.map { it.phase == SongPhase.PLAYING }, _youtubePlaying) { a, b -> a || b }
                .distinctUntilChanged().collect { AudioLevels.musicSound = it }
        }
        scope.launch {
            controller.state.map { it.phase }.distinctUntilChanged().collectLatest { phase ->
                val active = phase == SongPhase.LOADING || phase == SongPhase.PLAYING
                if (active) {
                    // Start while the app is visible / while its stream foreground service is active.
                    runCatching { ContextCompat.startForegroundService(c, Intent(c, SongPlaybackService::class.java)) }
                } else {
                    runCatching { c.stopService(Intent(c, SongPlaybackService::class.java)) }
                }
                while (phase == SongPhase.PLAYING) {
                    delay(400)
                    controller.tick()
                }
            }
        }
    }

    private fun load(c: Context): SongSettings {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = SongSettings()
        return SongSettings(p.getBoolean("enabled", d.enabled), p.getFloat("volume", d.volume).coerceIn(0f, 1f),
            p.getInt("maxQueue", d.maxQueue), p.getInt("cooldown", d.cooldownSec), p.getInt("maxDuration", d.maxDurationSec),
            notify = p.getBoolean("notify", d.notify), source = p.getString("source", "youtube").orEmpty().let { if (it in setOf("spotify", "youtube")) it else "youtube" })
    }

    fun update(f: (SongSettings) -> SongSettings) {
        val c = app ?: return
        val before = _settings.value
        val n = f(before)
        if (n.source != before.source) {
            controller.reset()   // ganti sumber: hentikan lagu lama dan kosongkan antrean
            if (n.source != "youtube") { _youtubeTrack.value = null; _youtubeQueue.value = emptyList(); updateYouTubeProgress(0, 0) }
        }
        _settings.value = n
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", n.enabled).putFloat("volume", n.volume)
            .putInt("maxQueue", n.maxQueue).putInt("cooldown", n.cooldownSec).putInt("maxDuration", n.maxDurationSec)
            .putBoolean("notify", n.notify).putString("source", n.source).apply()
        controller.apply(n)
    }

    /** Request yang diketik streamer sendiri, juga untuk mencoba tanpa penonton. */
    fun requestFromHost(query: String) {
        val cmd = parseSongCommand(query)
        val q = (cmd as? SongCommand.Play)?.query ?: query.removePrefix("!play").trim()
        if (_settings.value.source == "youtube") { scope.launch { requestYouTube(q, "host", host = true) }; return }
        controller.request(q, "host", host = true)
    }
    fun nextYouTube() = onYouTubeEnded()
    fun clearYouTubeQueue() { _youtubeQueue.value = emptyList() }
    fun removeYouTubeQueue(index: Int) { _youtubeQueue.value = _youtubeQueue.value.toMutableList().also { if (index in it.indices) it.removeAt(index) } }

    fun playPause() { if (_settings.value.source == "youtube") return else controller.playPause() }
    fun next() { if (_settings.value.source == "youtube") onYouTubeEnded() else controller.next() }
    fun previous() { if (_settings.value.source == "youtube") { val prev = _youtubeQueue.value.lastOrNull(); if (prev != null) { _youtubeQueue.value = _youtubeQueue.value.dropLast(1); _youtubeTrack.value?.let { _youtubeQueue.value = listOf(YouTubeRequest(it, "queue")) + _youtubeQueue.value }; selectYouTube(prev.track) } } else controller.previous() }
    fun stop() { if (_settings.value.source == "youtube") { selectYouTube(null); updateYouTubeProgress(0, 0) } else controller.stop() }
    fun remove(key: Long) = controller.remove(key)
    fun clearQueue() = controller.clearQueue()
    fun setStreamPaused(paused: Boolean) { if (app != null) controller.setStreamPaused(paused) }
    fun endSession() { if (app != null) controller.reset() }

    fun phaseLabel(p: SongPhase): String = when (p) {
        SongPhase.IDLE -> tr("Menunggu request", "Waiting for requests")
        SongPhase.LOADING -> tr("Memuat…", "Loading…")
        SongPhase.PLAYING -> tr("Diputar", "Playing")
        SongPhase.PAUSED -> tr("Dijeda", "Paused")
        SongPhase.STOPPED -> tr("Berhenti", "Stopped")
    }

    /** Keadaan untuk elemen overlay (window.barsilFeed). */
    fun feed(): JSONObject {
        val o = JSONObject()
        if (app == null) return o
        val s = state.value
        val set = _settings.value
        val yt = _youtubeTrack.value?.takeIf { set.source == "youtube" }
        val now = System.currentTimeMillis()
        fun item(i: SongItem) = JSONObject().put("title", i.track.title).put("artist", i.track.artist)
            .put("requester", i.requester).put("cover", i.track.cover)
        val current = when {
            yt != null -> JSONObject().put("title", yt.title).put("artist", yt.channel)
                .put("requester", "YouTube").put("cover", "https://i.ytimg.com/vi/${yt.id}/hqdefault.jpg")
            else -> s.current?.let(::item)
        }
        o.put("current", current ?: JSONObject.NULL)
        o.put("phase", if (yt != null) { if (_youtubePlaying.value) "PLAYING" else "PAUSED" } else s.phase.name)
            .put("status", if (yt != null) { if (_youtubePlaying.value) "Diputar" else "Siap diputar" } else phaseLabel(s.phase))
        o.put("position", if (yt != null) _youtubePositionMs.value / 1000 else s.positionMs / 1000)
            .put("duration", if (yt != null) _youtubeDurationMs.value / 1000 else s.durationMs / 1000)
        val visibleQueue = if (yt != null) _youtubeQueue.value.take(5).map { req ->
            JSONObject().put("title", req.track.title).put("artist", req.track.channel)
                .put("requester", req.requester).put("cover", "https://i.ytimg.com/vi/${req.track.id}/hqdefault.jpg")
        } else s.queue.take(5).map(::item)
        o.put("queue", JSONArray().also { a -> visibleQueue.forEach { a.put(it) } })
            .put("count", if (yt != null) _youtubeQueue.value.size else s.queue.size)
        val notice = if (set.source == "youtube") _youtubeNotice.value.takeIf { now - youtubeNoticeAt < 6000 }.orEmpty() else s.notice?.takeIf { set.notify && now - it.atMs < 6000 }?.text.orEmpty()
        o.put("notice", notice.takeIf { set.notify } ?: "")
        o.put("showQueue", now < s.showQueueUntil).put("showSong", now < s.showSongUntil)
        o.put("l", JSONObject().put("next", tr("Berikutnya", "Up next")).put("by", tr("request", "requested by"))
            .put("queue", tr("antrean", "in queue")).put("empty", tr("Belum ada lagu", "No song yet"))
            .put("hint", tr("Ketik !play judul lagu", "Type !play song title")).put("more", tr("lainnya", "more")))
        return o
    }
}
