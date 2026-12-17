package id.barsil.streamstudio.data

import android.os.Handler
import android.os.Looper
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/** [kind]: 0 = komentar, 1 = ketuk layar (like), 2 = bergabung ke live. Untuk kind 1 dan 2, [text] sudah berupa kalimat siap tampil. */
data class TtLine(val id: Long, val user: String, val text: String, val avatar: String = "", val kind: Int = 0)

/**
 * Klien chat TikTok LIVE lewat WebSocket Euler Stream (wss://ws.eulerstream.com).
 * Layanan ini tidak resmi dari TikTok. Frame yang diterima berupa protobuf biner; di sini
 * hanya dibaca bagian chat (WebcastChatMessage) dengan pembaca protobuf mini.
 * Semua callback dijalankan di thread utama.
 */
class TikTokLiveClient(
    private val onStatus: (String) -> Unit,
    private val onChat: (user: String, text: String, avatar: String) -> Unit,
    private val onEnd: () -> Unit,
    private val onViewers: (Int) -> Unit = {},
    private val onGift: (msgId: String, count: Int, diamonds: Long) -> Unit = { _, _, _ -> },
    private val onFollow: (userId: String) -> Unit = {},
    private val onLike: (user: String, avatar: String, count: Int) -> Unit = { _, _, _ -> },
    private val onJoin: (user: String, avatar: String) -> Unit = { _, _ -> },
    /** Gift untuk peringkat: [diamonds] adalah tambahan koin dari pesan ini, langsung, termasuk gift beruntun yang belum selesai. */
    private val onLbGift: (msgId: String, user: String, avatar: String, diamonds: Long) -> Unit = { _, _, _, _ -> }
) {
    private val combos = HashMap<String, Int>()   // jumlah gift beruntun terakhir per penonton dan jenis gift
    private val main = Handler(Looper.getMainLooper())
    private var ws: WebSocket? = null
    @Volatile private var generation = 0
    private var frames = 0
    private var chats = 0
    private var firstHex: String? = null

    companion object {
        private val http = OkHttpClient.Builder().pingInterval(25, TimeUnit.SECONDS).build()
    }

    fun connect(uniqueId: String, apiKey: String) {
        close()
        val gen = ++generation
        frames = 0; chats = 0; firstHex = null; combos.clear()
        val url = HttpUrl.Builder().scheme("https").host("ws.eulerstream.com")
            .addQueryParameter("uniqueId", uniqueId.removePrefix("@"))
            .addQueryParameter("apiKey", apiKey).build()
        status(gen, tr("Menyambung ke @${uniqueId.removePrefix("@")}…", "Connecting to @${uniqueId.removePrefix("@")}…"))
        ws = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) =
                status(gen, tr("Tersambung. Menunggu chat dari @${uniqueId.removePrefix("@")}…", "Connected. Waiting for chat from @${uniqueId.removePrefix("@")}…"))

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (gen != generation) return
                frames++
                val b = bytes.toByteArray()
                if (firstHex == null) firstHex = b.take(16).joinToString("") { "%02x".format(it) }
                Pb.scanMessages(b) { method, payload ->
                    when (method) {
                        "WebcastChatMessage" -> parseChat(payload)?.let { (u, t, a) -> emit(gen, u, t, a) }
                        "WebcastRoomUserSeqMessage" -> parseViewers(payload)?.let { v -> viewers(gen, v) }
                        "WebcastLikeMessage" -> parseLike(payload)?.let { (u, a, n) -> main.post { if (gen == generation) onLike(u, a, n) } }
                        "WebcastMemberMessage" -> parseMember(payload)?.let { (u, a) -> main.post { if (gen == generation) onJoin(u, a) } }
                    }
                }
                report(gen)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (gen != generation) return
                frames++
                jsonViewers(text)?.let { viewers(gen, it) }
                jsonEvents(gen, text)
                runCatching { walkJson(if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text)) { u, t, a -> emit(gen, u, t, a) } }
                report(gen)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                status(gen, closeText(code, reason)); ended(gen)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val code = response?.code
                val msg = when (code) {
                    401, 403 -> tr("API key ditolak (kode $code). Cek API key Euler Stream.", "API key rejected (code $code). Check your Euler Stream API key.")
                    429 -> tr("Terlalu banyak permintaan (429). Tunggu sebentar lalu muat ulang.", "Too many requests (429). Wait a moment, then reload.")
                    null -> tr("Gagal tersambung: ${t.message ?: "tidak ada koneksi internet"}", "Connection failed: ${t.message ?: "no internet connection"}")
                    else -> tr("Gagal tersambung (kode $code).", "Connection failed (code $code).")
                }
                status(gen, msg); ended(gen)
            }
        })
    }

    fun close() {
        generation++
        ws?.close(1000, "bye")
        ws = null
    }

    private fun status(gen: Int, s: String) { main.post { if (gen == generation) onStatus(s) } }
    private fun viewers(gen: Int, n: Int) { main.post { if (gen == generation) onViewers(n) } }
    private fun ended(gen: Int) { main.post { if (gen == generation) onEnd() } }
    private fun emit(gen: Int, u: String, t: String, a: String) { chats++; main.post { if (gen == generation) onChat(u, t, a) } }
    private fun report(gen: Int) {
        val extra = if (chats == 0 && frames >= 1) tr(" · frame pertama: ${firstHex ?: "-"}", " · first frame: ${firstHex ?: "-"}") else ""
        status(gen, tr("Tersambung · $frames frame · $chats chat$extra", "Connected · $frames frames · $chats chats$extra"))
    }

    private fun closeText(code: Int, reason: String): String = when (code) {
        1000 -> tr("Koneksi ditutup.", "Connection closed.")
        4404 -> tr("Akun ini sedang tidak live. Mulai live dulu, lalu tekan muat ulang.", "This account is not live. Go live first, then tap reload.")
        4401 -> tr("API key tidak valid. Periksa API key Euler Stream.", "Invalid API key. Check your Euler Stream API key.")
        4403 -> tr("API key tidak punya izin untuk akun ini.", "The API key has no permission for this account.")
        4400 -> tr("Username atau pengaturan tidak valid.", "Invalid username or settings.")
        4429 -> tr("Terlalu banyak koneksi atau terlalu cepat menyambung. Tunggu sebentar, lalu muat ulang.", "Too many connections or reconnecting too fast. Wait a moment, then reload.")
        4005 -> tr("Live sudah berakhir.", "The live has ended.")
        4006 -> tr("Tidak ada pesan terlalu lama, koneksi ditutup. Tekan muat ulang.", "No messages for too long, connection closed. Tap reload.")
        4500 -> tr("TikTok menutup koneksi. Tekan muat ulang.", "TikTok closed the connection. Tap reload.")
        4555 -> tr("Batas waktu koneksi 8 jam tercapai. Tekan muat ulang.", "The 8-hour connection limit was reached. Tap reload.")
        4556, 4557 -> tr("Server tidak bisa mengambil data live dari TikTok (kode $code). Coba lagi nanti.", "The server could not get live data from TikTok (code $code). Try again later.")
        else -> tr("Koneksi putus (kode $code${if (reason.isNotBlank()) ", $reason" else ""}).", "Connection lost (code $code${if (reason.isNotBlank()) ", $reason" else ""}).")
    }

    /** Jumlah penonton saat ini: field 3 (varint) pada WebcastRoomUserSeqMessage. */
    private fun parseViewers(payload: ByteArray): Int? {
        val f = Pb.parse(payload) ?: return null
        val v = f.firstOrNull { it.num == 3 && it.wire == 0 }?.v ?: return null
        return v.takeIf { it in 0..100_000_000L }?.toInt()
    }

    private fun parseChat(payload: ByteArray): Triple<String, String, String>? {
        val f = Pb.parse(payload) ?: return null
        val comment = Pb.str(f, 3)?.trim().orEmpty()
        if (comment.isEmpty()) return null
        val u = f.firstOrNull { it.num == 2 && it.data != null }?.data?.let { Pb.parse(it) }
        val name = u?.let { Pb.str(it, 3) ?: Pb.str(it, 38) ?: Pb.anyShortString(it) }?.takeIf { it.isNotBlank() } ?: tr("penonton", "viewer")
        return Triple(name, comment, u?.let { avatarOf(it) }.orEmpty())
    }

    private fun userOf(f: List<Pb.F>, num: Int): Pair<String, String>? {
        val u = f.firstOrNull { it.num == num && it.data != null }?.data?.let { Pb.parse(it) } ?: return null
        val name = (Pb.str(u, 3) ?: Pb.str(u, 38) ?: Pb.anyShortString(u))?.takeIf { it.isNotBlank() } ?: return null
        return name to avatarOf(u)
    }

    /** WebcastLikeMessage: likeCount = field 2, user = field 5. */
    private fun parseLike(payload: ByteArray): Triple<String, String, Int>? {
        val f = Pb.parse(payload) ?: return null
        val (name, avatar) = userOf(f, 5) ?: return null
        val n = f.firstOrNull { it.num == 2 && it.wire == 0 }?.v?.toInt()?.coerceIn(1, 100_000) ?: 1
        return Triple(name, avatar, n)
    }

    /** WebcastMemberMessage: user = field 2. */
    private fun parseMember(payload: ByteArray): Pair<String, String>? {
        val f = Pb.parse(payload) ?: return null
        return userOf(f, 2)
    }

    private fun jsonName(u: JSONObject?): String? =
        u?.optString("nickname")?.takeIf { it.isNotBlank() } ?: u?.optString("uniqueId")?.takeIf { it.isNotBlank() }

    /** Foto profil dari pesan protobuf: User.avatarThumb (9), avatarMedium (10), avatarLarge (11); tiap Image punya daftar url di field 1. */
    private fun avatarOf(user: List<Pb.F>): String {
        for (n in intArrayOf(9, 10, 11)) {
            val img = user.firstOrNull { it.num == n && it.data != null }?.data?.let { Pb.parse(it) } ?: continue
            val urls = img.filter { it.num == 1 && it.data != null }.map { String(it.data!!, Charsets.UTF_8) }.filter { it.startsWith("https://") }
            (urls.firstOrNull { !it.contains(".heic") } ?: urls.firstOrNull())?.let { return it }
        }
        // Cadangan bila nomor field berbeda: cari alamat gambar di dalam objek user.
        return findImageUrl(user, 0).orEmpty()
    }

    private fun findImageUrl(f: List<Pb.F>, depth: Int): String? {
        for (x in f) {
            val d = x.data ?: continue
            if (d.size in 12..600 && d.all { it in 32..126 }) {
                val s = String(d, Charsets.US_ASCII)
                if (s.startsWith("https://") && !s.contains(".heic") && (s.contains("avt") || s.contains("tiktokcdn") || s.contains(".jpeg") || s.contains(".webp"))) return s
            } else if (depth < 3) Pb.parse(d)?.let { sub -> findImageUrl(sub, depth + 1)?.let { return it } }
        }
        return null
    }

    /** Foto profil dari pesan JSON (Euler): profilePictureUrl atau avatarThumb/Medium/Large.urlList. */
    private fun jsonAvatar(u: JSONObject?): String {
        if (u == null) return ""
        u.optString("profilePictureUrl").takeIf { it.startsWith("https://") }?.let { return it }
        for (k in listOf("avatarThumb", "avatarMedium", "avatarLarge", "profilePicture")) {
            val o = u.optJSONObject(k) ?: continue
            for (kk in listOf("urlList", "urls", "url_list")) {
                val a = o.optJSONArray(kk) ?: continue
                for (i in 0 until a.length()) { val s = a.optString(i); if (s.startsWith("https://") && !s.contains(".heic")) return s }
            }
        }
        return ""
    }

    /**
     * Euler Stream secara bawaan mengirim JSON: {"messages":[{"type":"WebcastRoomUserSeqMessage",
     * "data":{"viewerCount":123,...}}]}. Nama "total" dipakai skema protobuf versi lebih baru.
     */
    private fun jsonViewers(text: String): Int? = runCatching {
        val list = JSONObject(text).optJSONArray("messages") ?: return null
        var found: Int? = null
        for (i in 0 until list.length()) {
            val m = list.optJSONObject(i) ?: continue
            if (m.optString("type") != "WebcastRoomUserSeqMessage") continue
            val d = m.optJSONObject("data") ?: continue
            val n = d.optInt("viewerCount", d.optInt("total", -1))
            if (n >= 0) found = n
        }
        found
    }.getOrNull()

    /** Gift dan follow dari pesan JSON, untuk rangkuman sesi live. */
    private fun jsonEvents(gen: Int, text: String) {
        runCatching {
            val list = JSONObject(text).optJSONArray("messages") ?: return
            for (i in 0 until list.length()) {
                val m = list.optJSONObject(i) ?: continue
                val d = m.optJSONObject("data") ?: continue
                val common = d.optJSONObject("common")
                val msgId = common?.optString("msgId").orEmpty()
                when (m.optString("type")) {
                    "WebcastGiftMessage" -> {
                        val g = d.optJSONObject("giftDetails") ?: d.optJSONObject("gift")
                        val combo = g?.optInt("giftType") == 1
                        val ended = d.optInt("repeatEnd") != 0
                        // Peringkat: tiap pesan gift beruntun menambah selisihnya, jadi angkanya naik selagi gift masih dikirim.
                        val who = d.optJSONObject("user")
                        val lbName = jsonName(who) ?: tr("penonton", "viewer")
                        val lbAvatar = jsonAvatar(who)
                        val reps = d.optInt("repeatCount", 1).coerceAtLeast(1)
                        val added = if (combo) {
                            val key = lbName + "|" + d.optString("giftId", g?.optString("id").orEmpty())
                            val last = combos[key] ?: 0
                            if (ended) combos.remove(key) else combos[key] = reps
                            (reps - last).coerceAtLeast(0)
                        } else reps
                        val coins = (g?.optLong("diamondCount") ?: 0L) * added
                        if (coins > 0) main.post { if (gen == generation) onLbGift(msgId, lbName, lbAvatar, coins) }
                        // Rangkuman sesi: gift beruntun dihitung sekali saat rentetannya selesai.
                        if (combo && !ended) continue
                        val n = d.optInt("repeatCount", 1).coerceAtLeast(1)
                        val diamonds = (g?.optLong("diamondCount") ?: 0L) * n
                        main.post { if (gen == generation) onGift(msgId, n, diamonds) }
                    }
                    "WebcastLikeMessage" -> {
                        val u = d.optJSONObject("user")
                        val name = jsonName(u) ?: continue
                        val n = d.optInt("likeCount", 1).coerceIn(1, 100_000)
                        val av = jsonAvatar(u)
                        main.post { if (gen == generation) onLike(name, av, n) }
                    }
                    "WebcastMemberMessage" -> {
                        val u = d.optJSONObject("user")
                        val name = jsonName(u) ?: continue
                        val av = jsonAvatar(u)
                        main.post { if (gen == generation) onJoin(name, av) }
                    }
                    "WebcastSocialMessage" -> {
                        val kind = common?.optJSONObject("displayText")?.optString("displayType").orEmpty()
                        val isFollow = if (kind.isNotEmpty()) kind.contains("follow", true) else d.optString("action") == "1"
                        if (!isFollow) continue
                        val u = d.optJSONObject("user")
                        val id = listOf("userId", "id", "uniqueId", "displayId", "nickname")
                            .firstNotNullOfOrNull { k -> u?.optString(k)?.takeIf { it.isNotBlank() && it != "0" } } ?: msgId
                        main.post { if (gen == generation) onFollow(id) }
                    }
                }
            }
        }
    }

    /** Cadangan bila server mengirim JSON: cari objek yang punya "comment" dan "user". */
    private fun walkJson(n: Any?, found: (String, String, String) -> Unit) {
        when (n) {
            is JSONObject -> {
                val c = n.optString("comment", "")
                if (c.isNotBlank()) {
                    val u = n.optJSONObject("user")
                    val name = u?.optString("nickname")?.takeIf { it.isNotBlank() }
                        ?: u?.optString("uniqueId")?.takeIf { it.isNotBlank() } ?: tr("penonton", "viewer")
                    found(name, c, jsonAvatar(u))
                } else n.keys().forEach { walkJson(n.opt(it), found) }
            }
            is JSONArray -> for (i in 0 until n.length()) walkJson(n.opt(i), found)
        }
    }
}

