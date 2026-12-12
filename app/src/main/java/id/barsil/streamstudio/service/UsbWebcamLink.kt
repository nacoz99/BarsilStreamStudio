package id.barsil.streamstudio.service

import android.hardware.usb.UsbDevice
import android.view.Surface
import com.herohan.uvcapp.CameraHelper
import com.herohan.uvcapp.ICameraHelper

/**
 * Membuka webcam USB (UVC) dan mengalirkan gambarnya ke sebuah Surface. Dipakai oleh pratinjau dan siaran.
 * Surface boleh diganti kapan saja; pemilik Surface yang melepasnya setelah [detach].
 * Semua fungsi dipanggil dari thread utama.
 */
class UsbWebcamLink {
    var onStatus: (String) -> Unit = {}
    var onConnected: (Boolean) -> Unit = {}
    var onSize: (Int, Int) -> Unit = { _, _ -> }

    private var helper: ICameraHelper? = null
    private var surface: Surface? = null
    private var opened = false

    val isStarted get() = helper != null

    fun start() {
        if (helper != null) return
        helper = CameraHelper().also { it.setStateCallback(callback) }
    }

    fun attach(s: Surface) {
        detach()
        surface = s
        if (opened) runCatching { helper?.addSurface(s, false) }
    }

    fun detach() {
        surface?.let { s -> runCatching { helper?.removeSurface(s) } }
        surface = null
    }

    fun stop() {
        detach()
        runCatching { helper?.release() }
        helper = null
        opened = false
    }

    private fun nameOf(d: UsbDevice) = d.productName?.takeIf { it.isNotBlank() } ?: d.deviceName

    private val callback = object : ICameraHelper.StateCallback {
        override fun onAttach(device: UsbDevice) {
            onStatus("Webcam terdeteksi: ${nameOf(device)}\nIzinkan akses USB bila diminta.")
            helper?.selectDevice(device)
        }
        override fun onDeviceOpen(device: UsbDevice, isFirstOpen: Boolean) {
            onStatus("Membuka ${nameOf(device)}…")
            helper?.openCamera()
        }
        override fun onCameraOpen(device: UsbDevice) {
            val h = helper ?: return
            h.startPreview()
            h.previewSize?.let { onSize(it.width, it.height) }
            opened = true
            surface?.let { runCatching { h.addSurface(it, false) } }
            onConnected(true)
            onStatus("Webcam terhubung: ${nameOf(device)}")
        }
        override fun onCameraClose(device: UsbDevice) {
            surface?.let { s -> runCatching { helper?.removeSurface(s) } }
            opened = false
            onConnected(false)
        }
        override fun onDeviceClose(device: UsbDevice) {}
        override fun onDetach(device: UsbDevice) {
            opened = false
            onConnected(false)
            onStatus("Webcam dicabut.\nColok lagi lewat kabel OTG.")
        }
        override fun onCancel(device: UsbDevice) {
            onConnected(false)
            onStatus("Izin USB ditolak.\nCabut dan colok lagi webcam, lalu pilih Izinkan.")
        }
    }
}
