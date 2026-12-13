package id.barsil.streamstudio.service

import id.barsil.streamstudio.data.tr
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import id.barsil.streamstudio.data.AudioRepository
import kotlinx.coroutines.*

/** Mode pantau audio sebelum live. Android mewajibkan layanan latar depan untuk menangkap suara HP. */
@RequiresApi(Build.VERSION_CODES.Q)
class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var projection: MediaProjection? = null
    private var monitor: PlaybackMonitor? = null
    private val phoneEffect = LevelEffect { AudioLevels.internal.value = it }
    private val alertEffect = LevelEffect { AudioLevels.alert.value = it }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val data = intent?.let { IntentCompat.getParcelableExtra(it, "data", Intent::class.java) }
        if (data == null || monitor != null) { if (monitor == null) stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("monitor", tr("Pantau audio", "Audio monitor"), NotificationManager.IMPORTANCE_LOW))
        val note = NotificationCompat.Builder(this, "monitor").setContentTitle("BARSIL STREAM STUDIO")
            .setContentText(tr("Memantau suara (tidak sedang siaran)", "Monitoring audio (not streaming)")).setSmallIcon(android.R.drawable.ic_media_play).build()
        ServiceCompat.startForeground(this, 2, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        runCatching {
            val mp = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(intent.getIntExtra("code", 0), data)!!
            projection = mp
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopSelf() }
            }, Handler(Looper.getMainLooper()))
            val m = PlaybackMonitor(mp, android.os.Process.myUid(), phoneEffect, alertEffect)
            monitor = m
            if (m.ready) { m.start(); AudioLevels.monitoring.value = true } else stopSelf()
        }.onFailure { stopSelf() }
        scope.launch {
            AudioRepository(applicationContext).settings.collect { a ->
                phoneEffect.gain = a.internalVolume; phoneEffect.muted = !a.internalOn
                alertEffect.gain = a.alertVolume; alertEffect.muted = !a.alertOn
            }
        }
        // Siaran dimulai: serahkan ke layanan siaran.
        scope.launch {
            StreamStateHolder.state.collect {
                if (it.status != StreamStatus.OFFLINE && it.status != StreamStatus.ERROR) stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        monitor?.release(); monitor = null
        projection?.stop(); projection = null
        AudioLevels.monitoring.value = false
        AudioLevels.internal.value = 0f; AudioLevels.alert.value = 0f
        super.onDestroy()
    }

    companion object {
        fun start(c: Context, code: Int, data: Intent) = ContextCompat.startForegroundService(c,
            Intent(c, MonitorService::class.java).putExtra("code", code).putExtra("data", data))
        fun stop(c: Context) { c.stopService(Intent(c, MonitorService::class.java)) }
    }
}
