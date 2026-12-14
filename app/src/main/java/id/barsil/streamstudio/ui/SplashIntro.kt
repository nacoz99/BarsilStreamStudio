package id.barsil.streamstudio.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.barsil.streamstudio.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Animasi logo saat aplikasi dibuka (sekitar 1,6 detik, ketuk untuk melewati). */
@Composable
fun SplashIntro() {
    var done by rememberSaveable { mutableStateOf(false) }
    if (done) return
    val pop = remember { Animatable(0f) }     // logo membesar dengan pantulan
    val title = remember { Animatable(0f) }   // nama muncul dari bawah
    val out = remember { Animatable(1f) }     // seluruh layar memudar
    LaunchedEffect(Unit) {
        launch { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)) }
        delay(350)
        title.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
        delay(550)
        out.animateTo(0f, tween(300))
        done = true
    }
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = out.value }
        .background(Color.Black).clickable { done = true },
        Arrangement.Center, Alignment.CenterHorizontally) {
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
        Text("BARSIL STREAM STUDIO", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp,
            letterSpacing = 2.sp, modifier = Modifier.graphicsLayer {
                alpha = title.value; translationY = (1f - title.value) * 40f })
    }
}
