package id.barsil.streamstudio.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.view.Surface
import android.media.projection.MediaProjection
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.net.Uri
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.pedro.common.ConnectChecker
import com.pedro.encoder.input.gl.render.filters.`object`.ImageObjectFilterRender
import com.pedro.encoder.input.gl.render.filters.`object`.TextObjectFilterRender
import com.pedro.encoder.input.sources.audio.MicrophoneSource
import com.pedro.encoder.input.sources.video.Camera2Source
import com.pedro.encoder.input.sources.video.NoVideoSource
import com.pedro.encoder.input.sources.video.ScreenSource
import com.pedro.encoder.input.sources.video.VideoSource
import com.pedro.encoder.input.video.CameraHelper
import id.barsil.streamstudio.service.BarsilStream
import id.barsil.streamstudio.data.DestPhase
import id.barsil.streamstudio.data.LiveDest
import id.barsil.streamstudio.data.LiveDestinations
import id.barsil.streamstudio.data.LiveStatus
import id.barsil.streamstudio.data.ProLock
import id.barsil.streamstudio.BuildConfig
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

enum class StreamStatus { OFFLINE, CONNECTING, LIVE, RECONNECTING, ERROR }

/** Status nyata dari engine. null = belum ada pengukuran (tidak dipalsukan). */
data class StreamState(
    val status: StreamStatus = StreamStatus.OFFLINE,
    val startedAtMs: Long? = null,
    val bitrateKbps: Int? = null,
    val message: String? = null,
    /** true = hanya merekam ke HP (tanpa RTMP). */
    val recordOnly: Boolean = false
)

object StreamStateHolder {
    private val _state = MutableStateFlow(StreamState())
    val state: StateFlow<StreamState> = _state
    fun update(s: StreamState) { _state.value = s }
}

