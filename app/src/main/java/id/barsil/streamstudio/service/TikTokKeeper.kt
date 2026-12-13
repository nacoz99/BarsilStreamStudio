package id.barsil.streamstudio.service

import android.content.Context
import id.barsil.streamstudio.BuildConfig
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

/**
 * Menjaga koneksi TikTok selama sesi tanpa stream key. Sebelum akun mulai live, sambungan memang belum
 * berhasil, jadi dicoba lagi berkala. Batalkan coroutine-nya untuk berhenti.
 */
suspend fun keepTikTokConnected(ctx: Context) {
    TikTokChatHub.sessionOn = true
    ChatRepository(ctx).state
        .map { c -> c.sources.firstOrNull { it.platform == ChatPlatform.TIKTOK && it.enabled }?.ref }
        .distinctUntilChanged()
        .collectLatest { user ->
            if (user == null) return@collectLatest
            var tries = 0
            // Menunggu sampai live dimulai: 10 menit pertama tiap 20 detik, setelah itu tiap 1 menit.
            while (true) {
                if (!TikTokChatHub.active) { tries++; TikTokChatHub.ensure(user, BuildConfig.EULER_API_KEY) }
                delay(if (tries < 30) 20_000L else 60_000L)
            }
        }
}
