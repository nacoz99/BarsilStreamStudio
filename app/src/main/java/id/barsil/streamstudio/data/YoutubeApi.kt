package id.barsil.streamstudio.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.text.Html
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class YouTubeTrack(val id: String, val title: String, val channel: String, val durationSec: Int = 0)

object YouTubeApi {
    private const val PREFS = "song_request"
    private val client = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS).build()

    fun init(context: Context) { /* preferences are read on demand */ }

    fun key(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("youtube_key", "").orEmpty()

    fun saveKey(context: Context, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("youtube_key", value.trim()).apply()
    }

    suspend fun search(context: Context, query: String): List<YouTubeTrack> = withContext(Dispatchers.IO) {
        val apiKey = key(context)
        require(apiKey.isNotBlank()) { "Masukkan YouTube Data API Key terlebih dahulu." }
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val k = URLEncoder.encode(apiKey, "UTF-8")
        // Hanya video yang pemiliknya mengizinkan disematkan; yang lain pasti error 150/152/153 di pemutar.
        val search = getJson("https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&videoEmbeddable=true&videoSyndicated=true&maxResults=15&q=$q&key=$k")
        val items = search.optJSONArray("items") ?: return@withContext emptyList()
        val ids = buildList {
            for (i in 0 until items.length()) {
                val id = items.optJSONObject(i)?.optJSONObject("id")?.optString("videoId").orEmpty()
                if (id.matches(Regex("[A-Za-z0-9_-]{11}"))) add(id)
            }
        }
        if (ids.isEmpty()) return@withContext emptyList()
        // Pemeriksaan kedua (1 unit kuota): izin sematan sebenarnya, durasi, dan bukan siaran langsung.
        val details = getJson("https://www.googleapis.com/youtube/v3/videos?part=snippet,contentDetails,status&id=${ids.joinToString(",")}&key=$k")
            .optJSONArray("items") ?: return@withContext emptyList()
        val byId = (0 until details.length()).mapNotNull { details.optJSONObject(it) }.associateBy { it.optString("id") }
        ids.mapNotNull { id ->
            val v = byId[id] ?: return@mapNotNull null
            if (v.optJSONObject("status")?.optBoolean("embeddable") != true) return@mapNotNull null
            val sn = v.optJSONObject("snippet") ?: return@mapNotNull null
            if (sn.optString("liveBroadcastContent", "none") != "none") return@mapNotNull null
            YouTubeTrack(id, clean(sn.optString("title")), clean(sn.optString("channelTitle")),
                seconds(v.optJSONObject("contentDetails")?.optString("duration").orEmpty()))
        }
    }

    private fun getJson(url: String): JSONObject = client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            val message = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrNull()
            error(message ?: "YouTube API error (${response.code})")
        }
        JSONObject(body)
    }

    private fun clean(t: String) = Html.fromHtml(t, Html.FROM_HTML_MODE_LEGACY).toString().trim()

    private fun seconds(iso: String): Int {
        val m = Regex("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").matchEntire(iso) ?: return 0
        val (h, mi, s) = m.destructured
        return (h.toIntOrNull() ?: 0) * 3600 + (mi.toIntOrNull() ?: 0) * 60 + (s.toIntOrNull() ?: 0)
    }
}
