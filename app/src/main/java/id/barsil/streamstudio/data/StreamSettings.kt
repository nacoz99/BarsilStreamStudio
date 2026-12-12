package id.barsil.streamstudio.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("barsil_settings")

data class StreamSettings(
    val rtmpUrl: String = "", val streamKey: String = "",
    val height: Int = 720, val fps: Int = 30,
    val videoKbps: Int = 4500, val audioKbps: Int = 128, val portrait: Boolean = false,
    val rotate180: Boolean = false, val mirror: Boolean = false,
    /** 0 = otomatis mengikuti preset; nilai custom adalah ukuran output akhir. */
    val canvasWidth: Int = 0, val canvasHeight: Int = 0
) {
    /** Stream key tidak pernah ikut tercetak di log. */
    override fun toString() = "StreamSettings(url=$rtmpUrl, key=***, ${height}p@$fps, v=$videoKbps, a=$audioKbps)"
}

class SettingsRepository(private val ctx: Context) {
    private object K {
        val url = stringPreferencesKey("url"); val key = stringPreferencesKey("key")
        val h = intPreferencesKey("h"); val fps = intPreferencesKey("fps")
        val vb = intPreferencesKey("vb"); val ab = intPreferencesKey("ab")
        val portrait = booleanPreferencesKey("portrait")
        val rot180 = booleanPreferencesKey("rot180"); val mirror = booleanPreferencesKey("mirror")
        val canvasW = intPreferencesKey("canvas_width"); val canvasH = intPreferencesKey("canvas_height")
    }
    val settings: Flow<StreamSettings> = ctx.store.data.map {
        val d = StreamSettings()
        StreamSettings(it[K.url] ?: d.rtmpUrl, it[K.key] ?: d.streamKey, it[K.h] ?: d.height,
            it[K.fps] ?: d.fps, it[K.vb] ?: d.videoKbps, it[K.ab] ?: d.audioKbps, it[K.portrait] ?: d.portrait,
            it[K.rot180] ?: d.rotate180, it[K.mirror] ?: d.mirror,
            it[K.canvasW] ?: d.canvasWidth, it[K.canvasH] ?: d.canvasHeight)
    }
    /**
     * Preset kanvas langsung jadi: 9:16 (portrait) atau 16:9 (lanskap). Ukuran manual dihapus supaya
     * outputnya selalu searah pilihan; resolusi (480/720/1080) tetap, atau diambil dari ukuran manual
     * lama bila cocok. Hanya kanvas siaran yang berubah, layar HP tidak ikut.
     */
    suspend fun setOrientation(portrait: Boolean) {
        val cur = settings.first()
        val short = minOf(cur.canvasWidth, cur.canvasHeight)
        val height = if (cur.canvasWidth > 0 && short in listOf(480, 720, 1080)) short else cur.height
        save(cur.copy(portrait = portrait, canvasWidth = 0, canvasHeight = 0, height = height))
    }

    suspend fun save(s: StreamSettings) = ctx.store.edit {
        it[K.url] = s.rtmpUrl; it[K.key] = s.streamKey; it[K.h] = s.height; it[K.fps] = s.fps
        it[K.vb] = s.videoKbps; it[K.ab] = s.audioKbps; it[K.portrait] = s.portrait; it[K.rot180] = s.rotate180; it[K.mirror] = s.mirror
        it[K.canvasW] = s.canvasWidth; it[K.canvasH] = s.canvasHeight
    }
}
