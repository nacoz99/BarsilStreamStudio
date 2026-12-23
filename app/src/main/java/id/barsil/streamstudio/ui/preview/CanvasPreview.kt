package id.barsil.streamstudio.ui.preview

import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.Icons
import android.app.Activity
import android.media.projection.MediaProjectionManager
import androidx.compose.ui.text.style.TextAlign
import id.barsil.streamstudio.service.ScreenSnapshot
import id.barsil.streamstudio.service.ScreenSnapshotService
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlin.math.hypot
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawWithContent
import android.view.View
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import kotlin.math.abs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.service.StreamService
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Pratinjau kanvas siaran. Kamera tampil asli (bila izin diberikan dan tidak sedang siaran);
 * layar HP tidak bisa dipratinjau. Overlay (gambar/logo/teks) tampil sungguhan.
 * Saat interactive: ketuk untuk memilih, seret untuk memindah, cubit atau tarik kotak pojok untuk mengubah ukuran.
 */
@Composable
fun CanvasPreview(
    scene: Scene, portrait: Boolean, busy: Boolean,
    interactive: Boolean = false, selectedId: String? = null,
    // Tidak null = mode pilih: ketuk menandai layer, tidak menggeser.
    marked: Set<String>? = null,
    onSelect: (String) -> Unit = {}, onUpdate: (Source) -> Unit = {},
    onTap: (String) -> Unit = onSelect,
    transition: TransitionType = TransitionType.CUT, transitionMs: Int = 400, replay: Int = 0,
    portraitHeight: Dp = 300.dp,
    // Diisi bila tombol mata dipasang sendiri oleh layar pemanggil.
    offState: MutableState<Boolean>? = null,
    // Elemen yang sedang dipotong (crop): sisinya bisa ditarik.
    cropId: String? = null,
    // false = sedang mengatur scene yang tidak tayang, jadi jangan tampilkan hasil siaran.
    showLive: Boolean = true
) {

    // Selama pratinjau terlihat dan aplikasi di depan, widget web boleh digambar; selain itu dijeda.
    val previewOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(previewOwner) {
        previewOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            PreviewWidgets.attach()
            try { kotlinx.coroutines.awaitCancellation() } finally { PreviewWidgets.detach() }
        }
    }
    val ctx = LocalContext.current
    var guide by remember { mutableStateOf(false to false) }   // garis tengah: (tegak, mendatar)
    // Sakelar pratinjau: kalau mati, kamera dan gambar tidak diproses di layar, live maupun tidak.
    val prefs = remember { ctx.getSharedPreferences("eco", android.content.Context.MODE_PRIVATE) }
    val ownOff = remember { mutableStateOf(prefs.getBoolean("previewOff", false)) }
    var previewOff by offState ?: ownOff
    fun setPreviewOff(off: Boolean) { previewOff = off; prefs.edit().putBoolean("previewOff", off).apply() }
    if (previewOff) {
        // Tombol mata tetap di tempat yang sama seperti saat pratinjau menyala.
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                Text(tr("Pratinjau dimatikan", "Preview off"), Modifier.fillMaxWidth().padding(end = 48.dp).clip(RoundedCornerShape(10.dp))
                    .background(BarsilColors.Panel).padding(vertical = 28.dp),
                    color = BarsilColors.Muted, textAlign = TextAlign.Center)
                if (portrait && offState == null) PreviewToggle(false, Modifier.align(Alignment.TopEnd)) { setPreviewOff(false) }
            }
            if (!portrait && offState == null) PreviewToggle(false, Modifier) { setPreviewOff(false) }
        }
        return
    }
    var hasCam by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val askCam = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCam = it }
    val main = scene.mainSource()
    val engine by StreamService.previewStream.collectAsState()
    val live = if (busy && showLive) engine else null   // saat siaran: tampilkan hasil siaran langsung dari engine
    // COMPATIBLE (TextureView) supaya frame terakhir bisa dipotret untuk transisi.
    val cameraView = remember {
        PreviewView(ctx).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    // ---- transisi: scene lama dipotret sebagai lapisan penutup, lalu dianimasikan ----
    val last = remember { arrayOfNulls<Scene>(1) }
    val trKey = Triple(scene.id, transition, replay)
    val cover = remember(trKey) {
        val old = last[0]
        if (old == null || transition == TransitionType.CUT || busy) null
        else Cover(old, if (old.mainSource()?.type in CAMERA_TYPES && !busy) cameraView.bitmap else null)
    }
    SideEffect { last[0] = scene }
    val progress = remember(trKey) { Animatable(0f) }
    var phase by remember(trKey) { mutableIntStateOf(if (cover == null) 0 else 1) }   // 0 = selesai
    val solid = transition == TransitionType.FADE_BLACK || transition == TransitionType.FLASH
    LaunchedEffect(trKey) {
        if (cover == null) return@LaunchedEffect
        val cameraChanged = main?.type in CAMERA_TYPES && main?.type != cover.scene.mainSource()?.type
        if (solid) {
            progress.animateTo(1f, tween(transitionMs / 2))
            phase = 2
            if (cameraChanged) delay(500)
            progress.animateTo(0f, tween(transitionMs / 2))
        } else {
            if (cameraChanged) delay(500)   // beri waktu kamera baru menyala
            progress.animateTo(1f, tween(transitionMs))
        }
        phase = 0
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        BoxWithConstraints(
            (if (portrait) Modifier.height(portraitHeight).aspectRatio(9f / 16f) else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                .clip(RoundedCornerShape(10.dp)).background(Color.Black)
        ) {
            val cw = maxWidth; val ch = maxHeight
            // ---- video utama: selalu memenuhi kanvas ----
            when {
                live != null -> LivePreview(live)
                main == null -> if (scene.usbSource() == null) Hint(tr("Belum ada sumber video.\nTambahkan Screen, Kamera, atau Webcam USB.", "No video source yet.\nAdd Screen, Camera, or USB Webcam."))
                main.type == SourceType.SCREEN -> {
                    val mw = main.w.coerceIn(0.05f, main.maxSize); val mh = main.h.coerceIn(0.05f, main.maxSize)
                    Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset(cw * main.x.coerceIn(main.xRange(mw)), ch * main.y.coerceIn(main.yRange(mh)))
                        .size(cw * mw, ch * mh)) { Cropped(main, cw * mw, ch * mh) { ScreenLayer(portrait, busy, interactive) } }
                }
                busy -> Hint(tr("Pratinjau kamera dimatikan\nsaat siaran berjalan", "Camera preview is off\nwhile streaming"))
                !hasCam -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Button({ askCam.launch(Manifest.permission.CAMERA) }) { Text(tr("Aktifkan pratinjau kamera", "Enable camera preview")) } }
                else -> Box(Modifier.offset(cw * main.x.coerceIn(0f, 0.95f), ch * main.y.coerceIn(0f, 0.95f))
                    .size(cw * main.w.coerceIn(0.05f, 1f), ch * main.h.coerceIn(0.05f, 1f))) {
                    VideoFrame(main, if (portrait) 9f / 16f else 16f / 9f) { CameraLayer(cameraView, main) }
                }
            }
            // Kotak geser/ubah ukuran untuk kamera HP dan layar HP (gambarnya sudah digambar di atas).
            if (interactive && main != null && (main.type in CAMERA_TYPES || main.type == SourceType.SCREEN)) key(main.id) {
                OverlayBox(main.copy(opacity = 1f), cw, ch, true, selected = marked?.contains(main.id) ?: (main.id == selectedId), onSelect,
                    { onUpdate(it.copy(opacity = main.opacity)) }, portrait = portrait, onTap = onTap, baked = true,
                    cropping = main.id == cropId, onGuide = { v, h -> guide = v to h }, selecting = marked != null)
            }
            // ---- overlay sesuai urutan layer ----
            val liveUsbId = scene.usbSource()?.id
            scene.sources.filter { it.visible && it.type !in MAIN_VIDEO_TYPES }.forEach { s ->
                key(s.id) {
                    // Webcam: 1 = tampil langsung, 2 = perlu izin kamera, 3 = dimatikan saat siaran, 0 = bukan webcam yang dipakai.
                    val usbMode = if (s.type != SourceType.CAMERA_USB || s.id != liveUsbId) 0 else if (busy) 3 else if (!hasCam) 2 else 1
                    OverlayBox(s, cw, ch, interactive, selected = marked?.contains(s.id) ?: (s.id == selectedId), onSelect, onUpdate,
                        // Saat siaran, widget sudah berjalan di layanan siaran; jangan dimuat dua kali.
                        showWidget = !busy, portrait = portrait, onTap = onTap, baked = live != null,
                        usbMode = usbMode, onAskCam = { askCam.launch(Manifest.permission.CAMERA) },
                        cropping = s.id == cropId, onGuide = { v, h -> guide = v to h }, selecting = marked != null)
                }
            }
            // Nama layer yang diketuk atau diseret, di bagian atas pratinjau.
            val names = if (!interactive) "" else scene.sources.filter { marked?.contains(it.id) ?: (it.id == selectedId) }
                .joinToString { it.name }
            if (names.isNotEmpty()) Text(if (marked != null) "${marked.size}: $names" else names,
                Modifier.align(Alignment.TopCenter).zIndex(3f).padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.7f), androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            // Garis bantu saat elemen yang diseret pas di tengah.
            if (guide.first) Box(Modifier.align(Alignment.Center).zIndex(2f).width(1.5.dp).fillMaxHeight().background(GUIDE_COLOR))
            if (guide.second) Box(Modifier.align(Alignment.Center).zIndex(2f).height(1.5.dp).fillMaxWidth().background(GUIDE_COLOR))
            // ---- lapisan transisi ----
            if (cover != null && phase == 1) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    val p = progress.value
                    when (transition) {
                        TransitionType.FADE, TransitionType.MOVE_ZOOM, TransitionType.MOVE_SPREAD, TransitionType.MOVE_SIDE,
                        TransitionType.MOVE_UP, TransitionType.MOVE_BOUNCE, TransitionType.MOVE_STAGGER -> alpha = 1f - p
                        TransitionType.SLIDE_LEFT -> translationX = -p * size.width
                        TransitionType.SLIDE_UP -> translationY = -p * size.height
                        TransitionType.ZOOM -> { scaleX = 1f + 0.6f * p; scaleY = scaleX; alpha = 1f - p }
                        else -> {}
                    }
                    Unit
                }.drawWithContent {
                    val shape = transition.wipeShape
                    if (shape < 0) drawContent()
                    else clipPath(remainingWipe(shape, progress.value, size.width, size.height)) { this@drawWithContent.drawContent() }
                }.background(Color.Black)) {
                    val old = cover.scene
                    val frame = cover.frame
                    if (frame != null) Image(frame.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Hint(if (old.mainSource()?.type == SourceType.SCREEN) tr("Layar HP", "Phone screen") else old.name)
                    old.sources.filter { it.visible && it.type !in MAIN_VIDEO_TYPES }.forEach { s ->
                        key(s.id) { OverlayBox(s, cw, ch, false, false, {}, {}) }
                    }
                }
            }
            if (solid && phase != 0) Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress.value }
                .background(if (transition == TransitionType.FLASH) Color.White else Color.Black))
        }
        // Kanvas potret menyisakan ruang di kiri-kanan, jadi tombolnya ditaruh di samping pratinjau.
        if (portrait && offState == null) PreviewToggle(true, Modifier.align(Alignment.TopEnd)) { setPreviewOff(true) }
    }
    // Kanvas lanskap memenuhi lebar layar, jadi tombolnya di bawah pratinjau.
    if (!portrait && offState == null) PreviewToggle(true, Modifier) { setPreviewOff(true) }
    }
}

