package id.barsil.streamstudio.ui.theme

import id.barsil.streamstudio.data.tr
import android.app.Activity
import android.content.Context
import android.graphics.drawable.ColorDrawable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Satu set warna aplikasi. */
class Palette(
    val id: String, private val name: String, val isLight: Boolean,
    val background: Color, val panel: Color, val panelHigh: Color, val line: Color,
    val muted: Color, val text: Color, val accent: Color, val cyan: Color, val live: Color
) {
    val liquidNav: Boolean get() = id == "liquid"
    val label: String get() = tr(name, when (id) {
        "malam" -> "Midnight blue"
        "hitam" -> "Black"
        "abu" -> "Gray"
        "abu_terang" -> "Light gray"
        "putih" -> "White"
        "liquid" -> "Liquid red"
        else -> name
    })
}

object BarsilColors {
    val palettes = listOf(
        // Putih bersih dengan merah menyala; menu bawahnya memakai gaya gelembung cair.
        Palette("liquid", "Merah cair", true, Color(0xFFFFFFFF), Color(0xFFF4F4F6), Color(0xFFE9E9ED), Color(0xFFDADAE0),
            Color(0xFF6B6B76), Color(0xFF15151B), Color(0xFFFF0033), Color(0xFFFF0033), Color(0xFFC2001F)),
        Palette("glass", "Glass", false, Color(0xFF0E0E11), Color(0xFF1B1B20), Color(0xFF29292F), Color(0xFF3A3A42),
            Color(0xFF9D9DA6), Color(0xFFF2F2F5), Color(0xFF8AB4FF), Color(0xFFFFFFFF), Color(0xFFFF5A52)),
        Palette("malam", "Biru malam", false, Color(0xFF0B0F19), Color(0xFF151B29), Color(0xFF1C2438), Color(0xFF263049),
            Color(0xFF8A94A8), Color(0xFFE6EAF2), Color(0xFF3B82F6), Color(0xFF22D3EE), Color(0xFFEF4444)),
        Palette("hitam", "Hitam", false, Color(0xFF000000), Color(0xFF0E0E0F), Color(0xFF18181A), Color(0xFF28282B),
            Color(0xFF8B8B92), Color(0xFFEDEDEF), Color(0xFF3B82F6), Color(0xFF22D3EE), Color(0xFFEF4444)),
        Palette("abu", "Abu-abu", false, Color(0xFF1E2025), Color(0xFF2A2D34), Color(0xFF363A43), Color(0xFF454A55),
            Color(0xFFA3A8B3), Color(0xFFEEF0F4), Color(0xFF4F8EF7), Color(0xFF38D5EE), Color(0xFFF05A5A)),
        Palette("abu_terang", "Abu terang", true, Color(0xFFDDE0E6), Color(0xFFEDEFF3), Color(0xFFCBD0D9), Color(0xFFB7BDC9),
            Color(0xFF5B6372), Color(0xFF14171F), Color(0xFF2563EB), Color(0xFF0E7490), Color(0xFFDC2626)),
        Palette("putih", "Putih", true, Color(0xFFF3F5F9), Color(0xFFFFFFFF), Color(0xFFE8ECF3), Color(0xFFD3D9E4),
            Color(0xFF677085), Color(0xFF111827), Color(0xFF2563EB), Color(0xFF0891B2), Color(0xFFDC2626))
    )

    /** Dibaca lewat state Compose, jadi semua layar ikut berubah begitu tema diganti. */
    var current by mutableStateOf(palettes[0])
        private set

    val Background: Color get() = current.background
    val Panel: Color get() = current.panel
    val PanelHigh: Color get() = current.panelHigh
    val Line: Color get() = current.line
    val Muted: Color get() = current.muted
    val Accent: Color get() = current.accent
    val Cyan: Color get() = current.cyan
    val Live: Color get() = current.live

    private const val PREFS = "barsil_theme"

    fun load(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Sekali saja saat pertama kali ada tema ini: langsung dipakai. Bisa diganti lagi di Settings.
        if (!prefs.getBoolean("liquid_v1", false)) prefs.edit().putBoolean("liquid_v1", true).putString("id", "liquid").apply()
        val id = prefs.getString("id", null)
        current = palettes.firstOrNull { it.id == id } ?: palettes[0]
    }

    fun select(ctx: Context, p: Palette) {
        current = p
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("id", p.id).apply()
    }
}

@Composable
fun BarsilTheme(content: @Composable () -> Unit) {
    val p = BarsilColors.current
    val scheme = if (p.isLight) lightColorScheme(
        primary = p.accent, onPrimary = Color.White, secondary = p.cyan,
        secondaryContainer = p.accent.copy(alpha = 0.22f), onSecondaryContainer = p.text,
        background = p.background, onBackground = p.text,
        surface = p.panel, onSurface = p.text, surfaceVariant = p.panelHigh, onSurfaceVariant = p.muted,
        outline = p.line, outlineVariant = p.line, error = p.live
    ) else darkColorScheme(
        primary = p.accent, secondary = p.cyan,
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
