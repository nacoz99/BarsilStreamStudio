package id.barsil.streamstudio.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.Locale

/** Pengunci fitur Pro dan batas pengguna gratis. Dipakai di layar maupun di ViewModel/service. */
object ProLock {
    const val MAX_SCENES = 3
    const val MAX_SOURCES = 7          // elemen per scene
    const val FREE_TRANSITIONS = 4     // transisi bawaan = 4 entri pertama TransitionType

    fun active(): Boolean = Account.pro.value.activeNow()

    private fun indo() = Locale.getDefault().language.let { it == "in" || it == "id" }

    private fun say(ctx: Context, id: String, en: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(ctx.applicationContext, if (indo()) id else en, Toast.LENGTH_LONG).show()
        }
    }

    fun toast(ctx: Context) =
        say(ctx, "Fitur ini khusus Pro. Buka Settings → Akun & Pro.", "This is a Pro feature. Open Settings → Account & Pro.")

    fun canAddScene(ctx: Context, current: Int): Boolean {
        if (active() || current < MAX_SCENES) return true
        say(ctx, "Pengguna gratis maksimal $MAX_SCENES scene. Aktifkan Pro untuk menambah.",
            "Free users are limited to $MAX_SCENES scenes. Activate Pro to add more.")
        return false
    }

    fun canAddSources(ctx: Context, current: Int, adding: Int = 1): Boolean {
        if (active() || current + adding <= MAX_SOURCES) return true
        say(ctx, "Pengguna gratis maksimal $MAX_SOURCES elemen per scene. Aktifkan Pro untuk menambah.",
            "Free users are limited to $MAX_SOURCES elements per scene. Activate Pro to add more.")
        return false
    }

    fun transitionAllowed(ctx: Context, t: TransitionType): Boolean {
        if (active() || t.ordinal < FREE_TRANSITIONS) return true
        say(ctx, "Transisi ini khusus Pro. Pengguna gratis mendapat $FREE_TRANSITIONS transisi bawaan.",
            "This transition is Pro only. Free users get $FREE_TRANSITIONS built-in transitions.")
        return false
    }

    const val FREE_DESTINATIONS = 1    // jumlah tujuan siaran sekaligus untuk pengguna gratis

    fun canAddDestination(ctx: Context, current: Int): Boolean {
        if (active() || current < FREE_DESTINATIONS) return true
        say(ctx, "Pengguna gratis hanya bisa siaran ke $FREE_DESTINATIONS tujuan. Aktifkan Pro untuk siaran ke banyak platform sekaligus.",
            "Free users can stream to $FREE_DESTINATIONS destination. Activate Pro to stream to many platforms at once.")
        return false
    }

    /** Jalankan [block] bila Pro aktif; selain itu tampilkan pesan. */
    inline fun ifPro(ctx: Context, block: () -> Unit) { if (active()) block() else toast(ctx) }
}
