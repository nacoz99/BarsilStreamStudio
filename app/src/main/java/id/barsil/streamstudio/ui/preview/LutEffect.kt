package id.barsil.streamstudio.ui.preview

import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import id.barsil.streamstudio.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val AGSL = """
uniform shader content;
uniform shader lut;
uniform float bright;
uniform float contrast;
uniform float sat;
uniform float warm;
uniform float amt;

float3 lookup(float3 c) {
  float b = c.b * 63.0;
  float b0 = floor(b);
  float b1 = min(b0 + 1.0, 63.0);
  float2 q0 = float2(mod(b0, 8.0), floor(b0 / 8.0));
  float2 q1 = float2(mod(b1, 8.0), floor(b1 / 8.0));
  float2 g = float2(0.5 / 512.0) + (0.125 - 1.0 / 512.0) * c.rg;
  float3 a = lut.eval((q0 * 0.125 + g) * 512.0).rgb;
  float3 d = lut.eval((q1 * 0.125 + g) * 512.0).rgb;
  return mix(a, d, b - b0);
}

half4 main(float2 p) {
  half4 base = content.eval(p);
  float3 col = float3(base.rgb) + bright;
  col = (col - 0.5) * contrast + 0.5;
  float l = dot(col, float3(0.299, 0.587, 0.114));
  col = mix(float3(l), col, sat);
  col.r += warm * 0.1;
  col.b -= warm * 0.1;
  col = clamp(col, 0.0, 1.0);
  col = mix(col, lookup(col), amt);
  return half4(half3(col), base.a);
}
"""

/**
 * Pratinjau LUT di GPU (Android 13+), tanpa menyalin frame ke CPU.
 * true = efek aktif (warna sudah termasuk), jadi pemanggil tidak perlu memasang filter warna lagi.
 */
@Composable
fun lutEffect(view: View, src: Source): Boolean {
    if (Build.VERSION.SDK_INT < 33) return false
    val ctx = LocalContext.current
    val lut by produceState<Pair<String, android.graphics.Bitmap?>?>(null, src.lut) {
        value = src.lut to withContext(Dispatchers.IO) { Luts.load(ctx, src.lut) }
    }
    val bmp = lut?.takeIf { it.first == src.lut }?.second
    val active = bmp != null && src.lutStrength > 0f
    val shader = remember { RuntimeShader(AGSL) }
    LaunchedEffect(view, bmp, src.brightness, src.contrast, src.saturation, src.warmth, src.lutStrength) {
        view.setRenderEffect(if (bmp != null && src.lutStrength > 0f) effect(shader, bmp, src) else null)
    }
    DisposableEffect(view) { onDispose { view.setRenderEffect(null) } }
    return active
}

@RequiresApi(33)
private fun effect(shader: RuntimeShader, bmp: android.graphics.Bitmap, s: Source): RenderEffect {
    shader.setInputShader("lut", BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        .apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
    shader.setFloatUniform("bright", s.brightness)
    shader.setFloatUniform("contrast", s.contrast)
    shader.setFloatUniform("sat", s.saturation)
    shader.setFloatUniform("warm", s.warmth)
    shader.setFloatUniform("amt", s.lutStrength)
    return RenderEffect.createRuntimeShaderEffect(shader, "content")
}