/** Mata terbuka = pratinjau tampil, mata dicoret = pratinjau mati. */
@Composable
private fun PreviewToggle(on: Boolean, modifier: Modifier, onClick: () -> Unit) =
    IconButton(onClick, modifier.size(40.dp)) {
        Icon(if (on) Icons.Default.Visibility else Icons.Default.VisibilityOff,
            if (on) tr("Matikan pratinjau", "Turn off preview") else tr("Tampilkan pratinjau", "Show preview"), Modifier.size(24.dp),
            tint = if (on) BarsilColors.Cyan else BarsilColors.Muted)
    }

@Composable
private fun Hint(text: String) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Text(text, color = BarsilColors.Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
}

/** Latar pratinjau untuk scene Screen Capture: gambar layar yang diambil pengguna. */
@Composable
private fun ScreenLayer(portrait: Boolean, busy: Boolean, interactive: Boolean) {
    val ctx = LocalContext.current
    val frame by ScreenSnapshot.frame.collectAsState()
    val capturing by ScreenSnapshot.capturing.collectAsState()
    Box(Modifier.fillMaxSize()) {
        frame?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        when {
            busy -> if (frame == null) Hint(tr("Layar HP sedang disiarkan", "Phone screen is being streamed"))
            capturing -> Column(Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.8f)).padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr("Sekarang buka game atau aplikasi lain, tunggu 3 detik, lalu kembali.", "Now open a game or another app, wait 3 seconds, then come back."), color = Color.White,
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                // Saat bisa digeser, tombolnya ada di luar kotak supaya tidak tertutup area geser.
                if (!interactive) TextButton({ ScreenSnapshotService.stop(ctx) }) { Text(tr("BATAL", "CANCEL")) }
            }
            frame == null -> if (interactive) Box(Modifier.fillMaxSize().background(BarsilColors.Accent.copy(alpha = 0.2f))) {
                Hint(tr("Layar HP", "Phone screen"))
            } else Box(Modifier.align(Alignment.Center)) { ScreenShotButton(portrait) }
        }
    }
}