/** Pembaca protobuf mini (tanpa library, tanpa skema). */
internal object Pb {
    class F(val num: Int, val wire: Int, val v: Long, val data: ByteArray?)

    fun parse(b: ByteArray): List<F>? {
        val out = ArrayList<F>()
        var p = 0
        fun varint(): Long {
            var r = 0L; var s = 0
            while (true) {
                if (p >= b.size || s > 63) throw IllegalArgumentException()
                val x = b[p++].toInt() and 0xff
                r = r or ((x and 0x7f).toLong() shl s)
                if (x and 0x80 == 0) return r
                s += 7
            }
        }
        return try {
            while (p < b.size) {
                val tag = varint()
                val num = (tag ushr 3).toInt()
                val wire = (tag and 7).toInt()
                if (num <= 0) return null
                when (wire) {
                    0 -> out.add(F(num, 0, varint(), null))
                    1 -> { if (p + 8 > b.size) return null; p += 8; out.add(F(num, 1, 0, null)) }
                    2 -> {
                        val len = varint()
                        if (len < 0 || len > b.size - p) return null
                        out.add(F(num, 2, 0, b.copyOfRange(p, p + len.toInt()))); p += len.toInt()
                    }
                    5 -> { if (p + 4 > b.size) return null; p += 4; out.add(F(num, 5, 0, null)) }
                    else -> return null
                }
            }
            out
        } catch (e: Exception) { null }
    }

