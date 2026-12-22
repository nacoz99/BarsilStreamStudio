package id.barsil.streamstudio.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.sceneStore by preferencesDataStore("barsil_scenes")

enum class SourceType(val label: String) {
    SCREEN("Screen Capture"), CAMERA_FRONT("Front Camera"), CAMERA_BACK("Rear Camera"), CAMERA_USB("Webcam USB (OTG)"),
    IMAGE("Image"), VIDEO("Video"), TEXT("Text"), LOGO("Logo"), OVERLAY("Overlay"), BROWSER("URL")
}

/** Posisi/ukuran berupa pecahan layar (0..1). Urutan list = urutan layer (terakhir = paling atas). */
data class Source(
    val id: String, val type: SourceType, val name: String, val visible: Boolean = true,
    val x: Float = 0f, val y: Float = 0f, val w: Float = 1f, val h: Float = 1f,
    val opacity: Float = 1f, val text: String = "", val uri: String = "",
    /** Khusus widget: besar isi halaman (1 = sama seperti browser source OBS 1080p). */
    val zoom: Float = 1f,
    /** Khusus widget: true = suaranya dimatikan saat siaran. */
    val muted: Boolean = false,
    /** Khusus webcam USB: putar searah jarum jam (0/90/180/270), cermin kiri-kanan, balik atas-bawah. */
    val rotation: Int = 0, val mirror: Boolean = false, val flipV: Boolean = false,
    /** Khusus webcam USB: kecerahan -0.5..0.5, kontras 0.5..1.5, saturasi 0..2, hangat -1..1. */
    val brightness: Float = 0f, val contrast: Float = 1f, val saturation: Float = 1f, val warmth: Float = 0f,
    /** Khusus webcam USB: "" = tanpa LUT, "preset:Nama" = bawaan, selain itu = Uri file .cube / PNG 512x512. */
    val lut: String = "", val lutStrength: Float = 1f,
    /** true = posisi dan ukuran dikunci: tidak bisa digeser atau diubah ukurannya. */
    val locked: Boolean = false,
    /** Kamera HP dan webcam: bagian gambar yang dipotong dari tiap sisi (0..0.45). */
    val cropL: Float = 0f, val cropT: Float = 0f, val cropR: Float = 0f, val cropB: Float = 0f,
    /** Sumber URL: digambar GPU agar video bergerak; hitam pekat jadi tembus pandang. */
    val smooth: Boolean = false,
    /** Khusus kamera belakang: true = pakai lensa ultra lebar bila HP menyediakannya. */
    val ultraWide: Boolean = false,
    /** Khusus video: chroma key (hapus latar berwarna) dan pengulangan. Suara memakai [muted]. */
    val chroma: Boolean = false, val chromaColor: String = "#00FF00",
    val chromaSim: Float = 0.3f, val chromaSmooth: Float = 0.08f, val chromaSpill: Float = 0.1f,
    val loop: Boolean = true
)

/**
 * Ukuran halaman (piksel CSS) untuk sebuah widget. Acuannya kanvas OBS 1080p, supaya teks dan gambar
 * alert tidak membesar. Sisi terpanjang dibatasi 2560 agar hemat memori.
 */
