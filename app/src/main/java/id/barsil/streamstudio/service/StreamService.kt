package id.barsil.streamstudio.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.pedro.common.ConnectChecker
import com.pedro.encoder.input.sources.audio.MicrophoneSource
import com.pedro.encoder.input.sources.video.NoVideoSource
import com.pedro.encoder.input.sources.video.ScreenSource
import com.pedro.library.generic.GenericStream
import id.barsil.streamstudio.data.SettingsRepository
import id.barsil.streamstudio.data.StreamSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

enum class StreamStatus { OFFLINE, CONNECTING, LIVE, RECONNECTING, ERROR }

/** Status nyata dari engine. null = belum ada pengukuran (tidak dipalsukan). */
data class StreamState(
    val status: StreamStatus = StreamStatus.OFFLINE,
    val startedAtMs: Long? = null,
    val bitrateKbps: Int? = null,
    val message: String? = null
)

object StreamStateHolder {
    private val _state = MutableStateFlow(StreamState())
    val state: StateFlow<StreamState> = _state
    fun update(s: StreamState) { _state.value = s }
}

/** Foreground Service: menangkap layar + mikrofon lalu mengirim ke server RTMP. */
class StreamService : Service(), ConnectChecker {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var stream: GenericStream? = null
    private var projection: MediaProjection? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { shutdown(null); return START_NOT_STICKY }
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val data = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_DATA, Intent::class.java) }
        if (data == null) { shutdown("Izin rekam layar tidak diterima."); return START_NOT_STICKY }
        ServiceCompat.startForeground(this, 1, notification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        scope.launch {
            val s = SettingsRepository(applicationContext).settings.first()
            try { begin(code, data, s) }
            catch (e: Exception) { shutdown("Gagal memulai siaran: ${e.javaClass.simpleName}") }
        }
        return START_NOT_STICKY
    }

    private fun begin(code: Int, data: Intent, s: StreamSettings) {
        val h = s.height
        val w = (h * 16 / 9) and 1.inv()           // sisi panjang, genap
        val st = GenericStream(applicationContext, this, NoVideoSource(), MicrophoneSource()).apply {
            getGlInterface().setForceRender(true, s.fps)   // layar statis tetap menghasilkan frame
        }
        stream = st
        val ok = st.prepareVideo(w, h, s.videoKbps * 1000, fps = s.fps, rotation = if (s.portrait) 90 else 0) &&
                st.prepareAudio(44100, true, s.audioKbps * 1000, echoCanceler = true, noiseSuppressor = true)
        if (!ok) { shutdown("Pengaturan video/audio ditolak perangkat. Coba resolusi atau bitrate lebih rendah."); return }
        val mp = getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, data)
            ?: run { shutdown("Gagal mendapat izin rekam layar."); return }
        projection = mp
        st.changeVideoSource(ScreenSource(applicationContext, mp))   // harus setelah prepareVideo
        st.getStreamClient().setReTries(10)
        StreamStateHolder.update(StreamState(StreamStatus.CONNECTING, message = "Menghubungkan…"))
        st.startStream(s.rtmpUrl.trimEnd('/') + "/" + s.streamKey)
    }

    // --- ConnectChecker (bisa dipanggil dari thread lain) ---
    override fun onConnectionStarted(url: String) =
        StreamStateHolder.update(StreamState(StreamStatus.CONNECTING, message = "Menghubungkan…"))
    override fun onConnectionSuccess() =
        StreamStateHolder.update(StreamState(StreamStatus.LIVE, System.currentTimeMillis(), message = "Terhubung"))
    override fun onNewBitrate(bitrate: Long) {
        val cur = StreamStateHolder.state.value
        StreamStateHolder.update(cur.copy(bitrateKbps = (bitrate / 1000).toInt()))
    }
    override fun onConnectionFailed(reason: String) {
        // reason tidak ditampilkan mentah karena bisa memuat URL beserta stream key.
        val retrying = stream?.getStreamClient()?.reTry(5000, reason) ?: false
        if (retrying) StreamStateHolder.update(StreamState(StreamStatus.RECONNECTING, message = "Terputus, mencoba menyambung ulang…"))
        else scope.launch { shutdown("Gagal terhubung. Periksa URL, stream key, dan koneksi internet.") }
    }
    override fun onDisconnect() {}
    override fun onAuthError() { scope.launch { shutdown("Server menolak login. Periksa stream key.") } }
    override fun onAuthSuccess() {}

    private fun shutdown(error: String?) {
        stream?.let { if (it.isStreaming) it.stopStream(); it.release() }
        stream = null
        projection?.stop(); projection = null
        StreamStateHolder.update(
            if (error == null) StreamState() else StreamState(StreamStatus.ERROR, message = error))
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    override fun onDestroy() { scope.cancel(); stream?.let { if (it.isStreaming) it.stopStream(); it.release() }; projection?.stop(); super.onDestroy() }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CH, "Streaming", NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(this, CH).setContentTitle("BARSIL STREAM STUDIO")
            .setContentText("Siaran sedang berjalan").setSmallIcon(android.R.drawable.ic_media_play).setOngoing(true).build()
    }

    companion object {
        const val ACTION_STOP = "id.barsil.streamstudio.STOP"
        private const val EXTRA_CODE = "code"; private const val EXTRA_DATA = "data"; private const val CH = "stream"
        fun startIntent(c: Context, code: Int, data: Intent) = Intent(c, StreamService::class.java)
            .putExtra(EXTRA_CODE, code).putExtra(EXTRA_DATA, data)
        fun stop(c: Context) { c.startService(Intent(c, StreamService::class.java).setAction(ACTION_STOP)) }
    }
}
