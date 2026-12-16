package id.barsil.streamstudio.ui.scenes


import id.barsil.streamstudio.data.ProLock
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ScenesViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SceneRepository(app)
    val state: StateFlow<SceneState?> = AppCache.scenes
    fun add(n: String): kotlinx.coroutines.Job = if (!ProLock.canAddScene(getApplication<Application>(), state.value?.scenes?.size ?: 0)) kotlinx.coroutines.Job().apply { complete() } else viewModelScope.launch { repo.add(n) }
    fun rename(id: String, n: String) = viewModelScope.launch { repo.rename(id, n) }
    fun delete(id: String) = viewModelScope.launch { repo.delete(id) }
    fun duplicate(id: String): kotlinx.coroutines.Job = if (!ProLock.canAddScene(getApplication<Application>(), state.value?.scenes?.size ?: 0)) kotlinx.coroutines.Job().apply { complete() } else viewModelScope.launch { repo.duplicate(id) }
    fun select(id: String) = viewModelScope.launch { repo.setActive(id) }
    fun transition(t: TransitionType): kotlinx.coroutines.Job = if (!ProLock.transitionAllowed(getApplication<Application>(), t)) kotlinx.coroutines.Job().apply { complete() } else viewModelScope.launch { repo.setTransition(t) }
    fun transitionMs(ms: Int) = viewModelScope.launch { repo.setTransitionMs(ms) }
}
