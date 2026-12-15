package id.barsil.streamstudio.ui.studio

import id.barsil.streamstudio.data.tr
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
import id.barsil.streamstudio.data.UiPrefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Rangkuman siaran terakhir (atau yang sedang berjalan). Jam detiknya hanya menggerakkan panel ini. */
@Composable
fun SessionPanel() {
    val ctx = LocalContext.current
    val now by rememberNowMs()
    LaunchedEffect(Unit) { LiveSession.load(ctx) }
    val stats by LiveSession.stats.collectAsState()
    val s = stats

    DockPanel(if (s?.running == true) tr("Sesi live ini", "This live session") else tr("Sesi terakhir live", "Last live session")) {
        if (s == null) {
            HintText(tr("Belum ada sesi. Rangkumannya muncul setelah Anda siaran.", "No session yet. The summary appears after you stream."))
            return@DockPanel
        }
        val sec = if (s.running) ((now - s.startMs) / 1000).coerceAtLeast(0) else s.durationSec
        fun tt(value: String) = if (s.tiktok) value else "—"
        HintText(tr("Mulai ", "Started ") + SimpleDateFormat("d MMM yyyy, HH:mm", Locale(if (UiPrefs.english) "en" else "id")).format(Date(s.startMs)))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box1(tr("Durasi", "Duration"), "%02d:%02d:%02d".format(sec / 3600, sec % 3600 / 60, sec % 60), "", Modifier.weight(1f))
            Box1(tr("Peak penonton", "Peak viewers"), tt("%,d".format(s.peak)), "", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box1(tr("Gift masuk", "Gifts received"), tt("%,d".format(s.gifts)), if (s.tiktok) tr("%,d koin", "%,d coins").format(s.diamonds) else "", Modifier.weight(1f))
            Box1(tr("Follower baru", "New followers"), tt("+%,d".format(s.followers)), "", Modifier.weight(1f))
        }
        if (!s.tiktok) HintText(tr("Peak, gift, dan follower hanya dari TikTok. Aktifkan akun TikTok di Koneksi sebelum siaran.", "Peak, gifts, and followers are from TikTok only. Enable your TikTok account in Connect before streaming."))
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
