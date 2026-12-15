package id.barsil.streamstudio.ui.preview

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import id.barsil.streamstudio.data.Source

/** Menampilkan video di dalam kotaknya dengan potongan, rotasi, dan cermin; rumusnya sama dengan siaran. */
@Composable
fun VideoFrame(src: Source, aspect: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), Alignment.Center) {
        val cw = constraints.maxWidth.toFloat(); val ch = constraints.maxHeight.toFloat()
        if (cw <= 0f || ch <= 0f) return@BoxWithConstraints
        val rot = ((src.rotation % 360) + 360) % 360
        val odd = rot % 180 != 0
        val tw = (1f - src.cropL - src.cropR).coerceAtLeast(0.1f)
        val th = (1f - src.cropT - src.cropB).coerceAtLeast(0.1f)
        val cut = aspect * tw / th
        val disp = if (odd) 1f / cut else cut
        val dw = if (cw / ch > disp) cw else ch * disp
        val dh = if (cw / ch > disp) cw / disp else ch
        val vw = if (odd) dh else dw; val vh = if (odd) dw else dh
        with(density) {
            Box(Modifier.requiredSize(vw.toDp(), vh.toDp()).graphicsLayer {
                rotationZ = rot.toFloat()
                scaleX = if (src.mirror) -1f else 1f
                scaleY = if (src.flipV) -1f else 1f
            }.clipToBounds(), Alignment.Center) {
                val fw = vw / tw; val fh = vh / th
                Box(Modifier.requiredSize(fw.toDp(), fh.toDp())
                    .offset(((0.5f - src.cropL - tw / 2) * fw).toDp(), ((0.5f - src.cropT - th / 2) * fh).toDp())) { content() }
            }
        }
    }
}
