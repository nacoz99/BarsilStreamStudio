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
    IMAGE("Image"), VIDEO("Video"), TEXT("Text"), LOGO("Logo"), OVERLAY("Overlay"), BROWSER("Alert / Widget")
}

/** Posisi/ukuran berupa pecahan layar (0..1). Urutan list = urutan layer (terakhir = paling atas). */
data class Source(
    val id: String, val type: SourceType, val name: String, val visible: Boolean = true,
    val x: Float = 0f, val y: Float = 0f, val w: Float = 1f, val h: Float = 1f,
    val opacity: Float = 1f, val text: String = "", val uri: String = "",
    /** Khusus widget: besar isi halaman (1 = sama seperti browser source OBS 1080p). */
    val zoom: Float = 1f,
    /** Khusus widget: true = suaranya dimatikan saat siaran. */
    val muted: Boolean = false
)

/**
 * Ukuran halaman (piksel CSS) untuk sebuah widget. Acuannya kanvas OBS 1080p, supaya teks dan gambar
 * alert tidak membesar. Sisi terpanjang dibatasi 2560 agar hemat memori.
 */
fun widgetPageSize(s: Source, portrait: Boolean): Pair<Int, Int> {
    val zoom = s.zoom.coerceIn(0.5f, 2.5f)
    var w = (if (portrait) 1080 else 1920) * s.w.coerceIn(0.05f, 1f) / zoom
    var h = (if (portrait) 1920 else 1080) * s.h.coerceIn(0.05f, 1f) / zoom
    val fit = minOf(1f, 2560f / maxOf(w, h))
    w *= fit; h *= fit
    return w.toInt().coerceAtLeast(64) to h.toInt().coerceAtLeast(64)
}
data class Scene(val id: String, val name: String, val sources: List<Source> = emptyList())
enum class TransitionType(val label: String) {
    CUT("Cut"), FADE("Fade"), FADE_BLACK("Fade hitam"), FLASH("Kilat"),
    SLIDE_LEFT("Geser kiri"), SLIDE_UP("Geser atas"), ZOOM("Zoom")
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
        o.optDouble("zoom", 1.0).toFloat(), o.optBoolean("muted", false))

    private fun serialize(l: List<Scene>) = JSONArray(l.map { sc ->
        JSONObject().put("id", sc.id).put("name", sc.name).put("sources", JSONArray(sc.sources.map { s ->
            JSONObject().put("id", s.id).put("type", s.type.name).put("name", s.name).put("visible", s.visible)
                .put("x", s.x.toDouble()).put("y", s.y.toDouble()).put("w", s.w.toDouble()).put("h", s.h.toDouble())
                .put("opacity", s.opacity.toDouble()).put("text", s.text).put("uri", s.uri)
                .put("zoom", s.zoom.toDouble()).put("muted", s.muted)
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
            val copy = Scene(newId(), clean(o.name + " (salinan)"), o.sources.map { it.copy(id = newId()) })
            s.copy(scenes = s.scenes.toMutableList().apply { add(i + 1, copy) })
        } }
    suspend fun setActive(id: String) = mutate { it.copy(activeId = id) }

    // ---- Source ----
    suspend fun addSource(sceneId: String, type: SourceType, title: String = "", uri: String = "") = mutateScene(sceneId) { sc ->
        val n = sc.sources.count { it.type == type }
        val d = when (type) {
            SourceType.SCREEN, SourceType.CAMERA_FRONT, SourceType.CAMERA_BACK, SourceType.CAMERA_USB, SourceType.VIDEO -> floatArrayOf(0f, 0f, 1f, 1f)
            SourceType.IMAGE, SourceType.OVERLAY -> floatArrayOf(0.25f, 0.25f, 0.5f, 0.5f)
            SourceType.LOGO -> floatArrayOf(0.03f, 0.04f, 0.18f, 0.18f)
            SourceType.TEXT -> floatArrayOf(0.1f, 0.78f, 0.8f, 0.16f)
            SourceType.BROWSER -> floatArrayOf(0.15f, 0.05f, 0.7f, 0.5f)
        }
        val base = title.ifBlank { type.label }
        val name = if (n == 0) base else "$base ${n + 1}"
        sc.copy(sources = sc.sources + Source(newId(), type, name, uri = uri, x = d[0], y = d[1], w = d[2], h = d[3],
            text = if (type == SourceType.TEXT) "Teks baru" else ""))
    }
    suspend fun updateSource(sceneId: String, src: Source) = mutateScene(sceneId) { sc ->
        sc.copy(sources = sc.sources.map { if (it.id == src.id) src else it }) }
    suspend fun deleteSource(sceneId: String, id: String) = mutateScene(sceneId) { sc ->
        sc.copy(sources = sc.sources.filter { it.id != id }) }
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
    if (r.isEmpty() || r.any { it.isWhitespace() }) return null
    val full = if ("://" in r) r else "https://$r"
    val u = android.net.Uri.parse(full)
    return full.takeIf { u.scheme == "https" && u.host?.contains('.') == true }
}

/** Sumber video utama siaran = source Screen/Kamera yang tampil dan paling atas di scene. */
val MAIN_VIDEO_TYPES = setOf(SourceType.SCREEN, SourceType.CAMERA_FRONT, SourceType.CAMERA_BACK, SourceType.CAMERA_USB)
fun Scene.mainSource(): Source? = sources.lastOrNull { it.visible && it.type in MAIN_VIDEO_TYPES }