/** Foreground Service: menangkap layar/kamera + mikrofon, menempelkan overlay scene, lalu mengirim ke RTMP. */
class StreamService : Service(), ConnectChecker {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var stream: BarsilStream? = null
    /** Id tujuan utama (yang memakai klien bawaan); tujuan lain dikirim lewat startExtra. */
    private var primaryDestId: String? = null
    private var projection: MediaProjection? = null
    private var cameraSource: Camera2Source? = null
    private var lensJob: Job? = null
    private var ultraWideCameraId: String? = null
    private var mainBackCameraId: String? = null
    private var ultraWideActive = false
    /** Nilai saklar lensa ultra lebar yang terakhir diterapkan, supaya ganti lensa manual lewat tombol tidak dibatalkan. */
    private var lensApplied: Boolean? = null
    private var sceneJob: Job? = null
    private var videoBps = 0
    private var boostJob: Job? = null
    /** Jenis sumber video utama siaran ini: 0 = tidak ada (hitam, hanya layer), 1 = layar HP, 2 = kamera HP. */
    private var mainKind = 1
    // Webcam USB sebagai layer: filter GL + penghubung ke webcam.
    private var webcamFilter: WebcamFilterRender? = null
    private var cameraFilter: CameraColorFilterRender? = null
    private var cameraLut: String? = null
    private var cameraLutJob: kotlinx.coroutines.Job? = null
    private var webcamLink: UsbWebcamLink? = null
    private var webcamSurface: Surface? = null
    private var webcamAspect = 16f / 9f
    private var usbNow: Source? = null
    private var lutKey: Pair<WebcamFilterRender, String>? = null
    private var lutJob: Job? = null
    private var sizeInfo = ""
    // Layer video: pemutar (bertahan antar penerapan) dan filter GL-nya.
    private val videos = mutableMapOf<String, VideoPlayer>()
    private val videoFilters = mutableMapOf<String, VideoFilterRender>()
    private val videoSources = mutableMapOf<String, Source>()
    private var outW = 1280
    private var outH = 720
    private var outFps = 30
    private var flipX = false
    private var flipY = false
    private val overlayFilters = mutableListOf<com.pedro.encoder.input.gl.render.filters.BaseFilterRender>()
    /** Filter yang menggambar tiap sumber (kunci = id sumber), untuk digerakkan transisi Move. */
    private val layerFilters = mutableMapOf<String, com.pedro.encoder.input.gl.render.filters.`object`.BaseObjectFilterRender>()
    private var movingMain = false
    /** Widget web dipertahankan saat scene diterapkan ulang supaya halaman tidak dimuat dari awal. */
    private val widgets = mutableMapOf<String, WebWidget>()
    private val smoothWidgets = mutableMapOf<String, SmoothWidget>()
    private val micVoice = VoiceProcessor()
    private val micEffect = LevelEffect { AudioLevels.mic.value = it }.also { it.voice = micVoice }
    private val internalEffect = LevelEffect { AudioLevels.internal.value = it }
    private val alertEffect = LevelEffect { AudioLevels.alert.value = it }
    private var audioJob: Job? = null
    private var chatJob: Job? = null
    // Panel melayang dan jeda siaran.
    private var floating: FloatingPanel? = null
    private var pauseFilter: GuardedImageFilter? = null
    private var lastAudio: AudioSettings? = null
    // Rekam lokal.
    private var recordMode = false
    private var recFile: java.io.File? = null
    private var recStartMs = 0L

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() { super.onCreate(); instance = this }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { shutdown(null); return START_NOT_STICKY }
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        recordMode = intent?.getBooleanExtra(EXTRA_RECORD, false) == true
        val data = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_DATA, Intent::class.java) }
        // Scene kamera juga bisa membawa izin rekam layar (hanya untuk mengambil suara HP/alert).
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (data != null) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (intent?.getBooleanExtra(EXTRA_CAMERA, false) == true) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        ServiceCompat.startForeground(this, 1, notification(), types)
        scope.launch {
            try {
                val settings = SettingsRepository(applicationContext).settings.first()
                begin(code, data, settings)
            } catch (e: Exception) {
                android.util.Log.e("BarsilStream", "Failed to initialize streaming service", e)
                shutdown(tr(
                    "Gagal memulai siaran: ${e.message ?: e.javaClass.simpleName}",
                    "Could not start the stream: ${e.message ?: e.javaClass.simpleName}"
                ))
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun begin(code: Int, data: Intent?, s: StreamSettings) {
        CrashLog.mark(applicationContext, if (recordMode) "mulai rekam: baca scene" else "mulai siaran: baca scene")
        // Donasi langsung tersambung begitu Start Stream atau Rekam ditekan (bila saklar otomatis menyala).
        // Kalau persiapan gagal, shutdown() melepasnya lagi.
        id.barsil.streamstudio.data.DonationRelay.liveStarted(applicationContext, "live")
        val repo = SceneRepository(applicationContext)
        val ss = repo.state.first()
        val scene = ss.scenes.first { it.id == ss.activeId }
        val main = scene.mainSource()
        val usb = scene.usbSource()
        if (!scene.hasVideo()) {
            shutdown(tr("Scene aktif belum punya sumber video. Tambahkan Screen, Kamera, Webcam USB, atau Video di tab Sources.", "The active scene has no video source. Add Screen, Camera, USB Webcam, or Video in the Sources tab.")); return
        }
        val isScreen = main?.type == SourceType.SCREEN
        val hasPhoneCam = main != null && !isScreen
        if (usb != null && !hasUsbCamera()) {
            shutdown(tr("Webcam USB tidak terdeteksi. Colok webcam lewat kabel OTG, lalu mulai siaran lagi.", "USB webcam not detected. Plug it in with an OTG cable, then start the stream again.")); return
        }
        if (usb != null || hasPhoneCam) {
            // Webcam dan kamera HP hanya boleh dipakai satu pihak. Pratinjau di layar (CameraX) memegang kamera HP
            // sampai ia sempat melepasnya; kalau mesin siaran membuka kamera lebih dulu, kamera putus dan frame gagal.
            StreamStateHolder.update(StreamState(StreamStatus.CONNECTING,
                message = if (usb != null) tr("Menyiapkan webcam…", "Preparing webcam…") else tr("Menyiapkan kamera…", "Preparing camera…"),
                recordOnly = recordMode))
            delay(if (usb != null) 1200 else 900)
        }
        ScreenSnapshotService.stop(applicationContext)   // Android hanya mengizinkan satu perekaman layar
        val audioRepo = AudioRepository(applicationContext)
        val a0 = audioRepo.settings.first()
        micVoice.configure(a0.sampleRate, a0.stereo)
        applyAudio(a0)

        var h = s.height
        var w = (h * 16 / 9) and 1.inv()
        val cam: Camera2Source? = if (!hasPhoneCam) null else Camera2Source(applicationContext).also {
            if (main?.type == SourceType.CAMERA_FRONT) it.switchCamera()   // default kamera belakang
            cameraSource = it
            detectUltraWideCamera(it)
        }
        // Ukuran custom adalah ukuran output akhir; encoder menerima ukuran sebelum rotasi.
        if (s.canvasWidth > 0 && s.canvasHeight > 0) {
            // Arah output selalu mengikuti pilihan 9:16 / 16:9, apa pun urutan lebar-tinggi yang tersimpan.
            val shortSide = minOf(s.canvasWidth, s.canvasHeight)
            val longSide = maxOf(s.canvasWidth, s.canvasHeight)
            w = longSide and 1.inv()
            h = shortSide and 1.inv()
        } else {
            // Kamera hanya mendukung ukuran tertentu: pakai yang paling dekat dengan preset.
            cam?.let { c -> pickCameraSize(c, s.height)?.let { (cw, ch) -> w = cw; h = ch } }
        }
        outW = if (s.portrait) h else w
        outH = if (s.portrait) w else h
        outFps = s.fps
        videoBps = s.videoKbps * 1000
        boostJob?.cancel()
        // Rotasi 180 dan cermin dari Settings hanya berlaku untuk kamera HP; webcam USB punya pengaturan sendiri per layer.
        flipX = hasPhoneCam && (s.rotate180 != s.mirror)
        flipY = hasPhoneCam && s.rotate180
        sizeInfo = " · ${outW}x${outH}"

        // Mikrofon sesuai tab Audio: perangkat, mode rekam, dan peredam (bawaan mati agar suara tidak tipis).
        val micDev = MicInput.resolve(applicationContext, a0.micDevice)
        val micTag = if (micDev != null) " (" + MicInput.shortLabel(micDev) + ")" else ""
        val micSrc = MicrophoneSource(a0.micMode).apply {
            setAudioEffect(micEffect)
            micDev?.let { setPreferredDevice(it) }
        }
        val st = BarsilStream(applicationContext, this, NoVideoSource(), micSrc).apply {
            getGlInterface().setForceRender(true, s.fps)
        }
        stream = st
        CrashLog.mark(applicationContext, "menyiapkan encoder video/audio")
        val ok = st.prepareVideo(w, h, s.videoKbps * 1000, fps = s.fps, rotation = if (s.portrait) 90 else 0) &&
                st.prepareAudio(a0.sampleRate, a0.stereo, s.audioKbps * 1000,
                        echoCanceler = a0.echoCancel, noiseSuppressor = a0.noiseSuppress)
        if (!ok) { shutdown(tr("Pengaturan video/audio ditolak perangkat. Coba resolusi atau bitrate lebih rendah.", "The device rejected the video/audio settings. Try a lower resolution or bitrate.")); return }

        val mp = data?.let { getSystemService(MediaProjectionManager::class.java).getMediaProjection(code, it) }
        projection = mp
        var audioNote = tr(" · mic$micTag saja", " · mic$micTag only")
        if (mp != null) {
            audioNote = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    val mix = MixSource(mp, micEffect, internalEffect, alertEffect, android.os.Process.myUid(), a0.micMode, micDev)
                    st.changeAudioSource(mix)
                    AudioLevels.playback.value = mix.phoneReady || mix.alertReady
                    " · mic$micTag" + (if (mix.phoneReady) "+HP" else tr(" (suara HP gagal)", " (phone audio failed)")) +
                        (if (mix.alertReady) "+alert" else tr(" (suara alert gagal)", " (alert audio failed)"))
                } catch (e: Exception) { tr(" · suara HP gagal, mic saja", " · phone audio failed, mic only") }
            } else tr(" · suara HP butuh Android 10+", " · phone audio needs Android 10+")
        }
        CrashLog.mark(applicationContext, "memasang sumber video/audio")
        val source: VideoSource? = if (isScreen) {
            if (data == null) { shutdown(tr("Izin rekam layar tidak diterima.", "Screen recording permission was not granted.")); return }
            ScreenSource(applicationContext, mp ?: run { shutdown(tr("Gagal mendapat izin rekam layar.", "Could not get screen recording permission.")); return })
        } else if (hasPhoneCam) cam!! else null   // tanpa sumber utama: latar hitam, hanya layer (mis. webcam USB)
        mainKind = if (isScreen) 1 else if (hasPhoneCam) 2 else 0
        sizeInfo += audioNote
        if (source != null) try { st.changeVideoSource(source) }   // harus setelah prepareVideo
        catch (e: IllegalArgumentException) {
            shutdown(tr("Sumber video ditolak perangkat (resolusi tidak didukung kamera/layar). Coba resolusi lain.", "The device rejected the video source (resolution not supported by camera/screen). Try another resolution.")); return
        }
        if (hasPhoneCam) {
            // Samakan orientasi kamera dengan kanvas supaya gambar tidak melar, lalu terapkan pilihan pengguna.
            val gl = st.getGlInterface()
            // Nilai bawaan library: 0 untuk kanvas 9:16, 270 untuk 16:9. (forceOrientation meleset 90 derajat.)
            gl.setCameraOrientation(if (s.portrait) 0 else 270)
            gl.setStreamRotation(if (s.rotate180) 180 else 0)
            gl.setIsStreamHorizontalFlip(s.mirror)
        } else if (isScreen) {
            // Selalu 0: MediaProjection sudah mengurus arah layar, untuk kanvas potret maupun lanskap.
            st.getGlInterface().setCameraOrientation(0)
        }
        CrashLog.mark(applicationContext, "memasang overlay scene")
        applyOverlays(scene)
        st.getStreamClient().setReTries(10)
        CrashLog.mark(applicationContext, if (recordMode) "memulai perekaman" else "memulai pengiriman RTMP")
        if (recordMode) {
            val f = RecordingStore.newFile(applicationContext)
            recFile = f; recStartMs = System.currentTimeMillis()
            try { st.startRecord(f.absolutePath) { } }
            catch (e: Exception) { shutdown(tr("Gagal memulai rekaman: ${e.javaClass.simpleName}", "Could not start recording: ${e.javaClass.simpleName}")); return }
            StreamStateHolder.update(StreamState(StreamStatus.LIVE, recStartMs, message = tr("Merekam$sizeInfo", "Recording$sizeInfo"), recordOnly = true))
        } else {
            StreamStateHolder.update(StreamState(StreamStatus.CONNECTING, message = tr("Menghubungkan…", "Connecting…")))
            val primaryUrl = s.rtmpUrl.trimEnd('/') + "/" + s.streamKey
            val picked = LiveDestinations.load(applicationContext).filter { it.selected && it.ready }
            primaryDestId = picked.firstOrNull { it.fullUrl == primaryUrl }?.id
            LiveStatus.reset()
            primaryDestId?.let { LiveStatus.set(it, DestPhase.CONNECTING) }
            st.startStream(primaryUrl)
            // Siaran ke banyak platform: satu encoder, hasilnya dikirim ke tiap server tujuan tambahan.
            val extras = picked.filter { it.id != primaryDestId }
            val allowed = if (ProLock.active()) extras else extras.take(maxOf(0, ProLock.FREE_DESTINATIONS - 1))
            allowed.forEach { d ->
                LiveStatus.set(d.id, DestPhase.CONNECTING)
                st.startExtra(d.id, d.fullUrl, extraChecker(d))
            }
            if (allowed.size < extras.size) toastMain(tr("Tujuan tambahan hanya untuk Pro. Siaran berjalan ke tujuan utama.",
                "Extra destinations are Pro only. Streaming to the main destination."))
        }
        CrashLog.mark(applicationContext, "berjalan")
        previewStream.value = st   // layar boleh menempelkan pratinjau
        canSwitchCamera.value = mainKind == 2
        if (FloatingPanel.allowed(this)) {
            floating?.close()
            floating = FloatingPanel(this, canSwitchCamera = mainKind == 2,
                preview = FullPreview(this, st, outW, outH, widgetsOnly = mainKind == 1),
                onSwitchCamera = { cycleCameraLens() }, onTogglePause = { togglePause() }).also { it.show() }
        }

        // Volume & mute dari tab Audio berlaku langsung saat live.
        audioJob = scope.launch {
            audioRepo.settings.collect { applyAudio(it) }
        }
        // Berpindah scene / mengubah source saat live.
        sceneJob = scope.launch {
            var shownId = scene.id
            var shownScene = scene
            // Siapkan gambar semua scene di latar belakang sebelum dibutuhkan.
            launch(kotlinx.coroutines.Dispatchers.IO) {
                repo.state.first().scenes.flatMap { it.sources }
                    .filter { it.uri.isNotEmpty() && (it.type == SourceType.IMAGE || it.type == SourceType.LOGO || it.type == SourceType.OVERLAY) }
                    .forEach { if (imageCache.get(it.uri) == null) loadBitmap(it.uri)?.let { b -> imageCache.put(it.uri, b) } }
            }
            repo.state.distinctUntilChangedBy { x -> x.scenes.first { it.id == x.activeId }.withoutLocks() }
                .drop(1).collect { x ->
                    val next = x.scenes.first { it.id == x.activeId }
                    val changed = next.id != shownId
                    // Hanya tampilan webcam yang berubah (geser, warna, LUT, rotasi, cermin): tanpa memuat ulang layer lain.
                    val usbNext = next.usbSource()
                    val camNext = next.mainSource()?.takeIf { it.type in PHONE_CAMERA_TYPES }
                    if (!changed && next.withoutLooks() == shownScene.withoutLooks() &&
                        (usbNext == null || (webcamFilter != null && usbNext.id == usbNow?.id)) &&
                        (camNext == null || cameraFilter != null) &&
                        next.videoLayers().all { videoFilters.containsKey(it.id) }) {
                        shownScene = next
                        usbNext?.let { updateWebcam(it) }
                        camNext?.let { updateCameraColor(it) }
                        next.videoLayers().forEach { updateVideo(it) }
                        return@collect
                    }
                    val previous = shownScene
                    shownScene = next
                    val gl = stream?.getGlInterface() ?: return@collect
                    if (changed && pauseFilter == null && x.transition != TransitionType.CUT && canApply(next)) {
                        boostBitrate(x.transitionMs + 1500L)
                        val effect = SceneTransition(gl, outFps, flipX, flipY, outW.toFloat() / outH.coerceAtLeast(1))
                        val swap = { shownId = next.id; applySceneLive(next) }
                        if (x.transition.moveStyle >= 0) {
                            try {
                                effect.move(x.transition.moveStyle, x.transitionMs, previous, next,
                                    needMain = { movingMain = true }, swap = swap,
                                    layers = { layerFilters.toMap() }, above = { overlayFilters.size })
                            } finally { movingMain = false }
                        } else effect.run(x.transition, x.transitionMs, swap)
                    } else {
                        shownId = next.id
                        if (changed) boostBitrate(1500L)
                        val wait = applySceneLive(next)
                        // Cut: begitu scene baru terpasang, kirim keyframe supaya gambarnya langsung bersih.
                        if (changed) scope.launch { delay(wait); stream?.requestKeyframe() }
                    }
                }
        }
    }

    /** True kalau ada perangkat USB berkelas video (UVC) yang tercolok. */
    private fun hasUsbCamera(): Boolean {
        val um = getSystemService(Context.USB_SERVICE) as android.hardware.usb.UsbManager
        return um.deviceList.values.any { d ->
            d.deviceClass == 14 || (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == 14 }
        }
    }

    private fun applyAudio(a: AudioSettings) {
        lastAudio = a
        val paused = pauseFilter != null
        micEffect.gain = a.micVolume; micEffect.muted = a.micMuted || paused
        micVoice.fx = VoiceFx.decode(a.voiceFx)
        internalEffect.gain = a.internalVolume; internalEffect.muted = !a.internalOn || paused
        alertEffect.gain = a.alertVolume; alertEffect.muted = !a.alertOn || paused
        AudioLevels.duckMic = a.duck
    }

    /** Jeda = gambar diganti layar "Siaran dijeda" dan semua suara dimatikan; sambungan tetap hidup. */
    private fun togglePause(): Boolean {
        val gl = stream?.getGlInterface() ?: return false
        val current = pauseFilter
        if (current != null) {
            gl.removeFilter(current)
            pauseFilter = null
        } else {
            val f = GuardedImageFilter()
            gl.addFilter(f)   // paling atas; layer scene disisipkan di bawahnya
            f.setImage(pauseImage())
            f.setScale(100f, 100f); f.setPosition(0f, 0f); f.setAlpha(1f)
            pauseFilter = f
        }
        lastAudio?.let { applyAudio(it) }
        paused.value = pauseFilter != null
        SongRequest.setStreamPaused(paused.value)
        return paused.value
    }

    private fun pauseImage(): Bitmap {
        val w = (outW / 2).coerceAtLeast(160); val h = (outH / 2).coerceAtLeast(90)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textAlign = android.graphics.Paint.Align.CENTER
            textSize = minOf(w, h) * 0.08f; isFakeBoldText = true
        }
        canvas.drawText(tr("Siaran dijeda", "Stream paused"), w / 2f, h / 2f, paint)
        return bmp
    }

    /** Cari kamera belakang terpisah yang lebih lebar. Dipakai tombol ganti kamera di panel melayang. */
    private fun detectUltraWideCamera(cam: Camera2Source) {
        ultraWideCameraId = null
        mainBackCameraId = null
        ultraWideActive = false
        lensApplied = null
        runCatching {
            val info = UltraWide.detect(applicationContext)
            if (info?.cameraId != null) {
                ultraWideCameraId = info.cameraId
                mainBackCameraId = info.mainId
                return
            }
            // Cadangan: kamera belakang terdaftar dengan panjang fokus jauh lebih pendek.
            val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val back = manager.cameraIdList.mapNotNull { id ->
                val c = manager.getCameraCharacteristics(id)
                if (c.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) null
                else id to (c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull())
            }.filter { it.second != null }
            val current = cam.getCurrentCameraId()
            val main = back.firstOrNull { it.first == current } ?: back.maxByOrNull { it.second ?: 0f }
            val wide = back.filter { it.first != main?.first }.minByOrNull { it.second ?: Float.MAX_VALUE }
            if (main != null && wide != null && (wide.second ?: 0f) < (main.second ?: 0f) * 0.80f) {
                mainBackCameraId = main.first
                ultraWideCameraId = wide.first
            }
        }
    }

    /** Zoom lensa ultra lebar diterapkan bertahap karena sesi kamera baru siap beberapa saat setelah dibuka. */
    private fun applyLensZoom(cam: Camera2Source, wide: Boolean) {
        val info = UltraWide.detect(applicationContext) ?: return
        val z = if (wide && info.minZoom < 0.99f) info.minZoom else 1f
        lensJob?.cancel()
        lensJob = scope.launch {
            for (wait in longArrayOf(500, 900, 1500)) {
                delay(wait)
                runCatching { if (kotlin.math.abs(cam.getZoom() - z) > 0.01f) cam.setZoom(z) }
            }
        }
    }

    /** Buka satu kamera berdasarkan id. Bila gagal terbuka, kembali ke kamera utama dan lensa itu dicatat gagal. */
    private fun openLens(cam: Camera2Source, id: String): Boolean {
        runCatching { cam.openCameraId(id) }
        if (cam.isRunning()) { applyLensZoom(cam, true); return true }
        UltraWide.markFailed(applicationContext, id)
        android.widget.Toast.makeText(applicationContext, tr("Lensa ultra lebar (id $id) tidak bisa dibuka HP. Kembali ke lensa utama.",
            "The ultra-wide lens (id $id) could not be opened. Back to the main lens."), android.widget.Toast.LENGTH_LONG).show()
        val main = mainBackCameraId
        if (main != null) runCatching { cam.openCameraId(main) }
        ultraWideCameraId = null
        return false
    }

    /** Tombol kamera melingkar: belakang utama -> ultra-wide -> depan -> belakang utama. */
    private fun cycleCameraLens() {
        val cam = cameraSource ?: return
        if (cam.getCameraFacing() == CameraHelper.Facing.FRONT) {
            cam.switchCamera()
            ultraWideActive = false
            return
        }
        val wide = ultraWideCameraId
        val zoomInfo = UltraWide.detect(applicationContext)?.takeIf { it.cameraId == null }
        if (wide != null && !ultraWideActive) {
            ultraWideActive = openLens(cam, wide)
        } else if (wide == null && zoomInfo != null && !ultraWideActive) {
            runCatching { cam.setZoom(zoomInfo.minZoom); ultraWideActive = true }
        } else if (ultraWideActive) {
            if (wide != null) {
                val main = mainBackCameraId
                if (main != null) runCatching { cam.openCameraId(main) } else cam.switchCamera()
                applyLensZoom(cam, false)
            } else runCatching { cam.setZoom(1f) }
            ultraWideActive = false
        } else {
            cam.switchCamera()
        }
    }

    /** Pilih ukuran kamera terdekat dengan tinggi yang diminta; utamakan 16:9, kalau tidak ada ikuti ukuran kamera. */
    private fun pickCameraSize(cam: Camera2Source, targetH: Int): Pair<Int, Int>? {
        val all = runCatching { cam.getCameraResolutions(cam.getCameraFacing()) }.getOrNull().orEmpty()
            .filter { it.width >= it.height && it.width % 2 == 0 && it.height % 2 == 0 }
        if (all.isEmpty()) return null
        val wide = all.filter { kotlin.math.abs(it.width.toFloat() / it.height - 16f / 9f) < 0.03f }
        val best = (if (wide.isNotEmpty()) wide else all).minByOrNull { kotlin.math.abs(it.height - targetH) } ?: return null
        return best.width to best.height
    }

    /** Jenis sumber video (layar atau kamera) tidak bisa ditukar di tengah siaran. */
    private fun canApply(scene: Scene): Boolean = kindOf(scene) == mainKind

    private fun kindOf(sc: Scene): Int = sc.mainSource()?.let { if (it.type == SourceType.SCREEN) 1 else 2 } ?: 0

    /** Mengembalikan perkiraan waktu (ms) sampai tampilan scene baru siap. */
    private fun applySceneLive(scene: Scene): Long {
        val main = scene.mainSource()
        if (!canApply(scene)) {
            note(tr("Scene \"${scene.name}\" memakai sumber video berbeda dari siaran ini. Overlay tidak diubah. Hentikan lalu mulai siaran lagi untuk memakainya.", "Scene \"${scene.name}\" uses a different video source from this stream. The overlay was not changed. Stop and start the stream again to use it."))
            return 0
        }
        var cameraWait = 0L
        if (main != null && main.type != SourceType.SCREEN) {
            val wantFront = main.type == SourceType.CAMERA_FRONT
            cameraSource?.let {
                if ((it.getCameraFacing() == CameraHelper.Facing.FRONT) != wantFront) { it.switchCamera(); ultraWideActive = false; cameraWait = 500L }
            }
        }
        val changes = overlayFilters.size
        applyOverlays(scene)
        note(null)
        // Library memasang/melepas satu filter per frame.
        return cameraWait + (changes + overlayFilters.size + 2) * 1000L / outFps.coerceAtLeast(1)
    }

    /**
     * Saat ganti scene seluruh gambar berubah sekaligus; pada bitrate tetap itu membuatnya kotak-kotak.
     * Bitrate dinaikkan 30% sebentar, lalu dikembalikan ke pilihan pengguna.
     */
    private fun boostBitrate(ms: Long) {
        val st = stream ?: return
        val normal = videoBps.takeIf { it > 0 } ?: return
        boostJob?.cancel()
        runCatching { st.setVideoBitrateOnFly((normal * 1.3f).toInt()) }
        boostJob = scope.launch {
            delay(ms)
            runCatching { stream?.setVideoBitrateOnFly(normal) }
        }
    }

    private fun note(msg: String?) {
        val cur = StreamStateHolder.state.value
        if (cur.status == StreamStatus.LIVE) StreamStateHolder.update(cur.copy(message = msg ?:
            if (cur.recordOnly) tr("Merekam$sizeInfo", "Recording$sizeInfo") else tr("Terhubung$sizeInfo", "Connected$sizeInfo")))
    }

    /** Satu layer di GL: [key] mencirikan isinya; bila key sama, filter dipakai ulang tanpa dibuat ulang. */
    private class Layer(val key: String, val filter: com.pedro.encoder.input.gl.render.filters.BaseFilterRender, val cleanup: () -> Unit)
    private val layers = mutableListOf<Layer>()

    /**
     * Overlay (Image/Logo/Overlay/Text) digambar di atas video utama sesuai urutan layer.
     * Layer yang tidak berubah dipertahankan (webcam, video, widget tidak diputus), jadi menambah overlay baru
     * saat live tidak membuat layar berkedip atau webcam glitch. Hanya layer dari titik perbedaan pertama ke atas
     * yang dibongkar dan dipasang lagi.
     */
    private fun applyOverlays(scene: Scene) {
        val gl = stream?.getGlInterface() ?: return
        layerFilters.clear()
        var pos = 0
        fun reuse(key: String, refresh: () -> Unit): Boolean {
            val l = layers.getOrNull(pos) ?: return false
            if (l.key != key) return false
            refresh(); pos++; return true
        }
        fun tear() {
            while (layers.size > pos) {
                val l = layers.removeAt(layers.size - 1)
                gl.removeFilter(l.filter)
                overlayFilters.remove(l.filter)
                l.cleanup()
            }
        }
        fun attach(key: String, f: com.pedro.encoder.input.gl.render.filters.BaseFilterRender, cleanup: () -> Unit = {}) {
            tear()
            gl.addFilter(overlayFilters.size, f)
            overlayFilters.add(f)
            layers.add(Layer(key, f, cleanup))
            pos++
        }
        val used = mutableSetOf<String>()
        val usbId = scene.usbSource()?.id
        val cropKey = { s: Source -> "${s.cropL},${s.cropT},${s.cropR},${s.cropB}" }
        // Warna/LUT kamera HP: harus filter pertama (paling bawah).
        scene.mainSource()?.takeIf { mainKind == 2 && it.type in PHONE_CAMERA_TYPES }?.let { main ->
            val key = "camcol|${main.id}"
            if (!reuse(key) { updateCameraColor(main) }) {
                val f = CameraColorFilterRender()
                attach(key, f) { cameraLutJob?.cancel(); cameraFilter = null; cameraLut = null }
                cameraLutJob?.cancel(); cameraFilter = f; cameraLut = null
                updateCameraColor(main)
            }
        }
        // Layar HP yang digeser/diperkecil: digambar di dalam kotaknya, sisanya hitam (juga filter paling bawah).
        scene.mainSource()?.takeIf { mainKind == 1 && (movingMain || it.x != 0f || it.y != 0f || it.w != 1f || it.h != 1f || it.isCropped) }?.let { main ->
            val key = "scr|${main.id}"
            val applyLook = { f: CameraColorFilterRender ->
                place(f, main.copy(opacity = 1f))
                f.setLook(WebcamLook(trimX = main.cropL, trimY = main.cropT, trimW = main.keepW, trimH = main.keepH))
            }
            if (!reuse(key) { (layers[pos].filter as? CameraColorFilterRender)?.let(applyLook) }) {
                val f = CameraColorFilterRender()
                attach(key, f); applyLook(f)
            }
        }
        scene.sources.filter { it.visible }.forEach { src ->
            when (src.type) {
                SourceType.IMAGE, SourceType.LOGO, SourceType.OVERLAY -> if (src.uri.isNotEmpty()) {
                    val key = "img|${src.id}|${src.uri}|${cropKey(src)}"
                    if (!reuse(key) { place(layers[pos].filter as com.pedro.encoder.input.gl.render.filters.`object`.BaseObjectFilterRender, src) }) {
                        val bmp = cachedBitmap(src.uri)
                        if (bmp != null) GuardedImageFilter().also {
                            attach(key, it); it.setImage(bmp.cropTo(src)); place(it, src)
                        }
                    }
                }
                SourceType.TEXT -> if (src.text.isNotBlank()) {
                    val key = "txt|${src.id}|${src.text}"
                    if (!reuse(key) { place(layers[pos].filter as com.pedro.encoder.input.gl.render.filters.`object`.BaseObjectFilterRender, src) }) {
                        GuardedTextFilter().also { attach(key, it); it.setText(src.text, 60f, Color.WHITE); place(it, src) }
                    }
                }
                SourceType.BROWSER -> normalizeWidgetUrl(src.uri)?.let { url ->
                    val ww = (src.fullW * outW).toInt().coerceIn(64, 1280)
                    val wh = (src.fullH * outH).toInt().coerceIn(64, 1280)
                    val (pw, ph) = widgetPageSize(src, outH > outW)
                    val key = "${src.id}|$url|$ww|$wh|$pw|$ph|${src.muted}|${src.smooth}"
                    used += key
                    val lkey = "web|$key|${cropKey(src)}"
                    val look = WebcamLook(keyBlack = true, trimX = src.cropL, trimY = src.cropT, trimW = src.keepW, trimH = src.keepH)
                    if (src.smooth) {
                        if (!reuse(lkey) { (layers[pos].filter as? WebcamFilterRender)?.let { place(it, src) } }) {
                            val widget = smoothWidgets.getOrPut(key) { SmoothWidget(this, url, pw, ph, !src.muted) }
                            val f = WebcamFilterRender { st -> if (smoothWidgets[key] === widget) widget.attach(st) }
                            attach(lkey, f); place(f, src)
                            f.setLook(look)
                        }
                        return@let
                    }
                    if (!reuse(lkey) { place(layers[pos].filter as com.pedro.encoder.input.gl.render.filters.`object`.BaseObjectFilterRender, src) }) {
                        val filter = GuardedImageFilter()
                        attach(lkey, filter); place(filter, src)
                        // Gambar widget dibatasi 720 piksel di sisi terpanjang: jauh lebih ringan, jadi geraknya lebih lancar.
                        val small = minOf(1f, 720f / maxOf(ww, wh))
                        widgets.getOrPut(key) { WebWidget(this, url, (ww * small).toInt().coerceAtLeast(2), (wh * small).toInt().coerceAtLeast(2), pw, ph, src.name, sound = !src.muted) }.onFrame = { filter.setImage(it.cropTo(src)) }
                    }
                }
                SourceType.CAMERA_USB -> if (src.id == usbId) {
                    val key = "usb|${src.id}"
                    if (!reuse(key) { updateWebcam(src) }) {
                        val holder = arrayOfNulls<WebcamFilterRender>(1)
                        val f = WebcamFilterRender { st -> if (webcamFilter === holder[0]) onWebcamSurface(st) }
                        holder[0] = f
                        attach(key, f) { detachWebcam(); webcamFilter = null }
                        webcamFilter = f
                        ensureWebcam()
                        updateWebcam(src)
                    }
                }
                SourceType.VIDEO -> if (src.uri.isNotEmpty()) {
                    val key = "vid|${src.id}|${src.uri}"
                    if (!reuse(key) { updateVideo(src) }) {
                        attachVideo(src) { f ->
                            attach(key, f) { videos[src.id]?.detach(); videoFilters.remove(src.id); videoSources.remove(src.id) }
                        }
                    }
                }
                else -> {}   // Screen/Kamera HP ditangani sebagai sumber utama
            }
        }
        tear()   // layer yang sumbernya sudah dihapus
        if (usbId == null) stopWebcam()
        videos.keys.filter { it !in videoFilters }.forEach { videos.remove(it)?.release() }
        AudioLevels.videoSound = videoSources.values.any { !it.muted }
        widgets.keys.filter { it !in used }.forEach { widgets.remove(it)?.destroy() }
        smoothWidgets.keys.filter { it !in used }.forEach { smoothWidgets.remove(it)?.destroy() }
    }

    // ---- layer video ----
    private fun attachVideo(src: Source, add: (VideoFilterRender) -> Unit) {
        val old = videos[src.id]
        val player = if (old != null && old.uri == src.uri) old else {
            old?.release()
            VideoPlayer(applicationContext, src.uri,
                onAspect = { videoSources[src.id]?.let { updateVideo(it) } },
                onError = { note(tr("${src.name}: video tidak bisa diputar.", "${src.name}: the video cannot be played.")) }
            ).also { videos[src.id] = it }
        }
        val holder = arrayOfNulls<VideoFilterRender>(1)
        val f = VideoFilterRender { st -> if (videoFilters[src.id] === holder[0]) player.attach(st) }
        holder[0] = f
        add(f); videoFilters[src.id] = f
        updateVideo(src)
    }

    private fun updateVideo(src: Source) {
        val f = videoFilters[src.id] ?: return
        val player = videos[src.id] ?: return
        videoSources[src.id] = src
        place(f, src)
        // Video dipaskan ke kotak penuh, lalu yang tampil hanya bagian di dalam kotak terlihat.
        val box = (src.fullW.coerceAtLeast(0.05f) * outW) / (src.fullH.coerceAtLeast(0.05f) * outH)
        val key = runCatching { Color.parseColor(src.chromaColor) }.getOrDefault(Color.GREEN)
        f.setLook(VideoLook(
            if (player.aspect > box) 1f else player.aspect / box, if (player.aspect > box) box / player.aspect else 1f,
            src.chroma, Color.red(key) / 255f, Color.green(key) / 255f, Color.blue(key) / 255f,
            src.chromaSim, src.chromaSmooth, src.chromaSpill,
            src.cropL, src.cropT, src.keepW, src.keepH))
        player.setOptions(src.loop, src.muted)
        AudioLevels.videoSound = videoSources.values.any { !it.muted }
    }

    private fun stopVideos() {
        videos.values.forEach { it.release() }
        videos.clear(); videoFilters.clear(); videoSources.clear()
        AudioLevels.videoSound = false
    }

    // ---- webcam USB sebagai layer ----
    private fun ensureWebcam() {
        val link = webcamLink ?: UsbWebcamLink(applicationContext).also { l ->
            l.onSize = { w, h ->
                if (w > 0 && h > 0) { webcamAspect = w.toFloat() / h; usbNow?.let { updateWebcam(it) } }
            }
            webcamLink = l
        }
        if (!link.isStarted) link.start()
    }

    private fun onWebcamSurface(st: SurfaceTexture) {
        val link = webcamLink ?: return
        webcamSurface?.release()
        val s = Surface(st)
        webcamSurface = s
        link.attach(s)
    }

    private fun detachWebcam() {
        webcamLink?.detach()
        webcamSurface?.release(); webcamSurface = null
    }

    private fun stopWebcam() {
        lutJob?.cancel(); lutJob = null
        detachWebcam()
        webcamLink?.stop(); webcamLink = null
        webcamFilter = null; usbNow = null; lutKey = null
    }

    /** Terapkan posisi, ukuran, warna, LUT, rotasi, dan cermin webcam tanpa memuat ulang filter. */
    private fun updateWebcam(src: Source) {
        usbNow = src
        val f = webcamFilter ?: return
        place(f, src)
        f.setLook(lookFor(src, webcamAspect))
        if (lutKey?.first !== f || lutKey?.second != src.lut) {
            lutKey = f to src.lut
            lutJob?.cancel()
            if (src.lut.isEmpty()) f.setLut(null)
            else lutJob = scope.launch {
                val bmp = withContext(Dispatchers.IO) { Luts.load(applicationContext, src.lut) }
                if (webcamFilter === f) { f.setLut(bmp); if (bmp == null) note(tr("LUT tidak bisa dibaca, dilewati.", "The LUT could not be read, skipped.")) }
            }
        }
    }

    /**
     * Lensa ultra lebar dari saklar di editor sumber. Kamera baru terbuka beberapa saat setelah siaran dimulai
     * atau setelah ganti kamera, jadi diterapkan bertahap. Hanya bertindak saat saklarnya berubah, supaya
     * ganti lensa manual lewat tombol di panel melayang tidak dibatalkan.
     */
    private fun applyLens(src: Source) {
        if (src.type != SourceType.CAMERA_BACK) return
        if (lensApplied == src.ultraWide || (lensApplied == null && !src.ultraWide)) { lensApplied = src.ultraWide; return }
        val cam = cameraSource ?: return
        val info = UltraWide.detect(applicationContext) ?: return
        lensApplied = src.ultraWide
        lensJob?.cancel()
        lensJob = scope.launch {
            for (wait in longArrayOf(700, 1100, 1700)) {
                delay(wait)
                runCatching {
                    if (cam.getCameraFacing() != CameraHelper.Facing.BACK) return@runCatching
                    val id = ultraWideCameraId
                    if (id != null) {
                        val target = if (src.ultraWide) id else (mainBackCameraId ?: info.mainId)
                        if (cam.getCurrentCameraId() != target) {
                            if (src.ultraWide) ultraWideActive = openLens(cam, id) else cam.openCameraId(target)
                            if (!src.ultraWide) ultraWideActive = false
                        }
                        val z = if (src.ultraWide && id == info.cameraId && info.minZoom < 0.99f) info.minZoom else 1f
                        if (kotlin.math.abs(cam.getZoom() - z) > 0.01f) cam.setZoom(z)
                    } else if (info.cameraId == null) {
                        val target = if (src.ultraWide) info.minZoom else 1f
                        if (kotlin.math.abs(cam.getZoom() - target) > 0.01f) cam.setZoom(target)
                        ultraWideActive = src.ultraWide
                    }
                }
            }
        }
    }

    private fun updateCameraColor(src: Source) {
        applyLens(src)
        val f = cameraFilter ?: return
        place(f, src)
        f.setLook(lookFor(src, outW.toFloat() / outH))
        if (cameraLut == src.lut) return
        cameraLut = src.lut
        cameraLutJob?.cancel()
        if (src.lut.isEmpty()) f.setLut(null)
        else cameraLutJob = scope.launch {
            val bmp = withContext(Dispatchers.IO) { Luts.load(applicationContext, src.lut) }
            if (cameraFilter === f) { f.setLut(bmp); if (bmp == null) note(tr("LUT tidak bisa dibaca, dilewati.", "The LUT could not be read, skipped.")) }
        }
    }

    /** Warna, rotasi, cermin, dan potongan; gambar menutupi kotaknya tanpa melar. [aspect] = lebar/tinggi sumber. */
    private fun lookFor(src: Source, aspect: Float): WebcamLook {
        val rot = ((src.rotation % 360) + 360) % 360
        val tw = (1f - src.cropL - src.cropR).coerceAtLeast(0.1f)
        val th = (1f - src.cropT - src.cropB).coerceAtLeast(0.1f)
        val ra = (src.w.coerceIn(0.05f, 1f) * outW) / (src.h.coerceIn(0.05f, 1f) * outH)
        val cut = aspect * tw / th
        val da = if (rot % 180 != 0) 1f / cut else cut
        return WebcamLook(src.brightness, src.contrast, src.saturation, src.warmth,
            if (src.lut.isEmpty()) 0f else src.lutStrength, rot, src.mirror, src.flipV,
            if (ra > da) 1f else ra / da, if (ra > da) da / ra else 1f, src.cropL, src.cropT, tw, th)
    }

    private fun destroyWidgets() {
        widgets.values.forEach { it.destroy() }
        widgets.clear()
        smoothWidgets.values.forEach { it.destroy() }
        smoothWidgets.clear()
    }

    private fun place(f: com.pedro.encoder.input.gl.render.filters.`object`.BaseObjectFilterRender, s: Source) {
        f.setScale(s.w * 100f, s.h * 100f)
        f.setPosition(s.x * 100f, s.y * 100f)
        f.setAlpha(s.opacity)
        layerFilters[s.id] = f
    }

    // Gambar overlay disimpan di memori supaya pindah scene tidak membaca file lagi (penyebab siaran tersendat).
    private val imageCache = object : android.util.LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Selalu salinan, karena filter GL akan me-recycle bitmap yang diterimanya. */
    private fun cachedBitmap(uri: String): Bitmap? =
        (imageCache.get(uri) ?: loadBitmap(uri)?.also { imageCache.put(uri, it) })?.copy(Bitmap.Config.ARGB_8888, false)

    private fun loadBitmap(uri: String): Bitmap? = runCatching {
        val u = Uri.parse(uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 1280 || bounds.outHeight / sample > 1280) sample *= 2
        contentResolver.openInputStream(u)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }.getOrNull()

    // --- ConnectChecker (bisa dipanggil dari thread lain) ---
    override fun onConnectionStarted(url: String) =
        StreamStateHolder.update(StreamState(StreamStatus.CONNECTING, message = tr("Menghubungkan…", "Connecting…")))
    override fun onConnectionSuccess() {
        primaryDestId?.let { LiveStatus.set(it, DestPhase.LIVE); LiveDestinations.clearRejected(applicationContext, it) }
        StreamStateHolder.update(StreamState(StreamStatus.LIVE, System.currentTimeMillis(), message = tr("Terhubung$sizeInfo", "Connected$sizeInfo")))
        scope.launch { LiveSession.start(applicationContext, TikTokChatHub.viewers.value); startChat() }
        id.barsil.streamstudio.data.DonationRelay.liveStarted(applicationContext, "live")
    }
    override fun onNewBitrate(bitrate: Long) {
        val cur = StreamStateHolder.state.value
        StreamStateHolder.update(cur.copy(bitrateKbps = (bitrate / 1000).toInt()))
    }
    override fun onConnectionFailed(reason: String) {
        // reason tidak ditampilkan mentah karena bisa memuat URL beserta stream key.
        val wasConnecting = StreamStateHolder.state.value.status == StreamStatus.CONNECTING
        val retrying = stream?.getStreamClient()?.reTry(5000, reason) ?: false
        if (retrying) { primaryDestId?.let { LiveStatus.set(it, DestPhase.RECONNECTING) }
            StreamStateHolder.update(StreamState(StreamStatus.RECONNECTING, message = tr("Terputus, mencoba menyambung ulang…", "Disconnected, reconnecting…"))) }
        else {
            // Gagal sebelum pernah tersambung: kemungkinan besar stream key ditolak. Ditandai supaya terlihat di daftar tujuan.
            primaryDestId?.let { id -> LiveStatus.set(id, DestPhase.FAILED); if (wasConnecting) LiveDestinations.markRejected(applicationContext, id) }
            scope.launch { shutdown(tr("Gagal terhubung. Periksa URL, stream key, dan koneksi internet.", "Connection failed. Check the URL, stream key, and internet connection.")) }
        }
    }
    override fun onDisconnect() {}
    override fun onAuthError() { primaryDestId?.let { LiveStatus.set(it, DestPhase.FAILED); LiveDestinations.markRejected(applicationContext, it) }; scope.launch { shutdown(tr("Server menolak login. Periksa stream key.", "The server rejected the login. Check the stream key.")) } }
    override fun onAuthSuccess() {}

    /** Sambungkan chat TikTok yang aktif di layar Koneksi selama siaran berlangsung. */
    private fun startChat() {
        if (stream == null || chatJob?.isActive == true) return
        chatJob = scope.launch {
            ChatRepository(applicationContext).state
                .map { c -> c.sources.firstOrNull { it.platform == ChatPlatform.TIKTOK && it.enabled }?.ref }
                .distinctUntilChanged()
                .collectLatest { user ->
                    if (user == null) { TikTokChatHub.stop(); return@collectLatest }
                    TikTokChatHub.ensure(user, BuildConfig.EULER_API_KEY)
                    // TikTok bisa belum terbaca "live" di detik-detik awal: coba lagi tiap 30 detik, maksimal 20 kali.
                    var tries = 0
                    while (tries < 20) {
                        delay(30_000)
                        if (!TikTokChatHub.active) { tries++; TikTokChatHub.ensure(user, BuildConfig.EULER_API_KEY) }
                    }
                }
        }
    }

    private fun stopChat() {
        if (chatJob == null) return
        chatJob?.cancel(); chatJob = null
        TikTokChatHub.release()
    }

    /** Hentikan rekaman dan salin hasilnya ke galeri (berjalan di latar belakang). */
    private fun finishRecording() {
        val f = recFile ?: return
        recFile = null
        stream?.let { if (it.isRecording) runCatching { it.stopRecord() } }
        RecordingStore.publish(applicationContext, f, System.currentTimeMillis() - recStartMs)
    }

    /** Pemantau sambungan untuk satu tujuan tambahan. Kegagalan satu tujuan tidak menghentikan tujuan lain. */
    private fun extraChecker(d: LiveDest) = object : ConnectChecker {
        private var connectedOnce = false
        override fun onConnectionStarted(url: String) { LiveStatus.set(d.id, DestPhase.CONNECTING) }
        override fun onConnectionSuccess() {
            connectedOnce = true
            LiveStatus.set(d.id, DestPhase.LIVE); LiveDestinations.clearRejected(applicationContext, d.id)
            stream?.requestKeyframe()   // tujuan baru tersambung perlu keyframe supaya gambarnya langsung muncul
        }
        override fun onConnectionFailed(reason: String) {
            val c = stream?.extraClient(d.id)
            if (c != null && c.shouldRetry(reason)) { LiveStatus.set(d.id, DestPhase.RECONNECTING); c.reConnect(5000) }
            else {
                LiveStatus.set(d.id, DestPhase.FAILED)
                if (!connectedOnce) LiveDestinations.markRejected(applicationContext, d.id)
                toastMain(tr("${LiveDestinations.platform(d.platform).name} gagal terhubung. Periksa stream key-nya.",
                    "${LiveDestinations.platform(d.platform).name} could not connect. Check its stream key."))
            }
        }
        override fun onNewBitrate(bitrate: Long) {}
        override fun onDisconnect() {}
        override fun onAuthError() {
            LiveStatus.set(d.id, DestPhase.FAILED); LiveDestinations.markRejected(applicationContext, d.id)
            toastMain(tr("${LiveDestinations.platform(d.platform).name} menolak login. Periksa stream key.",
                "${LiveDestinations.platform(d.platform).name} rejected the login. Check the stream key."))
        }
        override fun onAuthSuccess() {}
    }

    private fun toastMain(text: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(applicationContext, text, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun shutdown(error: String?) {
        CrashLog.clean(applicationContext)
        LiveStatus.reset(); primaryDestId = null
        // Urutan sama dengan siaran: lepas pratinjau dulu, baru hentikan rekaman dan sumber video.
        // (Menghentikan sumber saat pratinjau masih menempel membuat thread GL memperbarui texture yang sudah ditutup.)
        floating?.close(); floating = null
        pauseFilter = null
        paused.value = false; canSwitchCamera.value = false
        closePreview()
        finishRecording()
        LiveSession.finish()
        SongRequest.endSession()
        stopChat()
        id.barsil.streamstudio.data.DonationRelay.liveEnded("live")
        stopWebcam()
        stopVideos()
        destroyWidgets()
        sceneJob?.cancel(); sceneJob = null
        overlayFilters.clear(); layers.clear()
        audioJob?.cancel(); audioJob = null; AudioLevels.reset()
        stream?.let { if (it.isStreaming) it.stopStream(); it.release() }
        stream = null; cameraSource = null
        projection?.stop(); projection = null
        StreamStateHolder.update(
            if (error == null) StreamState() else StreamState(StreamStatus.ERROR, message = error))
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    private fun closePreview() {
        previewStream.value = null
        stream?.let { if (it.isOnPreview) it.stopPreview() }
    }

    override fun onDestroy() {
        CrashLog.clean(applicationContext)
        floating?.close(); floating = null
        if (instance === this) { instance = null; paused.value = false; canSwitchCamera.value = false }
        closePreview()
        finishRecording()
        LiveSession.finish()
        stopChat()
        id.barsil.streamstudio.data.DonationRelay.liveEnded("live")
        stopWebcam()
        stopVideos()
        destroyWidgets()
        scope.cancel(); stream?.let { if (it.isStreaming) it.stopStream(); it.release() }
        projection?.stop(); super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CH, "Streaming", NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(this, CH).setContentTitle("BARSTREAM")
            .setContentText(if (recordMode) tr("Sedang merekam", "Recording") else tr("Siaran sedang berjalan", "A stream is running")).setSmallIcon(android.R.drawable.ic_media_play).setOngoing(true).build()
    }

    companion object {
        /** Engine siaran yang sedang berjalan, dipakai layar untuk menampilkan pratinjau langsung. */
        val previewStream = MutableStateFlow<BarsilStream?>(null)
        const val ACTION_STOP = "id.barsil.streamstudio.STOP"
        private const val EXTRA_CODE = "code"; private const val EXTRA_DATA = "data"; private const val CH = "stream"; private const val EXTRA_CAMERA = "camera"; private const val EXTRA_RECORD = "record"
        /** data = hasil izin rekam layar; null bila tidak diminta atau ditolak. camera = scene memakai kamera. */
        fun startIntent(c: Context, code: Int, data: Intent?, camera: Boolean, record: Boolean = false) = Intent(c, StreamService::class.java)
            .putExtra(EXTRA_CODE, code).putExtra(EXTRA_CAMERA, camera).putExtra(EXTRA_RECORD, record).apply { if (data != null) putExtra(EXTRA_DATA, data) }
        /** Sedang dijeda; dipakai bar melayang dan remote. */
        val paused = MutableStateFlow(false)
        /** true bila siaran memakai kamera HP. */
        val canSwitchCamera = MutableStateFlow(false)
        // Hanya selama service hidup (dikosongkan di onDestroy), untuk perintah dari remote.
        @android.annotation.SuppressLint("StaticFieldLeak")
        private var instance: StreamService? = null
        /** Keduanya dipanggil di thread utama dan diabaikan bila siaran belum berjalan. */
        fun remotePause() { if (previewStream.value != null) instance?.togglePause() }
        fun remoteSwitchCamera() { if (canSwitchCamera.value) instance?.cameraSource?.switchCamera() }
        fun stop(c: Context) { c.startService(Intent(c, StreamService::class.java).setAction(ACTION_STOP)) }
    }
}
