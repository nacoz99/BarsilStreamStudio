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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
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
import id.barsil.streamstudio.data.LiveDestinations
import id.barsil.streamstudio.service.StreamService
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
fun SettingsScreen(updater: UpdateViewModel, onGoLive: () -> Unit = {}, vm: SettingsViewModel = viewModel()) {
    val saved by vm.saved.collectAsStateWithLifecycle()
    val loaded = saved ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    // Tidak di-reset tiap data tersimpan berubah, supaya ketikan yang belum disimpan tidak hilang saat preset kanvas dipilih.
    var s by remember { mutableStateOf(loaded) }
    LaunchedEffect(loaded.portrait, loaded.canvasWidth, loaded.canvasHeight, loaded.rtmpUrl, loaded.streamKey) {
        s = s.copy(portrait = loaded.portrait, canvasWidth = loaded.canvasWidth, canvasHeight = loaded.canvasHeight,
            rtmpUrl = loaded.rtmpUrl, streamKey = loaded.streamKey)
    }
    var info by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current.applicationContext
    LaunchedEffect(loaded.rtmpUrl, loaded.streamKey) { LiveDestinations.load(ctx, loaded.rtmpUrl, loaded.streamKey) }
    val scope = rememberCoroutineScope()
    val streamState by StreamStateHolder.state.collectAsState()
    val streaming = streamState.status != StreamStatus.OFFLINE && streamState.status != StreamStatus.ERROR

    val modePrefs = remember { ctx.getSharedPreferences("studio_mode", android.content.Context.MODE_PRIVATE) }
    var withKey by remember { mutableStateOf(!freeModeAllowed(ctx) || modePrefs.getBoolean("withKey", true)) }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current + (if (withKey) 130.dp else 0.dp)),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LiveSetupHeader(run {
            val short = if (s.canvasWidth > 0) minOf(s.canvasWidth, s.canvasHeight) else s.height
            "${short}p · ${s.fps} FPS"
        })

        // ---- mode siaran: paling atas ----
        val overlayOn by id.barsil.streamstudio.service.OverlayModeService.running.collectAsState()
        ModeSelector(withKey, enabled = !overlayOn && !streaming) {
            withKey = it; modePrefs.edit().putBoolean("withKey", it).apply()
        }
        if (overlayOn || streaming) Text(if (streaming) tr("Hentikan siaran untuk ganti mode.", "Stop the stream to change mode.") else tr("Matikan overlay untuk ganti mode.", "Turn off the overlay to change mode."),
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        fun autoBitrate() {
            val n = maxOf(1, LiveDestinations.list.value.count { it.selected && it.ready })
            val short = if (s.canvasWidth > 0) minOf(s.canvasWidth, s.canvasHeight) else s.height
            val wanted = when {
                short >= 1080 -> if (s.fps >= 60) 9000 else 6000
                short >= 720 -> if (s.fps >= 60) 6000 else 4500
                else -> 2500
            }
            val cap = (AUTO_BUDGET_KBPS / n / 1.3f - s.audioKbps).toInt()
            val pick = BITRATES.lastOrNull { it.kbps <= minOf(cap, wanted) }?.kbps ?: BITRATES.first().kbps
            s = s.copy(videoKbps = pick)
            info = vm.save(s) ?: tr("Tersimpan.", "Saved.")
            android.widget.Toast.makeText(ctx, tr("Bitrate video diatur ke $pick kbps untuk $n tujuan.", "Video bitrate set to $pick kbps for $n destinations."),
                android.widget.Toast.LENGTH_LONG).show()
        }
        if (withKey) DestinationsSection(streaming, perDestMbps = (s.videoKbps + s.audioKbps) * 1.3f / 1000f,
            onChanged = { scope.launch { LiveDestinations.syncPrimary(ctx) } }, onAuto = { autoBitrate() })
        else id.barsil.streamstudio.ui.studio.OverlayModeCard(streaming)

        DockPanel(tr("Video & audio", "Video & audio")) {
            var askUltra by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PresetCard(tr("Mode adem", "Cool mode"), "720p · 30 FPS · " + tr("anti panas", "anti heat"), false, Modifier.weight(1f)) {
                    s = s.copy(height = 720, fps = 30, videoKbps = 3500)
                    info = tr("Mode adem dipilih (720p, 30 FPS, 3500 kbps). Tekan tombol simpan agar berlaku.", "Cool mode selected (720p, 30 FPS, 3500 kbps). Tap save to apply.")
                }
                PresetCard("Ultra Full HD", "1080p · 60 FPS · " + tr("pakai cooler", "use a cooler"), true, Modifier.weight(1f)) { askUltra = true }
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
            // ---- gaya OBS: Base (Canvas) -> Output (Scaled) -> FPS -> bitrate ----
            val shortSide = if (s.canvasWidth > 0) minOf(s.canvasWidth, s.canvasHeight) else s.height
            Label(tr("Kanvas dasar (Base)", "Base (Canvas)"))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                OrientationCard(false, !s.portrait, tr("Lanskap", "Landscape"), "16:9 · " + sizeText(false, shortSide),
                    Modifier.weight(1f), !streaming) {
                    s = s.copy(portrait = false, canvasWidth = 0, canvasHeight = 0)
                    scope.launch { SettingsRepository(ctx).setOrientation(false) }
                }
                OrientationCard(true, s.portrait, tr("Potret", "Portrait"), "9:16 · " + sizeText(true, shortSide),
                    Modifier.weight(1f), !streaming) {
                    s = s.copy(portrait = true, canvasWidth = 0, canvasHeight = 0)
                    scope.launch { SettingsRepository(ctx).setOrientation(true) }
                }
            }
            if (streaming) Text(tr("Hentikan siaran untuk mengganti kanvas.", "Stop the stream to change the canvas."),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)

            Label(tr("Resolusi output (Scaled)", "Output (Scaled) Resolution"))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DropdownField(sizeText(s.portrait, shortSide) + "  (${shortSide}p)", Modifier.weight(1f),
                    leading = { OrientationGlyph(s.portrait, BarsilColors.Cyan) }) { close ->
                    listOf(1080, 720, 480).forEach { r ->
                        DropdownMenuItem(text = { Text(sizeText(s.portrait, r) + "  (${r}p)") },
                            leadingIcon = { OrientationGlyph(s.portrait, if (r == shortSide) BarsilColors.Cyan else BarsilColors.Muted) },
                            onClick = { s = s.copy(height = r, canvasWidth = 0, canvasHeight = 0); close() })
                    }
                }
                Text(tr("Rasio aspek ", "Aspect ratio ") + (if (s.portrait) "9:16" else "16:9"),
                    color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
            Text(tr("Pilihan kanvas dan resolusi hanya mengubah gambar siaran; layar HP tidak ikut berputar.",
                "Canvas and resolution only change the stream picture; the phone screen does not rotate."),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)

            Label(tr("FPS umum (Common FPS)", "Common FPS values"))
            Chips(listOf(24, 30, 60), s.fps, { "$it" }) { s = s.copy(fps = it) }

            HorizontalDivider(color = BarsilColors.Line)
            Label(tr("Bitrate video & audio (kbps)", "Video & audio bitrate (kbps)"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(s.videoKbps.toString(), { s = s.copy(videoKbps = it.toIntOrNull() ?: 0) },
                    Modifier.weight(1f), label = { Text("Video kbps") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(s.audioKbps.toString(), { s = s.copy(audioKbps = it.toIntOrNull() ?: 0) },
                    Modifier.weight(1f), label = { Text("Audio kbps") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            val suggested = when {
                shortSide >= 1080 && s.fps >= 60 -> 9000
                shortSide >= 1080 -> 6000
                shortSide >= 720 && s.fps >= 60 -> 6000
                shortSide >= 720 -> 4500
                s.fps >= 60 -> 2500
                else -> 1800
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(tr("◄ Terendah", "◄ Lowest"), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
                Text(tr("Tertinggi ►", "Highest ►"), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BITRATES.forEach { t ->
                    FilterChip(s.videoKbps == t.kbps, { s = s.copy(videoKbps = t.kbps) },
                        { Text((if (t.kbps == suggested) "★ " else "") + mbps(t.kbps)) })
                }
            }
            val tier = BITRATES.lastOrNull { it.kbps <= s.videoKbps } ?: BITRATES.first()
            val need = (s.videoKbps + s.audioKbps) * 1.3f / 1000f
            Text((if (BITRATES.any { it.kbps == s.videoKbps }) "" else "≈ ") + tr(tier.id, tier.en) +
                    " · ★ " + tr("= disarankan untuk ${shortSide}p ${s.fps} FPS", "= recommended for ${shortSide}p ${s.fps} FPS") +
                    "\n" + tr("Butuh upload stabil ± ", "Needs stable upload ± ") + "%.1f Mbps".format(need) +
                    tr(". Jangan melebihi sekitar 70% kecepatan upload stabil Anda.", ". Stay under about 70% of your stable upload speed."),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            Label(tr("Bitrate audio", "Audio bitrate"))
            Chips(listOf(64, 96, 128, 160, 192), s.audioKbps, { "$it kbps" }) { s = s.copy(audioKbps = it) }

            HorizontalDivider(color = BarsilColors.Line)
            SwitchRow(tr("Putar gambar 180° (kamera)", "Rotate image 180° (camera)"), s.rotate180, { s = s.copy(rotate180 = it) })
            SwitchRow(tr("Cermin kiri-kanan (kamera)", "Mirror left-right (camera)"), s.mirror, { s = s.copy(mirror = it) })
        }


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

        AccountCard()

        DockPanel(tr("Mode tampilan", "Appearance")) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to tr("Otomatis", "Automatic"), "light" to tr("Terang", "Light"), "dark" to tr("Gelap", "Dark"))
                    .forEach { (id, label) ->
                        FilterChip(BarsilColors.mode == id, { BarsilColors.select(ctx, id) }, { Text(label) })
                    }
            }
            Text(tr("Otomatis: mengikuti mode gelap atau terang di HP Anda.", "Automatic: follows your phone's dark or light mode."),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        }

        Button({ info = vm.save(s) ?: tr("Tersimpan.", "Saved.") }, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(10.dp)) { Text(tr("SIMPAN", "SAVE")) }
        info?.let { Text(it, color = if (it == tr("Tersimpan.", "Saved.")) BarsilColors.Ink else BarsilColors.Live) }

        UpdateCard(updater)
    }
    if (withKey) GoLiveBar(streaming,
        onGoLive = {
            val sel = LiveDestinations.list.value.filter { it.selected }
            when {
                sel.isEmpty() || sel.none { it.ready } -> android.widget.Toast.makeText(ctx,
                    tr("Pilih minimal satu tujuan dan isi stream key-nya.", "Pick at least one destination and enter its stream key."), android.widget.Toast.LENGTH_LONG).show()
                else -> scope.launch { LiveDestinations.syncPrimary(ctx); onGoLive() }
            }
        },
        onStop = { StreamService.stop(ctx) },
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBarInset.current))
    }
}

/** Pilihan cepat kualitas: kartu bergaris dengan judul dan keterangan; yang berat diberi garis aksen. */
@Composable
private fun PresetCard(title: String, sub: String, strong: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val line = if (strong) BarsilColors.Accent else BarsilColors.Line
    Column(modifier.clip(RoundedCornerShape(12.dp)).border(if (strong) 1.5.dp else 1.dp, line, RoundedCornerShape(12.dp))
        .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            color = if (strong) BarsilColors.Accent else MaterialTheme.colorScheme.onSurface)
        Text(sub, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable private fun Label(t: String) = Text(t, color = BarsilColors.Muted, style = MaterialTheme.typography.labelMedium)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(opts: List<Int>, sel: Int, label: (Int) -> String, onPick: (Int) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        opts.forEach { FilterChip(sel == it, { onPick(it) }, { Text(label(it)) }) }
    }

private class Tier(val kbps: Int, val id: String, val en: String)

/** Tangga bitrate video dari terendah ke tertinggi. */
private const val AUTO_BUDGET_KBPS = 8000f

private val BITRATES = listOf(
    Tier(600, "Terendah", "Lowest"), Tier(1200, "Sangat rendah", "Very low"), Tier(1800, "Rendah", "Low"),
    Tier(2500, "Cukup", "Fair"), Tier(3500, "Sedang", "Medium"), Tier(4500, "Baik", "Good"),
    Tier(6000, "Tinggi", "High"), Tier(9000, "Sangat tinggi", "Very high"), Tier(12000, "Tertinggi", "Highest")
)

private fun mbps(kbps: Int) = if (kbps % 1000 == 0) "${kbps / 1000} Mbps" else "${kbps / 1000f} Mbps"

/** Ukuran siaran (rumus sama dengan StreamService): sisi pendek = resolusi, sisi panjang 16:9 dibulatkan genap. */
private fun sizeText(portrait: Boolean, short: Int): String {
    val long = (short * 16 / 9) and 1.inv()
    return if (portrait) "${short}×$long" else "${long}×$short"
}

/** Tanda bentuk video: kotak tegak = potret, kotak lebar = lanskap. */
@Composable
private fun OrientationGlyph(portrait: Boolean, color: androidx.compose.ui.graphics.Color) {
    Box(Modifier.size(if (portrait) 14.dp else 24.dp, if (portrait) 24.dp else 14.dp)
        .border(2.dp, color, RoundedCornerShape(3.dp)))
}

@Composable
private fun OrientationCard(portrait: Boolean, selected: Boolean, name: String, sub: String,
                            modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val c = if (selected) BarsilColors.Cyan else BarsilColors.Muted
    Row(modifier.alpha(if (enabled) 1f else 0.5f).clip(RoundedCornerShape(12.dp))
        .border(if (selected) 2.dp else 1.dp, if (selected) BarsilColors.Cyan else BarsilColors.Line, RoundedCornerShape(12.dp))
        .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) { OrientationGlyph(portrait, c) }
        Column {
            Text(name, color = c, style = MaterialTheme.typography.titleSmall)
            Text(sub, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Kolom pilihan bergaya OBS: kotak bergaris dengan panah, membuka daftar. */
@Composable
private fun DropdownField(text: String, modifier: Modifier, leading: @Composable () -> Unit = {},
                          menu: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(10.dp))
            .border(1.dp, BarsilColors.Line, RoundedCornerShape(10.dp))
            .clickable { open = true }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            leading()
            Text(text, Modifier.weight(1f))
            Text("▾", color = BarsilColors.Muted)
        }
        DropdownMenu(open, { open = false }) { menu { open = false } }
    }
}
