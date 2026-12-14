package id.barsil.streamstudio.ui.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.barsil.streamstudio.data.AvatarCache

/** Foto profil bulat; selama belum ada atau gagal diunduh tampil lingkaran berwarna dengan huruf pertama nama. */
@Composable
fun AvatarImage(url: String, name: String, size: Dp = 26.dp) {
    var bmp by remember(url) { mutableStateOf(AvatarCache.peek(url)) }
    LaunchedEffect(url) { if (bmp == null && url.isNotBlank()) bmp = AvatarCache.fetch(url) }
    val b = bmp
    if (b != null) {
        Image(b.asImageBitmap(), null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
    } else {
        val hue = ((name.hashCode() and 0x7fffffff) % 360).toFloat()
        Box(Modifier.size(size).clip(CircleShape).background(Color.hsv(hue, 0.55f, 0.75f)), Alignment.Center) {
            Text(name.trimStart('@').take(1).uppercase(), color = Color.White, fontSize = (size.value * 0.45f).sp, fontWeight = FontWeight.Bold)
        }
    }
}
