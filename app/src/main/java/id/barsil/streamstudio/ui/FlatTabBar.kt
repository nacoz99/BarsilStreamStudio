package id.barsil.streamstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Bar menu rata di bawah layar: ikon + nama, menu terpilih berwarna dengan garis bawah. */
@Composable
fun FlatTabBar(items: List<Pair<String, ImageVector>>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Column(modifier.fillMaxWidth().background(BarsilColors.Background).navigationBarsPadding()) {
        HorizontalDivider(color = BarsilColors.Line)
        Row(Modifier.fillMaxWidth().height(64.dp)) {
            items.forEachIndexed { i, (label, icon) ->
                val on = i == selected
                val tint = if (on) BarsilColors.Cyan else BarsilColors.Muted
                Column(Modifier.weight(1f).fillMaxHeight().selectable(on, role = Role.Tab) { onSelect(i) },
                    Arrangement.Center, Alignment.CenterHorizontally) {
                    Icon(icon, null, Modifier.size(24.dp), tint = tint)
                    Text(label, color = tint, fontSize = 11.sp, maxLines = 1, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                    Spacer(Modifier.height(3.dp))
                    Box(Modifier.width(34.dp).height(2.dp).clip(RoundedCornerShape(1.dp))
                        .background(if (on) BarsilColors.Accent else Color.Transparent))
                }
            }
        }
    }
}
