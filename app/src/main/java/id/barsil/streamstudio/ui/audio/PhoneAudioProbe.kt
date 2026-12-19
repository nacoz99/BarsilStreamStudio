package id.barsil.streamstudio.ui.audio

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.audiofx.Visualizer
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.pow

/**
 * Level suara HP (0..1) tanpa izin tangkap layar, dibaca dari campuran keluaran suara lewat Visualizer.
 * Dipakai saat belum siaran dan belum menekan PANTAU, supaya meter Suara HP tetap bergerak saat musik diputar.
 * Yang terbaca ialah seluruh keluaran HP (termasuk bunyi dari aplikasi ini). Bila HP tidak mengizinkan, hasilnya 0.
 */
@Composable
internal fun rememberAmbientLevel(active: Boolean): State<Float> {
    val ctx = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    // State dikembalikan apa adanya (bukan nilainya) supaya layar pemanggil tidak digambar ulang tiap level berubah.
    val level = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(owner, active) {
        level.floatValue = 0f
        if (!active) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                return@repeatOnLifecycle
            val vis = runCatching { Visualizer(0) }.getOrNull() ?: return@repeatOnLifecycle
            try {
                withContext(Dispatchers.Default) {
                    val ok = runCatching {
                        vis.setEnabled(false)
                        // Potongan gelombang ~23 ms, sama cepatnya dengan meter mikrofon.
                        vis.setCaptureSize(1024.coerceIn(Visualizer.getCaptureSizeRange()[0], Visualizer.getCaptureSizeRange()[1]))
                        vis.setScalingMode(Visualizer.SCALING_MODE_AS_PLAYED)
                        vis.setMeasurementMode(Visualizer.MEASUREMENT_MODE_PEAK_RMS)
                        vis.setEnabled(true)
                    }.isSuccess
                    if (!ok) return@withContext
                    val m = Visualizer.MeasurementPeakRms()
                    val wave = ByteArray(vis.captureSize)
                    while (isActive) {
                        // Puncak hasil pengukuran Android ditahan sekitar setengah detik, jadi geraknya bertangga.
                        // Karena itu yang dipakai puncak gelombang terbaru; pengukuran hanya untuk suara sangat pelan.
                        var peak = 0
                        if (vis.getWaveForm(wave) == Visualizer.SUCCESS)
                            for (x in wave) peak = maxOf(peak, abs((x.toInt() and 0xff) - 128))
                        level.floatValue = if (peak > 1) peak / 128f
                        else if (vis.getMeasurementPeakRms(m) == Visualizer.SUCCESS && m.mPeak > -9000)
                            minOf(10f.pow(m.mPeak / 2000f), 1f / 128f)
                        else 0f
                        delay(23)
                    }
                }
            } finally {
                level.floatValue = 0f
                runCatching { vis.setEnabled(false) }
                runCatching { vis.release() }
            }
        }
    }
    return level
}

/**
 * true bila HP sedang memutar media (bukan dari aplikasi ini) tetapi level yang tertangkap tetap nol selama sekitar 3 detik.
 * Itu tanda aplikasi pemutar melarang suaranya direkam aplikasi lain, bukan meter yang rusak.
 */
@Composable
internal fun rememberMusicBlocked(level: () -> Float, ownLevel: () -> Float, active: Boolean): Boolean {
    val ctx = LocalContext.current.applicationContext
    val latest by rememberUpdatedState(level)
    val own by rememberUpdatedState(ownLevel)   // bunyi aplikasi ini sendiri (alert, media share) tidak dihitung
    var blocked by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        blocked = false
        if (!active) return@LaunchedEffect
        val am = ctx.getSystemService(AudioManager::class.java)
        var quiet = 0
        while (true) {
            delay(500)
            quiet = if (am.isMusicActive && latest() < 0.002f && own() < 0.002f) quiet + 1 else 0
            blocked = quiet >= 6
        }
    }
    return blocked
}
