package id.barsil.streamstudio.data

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * Salinan terbaru data yang dibaca hampir semua layar (pengaturan, scene, audio, chat), dimuat sekali saat
 * aplikasi dibuka dan selalu diperbarui. Sebelumnya tiap layar membuat ViewModel baru setiap pindah tab,
 * mulai dari null, sehingga frame pertama kosong dan isinya muncul belakangan (terasa patah-patah).
 * Sekarang nilai terakhir sudah ada saat layar pertama kali digambar.
 */
object AppCache {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var settings: StateFlow<StreamSettings?> private set
    lateinit var scenes: StateFlow<SceneState?> private set
    lateinit var audio: StateFlow<AudioSettings?> private set
    lateinit var chat: StateFlow<ChatState?> private set

    fun start(app: Application) {
        settings = SettingsRepository(app).settings.stateIn(scope, SharingStarted.Eagerly, null)
        scenes = SceneRepository(app).state.stateIn(scope, SharingStarted.Eagerly, null)
        audio = AudioRepository(app).settings.stateIn(scope, SharingStarted.Eagerly, null)
        chat = ChatRepository(app).state.stateIn(scope, SharingStarted.Eagerly, null)
    }
}
