package id.barsil.streamstudio

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import id.barsil.streamstudio.data.UiPrefs
import kotlinx.coroutines.launch
import id.barsil.streamstudio.service.ScreenSnapshot
import id.barsil.streamstudio.ui.BarsilApp
import id.barsil.streamstudio.ui.WithIntro
import id.barsil.streamstudio.ui.theme.BarsilTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) {
        UiPrefs.load(base)
        if (UiPrefs.scale == 1f) return super.attachBaseContext(base)
        // Kerapatan layar diperkecil/diperbesar, jadi huruf, tombol, dan jarak ikut semua (termasuk dialog).
        val cfg = Configuration(base.resources.configuration)
        cfg.densityDpi = (cfg.densityDpi * UiPrefs.scale).toInt()
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id.barsil.streamstudio.ui.theme.BarsilColors.load(this)
        // Layar penuh: aplikasi tergambar sampai tepi bawah dan atas, bilah sistem transparan (seperti Instagram).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        id.barsil.streamstudio.data.Account.init(applicationContext)
        setContent { BarsilTheme { WithIntro { id.barsil.streamstudio.ui.LoginGate { BarsilApp() } } } }
        spotifyRedirect(intent)
    }

    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); spotifyRedirect(intent) }

    private fun spotifyRedirect(i: android.content.Intent?) {
        val uri = i?.data ?: return
        if (uri.scheme == "barsilstream") kotlinx.coroutines.MainScope().launch { id.barsil.streamstudio.data.SpotifyApi.handleRedirect(uri) }
    }
    override fun onStart() { super.onStart(); ScreenSnapshot.appVisible = true }
    override fun onStop() { ScreenSnapshot.appVisible = false; super.onStop() }
}
