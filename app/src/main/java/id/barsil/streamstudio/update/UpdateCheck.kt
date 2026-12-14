package id.barsil.streamstudio.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
import id.barsil.streamstudio.MainActivity
import id.barsil.streamstudio.data.tr
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Satu rilis yang lebih baru daripada yang terpasang. */
data class Release(val code: Int, val url: String, val notes: List<String> = emptyList(), val size: Long = 0)

sealed interface CheckResult {
    data object UpToDate : CheckResult
    data class Found(val release: Release) : CheckResult
    data class Failed(val msg: String) : CheckResult
}

object UpdateCheck {
    const val REPO = "nacoz99/BarsilStreamStudio"
    private const val NOTIF_ID = 90
    private const val JOB_ID = 90
    private const val CHANNEL = "update"

    /** Nomor versi yang dilihat pengguna, mis. build 147 = 1.1.47. Harus sama rumusnya dengan app/build.gradle.kts. */
    fun versionName(code: Int) = "1.${code / 100}.${code % 100}"

    fun currentCode(c: Context): Int =
        PackageInfoCompat.getLongVersionCode(c.packageManager.getPackageInfo(c.packageName, 0)).toInt()

    // Sengaja tidak memakai api.github.com: jatahnya hanya 60 permintaan per jam per alamat IP, dan IP
    // operator seluler dipakai banyak orang. Halaman releases/latest cukup dibaca alamat pengalihannya.
    fun latest(current: Int): CheckResult = runCatching {
        val c = open("https://github.com/$REPO/releases/latest")
        c.instanceFollowRedirects = false
        c.requestMethod = "HEAD"
        val status = c.responseCode
        val location = c.getHeaderField("Location").orEmpty()
        c.disconnect()
        when {
            status == 404 -> return CheckResult.Failed(tr("Belum ada rilis, atau repo bukan public.", "No release yet, or the repo is not public."))
            status == 429 -> return CheckResult.Failed(tr("GitHub membatasi permintaan. Coba lagi nanti.", "GitHub is limiting requests. Try again later."))
            status !in 300..399 -> return CheckResult.Failed(tr("GitHub menjawab kode $status. Coba lagi nanti.", "GitHub answered with code $status. Try again later."))
        }
        val tag = location.substringAfter("/releases/tag/", "")
        val code = tag.removePrefix("build-").toIntOrNull()
            ?: return CheckResult.Failed(tr("Format versi rilis tidak dikenali.", "Unknown release version format."))
        if (code <= current) return CheckResult.UpToDate
        val base = "https://github.com/$REPO/releases/download/$tag"
        CheckResult.Found(Release(code, "$base/app-debug.apk", notes("$base/notes.txt"), size("$base/app-debug.apk")))
    }.getOrElse { CheckResult.Failed(tr("Gagal memeriksa pembaruan. Periksa koneksi internet.", "Could not check for updates. Check your internet connection.")) }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10000; readTimeout = 10000
    }

    /** Catatan perubahan; rilis lama tidak punya berkas ini, jadi boleh kosong. */
    private fun notes(url: String): List<String> = runCatching {
        val c = open(url)
        if (c.responseCode != 200) return emptyList()
        c.inputStream.bufferedReader().use { it.readText().take(4000) }.lines()
            .map { it.replace("[skip ci]", "").replace(Regex("^\\s*tahap\\s*\\d+[a-z]?\\s*", RegexOption.IGNORE_CASE), "").trim() }
            .filter { it.isNotEmpty() }
            .map { s -> s.replaceFirstChar { it.uppercase() } }
            .distinct().take(5)
    }.getOrDefault(emptyList())

    private fun size(url: String): Long = runCatching {
        val c = open(url)
        c.requestMethod = "HEAD"
        val n = if (c.responseCode == 200) c.contentLengthLong else 0
        c.disconnect()
        n.coerceAtLeast(0)
    }.getOrDefault(0)

    /** Notifikasi di bilah HP. Diketuk = membuka aplikasi, lalu dialog pembaruan muncul. */
    fun notify(c: Context, title: String, text: String) {
        val nm = NotificationManagerCompat.from(c)
        if (!nm.areNotificationsEnabled()) return
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, tr("Pembaruan aplikasi", "App updates"), NotificationManager.IMPORTANCE_DEFAULT))
        val tap = PendingIntent.getActivity(c, NOTIF_ID,
            Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(tap).setAutoCancel(true).build()
        runCatching { nm.notify(NOTIF_ID, n) }
    }

    /** Periksa berkala walau aplikasi ditutup (kira-kira tiap 6 jam, waktunya diatur Android). */
    fun schedule(c: Context) {
        runCatching {
            val js = c.getSystemService(JobScheduler::class.java)
            if (js.getPendingJob(JOB_ID) != null) return
            js.schedule(JobInfo.Builder(JOB_ID, ComponentName(c, UpdateJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(6 * 60 * 60 * 1000L)
                .setPersisted(true)
                .build())
        }
    }

    /** Dipanggil pekerjaan berkala: tiap build hanya diberitahukan sekali. */
    fun checkAndNotify(c: Context) {
        val found = latest(currentCode(c)) as? CheckResult.Found ?: return
        val r = found.release
        val prefs = c.getSharedPreferences("update", Context.MODE_PRIVATE)
        if (prefs.getInt("notified", 0) >= r.code) return
        prefs.edit().putInt("notified", r.code).apply()
        notify(c, tr("Pembaruan BARSTREAM tersedia", "BARSTREAM update available"),
            r.notes.firstOrNull() ?: tr("Versi ${versionName(r.code)} sudah siap diunduh.", "Version ${versionName(r.code)} is ready to download."))
    }
}

class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread {
            runCatching { UpdateCheck.checkAndNotify(applicationContext) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false
}
