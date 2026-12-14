package id.barsil.streamstudio.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Satu koneksi chat TikTok untuk seluruh aplikasi, supaya chat tidak putus saat pindah tab
 * dan bisa disambung otomatis oleh StreamService. Panggil hanya dari thread utama.
 */
object TikTokChatHub {
    private val _lines = MutableStateFlow<List<TtLine>>(emptyList())
    val lines: StateFlow<List<TtLine>> = _lines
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
        onChat = { u, t, a -> _lines.value = (_lines.value + TtLine(seq++, u, t, a)).takeLast(300) },
        onEnd = { active = false; _viewers.value = null },
        onViewers = { n -> _viewers.value = n; if (n > _peak.value) _peak.value = n; LiveSession.viewers(n) },
        onGift = { id, count, diamonds -> LiveSession.gift(id, count, diamonds) },
        onFollow = { id -> LiveSession.follow(id) }
    )

    /** Menyambung bila belum tersambung ke akun ini. Riwayat chat dihapus hanya kalau akunnya ganti. */
    fun ensure(uniqueId: String, apiKey: String) {
        if (active && user == uniqueId) return
        if (user != uniqueId) { _lines.value = emptyList(); _viewers.value = null; _peak.value = 0; user = uniqueId }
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
