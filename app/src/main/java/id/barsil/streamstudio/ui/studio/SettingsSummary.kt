package id.barsil.streamstudio.ui.studio

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.barsil.streamstudio.data.SettingsRepository
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Ringkasan pengaturan siaran yang sedang dipakai: resolusi, FPS, bitrate, dan orientasi. Kecil dan hanya untuk dibaca. */
@Composable
fun SettingsSummary() {
    val ctx = LocalContext.current
    val cfg by remember { SettingsRepository(ctx.applicationContext).settings }.collectAsStateWithLifecycle(initialValue = null)
    val c = cfg ?: return
    val short = if (c.canvasWidth > 0) minOf(c.canvasWidth, c.canvasHeight) else c.height
    val chips = listOf(
        "${short}p", "${c.fps} FPS", "${c.videoKbps} kbps",
        if (c.portrait) tr("Potret 9:16", "Portrait 9:16") else tr("Lanskap 16:9", "Landscape 16:9")
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        chips.forEach { label ->
            Surface(shape = RoundedCornerShape(50), color = BarsilColors.PanelHigh) {
                Text(label, Modifier.padding(horizontal = 10.dp, vertical = 3.dp), color = BarsilColors.Muted,
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