/** Tombol ambil gambar layar. Di tab Sources diletakkan di luar kotak pratinjau supaya tidak menutupi. */
@Composable
fun ScreenShotButton(portrait: Boolean) {
    val ctx = LocalContext.current
    val frame by ScreenSnapshot.frame.collectAsState()
    val capturing by ScreenSnapshot.capturing.collectAsState()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (r.resultCode == Activity.RESULT_OK && d != null) ScreenSnapshotService.start(ctx, r.resultCode, d, portrait)
    }
    if (capturing) OutlinedButton({ ScreenSnapshotService.stop(ctx) }) { Text(tr("BATAL AMBIL GAMBAR", "CANCEL SCREENSHOT")) }
    else OutlinedButton({
        ask.launch(ctx.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }) { Text(if (frame == null) tr("Ambil gambar layar", "Take screenshot") else tr("Ambil ulang", "Retake")) }
}

@Composable
private fun CameraLayer(view: PreviewView, src: Source) {
    val front = src.type == SourceType.CAMERA_FRONT
    val ctx = LocalContext.current
    // LUT digambar GPU; tanpa LUT cukup filter warna layer.
    val lutActive = lutEffect(view, src)
    LaunchedEffect(lutActive, src.brightness, src.contrast, src.saturation, src.warmth) {
        if (lutActive) view.setLayerType(View.LAYER_TYPE_NONE, null)
        else view.setLayerType(View.LAYER_TYPE_HARDWARE, colorPaint(src))
    }
    val owner = LocalLifecycleOwner.current
    val wide = src.ultraWide && !front
    val wideInfo = remember(wide) { if (wide) UltraWide.detect(ctx) else null }
    val probing by UltraWide.probing.collectAsState()
    DisposableEffect(front, owner, wide, probing) {
        if (probing) return@DisposableEffect onDispose {}
        val future = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        var disposed = false   // pratinjau bisa sudah ditutup sebelum kamera selesai disiapkan: jangan pasang kamera lagi
        future.addListener({
            runCatching {
                if (disposed) return@runCatching
                provider = future.get()
                val pv = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                provider?.unbindAll()
                val selector = when {
                    front -> CameraSelector.DEFAULT_FRONT_CAMERA
                    wideInfo?.cameraId != null -> wideCameraSelector(wideInfo.cameraId)
                    else -> CameraSelector.DEFAULT_BACK_CAMERA
                }
                val bound = runCatching { provider?.bindToLifecycle(owner, selector, pv) }.getOrNull()
                    ?: provider?.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, pv)   // lensa tidak bisa dibuka: kembali ke lensa utama
                if (wideInfo != null && wideInfo.cameraId == null) bound?.let { c ->
                    val min = c.cameraInfo.zoomState.value?.minZoomRatio ?: 1f
                    if (min < 1f) c.cameraControl.setZoomRatio(min)
                }
            }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { disposed = true; runCatching { provider?.unbindAll() } }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

@Composable
internal fun OverlayBox(
    s: Source, cw: androidx.compose.ui.unit.Dp, ch: androidx.compose.ui.unit.Dp,
    interactive: Boolean, selected: Boolean, onSelect: (String) -> Unit, onUpdate: (Source) -> Unit,
    showWidget: Boolean = false, portrait: Boolean = false, onTap: (String) -> Unit = {},
    usbMode: Int = 0, onAskCam: () -> Unit = {}, baked: Boolean = false,
    cropping: Boolean = false, onGuide: (Boolean, Boolean) -> Unit = { _, _ -> }, selecting: Boolean = false
) {
    val density = LocalDensity.current
    val appCtx = LocalContext.current
    var cur by remember(s) { mutableStateOf(s) }      // nilai lokal selama menggeser; disimpan saat dilepas
    val w = cur.w.coerceIn(0.05f, s.maxSize); val h = cur.h.coerceIn(0.05f, s.maxSize)
    val cwPx = with(density) { cw.toPx() }; val chPx = with(density) { ch.toPx() }

    var base = Modifier
        .zIndex(if (cropping) 1f else 0f)   // saat memotong, sisinya harus bisa disentuh walau tertutup layer lain
        .wrapContentSize(Alignment.TopStart, unbounded = true)
        .offset(cw * cur.x.coerceIn(s.xRange(w)), ch * cur.y.coerceIn(s.yRange(h)))
        .size(cw * w, ch * h)
        .alpha(cur.opacity.coerceIn(0.1f, 1f))
        .border(2.dp, if (!interactive || !selected || (s.locked && !selecting)) Color.Transparent else if (cropping) CROP_COLOR else BarsilColors.Cyan)
    if (interactive && selecting) {
        base = base.pointerInput(s.id) { detectTapGestures { onTap(s.id) } }
    } else if (interactive && !s.locked && !cropping) {
        base = base
            .pointerInput(s.id) { detectTapGestures { onTap(s.id) } }
            // Kunci memakai s (bukan s.id) supaya gestur selalu mengubah nilai terbaru setelah disimpan.
            .pointerInput(s, cwPx, chPx) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var moving = false
                    var travel = Offset.Zero
                    var pinch = 1f
                    var free = cur      // posisi sebenarnya mengikuti jari; yang ditampilkan boleh menempel ke tengah
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.isConsumed }) break      // sedang dipakai kotak pojok
                        var pan = event.calculatePan()
                        var zoom = event.calculateZoom()
                        if (!moving) {
                            travel += pan; pinch *= zoom
                            if (travel.getDistance() > viewConfiguration.touchSlop || pinch < 0.95f || pinch > 1.05f) {
                                moving = true; pan = travel; zoom = pinch
                                onSelect(s.id)
                            }
                        }
                        if (moving) {
                            free = free.moved(pan.x / cwPx, pan.y / chPx, zoom)
                            val near = 8.dp.toPx()
                            val fw = free.w.coerceIn(0.05f, s.maxSize); val fh = free.h.coerceIn(0.05f, s.maxSize)
                            val xr = s.xRange(fw); val yr = s.yRange(fh)
                            // Kotak yang tidak bisa digeser ke arah itu (selebar kanvas) tidak perlu garis bantu.
                            val v = xr.endInclusive - xr.start > 0.001f && abs(free.x + fw / 2 - 0.5f) * cwPx < near
                            val h2 = yr.endInclusive - yr.start > 0.001f && abs(free.y + fh / 2 - 0.5f) * chPx < near
                            cur = free.copy(x = if (v) (1f - fw) / 2 else free.x, y = if (h2) (1f - fh) / 2 else free.y)
                            onGuide(v, h2)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    onGuide(false, false)
                    if (moving) onUpdate(cur)
                }
            }
    }
    // Saat crop, ketukan di dalam kotak tidak boleh membatalkan pilihan.
    if (cropping) base = base.pointerInput(s.id) { detectTapGestures { } }
    Box(base) {
        // baked = gambar layer sudah ada di pratinjau siaran; kotak ini hanya untuk geser/ubah ukuran.
        if (!baked) Cropped(cur, cw * w, ch * h) { when (s.type) {
            SourceType.TEXT -> Text(s.text, color = Color.White, maxLines = 1, overflow = TextOverflow.Clip,
                fontSize = with(density) { (ch * h * 0.6f).toSp() })
            // showWidget = tidak sedang siaran: video boleh diputar di sini.
            SourceType.VIDEO -> if (showWidget && s.uri.isNotEmpty()) VideoLive(s) else VideoThumb(s)
            SourceType.CAMERA_USB -> when (usbMode) {
                1 -> UsbCameraLayer(cur)
                2 -> Box(Modifier.fillMaxSize(), Alignment.Center) { Button(onAskCam) { Text(tr("Aktifkan pratinjau webcam", "Enable webcam preview"), fontSize = 11.sp) } }
                else -> Box(Modifier.fillMaxSize().background(BarsilColors.Cyan.copy(alpha = 0.22f)), Alignment.Center) {
                    Text(if (usbMode == 3) tr("${s.name}\n(pratinjau mati saat siaran)", "${s.name}\n(preview off while streaming)") else s.name, fontSize = 11.sp, color = Color.White)
                }
            }
            SourceType.BROWSER -> {
                val url = normalizeWidgetUrl(s.uri)
                val live = url != null && showWidget
                if (url != null && showWidget) {
                    if (s.smooth) SmoothPreview(url, s, portrait) else key(url) { LiveWidget(url, s, portrait) }
                }
                // Label hanya muncul bila isi widget tidak bisa ditampilkan, supaya tidak menutupi alert.
                if (!live) Box(Modifier.fillMaxSize().background(BarsilColors.Cyan.copy(alpha = 0.22f)), Alignment.Center) {
                    Text(s.name, fontSize = 11.sp, color = Color.White)
                }
            }
            else -> {
                val bmp by produceState<Bitmap?>(previewCache.get(s.uri), s.uri) {
                    value = if (s.uri.isEmpty()) null else previewCache.get(s.uri)
                        ?: withContext(Dispatchers.IO) { loadPreviewBitmap(appCtx, s.uri) }?.also { previewCache.put(s.uri, it) }
                }
                bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                    ?: Box(Modifier.fillMaxSize().background(BarsilColors.Accent.copy(alpha = 0.3f)), Alignment.Center) {
                        Text(if (s.uri.isEmpty()) tr("${s.name}\n(pilih file)", "${s.name}\n(choose file)") else s.name, fontSize = 10.sp, color = Color.White)
                    }
            }
        } }
        if (interactive && cropping && !s.locked) {
            listOf(Alignment.CenterStart, Alignment.TopCenter, Alignment.CenterEnd, Alignment.BottomCenter).forEachIndexed { side, at ->
                val across = side % 2 == 0
                Box(Modifier.align(at).size(if (across) 28.dp else 56.dp, if (across) 56.dp else 28.dp)
                    .pointerInput(s, cwPx, chPx) {
                        detectDragGestures(onDragEnd = { onUpdate(cur) }) { change, drag ->
                            change.consume()
                            val d = if (across) drag.x / cwPx else drag.y / chPx
                            cur = cur.cropEdge(side, if (side < 2) d else -d)
                        }
                    }, at) {
                    Box(Modifier.size(if (across) 8.dp else 40.dp, if (across) 40.dp else 8.dp).background(CROP_COLOR))
                }
            }
        }
        if (interactive && selected && !s.locked && !cropping) {
            Box(Modifier.align(Alignment.BottomEnd).size(26.dp).background(BarsilColors.Cyan)
                .pointerInput(s, cwPx, chPx) {
                    detectDragGestures(onDragEnd = { onUpdate(cur) }) { change, drag ->
                        change.consume()
                        if (s.type == SourceType.SCREEN) {
                            // Persen lebar dan tinggi disamakan supaya layar tidak gepeng.
                            val old = cur.fullW.coerceIn(0.05f, s.maxSize)
                            val size = (old * (1f + (drag.x * cwPx + drag.y * chPx) * old / ((old * cwPx) * (old * cwPx) + (old * chPx) * (old * chPx))))
                                .coerceIn(0.2f, s.maxSize)
                            val nw = size * cur.keepW; val nh = size * cur.keepH
                            cur = cur.copy(w = nw, h = nh,
                                x = cur.x.coerceIn(s.xRange(nw)), y = cur.y.coerceIn(s.yRange(nh)))
                        } else if (s.type in IMAGE_TYPES) {
                            // Proporsional supaya gambar tidak gepeng: tarikan diproyeksikan ke diagonal kotak.
                            val ow = cur.w.coerceIn(0.05f, 1f); val oh = cur.h.coerceIn(0.05f, 1f)
                            val pw = ow * cwPx; val ph = oh * chPx
                            val hi = minOf((1f - cur.x.coerceIn(0f, 0.95f)) / ow, (1f - cur.y.coerceIn(0f, 0.95f)) / oh)
                            val lo = minOf(maxOf(0.05f / ow, 0.05f / oh), hi)
                            val k = (1f + (drag.x * pw + drag.y * ph) / (pw * pw + ph * ph)).coerceIn(lo, hi)
                            cur = cur.copy(w = ow * k, h = oh * k)
                        } else cur = cur.copy(
                            w = (cur.w + drag.x / cwPx).coerceIn(0.05f, 1f - cur.x.coerceIn(0f, 0.95f)),
                            h = (cur.h + drag.y / chPx).coerceIn(0.05f, 1f - cur.y.coerceIn(0f, 0.95f)))
                    }
                })
        }
    }
}

