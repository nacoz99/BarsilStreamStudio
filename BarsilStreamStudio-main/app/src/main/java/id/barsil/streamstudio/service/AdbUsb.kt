package id.barsil.streamstudio.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.*
import android.os.SystemClock
import android.util.Base64
import androidx.core.content.ContextCompat
import id.barsil.streamstudio.data.tr
import kotlinx.coroutines.*
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.*
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import kotlin.coroutines.resume

/** Tahap 1 mirroring lewat kabel: menyambung ke HP Android lain dengan protokol ADB (USB debugging). */
object AdbUsb {
    private const val CNXN = 0x4e584e43
    private const val AUTH = 0x48545541
    private const val OPEN = 0x4e45504f
    private const val OKAY = 0x59414b4f
    private const val WRTE = 0x45545257
    private const val CLSE = 0x45534c43
    private const val ACTION = "id.barsil.streamstudio.ADB_USB"

    private class Msg(val cmd: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private fun adbInterface(d: UsbDevice) = (0 until d.interfaceCount).map { d.getInterface(it) }
        .firstOrNull { it.interfaceClass == 0xff && it.interfaceSubclass == 0x42 && it.interfaceProtocol == 1 }

    /** Mengembalikan keterangan untuk ditampilkan. [status] melaporkan langkah yang sedang berjalan. */
    suspend fun test(ctx: Context, status: (String) -> Unit): String {
        val usb = ctx.getSystemService(UsbManager::class.java)
        val dev = usb.deviceList.values.firstOrNull { adbInterface(it) != null }
            ?: return tr("HP sumber tidak terbaca. Nyalakan USB debugging di HP sumber, pasang adaptor OTG di HP INI, lalu cabut-colok kabelnya.",
                "Source phone not found. Turn on USB debugging on it, put the OTG adapter on THIS phone, then replug the cable.")
        if (!usb.hasPermission(dev)) {
            status(tr("Izinkan akses USB…", "Allow USB access…"))
            if (!permission(ctx, usb, dev)) return tr("Izin USB ditolak.", "USB permission denied.")
        }
        return withContext(Dispatchers.IO) {
            runCatching { talk(ctx, usb, dev, status) }.getOrElse { tr("Gagal: ", "Failed: ") + (it.message ?: it.javaClass.simpleName) }
        }
    }

    private suspend fun permission(ctx: Context, usb: UsbManager, dev: UsbDevice): Boolean = suspendCancellableCoroutine { cont ->
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                runCatching { ctx.unregisterReceiver(this) }
                if (cont.isActive) cont.resume(usb.hasPermission(dev))
            }
        }
        ContextCompat.registerReceiver(ctx, receiver, IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        cont.invokeOnCancellation { runCatching { ctx.unregisterReceiver(receiver) } }
        val flags = if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        usb.requestPermission(dev, PendingIntent.getBroadcast(ctx, 0, Intent(ACTION).setPackage(ctx.packageName), flags))
    }

