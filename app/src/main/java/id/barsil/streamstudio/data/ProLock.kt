package id.barsil.streamstudio.data

import android.content.Context
import android.widget.Toast
import java.util.Locale

/** Pengunci fitur Pro. Dipakai di layar maupun di service, supaya fitur tidak bisa dibuka lewat jalur lain. */
object ProLock {
    fun active(): Boolean = Account.pro.value.activeNow()

    fun toast(ctx: Context) {
        val indo = Locale.getDefault().language.let { it == "in" || it == "id" }
        Toast.makeText(
            ctx.applicationContext,
            if (indo) "Fitur ini khusus Pro. Buka Settings → Akun & Pro." else "This is a Pro feature. Open Settings → Account & Pro.",
            Toast.LENGTH_LONG
        ).show()
    }

    /** Jalankan [block] bila Pro aktif; selain itu tampilkan pesan. */
    inline fun ifPro(ctx: Context, block: () -> Unit) { if (active()) block() else toast(ctx) }
}
