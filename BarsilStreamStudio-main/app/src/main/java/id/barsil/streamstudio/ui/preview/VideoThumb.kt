package id.barsil.streamstudio.ui.preview

import id.barsil.streamstudio.data.tr
import android.content.Context
import android.graphics.Bitmap
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.view.TextureView
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import id.barsil.streamstudio.data.Source
import id.barsil.streamstudio.service.VideoPlayer
import id.barsil.streamstudio.ui.theme.BarsilColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

private val frameCache = LruCache<String, Bitmap>(4)

/** Satu gambar dari video (detik ke-1), diperkecil. */
fun videoStill(ctx: Context, uri: String): Bitmap? = frameCache.get(uri) ?: runCatching {
    val r = MediaMetadataRetriever()
    try {
        r.setDataSource(ctx, Uri.parse(uri))
        r.getFrameAtTime(1_000_000)?.let { full ->
            val k = minOf(1f, 360f / maxOf(full.width, full.height))
            Bitmap.createScaledBitmap(full, (full.width * k).toInt().coerceAtLeast(1), (full.height * k).toInt().coerceAtLeast(1), true)
                .copy(Bitmap.Config.ARGB_8888, false)
        }
    } finally { r.release() }
}.getOrNull()?.also { frameCache.put(uri, it) }

