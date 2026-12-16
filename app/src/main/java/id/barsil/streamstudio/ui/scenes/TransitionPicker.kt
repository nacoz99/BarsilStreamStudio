package id.barsil.streamstudio.ui.scenes


import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import id.barsil.streamstudio.service.MoveBox
import id.barsil.streamstudio.service.moveEase
import id.barsil.streamstudio.service.moveHidden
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
import kotlinx.coroutines.delay
import id.barsil.streamstudio.data.TransitionType
import id.barsil.streamstudio.ui.preview.remainingWipe
import id.barsil.streamstudio.ui.theme.BarsilColors

private const val REST = 0.4f   // posisi diam: cukup untuk memperlihatkan bentuk transisinya

/**
 * Pilihan transisi. Kotaknya gambar diam; yang diketuk memutar pratinjau "A" ke "B" satu kali saja,
 * jadi tidak ada animasi yang berjalan terus saat live.
 */
@Composable
fun TransitionPicker(selected: TransitionType, durationMs: Int = 400, onSelect: (TransitionType) -> Unit) {
    val isPro = id.barsil.streamstudio.ui.rememberPro()
    var playing by remember { mutableStateOf<TransitionType?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val anim = remember { Animatable(0f) }
    LaunchedEffect(tick) {
        if (playing == null) return@LaunchedEffect
        anim.snapTo(0f)
        delay(200)
        anim.animateTo(1f, tween(durationMs.coerceAtLeast(100)))
        delay(500)
        playing = null
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TransitionType.values().toList().chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    val locked = !isPro && t.ordinal >= id.barsil.streamstudio.data.ProLock.FREE_TRANSITIONS
                    Column(Modifier.weight(1f).alpha(if (locked) 0.4f else 1f).clickable { playing = t; tick++; onSelect(t) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Demo(t, { if (playing == t) anim.value else REST }, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))
                            .border(BorderStroke(if (t == selected) 2.dp else 1.dp, if (t == selected) BarsilColors.Cyan else BarsilColors.Line),
                                RoundedCornerShape(8.dp)))
                        Text(if (locked) "\uD83D\uDD12 " + t.label else t.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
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
    if (type.moveStyle >= 0) return MoveDemo(type.moveStyle, progress, modifier)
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

/** Dua kotak: satu berpindah dan mengecil, satu lagi masuk dengan gaya transisinya. */
@Composable
private fun MoveDemo(style: Int, progress: () -> Float, modifier: Modifier) =
    Canvas(modifier.background(Color(0xFF111827))) {
        fun box(b: MoveBox, color: Color) = drawRoundRect(color, Offset(b.x * size.width, b.y * size.height),
            Size(b.w * size.width, b.h * size.height), CornerRadius(4.dp.toPx()), alpha = b.alpha)
        val t = progress()
        box(MoveBox(0.08f, 0.1f, 0.84f, 0.8f).to(MoveBox(0.06f, 0.5f, 0.38f, 0.42f), moveEase(style, t, 0, 2)), Color(0xFF6D28D9))
        val end = MoveBox(0.5f, 0.1f, 0.44f, 0.55f)
        box(moveHidden(end, style, true).to(end, moveEase(style, t, 1, 2)), Color(0xFF0D9488))
    }

@Composable
private fun Frame(letter: String, color: Color, modifier: Modifier) =
    Box(modifier.background(color), Alignment.Center) {
        Text(letter, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
    }
