package id.barsil.streamstudio.ui.audio

import id.barsil.streamstudio.data.tr
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.data.AudioSettings
import id.barsil.streamstudio.service.MicInput
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Pilihan perangkat mikrofon, mode rekam, peredam, dan kualitas audio, plus tombol tes suara. */
@Composable
internal fun MicSettingsCard(
    s: AudioSettings, busy: Boolean, hasMic: Boolean, testing: Boolean, testMsg: String,
    onTest: () -> Unit, onChange: (AudioSettings) -> Unit
) {
    val ctx = LocalContext.current
    var options by remember { mutableStateOf(MicInput.options(ctx)) }
    val modes = remember { MicInput.modes(ctx) }
    DisposableEffect(Unit) {
        val am = ctx.getSystemService(AudioManager::class.java)
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { options = MicInput.options(ctx) }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { options = MicInput.options(ctx) }
        }
        am.registerAudioDeviceCallback(cb, null)
        onDispose { am.unregisterAudioDeviceCallback(cb) }
    }

    val deviceItems = listOf("" to tr("Otomatis (pilihan sistem)", "Automatic (system choice)")) + options.map { it.key to it.label }
    val deviceLabel = if (s.micDevice.isEmpty()) deviceItems[0].second
        else options.firstOrNull { it.key == s.micDevice }?.label ?: tr("Tidak terpasang, pakai otomatis", "Not plugged in, using automatic")
    val mode = modes.firstOrNull { it.id == s.micMode } ?: modes.first()

    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Pengaturan mikrofon", "Microphone settings"), style = MaterialTheme.typography.titleSmall)

        Picker(tr("Sumber suara", "Audio input"), deviceLabel, deviceItems) { onChange(s.copy(micDevice = it)) }
        Text(tr("Colok headset atau mic USB, lalu pilih di sini. Daftar ikut berubah saat dicolok atau dicabut.", "Plug in a headset or USB mic, then choose it here. The list updates when you plug or unplug."),
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)

        Picker(tr("Mode rekam", "Recording mode"), mode.label, modes.map { it.id.toString() to it.label }) { onChange(s.copy(micMode = it.toInt())) }
        Text(mode.hint, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)

        SwitchRow(tr("Peredam gema", "Echo suppression"), tr("Nyalakan hanya jika suara dari speaker ikut masuk. Sering membuat suara tipis.", "Turn on only if speaker sound is getting in. It often makes audio sound thin."),
            s.echoCancel) { onChange(s.copy(echoCancel = it)) }
        SwitchRow(tr("Peredam noise", "Noise suppression"), tr("Mengurangi desis, tetapi bisa membuat suara seperti dalam air.", "Reduces hiss, but can make audio sound underwater."),
            s.noiseSuppress) { onChange(s.copy(noiseSuppress = it)) }

        Text(tr("Kualitas", "Quality"), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(s.sampleRate == 44100, { onChange(s.copy(sampleRate = 44100)) }, { Text(tr("44,1 kHz", "44.1 kHz")) })
            FilterChip(s.sampleRate == 48000, { onChange(s.copy(sampleRate = 48000)) }, { Text("48 kHz") })
            FilterChip(s.stereo, { onChange(s.copy(stereo = true)) }, { Text("Stereo") })
            FilterChip(!s.stereo, { onChange(s.copy(stereo = false)) }, { Text("Mono") })
        }
        Text(tr("Mic USB biasanya paling nyaman di 48 kHz. Bitrate audio diatur di Settings (disarankan 128 kbps atau lebih).", "USB mics usually work best at 48 kHz. Set the audio bitrate in Settings (128 kbps or higher recommended)."),
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)

        OutlinedButton(onTest, Modifier.fillMaxWidth(), enabled = hasMic && !busy && !testing) {
            Text(if (testing) testMsg.ifEmpty { tr("Menguji…", "Testing…") } else tr("TES SUARA (REKAM 4 DETIK, LALU PUTAR)", "SOUND TEST (RECORD 4 SECONDS, THEN PLAY)"))
        }
        if (!testing && testMsg.isNotEmpty()) Text(testMsg, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        Text(if (busy) tr("Siaran sedang berjalan: perubahan di atas berlaku di siaran berikutnya.", "A stream is running: changes above apply to the next stream.")
             else tr("Perubahan berlaku mulai siaran berikutnya. Tes suara memakai pengaturan di atas.", "Changes apply from the next stream. The sound test uses the settings above."),
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SwitchRow(title: String, hint: String, on: Boolean, onToggle: (Boolean) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(hint, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(on, onToggle)
    }

@Composable
private fun Picker(title: String, value: String, items: List<Pair<String, String>>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text(value, maxLines = 1) }
            DropdownMenu(open, { open = false }) {
                items.forEach { (key, label) ->
                    DropdownMenuItem({ Text(label) }, { onPick(key); open = false })
                }
            }
        }
    }
}
