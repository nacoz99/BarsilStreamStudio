package id.barsil.streamstudio.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class YouTubeTrack(val id: String, val title: String, val channel: String)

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
        val url = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=12&q=$q&key=${URLEncoder.encode(apiKey, "UTF-8")}"
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrNull()
                error(message ?: "YouTube API error (${response.code})")
            }
            val items = JSONObject(body).optJSONArray("items") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val id = item.optJSONObject("id")?.optString("videoId").orEmpty()
                    val snippet = item.optJSONObject("snippet") ?: continue
                    val title = snippet.optString("title").orEmpty()
                    val channel = snippet.optString("channelTitle").orEmpty()
                    if (id.isNotBlank()) add(YouTubeTrack(id, title, channel))
                }
            }
        }
    }
}
