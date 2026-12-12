package id.barsil.streamstudio.ui.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ChatViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = ChatRepository(app)
    val state: StateFlow<ChatState?> = repo.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Mengembalikan pesan error yang mudah dipahami, atau null jika berhasil. */
    fun add(p: ChatPlatform, raw: String): String? {
        val ref = normalizeChatRef(p, raw) ?: return "Input tidak valid. Contoh: ${p.hint}"
        viewModelScope.launch { repo.add(p, ref) }
        return null
    }
    fun remove(id: String) = viewModelScope.launch { repo.remove(id) }
    fun select(id: String) = viewModelScope.launch { repo.select(id) }
}
