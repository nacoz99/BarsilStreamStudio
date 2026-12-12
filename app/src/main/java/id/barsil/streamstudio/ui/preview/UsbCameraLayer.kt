package id.barsil.streamstudio.ui.preview

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import id.barsil.streamstudio.data.Luts
import id.barsil.streamstudio.data.Source
import id.barsil.streamstudio.service.UsbWebcamLink
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Pratinjau webcam USB (UVC) di dalam kotak layer. Webcam dibuka saat layer ini tampil dan dilepas saat ditutup,
 * karena webcam hanya boleh dipakai satu pihak. Warna, rotasi, dan cermin ikut terlihat; LUT dihitung di CPU
 * pada gambar kecil, jadi hanya perkiraan dari tampilan di siaran.
 */
@Composable
fun UsbCameraLayer(src: Source) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    var status by remember { mutableStateOf("Menunggu webcam USB…\nColok webcam lewat kabel OTG.") }
    var connected by remember { mutableStateOf(false) }
    var camAspect by remember { mutableFloatStateOf(16f / 9f) }
    var processed by remember { mutableStateOf<Bitmap?>(null) }
    val view = remember { TextureView(ctx) }
    val link = remember { UsbWebcamLink(ctx.applicationContext) }
    val latest by rememberUpdatedState(src)

    DisposableEffect(Unit) {
        var surface: Surface? = null
        link.onStatus = { status = it }
        link.onConnected = { connected = it }
        link.onSize = { w, h -> if (w > 0 && h > 0) camAspect = w.toFloat() / h }
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                surface?.release()
                surface = Surface(st).also { link.attach(it) }
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                link.detach(); surface?.release(); surface = null
                return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
        view.surfaceTexture?.let { st -> if (view.isAvailable) surface = Surface(st).also { link.attach(it) } }
        link.start()
        onDispose {
            view.surfaceTextureListener = null
            link.stop()
            surface?.release(); surface = null
        }
    }

    // Koreksi warna lewat filter warna layer (cepat, tanpa CPU).
    val colorKey = listOf(src.brightness, src.contrast, src.saturation, src.warmth)
    LaunchedEffect(colorKey) {
        view.setLayerPaint(colorPaint(src))
    }

    // LUT: ambil gambar kecil, terapkan di CPU, tampilkan di atas pratinjau.
    val lutOn = src.lut.isNotEmpty() && src.lutStrength > 0f
    LaunchedEffect(src.lut, lutOn, connected) {
        if (!lutOn || !connected) { processed = null; return@LaunchedEffect }
        val lut = withContext(Dispatchers.IO) { Luts.load(ctx, src.lut) }
        if (lut == null) { processed = null; return@LaunchedEffect }
        while (isActive) {
            val bh = (320f / camAspect).toInt().coerceAtLeast(2)
            val frame = view.getBitmap(320, bh)
            if (frame != null) processed = withContext(Dispatchers.Default) { Luts.applyCpu(frame, latest, lut) }
            delay(120)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), Alignment.Center) {
        val cw = constraints.maxWidth.toFloat(); val ch = constraints.maxHeight.toFloat()
        val rot = ((src.rotation % 360) + 360) % 360
        val odd = rot % 180 != 0
        val disp = if (odd) 1f / camAspect else camAspect            // rasio gambar setelah diputar
        val dw = if (cw / ch > disp) cw else ch * disp               // menutupi kotak penuh (dipotong, tidak melar)
        val dh = if (cw / ch > disp) cw / disp else ch
        val vw = if (odd) dh else dw; val vh = if (odd) dw else dh   // ukuran tampilan sebelum diputar
        if (cw > 0f && ch > 0f) Box(Modifier
            .requiredSize(with(density) { vw.toDp() }, with(density) { vh.toDp() })
            .graphicsLayer {
                rotationZ = rot.toFloat()
                scaleX = if (src.mirror) -1f else 1f
                scaleY = if (src.flipV) -1f else 1f
            }) {
            AndroidView({ view }, Modifier.fillMaxSize())
            processed?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        }
        if (!connected) Text(status, Modifier.padding(8.dp), color = BarsilColors.Muted,
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

/** Filter warna (kecerahan, kontras, saturasi, suhu) untuk pratinjau, sama dengan rumus shader siaran. */
internal fun colorPaint(src: Source): Paint {
    val c = src.contrast
    val t = (c * src.brightness + 0.5f * (1f - c)) * 255f
    val m = ColorMatrix(floatArrayOf(
        c, 0f, 0f, 0f, t,
        0f, c, 0f, 0f, t,
        0f, 0f, c, 0f, t,
        0f, 0f, 0f, 1f, 0f))
    m.postConcat(ColorMatrix().apply { setSaturation(src.saturation) })
    val w = src.warmth * 25.5f
    m.postConcat(ColorMatrix(floatArrayOf(
        1f, 0f, 0f, 0f, w,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, -w,
        0f, 0f, 0f, 1f, 0f)))
    return Paint().apply { colorFilter = ColorMatrixColorFilter(m) }
}
