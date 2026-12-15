package id.barsil.streamstudio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.PathFillType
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

@Composable
fun BarsilIntro(onDone: () -> Unit) {
    val bPath = remember { PathParser().parsePathString(B_PATH).toPath().apply { fillType = PathFillType.EvenOdd } }
    val dot = remember { PathParser().parsePathString(DOT_PATH).toPath().getBounds() }
    val collapse = remember { Animatable(0f) }   // 0 = logo utuh, 1 = tinggal titik di tengah
    val pop = remember { Animatable(1f) }
    val reveal = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        delay(350)
        collapse.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        pop.animateTo(1.25f, tween(110)); pop.animateTo(1f, tween(110))
        collapse.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 260f))
        delay(550)
        collapse.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
        reveal.animateTo(1f, tween(460, easing = FastOutSlowInEasing))
        fade.animateTo(0f, tween(220))
        onDone()
    }

    Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDone() } }) {
        val a = fade.value
        val accent = BarsilColors.Accent
        val live = BarsilColors.Live
        drawRect(BarsilColors.Background, alpha = a)

        val u = size.minDimension * 0.7f / 108f
        val c = collapse.value
        val s = 1f - c
        val dotR = dot.width / 2f * u * pop.value * (1f + 0.6f * c)
        withTransform({
            translate(size.width / 2f - 54f * u, size.height / 2f - 54f * u)
            scale(u, u, Offset.Zero)
        }) {
            if (s > 0.001f) {
                withTransform({ scale(s, s, Offset(54f, 54f)) }) { drawPath(bPath, accent, alpha = a) }
            }
            val cx = dot.center.x + (54f - dot.center.x) * c
            val cy = dot.center.y + (54f - dot.center.y) * c
            drawCircle(live, radius = dotR / u, center = Offset(cx, cy), alpha = a)
        }

        if (reveal.value > 0f) {
            val maxR = hypot(size.width, size.height) / 2f
            val r = dotR + reveal.value * (maxR - dotR)
            drawCircle(live, radius = r, center = Offset(size.width / 2f, size.height / 2f), alpha = a)
        }
    }
}
