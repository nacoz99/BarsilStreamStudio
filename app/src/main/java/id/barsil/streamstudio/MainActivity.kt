package id.barsil.streamstudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import id.barsil.streamstudio.ui.BarsilApp
import id.barsil.streamstudio.ui.theme.BarsilTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BarsilTheme { BarsilApp() } }
    }
}
