package id.barsil.streamstudio.ui.studio

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.service.OverlayModeService
import id.barsil.streamstudio.ui.theme.DockPanel

@Composable
fun OverlayModeCard(busy: Boolean) {
    val ctx = LocalContext.current
    val on by OverlayModeService.running.collectAsState()
    var note by remember { mutableStateOf<String?>(null) }
    DockPanel("Tanpa stream key (Game seluler)") {
        Text("Nyalakan overlay, lalu buka TikTok > LIVE > Game seluler. Alert dan mediashare ikut tersiar.")
        Button({
            when {
                on -> OverlayModeService.stop(ctx)
                !Settings.canDrawOverlays(ctx) -> {
                    note = "Izinkan \"Tampilkan di atas aplikasi lain\", lalu tekan tombol ini lagi."
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                }
                else -> { note = null; OverlayModeService.start(ctx) }
            }
        }, Modifier.fillMaxWidth(), enabled = on || !busy) { Text(if (on) "Matikan overlay" else "Nyalakan overlay") }
        if (on) OutlinedButton({
            val open = listOf("com.ss.android.ugc.trill", "com.zhiliaoapp.musically")
                .firstNotNullOfOrNull { ctx.packageManager.getLaunchIntentForPackage(it) }
            if (open != null) ctx.startActivity(open) else note = "Buka TikTok secara manual."
        }, Modifier.fillMaxWidth()) { Text("Buka TikTok") }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
