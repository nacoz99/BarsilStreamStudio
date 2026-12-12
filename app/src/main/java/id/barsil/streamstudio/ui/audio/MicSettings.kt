package id.barsil.streamstudio.ui.audio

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

    val deviceItems = listOf("" to "Otomatis (pilihan sistem)") + options.map { it.key to it.label }
    val deviceLabel = if (s.micDevice.isEmpty()) deviceItems[0].second
        else options.firstOrNull { it.key == s.micDevice }?.label ?: "Tidak terpasang, pakai otomatis"
    val mode = modes.firstOrNull { it.id == s.micMode } ?: modes.first()

    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Pengaturan mikrofon", style = MaterialTheme.typography.titleSmall)

        Picker("Sumber suara", deviceLabel, deviceItems) { onChange(s.copy(micDevice = it)) }
        Text("Colok headset atau mic USB, lalu pilih di sini. Daftar ikut berubah saat dicolok atau dicabut.",
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)

        Picker("Mode rekam", mode.label, modes.map { it.id.toString() to it.label }) { onChange(s.copy(micMode = it.toInt())) }
        Text(mode.hint, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)

        SwitchRow("Peredam gema", "Nyalakan hanya jika suara dari speaker ikut masuk. Sering membuat suara tipis.",
            s.echoCancel) { onChange(s.copy(echoCancel = it)) }
        SwitchRow("Peredam noise", "Mengurangi desis, tetapi bisa membuat suara seperti dalam air.",
            s.noiseSuppress) { onChange(s.copy(noiseSuppress = it)) }

        Text("Kualitas", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(s.sampleRate == 44100, { onChange(s.copy(sampleRate = 44100)) }, { Text("44,1 kHz") })
            FilterChip(s.sampleRate == 48000, { onChange(s.copy(sampleRate = 48000)) }, { Text("48 kHz") })
            FilterChip(s.stereo, { onChange(s.copy(stereo = true)) }, { Text("Stereo") })
            FilterChip(!s.stereo, { onChange(s.copy(stereo = false)) }, { Text("Mono") })
        }
        Text("Mic USB biasanya paling nyaman di 48 kHz. Bitrate audio diatur di Settings (disarankan 128 kbps atau lebih).",
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)

        OutlinedButton(onTest, Modifier.fillMaxWidth(), enabled = hasMic && !busy && !testing) {
            Text(if (testing) testMsg.ifEmpty { "Menguji…" } else "TES SUARA (REKAM 4 DETIK, LALU PUTAR)")
        }
        if (!testing && testMsg.isNotEmpty()) Text(testMsg, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        Text(if (busy) "Siaran sedang berjalan: perubahan di atas berlaku di siaran berikutnya."
             else "Perubahan berlaku mulai siaran berikutnya. Tes suara memakai pengaturan di atas.",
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
