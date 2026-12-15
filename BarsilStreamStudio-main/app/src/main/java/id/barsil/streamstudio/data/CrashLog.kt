package id.barsil.streamstudio.data

import android.content.Context
import java.io.File

/**
 * Pencatat error: kalau aplikasi tertutup mendadak, penyebabnya disimpan dan ditampilkan saat aplikasi dibuka lagi.
 * [mark] mencatat langkah terakhir layanan siaran/rekam, untuk kerusakan di luar Java yang tidak meninggalkan jejak.
 */
object CrashLog {
    private const val PREFS = "crashlog"
    private fun file(c: Context) = File(c.filesDir, "crash.txt")

    fun install(app: Context) {
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            // Library video kadang gagal memperbarui satu frame di thread GL (mis. saat sumber layar baru mulai atau
            // sedang ditutup). Itu sementara dan tidak boleh mematikan aplikasi: thread GL diganti otomatis dan
            // menggambar lagi di frame berikutnya. Kalau terus berulang, tetap dibiarkan crash supaya terlaporkan.
            if (isFrameGlitch(e)) {
                val now = System.currentTimeMillis()
                if (now - windowStart > 60_000) { windowStart = now; glitches = 0 }
                if (++glitches <= 60) return@setDefaultUncaughtExceptionHandler
            }
            // Server memutus sambungan RTMPS: library jaringan (Ktor) melempar error dari coroutine internalnya.
            // Itu cukup memutus siaran (lalu disambung ulang oleh layanan siaran), bukan menutup aplikasi.
            if (t !== android.os.Looper.getMainLooper().thread && isNetworkDrop(e)) {
                android.util.Log.w("BarsilNet", "Sambungan terputus: " + e.message)
                return@setDefaultUncaughtExceptionHandler
            }
            runCatching {
                file(app).writeText("Thread: ${t.name}\n" + android.util.Log.getStackTraceString(e).take(6000))
            }
            old?.uncaughtException(t, e)
        }
    }

    private var windowStart = 0L
    private var glitches = 0

    private fun isFrameGlitch(e: Throwable) = e is IllegalStateException &&
        e.message?.contains("Unable to update texture") == true &&
        e.stackTrace.any { it.className.contains("GlStreamInterface") }

    private fun isNetworkDrop(e: Throwable) = generateSequence(e) { it.cause }.take(8).any { x ->
        x is java.io.IOException && x.stackTrace.any { it.className.startsWith("io.ktor.") }
    }

    fun mark(c: Context, step: String) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("running", true).putString("step", step).apply()
    }

    fun clean(c: Context) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("running", false).apply()
    }

    /** Laporan yang belum dilihat, atau null. */
    fun read(c: Context): String? {
        val f = file(c)
        if (f.exists()) return runCatching { f.readText() }.getOrNull()
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getBoolean("running", false))
            return "Proses siaran/rekam berhenti mendadak tanpa pesan error.\nLangkah terakhir: " + (p.getString("step", "?") ?: "?")
        return null
    }

    fun dismiss(c: Context) {
        file(c).delete(); clean(c)
    }
}