    fun str(f: List<F>, num: Int): String? =
        f.firstOrNull { it.num == num && it.data != null }?.data?.let { String(it, Charsets.UTF_8) }

    fun anyShortString(f: List<F>): String? =
        f.firstOrNull { it.data != null && it.data.size in 1..40 && it.data.all { c -> c >= 32 || c < 0 } }
            ?.data?.let { String(it, Charsets.UTF_8) }

    private fun gunzip(d: ByteArray): ByteArray? = try {
        GZIPInputStream(ByteArrayInputStream(d)).use { it.readBytes() }.takeIf { it.size < 4_000_000 }
    } catch (e: Exception) { null }

    /**
     * Mencari pesan berbentuk { field1 = "WebcastXxxMessage", field2 = payload } di mana pun
     * letaknya dalam frame (frame bisa dibungkus berlapis dan/atau di-gzip).
     */
    fun scanMessages(b: ByteArray, depth: Int, onMsg: (String, ByteArray) -> Unit) {
        val fields = parse(b) ?: return
        val m = fields.firstOrNull { it.num == 1 && it.data != null }?.data?.let { String(it, Charsets.UTF_8) }
        val payload = fields.firstOrNull { it.num == 2 && it.data != null }?.data
        if (m != null && payload != null && m.startsWith("Webcast") && m.length < 60 && m.all { it.isLetterOrDigit() }) {
            onMsg(m, payload); return
        }
        if (depth >= 4) return
        for (f in fields) {
            val d = f.data ?: continue
            if (d.size < 3) continue
            val inner = if (d[0] == 0x1f.toByte() && d[1] == 0x8b.toByte()) gunzip(d) ?: d else d
            scanMessages(inner, depth + 1, onMsg)
        }
    }

    fun scanMessages(b: ByteArray, onMsg: (String, ByteArray) -> Unit) = scanMessages(b, 0, onMsg)
}
