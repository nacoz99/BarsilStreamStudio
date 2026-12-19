package id.barsil.streamstudio.ui.audio

import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.LocalBarInset

import android.Manifest
import android.app.Activity
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.data.AudioSettings
import id.barsil.streamstudio.data.VoiceFx
import id.barsil.streamstudio.service.AudioLevels
import id.barsil.streamstudio.service.MicInput
import id.barsil.streamstudio.service.MicTest
import id.barsil.streamstudio.service.MonitorService
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.ScreenHeader
import kotlin.math.abs
import kotlin.math.log10

@Composable
fun AudioScreen(vm: AudioViewModel = viewModel()) {
    val ctx = LocalContext.current
    val saved by vm.settings.collectAsStateWithLifecycle()
    val loaded = saved ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    var s by remember(loaded) { mutableStateOf(loaded) }
    fun commit(n: AudioSettings) { s = n; vm.save(n) }

    val st by StreamStateHolder.state.collectAsStateWithLifecycle()
    val busy = st.status != StreamStatus.OFFLINE && st.status != StreamStatus.ERROR
    val liveMicS = AudioLevels.mic.collectAsStateWithLifecycle()
    val liveIntS = AudioLevels.internal.collectAsStateWithLifecycle()
    val liveAlertS = AudioLevels.alert.collectAsStateWithLifecycle()
    val playback by AudioLevels.playback.collectAsStateWithLifecycle()
    val monitoring by AudioLevels.monitoring.collectAsStateWithLifecycle()
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (Build.VERSION.SDK_INT >= 29 && r.resultCode == Activity.RESULT_OK && d != null) MonitorService.start(ctx, r.resultCode, d)
    }

    var hasMic by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasMic = it }
    var testing by remember { mutableStateOf(false) }
    var testMsg by remember { mutableStateOf("") }
    // Meter dibuka ulang bila perangkat/mode berubah; dijeda saat tes suara agar mic tidak dipakai dua kali.
    val monitorLevelS = rememberMicLevel(s, hasMic && !busy && !testing)
    val ambientS = rememberAmbientLevel(hasMic && !busy && !monitoring)
    val blocked = rememberMusicBlocked({ liveIntS.value }, { liveAlertS.value }, s.internalOn && (monitoring || (busy && playback)))
    // Saat siaran level sudah memuat volume/mute; saat monitor, tampilkan perkiraan dengan pengaturan saat ini.
    val micShown: () -> Float = { if (busy) liveMicS.value else if (s.micMuted) 0f else (monitorLevelS.value * s.micVolume).coerceIn(0f, 1f) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Audio Mixer", tr("Atur volume tiap jalur suara", "Adjust the volume of each audio track"))

        Channel(tr("Mikrofon", "Microphone"), tr("Suara Anda", "Your voice"), micShown, s.micVolume, !s.micMuted,
            onVolume = { s = s.copy(micVolume = it) }, onVolumeDone = { vm.save(s) },
            onToggle = { commit(s.copy(micMuted = !it)) })
        if (!hasMic && !busy) OutlinedButton({ askMic.launch(Manifest.permission.RECORD_AUDIO) }) { Text(tr("Aktifkan meter mikrofon", "Enable the microphone meter")) }
        VoiceFilterCard(VoiceFx.decode(s.voiceFx), canTest = hasMic && !busy, testing = testing, testMsg = testMsg,
            onTest = { testing = true; testMsg = ""; MicTest.run(ctx, s, { testMsg = it }, { testing = false }) },
            onChange = { commit(s.copy(voiceFx = it.encode())) })

        if (!busy && hasMic && Build.VERSION.SDK_INT >= 29) OutlinedButton({
            if (monitoring) MonitorService.stop(ctx) else capture.launch(
                ctx.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
        }, Modifier.fillMaxWidth()) { Text(if (monitoring) tr("BERHENTI PANTAU", "STOP MONITORING") else tr("PANTAU SUARA HP & ALERT", "MONITOR PHONE & ALERT AUDIO")) }

        Channel(tr("Suara HP", "Phone audio"), tr("Game, musik, dan aplikasi lain", "Games, music, and other apps"), { if (busy || monitoring) liveIntS.value else (ambientS.value * s.internalVolume).coerceIn(0f, 1f) }, s.internalVolume, s.internalOn,
            onVolume = { s = s.copy(internalVolume = it) }, onVolumeDone = { vm.save(s) },
            onToggle = { commit(s.copy(internalOn = it)) })
        if (blocked) Text(tr("Musik terdeteksi diputar, tetapi suaranya tidak terbaca. Sebagian aplikasi pemutar melarang suaranya direkam aplikasi lain, jadi tidak ikut tersiar. Coba pemutar lain atau file musik dari memori HP.", "Music is playing, but its sound cannot be read. Some player apps forbid other apps from recording their audio, so it will not be streamed. Try another player or a music file from the phone storage."),
            color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall)

        Channel(tr("Alert & widget", "Alerts & widgets"), tr("Donasi dan mediashare", "Donations and mediashare"), { if (busy || monitoring) liveAlertS.value else 0f }, s.alertVolume, s.alertOn,
            onVolume = { s = s.copy(alertVolume = it) }, onVolumeDone = { vm.save(s) },
            onToggle = { commit(s.copy(alertOn = it)) })

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Redam mic saat alert bunyi", "Duck mic while an alert plays"), style = MaterialTheme.typography.titleSmall)
                Text(tr("Mengurangi pantulan speaker di siaran; suara Anda ikut mengecil sebentar.", "Reduces speaker echo in the stream; your voice gets quieter for a moment."),
                    color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
            Switch(s.duck, { commit(s.copy(duck = it)) })
        }
        MicSettingsCard(s, busy, hasMic, testing, testMsg, onTest = {
            testing = true; testMsg = ""
            MicTest.run(ctx, s, { testMsg = it }, { testing = false })
        }, onChange = { commit(it) })
        if (busy && !playback) Text(tr("Siaran ini hanya menangkap mikrofon. Untuk Suara HP atau Alert, aktifkan dulu lalu mulai siaran lagi.", "This stream only captures the microphone. For Phone audio or Alerts, enable them first, then restart the stream."),
            color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall)
        Text(tr("Butuh Android 10+. Saat mulai siaran, izinkan rekam layar (pilih seluruh layar); di scene kamera izin itu hanya ", "Needs Android 10+. When starting the stream, allow screen recording (choose entire screen); in camera scenes that permission is only ") +
            tr("dipakai untuk suara. Sebagian aplikasi melarang suaranya direkam. Pakai headset agar suara dari speaker tidak ", "used for audio. Some apps block audio capture. Use a headset so speaker sound does not ") +
            tr("masuk lagi ke mikrofon. Sebelum live, tekan Pantau untuk menggerakkan meter Suara HP dan Alert.", "get back into the microphone. Before going live, tap Monitor to check the Phone audio and Alert meters."),
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Channel(name: String, hint: String, level: () -> Float, volume: Float, on: Boolean,
                    onVolume: (Float) -> Unit, onVolumeDone: () -> Unit, onToggle: (Boolean) -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                Text(if (on) hint else tr("Nonaktif", "Off"), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
            }
            Switch(on, onToggle)
        }
        Meter { if (on) level() else 0f }
        Text("${(volume * 100).toInt()}%  ·  " + if (volume <= 0f) "-∞ dB" else "%+.1f dB".format(20 * log10(volume)),
            color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Slider(volume, onVolume, valueRange = 0f..2f, onValueChangeFinished = onVolumeDone)
    }

/** Meter ala OBS dalam skala dB (-60..0): hijau, kuning mulai -20 dB, merah mulai -9 dB. */
@Composable
internal fun Meter(level: () -> Float) {
    // Level dibaca di sini (bukan oleh layar pemanggil), jadi perubahan level hanya menggambar ulang batang meter ini.
    fun toTarget(l: Float) = if (l <= 0.001f) 0f else ((20 * log10(l) + 60) / 60).coerceIn(0f, 1f)
    val read by rememberUpdatedState(level)
    // Gerak meter dihaluskan per frame: naik cepat, turun pelan. Sumber level suara HP sering bolong
    // sesaat (terbaca nol), dan tanpa ini meternya tampak patah-patah.
    var v by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            // Hening dan batang sudah di nol: berhenti meminta frame sampai ada suara lagi.
            if (v <= 0f && toTarget(read()) <= 0f) { last = 0L; snapshotFlow { toTarget(read()) }.first { it > 0f } }
            withFrameNanos { now ->
                val latest = toTarget(read())
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                v = if (latest > v) v + (latest - v) * (dt / 0.04f).coerceAtMost(1f)
                    else maxOf(latest, v - dt * 0.6f)   // turun sekitar 36 dB per detik
            }
        }
    }
    Canvas(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
        fun part(from: Float, to: Float, color: Color) {
            fun bar(end: Float, c: Color) = drawRect(c, Offset(size.width * from, 0f), Size(size.width * (end - from), size.height))
            bar(to, color.copy(alpha = 0.18f))
            if (v > from) bar(minOf(v, to), color)
        }
        part(0f, 40f / 60f, Color(0xFF22C55E))
        part(40f / 60f, 51f / 60f, Color(0xFFEAB308))
        part(51f / 60f, 1f, Color(0xFFEF4444))
    }
}
