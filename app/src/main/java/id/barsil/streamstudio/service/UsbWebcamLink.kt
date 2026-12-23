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
        stopped = false
        seen = false; want = null; reopened = false; modeNote = ""
        restarts = 0; useDefault = false; wdGen++; queue = emptyList(); queueIdx = 0; frameGen++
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
        stopped = true; wdGen++; frameGen++
        main.removeCallbacks(scan)
        detach()
        runCatching { helper?.release() }
        helper = null
        opened = false
    }

    /** Satu pengaturan buka webcam. [size] null = mode bawaan library; [quirk] = perbaikan bandwidth UVC. */
    private class Pick(val size: Any?, val w: Int, val h: Int, val total: Int, val kind: String, val quirk: Boolean = true)
    private var want: Pick? = null
    /** Daftar pengaturan yang dicoba berurutan sampai ada gambar yang benar-benar masuk dari webcam. */
    private var queue: List<Pick> = emptyList()
    private var queueIdx = 0
    private var frameWatchOk = false
    private var frameGen = 0
    private var reopened = false
    private var modeNote = ""
    private var stopped = false
    /** Berapa kali pemulihan otomatis sudah dicoba, dan apakah kita menyerah memaksa mode 720p. */
    private var restarts = 0
    private var useDefault = false
    private var wdGen = 0

    /**
     * Library UVC memanggil buka/tutup kamera secara asinkron dan menelan semua error, jadi pada sebagian webcam
     * "buka ulang dengan mode pilihan" tidak pernah menghasilkan onCameraOpen dan layar macet di "Mengatur mode…".
     * Pengawas ini menunggu; kalau kamera belum terbuka sampai batas waktu, kita pulihkan sendiri.
     */
    private fun armWatchdog(ms: Long) {
        val g = ++wdGen
        main.postDelayed({
            if (g != wdGen || opened || helper == null || stopped) return@postDelayed
            recover()
        }, ms)
    }

    private fun tryNextMode() {
        val next = queue.getOrNull(queueIdx + 1)
        if (next == null) {
            onStatus(tr("Semua pengaturan sudah dicoba tapi tidak ada gambar masuk dari webcam.\nCoba kabel OTG lain, colok lewat hub berdaya, atau webcam lain.",
                "Every setting was tried but no frames came in from the webcam.\nTry another OTG cable, a powered hub, or another webcam."))
            return
        }
        queueIdx++
        want = next
        val label = if (next.size == null) tr("mode bawaan", "default mode") else "${next.w}x${next.h} ${next.kind}"
        restart(true, tr("Tidak ada gambar, mencoba $label…", "No picture, trying $label…"))
    }

    private fun recover() {
        restarts++
        when (restarts) {
            1 -> restart(true, tr("Webcam belum merespons, memulai ulang…", "The webcam did not respond, restarting…"))
            2 -> {
                useDefault = true   // mode 720p tidak bisa dibuka di webcam ini: pakai mode bawaan webcam
                restart(false, tr("Mode 720p gagal, memakai mode bawaan webcam…", "The 720p mode failed, using the webcam's default mode…"))
            }
            else -> onStatus(tr("Webcam tidak bisa dibuka.\nCabut dan colok lagi, atau coba kabel OTG/webcam lain.",
                "The webcam could not be opened.\nUnplug and replug it, or try another OTG cable/webcam."))
        }
    }

    /** Menutup seluruh koneksi webcam lalu memulainya dari awal. Surface tetap dipertahankan supaya gambar langsung tersambung lagi. */
    private fun restart(keepMode: Boolean, msg: String) {
        onStatus(msg)
        val keep = if (keepMode) want else null
        val s = surface
        main.removeCallbacks(scan)
        surface?.let { runCatching { helper?.removeSurface(it) } }
        runCatching { helper?.release() }
        helper = null; opened = false; seen = false
        surface = s
        main.postDelayed({
            if (stopped || helper != null) return@postDelayed
            want = keep
            modeNote = if (restarts > 0) "dimulai ulang" else modeNote
            helper = CameraHelper().also { it.setStateCallback(callback) }
            main.postDelayed(scan, 900)
        }, 800)
    }

    /**
     * Webcam murah sering menolak mode bawaan library (layar hitam tanpa error), dan tiap webcam punya mode yang
     * berhasil berbeda. Karena itu kita siapkan daftar urutan percobaan, dari yang paling diharapkan sampai yang
     * paling ringan; kalau tidak ada gambar masuk, urutan berikutnya dicoba otomatis. Semua panggilan ke library
     * lewat refleksi supaya tetap aman dibuild; bila gagal, daftar kosong dan mode bawaan library dipakai.
     */
    private fun pickModes(h: ICameraHelper): List<Pick> = runCatching {
        val list = h.javaClass.getMethod("getSupportedSizeList").invoke(h) as? List<*> ?: return@runCatching emptyList()
        fun num(o: Any, name: String): Int = runCatching {
            (o.javaClass.getMethod("get" + name.replaceFirstChar { it.uppercase() }).invoke(o) as Number).toInt()
        }.getOrElse { (o.javaClass.getField(name).get(o) as Number).toInt() }
        class M(val o: Any, val w: Int, val h: Int, val type: Int)
        val sizes = list.filterNotNull().map { o -> M(o, num(o, "width"), num(o, "height"), runCatching { num(o, "type") }.getOrDefault(-1)) }
            .filter { it.w > 0 && it.h > 0 }
        if (sizes.isEmpty()) return@runCatching emptyList()
        val total = sizes.map { it.w to it.h }.distinct().size
        fun kindOf(t: Int) = when (t) { 7 -> "MJPEG"; 5 -> "YUYV"; else -> "tipe $t" }
        // Jenis 7 = MJPEG (terkompresi). YUYV (jenis 5) mentah, jadi pada resolusi tinggi melebihi kecepatan USB 2.0 dan gambar hitam.
        val mjpeg = sizes.filter { it.type == 7 }
        val pool = mjpeg.ifEmpty { sizes }
        val limit = if (mjpeg.isNotEmpty()) 1280 * 720 else 640 * 480
        val best = pool.filter { it.w * it.h <= limit }.maxByOrNull { it.w * it.h } ?: pool.minByOrNull { it.w * it.h }!!
        val out = ArrayList<Pick>()
        val keys = HashSet<String>()
        fun add(m: M?, quirk: Boolean) {
            if (m == null) return
            if (keys.add("${m.w}x${m.h}t${m.type}q$quirk")) out += Pick(m.o, m.w, m.h, total, kindOf(m.type), quirk)
        }
        add(best, true)                                   // 1. pilihan utama
        add(best, false)                                  // 2. sama, tanpa perbaikan bandwidth
        if (keys.add("default")) out += Pick(null, 0, 0, total, "bawaan", false)   // 3. mode bawaan library
        add(sizes.filter { it.type == 7 && it.w * it.h <= 640 * 480 }.maxByOrNull { it.w * it.h }, false)   // 4. MJPEG kecil
        add(sizes.filter { it.type == 5 && it.w * it.h <= 640 * 480 }.maxByOrNull { it.w * it.h }, false)   // 5. YUYV kecil
        add(sizes.minByOrNull { it.w * it.h }, false)                                                      // 6. paling kecil
        out
    }.getOrDefault(emptyList())

    /** Parameter buka kamera: mode pilihan kita (bila sudah ada) dan perbaikan bandwidth untuk webcam resolusi tinggi. */
    private fun buildParam(): Any? = runCatching {
        val pc = Class.forName("com.serenegiant.usb.UVCParam")
        val quirk = runCatching { Class.forName("com.serenegiant.usb.UVCCamera").getField("UVC_QUIRK_FIX_BANDWIDTH").getInt(null) }.getOrDefault(0)
        val size = if (useDefault) null else want?.size
        val q = if (want?.quirk == false) 0 else quirk
        val viaCtor = if (size != null) runCatching {
            pc.constructors.first { it.parameterTypes.size == 2 && it.parameterTypes[0].isInstance(size) }.newInstance(size, q)
        }.getOrNull() else null
        viaCtor ?: pc.getConstructor().newInstance().also { p ->
            runCatching { pc.getMethod("setQuirks", Int::class.javaPrimitiveType).invoke(p, q) }
            if (size != null) runCatching { pc.methods.first { it.name == "setPreviewSize" && it.parameterTypes.size == 1 }.invoke(p, size) }
        }
    }.getOrNull()

    private fun openWithParam(h: ICameraHelper) {
        val p = buildParam()
        val m = p?.let { pr -> h.javaClass.methods.firstOrNull { it.name == "openCamera" && it.parameterTypes.size == 1 && it.parameterTypes[0].isInstance(pr) } }
        if (m != null && runCatching { m.invoke(h, p) }.isSuccess) return
        h.openCamera()
    }

    @Volatile private var frames = 0

    private fun watchFrames(h: ICameraHelper) {
        frameWatchOk = false
        runCatching {
            val cb = Class.forName("com.serenegiant.usb.IFrameCallback")
            val proxy = java.lang.reflect.Proxy.newProxyInstance(cb.classLoader, arrayOf(cb)) { _, m, _ -> if (m.name == "onFrame") frames++; null }
            val raw = runCatching { Class.forName("com.serenegiant.usb.UVCCamera").getField("PIXEL_FORMAT_RAW").getInt(null) }.getOrDefault(0)
            h.javaClass.methods.first { it.name == "setFrameCallback" && it.parameterTypes.size == 2 }.invoke(h, proxy, raw)
            frameWatchOk = true
        }
    }

    private fun applyWanted(h: ICameraHelper) {
        if (useDefault) return
        val sz = want?.size ?: return
        runCatching {
            h.javaClass.methods.first { it.name == "setPreviewSize" && it.parameterTypes.size == 1 && it.parameterTypes[0].isInstance(sz) }.invoke(h, sz)
        }
    }

    private fun nameOf(d: UsbDevice) = d.productName?.takeIf { it.isNotBlank() } ?: d.deviceName

    private val callback = object : ICameraHelper.StateCallback {
        override fun onAttach(device: UsbDevice) {
            seen = true
            onStatus(tr("Webcam terdeteksi: ${nameOf(device)}\nIzinkan akses USB bila diminta.", "Webcam detected: ${nameOf(device)}\nAllow USB access if asked."))
            helper?.selectDevice(device)
        }
        override fun onDeviceOpen(device: UsbDevice, isFirstOpen: Boolean) {
            onStatus(tr("Membuka ${nameOf(device)}…", "Opening ${nameOf(device)}…"))
            helper?.let { openWithParam(it) }
            armWatchdog(8000)
        }
        override fun onCameraOpen(device: UsbDevice) {
            val h = helper ?: return
            wdGen++   // kamera terbuka: batalkan pengawas
            if (want == null && !useDefault) {
                queue = pickModes(h); queueIdx = 0
                val pick = queue.firstOrNull()
                if (pick != null) {
                    want = pick
                    val cur = runCatching { h.previewSize }.getOrNull()
                    // Mode bawaan bukan yang kita mau: tutup lalu buka lagi dengan mode pilihan lewat parameter buka.
                    if (pick.size != null && (cur == null || cur.width != pick.w || cur.height != pick.h) && !reopened &&
                        runCatching { h.javaClass.getMethod("closeCamera").invoke(h) }.isSuccess) {
                        reopened = true
                        modeNote = "buka ulang"
                        onStatus(tr("Mengatur mode ${pick.w}x${pick.h}…", "Setting mode ${pick.w}x${pick.h}…"))
                        main.postDelayed({ helper?.let { openWithParam(it) } }, 600)
                        armWatchdog(4500)
                        return
                    }
                }
            }
            applyWanted(h)
            frames = 0
            watchFrames(h)
            h.startPreview()
            h.previewSize?.let { onSize(it.width, it.height) }
            opened = true
            surface?.let { runCatching { h.addSurface(it, false) } }
            onConnected(true)
            val now = h.previewSize?.let { "${it.width}x${it.height}" } ?: "?"
            val info = want?.let { if (it.size == null) "mode bawaan, percobaan ${queueIdx + 1}" else
                "dipilih ${it.w}x${it.h} ${it.kind} dari ${it.total} mode, percobaan ${queueIdx + 1}${if (modeNote.isNotEmpty()) ", $modeNote" else ""}" } ?: "mode bawaan"
            val head = tr("Webcam terhubung: ${nameOf(device)}\nMode: $now ($info)", "Webcam connected: ${nameOf(device)}\nMode: $now ($info)")
            onStatus(head)
            // Kalau 3 detik tidak ada satu gambar pun, coba pengaturan berikutnya (hanya bila penghitung gambar benar-benar terpasang).
            val fg = ++frameGen
            main.postDelayed({ if (fg == frameGen && opened && frameWatchOk && frames == 0) tryNextMode() }, 3000)
            // Hitung gambar yang benar-benar masuk dari webcam: membedakan "tidak ada gambar" dari "gambar ada tapi tidak tampil".
            for (sec in intArrayOf(2, 5)) main.postDelayed({
                if (opened) onStatus(head + "\n" + tr("Gambar masuk: $frames dalam $sec detik", "Frames received: $frames in $sec s"))
            }, sec * 1000L)
        }
        override fun onCameraClose(device: UsbDevice) {
            surface?.let { s -> runCatching { helper?.removeSurface(s) } }
            opened = false
            onConnected(false)
        }
        override fun onDeviceClose(device: UsbDevice) {}
        override fun onDetach(device: UsbDevice) {
            want = null; reopened = false; modeNote = ""
            restarts = 0; useDefault = false; wdGen++; queue = emptyList(); queueIdx = 0; frameGen++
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
