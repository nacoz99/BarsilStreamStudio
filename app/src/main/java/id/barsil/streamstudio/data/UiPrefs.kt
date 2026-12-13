package id.barsil.streamstudio.data

import android.content.Context

/**
 * Bahasa dan ukuran tampilan. Dibaca sekali saat aplikasi dibuka; setelah diubah, layar dibuat ulang
 * (Activity.recreate) sehingga semua teks dan ukuran ikut berganti.
 */
object UiPrefs {
    const val MIN_SCALE = 0.6f
    const val MAX_SCALE = 1.15f

    var english = true
        private set
    var scale = 1f
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)

    fun load(c: Context) {
        val p = prefs(c)
        english = p.getBoolean("english", true)
        scale = p.getFloat("scale", 1f).coerceIn(MIN_SCALE, MAX_SCALE)
    }

    fun setEnglish(c: Context, value: Boolean) {
        english = value
        prefs(c).edit().putBoolean("english", value).apply()
    }

    fun setScale(c: Context, value: Float) {
        scale = value.coerceIn(MIN_SCALE, MAX_SCALE)
        prefs(c).edit().putFloat("scale", scale).apply()
    }
}

/** Teks dua bahasa: Indonesia dan Inggris (bawaan). */
fun tr(id: String, en: String): String = if (UiPrefs.english) en else id
