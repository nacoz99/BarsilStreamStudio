package id.barsil.streamstudio.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Rekaman terakhir yang sudah selesai disimpan. */
data class RecInfo(val uri: String, val name: String, val durationMs: Long, val sizeBytes: Long, val inGallery: Boolean)

/**
 * Menyimpan hasil rekam lokal. Mesin merekam ke file di folder aplikasi; setelah berhenti, file disalin ke
 * galeri HP (Movies/BarsilStreamStudio) supaya bisa diputar dan dibagikan. Penyalinan memakai scope sendiri
 * supaya tetap selesai walau layanan rekam sudah berhenti.
 */
object RecordingStore {
    private const val PREFS = "recordings"
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _last = MutableStateFlow<RecInfo?>(null)
    val last: StateFlow<RecInfo?> = _last
    /** Pesan hasil terakhir (misalnya rekaman kosong), untuk ditampilkan di layar. */
    private val _note = MutableStateFlow<String?>(null)
    val note: StateFlow<String?> = _note
    fun clearNote() { _note.value = null }

    fun load(ctx: Context) {
        if (_last.value != null) return
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val uri = p.getString("uri", null) ?: return
        _last.value = RecInfo(uri, p.getString("name", "") ?: "", p.getLong("dur", 0), p.getLong("size", 0), p.getBoolean("gal", false))
    }

    fun newFile(ctx: Context): File {
        val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: ctx.filesDir, "rekam").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir, "Barsil_$stamp.mp4")
    }

    fun publish(ctx: Context, file: File, durationMs: Long) {
        val app = ctx.applicationContext
        io.launch {
            delay(400)   // beri waktu muxer menutup file
            if (!file.exists() || file.length() < 2048) {
                file.delete()
                _note.value = tr("Rekaman terlalu singkat, tidak disimpan.", "The recording was too short and was not saved.")
                return@launch
            }
            val info = runCatching {
                if (Build.VERSION.SDK_INT >= 29) {
                    val cv = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/BarsilStreamStudio")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val uri = app.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv)!!
                    app.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                    app.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                    val size = file.length(); file.delete()
                    RecInfo(uri.toString(), file.name, durationMs, size, true)
                } else RecInfo(Uri.fromFile(file).toString(), file.name, durationMs, file.length(), false)
            }.getOrNull()
            if (info == null) { _note.value = tr("Gagal menyimpan rekaman ke galeri. File ada di folder aplikasi.", "Could not save the recording to the gallery. The file is in the app folder."); return@launch }
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("uri", info.uri).putString("name", info.name).putLong("dur", info.durationMs)
                .putLong("size", info.sizeBytes).putBoolean("gal", info.inGallery).apply()
            _last.value = info
        }
    }

    fun delete(ctx: Context, info: RecInfo) {
        val app = ctx.applicationContext
        io.launch {
            runCatching {
                val u = Uri.parse(info.uri)
                if (info.inGallery) app.contentResolver.delete(u, null, null) else File(u.path ?: return@runCatching).delete()
            }
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
            _last.value = null
        }
    }
}
