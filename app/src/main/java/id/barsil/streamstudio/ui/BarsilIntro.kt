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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlinx.coroutines.delay
import kotlin.math.hypot

private const val B_PATH = "M34,32 H53 C61,32 66,37 66,43.5 C66,48 64,51 60.5,53 C65.5,55 69,59 69,64.5 C69,71.5 63.5,76 55,76 H34 Z M44,40 V49 H52 C55,49 57,47 57,44.5 C57,42 55,40 52,40 Z M44,57.5 L58,64.5 L44,71.5 Z"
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
    val bPath = remember { PathParser().parsePathString(B_PATH).toPath().apply { fillType = PathFillType.EvenOdd } }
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
                }) { drawPath(bPath, accent, alpha = fade) }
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