/**
 * Menampilkan hanya bagian yang tidak dipotong: isi digambar seukuran penuh lalu digeser di balik kotak [w] x [h].
 * Kamera memotong sendiri (lihat VideoFrame), jadi dilewati.
 */
@Composable
private fun Cropped(s: Source, w: Dp, h: Dp, content: @Composable () -> Unit) {
    if (!s.isCropped || !s.canCrop || s.type == SourceType.CAMERA_USB) { content(); return }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
            .offset(-(w / s.keepW) * s.cropL, -(h / s.keepH) * s.cropT)
            .size(w / s.keepW, h / s.keepH)) { content() }
    }
}

/** Gambar widget dari [PreviewWidgets]; widget-nya sendiri tetap berjalan walau layar ini ditutup. */
@Composable
private fun LiveWidget(url: String, s: Source, portrait: Boolean) {
    val frames by PreviewWidgets.frames.collectAsState()
    frames[PreviewWidgets.key(s, url, portrait)]?.let {
        Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
}

/** Geser sejauh (dx, dy) lalu perbesar [zoom] kali dari titik tengah; tetap di dalam kanvas. */
private fun Source.moved(dx: Float, dy: Float, zoom: Float): Source {
    val ow = w.coerceIn(0.05f, maxSize); val oh = h.coerceIn(0.05f, maxSize)
    val lo = maxOf(0.05f / ow, 0.05f / oh); val hi = minOf(maxSize / ow, maxSize / oh)
    val k = zoom.coerceIn(minOf(lo, hi), hi)
    val nw = (ow * k).coerceIn(0.05f, maxSize); val nh = (oh * k).coerceIn(0.05f, maxSize)
    return copy(w = nw, h = nh,
        x = (x + dx - (nw - ow) / 2).coerceIn(xRange(nw)),
        y = (y + dy - (nh - oh) / 2).coerceIn(yRange(nh)))
}

val IMAGE_TYPES = setOf(SourceType.IMAGE, SourceType.LOGO, SourceType.OVERLAY)

/** Rasio lebar/tinggi file gambar, atau null kalau tidak bisa dibaca. */
fun imageAspect(ctx: Context, uri: String): Float? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it, null, o) }
    if (o.outWidth > 0 && o.outHeight > 0) o.outWidth.toFloat() / o.outHeight else null
}.getOrNull()

