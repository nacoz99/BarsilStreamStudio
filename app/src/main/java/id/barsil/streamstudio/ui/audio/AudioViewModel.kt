package id.barsil.streamstudio.ui.audio

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class AudioViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = AudioRepository(app)
    val settings: StateFlow<AudioSettings?> = repo.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun save(s: AudioSettings) = viewModelScope.launch { repo.save(s) }
}
