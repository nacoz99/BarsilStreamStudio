package id.barsil.streamstudio.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Pembatas yang bisa dibuka-tutup: bagian yang jarang dipakai disimpan di sini supaya layar utama ringkas. */
@Composable
fun MoreSectionHeader(open: Boolean, hint: String, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(BarsilColors.Panel)
        .clickable(onClick = onToggle).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(tr("Lainnya", "More"), style = MaterialTheme.typography.titleSmall)
            Text(hint, color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
        }
        Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, tint = BarsilColors.Muted)
    }
}
