package id.barsil.streamstudio.ui.analytics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.data.TikTokChatHub
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.LocalBarInset
import id.barsil.streamstudio.ui.studio.RecordingCard
import id.barsil.streamstudio.ui.studio.SessionPanel
import id.barsil.streamstudio.ui.theme.*
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus

/** Angka-angka siaran. Semuanya dari data asli: chat TikTok yang tersambung dan catatan sesi di HP ini. */
@Composable
fun AnalyticsScreen() {
    val state by StreamStateHolder.state.collectAsState()
    val busy = state.status != StreamStatus.OFFLINE && state.status != StreamStatus.ERROR
    val viewers by TikTokChatHub.viewers.collectAsState()
    val peak by TikTokChatHub.peak.collectAsState()
    val lines by TikTokChatHub.lines.collectAsState()
    val top = remember(lines) { lines.groupingBy { it.user }.eachCount().entries.sortedByDescending { it.value }.take(5) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp + LocalBarInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader(tr("Analitik", "Analytics"), tr("Ringkasan siaran Anda", "Your stream at a glance"))
        DockPanel(tr("Ringkasan", "Summary"), action = { if (busy) StatusPill("Live", Color(0xFF22C55E)) }) {
            Row {
                Figure(Icons.Default.Visibility, viewers?.toString() ?: "—", tr("Penonton", "Viewers"), BarsilColors.Cyan, Modifier.weight(1f))
                Figure(Icons.Default.Forum, "%,d".format(lines.size), tr("Komentar", "Comments"), BarsilColors.Cyan, Modifier.weight(1f))
                Figure(Icons.Default.TrendingUp, if (peak > 0) "%,d".format(peak) else "—", tr("Puncak", "Peak"), BarsilColors.Live, Modifier.weight(1f))
            }
        }
        SessionPanel()
        DockPanel(tr("Komentator teraktif", "Most active commenters")) {
            if (top.isEmpty()) HintText(tr("Muncul setelah ada komentar TikTok.", "Shows up once TikTok comments arrive."))
            top.forEachIndexed { i, (user, n) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", Modifier.width(24.dp), color = BarsilColors.Cyan, fontWeight = FontWeight.Bold)
                    Text(user, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(tr("$n komentar", "$n comments"), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        RecordingCard(busy)
    }
}

@Composable
private fun Figure(icon: ImageVector, value: String, label: String, tint: Color, modifier: Modifier) =
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = tint)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
    }
