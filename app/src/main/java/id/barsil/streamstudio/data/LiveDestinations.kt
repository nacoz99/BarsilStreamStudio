package id.barsil.streamstudio.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/** Satu platform siaran: tampilan di daftar dan server bawaannya (bila ada). */
class LivePlatform(
    val id: String, val name: String, val code: String, val color: Long, val darkText: Boolean,
    /** Server RTMP bawaan; kosong berarti pengguna mengisi sendiri. */
    val server: String, val keyOnly: Boolean, val hintId: String, val hintEn: String
)

/** Satu tujuan siaran milik pengguna. */
data class LiveDest(
    val id: String, val platform: String, val url: String = "", val key: String = "",
    val selected: Boolean = false,
    /** 4 huruf terakhir key yang ditolak server di live terakhir; kosong bila tidak ada. */
    val rejectedTail: String = ""
) {
    val ready: Boolean get() = (url.trim().startsWith("rtmp://") || url.trim().startsWith("rtmps://")) && key.isNotBlank()
    val fullUrl: String get() = url.trim().trimEnd('/') + "/" + key.trim()
    val keyTail: String get() = key.trim().takeLast(4)
}

enum class DestPhase { CONNECTING, LIVE, RECONNECTING, FAILED }

/** Status tiap tujuan selama siaran berjalan, untuk ditampilkan di daftar tujuan. */
object LiveStatus {
    val dests = MutableStateFlow<Map<String, DestPhase>>(emptyMap())
    fun set(id: String, p: DestPhase) { dests.update { it + (id to p) } }
    fun reset() { dests.value = emptyMap() }
}

/** Permintaan "Go Live" dari layar Settings: layar Studio yang menjalankannya (izin, rekam layar, dst.). */
object LiveLauncher {
    val request = MutableStateFlow(false)
    fun requestStart() { request.value = true }
}

object LiveDestinations {
    val platforms = listOf(
        LivePlatform("youtube", "YouTube", "YT", 0xFFFF0033, false, "rtmp://a.rtmp.youtube.com/live2", true,
            "Buka YouTube Studio → Buat → Mulai siaran langsung, lalu salin Stream key.",
            "Open YouTube Studio → Create → Go live, then copy the Stream key."),
        LivePlatform("tiktok", "TikTok", "TT", 0xFFEE1D52, false, "", false,
            "Salin Server URL dan Stream key dari TikTok LIVE. Key bisa berubah di tiap sesi live.",
            "Copy the Server URL and Stream key from TikTok LIVE. The key can change every live session."),
        LivePlatform("facebook", "Facebook", "FB", 0xFF1877F2, false, "rtmps://live-api-s.facebook.com:443/rtmp/", true,
            "Buka Live Producer Facebook, lalu salin Stream key.",
            "Open Facebook Live Producer, then copy the Stream key."),
        LivePlatform("twitch", "Twitch", "TW", 0xFF9146FF, false, "rtmp://live.twitch.tv/app", true,
            "Buka Dashboard Kreator Twitch → Setelan → Siaran, lalu salin Primary Stream key.",
            "Open the Twitch Creator Dashboard → Settings → Stream, then copy the Primary Stream key."),
        LivePlatform("kick", "Kick", "KI", 0xFF53FC18, true, "", false,
            "Salin Stream URL dan Stream key dari dashboard Kick.",
            "Copy the Stream URL and Stream key from the Kick dashboard."),
        LivePlatform("instagram", "Instagram", "IN", 0xFF1B1D2A, false, "", false,
            "Salin server URL dan stream key dari Live Producer Instagram.",
            "Copy the server URL and stream key from Instagram Live Producer."),
        LivePlatform("gosh", "Gosh", "GO", 0xFFFF7A33, false, "", false,
            "Salin server RTMP dan stream key dari dashboard Gosh.",
            "Copy the RTMP server and stream key from the Gosh dashboard."),
        LivePlatform("custom", "RTMP custom", "RT", 0xFF1B1D2A, false, "", false,
            "Isi server RTMP dan stream key dari layanan siaran Anda.",
            "Enter the RTMP server and stream key from your streaming service.")
    )

    fun platform(id: String): LivePlatform = platforms.firstOrNull { it.id == id } ?: platforms.last()

