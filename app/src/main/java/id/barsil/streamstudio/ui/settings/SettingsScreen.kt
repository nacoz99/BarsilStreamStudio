package id.barsil.streamstudio.ui.settings

import android.app.Activity
import id.barsil.streamstudio.data.UiPrefs
import kotlin.math.roundToInt
import id.barsil.streamstudio.data.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import id.barsil.streamstudio.ui.theme.Palette

import id.barsil.streamstudio.ui.LocalBarInset

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.data.SettingsRepository
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.DockPanel
import id.barsil.streamstudio.ui.theme.ScreenHeader
import id.barsil.streamstudio.ui.theme.SwitchRow
import id.barsil.streamstudio.update.UpdateCard
import id.barsil.streamstudio.update.UpdateViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(updater: UpdateViewModel, vm: SettingsViewModel = viewModel()) {
    val saved by vm.saved.collectAsStateWithLifecycle()
    val loaded = saved ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    // Tidak di-reset tiap data tersimpan berubah, supaya ketikan yang belum disimpan tidak hilang saat preset kanvas dipilih.
    var s by remember { mutableStateOf(loaded) }
    LaunchedEffect(loaded.portrait, loaded.canvasWidth, loaded.canvasHeight, loaded.height) {
        s = s.copy(portrait = loaded.portrait, canvasWidth = loaded.canvasWidth, canvasHeight = loaded.canvasHeight, height = loaded.height)
    }
    var info by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val streamState by StreamStateHolder.state.collectAsState()
    val streaming = streamState.status != StreamStatus.OFFLINE && streamState.status != StreamStatus.ERROR

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Settings", tr("Pengaturan siaran", "Stream settings"))

        // ---- mode siaran: paling atas ----
        val modePrefs = remember { ctx.getSharedPreferences("studio_mode", android.content.Context.MODE_PRIVATE) }
        var withKey by remember { mutableStateOf(!freeModeAllowed(ctx) || modePrefs.getBoolean("withKey", true)) }
        val overlayOn by id.barsil.streamstudio.service.OverlayModeService.running.collectAsState()
        ModeSelector(withKey, enabled = !overlayOn && !streaming) {
            withKey = it; modePrefs.edit().putBoolean("withKey", it).apply()
        }
        if (overlayOn || streaming) Text(if (streaming) tr("Hentikan siaran untuk ganti mode.", "Stop the stream to change mode.") else tr("Matikan overlay untuk ganti mode.", "Turn off the overlay to change mode."),
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        if (withKey) DockPanel(tr("Server siaran", "Stream server")) {
            OutlinedTextField(s.rtmpUrl, { s = s.copy(rtmpUrl = it) }, Modifier.fillMaxWidth(),
                label = { Text("RTMP Server URL") }, singleLine = true)
            OutlinedTextField(s.streamKey, { s = s.copy(streamKey = it) }, Modifier.fillMaxWidth(),
                label = { Text("Stream Key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation())
            Button({ info = vm.save(s) ?: tr("Tersimpan.", "Saved.") }, Modifier.fillMaxWidth()) { Text(tr("Simpan server", "Save server")) }
            info?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(tr("Mulai siaran lewat tombol START STREAM di Studio.", "Start streaming with the START STREAM button in Studio."), color = BarsilColors.Muted,
                style = MaterialTheme.typography.bodySmall)
        } else id.barsil.streamstudio.ui.studio.OverlayModeCard(streaming)

        DockPanel(tr("Bahasa & ukuran tampilan", "Language & display size")) {
            val activity = LocalContext.current as? Activity
            var scale by remember { mutableFloatStateOf(UiPrefs.scale) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(UiPrefs.english, { if (!UiPrefs.english) { UiPrefs.setEnglish(ctx, true); activity?.recreate() } },
                    { Text("English") }, enabled = !streaming)
                FilterChip(!UiPrefs.english, { if (UiPrefs.english) { UiPrefs.setEnglish(ctx, false); activity?.recreate() } },
                    { Text("Indonesia") }, enabled = !streaming)
            }
            fun apply(value: Float) { UiPrefs.setScale(ctx, value); activity?.recreate() }
            Text(tr("Ukuran huruf & tampilan", "Font & display size") + ": ${(scale * 100).roundToInt()}%",
                style = MaterialTheme.typography.bodyMedium)
            Slider(scale, { scale = (it * 20).roundToInt() / 20f }, enabled = !streaming,
                valueRange = UiPrefs.MIN_SCALE..UiPrefs.MAX_SCALE,
                onValueChangeFinished = { if (scale != UiPrefs.scale) apply(scale) },
                colors = SliderDefaults.colors(inactiveTrackColor = BarsilColors.Line))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ apply(UiPrefs.MIN_SCALE) }, enabled = !streaming) { Text(tr("Terkecil", "Smallest")) }
                OutlinedButton({ apply(1f) }, enabled = !streaming) { Text(tr("Normal", "Normal")) }
            }
            if (streaming) Text(tr("Hentikan siaran untuk mengubahnya.", "Stop the stream to change these."),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        }

        DockPanel(tr("Tema warna", "Color theme")) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BarsilColors.palettes.forEach { pal ->
                    ThemeSwatch(pal, BarsilColors.current.id == pal.id) { BarsilColors.select(ctx, pal) }
                }
            }
        }

        DockPanel(tr("Video & audio", "Video & audio")) {
            var askUltra by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({
                    s = s.copy(height = 720, fps = 30, videoKbps = 3500)
                    info = tr("Mode adem dipilih (720p, 30 FPS, 3500 kbps). Tekan tombol simpan agar berlaku.", "Cool mode selected (720p, 30 FPS, 3500 kbps). Tap save to apply.")
                }, Modifier.weight(1f).height(64.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(tr("Mode adem\n(anti panas)", "Cool mode\n(anti heat)"), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                Button({ askUltra = true }, Modifier.weight(1f).height(64.dp), contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BarsilColors.Live, contentColor = androidx.compose.ui.graphics.Color.White)) {
                    Text("Ultra Full HD\n60 FPS", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            if (askUltra) AlertDialog(
                onDismissRequest = { askUltra = false },
                title = { Text(tr("Wajib pakai cooler HP", "A phone cooler is required")) },
                text = { Text(tr("Mode ini sangat berat: 1080p, 60 FPS, 9000 kbps.\n\n", "This mode is very heavy: 1080p, 60 FPS, 9000 kbps.\n\n") +
                    tr("Tanpa cooler, HP cepat panas dan siaran bisa patah-patah (frame drop) atau berhenti.\n\n", "Without a cooler the phone heats up fast and the stream may stutter (frame drops) or stop.\n\n") +
                    tr("Pastikan juga kecepatan upload internet stabil di atas 13 Mbps.", "Also make sure your upload speed is stable above 13 Mbps.")) },
                confirmButton = { TextButton({
                    askUltra = false
                    // Ukuran canvas khusus dikosongkan supaya hasilnya pasti Full HD.
                    s = s.copy(height = 1080, fps = 60, videoKbps = 9000, canvasWidth = 0, canvasHeight = 0)
                    info = vm.save(s) ?: tr("Tersimpan.", "Saved.")
                }) { Text(tr("Saya pakai cooler, aktifkan", "I use a cooler, enable")) } },
                dismissButton = { TextButton({ askUltra = false }) { Text(tr("Batal", "Cancel")) } })
            Label(tr("Resolusi", "Resolution"))
            Chips(listOf(480, 720, 1080), s.height, { "${it}p" }) { s = s.copy(height = it) }
            Label("FPS")
            Chips(listOf(24, 30, 60), s.fps, { "$it" }) { s = s.copy(fps = it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(s.videoKbps.toString(), { s = s.copy(videoKbps = it.toIntOrNull() ?: 0) },
                    Modifier.weight(1f), label = { Text("Video kbps") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(s.audioKbps.toString(), { s = s.copy(audioKbps = it.toIntOrNull() ?: 0) },
                    Modifier.weight(1f), label = { Text("Audio kbps") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            Label(tr("Preset bitrate video", "Video bitrate presets"))
            val suggested = when {
                s.height >= 1080 && s.fps >= 60 -> 9000
                s.height >= 1080 -> 6000
                s.height >= 720 && s.fps >= 60 -> 6000
                s.height >= 720 -> 4500
                s.fps >= 60 -> 3000
                else -> 1800
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(s.videoKbps == suggested, { s = s.copy(videoKbps = suggested) },
                    { Text(tr("Disarankan ${suggested / 1000f} Mbps", "Recommended ${suggested / 1000f} Mbps")) })
                FilterChip(s.videoKbps == 6000, { s = s.copy(videoKbps = 6000) }, { Text("6 Mbps") })
                FilterChip(s.videoKbps == 8000, { s = s.copy(videoKbps = 8000) }, { Text("8 Mbps") })
            }
            Text(tr("Bitrate lebih tinggi membantu menjaga detail saat scene ramai, tetapi membutuhkan upload yang lebih kuat. Mulai dari preset disarankan; jangan melebihi sekitar 70% kecepatan upload stabil.", "A higher bitrate keeps detail in busy scenes but needs a stronger upload. Start with the recommended preset; stay under about 70% of your stable upload speed."),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)

            // ---- kanvas & kamera ----
            HorizontalDivider(color = BarsilColors.Line)
            Label(tr("Kanvas siaran", "Stream canvas"))
            val shortSide = if (s.canvasWidth > 0) minOf(s.canvasWidth, s.canvasHeight) else s.height
            val longSide = (shortSide * 16 / 9) and 1.inv()
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                FilterChip(!s.portrait, { scope.launch { SettingsRepository(ctx).setOrientation(false) } },
                    { Text(tr("16:9 Lanskap", "16:9 Landscape")) }, Modifier.weight(1f), enabled = !streaming)
                FilterChip(s.portrait, { scope.launch { SettingsRepository(ctx).setOrientation(true) } },
                    { Text(tr("9:16 Potret", "9:16 Portrait")) }, Modifier.weight(1f), enabled = !streaming)
            }
            Text(tr("Ukuran siaran: ", "Stream size: ") + (if (s.portrait) "${shortSide}×$longSide" else "${longSide}×$shortSide") +
                    tr(". Pilihan ini hanya mengubah kanvas siaran; layar HP tidak ikut berputar. Resolusi diatur di pilihan Resolusi di atas.", ". This only changes the stream canvas; the phone screen does not rotate. Set the resolution in the Resolution option above.") +
                    (if (streaming) tr(" Hentikan siaran untuk mengganti kanvas.", " Stop the stream to change the canvas.") else ""),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            SwitchRow(tr("Putar gambar 180° (kamera)", "Rotate image 180° (camera)"), s.rotate180, { s = s.copy(rotate180 = it) })
            SwitchRow(tr("Cermin kiri-kanan (kamera)", "Mirror left-right (camera)"), s.mirror, { s = s.copy(mirror = it) })
        }

        Button({ info = vm.save(s) ?: tr("Tersimpan.", "Saved.") }, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(10.dp)) { Text(tr("SIMPAN", "SAVE")) }
        info?.let { Text(it, color = if (it == tr("Tersimpan.", "Saved.")) BarsilColors.Cyan else BarsilColors.Live) }

        UpdateCard(updater)
    }
}

@Composable private fun Label(t: String) = Text(t, color = BarsilColors.Muted, style = MaterialTheme.typography.labelMedium)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(opts: List<Int>, sel: Int, label: (Int) -> String, onPick: (Int) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        opts.forEach { FilterChip(sel == it, { onPick(it) }, { Text(label(it)) }) }
    }

@Composable
private fun ThemeSwatch(p: Palette, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(width = 68.dp, height = 50.dp).clip(RoundedCornerShape(10.dp)).background(p.background)
            .border(if (selected) 2.dp else 1.dp, if (selected) BarsilColors.Cyan else BarsilColors.Line, RoundedCornerShape(10.dp))
            .padding(6.dp)) {
            Box(Modifier.size(10.dp).align(Alignment.TopStart).clip(CircleShape).background(p.cyan))
            Box(Modifier.fillMaxWidth().height(14.dp).align(Alignment.BottomCenter).clip(RoundedCornerShape(7.dp)).background(p.panel))
        }
        Text(p.label, fontSize = 11.sp, color = if (selected) BarsilColors.Cyan else BarsilColors.Muted)
    }
}
