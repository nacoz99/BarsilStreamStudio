package id.barsil.streamstudio.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import id.barsil.streamstudio.service.SoundboardPlayer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

enum class DonationPlatform(val key: String, val title: String, val color: Long) {
    SAWERIA("saweria", "Saweria", 0xFFF2A51A),
    SOCIABUZZ("sociabuzz", "Sociabuzz", 0xFF2E9E4F),
    TRAKTEER("trakteer", "Trakteer", 0xFFBE1E2D),
    TAKO("tako", "Tako", 0xFF2F9BE8),
    BAGIBAGI("bagibagi", "BagiBagi", 0xFFEF8B1F),
    SIBAGI("sibagi", "Sibagi", 0xFF4FA892),
    TIPTAP("tiptap", "TipTap", 0xFF4B3FE0)
}

data class Donation(val platform: DonationPlatform, val name: String, val amount: Long, val message: String, val time: Long, val test: Boolean)

enum class RelayStatus { OFF, CONNECTING, ON, ERROR }

data class DonationState(
    val status: RelayStatus = RelayStatus.OFF,
    val links: Map<DonationPlatform, String> = emptyMap(),
    /** Waktu (milidetik) donasi asli terakhir per platform. Ada isinya = terverifikasi. */
    val lastAt: Map<DonationPlatform, Long> = emptyMap(),
    val history: List<Donation> = emptyList(),
    val autoConnect: Boolean = true,
    val soundId: String? = null
)

/**
 * Menerima webhook donasi. HP tidak punya alamat publik, jadi platform mengirim webhook ke relay (ntfy.sh)
 * lalu aplikasi mendengarkan relay itu. Tiap platform mendapat alamat acak sendiri; alamat itu rahasia.
 */
object DonationRelay {
    private const val SERVER = "https://ntfy.sh"
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder().readTimeout(100, TimeUnit.SECONDS).build()
    private val _state = MutableStateFlow(DonationState())
    val state: StateFlow<DonationState> = _state

    private var app: Context? = null
    /** Siapa saja yang sedang membutuhkan sambungan: tombol Sambungkan, siaran, atau overlay game. */
    private val holders = mutableSetOf<String>()
    private var job: Job? = null
    @Volatile private var call: Call? = null

