package id.barsil.streamstudio.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SessionStats(
    val startMs: Long,
    val durationSec: Long = 0,
    val peak: Int = 0,
    val gifts: Int = 0,
    val diamonds: Long = 0,
    val followers: Int = 0,
    /** false = tidak ada data TikTok selama sesi ini. */
    val tiktok: Boolean = false,
    val running: Boolean = false
)

/** Rangkuman siaran yang sedang berjalan atau terakhir. Disimpan di HP. Panggil dari thread utama. */
object LiveSession {
    private val _stats = MutableStateFlow<SessionStats?>(null)
    val stats: StateFlow<SessionStats?> = _stats

    private var appCtx: Context? = null
    private val seenMsg = HashSet<String>()      // server bisa mengirim ulang pesan setelah tersambung lagi
    private val seenFollower = HashSet<String>()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("live_session", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        appCtx = ctx.applicationContext
        if (_stats.value != null) return
        val p = prefs(ctx)
        val start = p.getLong("start", 0)
        if (start > 0) _stats.value = SessionStats(start, p.getLong("duration", 0), p.getInt("peak", 0),
            p.getInt("gifts", 0), p.getLong("diamonds", 0), p.getInt("followers", 0), p.getBoolean("tiktok", false))
    }

    /** Mulai sesi baru. Diabaikan bila sesi masih berjalan (mis. tersambung ulang). */
    fun start(ctx: Context, viewersNow: Int?) {
        appCtx = ctx.applicationContext
        if (_stats.value?.running == true) return
        Leaderboard.reset()   // peringkat dimulai dari nol tiap sesi live baru
        seenMsg.clear(); seenFollower.clear()
        put(SessionStats(System.currentTimeMillis(), peak = viewersNow ?: 0, tiktok = viewersNow != null, running = true))
    }

    fun finish() = update { it.copy(running = false) }

    fun viewers(n: Int) = update { it.copy(peak = maxOf(it.peak, n), tiktok = true) }

    fun gift(msgId: String, count: Int, diamonds: Long) {
        if (msgId.isNotEmpty() && !seenMsg.add(msgId)) return
        update { it.copy(gifts = it.gifts + count, diamonds = it.diamonds + diamonds, tiktok = true) }
    }

    fun follow(userId: String) {
        if (userId.isNotEmpty() && !seenFollower.add(userId)) return
        update { it.copy(followers = it.followers + 1, tiktok = true) }
    }

    private fun update(change: (SessionStats) -> SessionStats) {
        val cur = _stats.value?.takeIf { it.running } ?: return
        put(change(cur).copy(durationSec = (System.currentTimeMillis() - cur.startMs) / 1000))
    }

    private fun put(s: SessionStats) {
        _stats.value = s
        appCtx?.let {
            prefs(it).edit().putLong("start", s.startMs).putLong("duration", s.durationSec).putInt("peak", s.peak)
                .putInt("gifts", s.gifts).putLong("diamonds", s.diamonds).putInt("followers", s.followers)
                .putBoolean("tiktok", s.tiktok).apply()
        }
    }
}
