package id.barsil.streamstudio.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import id.barsil.streamstudio.R
import java.util.UUID

/** Satu tombol suara. [file] adalah nama berkas salinan di penyimpanan aplikasi. */
data class SoundPad(val id: String, val name: String, val file: String, val volume: Float = 1f)

/** Suara bawaan: efek umum para streamer, dibuat sendiri (bebas hak cipta). Kunci jadi id tombol "sb_<kunci>". */
private class DefaultSound(val key: String, val res: Int, val name: String)

private val DEFAULTS = listOf(
    DefaultSound("airhorn", R.raw.sb_airhorn, "Air Horn"),
    DefaultSound("rimshot", R.raw.sb_rimshot, "Ba-dum-tss"),
    DefaultSound("applause", R.raw.sb_applause, "Tepuk Tangan"),
    DefaultSound("drumroll", R.raw.sb_drumroll, "Drum Roll"),
    DefaultSound("sadtrombone", R.raw.sb_sadtrombone, "Sad Trombone"),
    DefaultSound("buzzer", R.raw.sb_buzzer, "Salah (Buzzer)"),
    DefaultSound("ding", R.raw.sb_ding, "Benar (Ding)"),
    DefaultSound("dundundun", R.raw.sb_dundundun, "Dun Dun Dun"),
    DefaultSound("bassdrop", R.raw.sb_bassdrop, "Bass Drop"),
    DefaultSound("explosion", R.raw.sb_explosion, "Ledakan"),
    DefaultSound("bonk", R.raw.sb_bonk, "Bonk"),
    DefaultSound("crickets", R.raw.sb_crickets, "Jangkrik"),
    DefaultSound("tada", R.raw.sb_tada, "Ta-da!"),
    DefaultSound("levelup", R.raw.sb_levelup, "Level Up"),
    DefaultSound("coin", R.raw.sb_coin, "Koin"),
    DefaultSound("whoosh", R.raw.sb_whoosh, "Whoosh"),
    DefaultSound("laser", R.raw.sb_laser, "Laser"),
    DefaultSound("boing", R.raw.sb_boing, "Boing"),
    DefaultSound("notif", R.raw.sb_notif, "Notifikasi"),
    DefaultSound("siren", R.raw.sb_siren, "Sirine"),
    DefaultSound("gong", R.raw.sb_gong, "Gong"),
    DefaultSound("horror", R.raw.sb_horror, "Horor")
)

/** Menyimpan daftar suara milik pengguna. Berkas suara disalin ke penyimpanan aplikasi supaya tidak hilang bila file asli dipindah. */
class SoundboardRepository(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("soundboard", Context.MODE_PRIVATE)
    private val dir: File get() = File(ctx.filesDir, "soundboard").apply { mkdirs() }

    /** Pertama kali dibuka, soundboard langsung terisi suara bawaan. Suara yang kemudian dihapus tidak muncul lagi sendiri. */
    fun load(): List<SoundPad> {
        seedIfNeeded()
        return read()
    }

    private fun seedIfNeeded() {
        if (prefs.getBoolean("seeded_v1", false)) return
        val cur = read()
        val have = cur.map { it.id }.toSet()
        save(cur + DEFAULTS.filter { "sb_${it.key}" !in have }.mapNotNull(::defaultPad))
        prefs.edit().putBoolean("seeded_v1", true).apply()
    }

    private fun defaultPad(d: DefaultSound): SoundPad? = runCatching {
        val id = "sb_${d.key}"
        val out = File(dir, "$id.wav")
        if (!out.exists()) ctx.resources.openRawResource(d.res).use { i -> out.outputStream().use { i.copyTo(it) } }
        SoundPad(id, d.name, out.name, 0.9f)
    }.getOrNull()

    /** Jumlah suara bawaan yang belum ada di daftar (misalnya sudah dihapus). */
    fun missingDefaults(pads: List<SoundPad>): Int {
        val have = pads.map { it.id }.toSet()
        return DEFAULTS.count { "sb_${it.key}" !in have }
    }

    /** Menambahkan kembali suara bawaan yang hilang; suara milik pengguna tidak disentuh. */
    fun restoreDefaults(): List<SoundPad> {
        val cur = read()
        val have = cur.map { it.id }.toSet()
        val list = cur + DEFAULTS.filter { "sb_${it.key}" !in have }.mapNotNull(::defaultPad)
        save(list)
        return list
    }

    private fun read(): List<SoundPad> = runCatching {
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
        var display = "Suara"
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) display = c.getString(0) ?: display
        }
        val base = display.substringBeforeLast('.', display).take(24).ifBlank { "Suara" }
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
