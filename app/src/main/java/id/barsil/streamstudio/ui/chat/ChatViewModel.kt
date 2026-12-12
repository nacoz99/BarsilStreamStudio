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
    fun add(p: ChatPlatform, raw: String, apiKey: String = ""): String? {
        val ref = normalizeChatRef(p, raw) ?: return "Input tidak valid. Contoh: ${p.hint}"
        val key = apiKey.trim()
        if (p == ChatPlatform.TIKTOK && key.isEmpty() && state.value?.eulerKey.isNullOrEmpty())
            return "Isi API key Euler Stream (gratis di eulerstream.com) untuk chat TikTok."
        viewModelScope.launch {
            if (key.isNotEmpty()) repo.setEulerKey(key)
            repo.add(p, ref)
        }
        return null
    }
    fun setKey(key: String) = viewModelScope.launch { repo.setEulerKey(key.trim()) }
    fun remove(id: String) = viewModelScope.launch { repo.remove(id) }
    fun select(id: String) = viewModelScope.launch { repo.select(id) }
}
