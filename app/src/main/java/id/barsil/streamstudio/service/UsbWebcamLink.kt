package id.barsil.streamstudio.service

import id.barsil.streamstudio.data.tr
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
                    onStatus(tr("Webcam terdeteksi: ${nameOf(cam)}\nIzinkan akses USB bila diminta.", "Webcam detected: ${nameOf(cam)}\nAllow USB access if asked."))
                    seen = true; h.selectDevice(cam); return
                }
                all.isEmpty() -> onStatus(tr("HP tidak melihat perangkat USB apa pun.\nPeriksa kabel OTG, aktifkan OTG di pengaturan HP, lalu cabut dan colok lagi.", "The phone sees no USB device.\nCheck the OTG cable, enable OTG in phone settings, then unplug and replug."))
                else -> onStatus(tr("Perangkat USB terbaca tapi bukan webcam UVC:\n", "A USB device was found but it is not a UVC webcam:\n") +
                    all.joinToString("\n") { tr("${nameOf(it)} (kelas ${it.deviceClass})", "${nameOf(it)} (class ${it.deviceClass})") })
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

    /**
     * Webcam 2K murah sering menolak mode bawaan library (layar hitam tanpa error). Pilih mode yang pasti ringan,
     * yaitu yang terbesar sampai 1280x720, sebelum pratinjau dimulai. Dipanggil lewat refleksi supaya aplikasi tetap
     * aman dibuild dan jalan walau nama fungsi library berbeda; bila gagal, mode bawaan library dipakai.
     */
    private fun chooseMode(h: ICameraHelper): String = runCatching {
        val list = h.javaClass.getMethod("getSupportedSizeList").invoke(h) as? List<*> ?: return@runCatching "mode bawaan"
        fun num(o: Any, name: String): Int = runCatching {
            (o.javaClass.getMethod("get" + name.replaceFirstChar { it.uppercase() }).invoke(o) as Number).toInt()
        }.getOrElse { (o.javaClass.getField(name).get(o) as Number).toInt() }
        val sizes = list.filterNotNull().map { Triple(it, num(it, "width"), num(it, "height")) }.filter { it.second > 0 && it.third > 0 }
        if (sizes.isEmpty()) return@runCatching "mode bawaan"
        val limit = 1280 * 720
        val pick = sizes.filter { it.second * it.third <= limit }.maxByOrNull { it.second * it.third }
            ?: sizes.minByOrNull { it.second * it.third }!!
        val setter = h.javaClass.methods.firstOrNull { it.name == "setPreviewSize" && it.parameterTypes.size == 1 && it.parameterTypes[0].isInstance(pick.first) }
            ?: return@runCatching "mode bawaan"
        setter.invoke(h, pick.first)
        "dipilih dari ${sizes.map { it.second to it.third }.distinct().size} mode"
    }.getOrElse { "mode bawaan" }

    private fun nameOf(d: UsbDevice) = d.productName?.takeIf { it.isNotBlank() } ?: d.deviceName

    private val callback = object : ICameraHelper.StateCallback {
        override fun onAttach(device: UsbDevice) {
            seen = true
            onStatus(tr("Webcam terdeteksi: ${nameOf(device)}\nIzinkan akses USB bila diminta.", "Webcam detected: ${nameOf(device)}\nAllow USB access if asked."))
            helper?.selectDevice(device)
        }
        override fun onDeviceOpen(device: UsbDevice, isFirstOpen: Boolean) {
            onStatus(tr("Membuka ${nameOf(device)}…", "Opening ${nameOf(device)}…"))
            helper?.openCamera()
        }
        override fun onCameraOpen(device: UsbDevice) {
            val h = helper ?: return
            val mode = chooseMode(h)
            h.startPreview()
            h.previewSize?.let { onSize(it.width, it.height) }
            opened = true
            surface?.let { runCatching { h.addSurface(it, false) } }
            onConnected(true)
            val now = h.previewSize?.let { "${it.width}x${it.height}" } ?: "?"
            onStatus(tr("Webcam terhubung: ${nameOf(device)}\nMode: $now ($mode)", "Webcam connected: ${nameOf(device)}\nMode: $now ($mode)"))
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
            onStatus(tr("Webcam dicabut.\nColok lagi lewat kabel OTG.", "Webcam unplugged.\nPlug it back in with the OTG cable."))
        }
        override fun onCancel(device: UsbDevice) {
            onConnected(false)
            onStatus(tr("Izin USB ditolak.\nCabut dan colok lagi webcam, lalu pilih Izinkan.", "USB permission denied.\nUnplug and replug the webcam, then tap Allow."))
        }
    }
}
