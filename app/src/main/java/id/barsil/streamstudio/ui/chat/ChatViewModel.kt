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
    fun set(p: ChatPlatform, raw: String): String? {
        val ref = normalizeChatRef(p, raw) ?: return tr("Input tidak valid. Contoh: ${p.hint}", "Invalid input. Example: ${p.hint}")
        viewModelScope.launch { repo.set(p, ref) }
        return null
    }
    fun toggle(p: ChatPlatform, on: Boolean) = viewModelScope.launch { repo.setEnabled(p, on) }
    fun remove(p: ChatPlatform) = viewModelScope.launch { repo.remove(p) }
    fun select(p: ChatPlatform) = viewModelScope.launch { repo.select(p) }
}
