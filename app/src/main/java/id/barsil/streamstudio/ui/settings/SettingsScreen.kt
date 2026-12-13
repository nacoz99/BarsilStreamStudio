package id.barsil.streamstudio.ui.settings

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
        ScreenHeader("Settings", "Pengaturan siaran")

        // ---- mode siaran: paling atas ----
        val modePrefs = remember { ctx.getSharedPreferences("studio_mode", android.content.Context.MODE_PRIVATE) }
        var withKey by remember { mutableStateOf(!freeModeAllowed(ctx) || modePrefs.getBoolean("withKey", true)) }
        val overlayOn by id.barsil.streamstudio.service.OverlayModeService.running.collectAsState()
        ModeSelector(withKey, enabled = !overlayOn && !streaming) {
            withKey = it; modePrefs.edit().putBoolean("withKey", it).apply()
        }
        if (overlayOn || streaming) Text(if (streaming) "Hentikan siaran untuk ganti mode." else "Matikan overlay untuk ganti mode.",
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        if (withKey) DockPanel("Server siaran") {
            OutlinedTextField(s.rtmpUrl, { s = s.copy(rtmpUrl = it) }, Modifier.fillMaxWidth(),
                label = { Text("RTMP Server URL") }, singleLine = true)
            OutlinedTextField(s.streamKey, { s = s.copy(streamKey = it) }, Modifier.fillMaxWidth(),
                label = { Text("Stream Key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation())
            Button({ info = vm.save(s) ?: "Tersimpan." }, Modifier.fillMaxWidth()) { Text("Simpan server") }
            info?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text("Mulai siaran lewat tombol START STREAM di Studio.", color = BarsilColors.Muted,
                style = MaterialTheme.typography.bodySmall)
        } else id.barsil.streamstudio.ui.studio.OverlayModeCard(streaming)

        DockPanel("Tema warna") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BarsilColors.palettes.forEach { pal ->
                    ThemeSwatch(pal, BarsilColors.current.id == pal.id) { BarsilColors.select(ctx, pal) }
                }
            }
        }

        DockPanel("Video & audio") {
            var askUltra by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({
                    s = s.copy(height = 720, fps = 30, videoKbps = 3500)
                    info = "Mode adem dipilih (720p, 30 FPS, 3500 kbps). Tekan tombol simpan agar berlaku."
                }, Modifier.weight(1f).height(64.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Mode adem\n(anti panas)", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                Button({ askUltra = true }, Modifier.weight(1f).height(64.dp), contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BarsilColors.Live, contentColor = androidx.compose.ui.graphics.Color.White)) {
                    Text("Ultra Full HD\n60 FPS", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            if (askUltra) AlertDialog(
                onDismissRequest = { askUltra = false },
                title = { Text("Wajib pakai cooler HP") },
                text = { Text("Mode ini sangat berat: 1080p, 60 FPS, 9000 kbps.\n\n" +
                    "Tanpa cooler, HP cepat panas dan siaran bisa patah-patah (frame drop) atau berhenti.\n\n" +
                    "Pastikan juga kecepatan upload internet stabil di atas 13 Mbps.") },
                confirmButton = { TextButton({
                    askUltra = false
                    // Ukuran canvas khusus dikosongkan supaya hasilnya pasti Full HD.
                    s = s.copy(height = 1080, fps = 60, videoKbps = 9000, canvasWidth = 0, canvasHeight = 0)
                    info = vm.save(s) ?: "Tersimpan."
                }) { Text("Saya pakai cooler, aktifkan") } },
                dismissButton = { TextButton({ askUltra = false }) { Text("Batal") } })
            Label("Resolusi")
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
            Label("Preset bitrate video")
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
                    { Text("Disarankan ${suggested / 1000f} Mbps") })
                FilterChip(s.videoKbps == 6000, { s = s.copy(videoKbps = 6000) }, { Text("6 Mbps") })
                FilterChip(s.videoKbps == 8000, { s = s.copy(videoKbps = 8000) }, { Text("8 Mbps") })
            }
            Text("Bitrate lebih tinggi membantu menjaga detail saat scene ramai, tetapi membutuhkan upload yang lebih kuat. Mulai dari preset disarankan; jangan melebihi sekitar 70% kecepatan upload stabil.",
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        }

        DockPanel("Kanvas & kamera") {
            Label("Kanvas siaran")
            val shortSide = if (s.canvasWidth > 0) minOf(s.canvasWidth, s.canvasHeight) else s.height
            val longSide = (shortSide * 16 / 9) and 1.inv()
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                FilterChip(!s.portrait, { scope.launch { SettingsRepository(ctx).setOrientation(false) } },
                    { Text("16:9 Lanskap") }, Modifier.weight(1f), enabled = !streaming)
                FilterChip(s.portrait, { scope.launch { SettingsRepository(ctx).setOrientation(true) } },
                    { Text("9:16 Potret") }, Modifier.weight(1f), enabled = !streaming)
            }
            Text("Ukuran siaran: " + (if (s.portrait) "${shortSide}×$longSide" else "${longSide}×$shortSide") +
                    ". Pilihan ini hanya mengubah kanvas siaran; layar HP tidak ikut berputar. Resolusi diatur di pilihan Resolusi di atas." +
                    (if (streaming) " Hentikan siaran untuk mengganti kanvas." else ""),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            SwitchRow("Putar gambar 180° (kamera)", s.rotate180, { s = s.copy(rotate180 = it) })
            SwitchRow("Cermin kiri-kanan (kamera)", s.mirror, { s = s.copy(mirror = it) })
        }

        Button({ info = vm.save(s) ?: "Tersimpan." }, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(10.dp)) { Text("SIMPAN") }
        info?.let { Text(it, color = if (it == "Tersimpan.") BarsilColors.Cyan else BarsilColors.Live) }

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
