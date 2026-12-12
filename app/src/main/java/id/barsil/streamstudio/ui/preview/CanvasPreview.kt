package id.barsil.streamstudio.ui.preview

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pratinjau kanvas siaran. Kamera tampil asli (bila izin diberikan dan tidak sedang siaran);
 * layar HP tidak bisa dipratinjau. Overlay (gambar/logo/teks) tampil sungguhan.
 * Saat interactive: ketuk untuk memilih, geser untuk memindah, tarik kotak pojok untuk mengubah ukuran.
 */
@Composable
fun CanvasPreview(
    scene: Scene, portrait: Boolean, busy: Boolean,
    interactive: Boolean = false, selectedId: String? = null,
    onSelect: (String) -> Unit = {}, onUpdate: (Source) -> Unit = {}
) {
    val ctx = LocalContext.current
    var hasCam by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val askCam = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCam = it }
    val main = scene.mainSource()

    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        BoxWithConstraints(
            (if (portrait) Modifier.height(300.dp).aspectRatio(9f / 16f) else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                .clip(RoundedCornerShape(10.dp)).background(Color.Black)
        ) {
            val cw = maxWidth; val ch = maxHeight
            // ---- video utama: selalu memenuhi kanvas ----
            when {
                main == null -> Hint("Belum ada sumber video.\nTambahkan Screen atau Kamera.")
                main.type == SourceType.SCREEN -> Hint("Layar HP\n(tampil di siaran, tidak bisa dipratinjau)")
                busy -> Hint("Pratinjau kamera dimatikan\nsaat siaran berjalan")
                !hasCam -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Button({ askCam.launch(Manifest.permission.CAMERA) }) { Text("Aktifkan pratinjau kamera") } }
                else -> CameraLayer(main.type == SourceType.CAMERA_FRONT)
            }
            // ---- overlay sesuai urutan layer ----
            scene.sources.filter { it.visible && it.type !in MAIN_VIDEO_TYPES }.forEach { s ->
                key(s.id) {
                    OverlayBox(s, cw, ch, interactive, selected = s.id == selectedId, onSelect, onUpdate)
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Text(text, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun CameraLayer(front: Boolean) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    DisposableEffect(front, owner) {
        val future = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            runCatching {
                provider = future.get()
                val pv = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                provider?.unbindAll()
                provider?.bindToLifecycle(owner,
                    if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, pv)
            }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { runCatching { provider?.unbindAll() } }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

@Composable
private fun OverlayBox(
    s: Source, cw: androidx.compose.ui.unit.Dp, ch: androidx.compose.ui.unit.Dp,
    interactive: Boolean, selected: Boolean, onSelect: (String) -> Unit, onUpdate: (Source) -> Unit
) {
    val density = LocalDensity.current
    val appCtx = LocalContext.current
    var cur by remember(s) { mutableStateOf(s) }      // nilai lokal selama menggeser; disimpan saat dilepas
    val w = cur.w.coerceIn(0.05f, 1f); val h = cur.h.coerceIn(0.05f, 1f)
    val color = if (selected) BarsilColors.Cyan else BarsilColors.Accent
    val cwPx = with(density) { cw.toPx() }; val chPx = with(density) { ch.toPx() }

    var base = Modifier
        .offset(cw * cur.x.coerceIn(0f, 1f - w), ch * cur.y.coerceIn(0f, 1f - h))
        .size(cw * w, ch * h)
        .alpha(cur.opacity.coerceIn(0.1f, 1f))
        .border(if (selected) 2.dp else 1.dp, if (interactive) color else Color.Transparent)
    if (interactive) {
        base = base
            .pointerInput(s.id) { detectTapGestures { onSelect(s.id) } }
            .pointerInput(s.id, cwPx, chPx) {
                detectDragGestures(onDragStart = { onSelect(s.id) }, onDragEnd = { onUpdate(cur) }) { change, drag ->
                    change.consume()
                    cur = cur.copy(
                        x = (cur.x + drag.x / cwPx).coerceIn(0f, 1f - cur.w.coerceIn(0.05f, 1f)),
                        y = (cur.y + drag.y / chPx).coerceIn(0f, 1f - cur.h.coerceIn(0.05f, 1f)))
                }
            }
    }
    Box(base) {
        when (s.type) {
            SourceType.TEXT -> Text(s.text, color = Color.White, maxLines = 1, overflow = TextOverflow.Clip,
                fontSize = with(density) { (ch * h * 0.6f).toSp() })
            SourceType.VIDEO -> Hint("Video\n(belum didukung di siaran)")
            SourceType.BROWSER -> Box(Modifier.fillMaxSize().background(BarsilColors.Cyan.copy(alpha = 0.22f)), Alignment.Center) {
                Text("🔔 ${s.name}", fontSize = 11.sp, color = Color.White)
            }
            else -> {
                val bmp by produceState<Bitmap?>(null, s.uri) {
                    value = if (s.uri.isEmpty()) null else withContext(Dispatchers.IO) { loadPreviewBitmap(appCtx, s.uri) }
                }
                bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                    ?: Box(Modifier.fillMaxSize().background(BarsilColors.Accent.copy(alpha = 0.3f)), Alignment.Center) {
                        Text(if (s.uri.isEmpty()) "${s.name}\n(pilih file)" else s.name, fontSize = 10.sp, color = Color.White)
                    }
            }
        }
        if (interactive && selected) {
            Box(Modifier.align(Alignment.BottomEnd).size(26.dp).background(BarsilColors.Cyan)
                .pointerInput(s.id, cwPx, chPx) {
                    detectDragGestures(onDragEnd = { onUpdate(cur) }) { change, drag ->
                        change.consume()
                        cur = cur.copy(
                            w = (cur.w + drag.x / cwPx).coerceIn(0.05f, 1f - cur.x.coerceIn(0f, 0.95f)),
                            h = (cur.h + drag.y / chPx).coerceIn(0.05f, 1f - cur.y.coerceIn(0f, 0.95f)))
                    }
                })
        }
    }
}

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
