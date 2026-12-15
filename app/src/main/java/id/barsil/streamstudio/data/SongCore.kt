package id.barsil.streamstudio.data

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.Normalizer

/*
 * Logika Song Request: perintah chat, pencocokan hasil pencarian, antrean, dan urutan putar.
 * Sengaja tanpa kelas Android supaya bisa diuji di komputer; pemutar dan pencarian disuntikkan dari luar.
 */

data class SongTrack(
    val id: String, val title: String, val artist: String, val durationSec: Int,
    val cover: String, val streamUrl: String
)

data class SongItem(val key: Long, val track: SongTrack, val requester: String, val avatar: String = "")

data class SongSettings(
    val enabled: Boolean = false,
    /** Volume musik saja (0..1), terpisah dari volume Alert di mixer. */
    val volume: Float = 0.5f,
    val maxQueue: Int = 10,
    val cooldownSec: Int = 60,
    val maxDurationSec: Int = 420,
    /** "audius", "spotify", atau "youtube" (pemutar resmi YouTube di layar). */
    val source: String = "youtube",
    /** Tampilkan pemberitahuan request di overlay siaran. */
    val notify: Boolean = true,
    /** Tema tampilan overlay: dark, neon, sunset, glass, light, minimal, tiktok. */
    val theme: String = "dark"
)

enum class SongPhase { IDLE, LOADING, PLAYING, PAUSED, STOPPED }

data class SongNotice(val text: String, val atMs: Long, val error: Boolean)

data class SongState(
    val current: SongItem? = null,
    val queue: List<SongItem> = emptyList(),
    val phase: SongPhase = SongPhase.IDLE,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val searching: Int = 0,
    val notice: SongNotice? = null,
    /** Diisi perintah !queue / !song: overlay menonjolkan bagian itu sampai waktu ini. */
    val showQueueUntil: Long = 0,
    val showSongUntil: Long = 0
)

sealed class SongCommand {
    data class Play(val query: String) : SongCommand()
    object Queue : SongCommand()
    object Current : SongCommand()
}

private val PLAY = Regex("^!play(?:\\s+(.*))?$", RegexOption.IGNORE_CASE)

/** Null untuk komentar biasa. */
fun parseSongCommand(text: String): SongCommand? {
    val t = text.trim()
    if (!t.startsWith("!")) return null
    if (t.equals("!queue", true)) return SongCommand.Queue
    if (t.equals("!song", true)) return SongCommand.Current
    val q = PLAY.matchEntire(t)?.groupValues?.get(1)?.trim() ?: return null
    return if (q.length < 2) null else SongCommand.Play(q.take(80))
}

object SongMatch {
    fun words(text: String): List<String> = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Teks yang dicoba dicari, berurutan. Untuk "penyanyi - judul" dicoba juga judulnya saja. */
    fun queries(query: String): List<String> {
        val parts = query.split(Regex("\\s+[-–—]\\s+"), limit = 2)
        val full = parts.joinToString(" ").trim()
        return if (parts.size == 2 && parts[1].isNotBlank()) listOf(full, parts[1].trim()) else listOf(full)
    }

    /** Bagian kata request yang ada di judul atau nama penyanyi (0..1). */
    fun score(query: String, t: SongTrack): Float {
        val q = words(query).distinct()
        if (q.isEmpty()) return 0f
        val have = words(t.title + " " + t.artist)
        val joined = have.joinToString("")
        return q.count { w -> have.any { it == w || (w.length >= 4 && it.startsWith(w)) } || (w.length >= 5 && w in joined) }
            .toFloat() / q.size
    }

    /** Lagu yang cukup cocok dengan request; urutan hasil pencarian dipakai bila nilainya sama. */
    fun matches(query: String, found: List<SongTrack>): List<SongTrack> =
        found.map { it to score(query, it) }.filter { it.second >= 0.6f }.sortedByDescending { it.second }.map { it.first }
}

/** Pemutar audio. Semua callback dipanggil di thread yang sama dengan pemanggil. */
interface SongPlayer {
    fun load(url: String, onReady: (durationMs: Int) -> Unit, onDone: () -> Unit, onError: () -> Unit)
    fun play()
    fun pause()
    fun restart()
    fun positionMs(): Int
    fun setVolume(v: Float)
    fun release()
}

