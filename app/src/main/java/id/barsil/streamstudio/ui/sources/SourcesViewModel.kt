package id.barsil.streamstudio.ui.sources

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class SourcesViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SceneRepository(app)
    val state: StateFlow<SceneState?> = AppCache.scenes

    private fun sourcesOf(scene: String): List<Source>? = state.value?.scenes?.firstOrNull { it.id == scene }?.sources
    /** Catat keadaan sekarang ke riwayat Undo sebelum sebuah perubahan dijalankan. */
    private fun remember(scene: String, key: String? = null) { sourcesOf(scene)?.let { SourceHistory.record(scene, it, key) } }

    fun add(scene: String, t: SourceType, title: String = "", uri: String = ""): Job {
        remember(scene)
        return viewModelScope.launch { repo.addSource(scene, t, title, uri) }
    }
    fun addMirror(scene: String, phonePortrait: Boolean, canvasPortrait: Boolean): Job {
        remember(scene)
        return viewModelScope.launch { repo.addMirror(scene, phonePortrait, canvasPortrait) }
    }
    fun addPlaced(scene: String, s: Source): Job {
        remember(scene)
        return viewModelScope.launch { repo.addPlaced(scene, s) }
    }
    fun select(id: String): Job = viewModelScope.launch { repo.setActive(id) }
    fun addSceneWith(name: String, sources: List<Source>): Job = viewModelScope.launch { repo.addSceneWith(name, sources) }
    fun update(scene: String, s: Source): Job {
        val old = sourcesOf(scene)?.firstOrNull { it.id == s.id }
        if (old != null && old != s) remember(scene, "upd:${s.id}")   // geser/cubit/slider beruntun = satu langkah
        return viewModelScope.launch { repo.updateSource(scene, s) }
    }
    fun copy(from: String, id: String, targets: Set<String>, move: Boolean): Job {
        targets.forEach { remember(it) }   // Undo di scene tujuan menghapus salinannya
        if (move) remember(from)
        return viewModelScope.launch { repo.copySource(from, id, targets, move) }
    }
    fun copyMany(from: String, ids: Set<String>, targets: Set<String>, move: Boolean): Job {
        if (move) remember(from)
        return viewModelScope.launch { repo.copySources(from, ids, targets, move) }
    }
    fun delete(scene: String, id: String): Job {
        remember(scene)
        return viewModelScope.launch { repo.deleteSource(scene, id) }
    }
    fun reorder(scene: String, ids: List<String>): Job {
        remember(scene)
        return viewModelScope.launch { repo.reorderSources(scene, ids) }
    }
    fun move(scene: String, id: String, d: Int): Job {
        remember(scene)
        return viewModelScope.launch { repo.moveSource(scene, id, d) }
    }

    fun undo(scene: String) {
        val now = sourcesOf(scene) ?: return
        val prev = SourceHistory.popUndo(scene, now) ?: return
        viewModelScope.launch { repo.restoreSources(scene, prev) }
    }
    fun redo(scene: String) {
        val now = sourcesOf(scene) ?: return
        val next = SourceHistory.popRedo(scene, now) ?: return
        viewModelScope.launch { repo.restoreSources(scene, next) }
    }
}
