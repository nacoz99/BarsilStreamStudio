package id.barsil.streamstudio.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Audius (audius.co): katalog musik terbuka dengan API publik untuk mencari dan memutar lagu utuh.
 * Baca saja, tanpa API key maupun secret; aplikasi hanya memperkenalkan diri lewat app_name.
 * Lagu yang harus dibeli/diikuti (stream gated), dihapus, atau tidak boleh di-stream tidak dipakai.
 */
object AudiusApi {
    private const val BASE = "https://api.audius.co/v1"
    private const val APP = "BarsilStreamStudio"
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()

    suspend fun search(query: String): List<SongTrack> = withContext(Dispatchers.IO) {
        val url = "$BASE/tracks/search".toHttpUrl().newBuilder()
            .addQueryParameter("query", query).addQueryParameter("app_name", APP).build()
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val data = JSONObject(r.body?.string().orEmpty()).optJSONArray("data") ?: return@use emptyList()
            (0 until minOf(data.length(), 25)).mapNotNull { data.optJSONObject(it)?.let(::track) }
        }
    }

    private fun track(o: JSONObject): SongTrack? {
        val id = o.optString("id")
        if (!id.matches(Regex("[A-Za-z0-9]{1,24}"))) return null
        if (o.optBoolean("is_delete") || o.optBoolean("is_stream_gated") || !o.optBoolean("is_streamable", true)) return null
        val art = o.optJSONObject("artwork")
        val cover = art?.optString("480x480").orEmpty().ifEmpty { art?.optString("150x150").orEmpty() }
        return SongTrack(id, o.optString("title").take(120), o.optJSONObject("user")?.optString("name").orEmpty().take(80),
            o.optInt("duration"), cover.takeIf { it.startsWith("https://") }.orEmpty(),
            // Alamat ini diarahkan server Audius ke berkas audio; alamat sementaranya selalu baru tiap diputar.
            "$BASE/tracks/$id/stream?app_name=$APP")
    }
}