/** Semua fungsi dipanggil dari satu thread (thread utama di aplikasi). */
class SongController(
    private val player: SongPlayer,
    private val search: suspend (String) -> List<SongTrack>,
    private val scope: CoroutineScope,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val text: (id: String, en: String) -> String = { _, en -> en },
    private val loadTimeoutMs: Long = 25_000
) {
    private val _state = MutableStateFlow(SongState())
    val state: StateFlow<SongState> = _state
    var settings = SongSettings()
        private set

    private val history = ArrayDeque<SongItem>()
    private val lastRequest = HashMap<String, Long>()
    private val pending = HashSet<String>()
    private val order = Mutex()   // pencarian diselesaikan sesuai urutan datang, jadi antrean tetap FIFO
    private var seq = 0L
    private var session = 0
    private var load = 0
    private var pauseWanted = false
    private var heldByStream = false

    private val s get() = _state.value
    private fun set(f: (SongState) -> SongState) { _state.value = f(_state.value) }

    fun apply(next: SongSettings) {
        val wasOn = settings.enabled
        settings = next
        player.setVolume(next.volume)
        if (wasOn && !next.enabled) reset()
    }

    private fun say(message: String, error: Boolean = false) = set { it.copy(notice = SongNotice(message, now(), error)) }

    fun onChat(user: String, message: String, avatar: String = "") {
        if (!settings.enabled) return
        when (val c = parseSongCommand(message) ?: return) {
            is SongCommand.Play -> request(c.query, user, avatar)
            SongCommand.Queue -> {
                set { it.copy(showQueueUntil = now() + 10_000) }
                say(if (s.queue.isEmpty()) text("Antrean kosong. Ketik !play judul", "Queue is empty. Type !play title")
                    else text("Antrean: ${s.queue.size} lagu", "Queue: ${s.queue.size} songs"))
            }
            SongCommand.Current -> {
                set { it.copy(showSongUntil = now() + 10_000) }
                val c2 = s.current
                say(if (c2 == null) text("Belum ada lagu. Ketik !play judul", "Nothing playing. Type !play title")
                    else "♪ ${c2.track.title} — ${c2.track.artist}")
            }
        }
    }

    /** [host] = diketik streamer sendiri di aplikasi: tanpa cooldown. */
    fun request(query: String, user: String, avatar: String = "", host: Boolean = false) {
        if (!settings.enabled) { say(text("Aktifkan Song Request dulu.", "Turn on Song Request first."), true); return }
        val q = query.trim().take(80)
        if (q.length < 2) return
        if (!host) {
            val wait = (lastRequest[user] ?: Long.MIN_VALUE / 2) + settings.cooldownSec * 1000L - now()
            if (wait > 0) { say(text("@$user tunggu ${(wait + 999) / 1000} detik lagi", "@$user wait ${(wait + 999) / 1000}s"), true); return }
        }
        val key = SongMatch.words(q).joinToString(" ")
        if (key.isEmpty()) return
        if (key in pending) { say(text("\"$q\" sedang dicari", "\"$q\" is already being searched"), true); return }
        if (s.queue.size + pending.size >= settings.maxQueue) { say(text("Antrean penuh, coba lagi nanti", "Queue is full, try again later"), true); return }
        if (!host) lastRequest[user] = now()
        pending += key
        set { it.copy(searching = pending.size) }
        val mine = session
        scope.launch {
            order.withLock {
                if (mine != session) return@withLock
                var found = emptyList<SongTrack>()
                var failed = false
                for (variant in SongMatch.queries(q)) {
                    val raw = try { search(variant) } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true; break }
                    found = SongMatch.matches(SongMatch.queries(q).first(), raw)
                    if (found.isNotEmpty()) break
                }
                if (mine != session) return@withLock
                pending -= key
                set { it.copy(searching = pending.size) }
                accept(q, user, avatar, found, failed)
            }
        }
    }

    private fun accept(q: String, user: String, avatar: String, found: List<SongTrack>, failed: Boolean) {
        if (failed) {
            lastRequest.remove(user)   // bukan salah penonton
            say(text("Pencarian gagal. Periksa koneksi internet.", "Search failed. Check the internet connection."), true); return
        }
        if (found.isEmpty()) { say(text("Lagu \"$q\" tidak ditemukan", "\"$q\" was not found"), true); return }
        val fit = found.firstOrNull { it.durationSec in 1..settings.maxDurationSec }
        if (fit == null) { say(text("\"$q\" terlalu panjang", "\"$q\" is too long"), true); return }
        if (s.current?.track?.id == fit.id || s.queue.any { it.track.id == fit.id }) {
            say(text("\"${fit.title}\" sudah ada di antrean", "\"${fit.title}\" is already queued"), true); return
        }
        set { it.copy(queue = it.queue + SongItem(++seq, fit, user, avatar)) }
        say("✓ ${fit.title} — ${fit.artist} · @$user")
        if (s.current == null && s.phase != SongPhase.STOPPED) advance()
    }

    private fun remember(item: SongItem?) {
        if (item == null) return
        history.addLast(item)
        while (history.size > 20) history.removeFirst()
    }

    private fun advance(keepHistory: Boolean = true) {
        if (keepHistory) remember(s.current)
        val next = s.queue.firstOrNull()
        if (next == null) {
            load++
            player.release()
            set { it.copy(current = null, phase = SongPhase.IDLE, positionMs = 0, durationMs = 0) }
        } else start(next, s.queue.drop(1))
    }

    private fun start(item: SongItem, queue: List<SongItem>) {
        val mine = ++load
        pauseWanted = false
        set { it.copy(current = item, queue = queue, phase = SongPhase.LOADING, positionMs = 0, durationMs = item.track.durationSec * 1000) }
        fun failed() {
            if (mine != load) return
            say(text("\"${item.track.title}\" gagal dimuat, dilewati", "\"${item.track.title}\" failed to load, skipped"), true)
            advance(keepHistory = false)
        }
        player.load(item.track.streamUrl,
            onReady = { duration ->
                if (mine == load) {
                    if (duration > 0) set { it.copy(durationMs = duration) }
                    if (pauseWanted) set { it.copy(phase = SongPhase.PAUSED) }
                    else { player.play(); set { it.copy(phase = SongPhase.PLAYING) } }
                }
            },
            onDone = { if (mine == load) advance() },
            onError = ::failed)
        scope.launch {
            delay(loadTimeoutMs)
            if (mine == load && s.phase == SongPhase.LOADING) failed()
        }
    }

    fun playPause() {
        heldByStream = false
        when (s.phase) {
            SongPhase.PLAYING -> { player.pause(); set { it.copy(phase = SongPhase.PAUSED) } }
            SongPhase.PAUSED -> { player.play(); set { it.copy(phase = SongPhase.PLAYING) } }
            SongPhase.LOADING -> pauseWanted = !pauseWanted
            SongPhase.IDLE, SongPhase.STOPPED -> {
                val c = s.current
                set { it.copy(phase = SongPhase.IDLE) }
                if (c != null) start(c, s.queue) else advance()
            }
        }
    }

    /** Lagu berikutnya (juga dipakai tombol Skip). */
    fun next() {
        if (s.current == null && s.queue.isEmpty()) return
        advance()
    }

    fun previous() {
        val c = s.current
        if (c != null && s.phase != SongPhase.STOPPED && s.phase != SongPhase.LOADING && (player.positionMs() > 5000 || history.isEmpty())) {
            player.restart(); set { it.copy(positionMs = 0) }; return
        }
        val prev = history.removeLastOrNull() ?: return
        start(prev, if (c != null) listOf(c) + s.queue else s.queue)
    }

    /** Audio benar-benar berhenti. Request baru tetap masuk antrean tetapi tidak diputar sampai tombol Play ditekan. */
    fun stop() {
        load++
        heldByStream = false
        player.release()
        set { it.copy(phase = if (it.current == null && it.queue.isEmpty()) SongPhase.IDLE else SongPhase.STOPPED, positionMs = 0) }
    }

    fun remove(key: Long) = set { it.copy(queue = it.queue.filter { q -> q.key != key }) }
    fun clearQueue() = set { it.copy(queue = emptyList()) }

    /** Siaran dijeda: musik ikut berhenti sementara, lalu dilanjutkan. */
    fun setStreamPaused(paused: Boolean) {
        if (paused && s.phase == SongPhase.PLAYING) { playPause(); heldByStream = true }
        else if (paused && s.phase == SongPhase.LOADING) { pauseWanted = true; heldByStream = true }
        else if (!paused && heldByStream) {
            if (s.phase == SongPhase.PAUSED) playPause() else pauseWanted = false
            heldByStream = false
        }
    }

    /** Sesi selesai atau fitur dimatikan: audio berhenti dan antrean dikosongkan. */
    fun reset() {
        session++; load++
        heldByStream = false
        player.release()
        history.clear(); lastRequest.clear(); pending.clear()
        _state.value = SongState()
    }

    fun tick() {
        if (s.phase == SongPhase.PLAYING) set { it.copy(positionMs = player.positionMs()) }
    }
}
