package id.barsil.streamstudio.ui.studio

import android.Manifest
import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.service.*
import id.barsil.streamstudio.ui.preview.CanvasPicker
import id.barsil.streamstudio.ui.preview.CanvasPreview
import id.barsil.streamstudio.ui.preview.OrientationLock
import id.barsil.streamstudio.ui.audio.Meter
import id.barsil.streamstudio.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun StudioScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sceneRepo = remember { SceneRepository(ctx.applicationContext) }
    val scenes by sceneRepo.state.collectAsStateWithLifecycle(initialValue = null)
    val state by StreamStateHolder.state.collectAsState()
    val cfg by remember { SettingsRepository(ctx.applicationContext).settings }.collectAsStateWithLifecycle(initialValue = null)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var layout by remember { mutableStateOf(StudioLayout.load(ctx)) }
    var editLayout by remember { mutableStateOf(false) }
    var canvasEditMode by remember { mutableStateOf(false) }
    var selectedCanvasSource by remember { mutableStateOf<String?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }
    var wantScreen by remember { mutableStateOf(true) }
    var wantCamera by remember { mutableStateOf(false) }
    var wantPlayback by remember { mutableStateOf(false) }
    val audioRepo = remember { AudioRepository(ctx.applicationContext) }
    val audio by audioRepo.settings.collectAsStateWithLifecycle(initialValue = null)
    val playback by AudioLevels.playback.collectAsState()
    var replay by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    fun start(code: Int, data: android.content.Intent?) {
        StreamStateHolder.update(StreamState(StreamStatus.CONNECTING, message = "Menghubungkan…"))
        ContextCompat.startForegroundService(ctx, StreamService.startIntent(ctx, code, data, camera = wantCamera))
    }
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        when {
            r.resultCode == Activity.RESULT_OK && d != null -> start(r.resultCode, d)
            wantScreen -> localError = "Izin rekam layar dibatalkan."
            else -> start(0, null)   // scene kamera tetap bisa live, hanya tanpa suara HP/alert
        }
    }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        when {
            res[Manifest.permission.RECORD_AUDIO] != true -> localError = "Izin mikrofon diperlukan untuk siaran."
            wantCamera && res[Manifest.permission.CAMERA] != true -> localError = "Izin kamera diperlukan untuk scene ini."
            wantScreen || wantPlayback ->
                capture.launch((ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).createScreenCaptureIntent())
            else -> start(0, null)
        }
    }

    val busy = state.status != StreamStatus.OFFLINE && state.status != StreamStatus.ERROR
    val live = state.status == StreamStatus.LIVE
    val dur = state.startedAtMs?.let { ((now - it) / 1000).coerceAtLeast(0) }
    val active = scenes?.let { s -> s.scenes.first { it.id == s.activeId } }

    fun startClicked() {
        localError = null
        scope.launch {
            val s = SettingsRepository(ctx).settings.first()
            val ss = sceneRepo.state.first()
            val sc = ss.scenes.first { it.id == ss.activeId }
            val main = sc.mainSource()
            val usb = sc.usbSource()
            when {
                s.rtmpUrl.isBlank() || s.streamKey.isBlank() ->
                    localError = "Isi URL server dan Stream Key di tab Settings dulu."
                main == null && usb == null ->
                    localError = "Scene aktif belum punya sumber video. Tambahkan Screen, Kamera, atau Webcam USB di tab Sources."
                else -> {
                    wantScreen = main?.type == SourceType.SCREEN
                    wantCamera = (main != null && !wantScreen) || usb != null
                    val au = audioRepo.settings.first()
                    val hasAlert = ss.scenes.any { sc ->
                        sc.sources.any { it.type == SourceType.BROWSER && it.visible && !it.muted } }
                    val hasPads = SoundboardRepository(ctx.applicationContext).load().isNotEmpty()
                    wantPlayback = Build.VERSION.SDK_INT >= 29 && (au.internalOn || (au.alertOn && (hasAlert || hasPads)))
                    val p = mutableListOf(Manifest.permission.RECORD_AUDIO)
                    if (wantCamera) p += Manifest.permission.CAMERA
                    if (Build.VERSION.SDK_INT >= 33) p += Manifest.permission.POST_NOTIFICATIONS
                    perms.launch(p.toTypedArray())
                }
            }
        }
    }

    val levelMic by AudioLevels.mic.collectAsState()
    val levelInt by AudioLevels.internal.collectAsState()
    val levelAlert by AudioLevels.alert.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Studio") {
            IconButton({ editLayout = true }) { Icon(Icons.Default.Tune, "Atur tampilan", tint = BarsilColors.Muted) }
            StatusPill(when { live -> "LIVE"; busy -> "MENGHUBUNGKAN"; else -> "OFFLINE" },
                when { live -> BarsilColors.Live; busy -> BarsilColors.Accent; else -> BarsilColors.Muted })
        }
        val camera = active?.mainSource()?.type.let { it == SourceType.CAMERA_FRONT || it == SourceType.CAMERA_BACK }
        OrientationLock(camera, cfg?.portrait)
        // Pilihan arah siaran. Tidak bisa diganti saat live.
        CanvasPicker(cfg?.portrait, enabled = !busy) { portrait ->
            scope.launch {
                val repo = SettingsRepository(ctx)
                repo.save(repo.settings.first().copy(portrait = portrait))
            }
        }
        // Editor canvas visual: atur source langsung dengan sentuhan di preview.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { canvasEditMode = !canvasEditMode; selectedCanvasSource = null }, enabled = !busy,
                modifier = Modifier.weight(1f)) {
                Icon(if (canvasEditMode) Icons.Default.Check else Icons.Default.CropFree, null)
                Spacer(Modifier.width(6.dp)); Text(if (canvasEditMode) "Selesai edit" else "Edit Canvas")
            }
            if (canvasEditMode) {
                OutlinedButton(onClick = {
                    val sc = active; val id = selectedCanvasSource
                    if (sc != null && id != null) sc.sources.firstOrNull { it.id == id }?.let { src ->
                        scope.launch { sceneRepo.updateSource(sc.id, src.copy(x = 0.1f, y = 0.1f, w = 0.8f, h = 0.8f)) }
                    }
                }) { Text("Fit") }
                OutlinedButton(onClick = {
                    val sc = active; val id = selectedCanvasSource
                    if (sc != null && id != null) sc.sources.firstOrNull { it.id == id }?.let { src ->
                        scope.launch { sceneRepo.updateSource(sc.id, src.copy(x = 0f, y = 0f, w = 1f, h = 1f)) }
                    }
                }) { Text("Fill") }
            }
        }
        active?.let { scene ->
            Box(Modifier.fillMaxWidth(), Alignment.Center) { Box(Modifier.widthIn(max = layout.size.width.dp)) {
                CanvasPreview(scene, portrait = cfg?.portrait == true, busy = busy,
                    interactive = canvasEditMode, selectedId = selectedCanvasSource,
                    onSelect = { selectedCanvasSource = it },
                    onUpdate = { src -> scope.launch { sceneRepo.updateSource(scene.id, src) } },
                    transition = scenes?.transition ?: TransitionType.CUT, transitionMs = scenes?.transitionMs ?: 400,
                    replay = replay, portraitHeight = layout.size.height.dp)
            } }
            if (canvasEditMode) Text("Pilih layer pada canvas, geser untuk memindahkan, tarik kotak pojok untuk mengubah ukuran.",
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        }

        Button({ if (busy) StreamService.stop(ctx) else startClicked() }, Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(10.dp),
            colors = if (busy) ButtonDefaults.buttonColors(containerColor = BarsilColors.Live, contentColor = Color.White)
                     else ButtonDefaults.buttonColors()) {
            Icon(if (busy) Icons.Default.Stop else Icons.Default.PlayArrow, null)
            Spacer(Modifier.width(8.dp))
            Text(if (busy) "STOP STREAM" else "START STREAM", fontWeight = FontWeight.Bold)
        }

        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF15204A)).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Default.Bolt, null, tint = BarsilColors.Accent, modifier = Modifier.size(20.dp))
            Text(localError ?: state.message ?: if (busy) state.status.name else "Siap untuk siaran.",
                style = MaterialTheme.typography.bodyMedium)
        }
        layout.order.filter { it !in layout.hidden }.forEach { part ->
            key(part) {
                when (part) {
                    StudioPart.STATS -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stat("Bitrate", state.bitrateKbps?.let { "$it kbps" } ?: "—", Modifier.weight(1f))
                        Stat("Durasi", dur?.let { "%02d:%02d:%02d".format(it / 3600, it % 3600 / 60, it % 60) } ?: "00:00:00", Modifier.weight(1f))
                    }
                    }
                    StudioPart.WIDGETS -> {
                    val widgets by WidgetStatus.state.collectAsState()
                    widgets.forEach { (name, info) -> Stat("Widget: $name", info, Modifier.fillMaxWidth()) }
                    }
                    StudioPart.SCENE -> {
                    scenes?.let { s ->
                        DockPanel("Scenes") {
                            ChipRow { s.scenes.forEach { sc ->
                                FilterChip(sc.id == s.activeId, { scope.launch { sceneRepo.setActive(sc.id) } }, { Text(sc.name) })
                            } }
                        }
                    }
                    }
                    StudioPart.TRANSITION -> {
                    scenes?.let { s ->
                        DockPanel("Transisi") {
                            ChipRow { TransitionType.values().forEach { t ->
                                FilterChip(t == s.transition, {
                                    if (t == s.transition) replay++   // ketuk lagi untuk memutar ulang di pratinjau
                                    else scope.launch { sceneRepo.setTransition(t) }
                                }, { Text(t.label) })
                            } }
                        }
                    }
                    }
                    StudioPart.SOUNDBOARD -> SoundboardPanel()
                    StudioPart.AUDIO -> {
                    audio?.let { a ->
                        // Saklar cepat saat live. Suara HP/alert hanya bisa diubah bila siaran ini menangkapnya.
                        val canPlayback = !busy || playback
                        DockPanel("Audio Mixer") {
                            MixerRow(Icons.Default.Mic, Color(0xFF3B82F6), "Mic", !a.micMuted, true, levelMic) {
                                scope.launch { audioRepo.save(a.copy(micMuted = !it)) } }
                            MixerRow(Icons.Default.PhoneAndroid, Color(0xFF10B981), "Suara HP", a.internalOn, canPlayback, levelInt) {
                                scope.launch { audioRepo.save(a.copy(internalOn = it)) } }
                            MixerRow(Icons.Default.NotificationsActive, Color(0xFFEF4444), "Alert & Soundboard", a.alertOn, canPlayback, levelAlert) {
                                scope.launch { audioRepo.save(a.copy(alertOn = it)) } }
                        }
                    }
                    }
                }
            }
        }
    }
    if (editLayout) LayoutDialog(layout, { layout = it; it.save(ctx) }) { editLayout = false }
}

@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

/** Satu jalur mixer: ikon, nama, saklar, dan meter level seperti di OBS. */
@Composable
private fun MixerRow(icon: ImageVector, color: Color, title: String, on: Boolean, enabled: Boolean, level: Float, onChange: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(icon, color)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(if (on) "Aktif" else "Mati", color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
            }
            Switch(on, onChange, enabled = enabled)
        }
        Meter(if (on) level else 0f)
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) =
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(label, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
