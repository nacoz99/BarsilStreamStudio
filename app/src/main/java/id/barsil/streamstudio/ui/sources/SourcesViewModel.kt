package id.barsil.streamstudio.ui.sources

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class SourcesViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SceneRepository(app)
    val state: StateFlow<SceneState?> = repo.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun add(scene: String, t: SourceType, title: String = "", uri: String = "") =
        viewModelScope.launch { repo.addSource(scene, t, title, uri) }
    fun update(scene: String, s: Source) = viewModelScope.launch { repo.updateSource(scene, s) }
    fun delete(scene: String, id: String) = viewModelScope.launch { repo.deleteSource(scene, id) }
    fun reorder(scene: String, ids: List<String>) = viewModelScope.launch { repo.reorderSources(scene, ids) }
    fun move(scene: String, id: String, d: Int) = viewModelScope.launch { repo.moveSource(scene, id, d) }
}
