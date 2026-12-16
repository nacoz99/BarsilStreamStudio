package id.barsil.streamstudio.ui.studio


import androidx.compose.ui.draw.alpha
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.service.FloatingPanel
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.SwitchRow

/** Saklar panel tombol melayang; menyala = panel muncul begitu siaran atau rekaman dimulai. */
@Composable
fun FloatingPanelSwitch() {
    val ctx = LocalContext.current
    val isPro = id.barsil.streamstudio.ui.rememberPro()
    var on by remember { mutableStateOf(FloatingPanel.allowed(ctx)) }
    // Dibaca ulang setelah kembali dari halaman izin.
    LifecycleResumeEffect(Unit) {
        on = FloatingPanel.allowed(ctx)
        onPauseOrDispose {}
    }
    Box(Modifier.fillMaxWidth().alpha(if (isPro) 1f else 0.45f).clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel).padding(horizontal = 12.dp, vertical = 6.dp)) {
        SwitchRow((if (isPro) "" else "\uD83D\uDD12 ") + tr("Panel melayang saat live", "Floating panel while live"), on, { wanted ->
            if (!id.barsil.streamstudio.data.ProLock.active()) { id.barsil.streamstudio.data.ProLock.toast(ctx); return@SwitchRow }
            FloatingPanel.setEnabled(ctx, wanted)
            on = FloatingPanel.allowed(ctx)
            if (wanted && !on) ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)))
        }, tr("Bar bawah berisi tombol cepat dan komentar. Terlihat penonton bila menyiarkan layar.",
            "A bottom bar with quick buttons and comments. Viewers see it when you stream the screen."))
    }
}