    private fun talk(ctx: Context, usb: UsbManager, dev: UsbDevice, status: (String) -> Unit): String {
        val face = adbInterface(dev)!!
        val ends = (0 until face.endpointCount).map { face.getEndpoint(it) }
        val input = ends.first { it.direction == UsbConstants.USB_DIR_IN }
        val output = ends.first { it.direction == UsbConstants.USB_DIR_OUT }
        val link = usb.openDevice(dev) ?: error(tr("USB tidak bisa dibuka", "Cannot open USB"))
        try {
            check(link.claimInterface(face, true)) { tr("USB sedang dipakai aplikasi lain", "USB is in use") }

            fun write(bytes: ByteArray) {
                if (bytes.isNotEmpty()) check(link.bulkTransfer(output, bytes, bytes.size, 3000) == bytes.size) { "USB write" }
            }
            fun send(cmd: Int, a0: Int, a1: Int, data: ByteArray) {
                val head = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
                head.putInt(cmd).putInt(a0).putInt(a1).putInt(data.size)
                    .putInt(data.sumOf { it.toInt() and 0xff }).putInt(cmd.inv())
                write(head.array()); write(data)
            }
            fun read(size: Int, until: Long): ByteArray {
                val out = ByteArray(size); var got = 0
                val chunk = ByteArray(16384)
                while (got < size) {
                    val n = link.bulkTransfer(input, chunk, chunk.size, 500)
                    if (n > 0) { System.arraycopy(chunk, 0, out, got, minOf(n, size - got)); got += n }
                    else check(SystemClock.uptimeMillis() < until) { tr("HP sumber tidak menjawab", "Source phone did not answer") }
                }
                return out
            }
            fun receive(wait: Long = 5000): Msg {
                val until = SystemClock.uptimeMillis() + wait
                val h = ByteBuffer.wrap(read(24, until)).order(ByteOrder.LITTLE_ENDIAN)
                val cmd = h.int; val a0 = h.int; val a1 = h.int; val len = h.int
                check(len in 0..1_048_576) { tr("Data tidak dikenali, cabut-colok kabel", "Bad data, replug the cable") }
                return Msg(cmd, a0, a1, if (len > 0) read(len, until) else ByteArray(0))
            }

            status(tr("Menyambung…", "Connecting…"))
            send(CNXN, 0x01000000, 4096, "host::\u0000".toByteArray())
            val keys = keys(ctx)
            var signed = false
            var msg = receive()
            while (msg.cmd != CNXN) {
                if (msg.cmd == AUTH && msg.arg0 == 1) {
                    if (!signed) {
                        // Kunci yang sudah pernah disetujui cukup menandatangani token.
                        val prefix = byteArrayOf(0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14)
                        val sig = Signature.getInstance("NONEwithRSA").apply { initSign(keys.private); update(prefix + msg.data) }.sign()
                        send(AUTH, 2, 0, sig); signed = true
                        msg = receive()
                    } else {
                        status(tr("Lihat HP SUMBER: tekan \"Izinkan\" (centang selalu izinkan).", "On the SOURCE phone tap \"Allow\" (tick always allow)."))
                        send(AUTH, 3, 0, (publicKey(keys.public as RSAPublicKey) + " barsil@android\u0000").toByteArray())
                        msg = receive(60_000)
                    }
                } else msg = receive()
            }

            send(OPEN, 1, 0, "shell:getprop ro.product.model; getprop ro.build.version.release\u0000".toByteArray())
            val answer = StringBuilder()
            while (true) {
                val m = receive()
                if (m.arg1 != 1) continue
                if (m.cmd == WRTE) { answer.append(String(m.data)); send(OKAY, 1, m.arg0, ByteArray(0)) }
                if (m.cmd == CLSE) { send(CLSE, 1, m.arg0, ByteArray(0)); break }
            }
            val lines = answer.toString().trim().lines()
            return tr("Tersambung ke ", "Connected to ") + lines.first() + " (Android " + lines.getOrElse(1) { "?" } + ")"
        } finally {
            link.releaseInterface(face); link.close()
        }
    }

    /** Kunci disimpan di folder privat aplikasi supaya HP sumber cukup mengizinkan sekali. */
    private fun keys(ctx: Context): KeyPair {
        val priv = File(ctx.filesDir, "adb.key"); val pub = File(ctx.filesDir, "adb.pub")
        val factory = KeyFactory.getInstance("RSA")
        if (priv.exists() && pub.exists()) return KeyPair(
            factory.generatePublic(X509EncodedKeySpec(pub.readBytes())),
            factory.generatePrivate(PKCS8EncodedKeySpec(priv.readBytes())))
        return KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            .also { priv.writeBytes(it.private.encoded); pub.writeBytes(it.public.encoded) }
    }

    /** Format kunci publik yang dipakai Android (524 byte, base64). */
    private fun publicKey(key: RSAPublicKey): String {
        val n = key.modulus
        val base = BigInteger.ONE.shiftLeft(32)
        val out = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
        fun words(v: BigInteger) { for (i in 0 until 64) out.putInt(v.shiftRight(32 * i).toInt()) }
        out.putInt(64).putInt(base.subtract(n.mod(base).modInverse(base)).toInt())
        words(n)
        words(BigInteger.ONE.shiftLeft(4096).mod(n))
        out.putInt(key.publicExponent.toInt())
        return Base64.encodeToString(out.array(), Base64.NO_WRAP)
    }
}