/** Chroma key dengan rumus yang sama seperti shader siaran. */
private fun keyed(src: Bitmap, s: Source): Bitmap {
    val key = runCatching { android.graphics.Color.parseColor(s.chromaColor) }.getOrDefault(android.graphics.Color.GREEN)
    fun cb(r: Float, g: Float, b: Float) = (b - (0.299f * r + 0.587f * g + 0.114f * b)) * 0.565f
    fun cr(r: Float, g: Float, b: Float) = (r - (0.299f * r + 0.587f * g + 0.114f * b)) * 0.713f
    val kr = android.graphics.Color.red(key) / 255f; val kg = android.graphics.Color.green(key) / 255f
    val kb = android.graphics.Color.blue(key) / 255f
    val kcb = cb(kr, kg, kb); val kcr = cr(kr, kg, kb)
    fun step(from: Float, width: Float, v: Float): Float {
        val t = ((v - from) / (width + 0.001f)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }
    val px = IntArray(src.width * src.height)
    src.getPixels(px, 0, src.width, 0, 0, src.width, src.height)
    for (i in px.indices) {
        val r = ((px[i] shr 16) and 0xff) / 255f; val g = ((px[i] shr 8) and 0xff) / 255f; val b = (px[i] and 0xff) / 255f
        val dx = cb(r, g, b) - kcb; val dy = cr(r, g, b) - kcr
        val d = sqrt(dx * dx + dy * dy)
        val a = step(s.chromaSim, s.chromaSmooth, d)
        val keep = step(s.chromaSim, s.chromaSpill, d)
        val l = 0.299f * r + 0.587f * g + 0.114f * b
        fun ch(c: Float) = ((l + (c - l) * keep) * 255).toInt().coerceIn(0, 255)
        px[i] = ((a * 255).toInt() shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
    return Bitmap.createBitmap(px, src.width, src.height, Bitmap.Config.ARGB_8888)
}

/** Rumus yang sama lagi dalam AGSL: pratinjau dihitung GPU pada resolusi layar penuh (Android 13+). */
private const val CHROMA_AGSL = """
uniform shader content;
uniform float3 uKey;
uniform float uSim;
uniform float uSmooth;
uniform float uSpill;

float2 chromaOf(float3 c) {
  float y = dot(c, float3(0.299, 0.587, 0.114));
  return float2((c.b - y) * 0.565, (c.r - y) * 0.713);
}

half4 main(float2 p) {
  half4 src = content.eval(p);
  if (src.a <= 0.0) return src;
  float3 col = float3(src.rgb) / float(src.a);
  float d = distance(chromaOf(col), chromaOf(uKey));
  float a = smoothstep(uSim, uSim + uSmooth + 0.001, d);
  float l = dot(col, float3(0.299, 0.587, 0.114));
  col = mix(float3(l), col, smoothstep(uSim, uSim + uSpill + 0.001, d));
  float alpha = a * float(src.a);
  return half4(half3(col * alpha), half(alpha));
}
"""

@RequiresApi(33)
private fun chromaEffect(s: Source): RenderEffect {
    val key = runCatching { android.graphics.Color.parseColor(s.chromaColor) }.getOrDefault(android.graphics.Color.GREEN)
    val shader = RuntimeShader(CHROMA_AGSL)
    shader.setFloatUniform("uKey", android.graphics.Color.red(key) / 255f,
        android.graphics.Color.green(key) / 255f, android.graphics.Color.blue(key) / 255f)
    shader.setFloatUniform("uSim", s.chromaSim)
    shader.setFloatUniform("uSmooth", s.chromaSmooth)
    shader.setFloatUniform("uSpill", s.chromaSpill)
    return RenderEffect.createRuntimeShaderEffect(shader, "content")
}

/** Gambar diam dengan chroma key, dipakai saat video tidak boleh diputar (siaran, transisi). */
@Composable
fun VideoThumb(s: Source) {
    val ctx = LocalContext.current
    val still by produceState<Bitmap?>(null, s.uri) {
        value = if (s.uri.isEmpty()) null else withContext(Dispatchers.IO) { videoStill(ctx, s.uri) }
    }
    val shown by produceState<Bitmap?>(null, still, s.chroma, s.chromaColor, s.chromaSim, s.chromaSmooth, s.chromaSpill) {
        val f = still
        value = if (f == null || !s.chroma) f else withContext(Dispatchers.Default) { keyed(f, s) }
    }
    val bmp = shown
    if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    else Box(Modifier.fillMaxSize().background(BarsilColors.Accent.copy(alpha = 0.3f)), Alignment.Center) {
        Text(if (s.uri.isEmpty()) tr("${s.name}\n(pilih video)", "${s.name}\n(choose video)") else s.name, fontSize = 10.sp, color = Color.White)
    }
}

/**
 * Video yang benar-benar diputar di pratinjau. Di Android 13+ chroma key dikerjakan GPU langsung pada
 * TextureView. Di bawah itu frame-nya dibaca berkala lalu latarnya dihapus di CPU.
 */
@Composable
fun VideoLive(s: Source) {
    val ctx = LocalContext.current
    var aspect by remember(s.uri) { mutableFloatStateOf(16f / 9f) }
    var failed by remember(s.uri) { mutableStateOf(false) }
    val player = remember(s.uri) {
        var p: VideoPlayer? = null
        p = VideoPlayer(ctx.applicationContext, s.uri,
            onAspect = { p?.let { aspect = it.aspect } }, onError = { failed = true })
        p!!
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, s.loop, s.muted) { player.setOptions(s.loop, s.muted) }

    val view = remember(s.uri) {
        TextureView(ctx).apply {
            isOpaque = false
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) { player.attach(t) }
                override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { player.detach(); return true }
                override fun onSurfaceTextureUpdated(t: SurfaceTexture) {}
            }
        }
    }
    val gpu = Build.VERSION.SDK_INT >= 33
    val effect = remember(s.chroma, s.chromaColor, s.chromaSim, s.chromaSmooth, s.chromaSpill) {
        if (Build.VERSION.SDK_INT >= 33 && s.chroma) chromaEffect(s) else null
    }
    var cut by remember(s.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(player, s.chroma, s.chromaColor, s.chromaSim, s.chromaSmooth, s.chromaSpill) {
        cut = null
        while (s.chroma && !gpu) {
            if (view.isAvailable) {
                // Seukuran tampilan supaya tidak pecah, dibatasi 720 px agar CPU masih kuat.
                val long = maxOf(view.width, view.height).coerceIn(16, 720)
                val w = if (aspect >= 1f) long else (long * aspect).toInt().coerceAtLeast(16)
                val h = if (aspect >= 1f) (long / aspect).toInt().coerceAtLeast(16) else long
                view.getBitmap(w, h)?.let { f -> cut = withContext(Dispatchers.Default) { keyed(f, s) } }
            }
            delay(80)
        }
    }

    Box(Modifier.fillMaxSize(), Alignment.Center) {
        if (failed) Text(tr("${s.name}\nvideo tidak bisa diputar, pilih ulang", "${s.name}\nvideo cannot be played, choose again"), fontSize = 10.sp, color = Color.White)
        else Box(Modifier.aspectRatio(aspect)) {
            key(s.uri) {
                // Tanpa GPU, gambar asli disembunyikan dan yang tampil hasil potongan CPU.
                AndroidView({ view }, Modifier.fillMaxSize(), update = {
                    if (Build.VERSION.SDK_INT >= 33) it.setRenderEffect(effect)
                    it.alpha = if (s.chroma && !gpu) 0.01f else 1f
                })
            }
            if (s.chroma && !gpu) cut?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        }
    }
}
