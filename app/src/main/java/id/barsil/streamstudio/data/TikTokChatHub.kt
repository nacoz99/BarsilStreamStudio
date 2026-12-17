package id.barsil.streamstudio.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Satu koneksi chat TikTok untuk seluruh aplikasi, supaya chat tidak putus saat pindah tab
 * dan bisa disambung otomatis oleh StreamService. Panggil hanya dari thread utama.
 */
object TikTokChatHub {
    private val _lines = MutableStateFlow<List<TtLine>>(emptyList())
    val lines: StateFlow<List<TtLine>> = _lines
    private val _feed = MutableStateFlow<List<TtLine>>(emptyList())
    /** Komentar ditambah ketuk layar dan yang bergabung, untuk dock chat dan jendela melayang. [lines] tetap hanya komentar. */
    val feed: StateFlow<List<TtLine>> = _feed
    private val _eventsOn = MutableStateFlow(true)
    /** true = ketuk layar dan yang bergabung ikut tampil di [feed]. */
    val eventsOn: StateFlow<Boolean> = _eventsOn
    private var appCtx: Context? = null
    private val ui = Handler(Looper.getMainLooper())
    private val pendingLikes = LinkedHashMap<String, Pair<Int, String>>()
    private val joined = HashSet<String>()
    private var flushScheduled = false

    fun loadPrefs(ctx: Context) {
        appCtx = ctx.applicationContext
        _eventsOn.value = ctx.getSharedPreferences("barsil_chat_events", Context.MODE_PRIVATE).getBoolean("on", true)
    }

    fun setEventsOn(on: Boolean) {
        _eventsOn.value = on
        appCtx?.getSharedPreferences("barsil_chat_events", Context.MODE_PRIVATE)?.edit()?.putBoolean("on", on)?.apply()
        if (!on) { pendingLikes.clear(); _feed.value = _feed.value.filter { it.kind == 0 } }
    }

    private fun addFeed(l: TtLine) { _feed.value = (_feed.value + l).takeLast(300) }

    private fun like(user: String, avatar: String, n: Int) {
        if (!_eventsOn.value) return
        val cur = pendingLikes[user]
        pendingLikes[user] = ((cur?.first ?: 0) + n) to avatar
        if (flushScheduled) return
        flushScheduled = true
        // Satu orang yang terus mengetuk digabung per 3 detik supaya daftar tidak banjir.
        ui.postDelayed({
            flushScheduled = false
            val batch = pendingLikes.toList(); pendingLikes.clear()
            if (_eventsOn.value) batch.forEach { (u, v) ->
                addFeed(TtLine(seq++, u, tr("ketuk layar ❤ ×${v.first}", "tapped the screen ❤ ×${v.first}"), v.second, kind = 1))
            }
        }, 3000)
    }

    private fun join(user: String, avatar: String) {
        if (!_eventsOn.value || !joined.add(user)) return
        if (joined.size > 3000) { joined.clear(); joined.add(user) }
        addFeed(TtLine(seq++, user, tr("bergabung ke live 👋", "joined the live 👋"), avatar, kind = 2))
    }

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status

    private val _viewers = MutableStateFlow<Int?>(null)
    /** Jumlah penonton terakhir dari TikTok; null bila belum ada data atau koneksi putus. */
    val viewers: StateFlow<Int?> = _viewers
    private val _peak = MutableStateFlow(0)
    /** Penonton tertinggi sejak akun ini mulai dipantau. */
    val peak: StateFlow<Int> = _peak

    private var user: String? = null
    private var seq = 0L
    private val _active = MutableStateFlow(false)
    val activeFlow: StateFlow<Boolean> = _active
    /** true selama sedang menyambung atau tersambung. */
    var active: Boolean
        get() = _active.value
        private set(v) { _active.value = v }

    /** true bila pengguna menekan Pantau di layar Koneksi; koneksi tidak diputus oleh layar lain. */
    var monitoring = false

    /** true selama jendela chat melayang tampil; koneksi jangan diputus oleh layar lain. */
    var overlayOn = false

    /** true selama sesi tanpa stream key (overlay atau Frame) berjalan. */
    var sessionOn = false

    private val client = TikTokLiveClient(
        onStatus = { _status.value = it },
        onChat = { u, t, a ->
            val l = TtLine(seq++, u, t, a)
            _lines.value = (_lines.value + l).takeLast(300)
            addFeed(l)
        },
        onLike = { u, a, n -> Leaderboard.like(u, a, n); like(u, a, n) },
        onLbGift = { id, u, a, d -> Leaderboard.gift(id, u, a, d) },
        onJoin = { u, a -> join(u, a) },
        onEnd = { active = false; _viewers.value = null },
        onViewers = { n -> _viewers.value = n; if (n > _peak.value) _peak.value = n; LiveSession.viewers(n) },
        onGift = { id, count, diamonds -> LiveSession.gift(id, count, diamonds) },
        onFollow = { id -> LiveSession.follow(id) }
    )

    /** Menyambung bila belum tersambung ke akun ini. Riwayat chat dihapus hanya kalau akunnya ganti. */
    fun ensure(uniqueId: String, apiKey: String) {
        if (active && user == uniqueId) return
        if (user != uniqueId) { Leaderboard.reset(); _lines.value = emptyList(); _feed.value = emptyList(); joined.clear(); pendingLikes.clear(); _viewers.value = null; _peak.value = 0; user = uniqueId }
        if (apiKey.isBlank()) {
            _status.value = tr("API key chat TikTok belum dipasang pada build ini (GitHub Secret EULER_API_KEY).", "The TikTok chat API key is not set in this build (GitHub Secret EULER_API_KEY).")
            return
        }
        active = true
        client.connect(uniqueId, apiKey)
    }

    fun reconnect(uniqueId: String, apiKey: String) {
        active = false
        ensure(uniqueId, apiKey)
    }

    /** Dipanggil saat layar chat ditutup atau siaran selesai. */
    fun release() {
        if (!overlayOn && !monitoring && !sessionOn) stop()
    }

    /** Berhenti memantau dari layar Koneksi. Puncak penonton direset untuk sesi berikutnya. */
    fun stopMonitoring() {
        monitoring = false
        _peak.value = 0
        stop()
    }

    fun stop() {
        _viewers.value = null
        if (!active) return
        client.close()
        active = false
        _status.value = tr("Chat diputus.", "Chat disconnected.")
    }
}
