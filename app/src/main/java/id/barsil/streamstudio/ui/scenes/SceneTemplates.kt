package id.barsil.streamstudio.ui.scenes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.ui.theme.DockPanel
import id.barsil.streamstudio.ui.theme.HintText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private class SceneTemplate(
    val id: String, val name: String, val title: String, val subtitle: String,
    val top: Long, val bottom: Long,
    /** Kosong = latar gradasi; selain itu video utamanya (kamera/layar) dan webcam bila ada. */
    val video: List<SourceType> = emptyList()
)

private fun templates() = listOf(
    SceneTemplate("soon", tr("Segera Mulai", "Starting Soon"), tr("SEGERA MULAI", "STARTING SOON"), tr("Tunggu sebentar ya", "Hang tight"), 0xFF1E3A8A, 0xFF0B0F19),
    SceneTemplate("brb", tr("Istirahat", "Be Right Back"), tr("ISTIRAHAT SEBENTAR", "BE RIGHT BACK"), tr("Jangan ke mana-mana", "Don't go anywhere"), 0xFF6D28D9, 0xFF160B2E),
    SceneTemplate("chat", "Just Chatting", "", tr("Ayo ngobrol di chat!", "Say hi in chat!"), 0xFF0E7490, 0xFF082F3A, listOf(SourceType.CAMERA_FRONT)),
    SceneTemplate("game", "Gaming + Webcam", "", tr("Jangan lupa follow", "Don't forget to follow"), 0xFF15803D, 0xFF06210F,
        listOf(SourceType.SCREEN, SourceType.CAMERA_USB)),
    SceneTemplate("end", tr("Terima Kasih", "Thank You"), tr("TERIMA KASIH", "THANK YOU"), tr("Sampai jumpa di live berikutnya", "See you next stream"), 0xFFBE123C, 0xFF24070F)
)

/** Latar gradasi disimpan sebagai PNG di penyimpanan aplikasi, lalu dipakai sebagai source gambar biasa. */
private fun background(ctx: Context, t: SceneTemplate, portrait: Boolean): String {
    val w = if (portrait) 540 else 960
    val h = if (portrait) 960 else 540
    val dir = File(ctx.filesDir, "templates").apply { mkdirs() }
    val file = File(dir, "bg_${t.id}_${if (portrait) "p" else "l"}.png")
    if (!file.exists()) {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), t.top.toInt(), t.bottom.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null; paint.color = 0x14FFFFFF
        canvas.drawCircle(w * 0.85f, h * 0.12f, minOf(w, h) * 0.32f, paint)
        canvas.drawCircle(w * 0.1f, h * 0.88f, minOf(w, h) * 0.42f, paint)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    return Uri.fromFile(file).toString()
}

/**
 * Teks di siaran direntangkan mengisi kotaknya, jadi tinggi kotak dihitung dari panjang teks
 * supaya huruf tidak gepeng.
 */
private fun textSource(text: String, maxWidth: Float, maxHeight: Float, centerY: Float, portrait: Boolean): Source {
    val canvas = if (portrait) 9f / 16f else 16f / 9f
    val aspect = (text.length * 0.47f).coerceAtLeast(1f)
    var w = maxWidth
    var h = w * canvas / aspect
    if (h > maxHeight) { h = maxHeight; w = h * aspect / canvas }
    return Source(UUID.randomUUID().toString(), SourceType.TEXT, text.take(24), x = (1f - w) / 2f, y = centerY - h / 2f,
        w = w, h = h, text = text)
}

private fun build(ctx: Context, t: SceneTemplate, portrait: Boolean): List<Source> {
    fun id() = UUID.randomUUID().toString()
    val list = mutableListOf<Source>()
    if (t.video.isEmpty()) {
        list += Source(id(), SourceType.IMAGE, tr("Latar", "Background"), uri = background(ctx, t, portrait), locked = true)
    } else t.video.forEach { type ->
        list += if (type == SourceType.CAMERA_USB)
            Source(id(), type, type.label, x = 0.62f, y = 0.04f, w = 0.34f, h = if (portrait) 0.19f else 0.34f)
        else Source(id(), type, type.label)
    }
    if (t.title.isNotEmpty()) list += textSource(t.title, 0.88f, 0.1f, 0.45f, portrait)
    list += textSource(t.subtitle, 0.7f, 0.05f, if (t.title.isEmpty()) 0.9f else 0.57f, portrait)
    return list
}

/** Scene siap pakai. Ditambahkan ke daftar tanpa memindahkan scene aktif, jadi aman saat siaran. */
@Composable
fun SceneTemplates() {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }

    fun add(t: SceneTemplate) {
        if (working) return
        working = true
        scope.launch {
            try {
                val portrait = SettingsRepository(ctx).settings.first().portrait
                val sources = withContext(Dispatchers.IO) { build(ctx, t, portrait) }
                SceneRepository(ctx).addScene(t.name, sources)
                Toast.makeText(ctx, tr("Scene \"${t.name}\" ditambahkan", "Scene \"${t.name}\" added"), Toast.LENGTH_SHORT).show()
            } finally { working = false }
        }
    }

    DockPanel(tr("Template scene", "Scene templates")) {
        templates().chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    Column(Modifier.weight(1f).height(96.dp).clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(Color(t.top), Color(t.bottom))))
                        .clickable { add(t) }.padding(8.dp),
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t.name, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall,
                            textAlign = TextAlign.Center)
                        Text(if (SourceType.SCREEN in t.video) tr("Layar HP + webcam USB", "Screen + USB webcam")
                            else if (t.video.isNotEmpty()) tr("Kamera depan + teks", "Front camera + text")
                            else tr("Latar + teks", "Background + text"),
                            color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        HintText(tr("Ketuk untuk menambahkan. Teks dan posisinya bisa diubah di tab Sources.",
            "Tap to add. Text and layout can be edited in the Sources tab."))
    }
}
