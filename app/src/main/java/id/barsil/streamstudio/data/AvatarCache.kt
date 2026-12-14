package id.barsil.streamstudio.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Foto profil penonton: diunduh sekali, disimpan di memori, dipakai bersama oleh jendela chat melayang
 * dan dock chat. Gagal mengunduh tidak pernah mengganggu chat; tampilannya kembali ke lingkaran berhuruf.
 */
object AvatarCache {
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
    private val cache = LruCache<String, Bitmap>(150)
    private val failedAt = HashMap<String, Long>()
    private val inflight = HashMap<String, Deferred<Bitmap?>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())

    /** Bitmap bila sudah ada di memori, tanpa mengunduh. */
    fun peek(url: String): Bitmap? = if (url.isBlank()) null else cache.get(url)

    suspend fun fetch(url: String): Bitmap? {
        if (!url.startsWith("https://")) return null
        cache.get(url)?.let { return it }
        val job = synchronized(this) {
            val t = failedAt[url]
            if (t != null && System.currentTimeMillis() - t < 60_000) return null   // jangan mengulang terus-menerus
            inflight.getOrPut(url) { scope.async { download(url) } }
        }
        val b = job.await()
        synchronized(this) {
            inflight.remove(url)
            if (b == null) { failedAt[url] = System.currentTimeMillis() } else { failedAt.remove(url); cache.put(url, b) }
            Unit
        }
        return b
    }

    /** Versi untuk View biasa: [onReady] dipanggil di thread utama. */
    fun load(url: String, onReady: (Bitmap) -> Unit) {
        peek(url)?.let { onReady(it); return }
        if (!url.startsWith("https://")) return
        scope.launch { fetch(url)?.let { b -> main.post { onReady(b) } } }
    }

    private fun download(url: String): Bitmap? = runCatching {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) return@use null
            val bytes = r.body?.bytes() ?: return@use null
            if (bytes.size > 2_000_000) return@use null
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            var s = 1
            while (o.outWidth / (s * 2) >= 128 && o.outHeight / (s * 2) >= 128) s *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
        }
    }.getOrNull()
}
