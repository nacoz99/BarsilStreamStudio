package id.barsil.streamstudio.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SettingsRepository(app)
    val saved: StateFlow<StreamSettings?> = repo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Mengembalikan pesan error yang mudah dipahami, atau null jika berhasil disimpan. */
    fun save(s: StreamSettings): String? {
        val url = s.rtmpUrl.trim()
        if (!(url.startsWith("rtmp://") || url.startsWith("rtmps://")))
            return "URL server harus diawali rtmp:// atau rtmps://"
        if (s.videoKbps !in 300..12000) return "Bitrate video harus 300–12000 kbps"
        if (s.audioKbps !in 64..320) return "Bitrate audio harus 64–320 kbps"
        viewModelScope.launch { repo.save(s.copy(rtmpUrl = url, streamKey = s.streamKey.trim())) }
        return null
    }
}