fun widgetPageSize(s: Source, portrait: Boolean): Pair<Int, Int> {
    val zoom = s.zoom.coerceIn(0.5f, 2.5f)
    var w = (if (portrait) 1080 else 1920) * s.fullW.coerceIn(0.05f, 4f) / zoom
    var h = (if (portrait) 1920 else 1080) * s.fullH.coerceIn(0.05f, 4f) / zoom
    val fit = minOf(1f, 2560f / maxOf(w, h))
    w *= fit; h *= fit
    return w.toInt().coerceAtLeast(64) to h.toInt().coerceAtLeast(64)
}
data class Scene(val id: String, val name: String, val sources: List<Source> = emptyList())
enum class TransitionType(private val id: String, private val en: String) {
    CUT("Cut", "Cut"), FADE("Fade", "Fade"), FADE_BLACK("Fade hitam", "Fade to black"), FLASH("Kilat", "Flash"),
    SLIDE_LEFT("Geser kiri", "Slide left"), SLIDE_UP("Geser atas", "Slide up"), ZOOM("Zoom", "Zoom"),
    // Urutan WIPE_* harus sama dengan uShape di wipe_fragment.glsl.
    WIPE_LEFT("Wipe kiri", "Wipe left"), WIPE_RIGHT("Wipe kanan", "Wipe right"), WIPE_DOWN("Wipe bawah", "Wipe down"),
    WIPE_DIAGONAL("Wipe diagonal", "Diagonal wipe"), WIPE_CIRCLE("Wipe lingkaran", "Circle wipe"),
    WIPE_CLOCK("Wipe jam", "Clock wipe"), WIPE_BLINDS("Wipe tirai", "Blinds wipe"),
    // Gaya "Move Transition": elemen yang sama meluncur ke tempat barunya, sisanya masuk/keluar sesuai gaya.
    MOVE_ZOOM("Move zoom", "Move zoom"), MOVE_SPREAD("Move menyebar", "Move spread"), MOVE_SIDE("Move samping", "Move sideways"),
    MOVE_UP("Move bawah", "Move from below"), MOVE_BOUNCE("Move pantul", "Move bounce"), MOVE_STAGGER("Move giliran", "Move in turns");

    /** Bentuk wipe (0..6), atau -1 bila bukan wipe. */
    val wipeShape: Int get() = if (ordinal in WIPE_LEFT.ordinal..WIPE_BLINDS.ordinal) ordinal - WIPE_LEFT.ordinal else -1
    /** Gaya move (0..5), atau -1 bila bukan move. */
    val moveStyle: Int get() = if (ordinal >= MOVE_ZOOM.ordinal) ordinal - MOVE_ZOOM.ordinal else -1

    val label: String get() = tr(id, en)
}
val TRANSITION_DURATIONS = listOf(200, 400, 700, 1000)
data class SceneState(
    val scenes: List<Scene>, val activeId: String,
    val transition: TransitionType = TransitionType.FADE, val transitionMs: Int = 400
)

class SceneRepository(private val ctx: Context) {
    private val kScenes = stringPreferencesKey("scenes")
    private val kActive = stringPreferencesKey("active")
    private val kTransition = stringPreferencesKey("transition")
    private val kTransitionMs = intPreferencesKey("transition_ms")

    val state: Flow<SceneState> = ctx.sceneStore.data.map { read(it) }

    private fun read(p: Preferences): SceneState {
        val list = p[kScenes]?.let(::parse).orEmpty().ifEmpty { listOf(Scene("default", "Scene 1")) }
        val active = p[kActive]?.takeIf { id -> list.any { it.id == id } } ?: list.first().id
        val t = runCatching { TransitionType.valueOf(p[kTransition] ?: "") }.getOrDefault(TransitionType.FADE)
        return SceneState(list, active, t, p[kTransitionMs] ?: 400)
    }

