package id.barsil.streamstudio.service

import id.barsil.streamstudio.data.tr
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.ByteBuffer

/** Gambar layar terakhir untuk latar pratinjau (hanya di memori, tidak disimpan ke file). */
object ScreenSnapshot {
    val frame = MutableStateFlow<Bitmap?>(null)
    val capturing = MutableStateFlow(false)
    /** Diisi MainActivity: true selama aplikasi ini terlihat. */
    var appVisible = true
        set(value) { field = value; visible.value = value; if (value) onReturn?.invoke() }
    /** Sama dengan [appVisible], tapi bisa diamati. */
    val visible = MutableStateFlow(true)
    internal var onReturn: (() -> Unit)? = null
}

/**
 * Merekam layar sebentar selagi pengguna membuka aplikasi lain (misalnya game).
 * Begitu kembali, frame dari sekitar 2 detik sebelumnya dipakai, lalu perekaman berhenti.
 * Layar aplikasi ini sendiri tidak diambil, supaya tidak muncul gambar di dalam gambar.
 */
class ScreenSnapshotService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private val recent = ArrayDeque<Pair<Long, Bitmap>>()
    private var scheduled = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { finish(); return START_NOT_STICKY }
        val data = intent?.let { IntentCompat.getParcelableExtra(it, "data", Intent::class.java) }
        if (data == null || projection != null) { if (projection == null) stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CH, tr("Gambar layar", "Screenshot"), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0,
            Intent(this, ScreenSnapshotService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val note = NotificationCompat.Builder(this, CH).setContentTitle(tr("Mengambil gambar layar", "Taking a screenshot"))
            .setContentText(tr("Buka game atau aplikasi lain, lalu kembali ke sini", "Open a game or another app, then come back here"))
            .setSmallIcon(android.R.drawable.ic_menu_camera).addAction(0, tr("Selesai", "Done"), stop).build()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
        ServiceCompat.startForeground(this, 3, note, type)
        runCatching { begin(intent.getIntExtra("code", 0), data, intent.getBooleanExtra("portrait", true)) }
            .onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    private fun begin(code: Int, data: Intent, portrait: Boolean) {
        // Ukuran sama rasionya dengan kanvas siaran, jadi letak layar di pratinjau sama dengan di siaran.
        val w = if (portrait) 540 else 960
        val h = if (portrait) 960 else 540
        val mp = getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, data)!!
        projection = mp
        // Android 14 mewajibkan callback terdaftar sebelum layar virtual dibuat.
        mp.registerCallback(object : MediaProjection.Callback() { override fun onStop() { finish() } }, main)
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader = r
        r.setOnImageAvailableListener({
            // Dibaca paling cepat tiap 250 ms; yang diambil selalu frame terbaru.
            if (!scheduled) { scheduled = true; main.postDelayed({ scheduled = false; grab() }, 250) }
        }, main)
        display = mp.createVirtualDisplay("barsil-snapshot", w, h, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, main)
        ScreenSnapshot.capturing.value = true
        ScreenSnapshot.onReturn = { if (recent.isNotEmpty()) finish() }
    }

    private fun grab() {
        val image = runCatching { reader?.acquireLatestImage() }.getOrNull() ?: return
        try {
            if (ScreenSnapshot.appVisible) return
            recent.addLast(SystemClock.uptimeMillis() to toBitmap(image))
            while (recent.size > 10) recent.removeFirst()
        } finally { image.close() }
    }

    private fun toBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val padded = plane.rowStride / plane.pixelStride
        val full = Bitmap.createBitmap(padded, image.height, Bitmap.Config.ARGB_8888)
        // Baris terakhir bisa lebih pendek dari rowStride, jadi disalin dulu ke buffer berukuran penuh.
        val buf = ByteBuffer.allocateDirect(plane.rowStride * image.height)
        buf.put(plane.buffer); buf.rewind()
        full.copyPixelsFromBuffer(buf)
        return if (padded == image.width) full else Bitmap.createBitmap(full, 0, 0, image.width, image.height)
    }

    private fun finish() {
        // Frame 2 detik sebelum kembali, supaya animasi pindah aplikasi tidak ikut terambil.
        val now = SystemClock.uptimeMillis()
        val pick = recent.lastOrNull { now - it.first >= 2000 } ?: recent.firstOrNull()
        pick?.let { ScreenSnapshot.frame.value = it.second }
        recent.clear()
        stopSelf()
    }

    override fun onDestroy() {
        ScreenSnapshot.onReturn = null
        ScreenSnapshot.capturing.value = false
        main.removeCallbacksAndMessages(null)
        display?.release(); display = null
        reader?.close(); reader = null
        projection?.stop(); projection = null
        super.onDestroy()
    }

    companion object {
        private const val ACTION_STOP = "id.barsil.streamstudio.SNAPSHOT_STOP"
        private const val CH = "snapshot"
        fun start(c: Context, code: Int, data: Intent, portrait: Boolean) = ContextCompat.startForegroundService(c,
            Intent(c, ScreenSnapshotService::class.java)
                .putExtra("code", code).putExtra("data", data).putExtra("portrait", portrait))
        fun stop(c: Context) { c.stopService(Intent(c, ScreenSnapshotService::class.java)) }
    }
}
