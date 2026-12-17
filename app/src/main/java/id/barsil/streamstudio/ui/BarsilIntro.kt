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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlinx.coroutines.delay
import kotlin.math.hypot

private val B_STROKES = listOf(
    "M34.7,30.1 C36.2,26.9 40.8,29.7 43.8,29.6 C46.9,29.5 50.6,28.9 53.2,29.5 C55.7,30.0 57.5,31.5 59.4,32.9 C61.3,34.3 63.6,35.7 64.7,37.7 C65.8,39.7 66.6,42.8 66.1,45.0 C65.5,47.1 63.0,49.1 61.4,50.5 C59.8,51.8 56.4,52.0 56.7,53.1 C57.0,54.2 61.2,55.4 63.2,56.9 C65.1,58.5 67.5,60.4 68.5,62.3 C69.5,64.2 69.7,66.3 69.2,68.5 C68.7,70.6 67.2,73.5 65.3,75.1 C63.4,76.7 60.6,77.3 57.8,77.9 C54.9,78.6 52.2,78.7 48.4,79.0 C44.7,79.2 37.5,81.9 35.3,79.5 C33.0,77.0 34.8,69.7 34.8,64.5 C34.7,59.3 34.9,54.1 34.9,48.4 C34.9,42.6 33.2,33.2 34.7,30.1 C36.2,26.9 40.8,29.7 43.8,29.6",
    "M44.0,40.3 C45.2,38.7 50.3,38.4 52.3,38.7 C54.3,39.0 55.9,40.8 56.2,42.3 C56.6,43.7 56.3,46.4 54.4,47.4 C52.4,48.5 46.3,49.5 44.6,48.3 C42.9,47.2 42.7,42.0 44.0,40.3 C45.2,38.7 50.3,38.4 52.3,38.7",
    "M44.0,57.9 C45.1,57.4 48.6,60.3 50.9,61.6 C53.2,62.8 58.0,64.1 58.1,65.3 C58.1,66.5 53.4,67.6 51.1,68.8 C48.8,70.0 45.4,73.0 44.2,72.3 C43.1,71.7 44.2,67.2 44.1,64.8 C44.1,62.4 42.9,58.5 44.0,57.9 C45.1,57.4 48.6,60.3 50.9,61.6"
)

private const val B_PATH_OLD = "M34,32 H53 C61,32 66,37 66,43.5 C66,48 64,51 60.5,53 C65.5,55 69,59 69,64.5 C69,71.5 63.5,76 55,76 H34 Z M44,40 V49 H52 C55,49 57,47 57,44.5 C57,42 55,40 52,40 Z M44,57.5 L58,64.5 L44,71.5 Z"
private const val DOT_PATH = "M72,29.5 a4.5,4.5 0 1,1 -0.01,0 Z"

/** Bungkus isi aplikasi; animasi pembuka tampil di atasnya sekali tiap aplikasi dibuka. Ketuk untuk melewati. */
@Composable
fun WithIntro(content: @Composable () -> Unit) {
    var show by rememberSaveable { mutableStateOf(true) }
    Box(Modifier.fillMaxSize()) {
        content()
        if (show) BarsilIntro { show = false }
    }
}

private const val TOTAL = 4100f

private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun smooth(x: Float) = x * x * (3f - 2f * x)
/** Melampaui 1 sedikit lalu kembali (pantulan). */
private fun overshoot(x: Float): Float { val c = 1.9f; val y = x - 1f; return 1f + (c + 1f) * y * y * y + c * y * y }

/**
 * Urutan (ms): logo diam -> B berputar mengecil ke dalam titik dengan cincin berputar -> titik melompat ke tengah ->
 * B tumbuh keluar dari titik dengan pantulan, titik kembali ke tempatnya -> diam -> B menyusut, titik membesar menutupi layar.
 */
