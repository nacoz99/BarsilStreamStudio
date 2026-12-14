package id.barsil.streamstudio.ui.studio

import id.barsil.streamstudio.ui.LocalBarInset

import android.Manifest
import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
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
import androidx.compose.runtime.saveable.rememberSaveable
import id.barsil.streamstudio.ui.chat.StudioDock
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.service.*
import id.barsil.streamstudio.ui.audio.Meter
import id.barsil.streamstudio.ui.audio.rememberAmbientLevel
import id.barsil.streamstudio.ui.audio.rememberMicLevel
import id.barsil.streamstudio.ui.audio.rememberMusicBlocked
import id.barsil.streamstudio.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun StudioScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sceneRepo = remember { SceneRepository(ctx.applicationContext) }
    val scenes by AppCache.scenes.collectAsStateWithLifecycle()
    val state by StreamStateHolder.state.collectAsState()
    var layout by remember { mutableStateOf(StudioLayout.load(ctx)) }
    var editLayout by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    var wantScreen by remember { mutableStateOf(true) }
    var wantCamera by remember { mutableStateOf(false) }
    var wantPlayback by remember { mutableStateOf(false) }
    var wantRecord by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { RecordingStore.load(ctx.applicationContext) }
    val audioRepo = remember { AudioRepository(ctx.applicationContext) }
    val audio by AppCache.audio.collectAsStateWithLifecycle()
    val playback by AudioLevels.playback.collectAsState()
    var dockOpen by rememberSaveable { mutableStateOf(false) }
    var soundOpen by rememberSaveable { mutableStateOf(false) }

    fun start(code: Int, data: android.content.Intent?) {
        StreamStateHolder.update(StreamState(StreamStatus.CONNECTING,
            message = if (wantRecord) tr("Menyiapkan rekaman…", "Preparing the recording…") else tr("Menghubungkan…", "Connecting…")))
        ContextCompat.startForegroundService(ctx, StreamService.startIntent(ctx, code, data, camera = wantCamera, record = wantRecord))
    }
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        when {
            r.resultCode == Activity.RESULT_OK && d != null -> start(r.resultCode, d)
            wantScreen -> localError = tr("Izin rekam layar dibatalkan.", "Screen recording permission cancelled.")
            else -> start(0, null)   // scene kamera tetap bisa live, hanya tanpa suara HP/alert
        }
    }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        when {
            res[Manifest.permission.RECORD_AUDIO] != true -> localError = tr("Izin mikrofon diperlukan untuk siaran.", "Microphone permission is required to stream.")
            wantCamera && res[Manifest.permission.CAMERA] != true -> localError = tr("Izin kamera diperlukan untuk scene ini.", "Camera permission is required for this scene.")
            wantScreen || wantPlayback ->
                capture.launch((ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).createScreenCaptureIntent())
            else -> start(0, null)
        }
    }

    val busy = state.status != StreamStatus.OFFLINE && state.status != StreamStatus.ERROR
    val live = state.status == StreamStatus.LIVE

    fun startClicked(record: Boolean = false) {
        localError = null
        wantRecord = record
        scope.launch {
            try {
                val appContext = ctx.applicationContext
                val settings = SettingsRepository(appContext).settings.first()
                val sceneState = sceneRepo.state.first()
                val activeScene = sceneState.scenes.firstOrNull { it.id == sceneState.activeId }
                if (activeScene == null) {
                    localError = tr("Scene aktif tidak ditemukan. Pilih scene yang tersedia di tab Scenes.", "Active scene was not found. Select an available scene in the Scenes tab.")
                    return@launch
                }
                val main = activeScene.mainSource()
                val usb = activeScene.usbSource()
                when {
                    !record && (settings.rtmpUrl.isBlank() || settings.streamKey.isBlank()) ->
                        localError = tr("Isi URL server dan Stream Key di tab Settings dulu.", "Fill in the server URL and Stream Key in the Settings tab first.")
                    !activeScene.hasVideo() ->
                        localError = tr("Scene aktif belum punya sumber video. Tambahkan Screen, Kamera, Webcam USB, atau Video di tab Sources.", "The active scene has no video source. Add Screen, Camera, USB Webcam, or Video in the Sources tab.")
                    else -> {
                        wantScreen = main?.type == SourceType.SCREEN
                        wantCamera = (main != null && !wantScreen) || usb != null
                        val audioSettings = audioRepo.settings.first()
                        val hasAlert = sceneState.scenes.any { scene ->
                            scene.sources.any { (it.type == SourceType.BROWSER || it.type == SourceType.VIDEO) && it.visible && !it.muted }
                        }
                        val hasPads = SoundboardRepository(appContext).load().isNotEmpty()
                        wantPlayback = Build.VERSION.SDK_INT >= 29 && (audioSettings.internalOn || (audioSettings.alertOn && (hasAlert || hasPads)))
                        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
                        if (wantCamera) permissions += Manifest.permission.CAMERA
                        if (Build.VERSION.SDK_INT >= 33) permissions += Manifest.permission.POST_NOTIFICATIONS
                        perms.launch(permissions.toTypedArray())
                    }
                }
            } catch (e: Exception) {
                localError = tr(
                    "Gagal menyiapkan streaming: ${e.message ?: e.javaClass.simpleName}",
                    "Failed to prepare streaming: ${e.message ?: e.javaClass.simpleName}"
                )
            }
        }
    }

    val levelMic by AudioLevels.mic.collectAsState()
    val levelInt by AudioLevels.internal.collectAsState()
    val levelAlert by AudioLevels.alert.collectAsState()

    // Dua mode dipisah supaya pengguna tidak salah tekan.
    val modePrefs = remember { ctx.getSharedPreferences("studio_mode", android.content.Context.MODE_PRIVATE) }
    val withKey = !id.barsil.streamstudio.ui.settings.freeModeAllowed(ctx) || modePrefs.getBoolean("withKey", true)

    // ---- meter sebelum live. Di mode tanpa stream key mic tidak disentuh, karena dipakai TikTok. ----
    val overlayOn by OverlayModeService.running.collectAsState()
    val preLevel = rememberMicLevel(audio, !busy && withKey && !overlayOn && StudioPart.AUDIO !in layout.hidden)
    val monitoring by AudioLevels.monitoring.collectAsState()
    // Meter Suara HP bergerak sendiri sebelum siaran, tanpa harus menekan PANTAU.
    val ambient = rememberAmbientLevel(audio != null && !busy && !monitoring && StudioPart.AUDIO !in layout.hidden)
    val monitorCapture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (Build.VERSION.SDK_INT >= 29 && r.resultCode == Activity.RESULT_OK && d != null) MonitorService.start(ctx, r.resultCode, d)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Studio") {
            IconButton({ editLayout = true }) { Icon(Icons.Default.Tune, tr("Atur tampilan", "Customize layout"), tint = BarsilColors.Muted) }
            // Di mode tanpa stream key tidak ada kartu status, jadi lencananya tetap di judul.
            if (!withKey) StatusPill(when { live && state.recordOnly -> "REC"; live -> "LIVE"; busy -> tr("MENGHUBUNGKAN", "CONNECTING"); else -> "OFFLINE" },
                when { live -> BarsilColors.Live; busy -> BarsilColors.Accent; else -> BarsilColors.Muted })
        }
        if (withKey) {
            // Kartu status: lencana, durasi, penonton, lalu angka siaran.
            val cfg by AppCache.settings.collectAsStateWithLifecycle()
            val viewers by TikTokChatHub.viewers.collectAsState()
            StatusCard(when { live && state.recordOnly -> "REC"; live -> "LIVE"; busy -> tr("MENGHUBUNGKAN", "CONNECTING"); else -> "OFFLINE" },
                when { live -> BarsilColors.Live; busy -> BarsilColors.Accent; else -> BarsilColors.Muted }, state.startedAtMs, viewers)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("FPS", cfg?.fps?.toString() ?: "—", Modifier.weight(1f))
                StatTile("Bitrate", state.bitrateKbps?.let { "$it kbps" } ?: "—", Modifier.weight(1.6f))
                StatTile(tr("Kualitas", "Quality"), cfg?.let { "${it.height}p" } ?: "—", Modifier.weight(1f))
            }
            Button({ if (busy) StreamService.stop(ctx) else startClicked() }, Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = if (busy) ButtonDefaults.buttonColors(containerColor = BarsilColors.Live, contentColor = Color.White)
                         else ButtonDefaults.buttonColors()) {
                Icon(if (busy) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(if (busy) { if (state.recordOnly) tr("STOP REKAM", "STOP RECORDING") else "STOP STREAM" } else "START STREAM", fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionTile(Icons.Default.LibraryMusic, "Soundboard", soundOpen, Modifier.weight(1f)) { soundOpen = !soundOpen }
                // Rekam ke HP memakai scene, overlay, webcam, dan audio yang sama persis, tanpa RTMP.
                if (!busy) ActionTile(Icons.Default.FiberManualRecord, tr("Rekam", "Record"), false, Modifier.weight(1f), BarsilColors.Live) { startClicked(record = true) }
                ActionTile(Icons.Default.Forum, "Chat", dockOpen, Modifier.weight(1f)) { dockOpen = !dockOpen }
            }
            RecordingCard(busy)
            FloatingPanelSwitch()
            if (soundOpen) SoundboardPanel(onClose = { soundOpen = false })
            if (dockOpen) StudioDock(onClose = { dockOpen = false })
        } else OverlayModeCard(busy)

        (localError ?: state.message)?.takeIf { withKey }?.let { note ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BarsilColors.PanelHigh).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Bolt, null, tint = BarsilColors.Accent, modifier = Modifier.size(20.dp))
                Text(note, style = MaterialTheme.typography.bodyMedium)
            }
        }
        layout.order.filter { it !in layout.hidden && (withKey || it == StudioPart.SCENE) }.forEach { part ->
            key(part) {
                when (part) {
                    StudioPart.SESSION -> SessionPanel()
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
                        DockPanel(tr("Transisi", "Transition")) {
                            ChipRow { TransitionType.values().forEach { t ->
                                FilterChip(t == s.transition, {
                                    scope.launch { sceneRepo.setTransition(t) }
                                }, { Text(t.label) })
                            } }
                        }
                    }
                    }
                    StudioPart.AUDIO -> {
                    audio?.let { a ->
                        // Saklar cepat saat live. Suara HP/alert hanya bisa diubah bila siaran ini menangkapnya.
                        val canPlayback = !busy || playback
                        DockPanel("Audio Mixer") {
                            MixerRow(Icons.Default.Mic, Color(0xFF3B82F6), "Mic", !a.micMuted, true,
                                if (busy) levelMic else (preLevel * a.micVolume).coerceIn(0f, 1f)) {
                                scope.launch { audioRepo.save(a.copy(micMuted = !it)) } }
                            MixerRow(Icons.Default.PhoneAndroid, Color(0xFF10B981), tr("Suara HP", "Phone audio"), a.internalOn, canPlayback,
                                if (busy || monitoring) levelInt else (ambient * a.internalVolume).coerceIn(0f, 1f)) {
                                scope.launch { audioRepo.save(a.copy(internalOn = it)) } }
                            MixerRow(Icons.Default.NotificationsActive, Color(0xFFEF4444), tr("Alert & Soundboard", "Alerts & Soundboard"), a.alertOn, canPlayback, levelAlert) {
                                scope.launch { audioRepo.save(a.copy(alertOn = it)) } }
                            // Suara HP dan alert baru bisa dibaca setelah izin tangkap layar diberikan.
                            if (!busy && Build.VERSION.SDK_INT >= 29 &&
                                ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                                OutlinedButton({
                                    if (monitoring) MonitorService.stop(ctx) else monitorCapture.launch(
                                        ctx.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
                                }, Modifier.fillMaxWidth()) {
                                    Text(if (monitoring) tr("BERHENTI PANTAU", "STOP MONITORING")
                                        else tr("PANTAU SUARA HP & ALERT", "MONITOR PHONE & ALERT AUDIO"))
                                }
                            val blocked = rememberMusicBlocked(levelInt, levelAlert, a.internalOn && (monitoring || (busy && playback)))
                            if (blocked) Text(tr("Musik terdeteksi diputar, tetapi suaranya tidak terbaca. Sebagian aplikasi pemutar melarang suaranya direkam aplikasi lain, jadi tidak ikut tersiar. Coba pemutar lain atau file musik dari memori HP.", "Music is playing, but its sound cannot be read. Some player apps forbid other apps from recording their audio, so it will not be streamed. Try another player or a music file from the phone storage."),
                                color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    }
                }
            }
        }
        StudioTips()   // selalu paling bawah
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
                Text(if (on) tr("Aktif", "On") else tr("Mati", "Off"), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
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

/** Lencana status di kiri; durasi dan jumlah penonton di kanan. Hanya kartu ini yang diperbarui tiap detik. */
@Composable
private fun StatusCard(status: String, color: Color, startedAtMs: Long?, viewers: Int?) {
    val now by rememberNowMs(startedAtMs != null)
    val d = startedAtMs?.let { ((now - it) / 1000).coerceAtLeast(0) } ?: 0L
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().clip(shape)
        .background(Brush.verticalGradient(listOf(BarsilColors.Accent.copy(alpha = 0.35f), BarsilColors.Panel)))
        .padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill(status, color)
            Spacer(Modifier.weight(1f))
            if (viewers != null) StatusPill("%,d %s".format(viewers, tr("penonton", "viewers")), BarsilColors.Cyan)
        }
        Text("%02d:%02d:%02d".format(d / 3600, d % 3600 / 60, d % 60), Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) =
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(BarsilColors.Panel).padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }

@Composable
private fun ActionTile(icon: ImageVector, label: String, on: Boolean, modifier: Modifier, tint: Color = BarsilColors.Cyan, onClick: () -> Unit) =
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(if (on) BarsilColors.Accent else BarsilColors.Panel)
        .clickable(onClick = onClick).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = if (on) Color.White else tint)
        Text(label, color = if (on) Color.White else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
