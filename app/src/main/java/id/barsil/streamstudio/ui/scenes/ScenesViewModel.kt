package id.barsil.streamstudio.ui.scenes

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ScenesViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SceneRepository(app)
    val state: StateFlow<SceneState?> = repo.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun add(n: String) = viewModelScope.launch { repo.add(n) }
    fun rename(id: String, n: String) = viewModelScope.launch { repo.rename(id, n) }
    fun delete(id: String) = viewModelScope.launch { repo.delete(id) }
    fun duplicate(id: String) = viewModelScope.launch { repo.duplicate(id) }
    fun select(id: String) = viewModelScope.launch { repo.setActive(id) }
    fun transition(t: TransitionType) = viewModelScope.launch { repo.setTransition(t) }
    fun transitionMs(ms: Int) = viewModelScope.launch { repo.setTransitionMs(ms) }
}