    private fun parse(json: String): List<Scene> = runCatching {
        val a = JSONArray(json)
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            val srcs = o.optJSONArray("sources")
            Scene(o.getString("id"), o.getString("name"),
                if (srcs == null) emptyList() else List(srcs.length()) { j -> parseSource(srcs.getJSONObject(j)) })
        }
    }.getOrDefault(emptyList())

    private fun parseSource(o: JSONObject) = Source(
        o.getString("id"), runCatching { SourceType.valueOf(o.getString("type")) }.getOrDefault(SourceType.OVERLAY),
        o.optString("name"), o.optBoolean("visible", true),
        o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat(),
        o.optDouble("w", 1.0).toFloat(), o.optDouble("h", 1.0).toFloat(),
        o.optDouble("opacity", 1.0).toFloat(), o.optString("text"), o.optString("uri"),
        o.optDouble("zoom", 1.0).toFloat(), o.optBoolean("muted", false),
        rotation = o.optInt("rotation", 0), mirror = o.optBoolean("mirror", false), flipV = o.optBoolean("flipV", false),
        brightness = o.optDouble("brightness", 0.0).toFloat(), contrast = o.optDouble("contrast", 1.0).toFloat(),
        saturation = o.optDouble("saturation", 1.0).toFloat(), warmth = o.optDouble("warmth", 0.0).toFloat(),
        lut = o.optString("lut"), lutStrength = o.optDouble("lutStrength", 1.0).toFloat(),
        locked = o.optBoolean("locked", false), smooth = o.optBoolean("smooth", false), ultraWide = o.optBoolean("ultraWide", false),
        cropL = o.optDouble("cropL", 0.0).toFloat(), cropT = o.optDouble("cropT", 0.0).toFloat(),
        cropR = o.optDouble("cropR", 0.0).toFloat(), cropB = o.optDouble("cropB", 0.0).toFloat(),
        chroma = o.optBoolean("chroma", false), chromaColor = o.optString("chromaColor", "#00FF00"),
        chromaSim = o.optDouble("chromaSim", 0.3).toFloat(), chromaSmooth = o.optDouble("chromaSmooth", 0.08).toFloat(),
        chromaSpill = o.optDouble("chromaSpill", 0.1).toFloat(), loop = o.optBoolean("loop", true))

    private fun serialize(l: List<Scene>) = JSONArray(l.map { sc ->
        JSONObject().put("id", sc.id).put("name", sc.name).put("sources", JSONArray(sc.sources.map { s ->
            JSONObject().put("id", s.id).put("type", s.type.name).put("name", s.name).put("visible", s.visible)
                .put("x", s.x.toDouble()).put("y", s.y.toDouble()).put("w", s.w.toDouble()).put("h", s.h.toDouble())
                .put("opacity", s.opacity.toDouble()).put("text", s.text).put("uri", s.uri)
                .put("zoom", s.zoom.toDouble()).put("muted", s.muted)
                .put("rotation", s.rotation).put("mirror", s.mirror).put("flipV", s.flipV)
                .put("brightness", s.brightness.toDouble()).put("contrast", s.contrast.toDouble())
                .put("saturation", s.saturation.toDouble()).put("warmth", s.warmth.toDouble())
                .put("lut", s.lut).put("lutStrength", s.lutStrength.toDouble()).put("locked", s.locked)
                .put("smooth", s.smooth).put("ultraWide", s.ultraWide).put("cropL", s.cropL.toDouble()).put("cropT", s.cropT.toDouble())
                .put("cropR", s.cropR.toDouble()).put("cropB", s.cropB.toDouble())
                .put("chroma", s.chroma).put("chromaColor", s.chromaColor).put("chromaSim", s.chromaSim.toDouble())
                .put("chromaSmooth", s.chromaSmooth.toDouble()).put("chromaSpill", s.chromaSpill.toDouble()).put("loop", s.loop)
        }))
    }).toString()

    private suspend fun mutate(block: (SceneState) -> SceneState) = ctx.sceneStore.edit { p ->
        val n = block(read(p)); p[kScenes] = serialize(n.scenes); p[kActive] = n.activeId
    }
    private suspend fun mutateScene(id: String, f: (Scene) -> Scene) =
        mutate { s -> s.copy(scenes = s.scenes.map { if (it.id == id) f(it) else it }) }

    private fun clean(name: String) = name.trim().take(40)
    private fun newId() = UUID.randomUUID().toString()

    suspend fun setTransition(t: TransitionType) { ctx.sceneStore.edit { it[kTransition] = t.name } }
    suspend fun setTransitionMs(ms: Int) { ctx.sceneStore.edit { it[kTransitionMs] = ms } }

    // ---- Scene ----
    suspend fun add(name: String) { val n = clean(name); if (n.isNotEmpty())
        mutate { it.copy(scenes = it.scenes + Scene(newId(), n)) } }
    /** Tambah scene yang sudah berisi (template); nama diberi angka bila sudah ada. */
    suspend fun addScene(name: String, sources: List<Source>) = mutate { s ->
        val base = clean(name); var cand = base; var i = 2
        while (s.scenes.any { it.name == cand }) { cand = "$base $i"; i++ }
        s.copy(scenes = s.scenes + Scene(newId(), cand, sources))
    }
    suspend fun rename(id: String, name: String) { val n = clean(name); if (n.isNotEmpty())
        mutateScene(id) { it.copy(name = n) } }
    suspend fun delete(id: String) = mutate { s ->
        if (s.scenes.size <= 1) s else {
            val left = s.scenes.filter { it.id != id }
            s.copy(scenes = left, activeId = if (s.activeId == id) left.first().id else s.activeId)
        } }
    suspend fun duplicate(id: String) = mutate { s ->
        val i = s.scenes.indexOfFirst { it.id == id }
        if (i < 0) s else {
            val o = s.scenes[i]
            val copy = Scene(newId(), clean(o.name + tr(" (salinan)", " (copy)")), o.sources.map { it.copy(id = newId()) })
            s.copy(scenes = s.scenes.toMutableList().apply { add(i + 1, copy) })
        } }
    suspend fun setActive(id: String) = mutate { it.copy(activeId = id) }

    // ---- Source ----
    /** Menambah source yang sudah lengkap pengaturannya (dari Marketplace) di layer paling atas. */
    suspend fun addPlaced(sceneId: String, src: Source) = mutateScene(sceneId) { sc ->
        sc.copy(sources = sc.sources + src.copy(id = newId(), name = uniqueName(sc, src.name)))
    }
    /** Membuat scene baru berisi source jadi (dari Marketplace) dan menjadikannya scene aktif. */
    suspend fun addSceneWith(name: String, sources: List<Source>) = mutate { s ->
        var n = clean(name); var i = 2
        while (s.scenes.any { it.name == n }) { n = clean("$name $i"); i++ }
        val sc = Scene(newId(), n, sources.map { it.copy(id = newId()) })
        s.copy(scenes = s.scenes + sc, activeId = sc.id)
    }
    private fun uniqueName(sc: Scene, base: String): String {
        var cand = base; var i = 2
        while (sc.sources.any { it.name == cand }) { cand = "$base $i"; i++ }
        return cand
    }

    suspend fun addSource(sceneId: String, type: SourceType, title: String = "", uri: String = "") = mutateScene(sceneId) { sc ->
        val n = sc.sources.count { it.type == type }
        val d = when (type) {
            SourceType.SCREEN, SourceType.CAMERA_FRONT, SourceType.CAMERA_BACK, SourceType.VIDEO -> floatArrayOf(0f, 0f, 1f, 1f)
            SourceType.CAMERA_USB -> floatArrayOf(0.2f, 0.2f, 0.6f, 0.6f)
            SourceType.IMAGE, SourceType.OVERLAY -> floatArrayOf(0.25f, 0.25f, 0.5f, 0.5f)
            SourceType.LOGO -> floatArrayOf(0.03f, 0.04f, 0.18f, 0.18f)
            SourceType.TEXT -> floatArrayOf(0.1f, 0.78f, 0.8f, 0.16f)
            SourceType.BROWSER -> floatArrayOf(0.15f, 0.05f, 0.7f, 0.5f)
        }
        val base = title.ifBlank { type.label }
        val name = if (title.isNotBlank()) {
            // Nama pilihan pengguna dipakai apa adanya; hanya diberi angka bila sudah ada yang sama.
            var cand = base; var i = 2
            while (sc.sources.any { it.name == cand }) { cand = "$base $i"; i++ }
            cand
        } else if (n == 0) base else "$base ${n + 1}"
        sc.copy(sources = sc.sources + Source(newId(), type, name, uri = uri, x = d[0], y = d[1], w = d[2], h = d[3],
            text = if (type == SourceType.TEXT) tr("Teks baru", "New text") else ""))
    }
    /**
     * Layar HP lain lewat capture card HDMI (terbaca sebagai webcam USB, gambarnya 16:9).
     * HP tegak muncul dengan bidang hitam di kiri-kanan, jadi sisi itu dipotong.
     */
    suspend fun addMirror(sceneId: String, phonePortrait: Boolean, canvasPortrait: Boolean) = mutateScene(sceneId) { sc ->
        val narrow = 81f / 256f   // (9/16) dibagi (16/9)
        val w = if (phonePortrait && !canvasPortrait) narrow else 1f
        val h = if (!phonePortrait && canvasPortrait) narrow else 1f
        val crop = if (phonePortrait) (1f - narrow) / 2f else 0f
        sc.copy(sources = sc.sources + Source(newId(), SourceType.CAMERA_USB, tr("Mirroring HP", "Phone mirroring"),
            x = (1f - w) / 2f, y = (1f - h) / 2f, w = w, h = h, cropL = crop, cropR = crop))
    }

    /**
     * Salin sebuah source ke scene lain (posisi, ukuran, dan pengaturannya ikut), di layer paling atas.
     * [move] = hapus juga dari scene asal.
     */
    suspend fun copySource(fromId: String, sourceId: String, targets: Set<String>, move: Boolean) = mutate { s ->
        val src = s.scenes.firstOrNull { it.id == fromId }?.sources?.firstOrNull { it.id == sourceId }
        if (src == null || targets.isEmpty()) s else s.copy(scenes = s.scenes.map { sc ->
            when {
                sc.id in targets && sc.id != fromId -> {
                    var name = src.name; var i = 2
                    while (sc.sources.any { it.name == name }) { name = "${src.name} $i"; i++ }
                    sc.copy(sources = sc.sources + src.copy(id = newId(), name = name))
                }
                sc.id == fromId && move -> sc.copy(sources = sc.sources.filter { it.id != sourceId })
                else -> sc
            }
        })
    }
    /** Salin atau pindahkan beberapa layer sekaligus; urutan layer dipertahankan. */
    suspend fun copySources(fromId: String, ids: Set<String>, targets: Set<String>, move: Boolean) = mutate { s ->
        val picked = s.scenes.firstOrNull { it.id == fromId }?.sources?.filter { it.id in ids }.orEmpty()
        if (picked.isEmpty() || targets.isEmpty()) s else s.copy(scenes = s.scenes.map { sc ->
            when {
                sc.id in targets && sc.id != fromId -> {
                    var list = sc.sources
                    picked.forEach { src ->
                        var name = src.name; var i = 2
                        while (list.any { it.name == name }) { name = "${src.name} $i"; i++ }
                        list = list + src.copy(id = newId(), name = name)
                    }
                    sc.copy(sources = list)
                }
                sc.id == fromId && move -> sc.copy(sources = sc.sources.filter { it.id !in ids })
                else -> sc
            }
        })
    }

    suspend fun updateSource(sceneId: String, src: Source) = mutateScene(sceneId) { sc ->
        sc.copy(sources = sc.sources.map { if (it.id == src.id) src else it }) }
    suspend fun deleteSource(sceneId: String, id: String) = mutateScene(sceneId) { sc ->
        sc.copy(sources = sc.sources.filter { it.id != id }) }
    /** Susun ulang layer sesuai daftar id (urutan pertama = paling bawah). */
    suspend fun reorderSources(sceneId: String, ids: List<String>) = mutateScene(sceneId) { sc ->
        sc.copy(sources = sc.sources.sortedBy { ids.indexOf(it.id) }) }
    /** Kembalikan seluruh daftar source sebuah scene (dipakai Undo/Redo). */
    suspend fun restoreSources(sceneId: String, sources: List<Source>) = mutateScene(sceneId) { it.copy(sources = sources) }
    /** delta +1 = naik satu layer (lebih ke atas), -1 = turun. */
    suspend fun moveSource(sceneId: String, id: String, delta: Int) = mutateScene(sceneId) { sc ->
        val l = sc.sources.toMutableList(); val i = l.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in l.indices) sc else { val t = l[i]; l[i] = l[j]; l[j] = t; sc.copy(sources = l) }
    }
}