/** Samakan bentuk kotak dengan rasio gambar di kanvas 9:16 / 16:9. Kotak terkunci tidak diubah. */
fun Source.fitRatio(image: Float, portrait: Boolean): Source {
    if (locked) return this
    val canvas = if (portrait) 9f / 16f else 16f / 9f
    var nw = w.coerceIn(0.05f, 1f)
    var nh = nw * canvas / image
    if (nh > 1f) { nh = 1f; nw = image / canvas }
    if (nh < 0.05f) { nh = 0.05f; nw = minOf(1f, nh * image / canvas) }
    return copy(w = nw, h = nh, x = x.coerceIn(0f, maxOf(0f, 1f - nw)), y = y.coerceIn(0f, maxOf(0f, 1f - nh)))
}

private val GUIDE_COLOR = Color(0xFFFF2D95)
private val CROP_COLOR = Color(0xFF35E06B)
private class Cover(val scene: Scene, val frame: Bitmap?)
private val CAMERA_TYPES = setOf(SourceType.CAMERA_FRONT, SourceType.CAMERA_BACK)
private val previewCache = LruCache<String, Bitmap>(8)

private fun loadPreviewBitmap(ctx: Context, uri: String): Bitmap? = runCatching {
    val u = Uri.parse(uri)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / sample > 800 || bounds.outHeight / sample > 800) sample *= 2
    ctx.contentResolver.openInputStream(u)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}.getOrNull()

