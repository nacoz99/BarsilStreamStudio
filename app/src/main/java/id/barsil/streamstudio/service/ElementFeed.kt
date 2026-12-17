package id.barsil.streamstudio.service

import android.content.Context
import android.webkit.WebView
import id.barsil.streamstudio.data.LbEntry
import id.barsil.streamstudio.data.Leaderboard
import id.barsil.streamstudio.data.TikTokChatHub
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

/**
 * Elemen bawaan Marketplace (folder assets/el): halaman HTML yang ikut aplikasi, bukan link luar.
 * Alamatnya berbentuk asset://el/nama. Datanya (chat, jumlah penonton) dikirim dari aplikasi ke halaman
 * lewat window.barsilFeed(...), jadi elemen tidak butuh koneksi sendiri dan tidak ada link rahasia.
 * Semua fungsi dipanggil dari thread utama.
 */
object ElementFeed {
    private val ID = Regex("asset://el/([a-z0-9_]{1,40})")
    private val THEMED = Regex("(song_(?:player|now|queue))_(neon|sunset|glass|light|minimal|tiktok)")

    fun isAsset(url: String) = ID.matches(url)

    private fun html(ctx: Context, url: String): String? {
        val id = ID.matchEntire(url)?.groupValues?.get(1) ?: return null
        // Varian tema Song Request: song_player_neon dst. memakai berkas dasar, temanya diberikan lewat window.BARSIL_THEME.
        val v = THEMED.matchEntire(id)
        val file = v?.groupValues?.get(1) ?: id
        val page = runCatching { ctx.assets.open("el/$file.html").bufferedReader().use { it.readText() } }.getOrNull() ?: return null
        return if (v == null) page else page.replaceFirst("<head>", "<head><script>window.BARSIL_THEME=\"${v.groupValues[2]}\"</script>")
    }

    /** Keadaan terkini untuk halaman. [demo] = tampilkan contoh bila belum ada data (hanya untuk pratinjau, tidak pernah untuk siaran). */
    private fun json(demo: Boolean): String {
        val lines = TikTokChatHub.lines.value.takeLast(25)
        val viewers = TikTokChatHub.viewers.value
        val chat = JSONArray()
        lines.forEach { chat.put(JSONObject().put("id", it.id).put("user", it.user).put("text", it.text).put("avatar", it.avatar)) }
        fun lb(list: List<LbEntry>) = JSONArray().also { a ->
            list.take(10).forEach { a.put(JSONObject().put("user", it.user).put("avatar", it.avatar).put("value", it.value)) }
        }
        val gifters = Leaderboard.gifters.value; val likers = Leaderboard.likers.value
        return JSONObject().put("viewers", viewers ?: JSONObject.NULL).put("peak", TikTokChatHub.peak.value)
            .put("chat", chat).put("gifters", lb(gifters)).put("likers", lb(likers))
            .put("demo", demo && lines.isEmpty() && viewers == null && gifters.isEmpty() && likers.isEmpty())
            .put("songs", SongRequest.feed()).toString()
    }

    /** Karakter: level mic dikirim cepat supaya mulutnya seirama. Level hanya ada selagi siaran atau rekaman. */
    private suspend fun mouth(web: WebView, demo: Boolean) {
        var last = 0f
        while (currentCoroutineContext().isActive) {
            val level = AudioLevels.mic.value
            val send = if (demo && level <= 0f) -1f else level
            // Saat hening tidak ada yang dikirim.
            if (send != last || send > 0.03f) web.evaluateJavascript("window.barsilMouth&&window.barsilMouth($send)", null)
            last = send
            delay(if (demo) 200L else 70L)
        }
    }

    /**
     * Memuat halaman elemen ke [web] lalu mengirim data terbaru tiap setengah detik (hanya saat berubah).
     * Mengembalikan Job untuk dibatalkan saat WebView dihancurkan, atau null bila elemennya tidak ditemukan.
     */
    fun start(web: WebView, ctx: Context, url: String, demo: Boolean, scope: CoroutineScope): Job? {
        val page = html(ctx, url) ?: return null
        web.loadDataWithBaseURL("https://el.barsil.app/", page, "text/html", "UTF-8", null)
        return scope.launch {
            if (url.startsWith("asset://el/avatar_")) launch { mouth(web, demo) }
            var last = ""
            while (isActive) {
                val j = json(demo)
                if (j != last) {
                    // "1" = halaman sudah siap menerima; kalau belum, kirim lagi di putaran berikutnya.
                    web.evaluateJavascript("(window.barsilFeed?(window.barsilFeed($j),1):0)") { r -> if (r == "1") last = j }
                }
                delay(200)   // leaderboard harus terasa langsung; data hanya dikirim bila berubah
            }
        }
    }
}