/** Link overlay yang boleh dipakai: https dengan nama host. Mengembalikan null kalau tidak valid. */
fun normalizeWidgetUrl(raw: String): String? {
    val r = raw.trim()
    // Elemen bawaan Marketplace (assets/el/<nama>.html) tidak butuh link luar.
    if (Regex("asset://el/[a-z0-9_]{1,40}").matches(r)) return r
    if (r.isEmpty() || r.any { it.isWhitespace() }) return null
    val full = if ("://" in r) r else "https://$r"
    val u = android.net.Uri.parse(full)
    return full.takeIf { u.scheme == "https" && u.host?.contains('.') == true }
}

/** Sumber video utama siaran = source Screen/Kamera HP yang tampil dan paling atas di scene (selalu memenuhi kanvas). */
/*
 * Layar HP boleh lebih besar dari kanvas (sampai 2x) dan keluar sebagian dari tepinya, supaya tetap bisa digeser
 * walau ukurannya penuh (layar lanskap di kanvas potret hanya mengisi bagian tengah). Source lain harus di dalam kanvas.
 */
val Source.maxSize: Float get() = if (type == SourceType.SCREEN) 2f else 1f
fun Source.xRange(width: Float) = if (type == SourceType.SCREEN) -width / 2..1f - width / 2 else 0f..maxOf(0f, 1f - width)
fun Source.yRange(height: Float) = xRange(height)

