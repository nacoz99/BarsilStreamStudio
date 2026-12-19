package id.barsil.streamstudio.ui.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import id.barsil.streamstudio.data.AudioSettings
import id.barsil.streamstudio.service.MicInput
import kotlin.math.abs
import kotlinx.coroutines.awaitCancellation

/** Meter mikrofon saat belum siaran. Saat siaran, level datang dari service (AudioLevels). */
private class MicMonitor(private val ctx: Context, private val s: AudioSettings, private val onLevel: (Float) -> Unit) {
    @Volatile private var running = false
    fun start() {
        val h = MicInput.open(ctx, s, 44100) ?: return   // memakai perangkat dan mode yang dipilih
        running = true
        Thread {
            val buf = ShortArray(1024)
            runCatching { h.record.startRecording() }
            var peak = 0; var lastPub = 0L
            while (running) {
                val n = h.record.read(buf, 0, buf.size)
                if (n > 0) {
                    for (i in 0 until n) { val v = abs(buf[i].toInt()); if (v > peak) peak = v }
                    // Cukup sekitar 15 kali per detik: meter sudah menghaluskan sendiri, dan tiap pembaruan menggambar ulang.
                    val t = android.os.SystemClock.uptimeMillis()
                    if (t - lastPub >= 66) { onLevel(peak / 32768f); peak = 0; lastPub = t }
                }
                else if (n < 0) break
            }
            runCatching { h.record.stop() }; h.release()
        }.start()
    }
    fun stop() { running = false }
}

/**
 * Level mikrofon (0..1) selagi [active]. Mic hanya dipakai saat BARSIL tampil di depan;
 * begitu pindah aplikasi (misalnya ke TikTok), mic langsung dilepas.
 */
@Composable
internal fun rememberMicLevel(s: AudioSettings?, active: Boolean): State<Float> {
    val ctx = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    // State dikembalikan apa adanya (bukan nilainya) supaya layar pemanggil tidak digambar ulang tiap level berubah.
    val level = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(owner, active, s?.micDevice, s?.micMode, s?.echoCancel, s?.noiseSuppress) {
        level.floatValue = 0f
        if (!active || s == null) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                return@repeatOnLifecycle
            val monitor = MicMonitor(ctx, s) { level.floatValue = it }
            monitor.start()
            try { awaitCancellation() } finally { monitor.stop(); level.floatValue = 0f }
        }
    }
    return level
}
