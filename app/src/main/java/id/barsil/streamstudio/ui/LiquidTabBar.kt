package id.barsil.streamstudio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Menu bawah "cair": bilah berwarna aksen dengan lekukan, dan gelembung menu terpilih yang melayang di dalamnya.
 * Saat berpindah, gelembung melompat dan lekukannya menyusul sambil melar seperti cairan.
 * Ketuk, atau tahan lalu geser gelembungnya.
 */
@Composable
fun LiquidTabBar(items: List<Pair<String, ImageVector>>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val density = LocalDensity.current
    val pick by rememberUpdatedState(onSelect)
    // Warna bilah mengikuti tema HP: hitam saat mode gelap, putih saat mode terang.
    val pal = BarsilColors.current
    val bar = if (pal.isLight) Color.White else Color.Black
    val edge = pal.line
    val ink = pal.text
    // Tiap menu punya warna ikon sendiri; cukup terang untuk terlihat di latar hitam maupun putih.
    val tabColors = listOf(Color(0xFFEF4444), Color(0xFF3B82F6), Color(0xFF22C55E), Color(0xFFF59E0B), Color(0xFFA855F7), Color(0xFF06B6D4))
    var finger by remember { mutableStateOf<Float?>(null) }

    BoxWithConstraints(modifier.navigationBarsPadding().fillMaxWidth().height(94.dp)) {
        val px = density.density
        val width = constraints.maxWidth.toFloat()
        val item = width / items.size
        fun centerOf(i: Int) = item * (i + 0.5f)
        val target = finger?.coerceIn(centerOf(0), centerOf(items.lastIndex)) ?: centerOf(selected.coerceAtLeast(0))

        // Gelembung bergerak lincah, lekukan menyusul lebih lambat: selisihnya yang membuat bentuk melar.
        val bubbleX by animateFloatAsState(target, spring(dampingRatio = 0.6f, stiffness = 520f), label = "bubble")
        val notchX by animateFloatAsState(target, spring(dampingRatio = 0.85f, stiffness = 260f), label = "notch")
        val pop = remember { Animatable(0f) }
        LaunchedEffect(selected) {
            pop.snapTo(1f)
            pop.animateTo(0f, spring(dampingRatio = 0.38f, stiffness = 260f))
        }

        val barH = 64 * px; val top = 30 * px
        val r = 26 * px; val rg = 32 * px; val corner = 22 * px
        val stretch = (abs(bubbleX - notchX) * 0.5f).coerceAtMost(26 * px)
        val w = rg * 1.9f + stretch
        val depth = rg + 4 * px
        val cy = top + 4 * px - pop.value * 11 * px

        Canvas(Modifier.fillMaxSize()) {
            val nx = notchX
            // Bilah penuh dipotong oleh cetakan lekukan. Memotong (bukan menyambung garis) membuat bentuknya
            // tetap utuh saat lekukan menyentuh atau melewati tepi layar di menu pertama dan terakhir.
            val barShape = Path().apply {
                addRoundRect(RoundRect(0f, top, width, top + barH + 400f, CornerRadius(corner)))
            }
            val cutter = Path().apply {
                moveTo(nx - w, top - 30 * px)
                lineTo(nx - w, top)
                cubicTo(nx - w * 0.5f, top, nx - rg * 0.9f, top + depth, nx, top + depth)
                cubicTo(nx + rg * 0.9f, top + depth, nx + w * 0.5f, top, nx + w, top)
                lineTo(nx + w, top - 30 * px)
                close()
            }
            val p = Path.combine(PathOperation.Difference, barShape, cutter)
            drawPath(p, bar)
            drawCircle(bar, r, Offset(bubbleX, cy))
            // Garis tipis supaya bilah putih tetap terlihat di latar putih.
            drawPath(p, edge, style = Stroke(width = 1f * px))
            drawCircle(edge, r, Offset(bubbleX, cy), style = Stroke(width = 1f * px))
        }

        // Ikon menu terpilih ada di dalam gelembung; ikon lain di bilah.
        val sel = selected.coerceIn(0, items.lastIndex)
        Icon(items[sel].second, null, Modifier.size(26.dp).offset {
            IntOffset((bubbleX - 13 * px).roundToInt(), (cy - 13 * px).roundToInt())
        }, tint = tabColors[sel % tabColors.size])

        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp)
            .pointerInput(item, items.size) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var last = down.position.x
                    finger = last
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        last = change.position.x
                        finger = last
                        change.consume()
                        if (!change.pressed) break
                    }
                    finger = null
                    pick((last / item).toInt().coerceIn(0, items.lastIndex))
                }
            }) {
            items.forEachIndexed { i, (label, icon) ->
                val on = i == selected
                Column(Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) {
                    role = Role.Tab
                    this.selected = on
                    onClick { pick(i); true }
                }, Arrangement.Bottom, Alignment.CenterHorizontally) {
                    if (on) Spacer(Modifier.height(24.dp))
                    else Icon(icon, null, Modifier.size(24.dp), tint = tabColors[i % tabColors.size].copy(alpha = 0.85f))
                    Text(label, color = ink.copy(alpha = if (on) 1f else 0.7f), fontSize = 10.sp, maxLines = 1,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                }
            }
        }
    }
}