val MAIN_VIDEO_TYPES = setOf(SourceType.SCREEN, SourceType.CAMERA_FRONT, SourceType.CAMERA_BACK)
fun Scene.mainSource(): Source? = sources.lastOrNull { it.visible && it.type in MAIN_VIDEO_TYPES }
/** Webcam USB berupa layer yang bisa digeser/diubah ukuran. Yang dipakai: yang tampil dan paling atas. */
fun Scene.usbSource(): Source? = sources.lastOrNull { it.visible && it.type == SourceType.CAMERA_USB }
/** Layer video yang tampil dan sudah punya file. */
fun Scene.videoLayers(): List<Source> = sources.filter { it.visible && it.type == SourceType.VIDEO && it.uri.isNotEmpty() }
/** Ada sumber video apa pun (utama atau webcam) yang bisa disiarkan. */
fun Scene.hasVideo(): Boolean = mainSource() != null || usbSource() != null ||
    sources.any { it.visible && it.type == SourceType.VIDEO && it.uri.isNotEmpty() }

/** Kunci hanya berpengaruh di pratinjau, jadi diabaikan oleh layanan siaran. */
fun Scene.withoutLocks(): Scene = copy(sources = sources.map { it.copy(locked = false) })

val PHONE_CAMERA_TYPES = setOf(SourceType.CAMERA_FRONT, SourceType.CAMERA_BACK)
/** Tanpa semua pengaturan tampilan (webcam dan warna kamera HP): sama berarti tidak perlu memuat ulang layer. */
fun Scene.withoutLooks(): Scene = withoutUsbLook().let { sc -> sc.copy(sources = sc.sources.map {
    if (it.type == SourceType.VIDEO) it.copy(x = 0f, y = 0f, w = 1f, h = 1f, opacity = 1f, muted = false, chroma = false,
        chromaColor = "", chromaSim = 0f, chromaSmooth = 0f, chromaSpill = 0f, loop = true,
        cropL = 0f, cropT = 0f, cropR = 0f, cropB = 0f)
    else if (it.type !in PHONE_CAMERA_TYPES) it else it.copy(x = 0f, y = 0f, w = 1f, h = 1f, rotation = 0, mirror = false,
        flipV = false, cropL = 0f, cropT = 0f, cropR = 0f, cropB = 0f, brightness = 0f, contrast = 1f, saturation = 1f,
        warmth = 0f, lut = "", lutStrength = 1f, ultraWide = false)
}) }

/** Salinan webcam dengan semua pengaturan tampilan di-nol-kan, untuk mengetahui apakah hanya tampilan webcam yang berubah. */
fun Scene.withoutUsbLook(): Scene = copy(sources = withoutLocks().sources.map {
    if (it.type != SourceType.CAMERA_USB) it else it.copy(x = 0f, y = 0f, w = 1f, h = 1f, opacity = 1f, rotation = 0,
        mirror = false, flipV = false, brightness = 0f, contrast = 1f, saturation = 1f, warmth = 0f, lut = "", lutStrength = 1f,
        cropL = 0f, cropT = 0f, cropR = 0f, cropB = 0f)
})
