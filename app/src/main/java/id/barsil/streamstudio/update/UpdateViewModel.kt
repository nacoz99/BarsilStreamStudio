package id.barsil.streamstudio.update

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
import org.json.JSONObject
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

    private fun fetchLatest(): UpdateState = runCatching {
        val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.connectTimeout = 10000; c.readTimeout = 10000
        when (c.responseCode) {
            404 -> return UpdateState.Error("Belum ada rilis, atau repo bukan public.")
            403 -> return UpdateState.Error("GitHub membatasi permintaan. Coba lagi nanti.")
        }
        val o = JSONObject(c.inputStream.bufferedReader().readText())
        val code = o.getString("tag_name").removePrefix("build-").toIntOrNull()
            ?: return UpdateState.Error("Format versi rilis tidak dikenali.")
        val assets = o.getJSONArray("assets")
        var url: String? = null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url")
        }
        when {
            code <= currentCode -> UpdateState.UpToDate
            url == null -> UpdateState.Error("Rilis build $code tidak berisi file APK.")
            else -> UpdateState.Available(code, url)
        }
    }.getOrElse { UpdateState.Error("Gagal memeriksa pembaruan. Periksa koneksi internet.") }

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
            if (file == null) { _state.value = UpdateState.Error("Unduhan gagal. Coba lagi."); return@launch }
            install(file, a)
        }
    }

    private fun install(file: File, a: UpdateState.Available) {
        if (!app.packageManager.canRequestPackageInstalls()) {
            app.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            _state.value = UpdateState.Error("Aktifkan izin \"Izinkan dari sumber ini\", lalu tekan Unduh lagi.")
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
