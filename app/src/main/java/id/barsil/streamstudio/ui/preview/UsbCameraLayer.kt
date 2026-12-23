package id.barsil.streamstudio.ui.preview

import id.barsil.streamstudio.data.tr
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
    var status by remember { mutableStateOf(tr("Menunggu webcam USB…\nColok webcam lewat kabel OTG.", "Waiting for USB webcam…\nPlug it in with an OTG cable.")) }
    var connected by remember { mutableStateOf(false) }
    var camAspect by remember { mutableFloatStateOf(16f / 9f) }
    val view = remember { TextureView(ctx) }
    val link = remember { UsbWebcamLink(ctx.applicationContext) }

    var showInfo by remember { mutableStateOf(false) }
    LaunchedEffect(connected) { if (connected) { showInfo = true; delay(14000); showInfo = false } else showInfo = false }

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

    // LUT digambar GPU; tanpa LUT cukup filter warna layer.
    val lutActive = lutEffect(view, src)
    LaunchedEffect(lutActive, src.brightness, src.contrast, src.saturation, src.warmth) {
        view.setLayerPaint(if (lutActive) null else colorPaint(src))
    }

    Box(Modifier.fillMaxSize(), Alignment.Center) {
        VideoFrame(src, camAspect) { AndroidView({ view }, Modifier.fillMaxSize()) }
        if (!connected || showInfo) Text(status, Modifier.padding(8.dp), color = BarsilColors.Muted,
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
