package id.barsil.streamstudio.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * Remote dari HP lain (iPhone maupun Android) lewat browser: server web kecil di HP ini.
 * Semua data dan perintah wajib menyertakan PIN. Hanya untuk Wi-Fi/hotspot sendiri (tanpa HTTPS).
 */
class RemoteService : Service() {
    private var server: ServerSocket? = null
    private var pool = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())
    private var wrong = 0
    private var lockedUntil = 0L

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, 6, notification(), type)
        if (server == null) {
            val s = runCatching { ServerSocket(PORT) }.getOrNull()
            if (s == null) { stopSelf(); return START_NOT_STICKY }
            server = s
            _running.value = true
            Thread {
                while (!s.isClosed) {
                    val c = runCatching { s.accept() }.getOrNull() ?: break
                    runCatching { pool.execute { runCatching { serve(c) }; runCatching { c.close() } } }
                }
            }.start()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { server?.close() }
        server = null
        pool.shutdownNow()
        _running.value = false
        super.onDestroy()
    }

    private fun serve(c: Socket) {
        c.soTimeout = 5000
        val input = c.getInputStream().buffered()
        var total = 0
        fun line(): String? {
            val b = StringBuilder()
            while (true) {
                val x = input.read()
                if (x < 0 || ++total > 8192) return null
                if (x == '\n'.code) return b.toString().trimEnd('\r')
                b.append(x.toChar())
            }
        }
        val request = line()?.split(" ") ?: return
        if (request.size < 2) return
        var pin = ""
        while (true) {
            val h = line() ?: return
            if (h.isEmpty()) break
            if (h.startsWith("X-Pin:", true)) pin = h.substringAfter(':').trim()
        }
        val method = request[0]
        val path = request[1].substringBefore('?')
        val query = request[1].substringAfter('?', "").split('&').filter { '=' in it }
            .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }

        fun reply(code: Int, type: String, body: String) {
            val bytes = body.toByteArray()
            c.getOutputStream().apply {
                write(("HTTP/1.1 $code OK\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
                    "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray())
                write(bytes); flush()
            }
        }

        if (method == "GET" && path == "/") return reply(200, "text/html", page())
        if (path != "/state" && path != "/cmd") return reply(404, "text/plain", "404")

        // Tebakan PIN dibatasi: 10 kali salah = terkunci 1 menit.
        val denied = synchronized(this) {
            val now = System.currentTimeMillis()
            when {
                now < lockedUntil -> 429
                pin != pinOf(this) -> { if (++wrong >= 10) { wrong = 0; lockedUntil = now + 60_000 }; 401 }
                else -> { wrong = 0; 0 }
            }
        }
        if (denied != 0) return reply(denied, "text/plain", "PIN")

        if (path == "/cmd") {
            if (method != "POST") return reply(405, "text/plain", "405")
            command(query["do"].orEmpty(), query["id"].orEmpty())
        }
        reply(200, "application/json", state().toString())
    }

    private fun command(what: String, id: String) {
        val app = applicationContext
        when (what) {
            "pad" -> {
                val repo = SoundboardRepository(app)
                val pad = repo.load().firstOrNull { it.id == id } ?: return
                main.post { SoundboardPlayer.toggle(repo.fileOf(pad), pad.id, pad.volume) }
            }
            "stopall" -> main.post { SoundboardPlayer.stopAll() }
            "scene" -> runBlocking {
                val repo = SceneRepository(app)
                if (repo.state.first().scenes.any { it.id == id }) repo.setActive(id)
                Unit
            }
            "mic", "phone", "alert" -> runBlocking {
                val repo = AudioRepository(app)
                val a = repo.settings.first()
                repo.save(when (what) {
                    "mic" -> a.copy(micMuted = !a.micMuted)
                    "phone" -> a.copy(internalOn = !a.internalOn)
                    else -> a.copy(alertOn = !a.alertOn)
                })
            }
            "stopstream" -> main.post { StreamService.stop(app) }
            "pause" -> main.post { StreamService.remotePause() }
            "camera" -> main.post { StreamService.remoteSwitchCamera() }
            // Tampilkan/sembunyikan satu elemen di scene aktif.
            "el" -> runBlocking {
                val repo = SceneRepository(app)
                val s = repo.state.first()
                val src = s.scenes.first { it.id == s.activeId }.sources.firstOrNull { it.id == id }
                if (src != null) repo.updateSource(s.activeId, src.copy(visible = !src.visible))
                Unit
            }
            // id = "mic:1.2"; rentang sama dengan slider di tab Audio (0..2).
            "vol" -> runBlocking {
                val v = id.substringAfter(':').toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(0f, 2f) ?: return@runBlocking
                val repo = AudioRepository(app)
                val a = repo.settings.first()
                repo.save(when (id.substringBefore(':')) {
                    "mic" -> a.copy(micVolume = v)
                    "phone" -> a.copy(internalVolume = v)
                    "alert" -> a.copy(alertVolume = v)
                    else -> a
                })
            }
        }
        // Beri waktu perintah di thread utama berjalan sebelum statusnya dibaca.
        Thread.sleep(120)
    }

    private fun state(): JSONObject = runBlocking {
        val app = applicationContext
        val st = StreamStateHolder.state.value
        val scenes = SceneRepository(app).state.first()
        val audio = AudioRepository(app).settings.first()
        val playing = SoundboardPlayer.playing.value
        val busy = st.status != StreamStatus.OFFLINE && st.status != StreamStatus.ERROR
        JSONObject()
            .put("status", if (busy && st.recordOnly) "REC" else st.status.name)
            .put("busy", busy)
            .put("seconds", st.startedAtMs?.takeIf { busy }?.let { (System.currentTimeMillis() - it) / 1000 } ?: 0)
            .put("viewers", TikTokChatHub.viewers.value ?: -1)
            .put("pads", JSONArray().apply {
                SoundboardRepository(app).load().forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("on", it.id in playing)) }
            })
            .put("scenes", JSONArray().apply {
                scenes.scenes.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("on", it.id == scenes.activeId)) }
            })
            .put("mic", !audio.micMuted).put("phone", audio.internalOn).put("alert", audio.alertOn)
            .put("micVol", audio.micVolume.toDouble()).put("phoneVol", audio.internalVolume.toDouble()).put("alertVol", audio.alertVolume.toDouble())
            .put("paused", StreamService.paused.value).put("canPause", StreamService.previewStream.value != null)
            .put("camera", StreamService.canSwitchCamera.value)
            .put("kbps", st.bitrateKbps?.takeIf { busy } ?: -1)
            .put("elements", JSONArray().apply {
                // Sumber video utama (layar/kamera HP) tidak ikut: menyembunyikannya akan mematikan gambar siaran.
                scenes.scenes.first { it.id == scenes.activeId }.sources
                    .filter { it.type != SourceType.SCREEN && it.type !in PHONE_CAMERA_TYPES }
                    .asReversed().forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("on", it.visible)) }
            })
            .put("chat", JSONArray().apply {
                TikTokChatHub.lines.value.takeLast(30).forEach { put(JSONObject().put("id", it.id).put("user", it.user).put("text", it.text)) }
            })
    }

    private fun page(): String {
        val words = JSONObject()
            .put("pin", tr("Masukkan PIN dari HP studio", "Enter the PIN shown on the studio phone"))
            .put("bad", tr("PIN salah", "Wrong PIN"))
            .put("wait", tr("Terlalu banyak percobaan. Tunggu 1 menit.", "Too many attempts. Wait 1 minute."))
            .put("lost", tr("Tidak tersambung ke HP studio", "Not connected to the studio phone"))
            .put("stopq", tr("Hentikan siaran sekarang?", "Stop the stream now?"))
            .put("stop", tr("HENTIKAN SIARAN", "STOP STREAM"))
            .put("stopall", tr("STOP SEMUA SUARA", "STOP ALL SOUNDS"))
            .put("phone", tr("Suara HP", "Phone audio"))
            .put("viewers", tr("penonton", "viewers"))
            .put("pause", tr("Jeda", "Pause"))
            .put("resume", tr("Lanjutkan", "Resume"))
            .put("camera", tr("Ganti kamera", "Flip camera"))
            .put("tabScene", tr("Scene", "Scenes"))
            .put("tabSound", tr("Suara", "Sound"))
            .put("tabChat", tr("Komentar", "Comments"))
            .put("tabBoard", tr("Soundboard", "Soundboard"))
            .put("split", tr("Bagi jadi 2 layer", "Split into 2 layers"))
            .put("single", tr("Kembali ke 1 layar", "Back to 1 screen"))
            .put("elements", tr("Elemen di scene aktif", "Elements in the active scene"))
            .put("noElements", tr("Belum ada elemen", "No elements yet"))
            .put("board", tr("Soundboard", "Soundboard"))
            .put("noChat", tr("Belum ada komentar. Pastikan akun TikTok sudah diisi di Koneksi.", "No comments yet. Make sure the TikTok account is set in Connections."))
        return assets.open("remote.html").bufferedReader().use { it.readText() }.replace("__WORDS__", words.toString())
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CH, "Remote", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, RemoteService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH).setContentTitle(tr("Remote aktif", "Remote is on"))
            .setContentText(addresses().firstOrNull() ?: tr("Sambungkan ke Wi-Fi atau hotspot", "Connect to Wi-Fi or a hotspot"))
            .setSmallIcon(android.R.drawable.ic_menu_share).setOngoing(true)
            .addAction(0, tr("Matikan", "Turn off"), stop).build()
    }

    companion object {
        private const val PORT = 8787
        private const val ACTION_STOP = "id.barsil.streamstudio.REMOTE_STOP"
        private const val CH = "remote"
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running
        fun start(c: Context) { c.startForegroundService(Intent(c, RemoteService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, RemoteService::class.java)) }

        /** PIN 6 angka, dibuat sekali lalu disimpan. */
        fun pinOf(c: Context): String {
            val p = c.getSharedPreferences("remote", Context.MODE_PRIVATE)
            return p.getString("pin", null) ?: "%06d".format(SecureRandom().nextInt(1_000_000)).also { p.edit().putString("pin", it).apply() }
        }
        fun newPin(c: Context): String {
            c.getSharedPreferences("remote", Context.MODE_PRIVATE).edit().remove("pin").apply()
            return pinOf(c)
        }

        /** Alamat yang bisa dibuka HP lain di jaringan yang sama (jaringan seluler dan VPN dilewati). */
        fun addresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { n -> n.isUp && !n.isLoopback && listOf("rmnet", "ccmni", "tun", "ppp").none { n.name.startsWith(it) } }
                .flatMap { it.inetAddresses.toList() }
                .filter { it is Inet4Address && it.isSiteLocalAddress }
                .map { "http://${it.hostAddress}:$PORT" }
        }.getOrDefault(emptyList())
    }
}
