package id.barsil.streamstudio.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.audioStore by preferencesDataStore("barsil_audio")

data class AudioSettings(
    val micVolume: Float = 1f, val micMuted: Boolean = false,
    val internalOn: Boolean = false, val internalVolume: Float = 1f, val internalMuted: Boolean = false
)

class AudioRepository(private val ctx: Context) {
    private object K {
        val mv = floatPreferencesKey("mv"); val mm = booleanPreferencesKey("mm")
        val io = booleanPreferencesKey("io"); val iv = floatPreferencesKey("iv"); val im = booleanPreferencesKey("im")
    }
    val settings: Flow<AudioSettings> = ctx.audioStore.data.map {
        val d = AudioSettings()
        AudioSettings(it[K.mv] ?: d.micVolume, it[K.mm] ?: d.micMuted, it[K.io] ?: d.internalOn,
            it[K.iv] ?: d.internalVolume, it[K.im] ?: d.internalMuted)
    }
    suspend fun save(s: AudioSettings) = ctx.audioStore.edit {
        it[K.mv] = s.micVolume; it[K.mm] = s.micMuted; it[K.io] = s.internalOn
        it[K.iv] = s.internalVolume; it[K.im] = s.internalMuted
    }
}
