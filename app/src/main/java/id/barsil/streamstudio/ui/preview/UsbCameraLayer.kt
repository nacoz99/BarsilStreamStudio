package id.barsil.streamstudio.ui.preview

import android.hardware.usb.UsbDevice
import android.view.SurfaceHolder
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.herohan.uvcapp.CameraHelper
import com.herohan.uvcapp.ICameraHelper
import com.serenegiant.widget.AspectRatioSurfaceView
import id.barsil.streamstudio.ui.theme.BarsilColors

/**
 * Pratinjau webcam USB (UVC). Webcam dibuka saat layar ini tampil dan dilepas saat layar ditutup,
 * karena webcam hanya boleh dipakai satu pihak. Siaran memakainya lagi lewat StreamService.
 */
@Composable
fun UsbCameraLayer() {
    val ctx = LocalContext.current
    var status by remember { mutableStateOf("Menunggu webcam USB…\nColok webcam lewat kabel OTG.") }
    var connected by remember { mutableStateOf(false) }
    val view = remember { AspectRatioSurfaceView(ctx).apply { setAspectRatio(16, 9) } }

    DisposableEffect(Unit) {
        var helper: ICameraHelper? = null

        fun nameOf(d: UsbDevice) = d.productName?.takeIf { it.isNotBlank() } ?: d.deviceName

        val surfaceCb = object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                runCatching { helper?.takeIf { it.isCameraOpened }?.addSurface(holder.surface, false) }
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                runCatching { helper?.removeSurface(holder.surface) }
            }
        }
        view.holder.addCallback(surfaceCb)

        val stateCb = object : ICameraHelper.StateCallback {
            override fun onAttach(device: UsbDevice) {
                status = "Webcam terdeteksi: ${nameOf(device)}\nIzinkan akses USB bila diminta."
                helper?.selectDevice(device)
            }
            override fun onDeviceOpen(device: UsbDevice, isFirstOpen: Boolean) {
                status = "Membuka ${nameOf(device)}…"
                helper?.openCamera()
            }
            override fun onCameraOpen(device: UsbDevice) {
                val h = helper ?: return
                h.startPreview()
                h.previewSize?.let { s -> view.post { view.setAspectRatio(s.width, s.height) } }
                h.addSurface(view.holder.surface, false)
                connected = true
                status = "Webcam terhubung: ${nameOf(device)}"
            }
            override fun onCameraClose(device: UsbDevice) {
                runCatching { helper?.removeSurface(view.holder.surface) }
                connected = false
            }
            override fun onDeviceClose(device: UsbDevice) {}
            override fun onDetach(device: UsbDevice) {
                connected = false
                status = "Webcam dicabut.\nColok lagi lewat kabel OTG."
            }
            override fun onCancel(device: UsbDevice) {
                connected = false
                status = "Izin USB ditolak.\nCabut dan colok lagi webcam, lalu pilih Izinkan."
            }
        }
        helper = CameraHelper().also { it.setStateCallback(stateCb) }

        onDispose {
            view.holder.removeCallback(surfaceCb)
            runCatching { helper?.release() }
            helper = null
        }
    }

    Box(Modifier.fillMaxSize(), Alignment.Center) {
        AndroidView({ view })   // ukuran mengikuti rasio webcam, diletakkan di tengah
        if (!connected) Text(status, Modifier.padding(16.dp), color = BarsilColors.Muted,
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}
