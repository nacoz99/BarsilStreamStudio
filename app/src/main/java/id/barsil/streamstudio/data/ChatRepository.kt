package id.barsil.streamstudio.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.chatStore by preferencesDataStore("barsil_chat")

enum class ChatPlatform(val label: String, val hint: String) {
    YOUTUBE("YouTube", "Link siaran atau ID video (11 huruf)"),
    TWITCH("Twitch", "Nama channel"),
    KICK("Kick", "Nama channel"),
    TROVO("Trovo", "Nama channel"),
    TIKTOK("TikTok (eksperimental)", "Username akun yang sedang live, contoh @namaakun"),
    FACEBOOK("Facebook", "Link video live (https://…)"),
    CUSTOM("Lainnya", "Link https:// dari situs yang diizinkan")
}

data class ChatSource(val id: String, val platform: ChatPlatform, val ref: String) {
    val name: String get() = "${platform.label.substringBefore(" (")}: ${ref.removePrefix("https://").take(24)}"
}
data class ChatState(val sources: List<ChatSource>, val selectedId: String?, val eulerKey: String = "")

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
    ChatPlatform.TIKTOK -> "https://www.tiktok.com/@$ref/live" // tidak dipakai di dock; TikTok memakai TikTokLiveClient
    ChatPlatform.FACEBOOK, ChatPlatform.CUSTOM -> ref
}

class ChatRepository(private val ctx: Context) {
    private val kList = stringPreferencesKey("sources")
    private val kSel = stringPreferencesKey("selected")
    private val kEuler = stringPreferencesKey("euler_key")

    val state: Flow<ChatState> = ctx.chatStore.data.map { read(it) }

    private fun read(p: Preferences): ChatState {
        val list = runCatching {
            val a = JSONArray(p[kList] ?: "[]")
            List(a.length()) { i -> a.getJSONObject(i).let {
                ChatSource(it.getString("id"), ChatPlatform.valueOf(it.getString("p")), it.getString("ref")) } }
        }.getOrDefault(emptyList())
        return ChatState(list, p[kSel]?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id, p[kEuler] ?: "")
    }

    private suspend fun mutate(block: (ChatState) -> ChatState) = ctx.chatStore.edit { p ->
        val n = block(read(p))
        p[kList] = JSONArray(n.sources.map { JSONObject().put("id", it.id).put("p", it.platform.name).put("ref", it.ref) }).toString()
        n.selectedId?.let { p[kSel] = it } ?: p.remove(kSel)
    }

    suspend fun add(platform: ChatPlatform, ref: String) {
        val s = ChatSource(UUID.randomUUID().toString(), platform, ref)
        mutate { it.copy(sources = it.sources + s, selectedId = s.id) }
    }
    suspend fun remove(id: String) = mutate { st ->
        val left = st.sources.filter { it.id != id }
        st.copy(sources = left, selectedId = if (st.selectedId == id) left.firstOrNull()?.id else st.selectedId)
    }
    suspend fun select(id: String) = mutate { it.copy(selectedId = id) }
    suspend fun setEulerKey(key: String) { ctx.chatStore.edit { it[kEuler] = key } }
}