/** Bagian scene lama yang belum tersapu, sama dengan bentuk di wipe_fragment.glsl. */
internal fun remainingWipe(shape: Int, p: Float, w: Float, h: Float): Path = Path().apply {
    fun polygon(vararg xy: Float) {
        moveTo(xy[0], xy[1])
        for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1])
        close()
    }
    if (p >= 1f) return@apply
    when (shape) {
        0 -> addRect(Rect(0f, 0f, w * (1f - p), h))
        1 -> addRect(Rect(w * p, 0f, w, h))
        2 -> addRect(Rect(0f, h * p, w, h))
        3 -> if (p < 0.5f) polygon(w * 2 * p, 0f, w, 0f, w, h, 0f, h, 0f, h * 2 * p)
             else polygon(w, h * (2 * p - 1), w, h, w * (2 * p - 1), h)
        4 -> {
            val r = hypot(w, h) / 2f * p
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, 0f, w, h))
            addOval(Rect(w / 2 - r, h / 2 - r, w / 2 + r, h / 2 + r))
        }
        5 -> {
            val r = hypot(w, h)
            moveTo(w / 2, h / 2)
            arcTo(Rect(w / 2 - r, h / 2 - r, w / 2 + r, h / 2 + r), -90f + 360f * p, 360f * (1f - p) - 0.01f, false)
            close()
        }
        else -> for (i in 0 until 8) addRect(Rect(w * (i + p) / 8f, 0f, w * (i + 1) / 8f, h))
    }
}

/** Pilih kamera belakang tertentu (lensa ultra lebar yang terdaftar sebagai kamera terpisah). */
@OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
private fun wideCameraSelector(id: String): CameraSelector = CameraSelector.Builder()
    .requireLensFacing(CameraSelector.LENS_FACING_BACK)
    .addCameraFilter { infos -> infos.filter { androidx.camera.camera2.interop.Camera2CameraInfo.from(it).cameraId == id } }
    .build()
