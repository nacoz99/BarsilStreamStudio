package id.barsil.streamstudio.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.audioStore by preferencesDataStore("barsil_audio")

/** internalOn = suara HP (game, musik, aplikasi lain); alertOn = suara widget aplikasi ini sendiri. */
data class AudioSettings(
    val micVolume: Float = 1f, val micMuted: Boolean = false,
    val internalOn: Boolean = false, val internalVolume: Float = 1f,
    val alertOn: Boolean = true, val alertVolume: Float = 1f,
    /** Kecilkan mic selagi alert bunyi, supaya pantulan dari speaker tidak ikut tersiar. */
    val duck: Boolean = true
)

class AudioRepository(private val ctx: Context) {
    private object K {
        val mv = floatPreferencesKey("mv"); val mm = booleanPreferencesKey("mm")
        val io = booleanPreferencesKey("io"); val iv = floatPreferencesKey("iv")
        val ao = booleanPreferencesKey("ao"); val av = floatPreferencesKey("av")
        val dk = booleanPreferencesKey("dk")
    }
    val settings: Flow<AudioSettings> = ctx.audioStore.data.map {
        val d = AudioSettings()
        AudioSettings(it[K.mv] ?: d.micVolume, it[K.mm] ?: d.micMuted, it[K.io] ?: d.internalOn,
            it[K.iv] ?: d.internalVolume, it[K.ao] ?: d.alertOn, it[K.av] ?: d.alertVolume, it[K.dk] ?: d.duck)
    }
    suspend fun save(s: AudioSettings) = ctx.audioStore.edit {
        it[K.mv] = s.micVolume; it[K.mm] = s.micMuted; it[K.io] = s.internalOn
        it[K.iv] = s.internalVolume; it[K.ao] = s.alertOn; it[K.av] = s.alertVolume; it[K.dk] = s.duck
    }
}
