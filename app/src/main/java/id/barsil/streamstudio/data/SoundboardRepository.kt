package id.barsil.streamstudio.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Satu tombol suara. [file] adalah nama berkas salinan di penyimpanan aplikasi. */
data class SoundPad(val id: String, val name: String, val file: String, val volume: Float = 1f)

/** Menyimpan daftar suara milik pengguna. Berkas suara disalin ke penyimpanan aplikasi supaya tidak hilang bila file asli dipindah. */
class SoundboardRepository(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("soundboard", Context.MODE_PRIVATE)
    private val dir: File get() = File(ctx.filesDir, "soundboard").apply { mkdirs() }

    fun load(): List<SoundPad> {
        cleanLeftovers()
        return loadPads()
    }

    /** Membuang suara bawaan (id "sb_...") dari tahap 54 yang sempat tersalin ke HP. Berjalan sekali; suara tambahan sendiri tidak tersentuh. */
    private fun cleanLeftovers() {
        if (!prefs.getBoolean("seeded_v1", false)) return
        val all = loadPads()
        all.filter { it.id.startsWith("sb_") }.forEach { File(dir, it.file).delete() }
        dir.listFiles()?.filter { it.name.startsWith("sb_") && it.name.endsWith(".wav") }?.forEach { it.delete() }
        save(all.filterNot { it.id.startsWith("sb_") })
        prefs.edit().remove("seeded_v1").apply()
    }

    private fun loadPads(): List<SoundPad> = runCatching {
        val arr = JSONArray(prefs.getString("pads", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            SoundPad(o.getString("id"), o.getString("name"), o.getString("file"), o.optDouble("volume", 1.0).toFloat())
        }.filter { File(dir, it.file).exists() }
    }.getOrDefault(emptyList())

    fun save(list: List<SoundPad>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("file", it.file).put("volume", it.volume.toDouble()))
        }
        prefs.edit().putString("pads", arr.toString()).apply()
    }

    fun fileOf(p: SoundPad): File = File(dir, p.file)

    /** Salin file pilihan pengguna ke penyimpanan aplikasi. Mengembalikan null bila gagal atau terlalu besar. */
    fun import(uri: Uri): SoundPad? = runCatching {
        var display = tr("Suara", "Sound")
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) display = c.getString(0) ?: display
        }
        val base = display.substringBeforeLast('.', display).take(24).ifBlank { tr("Suara", "Sound") }
        val ext = display.substringAfterLast('.', "mp3").take(5).filter { it.isLetterOrDigit() }.ifBlank { "mp3" }
        val id = UUID.randomUUID().toString().take(8)
        val out = File(dir, "$id.$ext")
        ctx.contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } }
            ?: return@runCatching null
        if (out.length() == 0L || out.length() > 30L * 1024 * 1024) { out.delete(); return@runCatching null }
        SoundPad(id, base, out.name)
    }.getOrNull()

    fun remove(p: SoundPad) { File(dir, p.file).delete() }
}
