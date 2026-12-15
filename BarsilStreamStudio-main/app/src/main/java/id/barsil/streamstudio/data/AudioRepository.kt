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
    val duck: Boolean = true,
    /** Kunci perangkat input pilihan ("" = otomatis). Lihat MicInput.options. */
    val micDevice: String = "",
    /** Nilai MediaRecorder.AudioSource: 1 = MIC (normal), 6 = VOICE_RECOGNITION, 5 = CAMCORDER, 9 = UNPROCESSED, 7 = VOICE_COMMUNICATION. */
    val micMode: Int = 1,
    /** Bawaan mati: peredam gema/noise milik HP sering membuat suara tipis dan seperti dalam air saat siaran. */
    val echoCancel: Boolean = false, val noiseSuppress: Boolean = false,
    val sampleRate: Int = 44100, val stereo: Boolean = true,
    /** Filter suara mic (VoiceFx.encode()); "" = suara asli. */
    val voiceFx: String = ""
)

class AudioRepository(private val ctx: Context) {
    private object K {
        val mv = floatPreferencesKey("mv"); val mm = booleanPreferencesKey("mm")
        val io = booleanPreferencesKey("io"); val iv = floatPreferencesKey("iv")
        val ao = booleanPreferencesKey("ao"); val av = floatPreferencesKey("av")
        val dk = booleanPreferencesKey("dk")
        val md = stringPreferencesKey("mic_dev"); val ms = intPreferencesKey("mic_mode")
        val ae = booleanPreferencesKey("aec"); val ns = booleanPreferencesKey("ns")
        val fx = stringPreferencesKey("voice_fx"); val sr = intPreferencesKey("rate"); val st = booleanPreferencesKey("stereo")
    }
    val settings: Flow<AudioSettings> = ctx.audioStore.data.map {
        val d = AudioSettings()
        AudioSettings(it[K.mv] ?: d.micVolume, it[K.mm] ?: d.micMuted, it[K.io] ?: d.internalOn,
            it[K.iv] ?: d.internalVolume, it[K.ao] ?: d.alertOn, it[K.av] ?: d.alertVolume, it[K.dk] ?: d.duck,
            it[K.md] ?: d.micDevice, it[K.ms] ?: d.micMode, it[K.ae] ?: d.echoCancel, it[K.ns] ?: d.noiseSuppress,
            it[K.sr] ?: d.sampleRate, it[K.st] ?: d.stereo, it[K.fx] ?: d.voiceFx)
    }
    suspend fun save(s: AudioSettings) = ctx.audioStore.edit {
        it[K.mv] = s.micVolume; it[K.mm] = s.micMuted; it[K.io] = s.internalOn
        it[K.iv] = s.internalVolume; it[K.ao] = s.alertOn; it[K.av] = s.alertVolume; it[K.dk] = s.duck
        it[K.md] = s.micDevice; it[K.ms] = s.micMode; it[K.ae] = s.echoCancel; it[K.ns] = s.noiseSuppress
        it[K.sr] = s.sampleRate; it[K.st] = s.stereo; it[K.fx] = s.voiceFx
    }
}
