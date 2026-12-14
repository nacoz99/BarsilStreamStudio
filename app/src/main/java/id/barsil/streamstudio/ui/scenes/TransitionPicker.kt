package id.barsil.streamstudio.ui.scenes

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.data.TransitionType
import id.barsil.streamstudio.ui.preview.remainingWipe
import id.barsil.streamstudio.ui.theme.BarsilColors

private const val HOLD_MS = 900   // jeda diam sebelum tiap putaran

/** Pilihan transisi dengan pratinjau bergerak: scene "A" berganti ke scene "B" terus-menerus. */
@Composable
fun TransitionPicker(selected: TransitionType, durationMs: Int = 400, onSelect: (TransitionType) -> Unit) {
    val ms = durationMs.coerceAtLeast(100)
    val total = ms + HOLD_MS
    // Satu jam animasi dipakai semua kotak supaya bergerak serempak dan ringan.
    val clock = key(total) {
        rememberInfiniteTransition(label = "transisi").animateFloat(0f, total.toFloat(),
            infiniteRepeatable(tween(total, easing = LinearEasing)), label = "waktu")
    }
    val progress: () -> Float = {
        val t = ((clock.value - HOLD_MS) / ms).coerceIn(0f, 1f)
        t * t * (3f - 2f * t)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TransitionType.values().toList().chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    Column(Modifier.weight(1f).clickable { onSelect(t) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Demo(t, progress, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))
                            .border(BorderStroke(if (t == selected) 2.dp else 1.dp, if (t == selected) BarsilColors.Cyan else BarsilColors.Line),
                                RoundedCornerShape(8.dp)))
                        Text(t.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (t == selected) BarsilColors.Cyan else BarsilColors.Muted, textAlign = TextAlign.Center)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Meniru gerak transisi di siaran. Nilai [progress] dibaca saat menggambar saja. */
@Composable
private fun Demo(type: TransitionType, progress: () -> Float, modifier: Modifier) {
    val solid = type == TransitionType.FADE_BLACK || type == TransitionType.FLASH
    Box(modifier) {
        Frame("B", Color(0xFF0F766E), Modifier.fillMaxSize())
        when {
            type == TransitionType.CUT -> Frame("A", Color(0xFF6D28D9), Modifier.fillMaxSize().graphicsLayer {
                alpha = if (progress() < 0.5f) 1f else 0f })
            solid -> {
                Frame("A", Color(0xFF6D28D9), Modifier.fillMaxSize().graphicsLayer { alpha = if (progress() < 0.5f) 1f else 0f })
                Box(Modifier.fillMaxSize().graphicsLayer {
                    val p = progress()
                    alpha = if (p < 0.5f) p * 2f else (1f - p) * 2f
                }.background(if (type == TransitionType.FLASH) Color.White else Color.Black))
            }
            else -> Frame("A", Color(0xFF6D28D9), Modifier.fillMaxSize().graphicsLayer {
                val p = progress()
                when (type) {
                    TransitionType.SLIDE_LEFT -> translationX = -p * size.width
                    TransitionType.SLIDE_UP -> translationY = -p * size.height
                    TransitionType.ZOOM -> { scaleX = 1f + 0.6f * p; scaleY = scaleX; alpha = 1f - p }
                    else -> if (type.wipeShape < 0) alpha = 1f - p
                }
            }.drawWithContent {
                val shape = type.wipeShape
                if (shape < 0) drawContent()
                else clipPath(remainingWipe(shape, progress(), size.width, size.height)) { this@drawWithContent.drawContent() }
            })
        }
    }
}

@Composable
private fun Frame(letter: String, color: Color, modifier: Modifier) =
    Box(modifier.background(color), Alignment.Center) {
        Text(letter, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
    }
