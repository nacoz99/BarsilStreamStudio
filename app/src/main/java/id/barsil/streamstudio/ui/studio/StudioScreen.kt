package id.barsil.streamstudio.ui.studio

import android.Manifest
import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import id.barsil.streamstudio.ui.scenes.TransitionPicker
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
import id.barsil.streamstudio.ui.preview.CanvasPreview
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sceneRepo = remember { SceneRepository(ctx.applicationContext) }
    val scenes by sceneRepo.state.collectAsStateWithLifecycle(initialValue = null)
    val state by StreamStateHolder.state.collectAsState()
    val cfg by remember { SettingsRepository(ctx.applicationContext).settings }.collectAsStateWithLifecycle(initialValue = null)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("BARSIL STREAM STUDIO", style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan)
            Spacer(Modifier.weight(1f))
            Text(if (live) "● LIVE" else "○ OFFLINE", color = if (live) BarsilColors.Live else BarsilColors.Muted)
        }
        active?.let { CanvasPreview(it, portrait = cfg?.portrait == true, busy = busy,
            transition = scenes?.transition ?: TransitionType.CUT, transitionMs = scenes?.transitionMs ?: 400, replay = replay) }
        scenes?.let { s ->
            Text("Scene", color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.scenes.forEach { sc ->
                    FilterChip(sc.id == s.activeId, { scope.launch { sceneRepo.setActive(sc.id) } }, { Text(sc.name) })
                }
            }
        }
        scenes?.let { s -> TransitionPicker(s.transition) { t ->
            if (t == s.transition) replay++   // ketuk lagi untuk memutar ulang di pratinjau
            else scope.launch { sceneRepo.setTransition(t) }
        } }
        audio?.let { a ->
            // Saklar cepat saat live. Suara HP/alert hanya bisa diubah bila siaran ini menangkapnya.
            val canPlayback = !busy || playback
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!a.micMuted, { scope.launch { audioRepo.save(a.copy(micMuted = !a.micMuted)) } }, { Text("Mic") })
                FilterChip(a.internalOn, { scope.launch { audioRepo.save(a.copy(internalOn = !a.internalOn)) } },
                    { Text("Suara HP") }, enabled = canPlayback)
                FilterChip(a.alertOn, { scope.launch { audioRepo.save(a.copy(alertOn = !a.alertOn)) } },
                    { Text("Alert") }, enabled = canPlayback)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("Bitrate", state.bitrateKbps?.let { "$it kbps" } ?: "—", Modifier.weight(1f))
            Stat("Durasi", dur?.let { "%02d:%02d:%02d".format(it / 3600, it % 3600 / 60, it % 60) } ?: "00:00:00", Modifier.weight(1f))
        }
        Stat("Koneksi", localError ?: state.message ?: state.status.name, Modifier.fillMaxWidth())
        val widgets by WidgetStatus.state.collectAsState()
        widgets.forEach { (name, info) -> Stat("Widget: $name", info, Modifier.fillMaxWidth()) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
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
                            wantPlayback = Build.VERSION.SDK_INT >= 29 && (au.internalOn || (au.alertOn && hasAlert))
                            val p = mutableListOf(Manifest.permission.RECORD_AUDIO)
                            if (wantCamera) p += Manifest.permission.CAMERA
                            if (Build.VERSION.SDK_INT >= 33) p += Manifest.permission.POST_NOTIFICATIONS
                            perms.launch(p.toTypedArray())
                        }
                    }
                }
            }, Modifier.weight(1f), enabled = !busy) { Text("START STREAM") }
            OutlinedButton({ StreamService.stop(ctx) }, Modifier.weight(1f), enabled = busy) { Text("STOP STREAM") }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) =
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(12.dp)) {
        Text(label, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
