package id.barsil.streamstudio.ui.preview

import id.barsil.streamstudio.data.tr
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Dua tombol besar untuk memilih arah siaran. [portrait] null = pengaturan belum terbaca. */
@Composable
fun CanvasPicker(portrait: Boolean?, enabled: Boolean, onPick: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            FilterChip(portrait == true, { onPick(true) }, { Text(tr("9:16 Potret", "9:16 Portrait")) },
                Modifier.weight(1f), enabled = enabled)
            FilterChip(portrait == false, { onPick(false) }, { Text(tr("16:9 Lanskap", "16:9 Landscape")) },
                Modifier.weight(1f), enabled = enabled)
        }
        if (!enabled) Text(tr("Hentikan siaran untuk mengganti arah.", "Stop the stream to change orientation."), color = BarsilColors.Muted,
            style = MaterialTheme.typography.bodySmall)
    }
}
