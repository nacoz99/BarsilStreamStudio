package id.barsil.streamstudio.update

import id.barsil.streamstudio.data.tr
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val code: Int, val url: String) : UpdateState
    data class Downloading(val percent: Int) : UpdateState
    data class Error(val msg: String) : UpdateState
}

class UpdateViewModel(private val app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    val currentCode: Int = PackageInfoCompat
        .getLongVersionCode(app.packageManager.getPackageInfo(app.packageName, 0)).toInt()

    fun check() {
        val s = _state.value
        if (s is UpdateState.Checking || s is UpdateState.Downloading) return
        viewModelScope.launch {
            _state.value = UpdateState.Checking
            _state.value = withContext(Dispatchers.IO) { fetchLatest() }
        }
    }

    // Sengaja tidak memakai api.github.com: jatahnya hanya 60 permintaan per jam per alamat IP, dan IP
    // operator seluler dipakai banyak orang. Halaman releases/latest cukup dibaca alamat pengalihannya.
    private fun fetchLatest(): UpdateState = runCatching {
        val c = URL("https://github.com/$REPO/releases/latest").openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.requestMethod = "HEAD"
        c.connectTimeout = 10000; c.readTimeout = 10000
        val status = c.responseCode
        val location = c.getHeaderField("Location").orEmpty()
        c.disconnect()
        when {
            status == 404 -> return UpdateState.Error(tr("Belum ada rilis, atau repo bukan public.", "No release yet, or the repo is not public."))
            status == 429 -> return UpdateState.Error(tr("GitHub membatasi permintaan. Coba lagi nanti.", "GitHub is limiting requests. Try again later."))
            status !in 300..399 -> return UpdateState.Error(tr("GitHub menjawab kode $status. Coba lagi nanti.", "GitHub answered with code $status. Try again later."))
        }
        val tag = location.substringAfter("/releases/tag/", "")
        val code = tag.removePrefix("build-").toIntOrNull()
            ?: return UpdateState.Error(tr("Format versi rilis tidak dikenali.", "Unknown release version format."))
        if (code <= currentCode) UpdateState.UpToDate
        else UpdateState.Available(code, "https://github.com/$REPO/releases/download/$tag/app-debug.apk")
    }.getOrElse { UpdateState.Error(tr("Gagal memeriksa pembaruan. Periksa koneksi internet.", "Could not check for updates. Check your internet connection.")) }

    fun downloadAndInstall(a: UpdateState.Available) {
        val s = _state.value
        if (s is UpdateState.Downloading) return
        viewModelScope.launch {
            _state.value = UpdateState.Downloading(0)
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val f = File(File(app.cacheDir, "updates").apply { mkdirs() }, "update.apk")
                    val c = URL(a.url).openConnection() as HttpURLConnection
                    c.connectTimeout = 15000; c.readTimeout = 30000
                    if (c.responseCode != 200) error("HTTP ${c.responseCode}")
                    val total = c.contentLengthLong
                    c.inputStream.use { input ->
                        f.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024); var done = 0L; var n: Int
                            while (input.read(buf).also { n = it } >= 0) {
                                out.write(buf, 0, n); done += n
                                if (total > 0) _state.value = UpdateState.Downloading((done * 100 / total).toInt())
                            }
                        }
                    }
                    f
                }.getOrNull()
            }
            if (file == null) { _state.value = UpdateState.Error(tr("Unduhan gagal. Coba lagi.", "Download failed. Try again.")); return@launch }
            install(file, a)
        }
    }

    private fun install(file: File, a: UpdateState.Available) {
        if (!app.packageManager.canRequestPackageInstalls()) {
            app.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            _state.value = UpdateState.Error(tr("Aktifkan izin \"Izinkan dari sumber ini\", lalu tekan Unduh lagi.", "Enable the \"Install from this source\" permission, then tap Download again."))
            return
        }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        app.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        _state.value = a
    }

    companion object { const val REPO = "nacoz99/BarsilStreamStudio" }
}
