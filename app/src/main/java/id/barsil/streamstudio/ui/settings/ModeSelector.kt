package id.barsil.streamstudio.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Mode tanpa stream key belum diuji. Ubah jadi true untuk menyalakannya lagi. */
const val FREE_MODE_READY = false

private val KeyColor = Color(0xFF1565C0)    // biru
private val FreeColor = Color(0xFFE65100)   // oranye

/** Dua tombol besar berwarna: mode yang aktif terisi penuh, yang lain hanya bergaris. */
@Composable
fun ModeSelector(withKey: Boolean, enabled: Boolean, onPick: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        ModeButton("PAKAI\nSTREAM KEY", KeyColor, withKey, enabled, Modifier.weight(1f)) { onPick(true) }
        ModeButton(if (FREE_MODE_READY) "TANPA\nSTREAM KEY" else "TANPA\nSTREAM KEY\nSegera hadir",
            if (FREE_MODE_READY) FreeColor else Color.Gray, !withKey, enabled && FREE_MODE_READY, Modifier.weight(1f)) { onPick(false) }
    }
}

@Composable
private fun ModeButton(label: String, color: Color, on: Boolean, enabled: Boolean, modifier: Modifier, click: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.height(88.dp).clip(shape)
        .background(if (on) color else color.copy(alpha = 0.14f))
        .border(2.dp, color, shape)
        .clickable(enabled = enabled, onClick = click), Alignment.Center) {
        Text((if (on) "✓ " else "") + label, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
            color = if (on) Color.White else MaterialTheme.colorScheme.onBackground)
    }
}
