package id.barsil.streamstudio

import android.app.Application
import id.barsil.streamstudio.data.UiPrefs

/** Bahasa dimuat di sini supaya layanan (notifikasi, overlay) juga memakainya. */
class BarsilApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        UiPrefs.load(this)
        id.barsil.streamstudio.data.TikTokChatHub.loadPrefs(this)
        id.barsil.streamstudio.data.AppCache.start(this)
        id.barsil.streamstudio.service.SongRequest.init(this)
        id.barsil.streamstudio.data.CrashLog.install(this)
        id.barsil.streamstudio.update.UpdateCheck.schedule(this)
    }
}
