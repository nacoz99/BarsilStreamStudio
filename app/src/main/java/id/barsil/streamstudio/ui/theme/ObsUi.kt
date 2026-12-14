package id.barsil.streamstudio.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import id.barsil.streamstudio.data.tr
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Komponen bersama supaya semua tab tampil seragam, mirip dock di OBS Studio:
 * judul layar di atas, lalu panel-panel datar dengan strip judul huruf kapital.
 */

/** Aksi kembali ke Beranda; null di layar yang ada di bar menu. */
val LocalBack = compositionLocalOf<(() -> Unit)?> { null }

/** Judul layar + (opsional) keterangan kecil, dan slot di kanan untuk tombol atau status. */
@Composable
fun ScreenHeader(title: String, subtitle: String? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Panah kembali untuk layar yang dibuka dari Beranda.
        LocalBack.current?.let { back ->
            IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Kembali", "Back")) }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** Panel datar dengan strip judul, seperti dock "Scenes" atau "Audio Mixer" di OBS. */
@Composable
fun DockPanel(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val glass = BarsilColors.current.id == "glass"
    if (!glass) {
        // Kartu membulat dengan judul di dalamnya.
        val card = RoundedCornerShape(18.dp)
        Column(modifier.fillMaxWidth().clip(card).background(BarsilColors.Panel).border(1.dp, BarsilColors.Line.copy(alpha = 0.6f), card)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(start = 16.dp, end = 8.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                action?.invoke(this)
            }
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
        return
    }
    val shape = RoundedCornerShape(if (glass) 22.dp else 10.dp)
    val rim = if (glass) Modifier.border(1.dp,
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.04f))), shape) else Modifier
    Column(modifier.fillMaxWidth().clip(shape).background(BarsilColors.Panel).then(rim)) {
        Row(Modifier.fillMaxWidth().background(BarsilColors.PanelHigh).heightIn(min = 36.dp).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title.uppercase(), Modifier.weight(1f), color = BarsilColors.Muted,
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            action?.invoke(this)
        }
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** Lencana status kecil dengan titik warna, contoh: ● LIVE. */
@Composable
fun StatusPill(text: String, color: Color) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(BarsilColors.Panel).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(text, color = color, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

/** Teks petunjuk kecil berwarna redup. */
@Composable
fun HintText(text: String) =
    Text(text, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)

/** Baris saklar: judul (+ keterangan kecil) di kiri, Switch di kanan. */
@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked, onChange, enabled = enabled)
    }
}

/** Kotak ikon berwarna berukuran kecil. */
@Composable
fun IconBadge(icon: ImageVector, color: Color, size: Int = 36) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)).background(color), Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size((size * 0.55f).dp))
    }
}
