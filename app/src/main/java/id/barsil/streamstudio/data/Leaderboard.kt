package id.barsil.streamstudio.data

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class LbEntry(val user: String, val avatar: String, val value: Long)

/**
 * Peringkat penonton selama sesi live: pengirim gift (dalam koin) dan pengetuk layar (like).
 * Gift langsung masuk begitu pesannya datang, termasuk gift beruntun. Like digabung tiap 120 ms
 * supaya ratusan ketukan per detik tidak membebani layar. Panggil hanya dari thread utama.
 */
object Leaderboard {
    private const val TOP = 20
    private val gifts = HashMap<String, LbEntry>()
    private val likes = HashMap<String, LbEntry>()
    private val seen = LinkedHashSet<String>()      // server bisa mengirim ulang pesan yang sama
    private val ui = Handler(Looper.getMainLooper())
    private var likeFlush = false

    private val _gifters = MutableStateFlow<List<LbEntry>>(emptyList())
    val gifters: StateFlow<List<LbEntry>> = _gifters
    private val _likers = MutableStateFlow<List<LbEntry>>(emptyList())
    val likers: StateFlow<List<LbEntry>> = _likers

    fun reset() {
        gifts.clear(); likes.clear(); seen.clear()
        _gifters.value = emptyList(); _likers.value = emptyList()
    }

    private fun top(m: Map<String, LbEntry>) = m.values.sortedByDescending { it.value }.take(TOP)

    /** [diamonds] = tambahan koin dari pesan ini. */
    fun gift(msgId: String, user: String, avatar: String, diamonds: Long) {
        if (diamonds <= 0) return
        if (msgId.isNotEmpty()) {
            if (!seen.add(msgId)) return
            if (seen.size > 3000) seen.remove(seen.first())
        }
        val old = gifts[user]
        gifts[user] = LbEntry(user, avatar.ifEmpty { old?.avatar.orEmpty() }, (old?.value ?: 0L) + diamonds)
        _gifters.value = top(gifts)
    }

    fun like(user: String, avatar: String, n: Int) {
        val old = likes[user]
        likes[user] = LbEntry(user, avatar.ifEmpty { old?.avatar.orEmpty() }, (old?.value ?: 0L) + n)
        if (likeFlush) return
        likeFlush = true
        ui.postDelayed({ likeFlush = false; _likers.value = top(likes) }, 120)
    }
}
