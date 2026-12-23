package id.barsil.streamstudio.ui.settings

import id.barsil.streamstudio.data.tr
import id.barsil.streamstudio.ui.theme.BarsilColors
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.ui.unit.dp

/** Mode tanpa stream key sudah dibuka untuk semua pengguna. Ubah jadi false untuk menguncinya lagi. */
const val FREE_MODE_READY = true

/** Bisa dipakai kalau sudah dirilis, atau dibuka untuk uji coba di HP ini (tahan tombolnya). */
fun freeModeAllowed(ctx: Context) = FREE_MODE_READY ||
    ctx.getSharedPreferences("studio_mode", Context.MODE_PRIVATE).getBoolean("testFree", false)

/** Dua pilihan mode: yang aktif ditandai warna aksen aplikasi, yang lain polos. */
@Composable
fun ModeSelector(withKey: Boolean, enabled: Boolean, onPick: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(freeModeAllowed(ctx)) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        ModeTile(Icons.Default.VpnKey, tr("Pakai stream key", "Use stream key"), tr("Siaran dari aplikasi ini", "Stream from this app"),
            withKey, enabled, Modifier.weight(1f)) { onPick(true) }
        ModeTile(Icons.Default.Layers, tr("Tanpa stream key", "No stream key"),
            if (ready) tr("Overlay untuk live di aplikasi lain", "Overlay for lives in other apps") else tr("Segera hadir", "Coming soon"),
            !withKey, enabled && ready, Modifier.weight(1f),
            longClick = {
                ctx.getSharedPreferences("studio_mode", Context.MODE_PRIVATE).edit().putBoolean("testFree", true).apply()
                ready = true
            }) { if (ready) onPick(false) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ModeTile(icon: ImageVector, title: String, sub: String, on: Boolean, enabled: Boolean, modifier: Modifier,
                     longClick: (() -> Unit)? = null, click: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.heightIn(min = 84.dp).clip(shape)
        .background(if (on) BarsilColors.Accent.copy(alpha = 0.14f) else BarsilColors.Panel)
        .border(if (on) 2.dp else 1.dp, if (on) BarsilColors.Accent else BarsilColors.Line, shape)
        .combinedClickable(enabled = enabled || longClick != null, onLongClick = longClick, onClick = { if (enabled) click() })
        .padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (on) BarsilColors.Accent else BarsilColors.Muted)
            Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall,
                color = if (on) BarsilColors.Accent else MaterialTheme.colorScheme.onSurface)
            if (on) Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = BarsilColors.Accent)
        }
        Text(sub, color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
    }
}
