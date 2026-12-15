package id.barsil.streamstudio.ui.preview

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.service.*
import kotlinx.coroutines.delay

/**
 * Pratinjau transisi dengan isi scene milik pengguna: [from] berganti ke [to] satu kali setiap [run] berubah.
 * Sumber utama (layar/kamera HP) digambar sebagai kotak berlabel; elemen lain tampil seperti di pratinjau biasa.
 */
@Composable
fun TransitionTry(from: Scene, to: Scene, type: TransitionType, ms: Int, portrait: Boolean, busy: Boolean, run: Int) {
    val anim = remember { Animatable(0f) }
    val style = type.moveStyle
    LaunchedEffect(from.id, to.id, type, ms, run) {
        anim.snapTo(0f)
        delay(600)   // beri waktu melihat scene awal
        anim.animateTo(1f, tween(ms.coerceAtLeast(100), easing = if (style >= 0) LinearEasing else FastOutSlowInEasing))
    }
    BoxWithConstraints(
        (if (portrait) Modifier.height(300.dp).aspectRatio(9f / 16f) else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            .clip(RoundedCornerShape(10.dp)).background(Color.Black)
    ) {
        val cw = maxWidth; val ch = maxHeight
        if (type == TransitionType.CUT) {
            Box(Modifier.fillMaxSize()) { Whole(to, cw, ch, portrait, busy) }
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (anim.value < 0.5f) 1f else 0f }.background(Color.Black)) {
                Whole(from, cw, ch, portrait, busy) }
        } else if (style >= 0 && canMove(from, to)) {
            Moving(from, to, style, { anim.value }, cw, ch, portrait, busy)
        } else {
            val solid = type == TransitionType.FADE_BLACK || type == TransitionType.FLASH
            Box(Modifier.fillMaxSize()) { Whole(to, cw, ch, portrait, busy) }
            Box(Modifier.fillMaxSize().graphicsLayer {
                val p = anim.value
                when {
                    solid -> alpha = if (p < 0.5f) 1f else 0f
                    type == TransitionType.SLIDE_LEFT -> translationX = -p * size.width
                    type == TransitionType.SLIDE_UP -> translationY = -p * size.height
                    type == TransitionType.ZOOM -> { scaleX = 1f + 0.6f * p; scaleY = scaleX; alpha = 1f - p }
                    type.wipeShape < 0 -> alpha = 1f - p
                }
                Unit
            }.drawWithContent {
                val shape = type.wipeShape
                if (shape < 0) drawContent()
                else clipPath(remainingWipe(shape, anim.value, size.width, size.height)) { this@drawWithContent.drawContent() }
            }.background(Color.Black)) { Whole(from, cw, ch, portrait, busy) }
            if (solid) Box(Modifier.fillMaxSize().graphicsLayer {
                val p = anim.value
                alpha = if (p < 0.5f) p * 2f else (1f - p) * 2f
            }.background(if (type == TransitionType.FLASH) Color.White else Color.Black))
        }
    }
}

/** false = tidak ada yang berubah tempat, jadi transisi Move hanya memudar (sama seperti di siaran). */
fun canMove(from: Scene, to: Scene): Boolean {
    val old = from.moveLayers(); val new = to.moveLayers()
    val pairs = movePairs(old, new)
    val a = from.mainSource(); val b = to.mainSource()
    return (a != null && b != null && a.moveBox != b.moveBox) || old.any { o -> pairs.values.none { it.id == o.id } } ||
        new.any { pairs[it.id]?.moveBox != it.moveBox }
}

/** Seluruh isi sebuah scene, diam. */
@Composable
private fun Whole(scene: Scene, cw: Dp, ch: Dp, portrait: Boolean, busy: Boolean) {
    scene.mainSource()?.let { MainBox(it, cw, ch) }
    scene.moveLayers().forEach { s -> key(s.id) { Element(s, cw, ch, portrait, busy) } }
}

@Composable
private fun Moving(from: Scene, to: Scene, style: Int, progress: () -> Float, cw: Dp, ch: Dp, portrait: Boolean, busy: Boolean) {
    val old = from.moveLayers(); val new = to.moveLayers()
    val pairs = movePairs(old, new)
    val gone = old.filter { o -> pairs.values.none { it.id == o.id } }
    val oldMain = from.mainSource(); val newMain = to.mainSource()
    val mainMoves = oldMain != null && newMain != null && oldMain.moveBox != newMain.moveBox
    // Urutan sama dengan di siaran, supaya gaya "giliran" tampil persis.
    val first = if (mainMoves) 1 else 0
    val count = first + new.size + gone.size

    @Composable
    fun animated(s: Source, start: MoveBox, end: MoveBox, index: Int, content: @Composable () -> Unit) =
        Box(Modifier.fillMaxSize().graphicsLayer {
            val b = start.to(end, moveEase(style, progress(), index, count))
            transformOrigin = TransformOrigin(s.x, s.y)
            scaleX = b.w / s.w.coerceAtLeast(0.01f); scaleY = b.h / s.h.coerceAtLeast(0.01f)
            translationX = (b.x - s.x) * size.width; translationY = (b.y - s.y) * size.height
            alpha = b.alpha
        }) { content() }

    if (newMain != null) animated(newMain, if (mainMoves) oldMain!!.moveBox else newMain.moveBox, newMain.moveBox, 0) { MainBox(newMain, cw, ch) }
    new.forEachIndexed { i, s ->
        key(s.id) { animated(s, pairs[s.id]?.moveBox ?: moveHidden(s.moveBox, style, true), s.moveBox, first + i) { Element(s, cw, ch, portrait, busy) } }
    }
    gone.forEachIndexed { i, s ->
        key("out" + s.id) { animated(s, s.moveBox, moveHidden(s.moveBox, style, false), first + new.size + i) { Element(s, cw, ch, portrait, busy) } }
    }
}

@Composable
private fun Element(s: Source, cw: Dp, ch: Dp, portrait: Boolean, busy: Boolean) =
    OverlayBox(s, cw, ch, false, false, {}, {}, showWidget = !busy, portrait = portrait)

@Composable
private fun MainBox(s: Source, cw: Dp, ch: Dp) =
    Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset(cw * s.x, ch * s.y).size(cw * s.w, ch * s.h)
        .background(if (s.type == SourceType.SCREEN) Color(0xFF1E3A5F) else Color(0xFF4C2A6B)), Alignment.Center) {
        Text(if (s.type == SourceType.SCREEN) tr("Layar HP", "Phone screen") else tr("Kamera", "Camera"),
            color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
