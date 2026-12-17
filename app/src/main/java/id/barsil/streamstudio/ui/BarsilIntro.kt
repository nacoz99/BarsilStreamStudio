package id.barsil.streamstudio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import id.barsil.streamstudio.ui.theme.BarsilColors

/** Huruf B gambar tangan: tiga goresan (garis luar, lubang atas, lubang segitiga play). Ruang gambar 108 x 108. */
private val B_STROKES = listOf(
    "M34.7,30.1 C36.2,26.9 40.8,29.7 43.8,29.6 C46.9,29.5 50.6,28.9 53.2,29.5 C55.7,30.0 57.5,31.5 59.4,32.9 C61.3,34.3 63.6,35.7 64.7,37.7 C65.8,39.7 66.6,42.8 66.1,45.0 C65.5,47.1 63.0,49.1 61.4,50.5 C59.8,51.8 56.4,52.0 56.7,53.1 C57.0,54.2 61.2,55.4 63.2,56.9 C65.1,58.5 67.5,60.4 68.5,62.3 C69.5,64.2 69.7,66.3 69.2,68.5 C68.7,70.6 67.2,73.5 65.3,75.1 C63.4,76.7 60.6,77.3 57.8,77.9 C54.9,78.6 52.2,78.7 48.4,79.0 C44.7,79.2 37.5,81.9 35.3,79.5 C33.0,77.0 34.8,69.7 34.8,64.5 C34.7,59.3 34.9,54.1 34.9,48.4 C34.9,42.6 33.2,33.2 34.7,30.1 C36.2,26.9 40.8,29.7 43.8,29.6",
    "M44.0,40.3 C45.2,38.7 50.3,38.4 52.3,38.7 C54.3,39.0 55.9,40.8 56.2,42.3 C56.6,43.7 56.3,46.4 54.4,47.4 C52.4,48.5 46.3,49.5 44.6,48.3 C42.9,47.2 42.7,42.0 44.0,40.3 C45.2,38.7 50.3,38.4 52.3,38.7",
    "M44.0,57.9 C45.1,57.4 48.6,60.3 50.9,61.6 C53.2,62.8 58.0,64.1 58.1,65.3 C58.1,66.5 53.4,67.6 51.1,68.8 C48.8,70.0 45.4,73.0 44.2,72.3 C43.1,71.7 44.2,67.2 44.1,64.8 C44.1,62.4 42.9,58.5 44.0,57.9 C45.1,57.4 48.6,60.3 50.9,61.6"
)

/** Titik di samping B, juga gambar tangan. */
private const val DOT_SKETCH = "M76.9,28.8 C76.9,29.8 76.5,30.8 75.8,31.5 C75.2,32.2 73.9,32.7 72.9,32.8 C72.0,33.0 70.8,33.0 69.9,32.5 C69.0,32.0 67.9,30.6 67.5,29.8 C67.2,28.9 67.6,28.1 67.9,27.3 C68.2,26.4 68.6,25.3 69.4,24.7 C70.2,24.1 71.7,23.6 72.7,23.7 C73.7,23.9 74.7,24.9 75.4,25.7 C76.1,26.6 76.8,27.9 76.9,28.8 Z"

/** Bungkus isi aplikasi; animasi pembuka tampil di atasnya sekali tiap aplikasi dibuka. Ketuk untuk melewati. */
@Composable
fun WithIntro(content: @Composable () -> Unit) {
    var show by rememberSaveable { mutableStateOf(true) }
    Box(Modifier.fillMaxSize()) {
        content()
        if (show) BarsilIntro { show = false }
    }
}

private const val TOTAL = 4000f

private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun smooth(x: Float) = x * x * (3f - 2f * x)
/** Melampaui 1 sedikit lalu kembali (pantulan). */
private fun overshoot(x: Float): Float { val c = 2.2f; val y = x - 1f; return 1f + (c + 1f) * y * y * y + c * y * y }

/**
 * Urutan (ms): layar kosong -> garis luar B digambar -> lubang atas -> segitiga play -> titik muncul dengan pantulan
 * -> logo diam sebentar -> semuanya memudar. Warna garis mengikuti tema HP.
 */
@Composable
fun BarsilIntro(onDone: () -> Unit) {
    val strokes = remember { B_STROKES.map { PathParser().parsePathString(it).toPath() } }
    val dot = remember { PathParser().parsePathString(DOT_SKETCH).toPath() }
    val dotCenter = remember { dot.getBounds().center }
    val clock = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        clock.animateTo(TOTAL, tween(TOTAL.toInt(), easing = LinearEasing))
        onDone()
    }

    Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDone() } }) {
        val t = clock.value
        val fade = 1f - smooth(seg(t, 3500f, TOTAL))
        val ink = BarsilColors.current.text
        drawRect(BarsilColors.Background, alpha = fade)

        val u = size.minDimension * 0.62f / 108f
        val windows = listOf(300f to 1500f, 1450f to 2000f, 1900f to 2450f)
        val line = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        withTransform({
            translate(size.width / 2f - 54f * u, size.height / 2f - 54f * u)
            scale(u, u, Offset.Zero)
        }) {
            strokes.forEachIndexed { i, p ->
                val prog = smooth(seg(t, windows[i].first, windows[i].second))
                if (prog <= 0f) return@forEachIndexed
                val m = PathMeasure()
                m.setPath(p, false)
                val part = Path()
                m.getSegment(0f, m.length * prog, part, true)
                drawPath(part, ink, alpha = fade, style = line)
            }
            val d = seg(t, 2450f, 3000f)
            if (d > 0f) {
                val s = overshoot(d)
                withTransform({ scale(s, s, dotCenter) }) {
                    drawPath(dot, ink, alpha = fade, style = Fill)
                    drawPath(dot, ink, alpha = fade, style = Stroke(width = 2f, join = StrokeJoin.Round))
                }
            }
        }
    }
}
