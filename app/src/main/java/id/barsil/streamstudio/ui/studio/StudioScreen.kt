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
import id.barsil.streamstudio.ui.song.SongStudioCard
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
fun StudioScreen(onOpenSong: () -> Unit = {}) {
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
        ContextCompat.startForegroundService(ctx, StreamService.startIntent(ctx, code, data, camera = wantCamera, record = wantRecord && id.barsil.streamstudio.data.ProLock.active()))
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
                        localError = tr("Scene aktif belum punya sumber video. Tambahkan Screen, Kamera, Webcam USB, atau Video di Scenes → Sources.", "The active scene has no video source. Add Screen, Camera, USB Webcam, or Video in Scenes → Sources.")
                    else -> {
                        wantScreen = main?.type == SourceType.SCREEN
                        wantCamera = (main != null && !wantScreen) || usb != null
                        val audioSettings = audioRepo.settings.first()
                        val hasAlert = sceneState.scenes.any { scene ->
                            scene.sources.any { (it.type == SourceType.BROWSER || it.type == SourceType.VIDEO) && it.visible && !it.muted }
                        }
                        val hasPads = SoundboardRepository(appContext).load().isNotEmpty()
                        wantPlayback = Build.VERSION.SDK_INT >= 29 && (audioSettings.internalOn || (audioSettings.alertOn && (hasAlert || hasPads || SongRequest.settings.value.enabled)))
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

    // "Go Live" dari tab Settings: pindah ke Studio, lalu menjalankan alur START yang sama (izin, rekam layar, dst.).
    val busyNow = rememberUpdatedState(busy)
    LaunchedEffect(Unit) {
        LiveLauncher.request.collect { want ->
            if (want) { LiveLauncher.request.value = false; if (!busyNow.value) startClicked() }
        }
    }

    // Objek State dipegang apa adanya; nilainya baru dibaca di dalam meter, supaya layar ini tidak digambar ulang tiap level berubah.
    val levelMicS = AudioLevels.mic.collectAsState()
    val levelIntS = AudioLevels.internal.collectAsState()
    val levelAlertS = AudioLevels.alert.collectAsState()

    // Dua mode dipisah supaya pengguna tidak salah tekan.
    val modePrefs = remember { ctx.getSharedPreferences("studio_mode", android.content.Context.MODE_PRIVATE) }
    val withKey = !id.barsil.streamstudio.ui.settings.freeModeAllowed(ctx) || modePrefs.getBoolean("withKey", true)

    // ---- meter sebelum live. Di mode tanpa stream key mic tidak disentuh, karena dipakai TikTok. ----
    val overlayOn by OverlayModeService.running.collectAsState()
    val preLevelS = rememberMicLevel(audio, !busy && withKey && !overlayOn && StudioPart.AUDIO !in layout.hidden)
    val monitoring by AudioLevels.monitoring.collectAsState()
    // Meter Suara HP bergerak sendiri sebelum siaran, tanpa harus menekan PANTAU.
    val ambientS = rememberAmbientLevel(audio != null && !busy && !monitoring && StudioPart.AUDIO !in layout.hidden)
    val monitorCapture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (Build.VERSION.SDK_INT >= 29 && r.resultCode == Activity.RESULT_OK && d != null) MonitorService.start(ctx, r.resultCode, d)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader("Studio") {
            IconButton({ editLayout = true }) { Icon(Icons.Default.Tune, tr("Atur tampilan", "Customize layout"), tint = BarsilColors.Muted) }
            StatusPill(when { live && state.recordOnly -> "REC"; live -> "LIVE"; busy -> tr("MENGHUBUNGKAN", "CONNECTING"); else -> "OFFLINE" },
                when { live -> BarsilColors.Live; busy -> BarsilColors.Accent; else -> BarsilColors.Muted })
        }
        if (withKey) {
            // Pusat kendali: status siaran, tombol utama, lalu tiga alat cepat dengan ukuran yang sama.
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(BarsilColors.Panel).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniStat("Bitrate", state.bitrateKbps?.let { "$it kbps" } ?: "—", Modifier.weight(1f))
                    DurationStat(state.startedAtMs, Modifier.weight(1f))
                }
                SettingsSummary()
                Button({ if (busy) StreamService.stop(ctx) else startClicked() }, Modifier.fillMaxWidth().height(if (busy) 60.dp else 120.dp)
                    .clip(RoundedCornerShape(20.dp)).background(androidx.compose.ui.graphics.Brush.linearGradient(
                        if (busy) listOf(BarsilColors.Live, BarsilColors.Live)
                        else listOf(Color(0xFFB4F25A), Color(0xFF2EE6B0)))),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent,
                        contentColor = if (busy) Color.White else Color(0xFF07140D))) {
                    Icon(if (busy) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (busy) { if (state.recordOnly) tr("STOP REKAM", "STOP RECORDING") else "STOP STREAM" } else "START STREAM",
                        fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Rekam ke HP memakai scene, overlay, webcam, dan audio yang sama persis, tanpa RTMP.
                    ToolTile(Icons.Default.FiberManualRecord, tr("Rekam", "Record"), false, !busy, Modifier.weight(1f),
                        iconTint = BarsilColors.Live, locked = !id.barsil.streamstudio.ui.rememberPro()) { startClicked(record = true) }
                    ToolTile(Icons.Default.LibraryMusic, "Soundboard", soundOpen, true, Modifier.weight(1f), locked = !id.barsil.streamstudio.ui.rememberPro()) { soundOpen = !soundOpen }
                    ToolTile(Icons.Default.Forum, "Chat", dockOpen, true, Modifier.weight(1f)) { dockOpen = !dockOpen }
                }
            }
            (localError ?: state.message)?.let { note ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(BarsilColors.PanelHigh).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Bolt, null, tint = BarsilColors.Accent, modifier = Modifier.size(20.dp))
                    Text(note, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (soundOpen) id.barsil.streamstudio.ui.settings.ProGate("Soundboard") { SoundboardPanel(onClose = { soundOpen = false }) }
            if (dockOpen) StudioDock(onClose = { dockOpen = false })
            RecordingCard(busy)
        } else OverlayModeCard(busy)

        layout.order.filter { it !in layout.hidden && (withKey || it == StudioPart.SCENE) }.forEach { part ->
            key(part) {
                when (part) {
                    StudioPart.SESSION, StudioPart.WIDGETS -> Unit   // ada di bagian "Lainnya"
                    StudioPart.SCENE -> {
                    scenes?.let { s ->
                        DockPanel("Scenes") {
                            ChipRow { s.scenes.forEach { sc ->
                                FilterChip(sc.id == s.activeId, { scope.launch { sceneRepo.setActive(sc.id) } }, { Text(sc.name) })
                            } }
                            if (StudioPart.TRANSITION !in layout.hidden) {
                                HintText(tr("Transisi saat pindah scene", "Transition between scenes"))
                                ChipRow { TransitionType.values().forEach { t ->
                                    FilterChip(t == s.transition, { scope.launch { sceneRepo.setTransition(t) } }, { Text(t.label) })
                                } }
                            }
                        }
                    }
                    }
                    StudioPart.TRANSITION -> Unit   // sudah di dalam kartu Scenes
                    StudioPart.AUDIO -> {
                    audio?.let { a ->
                        // Saklar cepat saat live. Suara HP/alert hanya bisa diubah bila siaran ini menangkapnya.
                        val canPlayback = !busy || playback
                        DockPanel("Audio Mixer") {
                            MixerRow(Icons.Default.Mic, Color(0xFF3B82F6), "Mic", !a.micMuted, true,
                                { if (busy) levelMicS.value else (preLevelS.value * a.micVolume).coerceIn(0f, 1f) }) {
                                scope.launch { audioRepo.save(a.copy(micMuted = !it)) } }
                            MixerRow(Icons.Default.PhoneAndroid, Color(0xFF10B981), tr("Suara HP", "Phone audio"), a.internalOn, canPlayback,
                                { if (busy || monitoring) levelIntS.value else (ambientS.value * a.internalVolume).coerceIn(0f, 1f) }) {
                                scope.launch { audioRepo.save(a.copy(internalOn = it)) } }
                            MixerRow(Icons.Default.NotificationsActive, Color(0xFFEF4444), tr("Alert & Soundboard", "Alerts & Soundboard"), a.alertOn, canPlayback, { levelAlertS.value }) {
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
                            val blocked = rememberMusicBlocked({ levelIntS.value }, { levelAlertS.value }, a.internalOn && (monitoring || (busy && playback)))
                            if (blocked) Text(tr("Musik terdeteksi diputar, tetapi suaranya tidak terbaca. Sebagian aplikasi pemutar melarang suaranya direkam aplikasi lain, jadi tidak ikut tersiar. Coba pemutar lain atau file musik dari memori HP.", "Music is playing, but its sound cannot be read. Some player apps forbid other apps from recording their audio, so it will not be streamed. Try another player or a music file from the phone storage."),
                                color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    }
                }
            }
        }
        SongStudioCard(onOpenSong)

        // Bagian yang jarang dipakai dikumpulkan, supaya layar utama tidak panjang.
        var moreOpen by rememberSaveable { mutableStateOf(false) }
        MoreSectionHeader(moreOpen, tr("Sesi terakhir, status widget, panel melayang, tips", "Last session, widget status, floating panel, tips")) { moreOpen = !moreOpen }
        if (moreOpen) {
            if (withKey && StudioPart.SESSION !in layout.hidden) SessionPanel()
            if (withKey && StudioPart.WIDGETS !in layout.hidden) {
                val widgets by WidgetStatus.state.collectAsState()
                widgets.forEach { (name, info) -> Stat("Widget: $name", info, Modifier.fillMaxWidth()) }
            }
            if (withKey) FloatingPanelSwitch()
            StudioTips()
        }
    }
    if (editLayout) LayoutDialog(layout, { layout = it; it.save(ctx) }) { editLayout = false }
}

@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

/** Satu jalur mixer: ikon, nama, saklar, dan meter level seperti di OBS. */
@Composable
private fun MixerRow(icon: ImageVector, color: Color, title: String, on: Boolean, enabled: Boolean, level: () -> Float, onChange: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(icon, color)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(if (on) tr("Aktif", "On") else tr("Mati", "Off"), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
            }
            Switch(on, onChange, enabled = enabled)
        }
        Meter { if (on) level() else 0f }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) =
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(label, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }

/** Durasi siaran: hanya teks ini yang diperbarui tiap detik. */
@Composable
private fun DurationStat(startedAtMs: Long?, modifier: Modifier) {
    val now by rememberNowMs(startedAtMs != null)
    val d = startedAtMs?.let { ((now - it) / 1000).coerceAtLeast(0) }
    MiniStat(tr("Durasi", "Duration"), d?.let { "%02d:%02d:%02d".format(it / 3600, it % 3600 / 60, it % 60) } ?: "00:00:00", modifier)
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier) =
    Row(modifier.clip(RoundedCornerShape(12.dp)).background(BarsilColors.PanelHigh).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }

/** Tombol alat cepat: ikon di atas, nama di bawah. Menyala (warna aksen) saat panelnya terbuka. */
@Composable
private fun ToolTile(icon: ImageVector, label: String, selected: Boolean, enabled: Boolean, modifier: Modifier,
                     iconTint: Color? = null, locked: Boolean = false, onClick: () -> Unit) {
    val tint = if (selected) BarsilColors.Accent else (iconTint ?: BarsilColors.Muted)
    val lockCtx = androidx.compose.ui.platform.LocalContext.current
    Column(modifier.height(56.dp).clip(RoundedCornerShape(14.dp))
        .background(if (locked) BarsilColors.Panel else if (selected) BarsilColors.Accent.copy(alpha = 0.16f) else BarsilColors.PanelHigh)
        .clickable(enabled = enabled, onClick = if (locked) ({ id.barsil.streamstudio.data.ProLock.toast(lockCtx) }) else onClick),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.layout.Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            Icon(icon, label, Modifier.size(22.dp), tint = if (enabled && !locked) tint else tint.copy(alpha = 0.35f))
            if (locked) Icon(Icons.Default.Lock, null, Modifier.align(Alignment.TopEnd).size(13.dp), tint = BarsilColors.Muted)
        }
        Text(label, fontSize = 11.sp, maxLines = 1, softWrap = false,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = (if (selected) BarsilColors.Ink else MaterialTheme.colorScheme.onSurface).copy(alpha = if (enabled && !locked) 1f else 0.4f))
    }
}