    private fun prefs() = app!!.getSharedPreferences("donasi", Context.MODE_PRIVATE)
    private fun onMain(block: () -> Unit) { if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block) }

    fun init(c: Context) {
        if (app != null) return
        app = c.applicationContext
        val p = prefs()
        _state.value = DonationState(
            links = DonationPlatform.values().associateWith { "$SERVER/${topic(it)}" },
            lastAt = DonationPlatform.values().mapNotNull { pf -> p.getLong("last_" + pf.key, 0).takeIf { it > 0 }?.let { pf to it } }.toMap(),
            history = loadHistory(),
            autoConnect = p.getBoolean("auto", true),
            soundId = p.getString("sound", null)
        )
    }

    private fun newTopic(pf: DonationPlatform): String {
        val abc = "abcdefghijklmnopqrstuvwxyz0123456789"
        val r = SecureRandom()
        return "barsil-" + pf.key + "-" + String(CharArray(22) { abc[r.nextInt(abc.length)] })
    }

    private fun topic(pf: DonationPlatform): String =
        prefs().getString("topic_" + pf.key, null) ?: newTopic(pf).also { prefs().edit().putString("topic_" + pf.key, it).apply() }

    /** Ganti alamat bila link lama bocor. Link lama harus diganti juga di dashboard platform. */
    fun resetLink(pf: DonationPlatform) {
        val t = newTopic(pf)
        prefs().edit().putString("topic_" + pf.key, t).remove("last_" + pf.key).apply()
        _state.update { it.copy(links = it.links + (pf to "$SERVER/$t"), lastAt = it.lastAt - pf) }
        if (holders.isNotEmpty()) restart()
    }

    fun setAutoConnect(on: Boolean) {
        prefs().edit().putBoolean("auto", on).apply()
        _state.update { it.copy(autoConnect = on) }
    }

    fun setSound(id: String?) {
        prefs().edit().putString("sound", id).apply()
        _state.update { it.copy(soundId = id) }
    }

    fun connect(c: Context) = hold(c, "manual")

    fun disconnect() = onMain { holders.clear(); stopJob() }

    /** Dipanggil saat siaran atau overlay game mulai. */
    fun liveStarted(c: Context, tag: String) = onMain { init(c); if (_state.value.autoConnect) hold(c, tag) }

    fun liveEnded(tag: String) = onMain { if (holders.remove(tag) && holders.isEmpty()) stopJob() }

    private fun hold(c: Context, tag: String) = onMain {
        init(c)
        holders.add(tag)
        if (job?.isActive != true) restart()
    }

    private fun stopJob() {
        job?.cancel(); job = null
        call?.cancel(); call = null
        _state.update { it.copy(status = RelayStatus.OFF) }
    }

    private fun restart() {
        stopJob()
        _state.update { it.copy(status = RelayStatus.CONNECTING) }
        job = scope.launch {
            var wait = 3_000L
            while (isActive) {
                val topics = DonationPlatform.values().joinToString(",") { topic(it) }
                val since = prefs().getString("since", null) ?: "12h"
                try {
                    val c = client.newCall(Request.Builder().url("$SERVER/$topics/json?since=$since").build())
                    call = c
                    c.execute().use { res ->
                        if (!res.isSuccessful) error("HTTP " + res.code)
                        val src = res.body!!.source()
                        withContext(Dispatchers.Main) { _state.update { it.copy(status = RelayStatus.ON) } }
                        wait = 3_000L
                        while (isActive) {
                            val line = src.readUtf8Line() ?: break
                            val o = runCatching { JSONObject(line) }.getOrNull() ?: continue
                            if (o.optString("event") == "message") withContext(Dispatchers.Main) { receive(o) }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Jaringan putus: coba lagi di bawah.
                }
                if (!isActive) break
                withContext(Dispatchers.Main) { _state.update { it.copy(status = RelayStatus.ERROR) } }
                delay(wait)
                wait = (wait * 2).coerceAtMost(60_000L)
            }
        }
    }

    private fun receive(o: JSONObject) {
        val id = o.optString("id")
        if (id.isNotEmpty()) prefs().edit().putString("since", id).apply()
        val topic = o.optString("topic")
        val pf = DonationPlatform.values().firstOrNull { topic(it) == topic } ?: return
        val time = o.optLong("time") * 1000
        val d = parse(pf, o.optString("message"), time)
        if (!d.test) prefs().edit().putLong("last_" + pf.key, time).apply()
        _state.update {
            it.copy(history = (listOf(d) + it.history).take(30), lastAt = if (d.test) it.lastAt else it.lastAt + (pf to time))
        }
        saveHistory(_state.value.history)
        // Donasi lama yang baru terunduh setelah tersambung tidak membunyikan apa pun.
        if (System.currentTimeMillis() - time < 120_000) react(d)
    }

    private fun react(d: Donation) {
        val c = app ?: return
        val money = if (d.amount > 0) " " + rupiah(d.amount) else ""
        Toast.makeText(c, tr("Donasi ${d.platform.title}: ", "${d.platform.title} donation: ") + d.name + money, Toast.LENGTH_LONG).show()
        val pad = _state.value.soundId?.let { id -> SoundboardRepository(c).let { r -> r.load().firstOrNull { it.id == id }?.let { it to r.fileOf(it) } } } ?: return
        SoundboardPlayer.stop("donasi")
        SoundboardPlayer.toggle(pad.second, "donasi", pad.first.volume)
    }

    fun rupiah(v: Long): String = "Rp" + String.format(java.util.Locale.US, "%,d", v).replace(',', '.')

    /** Format tiap platform berbeda, jadi nama, nominal, dan pesan dicari dari beberapa nama kolom yang umum. */
    private fun parse(pf: DonationPlatform, body: String, time: Long): Donation {
        val map = LinkedHashMap<String, String>()
        val json = runCatching { JSONObject(body) }.getOrNull()
        if (json != null) {
            val queue = ArrayDeque<JSONObject>().apply { add(json) }
            while (queue.isNotEmpty()) {
                val cur = queue.removeFirst()
                cur.keys().forEach { k ->
                    when (val v = cur.opt(k)) {
                        is JSONObject -> queue.add(v)
                        is JSONArray, null, JSONObject.NULL -> Unit
                        else -> map.putIfAbsent(k.lowercase(), v.toString())
                    }
                }
            }
        } else body.split('&').forEach {
            val kv = it.split('=', limit = 2)
            if (kv.size == 2) runCatching { map.putIfAbsent(URLDecoder.decode(kv[0], "UTF-8").lowercase(), URLDecoder.decode(kv[1], "UTF-8")) }
        }
        fun pick(vararg keys: String) = keys.firstNotNullOfOrNull { map[it]?.takeIf { v -> v.isNotBlank() } }
        fun number(s: String?): Long {
            if (s == null) return 0
            return if (Regex("\\d+(\\.\\d{1,2})?").matches(s)) s.toDouble().toLong() else s.filter { it.isDigit() }.toLongOrNull() ?: 0
        }
        var amount = number(pick("amount_raw", "amount", "total_amount", "total", "gross_amount", "nominal"))
        if (amount == 0L) amount = number(pick("price")) * number(pick("quantity")).coerceAtLeast(1)
        return Donation(
            pf,
            pick("donator_name", "supporter_name", "donor_name", "sender_name", "from_name", "supporter", "username", "name", "from", "sender")
                ?.take(40) ?: tr("Seseorang", "Someone"),
            amount,
            pick("message", "supporter_message", "donator_message", "note", "comment")?.take(200) ?: "",
            time,
            map["barsil_test"] == "true"
        )
    }

    private fun loadHistory(): List<Donation> = runCatching {
        val a = JSONArray(prefs().getString("history", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Donation(DonationPlatform.valueOf(o.getString("p")), o.getString("n"), o.getLong("a"), o.getString("m"), o.getLong("t"), o.optBoolean("x"))
        }
    }.getOrDefault(emptyList())

    private fun saveHistory(list: List<Donation>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("p", it.platform.name).put("n", it.name).put("a", it.amount).put("m", it.message).put("t", it.time).put("x", it.test))
        }
        prefs().edit().putString("history", a.toString()).apply()
    }

    /** Kirim donasi percobaan lewat relay, untuk memastikan jalurnya hidup. Tidak dihitung sebagai verifikasi. */
    fun sendTest(c: Context, pf: DonationPlatform) {
        connect(c)
        val url = _state.value.links[pf] ?: return
        val body = JSONObject().put("barsil_test", true).put("donator_name", tr("Tes BARSIL", "BARSIL test"))
            .put("amount", 10000).put("message", tr("Halo, ini donasi percobaan", "Hello, this is a test donation")).toString()
        scope.launch {
            val ok = runCatching {
                client.newCall(Request.Builder().url(url).post(body.toRequestBody("application/json".toMediaType())).build())
                    .execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (!ok) onMain { Toast.makeText(app, tr("Tes gagal terkirim. Cek internet.", "Test failed to send. Check your internet."), Toast.LENGTH_SHORT).show() }
        }
    }
}
