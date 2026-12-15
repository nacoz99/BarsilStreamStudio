package id.barsil.streamstudio.ui.settings

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalContext
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.service.RemoteService
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.DockPanel
import kotlinx.coroutines.delay

/** Nyalakan remote agar siaran, scene, elemen, suara, dan komentar bisa dikendalikan atau dibaca dari HP lain. */
@Composable
fun RemoteCard() {
    val ctx = LocalContext.current
    val on by RemoteService.running.collectAsState()
    var pin by remember { mutableStateOf(RemoteService.pinOf(ctx)) }
    var addresses by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(on) { while (on) { addresses = RemoteService.addresses(); delay(3000) } }

    DockPanel(tr("Remote dari HP lain", "Remote from another phone")) {
        Button({ if (on) RemoteService.stop(ctx) else RemoteService.start(ctx) }, Modifier.fillMaxWidth()) {
            Text(if (on) tr("MATIKAN REMOTE", "TURN REMOTE OFF") else tr("NYALAKAN REMOTE", "TURN REMOTE ON"))
        }
        if (on) {
            Text(tr("Buka di Safari/Chrome HP kedua:", "Open in Safari/Chrome on the second phone:"), style = MaterialTheme.typography.bodySmall)
            if (addresses.isEmpty()) Text(tr("Sambungkan ke Wi-Fi atau nyalakan hotspot dulu.", "Connect to Wi-Fi or turn on a hotspot first."),
                color = BarsilColors.Muted)
            addresses.forEach { Text(it, style = MaterialTheme.typography.titleMedium, color = BarsilColors.Cyan) }
            Text("PIN: $pin", style = MaterialTheme.typography.titleMedium)
            TextButton({ pin = RemoteService.newPin(ctx) }) { Text(tr("GANTI PIN", "NEW PIN")) }
        }
        Text(tr("Kedua HP harus di Wi-Fi atau hotspot yang sama. Jangan dipakai di Wi-Fi umum.",
            "Both phones must be on the same Wi-Fi or hotspot. Do not use it on public Wi-Fi."),
            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
    }
}