@Composable
fun BarsilIntro(onDone: () -> Unit) {
    // Huruf B gambar tangan: tiga goresan (garis luar, lubang atas, lubang segitiga play).
    val bPaths = remember { B_STROKES.map { PathParser().parsePathString(it).toPath() } }
    val dot = remember { PathParser().parsePathString(DOT_PATH).toPath().getBounds() }
    val clock = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        clock.animateTo(TOTAL, tween(TOTAL.toInt(), easing = LinearEasing))
        onDone()
    }

    Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDone() } }) {
        val t = clock.value
        val fade = 1f - smooth(seg(t, 3750f, TOTAL))
        // Logo dan animasi memakai warna tema HP: putih di mode gelap, hitam di mode terang.
        val accent = BarsilColors.current.text
        val live = accent
        drawRect(BarsilColors.Background, alpha = fade)

        val u = size.minDimension * 0.7f / 108f
        val home = Offset(dot.center.x, dot.center.y)   // tempat titik di logo
        val mid = Offset(54f, 54f)

        // --- B: ukuran dan putaran ---
        val shrink1 = smooth(seg(t, 450f, 1050f))
        val grow = overshoot(seg(t, 1950f, 2650f))
        val shrink2 = smooth(seg(t, 3150f, 3550f))
        val bScale = when {
            t < 1950f -> 1f - shrink1
            t < 3150f -> grow
            else -> 1f - shrink2
        }
        val bRot = when {
            t < 1950f -> -300f * shrink1
            t < 3150f -> -180f * (1f - grow.coerceAtMost(1f))
            else -> -120f * shrink2
        }
        // Saat tumbuh B berasal dari tengah; saat mengecil ia tertarik ke titik.
        val bPivot = if (t in 1950f..3150f) mid else home

        // --- Titik: posisi dan ukuran ---
        val toMid1 = smooth(seg(t, 1050f, 1600f))
        val back = smooth(seg(t, 1950f, 2500f))
        val toMid2 = smooth(seg(t, 3350f, 3700f))
        var p: Offset
        var r = dot.width / 2f
        var lift = 0f
        when {
            t < 1950f -> {
                p = Offset(home.x + (mid.x - home.x) * toMid1, home.y + (mid.y - home.y) * toMid1)
                lift = kotlin.math.sin(Math.PI.toFloat() * toMid1) * 10f
                r *= 1f + 0.55f * toMid1 + 0.5f * smooth(seg(t, 880f, 1050f)) * (1f - toMid1)
                // Berdenyut pelan saat menunggu di tengah.
                r *= 1f + 0.08f * kotlin.math.sin(seg(t, 1600f, 1950f) * 2f * Math.PI.toFloat())
            }
            t < 3350f -> {
                p = Offset(mid.x + (home.x - mid.x) * back, mid.y + (home.y - mid.y) * back)
                lift = kotlin.math.sin(Math.PI.toFloat() * back) * 8f
                r *= 1.55f - 0.55f * back
            }
            else -> {
                p = Offset(home.x + (mid.x - home.x) * toMid2, home.y + (mid.y - home.y) * toMid2)
                r *= 1f + 0.55f * toMid2
            }
        }
        p = Offset(p.x, p.y - lift)

        withTransform({
            translate(size.width / 2f - 54f * u, size.height / 2f - 54f * u)
            scale(u, u, Offset.Zero)
        }) {
            if (bScale > 0.002f) {
                withTransform({
                    rotate(bRot, bPivot)
                    scale(bScale, bScale, bPivot)
                }) { bPaths.forEach { drawPath(it, accent, alpha = fade, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }
            }
            // Cincin berputar yang menelan B saat ia masuk ke titik.
            val ring = seg(t, 450f, 1150f)
            if (ring > 0f && ring < 1f) {
                val sweep = kotlin.math.sin(Math.PI.toFloat() * ring) * 270f
                val rr = r + 5f
                drawArc(accent, startAngle = ring * 720f - 90f, sweepAngle = sweep, useCenter = false,
                    topLeft = Offset(home.x - rr, home.y - rr), size = Size(rr * 2f, rr * 2f),
                    alpha = fade, style = Stroke(width = 2.4f, cap = StrokeCap.Round))
            }
            drawCircle(live, radius = r, center = p, alpha = fade)
        }

        // Titik membesar menutupi layar.
        val reveal = smooth(seg(t, 3600f, 4000f))
        if (reveal > 0f) {
            val maxR = hypot(size.width, size.height) / 2f
            val r0 = dot.width / 2f * u * 1.55f
            drawCircle(BarsilColors.Line, radius = r0 + reveal * (maxR - r0), center = Offset(size.width / 2f, size.height / 2f), alpha = fade)
        }
    }
}
