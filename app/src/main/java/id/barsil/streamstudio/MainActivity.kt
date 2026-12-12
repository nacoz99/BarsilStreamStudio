package id.barsil.streamstudio

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import id.barsil.streamstudio.service.ScreenSnapshot
import id.barsil.streamstudio.ui.BarsilApp
import id.barsil.streamstudio.ui.theme.BarsilTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id.barsil.streamstudio.ui.theme.BarsilColors.load(this)
        // Layar penuh: aplikasi tergambar sampai tepi bawah dan atas, bilah sistem transparan (seperti Instagram).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContent { BarsilTheme { BarsilApp() } }
    }
    override fun onStart() { super.onStart(); ScreenSnapshot.appVisible = true }
    override fun onStop() { ScreenSnapshot.appVisible = false; super.onStop() }
}
