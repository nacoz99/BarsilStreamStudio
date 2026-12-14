package id.barsil.streamstudio.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.barsil.streamstudio.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Animasi pembuka: tulisan digores seperti Threads, lalu membesar menembus layar seperti X. Ketuk untuk melewati. */
@Composable
fun SplashIntro() {
    var done by rememberSaveable { mutableStateOf(false) }
    if (done) return
    val pop = remember { Animatable(0f) }     // logo membesar dengan pantulan
    val stroke = remember { Animatable(0f) }  // garis huruf digambar
    val fill = remember { Animatable(0f) }    // huruf terisi
    val zoom = remember { Animatable(0f) }    // membesar menembus layar
    LaunchedEffect(Unit) {
        launch { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)) }
        delay(200)
        stroke.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        fill.animateTo(1f, tween(300))
        delay(250)
        zoom.animateTo(1f, tween(450, easing = FastOutLinearInEasing))
        done = true
    }
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - ((zoom.value - 0.5f) * 2f).coerceIn(0f, 1f) }
        .background(Color.Black).clickable { done = true },
        Arrangement.Center, Alignment.CenterHorizontally) {
      Column(Modifier.graphicsLayer {
            scaleX = 1f + zoom.value * zoom.value * 14f; scaleY = scaleX
        }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(150.dp).graphicsLayer {
            scaleX = 0.4f + 0.6f * pop.value; scaleY = scaleX
            rotationZ = (1f - pop.value) * -25f
            alpha = pop.value.coerceIn(0f, 1f)
        }.clip(RoundedCornerShape(36.dp)).background(Color.Black)) {
            // Gambar ikon adaptif punya tepi kosong, jadi diperbesar 1,5x seperti di layar utama.
            listOf(R.drawable.ic_logo_fg).forEach {
                Image(painterResource(it), null, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f })
            }
        }
        Spacer(Modifier.height(20.dp))
        StrokeText(listOf("BARSIL", "STREAM STUDIO"), { stroke.value }, { fill.value })
      }
    }
}

/** Tulisan yang digores garis demi garis, huruf berurutan dari kiri, lalu diisi warna putih. */
@Composable
private fun StrokeText(lines: List<String>, progress: () -> Float, filled: () -> Float) {
    Canvas(Modifier.fillMaxWidth().padding(horizontal = 24.dp).height(92.dp)) {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
        }
        drawIntoCanvas { canvas ->
            var y = 0f
            lines.forEachIndexed { row, text ->
                paint.textSize = (if (row == 0) 46.sp else 24.sp).toPx()
                val wide = paint.measureText(text)
                if (wide > size.width) paint.textSize *= size.width / wide
                y += paint.textSize * 1.15f
                val path = android.graphics.Path()
                paint.getTextPath(text, 0, text.length, (size.width - paint.measureText(text)) / 2f, y, path)

                // Garis luar: tiap bagian huruf mulai sedikit setelah bagian di kirinya.
                paint.style = android.graphics.Paint.Style.STROKE
                paint.strokeWidth = 1.5.dp.toPx()
                paint.color = android.graphics.Color.WHITE
                paint.alpha = (255 * (1f - filled())).toInt()
                val measure = android.graphics.PathMeasure(path, false)
                val parts = android.graphics.Path()
                var index = 0
                do {
                    val start = (index * 0.025f).coerceAtMost(0.5f)
                    val p = ((progress() - start) / (1f - start)).coerceIn(0f, 1f)
                    measure.getSegment(0f, measure.length * p, parts, true)
                    index++
                } while (measure.nextContour())
                canvas.nativeCanvas.drawPath(parts, paint)

                paint.style = android.graphics.Paint.Style.FILL
                paint.alpha = (255 * filled()).toInt()
                canvas.nativeCanvas.drawPath(path, paint)
            }
        }
    }
}
