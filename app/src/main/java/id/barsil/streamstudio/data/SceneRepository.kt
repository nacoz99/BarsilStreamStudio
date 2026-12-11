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

/** Source per scene ditambahkan di Tahap 4b. */
data class Scene(val id: String, val name: String)
data class SceneState(val scenes: List<Scene>, val activeId: String)

class SceneRepository(private val ctx: Context) {
    private val kScenes = stringPreferencesKey("scenes")
    private val kActive = stringPreferencesKey("active")

    val state: Flow<SceneState> = ctx.sceneStore.data.map { read(it) }

    private fun read(p: Preferences): SceneState {
        val list = p[kScenes]?.let(::parse).orEmpty().ifEmpty { listOf(Scene("default", "Scene 1")) }
        val active = p[kActive]?.takeIf { id -> list.any { it.id == id } } ?: list.first().id
        return SceneState(list, active)
    }
    private fun parse(json: String): List<Scene> = runCatching {
        val a = JSONArray(json)
        List(a.length()) { i -> a.getJSONObject(i).let { Scene(it.getString("id"), it.getString("name")) } }
    }.getOrDefault(emptyList())
    private fun serialize(l: List<Scene>) =
        JSONArray(l.map { JSONObject().put("id", it.id).put("name", it.name) }).toString()

    private suspend fun mutate(block: (SceneState) -> SceneState) = ctx.sceneStore.edit { p ->
        val n = block(read(p)); p[kScenes] = serialize(n.scenes); p[kActive] = n.activeId
    }

    private fun clean(name: String) = name.trim().take(40)

    suspend fun add(name: String) { val n = clean(name); if (n.isNotEmpty())
        mutate { it.copy(scenes = it.scenes + Scene(UUID.randomUUID().toString(), n)) } }
    suspend fun rename(id: String, name: String) { val n = clean(name); if (n.isNotEmpty())
        mutate { s -> s.copy(scenes = s.scenes.map { if (it.id == id) it.copy(name = n) else it }) } }
    suspend fun delete(id: String) = mutate { s ->
        if (s.scenes.size <= 1) s else {
            val left = s.scenes.filter { it.id != id }
            s.copy(scenes = left, activeId = if (s.activeId == id) left.first().id else s.activeId)
        } }
    suspend fun duplicate(id: String) = mutate { s ->
        val i = s.scenes.indexOfFirst { it.id == id }
        if (i < 0) s else {
            val copy = Scene(UUID.randomUUID().toString(), clean(s.scenes[i].name + " (salinan)"))
            s.copy(scenes = s.scenes.toMutableList().apply { add(i + 1, copy) })
        } }
    suspend fun setActive(id: String) = mutate { it.copy(activeId = id) }
}
