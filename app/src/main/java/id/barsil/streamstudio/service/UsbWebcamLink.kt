package id.barsil.streamstudio.service

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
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
class UsbWebcamLink(private val ctx: Context) {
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
    private val scan = object : Runnable {
        override fun run() {
            val h = helper ?: return
            if (seen || opened) return
            val all = runCatching { (ctx.getSystemService(Context.USB_SERVICE) as UsbManager).deviceList.values.toList() }
                .getOrDefault(emptyList())
            val cam = all.firstOrNull { d ->
                d.deviceClass == 14 || d.deviceClass == 239 ||
                    (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == 14 }
            }
            when {
                cam != null -> {
                    onStatus("Webcam terdeteksi: ${nameOf(cam)}\nIzinkan akses USB bila diminta.")
                    seen = true; h.selectDevice(cam); return
                }
                all.isEmpty() -> onStatus("HP tidak melihat perangkat USB apa pun.\nPeriksa kabel OTG, aktifkan OTG di pengaturan HP, lalu cabut dan colok lagi.")
                else -> onStatus("Perangkat USB terbaca tapi bukan webcam UVC:\n" +
                    all.joinToString("\n") { "${nameOf(it)} (kelas ${it.deviceClass})" })
            }
            main.postDelayed(this, 2000)   // coba lagi, siapa tahu webcam baru dicolok
        }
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
