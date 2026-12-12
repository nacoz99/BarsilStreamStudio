package id.barsil.streamstudio.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.data.LiveSession
import id.barsil.streamstudio.ui.theme.BarsilColors
import id.barsil.streamstudio.ui.theme.DockPanel
import id.barsil.streamstudio.ui.theme.HintText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Rangkuman siaran terakhir (atau yang sedang berjalan). [now] dipakai untuk durasi yang terus bergerak. */
@Composable
fun SessionPanel(now: Long) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { LiveSession.load(ctx) }
    val stats by LiveSession.stats.collectAsState()
    val s = stats

    DockPanel(if (s?.running == true) "Sesi live ini" else "Sesi terakhir live") {
        if (s == null) {
            HintText("Belum ada sesi. Rangkumannya muncul setelah Anda siaran.")
            return@DockPanel
        }
        val sec = if (s.running) ((now - s.startMs) / 1000).coerceAtLeast(0) else s.durationSec
        fun tt(value: String) = if (s.tiktok) value else "—"
        HintText("Mulai " + SimpleDateFormat("d MMM yyyy, HH:mm", Locale("id")).format(Date(s.startMs)))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box1("Durasi", "%02d:%02d:%02d".format(sec / 3600, sec % 3600 / 60, sec % 60), "", Modifier.weight(1f))
            Box1("Peak penonton", tt("%,d".format(s.peak)), "", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box1("Gift masuk", tt("%,d".format(s.gifts)), if (s.tiktok) "%,d koin".format(s.diamonds) else "", Modifier.weight(1f))
            Box1("Follower baru", tt("+%,d".format(s.followers)), "", Modifier.weight(1f))
        }
        if (!s.tiktok) HintText("Peak, gift, dan follower hanya dari TikTok. Aktifkan akun TikTok di Koneksi sebelum siaran.")
    }
}

@Composable
private fun Box1(label: String, value: String, extra: String, modifier: Modifier) =
    Column(modifier.clip(RoundedCornerShape(10.dp)).background(BarsilColors.Cyan.copy(alpha = 0.08f))
        .padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(label, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.titleMedium)
        if (extra.isNotEmpty()) Text(extra, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
    }
