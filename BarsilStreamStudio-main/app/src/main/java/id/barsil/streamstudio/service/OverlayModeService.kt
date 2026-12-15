package id.barsil.streamstudio.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/**
 * Mode tanpa stream key: layer scene aktif (gambar, teks, alert, mediashare) ditempel di atas layar HP,
 * sehingga ikut tersiar oleh mode "Game seluler" milik TikTok.
 * Semuanya dalam SATU jendela: beberapa jendela yang bertumpuk akan membuat Android memblokir sentuhan ke game.
 */
class OverlayModeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var root: FrameLayout? = null
    private var layers: OverlayLayers? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { stopSelf(); return START_NOT_STICKY }
        ServiceCompat.startForeground(this, 4, notification(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (root == null) runCatching { show() }.onSuccess {
            // Chat, gift, dan follow TikTok tetap masuk selama sesi berjalan.
            scope.launch { keepTikTokConnected(applicationContext) }
            DonationRelay.liveStarted(applicationContext, "overlay")
        }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    private fun show() {
        val box = FrameLayout(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT)
        // Android 12+ hanya meneruskan sentuhan ke game bila jendela maksimal 80% pekat.
        lp.alpha = 0.8f
        if (Build.VERSION.SDK_INT >= 28)
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        getSystemService(WindowManager::class.java).addView(box, lp)
        root = box
        val overlay = OverlayLayers(this, box)
        layers = overlay
        _running.value = true
        val repo = SceneRepository(applicationContext)
        scope.launch {
            repo.state.map { s -> s.scenes.first { it.id == s.activeId }.sources.filter { it.visible } }
                .distinctUntilChanged().collect { overlay.set(it) }
        }
        // Disembunyikan selagi BARSIL dibuka supaya tidak menutupi menu; muncul lagi di atas game.
        scope.launch { ScreenSnapshot.visible.collect { box.visibility = if (it) View.GONE else View.VISIBLE } }
    }

    override fun onDestroy() {
        scope.cancel()
        layers?.clear(); layers = null
        root?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        root = null
        _running.value = false
        TikTokChatHub.sessionOn = false
        TikTokChatHub.release()
        DonationRelay.liveEnded("overlay")
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("overlay_mode", tr("Overlay game", "Game overlay"), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 3,
            Intent(this, OverlayModeService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "overlay_mode").setContentTitle(tr("Overlay game aktif", "Game overlay is on"))
            .setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true).addAction(0, tr("Matikan", "Turn off"), stop).build()
    }

    companion object {
        private const val STOP = "id.barsil.streamstudio.OVERLAY_MODE_STOP"
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running
        fun start(c: Context) { c.startForegroundService(Intent(c, OverlayModeService::class.java)) }
        fun stop(c: Context) { c.stopService(Intent(c, OverlayModeService::class.java)) }
    }
}
