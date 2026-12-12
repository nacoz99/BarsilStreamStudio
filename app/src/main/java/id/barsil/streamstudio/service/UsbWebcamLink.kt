package id.barsil.streamstudio.service

import android.hardware.usb.UsbDevice
import android.os.Handler
import android.os.Looper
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
    private var seen = false
    private val main = Handler(Looper.getMainLooper())

    /**
     * Library UVC hanya memberi tahu perangkat yang baru dicolok. Webcam yang sudah terpasang sebelum layar ini
     * dibuka tidak dilaporkan lagi, jadi kalau belum ada kabar kita cari sendiri di daftar perangkat USB.
     */
    private val scan = Runnable {
        val h = helper ?: return@Runnable
        if (seen || opened) return@Runnable
        val list = runCatching { h.deviceList }.getOrNull().orEmpty()
        val dev = list.firstOrNull { d ->
            d.deviceClass == 14 || (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == 14 }
        } ?: list.firstOrNull()
        if (dev == null) onStatus("Tidak ada webcam USB terbaca.\nPeriksa kabel OTG, lalu cabut dan colok lagi.")
        else { onStatus("Webcam terdeteksi: ${nameOf(dev)}\nIzinkan akses USB bila diminta."); seen = true; h.selectDevice(dev) }
    }

    val isStarted get() = helper != null

    fun start() {
        if (helper != null) return
        seen = false
        helper = CameraHelper().also { it.setStateCallback(callback) }
        main.postDelayed(scan, 900)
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
        main.removeCallbacks(scan)
        detach()
        runCatching { helper?.release() }
        helper = null
        opened = false
    }

    private fun nameOf(d: UsbDevice) = d.productName?.takeIf { it.isNotBlank() } ?: d.deviceName

    private val callback = object : ICameraHelper.StateCallback {
        override fun onAttach(device: UsbDevice) {
            seen = true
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
