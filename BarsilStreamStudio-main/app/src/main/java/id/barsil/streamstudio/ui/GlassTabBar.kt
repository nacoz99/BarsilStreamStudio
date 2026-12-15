package id.barsil.streamstudio.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlin.math.abs

/** Lensa kaca: memperbesar isi, membiaskan tepinya, dan memberi pinggiran pelangi. */
private const val LENS = """
uniform shader content;
uniform float2 c;
uniform float2 h;
uniform float p;
uniform float px;

half4 main(float2 xy) {
  float2 d = xy - c;
  float2 q = abs(d) - h + h.y;
  float sd = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - h.y;
  if (p < 0.01 || sd > 0.0) return content.eval(xy);
  float k = 1.0 - clamp(-sd / (h.y * 0.5), 0.0, 1.0);
  k = k * k;
  float s = 1.0 - 0.14 * p + 0.30 * p * k;
  float ab = 0.09 * p * k;
  half4 g = content.eval(c + d * s);
  half4 r = content.eval(c + d * (s + ab));
  half4 b = content.eval(c + d * (s - ab));
  float rim = (1.0 - smoothstep(0.0, 3.0 * px, -sd)) * p;
  float a = atan(d.y, d.x) * 2.0;
  float3 rainbow = 0.5 + 0.5 * float3(cos(a), cos(a + 2.1), cos(a + 4.2));
  float3 col = float3(r.r, g.g, b.b) + rainbow * rim * 0.45;
  float al = max(float(g.a), rim * 0.6);
  return half4(half3(min(col, float3(al))), half(al));
}
"""

private class Lens { val shader = if (Build.VERSION.SDK_INT >= 33) RuntimeShader(LENS) else null }

/** Menu kaca: ketuk, atau tahan lalu geser gelembungnya dan lepas di menu yang dituju. */
@Composable
fun GlassTabBar(items: List<Pair<String, ImageVector>>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val density = LocalDensity.current
    val light = BarsilColors.current.isLight
    val ink = if (light) Color.Black else Color.White
    val pick by rememberUpdatedState(onSelect)
    // Semua warna diambil dari tema yang dipilih.
    val panel = BarsilColors.Panel
    val accent = BarsilColors.Cyan
    var finger by remember { mutableStateOf<Float?>(null) }
    val lens = remember { Lens() }

    BoxWithConstraints(modifier.navigationBarsPadding().fillMaxWidth().height(92.dp)) {
        val side = with(density) { 12.dp.toPx() }
        val item = (constraints.maxWidth - side * 2) / items.size
        val mid = with(density) { 46.dp.toPx() }
        val half = with(density) { 32.dp.toPx() }
        fun centerOf(i: Int) = side + item * (i + 0.5f)
        val target = finger?.coerceIn(centerOf(0), centerOf(items.lastIndex)) ?: centerOf(selected.coerceAtLeast(0))
        val x by animateFloatAsState(target, spring(dampingRatio = 0.72f, stiffness = 420f), label = "x")
        val press by animateFloatAsState(if (finger != null) 1f else 0f,
            spring(dampingRatio = 0.55f, stiffness = 500f), label = "press")
        // Gelembung melar saat bergerak cepat, seperti cairan.
        val stretch = (abs(target - x) * 0.25f).coerceAtMost(item * 0.35f)
        val lw = item / 2 * (1f + 0.30f * press) + stretch
        val lh = half * (0.86f + 0.50f * press) - stretch * 0.12f

        Box(Modifier.fillMaxSize().graphicsLayer {
            val s = lens.shader
            renderEffect = if (Build.VERSION.SDK_INT >= 33 && s != null && press > 0.01f) {
                s.setFloatUniform("c", x, mid)
                s.setFloatUniform("h", lw, lh)
                s.setFloatUniform("p", press.coerceIn(0f, 1f))
                s.setFloatUniform("px", density.density)
                RenderEffect.createRuntimeShaderEffect(s, "content").asComposeRenderEffect()
            } else null
        }.drawBehind {
            val top = Offset(side, mid - half)
            val bar = Size(size.width - side * 2, half * 2)
            val round = CornerRadius(half)
            drawRoundRect(panel.copy(alpha = 0.95f), top, bar, round)
            // Kilau kaca: terang di atas, tipis di bawah.
            drawRoundRect(Brush.verticalGradient(listOf(ink.copy(alpha = 0.10f), Color.Transparent), mid - half, mid + half),
                top, bar, round)
            drawRoundRect(Brush.verticalGradient(listOf(ink.copy(alpha = 0.45f), ink.copy(alpha = 0.08f), ink.copy(alpha = 0.25f)),
                mid - half, mid + half), top, bar, round, style = Stroke(1.dp.toPx()))
            val at = Offset(x - lw, mid - lh)
            val pill = Size(lw * 2, lh * 2)
            drawRoundRect(accent.copy(alpha = 0.15f + 0.05f * press), at, pill, CornerRadius(lh))
            drawRoundRect(accent.copy(alpha = 0.55f * press.coerceIn(0f, 1f)), at, pill, CornerRadius(lh), style = Stroke(1.dp.toPx()))
        }) {
            Row(Modifier.align(Alignment.Center).padding(horizontal = 12.dp).fillMaxWidth().height(64.dp)
                .pointerInput(item, items.size) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var last = down.position.x
                        finger = side + last
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            last = change.position.x
                            finger = side + last
                            change.consume()
                            if (!change.pressed) break
                        }
                        finger = null
                        pick((last / item).toInt().coerceIn(0, items.lastIndex))
                    }
                }) {
                items.forEachIndexed { i, (label, icon) ->
                    val on = i == selected
                    val tint = if (on) accent else ink.copy(alpha = 0.6f)
                    Column(Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) {
                        role = Role.Tab
                        this.selected = on
                        onClick { pick(i); true }
                    }, Arrangement.Center, Alignment.CenterHorizontally) {
                        Icon(icon, null, Modifier.size(24.dp), tint = tint)
                        Text(label, color = tint, fontSize = 10.sp, maxLines = 1,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
    }
}
