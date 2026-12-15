package id.barsil.streamstudio.update

import id.barsil.streamstudio.data.tr
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.barsil.streamstudio.service.ScreenSnapshot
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
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val percent: Int) : UpdateState
    /** Sudah diunduh, tinggal dipasang. */
    data class Ready(val release: Release, val note: String? = null) : UpdateState
    /** [retry] terisi bila yang gagal adalah unduhannya. */
    data class Error(val msg: String, val retry: Release? = null) : UpdateState
}

class UpdateViewModel(private val app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    val currentCode: Int = UpdateCheck.currentCode(app)
    private var checkedAt = 0L

    /** Dipanggil tiap aplikasi dibuka kembali; tidak memeriksa lebih sering dari 10 menit. */
    fun checkIfStale() {
        if (checkedAt == 0L || SystemClock.elapsedRealtime() - checkedAt > 10 * 60_000) check()
    }

    fun check() {
        val s = _state.value
        if (s is UpdateState.Checking || s is UpdateState.Downloading || s is UpdateState.Ready) return
        checkedAt = SystemClock.elapsedRealtime()
        viewModelScope.launch {
            _state.value = UpdateState.Checking
            _state.value = withContext(Dispatchers.IO) {
                when (val r = UpdateCheck.latest(currentCode)) {
                    is CheckResult.Found -> if (apk(r.release).exists()) UpdateState.Ready(r.release) else UpdateState.Available(r.release)
                    is CheckResult.Failed -> UpdateState.Error(r.msg)
                    CheckResult.UpToDate -> { dir().listFiles()?.forEach { it.delete() }; UpdateState.UpToDate }
                }
            }
        }
    }

    private fun dir() = File(app.cacheDir, "updates").apply { mkdirs() }
    private fun apk(r: Release) = File(dir(), "update-${r.code}.apk")

    fun download(r: Release) {
        if (_state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Downloading(r, 0)
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    dir().listFiles()?.forEach { it.delete() }
                    // Ditulis ke berkas sementara dulu, supaya unduhan yang terputus tidak dianggap selesai.
                    val part = File(dir(), "update.part")
                    val c = URL(r.url).openConnection() as HttpURLConnection
                    c.connectTimeout = 15000; c.readTimeout = 30000
                    if (c.responseCode != 200) error("HTTP ${c.responseCode}")
                    val total = c.contentLengthLong
                    var done = 0L
                    c.inputStream.use { input ->
                        part.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024); var n: Int
                            while (input.read(buf).also { n = it } >= 0) {
                                out.write(buf, 0, n); done += n
                                if (total > 0) _state.value = UpdateState.Downloading(r, (done * 100 / total).toInt())
                            }
                        }
                    }
                    if (total > 0 && done != total) error("short")
                    part.renameTo(apk(r))
                }.getOrDefault(false)
            }
            if (!ok) { _state.value = UpdateState.Error(tr("Unduhan gagal. Periksa internet lalu coba lagi.", "Download failed. Check your internet and try again."), r); return@launch }
            _state.value = UpdateState.Ready(r)
            if (ScreenSnapshot.appVisible) install(r)
            else UpdateCheck.notify(app, tr("Unduhan selesai", "Download complete"), tr("Ketuk untuk memasang pembaruan.", "Tap to install the update."))
        }
    }

    fun install(r: Release) {
        val file = apk(r)
        if (!file.exists()) { _state.value = UpdateState.Available(r); return }
        if (!app.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.Ready(r, tr("Aktifkan \"Izinkan dari sumber ini\", kembali ke sini, lalu tekan Pasang.", "Enable \"Install from this source\", come back here, then tap Install."))
            app.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        _state.value = UpdateState.Ready(r)
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        app.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
