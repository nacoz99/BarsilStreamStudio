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
            runCatching {
                file(app).writeText("Thread: ${t.name}\n" + android.util.Log.getStackTraceString(e).take(6000))
            }
            old?.uncaughtException(t, e)
        }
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
