package id.barsil.streamstudio.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class StreamStatus { OFFLINE, CONNECTING, LIVE, RECONNECTING, ERROR }

/** Status nyata dari engine. Angka FPS/bitrate null = belum ada pengukuran (tidak dipalsukan). */
data class StreamState(
    val status: StreamStatus = StreamStatus.OFFLINE,
    val startedAtMs: Long? = null,
    val fps: Int? = null, val bitrateKbps: Int? = null,
    val message: String? = null
)

object StreamStateHolder {
    private val _state = MutableStateFlow(StreamState())
    val state: StateFlow<StreamState> = _state
    fun update(s: StreamState) { _state.value = s }
}

/** Fondasi Foreground Service. Engine RTMP (encoder + publish) dipasang di Tahap 2 pada titik TODO. */
class StreamService : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopStream(); return START_NOT_STICKY }
        startForeground(1, buildNotification("Menyiapkan siaran…"))
        // TODO Tahap 2: inisialisasi encoder, koneksi RTMP, lalu update StreamStateHolder.
        return START_NOT_STICKY
    }

    private fun stopStream() {
        StreamStateHolder.update(StreamState())
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    private fun buildNotification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Streaming", NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(this, CH).setContentTitle("BARSIL STREAM STUDIO")
            .setContentText(text).setSmallIcon(android.R.drawable.ic_media_play).setOngoing(true).build()
    }

    companion object {
        const val ACTION_STOP = "id.barsil.streamstudio.STOP"; private const val CH = "stream"
        fun stop(c: Context) = c.startService(Intent(c, StreamService::class.java).setAction(ACTION_STOP))
    }
}
