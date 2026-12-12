package id.barsil.streamstudio.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object BarsilColors {
    val Background = Color(0xFF0B0F19); val Panel = Color(0xFF151B29)
    val Accent = Color(0xFF3B82F6); val Cyan = Color(0xFF22D3EE)
    val Live = Color(0xFFEF4444); val Muted = Color(0xFF8A94A8)
    val PanelHigh = Color(0xFF1C2438); val Line = Color(0xFF263049)
}

private val Scheme = darkColorScheme(
    primary = BarsilColors.Accent, secondary = BarsilColors.Cyan,
    background = BarsilColors.Background, surface = BarsilColors.Panel,
    surfaceVariant = BarsilColors.Panel, onBackground = Color(0xFFE6EAF2), onSurface = Color(0xFFE6EAF2)
)

@Composable
fun BarsilTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = Scheme, content = content)