    private val _list = MutableStateFlow<List<LiveDest>>(emptyList())
    val list: StateFlow<List<LiveDest>> = _list
    private var loaded = false

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("live_dest", Context.MODE_PRIVATE)

    private fun defaults() = platforms.map { LiveDest(it.id, it.id, it.server) }

    private fun guessPlatform(url: String): String {
        val u = url.lowercase()
        return when {
            "tiktok" in u -> "tiktok"
            "youtube" in u || "ytimg" in u -> "youtube"
            "facebook" in u || "fbcdn" in u -> "facebook"
            "twitch" in u -> "twitch"
            "kick" in u || "live-video.net" in u -> "kick"
            "instagram" in u -> "instagram"
            "gosh" in u -> "gosh"
            else -> "custom"
        }
    }

    private fun parse(json: String): List<LiveDest> = runCatching {
        val a = JSONArray(json)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            LiveDest(o.getString("id"), o.optString("platform", o.getString("id")), o.optString("url"), o.optString("key"),
                o.optBoolean("selected"), o.optString("rejected"))
        }
    }.getOrDefault(emptyList())

    private fun persist(ctx: Context, l: List<LiveDest>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("id", it.id).put("platform", it.platform).put("url", it.url).put("key", it.key)
            .put("selected", it.selected).put("rejected", it.rejectedTail)) }
        prefs(ctx).edit().putString("list", a.toString()).apply()
    }

    /**
     * Memuat daftar tujuan. Pada pemakaian pertama (belum ada daftar) dan bila [legacyUrl]/[legacyKey] diberikan,
     * server + key lama dipindahkan ke platform yang cocok dan langsung dipilih, supaya pengguna lama tidak kehilangan pengaturan.
     */
    fun load(ctx: Context, legacyUrl: String = "", legacyKey: String = ""): List<LiveDest> {
        if (loaded) return _list.value
        val saved = prefs(ctx).getString("list", null)
        var l = if (saved != null) parse(saved) else defaults()
        if (l.isEmpty()) l = defaults()
        if (saved == null && legacyUrl.isNotBlank() && legacyKey.isNotBlank()) {
            val pid = guessPlatform(legacyUrl)
            l = l.map { if (it.id == pid) it.copy(url = legacyUrl.trim(), key = legacyKey.trim(), selected = true) else it }
            persist(ctx, l)
        }
        // Platform baru yang ditambahkan di versi berikutnya ikut muncul.
        val missing = platforms.filter { p -> l.none { it.id == p.id } }
        if (missing.isNotEmpty()) l = l + missing.map { LiveDest(it.id, it.id, it.server) }
        _list.value = l
        loaded = saved != null || legacyUrl.isNotBlank()
        return l
    }

    fun setList(ctx: Context, l: List<LiveDest>) { _list.value = l; loaded = true; persist(ctx, l) }

    fun update(ctx: Context, id: String, f: (LiveDest) -> LiveDest) {
        load(ctx)
        setList(ctx, _list.value.map { if (it.id == id) f(it) else it })
    }

    fun markRejected(ctx: Context, id: String) {
        val d = load(ctx).firstOrNull { it.id == id } ?: return
        if (d.rejectedTail != d.keyTail) update(ctx, id) { it.copy(rejectedTail = it.keyTail) }
    }

    fun clearRejected(ctx: Context, id: String) {
        val d = load(ctx).firstOrNull { it.id == id } ?: return
        if (d.rejectedTail.isNotEmpty()) update(ctx, id) { it.copy(rejectedTail = "") }
    }

    /**
     * Tujuan pertama yang terpilih dan lengkap menjadi tujuan utama; datanya disalin ke pengaturan siaran
     * (rtmpUrl + streamKey) supaya tombol START di Studio dan bagian lain tetap bekerja seperti biasa.
     */
    suspend fun syncPrimary(ctx: Context) {
        val p = _list.value.firstOrNull { it.selected && it.ready }
        val repo = SettingsRepository(ctx.applicationContext)
        val cur = repo.settings.first()
        val url = p?.url?.trim() ?: ""
        val key = p?.key?.trim() ?: ""
        if (cur.rtmpUrl != url || cur.streamKey != key) repo.save(cur.copy(rtmpUrl = url, streamKey = key))
    }
}
