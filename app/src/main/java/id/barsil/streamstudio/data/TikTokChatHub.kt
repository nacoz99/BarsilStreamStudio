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

    private var user: String? = null
    private var seq = 0L
    /** true selama sedang menyambung atau tersambung. */
    var active = false
        private set

    /** true selama jendela chat melayang tampil; koneksi jangan diputus oleh layar lain. */
    var overlayOn = false

    private val client = TikTokLiveClient(
        onStatus = { _status.value = it },
        onChat = { u, t -> _lines.value = (_lines.value + TtLine(seq++, u, t)).takeLast(300) },
        onEnd = { active = false }
    )

    /** Menyambung bila belum tersambung ke akun ini. Riwayat chat dihapus hanya kalau akunnya ganti. */
    fun ensure(uniqueId: String, apiKey: String) {
        if (active && user == uniqueId) return
        if (user != uniqueId) { _lines.value = emptyList(); user = uniqueId }
        if (apiKey.isBlank()) {
            _status.value = "API key chat TikTok belum dipasang pada build ini (GitHub Secret EULER_API_KEY)."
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
        if (!overlayOn) stop()
    }

    fun stop() {
        if (!active) return
        client.close()
        active = false
        _status.value = "Chat diputus."
    }
}
