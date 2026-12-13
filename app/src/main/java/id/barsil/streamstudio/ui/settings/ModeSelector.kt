package id.barsil.streamstudio.ui.settings

import id.barsil.streamstudio.data.tr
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Mode tanpa stream key sudah dibuka untuk semua pengguna. Ubah jadi false untuk menguncinya lagi. */
const val FREE_MODE_READY = true

/** Bisa dipakai kalau sudah dirilis, atau dibuka untuk uji coba di HP ini (tahan tombolnya). */
fun freeModeAllowed(ctx: Context) = FREE_MODE_READY ||
    ctx.getSharedPreferences("studio_mode", Context.MODE_PRIVATE).getBoolean("testFree", false)

private val KeyColor = Color(0xFF1565C0)    // biru
private val FreeColor = Color(0xFFE65100)   // oranye

/** Dua tombol besar berwarna: mode yang aktif terisi penuh, yang lain hanya bergaris. */
@Composable
fun ModeSelector(withKey: Boolean, enabled: Boolean, onPick: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(freeModeAllowed(ctx)) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        ModeButton(tr("PAKAI\nSTREAM KEY", "USE\nSTREAM KEY"), KeyColor, withKey, enabled, Modifier.weight(1f)) { onPick(true) }
        ModeButton(
            if (FREE_MODE_READY) tr("TANPA\nSTREAM KEY", "NO\nSTREAM KEY") else if (ready) tr("TANPA STREAM KEY\nUji coba", "NO STREAM KEY\nTrial") else tr("TANPA\nSTREAM KEY\nSegera hadir", "NO\nSTREAM KEY\nComing soon"),
            if (ready) FreeColor else Color.Gray, !withKey, enabled, Modifier.weight(1f),
            longClick = {
                ctx.getSharedPreferences("studio_mode", Context.MODE_PRIVATE).edit().putBoolean("testFree", true).apply()
                ready = true
            }) { if (ready) onPick(false) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ModeButton(label: String, color: Color, on: Boolean, enabled: Boolean, modifier: Modifier,
                       longClick: (() -> Unit)? = null, click: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.height(88.dp).clip(shape)
        .background(if (on) color else color.copy(alpha = 0.14f))
        .border(2.dp, color, shape)
        .combinedClickable(enabled = enabled, onLongClick = longClick, onClick = click), Alignment.Center) {
        Text((if (on) "✓ " else "") + label, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
            color = if (on) Color.White else MaterialTheme.colorScheme.onBackground)
    }
}
