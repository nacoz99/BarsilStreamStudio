package id.barsil.streamstudio.ui.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.data.AudioSettings
import id.barsil.streamstudio.service.AudioLevels
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlin.math.abs
import kotlin.math.sqrt

/** Meter mikrofon saat belum siaran. Saat siaran, level datang dari service (AudioLevels). */
private class MicMonitor(private val onLevel: (Float) -> Unit) {
    @Volatile private var running = false
    @SuppressLint("MissingPermission")
    fun start() {
        val rate = 44100
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2)
        }.getOrNull() ?: return
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return }
        running = true
        Thread {
            val buf = ShortArray(1024)
            runCatching { rec.startRecording() }
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n > 0) { var p = 0; for (i in 0 until n) { val v = abs(buf[i].toInt()); if (v > p) p = v }; onLevel(p / 32768f) }
            }
            runCatching { rec.stop() }; rec.release()
        }.start()
    }
    fun stop() { running = false }
}

@Composable
fun AudioScreen(vm: AudioViewModel = viewModel()) {
    val ctx = LocalContext.current
    val saved by vm.settings.collectAsStateWithLifecycle()
    val loaded = saved ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    var s by remember(loaded) { mutableStateOf(loaded) }
    fun commit(n: AudioSettings) { s = n; vm.save(n) }

    val st by StreamStateHolder.state.collectAsStateWithLifecycle()
    val busy = st.status != StreamStatus.OFFLINE && st.status != StreamStatus.ERROR
    val liveMic by AudioLevels.mic.collectAsStateWithLifecycle()
    val liveInt by AudioLevels.internal.collectAsStateWithLifecycle()

    var hasMic by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasMic = it }
    var monitorLevel by remember { mutableFloatStateOf(0f) }
    DisposableEffect(hasMic, busy) {
        val m = MicMonitor { monitorLevel = it }
        if (hasMic && !busy) m.start()
        onDispose { m.stop() }
    }
    // Saat siaran level sudah memuat volume/mute; saat monitor, tampilkan perkiraan dengan pengaturan saat ini.
    val micShown = if (busy) liveMic else if (s.micMuted) 0f else (monitorLevel * s.micVolume).coerceIn(0f, 1f)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Audio Mixer", style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan)

        Channel("Mikrofon", micShown, s.micVolume, s.micMuted,
            onVolume = { s = s.copy(micVolume = it) }, onVolumeDone = { vm.save(s) },
            onMute = { commit(s.copy(micMuted = it)) })
        if (!hasMic && !busy) OutlinedButton({ askMic.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Aktifkan meter mikrofon") }

        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Audio internal (suara dari HP)", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Switch(s.internalOn, { commit(s.copy(internalOn = it)) })
            }
            if (s.internalOn) {
                Meter(if (busy) liveInt else 0f)
                VolumeRow(s.internalVolume, s.internalMuted, { s = s.copy(internalVolume = it) }, { vm.save(s) }, { commit(s.copy(internalMuted = it)) })
                if (!busy) Text("Meter audio internal muncul saat siaran berjalan.", color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
            Text("Berlaku di siaran berikutnya. Syarat: Android 10+ dan scene memakai Screen Capture. " +
                "Aplikasi yang melarang perekaman suaranya (misalnya sebagian aplikasi musik, video berhak cipta, atau panggilan) tidak ikut tertangkap.",
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Text("Volume dan mute langsung berlaku saat siaran berjalan. Volume di atas 100% bisa membuat suara pecah.",
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Channel(name: String, level: Float, volume: Float, muted: Boolean,
                    onVolume: (Float) -> Unit, onVolumeDone: () -> Unit, onMute: (Boolean) -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, style = MaterialTheme.typography.titleSmall)
        Meter(level)
        VolumeRow(volume, muted, onVolume, onVolumeDone, onMute)
    }

@Composable
private fun VolumeRow(volume: Float, muted: Boolean, onVolume: (Float) -> Unit, onDone: () -> Unit, onMute: (Boolean) -> Unit) {
    Text("Volume: ${(volume * 100).toInt()}%", color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
    Slider(volume, onVolume, valueRange = 0f..2f, onValueChangeFinished = onDone)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Mute", Modifier.weight(1f))
        Switch(muted, onMute)
    }
}

@Composable
private fun Meter(level: Float) {
    val v by animateFloatAsState(sqrt(level.coerceIn(0f, 1f)), tween(80), label = "meter")
    LinearProgressIndicator({ v }, Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
        color = if (v > 0.9f) BarsilColors.Live else BarsilColors.Cyan, trackColor = BarsilColors.Background)
}
