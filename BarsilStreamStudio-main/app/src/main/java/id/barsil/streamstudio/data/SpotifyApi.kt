package id.barsil.streamstudio.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

class SpotifyException(val code: Int, message: String) : IOException(message)

/** Keadaan pemutar Spotify di HP (null = tidak ada perangkat aktif). */
data class SpotifyPlayback(val playing: Boolean, val trackId: String, val progressMs: Int, val durationMs: Int)

/**
 * Spotify Web API dengan login PKCE: hanya butuh Client ID (bukan secret), jadi tidak ada rahasia di aplikasi.
 * Lagu diputar oleh aplikasi Spotify di HP (perlu Spotify Premium); suaranya masuk siaran lewat jalur "Suara HP".
 * Token disimpan di penyimpanan privat aplikasi dan tidak pernah dicetak ke log.
 */
object SpotifyApi {
    const val REDIRECT = "barsilstream://spotify"
    private const val PREFS = "spotify_auth"
    private const val API = "https://api.spotify.com/v1"
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()
    private val json = "application/json".toMediaType()
    private var app: Context? = null
    private var verifier = ""
    private var state = ""
    private val _linked = MutableStateFlow(false)
    val linked: StateFlow<Boolean> = _linked
    private val _message = MutableStateFlow("")
    val message: StateFlow<String> = _message

    private fun prefs() = app!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun init(c: Context) { app = c.applicationContext; _linked.value = prefs().getString("refresh", "").orEmpty().isNotEmpty() }
    var clientId: String
        get() = prefs().getString("client", "").orEmpty()
        set(v) { prefs().edit().putString("client", v.trim()).apply() }

    private fun rand(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    /** Alamat login untuk dibuka di browser; null bila Client ID belum diisi. */
    fun loginUrl(): String? {
        val id = clientId.takeIf { it.matches(Regex("[0-9a-fA-F]{32}")) } ?: return null
        verifier = b64(rand(48)); state = b64(rand(12))
        val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        return "https://accounts.spotify.com/authorize".toHttpUrl().newBuilder()
            .addQueryParameter("client_id", id).addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", REDIRECT).addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("code_challenge", challenge).addQueryParameter("state", state)
            .addQueryParameter("scope", "user-read-playback-state user-modify-playback-state").build().toString()
    }

    /** Dipanggil MainActivity saat Spotify mengembalikan pengguna ke aplikasi. */
    suspend fun handleRedirect(uri: Uri) {
        if (uri.scheme != "barsilstream" || uri.host != "spotify") return
        val code = uri.getQueryParameter("code")
        if (code == null || uri.getQueryParameter("state") != state || state.isEmpty()) {
            _message.value = tr("Login Spotify dibatalkan atau tidak valid.", "Spotify login was cancelled or invalid."); return
        }
        try {
            token(FormBody.Builder().add("grant_type", "authorization_code").add("code", code)
                .add("redirect_uri", REDIRECT).add("client_id", clientId).add("code_verifier", verifier).build())
            _message.value = tr("Spotify tersambung.", "Spotify connected.")
        } catch (e: Exception) {
            _message.value = tr("Login Spotify gagal. Periksa Client ID dan Redirect URI.", "Spotify login failed. Check the Client ID and Redirect URI.")
        }
        state = ""; verifier = ""
    }

    fun logout() { prefs().edit().remove("access").remove("refresh").remove("expires").apply(); _linked.value = false }

    private suspend fun token(body: FormBody) = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url("https://accounts.spotify.com/api/token").post(body).build()).execute().use { r ->
            if (!r.isSuccessful) { if (r.code == 400) logout(); throw SpotifyException(r.code, "token ${r.code}") }
            val o = JSONObject(r.body?.string().orEmpty())
            val e = prefs().edit().putString("access", o.getString("access_token"))
                .putLong("expires", System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000 - 60_000)
            if (o.optString("refresh_token").isNotEmpty()) e.putString("refresh", o.getString("refresh_token"))
            e.apply(); _linked.value = true
        }
    }

    private suspend fun bearer(): String {
        val p = prefs()
        if (System.currentTimeMillis() >= p.getLong("expires", 0)) {
            val refresh = p.getString("refresh", "").orEmpty()
            if (refresh.isEmpty()) throw SpotifyException(401, "not linked")
            token(FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refresh).add("client_id", clientId).build())
        }
        return p.getString("access", "").orEmpty()
    }

    private suspend fun call(method: String, path: String, body: String? = null): String? = withContext(Dispatchers.IO) {
        val b = if (body != null) body.toRequestBody(json) else if (method == "GET") null else ByteArray(0).toRequestBody(null)
        val req = Request.Builder().url(API + path).header("Authorization", "Bearer " + bearer()).method(method, b).build()
        http.newCall(req).execute().use { r ->
            when {
                r.code == 204 -> null
                r.code == 401 -> throw SpotifyException(401, "unauthorized")
                r.code == 404 -> throw SpotifyException(404, "no device")
                r.code == 403 -> throw SpotifyException(403, "premium")
                r.code == 429 -> throw SpotifyException(429, "rate limit")
                !r.isSuccessful -> throw SpotifyException(r.code, "HTTP ${r.code}")
                else -> r.body?.string()
            }
        }
    }

    suspend fun search(query: String): List<SongTrack> {
        val q = Uri.encode(query)
        val data = JSONObject(call("GET", "/search?type=track&limit=10&q=$q").orEmpty()).optJSONObject("tracks")?.optJSONArray("items") ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val o = data.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.matches(Regex("[A-Za-z0-9]{10,30}")) } ?: return@mapNotNull null
            if (o.has("is_playable") && !o.optBoolean("is_playable")) return@mapNotNull null
            val imgs = o.optJSONObject("album")?.optJSONArray("images")
            val cover = imgs?.optJSONObject(0)?.optString("url").orEmpty()
            val names = o.optJSONArray("artists")?.let { a -> (0 until a.length()).joinToString(", ") { a.getJSONObject(it).optString("name") } }.orEmpty()
            SongTrack(id, o.optString("name").take(120), names.take(80), o.optInt("duration_ms") / 1000,
                cover.takeIf { it.startsWith("https://") }.orEmpty(), "spotify:track:$id")
        }
    }

    suspend fun play(uri: String) { call("PUT", "/me/player/play", JSONObject().put("uris", org.json.JSONArray().put(uri)).toString()) }
    suspend fun resume() { call("PUT", "/me/player/play") }
    suspend fun pause() { call("PUT", "/me/player/pause") }
    suspend fun seekStart() { call("PUT", "/me/player/seek?position_ms=0") }

    suspend fun playback(): SpotifyPlayback? {
        val o = JSONObject(call("GET", "/me/player").takeUnless { it.isNullOrBlank() } ?: return null)
        val item = o.optJSONObject("item") ?: return null
        return SpotifyPlayback(o.optBoolean("is_playing"), item.optString("id"), o.optInt("progress_ms"), item.optInt("duration_ms"))
    }
}
