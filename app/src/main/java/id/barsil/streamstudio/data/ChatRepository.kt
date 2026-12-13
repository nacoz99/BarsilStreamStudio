package id.barsil.streamstudio.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.chatStore by preferencesDataStore("barsil_koneksi")

enum class ChatPlatform {
    YOUTUBE, TWITCH, KICK, TROVO, TIKTOK, FACEBOOK, CUSTOM;

    val label: String get() = when (this) {
        YOUTUBE -> "YouTube"
        TWITCH -> "Twitch"
        KICK -> "Kick"
        TROVO -> "Trovo"
        TIKTOK -> tr("TikTok (eksperimental)", "TikTok (experimental)")
        FACEBOOK -> "Facebook"
        CUSTOM -> tr("Lainnya", "Other")
    }

    val hint: String get() = when (this) {
        YOUTUBE -> tr("Link siaran atau ID video (11 huruf)", "Stream link or video ID (11 characters)")
        TWITCH, KICK, TROVO -> tr("Nama channel", "Channel name")
        TIKTOK -> tr("Username akun yang sedang live, contoh @namaakun", "Username of the account that is live, e.g. @accountname")
        FACEBOOK -> tr("Link video live (https://…)", "Live video link (https://…)")
        CUSTOM -> tr("Link https:// dari situs yang diizinkan", "https:// link from an allowed site")
    }
}

/** Satu platform = satu koneksi. ref sudah dibersihkan oleh normalizeChatRef. */
data class ChatSource(val platform: ChatPlatform, val ref: String, val enabled: Boolean = true)
data class ChatState(val sources: List<ChatSource>, val selected: ChatPlatform?)

/** Hanya halaman dari domain ini yang boleh dibuka di dalam dock. Tautan lain dibuka di browser. */
private val ALLOWED = listOf("youtube.com", "youtu.be", "google.com", "twitch.tv", "kick.com",
    "trovo.live", "facebook.com", "fb.watch", "tiktok.com")

fun isAllowedChatUrl(url: String): Boolean {
    val u = Uri.parse(url)
    val host = u.host?.lowercase() ?: return false
    return u.scheme == "https" && ALLOWED.any { host == it || host.endsWith(".$it") }
}

private fun channelOf(r: String): String? {
    val last = if (r.contains("/")) Uri.parse(if (r.startsWith("http")) r else "https://$r").lastPathSegment ?: return null else r
    return last.removePrefix("@").takeIf { Regex("^[A-Za-z0-9_.]{2,40}$").matches(it) }
}

/** Mengubah input pengguna menjadi referensi yang bersih, atau null kalau tidak valid. */
fun normalizeChatRef(p: ChatPlatform, raw: String): String? {
    val r = raw.trim()
    if (r.isEmpty()) return null
    return when (p) {
        ChatPlatform.YOUTUBE -> Regex("""(?:v=|youtu\.be/|/live/|/embed/)([A-Za-z0-9_-]{11})""").find(r)?.groupValues?.get(1)
            ?: r.takeIf { Regex("^[A-Za-z0-9_-]{11}$").matches(it) }
        ChatPlatform.TWITCH, ChatPlatform.KICK, ChatPlatform.TROVO, ChatPlatform.TIKTOK -> channelOf(r)
        ChatPlatform.FACEBOOK, ChatPlatform.CUSTOM -> r.takeIf { it.startsWith("https://") && isAllowedChatUrl(it) }
    }
}

fun chatUrl(p: ChatPlatform, ref: String): String = when (p) {
    ChatPlatform.YOUTUBE -> "https://www.youtube.com/live_chat?is_popout=1&v=$ref"
    ChatPlatform.TWITCH -> "https://www.twitch.tv/popout/$ref/chat?popout=&darkpopout"
    ChatPlatform.KICK -> "https://kick.com/popout/$ref/chat"
    ChatPlatform.TROVO -> "https://trovo.live/chat/$ref"
    ChatPlatform.TIKTOK -> "https://www.tiktok.com/@$ref/live"
    ChatPlatform.FACEBOOK, ChatPlatform.CUSTOM -> ref
}

class ChatRepository(private val ctx: Context) {
    private val kList = stringPreferencesKey("sources")
    private val kSel = stringPreferencesKey("selected")

    val state: Flow<ChatState> = ctx.chatStore.data.map { read(it) }

    private fun read(p: Preferences): ChatState {
        val list = runCatching {
            val a = JSONArray(p[kList] ?: "[]")
            List(a.length()) { i -> a.getJSONObject(i).let {
                ChatSource(ChatPlatform.valueOf(it.getString("p")), it.getString("ref"), it.optBoolean("on", true)) } }
        }.getOrDefault(emptyList())
        val sel = runCatching { p[kSel]?.let { ChatPlatform.valueOf(it) } }.getOrNull()
        return ChatState(list, sel?.takeIf { s -> list.any { it.platform == s } })
    }

    private suspend fun mutate(block: (ChatState) -> ChatState) = ctx.chatStore.edit { p ->
        val n = block(read(p))
        p[kList] = JSONArray(n.sources.map { JSONObject().put("p", it.platform.name).put("ref", it.ref).put("on", it.enabled) }).toString()
        n.selected?.let { p[kSel] = it.name } ?: p.remove(kSel)
    }

    suspend fun set(platform: ChatPlatform, ref: String) = mutate { st ->
        val others = st.sources.filter { it.platform != platform }
        val old = st.sources.firstOrNull { it.platform == platform }
        st.copy(sources = others + ChatSource(platform, ref, old?.enabled ?: true), selected = st.selected ?: platform)
    }
    suspend fun setEnabled(platform: ChatPlatform, on: Boolean) = mutate { st ->
        st.copy(sources = st.sources.map { if (it.platform == platform) it.copy(enabled = on) else it })
    }
    suspend fun remove(platform: ChatPlatform) = mutate { st ->
        val left = st.sources.filter { it.platform != platform }
        st.copy(sources = left, selected = if (st.selected == platform) left.firstOrNull()?.platform else st.selected)
    }
    suspend fun select(platform: ChatPlatform) = mutate { it.copy(selected = platform) }
}
