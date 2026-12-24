package id.barsil.streamstudio.ui.theme

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Satu set warna aplikasi. */
class Palette(
    val id: String, val isLight: Boolean,
    val background: Color, val panel: Color, val panelHigh: Color, val line: Color,
    val muted: Color, val text: Color, val accent: Color, val cyan: Color, val live: Color
)

object BarsilColors {
    /** Putih bersih dengan merah menyala. */
    val light = Palette("terang", true, Color(0xFFFFFFFF), Color(0xFFF4F4F6), Color(0xFFE9E9ED), Color(0xFFDADAE0),
        Color(0xFF6B6B76), Color(0xFF15151B), Color(0xFFFF0033), Color(0xFFFF0033), Color(0xFFC2001F))
    /** Hitam kebiruan dengan merah yang lebih terang supaya tetap jelas di latar gelap. */
    val dark = Palette("gelap", false, Color(0xFF0F0F13), Color(0xFF1A1A20), Color(0xFF26262E), Color(0xFF34343E),
        Color(0xFFA0A0AC), Color(0xFFF5F5F8), Color(0xFFFF2D55), Color(0xFFFF2D55), Color(0xFFFF6B6B))

    /** "auto" mengikuti mode gelap/terang HP, "light" selalu terang, "dark" selalu gelap. */
    var mode by mutableStateOf("auto")
        private set
    private var systemDark by mutableStateOf(false)

    /** Dibaca lewat state Compose, jadi semua layar ikut berubah begitu mode diganti. */
    val current: Palette get() = when (mode) {
        "light" -> light
        "dark" -> dark
        else -> if (systemDark) dark else light
    }

    val Background: Color get() = current.background
    val Panel: Color get() = current.panel
    val PanelHigh: Color get() = current.panelHigh
    val Line: Color get() = current.line
    val Muted: Color get() = current.muted
    val Accent: Color get() = current.accent
    val Cyan: Color get() = current.cyan
    /** Warna tulisan utama: hitam di mode terang, putih di mode gelap. */
    val Ink: Color get() = current.text
    val Live: Color get() = current.live

    private const val PREFS = "barsil_theme"

    /**
     * Dipanggil saat aplikasi dibuka. Ketika HP berpindah mode gelap/terang, Android membuat ulang layar
     * ini, jadi pembacaan mode HP di sini selalu mutakhir.
     */
    fun load(ctx: Context) {
        val saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("mode", "auto")
        mode = if (saved == "light" || saved == "dark") saved else "auto"
        systemDark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    fun select(ctx: Context, newMode: String) {
        mode = newMode
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("mode", newMode).apply()
    }
}

@Composable
fun BarsilTheme(content: @Composable () -> Unit) {
    val p = BarsilColors.current
    val scheme = if (p.isLight) lightColorScheme(
        primary = p.text, onPrimary = p.background, secondary = p.cyan,
        secondaryContainer = p.accent.copy(alpha = 0.22f), onSecondaryContainer = p.text,
        background = p.background, onBackground = p.text,
        surface = p.panel, onSurface = p.text, surfaceVariant = p.panelHigh, onSurfaceVariant = p.muted,
        outline = p.line, outlineVariant = p.line, error = p.live
    ) else darkColorScheme(
        primary = p.text, onPrimary = p.background, secondary = p.cyan,
        secondaryContainer = p.accent.copy(alpha = 0.32f), onSecondaryContainer = p.text,
        background = p.background, onBackground = p.text,
        surface = p.panel, onSurface = p.text, surfaceVariant = p.panel, onSurfaceVariant = p.muted,
        outline = p.line, outlineVariant = p.line, error = p.live
    )
    // Warna ikon bilah status/navigasi dan latar jendela mengikuti tema.
    val view = LocalView.current
    SideEffect {
        val w = (view.context as? Activity)?.window ?: return@SideEffect
        val c = WindowCompat.getInsetsController(w, view)
        c.isAppearanceLightStatusBars = p.isLight
        c.isAppearanceLightNavigationBars = p.isLight
        w.setBackgroundDrawable(ColorDrawable(p.background.toArgb()))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
