package id.barsil.streamstudio.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.data.VoiceFx
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.theme.BarsilColors

private fun presetName(id: String) = when (id) {
    "off" -> tr("Asli", "Original")
    "clear" -> tr("Jernih", "Clear")
    "podcast" -> "Podcast"
    "warm" -> tr("Hangat", "Warm")
    "deep" -> tr("Suara berat", "Deep voice")
    "chipmunk" -> tr("Chipmunk", "Chipmunk")
    "robot" -> "Robot"
    "phone" -> tr("Telepon", "Phone")
    "echo" -> tr("Gema", "Echo")
    "hall" -> tr("Aula", "Hall")
    else -> tr("Buatan sendiri", "Custom")
}

/** Filter suara mic bawaan + pengaturan sendiri. Berlaku langsung, termasuk saat live. */
@Composable
internal fun VoiceFilterCard(fx: VoiceFx, canTest: Boolean, testing: Boolean, testMsg: String, onTest: () -> Unit, onChange: (VoiceFx) -> Unit) {
    var tune by remember { mutableStateOf(false) }
    var draft by remember(fx) { mutableStateOf(fx) }

    @Composable
    fun knob(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, change: (Float) -> VoiceFx) {
        Text("$label: $shown", style = MaterialTheme.typography.labelSmall, color = BarsilColors.Muted)
        Slider(value, { draft = change(it).copy(preset = "custom") }, valueRange = range, onValueChangeFinished = { onChange(draft) })
    }
    fun percent(v: Float) = if (v <= 0f) tr("mati", "off") else "${(v * 100).toInt()}%"
    fun hz(v: Float) = if (v <= 0f) tr("mati", "off") else "${v.toInt()} Hz"

    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("Filter suara mic", "Mic voice filter"), style = MaterialTheme.typography.titleSmall)
        Text(tr("Aktif: ", "Active: ") + presetName(fx.preset), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VoiceFx.PRESETS.forEach { p -> FilterChip(fx.preset == p.preset, { onChange(p) }, { Text(presetName(p.preset)) }) }
        }
        TextButton({ tune = !tune }) { Text(if (tune) tr("TUTUP PENGATURAN", "HIDE CONTROLS") else tr("ATUR SENDIRI", "CUSTOMIZE")) }
        if (tune) {
            val d = draft
            knob(tr("Peredam noise (gate)", "Noise gate"), d.gate, 0f..1f, percent(d.gate)) { d.copy(gate = it) }
            knob(tr("Potong dengung bawah", "Low cut"), d.lowCut, 0f..500f, hz(d.lowCut)) { d.copy(lowCut = it) }
            knob("Bass", d.bass, -12f..12f, "%+.0f dB".format(d.bass)) { d.copy(bass = it) }
            knob(tr("Vokal (mid)", "Presence (mid)"), d.mid, -12f..12f, "%+.0f dB".format(d.mid)) { d.copy(mid = it) }
            knob("Treble", d.treble, -12f..12f, "%+.0f dB".format(d.treble)) { d.copy(treble = it) }
            knob(tr("Kompresor (ratakan volume)", "Compressor"), d.comp, 0f..1f, percent(d.comp)) { d.copy(comp = it) }
            knob(tr("Nada", "Pitch"), d.pitch, -7f..7f, "%+.1f".format(d.pitch)) { d.copy(pitch = it) }
            knob("Robot", d.robot, 0f..1f, percent(d.robot)) { d.copy(robot = it) }
            knob(tr("Gema", "Echo"), d.echo, 0f..1f, percent(d.echo)) { d.copy(echo = it) }
            knob(tr("Ruang aula (reverb)", "Reverb"), d.reverb, 0f..1f, percent(d.reverb)) { d.copy(reverb = it) }
        }
        OutlinedButton(onTest, Modifier.fillMaxWidth(), enabled = canTest && !testing) {
            Text(if (testing) testMsg.ifEmpty { tr("Menguji…", "Testing…") } else tr("COBA FILTER (REKAM 4 DETIK, LALU PUTAR)", "TRY FILTER (RECORD 4 SECONDS, THEN PLAY)"))
        }
        Text(tr("Filter berlaku untuk suara mic di siaran dan rekaman, dan bisa diganti saat live.",
            "The filter applies to the mic in streams and recordings, and can be changed while live."),
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
    }
}
